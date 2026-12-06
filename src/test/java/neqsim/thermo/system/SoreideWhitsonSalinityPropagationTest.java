package neqsim.thermo.system;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import neqsim.NeqSimTest;
import neqsim.process.equipment.heatexchanger.Heater;
import neqsim.process.equipment.stream.Stream;
import neqsim.process.equipment.valve.ThrottlingValve;
import neqsim.thermo.component.ComponentEosInterface;
import neqsim.thermo.component.attractiveeosterm.AttractiveTermInterface;
import neqsim.thermo.component.attractiveeosterm.AttractiveTermPr1978;
import neqsim.thermo.mixingrule.SoreideWhitsonParameterization;
import neqsim.thermo.phase.PhaseSoreideWhitson;
import neqsim.thermo.phase.PhaseType;
import neqsim.thermodynamicoperations.ThermodynamicOperations;
import neqsim.thermodynamicoperations.flashops.TPflash;

/**
 * Regression coverage for routing the Soreide-Whitson flash and propagating salinity to water alpha.
 *
 * @author NeqSim
 * @version 1.0
 */
class SoreideWhitsonSalinityPropagationTest extends NeqSimTest {
  /**
   * Verify that both model-selecting methods match the named flash's equilibrium and aqueous salinity.
   *
   * @param parameterization aqueous interaction parameter set
   */
  @ParameterizedTest
  @EnumSource(SoreideWhitsonParameterization.class)
  void modelSelectedAndLegacyFlashesMatchNamedFlash(SoreideWhitsonParameterization parameterization) {
    SystemSoreideWhitson expected = fluid(0.05, parameterization);
    SystemInterface modelSelected = expected.clone();
    SystemInterface legacy = expected.clone();
    new ThermodynamicOperations(expected).TPflashSoreideWhitson();
    new ThermodynamicOperations(modelSelected).TPflashForModel();
    new ThermodynamicOperations(legacy).TPflash();

    double expectedSalinity = ((PhaseSoreideWhitson) expected.getPhase(PhaseType.AQUEOUS)).getSalinityConcentration();
    for (SystemInterface actual : new SystemInterface[] {modelSelected, legacy}) {
      double salinity = ((PhaseSoreideWhitson) actual.getPhase(PhaseType.AQUEOUS)).getSalinityConcentration();
      assertTrue(salinity > 0.0, "model-aware flash must update the aqueous salinity");
      assertEquals(expectedSalinity, salinity, 1e-12);
      assertEquals(expected.getNumberOfPhases(), actual.getNumberOfPhases());
      for (int phase = 0; phase < expected.getNumberOfPhases(); phase++) {
        assertEquals(expected.getPhase(phase).getType(), actual.getPhase(phase).getType());
        assertEquals(expected.getBeta(phase), actual.getBeta(phase), 1e-12);
        assertArrayEquals(expected.getPhase(phase).getMolarComposition(), actual.getPhase(phase).getMolarComposition(),
            1e-12);
      }
    }
  }

  /** Verify that selecting the specialized flash rejects an incompatible fluid before changing its state. */
  @Test
  void namedSoreideWhitsonFlashRejectsOtherModels() {
    SystemInterface fluid = new SystemSrkEos(318.15, 40.0);
    ThermodynamicOperations operations = new ThermodynamicOperations(fluid);
    assertThrows(IllegalArgumentException.class, operations::TPflashSoreideWhitson);
    assertNull(operations.getOperation());
  }

  /** Verify that the model-selecting entry point honors a TP flash override. */
  @Test
  void modelSelectedFlashHonorsOverride() {
    SystemSoreideWhitson brine = new SystemSoreideWhitson(318.15, 40.0);
    ThermodynamicOperations operations = new ThermodynamicOperations(brine) {
      private static final long serialVersionUID = 1L;

      /** {@inheritDoc} */
      @Override
      public void TPflash() {
        throw new UnsupportedOperationException("TPflash override invoked");
      }
    };

    UnsupportedOperationException exception = assertThrows(UnsupportedOperationException.class,
        operations::TPflashForModel);

    assertEquals("TPflash override invoked", exception.getMessage());
  }

  /** Verify that implicit selection still uses the standard solver for a Soreide-Whitson subclass. */
  @Test
  void legacyFlashKeepsStandardSolverForBrineSubclass() {
    SystemSoreideWhitson subclass = new SystemSoreideWhitson(318.15, 40.0) {
      private static final long serialVersionUID = 1L;

      /** {@inheritDoc} */
      @Override
      public boolean calcSalinity() {
        throw new AssertionError("Only exact Soreide-Whitson systems should reach salinity iteration implicitly");
      }
    };
    ThermodynamicOperations operations = new ThermodynamicOperations(
        configureFluid(subclass, 0.05, SoreideWhitsonParameterization.LEGACY));

    operations.TPflash();

    assertEquals(TPflash.class, operations.getOperation().getClass());
  }

  /** Verify that TP equipment recalculates salinity after a change in both temperature and pressure. */
  @Test
  void heaterAndIsothermalValveUseBrineFlash() {
    Stream inlet = new Stream("Brine feed", fluid(0.05, SoreideWhitsonParameterization.LEGACY));
    inlet.run();
    Heater heater = new Heater("Brine heater", inlet);
    heater.setOutletTemperature(330.0, "K");
    heater.run();
    ThrottlingValve valve = new ThrottlingValve("Brine valve", heater.getOutletStream());
    valve.setIsoThermal(true);
    valve.setOutletPressure(35.0, "bara");
    valve.run();

    SystemInterface actual = valve.getOutletStream().getFluid();
    assertEquals(330.0, actual.getTemperature("K"), 1e-12);
    assertEquals(35.0, actual.getPressure("bara"), 1e-12);
    SystemSoreideWhitson expected = fluid(0.05, SoreideWhitsonParameterization.LEGACY);
    expected.setTemperature(330.0, "K");
    expected.setPressure(35.0, "bara");
    new ThermodynamicOperations(expected).TPflashSoreideWhitson();

    PhaseSoreideWhitson expectedAqueous = (PhaseSoreideWhitson) expected.getPhase(PhaseType.AQUEOUS);
    PhaseSoreideWhitson actualAqueous = (PhaseSoreideWhitson) actual.getPhase(PhaseType.AQUEOUS);
    assertEquals(expectedAqueous.getSalinityConcentration(), actualAqueous.getSalinityConcentration(), 1e-6);
    assertArrayEquals(expectedAqueous.getMolarComposition(), actualAqueous.getMolarComposition(), 1e-8);
  }

  @ParameterizedTest
  @EnumSource(SoreideWhitsonParameterization.class)
  void flashPropagatesSalinityToWaterAlphaAndDerivatives(SoreideWhitsonParameterization parameterization) {
    double previousAlpha = 0.0;
    for (double salt : new double[] {0.0, 0.05, 0.10}) {
      SystemSoreideWhitson system = fluid(salt, parameterization);
      new ThermodynamicOperations(system).TPflashSoreideWhitson();
      double concentration = ((PhaseSoreideWhitson) system.getPhase("aqueous")).getSalinityConcentration();
      assertEquals(salt == 0.0, concentration == 0.0);
      for (int phase = 0; phase < system.getNumberOfPhases(); phase++) {
        ComponentEosInterface water = (ComponentEosInterface) system.getPhase(phase).getComponent("water");
        AttractiveTermInterface term = water.getAttractiveTerm();
        double temperature = system.getTemperature();
        double expected = waterAlpha(temperature, water.getTC(), concentration);
        assertEquals(expected, term.alpha(temperature), 1e-12, "water alpha must use aqueous salinity in every phase");
        double step = 0.01;
        double plus = waterAlpha(temperature + step, water.getTC(), concentration);
        double minus = waterAlpha(temperature - step, water.getTC(), concentration);
        assertEquals((plus - minus) / (2.0 * step), term.diffalphaT(temperature), 1e-10);
        assertEquals((plus - 2.0 * expected + minus) / (step * step), term.diffdiffalphaT(temperature), 1e-10);
        ComponentEosInterface methane = (ComponentEosInterface) system.getPhase(phase).getComponent("methane");
        assertEquals(new AttractiveTermPr1978(methane).alpha(temperature),
            methane.getAttractiveTerm().alpha(temperature), 1e-12, "non-water alpha must retain PR78 behavior");
      }
      double alpha = system.getPhase("aqueous").getComponent("water").getAttractiveTerm()
          .alpha(system.getTemperature());
      assertTrue(alpha > previousAlpha, "water alpha must rise with salinity");
      previousAlpha = alpha;
    }
  }

  @Test
  void resettingClonedBrineToZeroRestoresFreshwaterWithoutChangingOriginal() {
    SystemSoreideWhitson brine = fluid(0.10, SoreideWhitsonParameterization.LEGACY);
    new ThermodynamicOperations(brine).TPflashSoreideWhitson();
    double originalAlpha = brine.getPhase("aqueous").getComponent("water").getAttractiveTerm()
        .alpha(brine.getTemperature());
    SystemSoreideWhitson reset = brine.clone();
    reset.setSalinity(0.0, "mole/sec");
    new ThermodynamicOperations(reset).TPflashSoreideWhitson();
    SystemSoreideWhitson fresh = fluid(0.0, SoreideWhitsonParameterization.LEGACY);
    new ThermodynamicOperations(fresh).TPflashSoreideWhitson();
    assertEquals(0.0, ((PhaseSoreideWhitson) reset.getPhase("aqueous")).getSalinityConcentration(), 0.0);
    assertEquals(originalAlpha,
        brine.getPhase("aqueous").getComponent("water").getAttractiveTerm().alpha(brine.getTemperature()), 0.0);
    for (String phase : new String[] {"gas", "aqueous"}) {
      assertEquals(fresh.getPhase(phase).getComponent("water").getAttractiveTerm().alpha(fresh.getTemperature()),
          reset.getPhase(phase).getComponent("water").getAttractiveTerm().alpha(reset.getTemperature()), 1e-12);
      for (int component = 0; component < fresh.getNumberOfComponents(); component++) {
        assertEquals(fresh.getPhase(phase).getComponent(component).getx(),
            reset.getPhase(phase).getComponent(component).getx(), 1e-8,
            "a reused fluid must reproduce a fresh freshwater flash");
      }
    }
  }

  @Test
  void lossAndReturnOfAqueousPhaseRefreshesAttractiveTermState() {
    SystemSoreideWhitson system = fluid(0.10, SoreideWhitsonParameterization.LEGACY);
    ThermodynamicOperations operations = new ThermodynamicOperations(system);
    operations.TPflashSoreideWhitson();
    double brineAlpha = system.getPhase("aqueous").getComponent("water").getAttractiveTerm().alpha(318.15);
    system.setTemperature(700.0);
    system.setPressure(1.0);
    operations.TPflashSoreideWhitson();
    assertFalse(system.hasPhaseType("aqueous"));
    ComponentEosInterface water = (ComponentEosInterface) system.getPhase(0).getComponent("water");
    assertEquals(waterAlpha(700.0, water.getTC(), 0.0), water.getAttractiveTerm().alpha(700.0), 1e-12);
    system.setTemperature(318.15);
    system.setPressure(40.0);
    operations.TPflashSoreideWhitson();
    assertTrue(system.hasPhaseType("aqueous"));
    assertEquals(brineAlpha, system.getPhase("aqueous").getComponent("water").getAttractiveTerm().alpha(318.15), 1e-9);
  }

  /**
   * Creates a Soreide-Whitson brine fixture.
   *
   * @param salt salt amount in mol/s
   * @param parameterization aqueous interaction parameter set
   * @return configured brine
   */
  private SystemSoreideWhitson fluid(double salt, SoreideWhitsonParameterization parameterization) {
    return configureFluid(new SystemSoreideWhitson(318.15, 40.0), salt, parameterization);
  }

  /**
   * Sets up the brine mixture for either the base system or a subtype.
   *
   * @param system system to populate
   * @param salt salt amount in mol/s
   * @param parameterization aqueous interaction parameter set
   * @return configured brine
   */
  private SystemSoreideWhitson configureFluid(SystemSoreideWhitson system, double salt,
      SoreideWhitsonParameterization parameterization) {
    system.addComponent("nitrogen", 0.1, "mole/sec");
    system.addComponent("CO2", 0.2, "mole/sec");
    system.addComponent("methane", 0.3, "mole/sec");
    system.addComponent("ethane", 0.3, "mole/sec");
    system.addComponent("water", 0.1, "mole/sec");
    system.addSalinity(salt, "mole/sec");
    system.setTotalFlowRate(15.0, "mole/sec");
    system.setSoreideWhitsonParameterization(parameterization);
    system.setMixingRule(11);
    return system;
  }

  /** Evaluate the documented water-alpha equation independently of the attractive-term implementation. */
  private double waterAlpha(double temperature, double criticalTemperature, double molality) {
    double reducedTemperature = temperature / criticalTemperature;
    double value = 1.0 + 0.453 * (1.0 - reducedTemperature * (1.0 - 0.0103 * Math.pow(molality, 1.1)))
        + 0.0034 * (Math.pow(reducedTemperature, -3.0) - 1.0);
    return value * value;
  }
}
