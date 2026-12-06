package neqsim.pvtsimulation.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import neqsim.thermo.phase.PhaseType;
import neqsim.thermo.system.SystemInterface;
import neqsim.thermo.system.SystemSAFTVRMie;
import neqsim.thermo.system.SystemSrkEos;
import neqsim.thermodynamicoperations.ThermodynamicOperations;

public class DensitySimTest {
  @Test
  void testRunCalc() {
    SystemInterface tempSystem = new SystemSrkEos(298.0, 10.0);

    tempSystem.addPlusFraction("C20", 10.62, 100.0 / 1000.0, 0.73);
    tempSystem.createDatabase(true);
    tempSystem.setMixingRule(2);
    tempSystem.init(0);

    DensitySim sepSim = new DensitySim(tempSystem);
    double[] temps = {300.15, 293.15, 283.15, 273.15, 264.15};
    double[] pres = {5, 5, 5, 5.0, 5.0};
    sepSim.setTemperaturesAndPressures(temps, pres);
    sepSim.runCalc();

    double[][] expData = {{2e-4, 3e-4, 4e-4, 5e-4, 6e-4},};
    sepSim.setExperimentalData(expData);
    // sepSim.runTuning();
    sepSim.runCalc();
    double a = sepSim.getGasDensity()[0];
    double a2 = sepSim.getOilDensity()[0];
    assertEquals(720.9457066787991, sepSim.getOilDensity()[0], 0.01);
  }

  /** Checks the densities from the simulation against the named SAFT flash at the same conditions. */
  @Test
  void runCalcUsesSuppliedSaftModel() {
    SystemInterface fluid = new SystemSAFTVRMie(200.0, 30.0);
    fluid.addComponent("methane", 0.6);
    fluid.addComponent("n-butane", 0.4);
    fluid.setMixingRule("classic");

    SystemInterface reference = fluid.clone();
    new ThermodynamicOperations(reference).TPflashSAFT();
    reference.initPhysicalProperties("density");

    DensitySim simulation = new DensitySim(fluid);
    simulation.runCalc();

    double gasDensity = simulation.getGasDensity()[0];
    double oilDensity = simulation.getOilDensity()[0];
    assertTrue(Double.isFinite(gasDensity) && gasDensity > 0.0, "gas density must be finite and positive");
    assertTrue(Double.isFinite(oilDensity) && oilDensity > 0.0, "oil density must be finite and positive");
    assertEquals(reference.getPhase(PhaseType.GAS).getDensity("kg/m3"), gasDensity, 1e-8);
    assertEquals(reference.getPhase(PhaseType.OIL).getDensity("kg/m3"), oilDensity, 1e-8);
  }
}
