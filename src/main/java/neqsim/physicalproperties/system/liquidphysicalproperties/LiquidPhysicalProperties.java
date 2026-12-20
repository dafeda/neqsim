/*
 * LiquidPhysicalProperties.java
 *
 * Created on 29. oktober 2000, 16:17
 */

package neqsim.physicalproperties.system.liquidphysicalproperties;

import java.util.function.Function;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.conductivity.CO2ConductivityMethod;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.conductivity.HydrogenConductivityMethod;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.conductivity.PFCTConductivityMethodMod86;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.conductivity.WaterConductivityMethod;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.viscosity.CO2ViscosityMethod;
import neqsim.physicalproperties.methods.commonphasephysicalproperties.viscosity.PFCTViscosityMethodHeavyOil;
import neqsim.physicalproperties.methods.liquidphysicalproperties.density.Density;
import neqsim.physicalproperties.methods.liquidphysicalproperties.diffusivity.SiddiqiLucasMethod;
import neqsim.physicalproperties.methods.methodinterface.ConductivityInterface;
import neqsim.physicalproperties.methods.methodinterface.DensityInterface;
import neqsim.physicalproperties.methods.methodinterface.DiffusivityInterface;
import neqsim.physicalproperties.methods.methodinterface.ViscosityInterface;
import neqsim.physicalproperties.system.PhysicalProperties;
import neqsim.thermo.phase.PhaseInterface;
import neqsim.thermo.phase.PhaseSpanWagnerEos;

/**
 * LiquidPhysicalProperties class.
 *
 * @author Even Solbraa
 * @version $Id: $Id
 */
public class LiquidPhysicalProperties extends PhysicalProperties {
  /** Serialization version UID. */
  private static final long serialVersionUID = 1000;
  /** Logger object for class. */
  static Logger logger = LogManager.getLogger(LiquidPhysicalProperties.class);

  /**
   * Constructor for LiquidPhysicalProperties.
   *
   * @param phase a {@link neqsim.thermo.phase.PhaseInterface} object
   * @param binaryDiffusionCoefficientMethod a int
   * @param multicomponentDiffusionMethod a int
   */
  public LiquidPhysicalProperties(PhaseInterface phase, int binaryDiffusionCoefficientMethod,
      int multicomponentDiffusionMethod) {
    this(phase, binaryDiffusionCoefficientMethod, multicomponentDiffusionMethod, defaultConductivityFactory(phase),
        defaultViscosityFactory(phase), SiddiqiLucasMethod::new, Density::new);
  }

  /**
   * Constructs liquid physical properties with subclass-supplied calculator factories, avoiding unused default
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
  protected LiquidPhysicalProperties(PhaseInterface phase, int binaryDiffusionCoefficientMethod,
      int multicomponentDiffusionMethod, Function<PhysicalProperties, ConductivityInterface> conductivityFactory,
      Function<PhysicalProperties, ViscosityInterface> viscosityFactory,
      Function<PhysicalProperties, DiffusivityInterface> diffusivityFactory,
      Function<PhysicalProperties, DensityInterface> densityFactory) {
    super(phase, binaryDiffusionCoefficientMethod, multicomponentDiffusionMethod, conductivityFactory, viscosityFactory,
        diffusivityFactory, densityFactory);
  }

  /**
   * Selects the default liquid conductivity calculator factory for the given phase.
   *
   * @param phase owning phase
   * @return conductivity calculator factory
   */
  private static Function<PhysicalProperties, ConductivityInterface> defaultConductivityFactory(PhaseInterface phase) {
    if (phase instanceof PhaseSpanWagnerEos) {
      return CO2ConductivityMethod::new;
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
   * Selects the default liquid viscosity calculator factory for the given phase.
   *
   * @param phase owning phase
   * @return viscosity calculator factory
   */
  private static Function<PhysicalProperties, ViscosityInterface> defaultViscosityFactory(PhaseInterface phase) {
    if (phase instanceof PhaseSpanWagnerEos) {
      return CO2ViscosityMethod::new;
    }
    return PFCTViscosityMethodHeavyOil::new;
  }

  /**
   * {@inheritDoc}
   *
   * @throws IllegalStateException if a required part of the clone cannot be copied
   */
  @Override
  public LiquidPhysicalProperties clone() {
    LiquidPhysicalProperties properties = null;

    try {
      properties = (LiquidPhysicalProperties) super.clone();
    } catch (Exception ex) {
      logger.error("Cloning failed.", ex);
      throw new IllegalStateException("Unable to complete clone of LiquidPhysicalProperties", ex);
    }
    return properties;
  }
}
