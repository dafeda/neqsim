package neqsim.physicalproperties.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import org.junit.jupiter.api.Test;
import neqsim.physicalproperties.methods.gasphysicalproperties.conductivity.ChungConductivityMethod;
import neqsim.physicalproperties.methods.gasphysicalproperties.viscosity.ChungViscosityMethod;
import neqsim.physicalproperties.methods.liquidphysicalproperties.ReferenceWaterTransportProperties;
import neqsim.physicalproperties.methods.liquidphysicalproperties.conductivity.Conductivity;
import neqsim.physicalproperties.methods.liquidphysicalproperties.conductivity.FilippovConductivityMethod;
import neqsim.physicalproperties.methods.liquidphysicalproperties.density.Density;
import neqsim.physicalproperties.methods.liquidphysicalproperties.diffusivity.AmineDiffusivity;
import neqsim.physicalproperties.methods.liquidphysicalproperties.diffusivity.SiddiqiLucasMethod;
import neqsim.physicalproperties.methods.liquidphysicalproperties.viscosity.AmineViscosity;
import neqsim.physicalproperties.methods.liquidphysicalproperties.viscosity.Viscosity;
import neqsim.physicalproperties.methods.liquidphysicalproperties.viscosity.Water;
import neqsim.physicalproperties.system.gasphysicalproperties.AirPhysicalProperties;
import neqsim.physicalproperties.system.gasphysicalproperties.NaturalGasPhysicalProperties;
import neqsim.physicalproperties.system.liquidphysicalproperties.AminePhysicalProperties;
import neqsim.physicalproperties.system.liquidphysicalproperties.GlycolPhysicalProperties;
import neqsim.physicalproperties.system.liquidphysicalproperties.LiquidPhysicalProperties;
import neqsim.physicalproperties.system.liquidphysicalproperties.SaltWaterPhysicalProperties;
import neqsim.physicalproperties.system.liquidphysicalproperties.WaterPhysicalProperties;
import neqsim.thermo.phase.PhaseInterface;
import neqsim.thermo.system.SystemSrkEos;
import neqsim.thermo.system.SystemWaterIF97;

/**
 * Verifies calculator-factory constructor wiring, non-null guarantees, and serialization across specialized
 * {@link PhysicalProperties} subclasses.
 *
 * @author NeqSim
 * @version 1.0
 */
class PhysicalPropertiesFactoryConstructorTest extends neqsim.NeqSimTest {
  /** Verifies specialized liquid subclasses bind their exact calculator families without null slots. */
  @Test
  void liquidSubclassesBindExpectedCalculators() throws Exception {
    SystemSrkEos fluid = new SystemSrkEos(300.0, 10.0);
    fluid.addComponent("water", 0.9);
    fluid.addComponent("methane", 0.1);
    fluid.setMixingRule("classic");
    fluid.init(0);
    fluid.init(1);
    PhaseInterface phase = fluid.getPhase(0);

    AminePhysicalProperties amine = new AminePhysicalProperties(phase, 0, 0);
    assertInstanceOf(FilippovConductivityMethod.class, amine.conductivityCalc);
    assertInstanceOf(AmineViscosity.class, amine.viscosityCalc);
    assertInstanceOf(AmineDiffusivity.class, amine.diffusivityCalc);
    assertInstanceOf(neqsim.physicalproperties.methods.gasphysicalproperties.density.Density.class, amine.densityCalc);

    GlycolPhysicalProperties glycol = new GlycolPhysicalProperties(phase, 0, 0);
    assertInstanceOf(FilippovConductivityMethod.class, glycol.conductivityCalc);
    assertInstanceOf(Viscosity.class, glycol.viscosityCalc);
    assertInstanceOf(SiddiqiLucasMethod.class, glycol.diffusivityCalc);
    assertInstanceOf(Density.class, glycol.densityCalc);

    WaterPhysicalProperties water = new WaterPhysicalProperties(phase, 0, 0);
    assertInstanceOf(Conductivity.class, water.conductivityCalc);
    assertInstanceOf(Water.class, water.viscosityCalc);
    assertInstanceOf(SiddiqiLucasMethod.class, water.diffusivityCalc);
    assertInstanceOf(Density.class, water.densityCalc);

    SaltWaterPhysicalProperties saltWater = new SaltWaterPhysicalProperties(phase, 0, 0);
    assertInstanceOf(Conductivity.class, saltWater.conductivityCalc);
    assertInstanceOf(Water.class, saltWater.viscosityCalc);
    assertInstanceOf(SiddiqiLucasMethod.class, saltWater.diffusivityCalc);
    assertInstanceOf(neqsim.physicalproperties.methods.liquidphysicalproperties.density.Water.class,
        saltWater.densityCalc);

    SystemWaterIF97 referenceWater = new SystemWaterIF97(298.15, 3.0);
    referenceWater.init(0);
    referenceWater.init(1);
    WaterPhysicalProperties iapwsWater = new WaterPhysicalProperties(referenceWater.getPhase(0), 0, 0);
    assertInstanceOf(ReferenceWaterTransportProperties.class, iapwsWater.conductivityCalc);
    assertInstanceOf(ReferenceWaterTransportProperties.class, iapwsWater.viscosityCalc);
    assertInstanceOf(SiddiqiLucasMethod.class, iapwsWater.diffusivityCalc);
    assertInstanceOf(ReferenceWaterTransportProperties.class, iapwsWater.densityCalc);

    for (PhysicalProperties pkg : new PhysicalProperties[] {amine, glycol, water, saltWater, iapwsWater}) {
      PhysicalProperties restored = roundTrip(pkg);
      assertEquals(pkg.getClass(), restored.getClass());
      assertNotNull(restored.conductivityCalc);
      assertNotNull(restored.viscosityCalc);
      assertNotNull(restored.diffusivityCalc);
      assertNotNull(restored.densityCalc);
    }
  }

  /** Verifies specialized gas subclasses bind Chung calculators directly without discarded PFCT defaults. */
  @Test
  void gasSubclassesBindExpectedCalculators() throws Exception {
    SystemSrkEos fluid = new SystemSrkEos(300.0, 10.0);
    fluid.addComponent("methane", 0.9);
    fluid.addComponent("nitrogen", 0.1);
    fluid.setMixingRule("classic");
    fluid.init(0);
    fluid.init(1);
    PhaseInterface phase = fluid.getPhase(0);

    AirPhysicalProperties air = new AirPhysicalProperties(phase, 0, 0);
    assertInstanceOf(ChungConductivityMethod.class, air.conductivityCalc);
    assertInstanceOf(ChungViscosityMethod.class, air.viscosityCalc);

    NaturalGasPhysicalProperties naturalGas = new NaturalGasPhysicalProperties(phase, 0, 0);
    assertInstanceOf(ChungConductivityMethod.class, naturalGas.conductivityCalc);
    assertInstanceOf(ChungViscosityMethod.class, naturalGas.viscosityCalc);

    assertEquals(AirPhysicalProperties.class, roundTrip(air).getClass());
    assertEquals(NaturalGasPhysicalProperties.class, roundTrip(naturalGas).getClass());
  }

  /** Verifies the protected factory constructor rejects missing factories rather than leaving null calculators. */
  @Test
  void factoryConstructorRejectsNullFactory() {
    SystemSrkEos fluid = new SystemSrkEos(300.0, 10.0);
    fluid.addComponent("methane", 1.0);
    fluid.init(0);
    PhaseInterface phase = fluid.getPhase(0);

    assertThrows(NullPointerException.class,
        () -> new LiquidPhysicalProperties(phase, 0, 0, null, Viscosity::new, SiddiqiLucasMethod::new, Density::new) {
          private static final long serialVersionUID = 1L;
        });
  }

  /**
   * Serializes and deserializes a physical-property package via Java serialization.
   *
   * @param source package to round-trip
   * @return deserialized instance
   * @throws Exception if serialization fails
   */
  private static PhysicalProperties roundTrip(PhysicalProperties source) throws Exception {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
      out.writeObject(source);
    }
    try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      return (PhysicalProperties) in.readObject();
    }
  }
}
