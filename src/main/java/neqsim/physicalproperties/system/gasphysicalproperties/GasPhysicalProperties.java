/*
 * GasPhysicalProperties.java
 *
 * Created on 29. oktober 2000, 16:18
 */

package neqsim.physicalproperties.system.gasphysicalproperties;

import java.util.function.Function;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.conductivity.CO2ConductivityMethod;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.conductivity.HydrogenConductivityMethod;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.conductivity.PFCTConductivityMethodMod86;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.conductivity.WaterConductivityMethod;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.viscosity.CO2ViscosityMethod;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.viscosity.PFCTViscosityMethodHeavyOil;
import neqsim.physicalproperties.methods.methodinterface.ConductivityInterface;
import neqsim.physicalproperties.methods.methodinterface.DensityInterface;
import neqsim.physicalproperties.methods.methodinterface.DiffusivityInterface;
import neqsim.physicalproperties.methods.methodinterface.ViscosityInterface;
import neqsim.physicalproperties.system.PhysicalProperties;
import neqsim.thermo.phase.PhaseInterface;
import neqsim.thermo.phase.PhaseSpanWagnerEos;

/**
 * GasPhysicalProperties class.
 *
 * @author Even Solbraa
 * @version $Id: $Id
 */
public class GasPhysicalProperties extends PhysicalProperties {
  /** Serialization version UID. */
  private static final long serialVersionUID = 1000;
  /** Logger object for class. */
  static Logger logger = LogManager.getLogger(GasPhysicalProperties.class);

  /**
   * Constructor for GasPhysicalProperties.
   *
   * @param phase a {@link neqsim.thermo.phase.PhaseInterface} object
   * @param binaryDiffusionCoefficientMethod a int
   * @param multicomponentDiffusionMethod a int
   */
  public GasPhysicalProperties(PhaseInterface phase, int binaryDiffusionCoefficientMethod,
      int multicomponentDiffusionMethod) {
    this(phase, binaryDiffusionCoefficientMethod, multicomponentDiffusionMethod, defaultConductivityFactory(phase),
        defaultViscosityFactory(phase),
        neqsim.physicalproperties.methods.gasphysicalproperties.diffusivity.Diffusivity::new,
        neqsim.physicalproperties.methods.gasphysicalproperties.density.Density::new);
  }

  /**
   * Constructs gas physical properties with subclass-supplied calculator factories, avoiding unused default
   * allocations.
   *
   * @param phase owning thermodynamic phase
   * @param binaryDiffusionCoefficientMethod binary diffusion method identifier
   * @param multicomponentDiffusionMethod multicomponent diffusion method identifier
   * @param conductivityFactory thermal conductivity calculator factory
   * @param viscosityFactory dynamic viscosity calculator factory
   * @param diffusivityFactory diffusivity calculator factory
   * @param densityFactory mass density calculator factory
   */
  protected GasPhysicalProperties(PhaseInterface phase, int binaryDiffusionCoefficientMethod,
      int multicomponentDiffusionMethod, Function<PhysicalProperties, ConductivityInterface> conductivityFactory,
      Function<PhysicalProperties, ViscosityInterface> viscosityFactory,
      Function<PhysicalProperties, DiffusivityInterface> diffusivityFactory,
      Function<PhysicalProperties, DensityInterface> densityFactory) {
    super(phase, binaryDiffusionCoefficientMethod, multicomponentDiffusionMethod, conductivityFactory, viscosityFactory,
        diffusivityFactory, densityFactory);
  }

  /**
   * Selects the default gas conductivity calculator factory for the given phase.
   *
   * @param phase owning phase
   * @return conductivity calculator factory
   */
  private static Function<PhysicalProperties, ConductivityInterface> defaultConductivityFactory(PhaseInterface phase) {
    if (phase instanceof PhaseSpanWagnerEos) {
      return CO2ConductivityMethod::new;
    }
    if (MethanolGasTransport.isPureMethanol(phase)) {
      return MethanolGasTransport.Conductivity::new;
    }
    if (phase.getNumberOfComponents() == 1 && "hydrogen".equalsIgnoreCase(phase.getComponent(0).getName())) {
      return HydrogenConductivityMethod::new;
    }
    if (phase.getNumberOfComponents() == 1 && "water".equalsIgnoreCase(phase.getComponent(0).getName())) {
      return WaterConductivityMethod::new;
    }
    return PFCTConductivityMethodMod86::new;
  }

  /**
   * Selects the default gas viscosity calculator factory for the given phase.
   *
   * @param phase owning phase
   * @return viscosity calculator factory
   */
  private static Function<PhysicalProperties, ViscosityInterface> defaultViscosityFactory(PhaseInterface phase) {
    if (phase instanceof PhaseSpanWagnerEos) {
      return CO2ViscosityMethod::new;
    }
    if (MethanolGasTransport.isPureMethanol(phase)) {
      return MethanolGasTransport.Viscosity::new;
    }
    return PFCTViscosityMethodHeavyOil::new;
  }

  /**
   * {@inheritDoc}
   *
   * @throws IllegalStateException if a required part of the clone cannot be copied
   */
  @Override
  public GasPhysicalProperties clone() {
    GasPhysicalProperties properties = null;

    try {
      properties = (GasPhysicalProperties) super.clone();
    } catch (Exception ex) {
      logger.error("Cloning failed.", ex);
      throw new IllegalStateException("Unable to complete clone of GasPhysicalProperties", ex);
    }
    return properties;
  }
}
