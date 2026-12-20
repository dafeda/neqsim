/*
 * WaterPhysicalProperties.java
 *
 * Created on 13. august 2001, 10:34
 */

package neqsim.physicalproperties.system.liquidphysicalproperties;

import java.util.function.Function;
import neqsim.physicalproperties.methods.liquidphysicalproperties.ReferenceWaterTransportProperties;
import neqsim.physicalproperties.methods.liquidphysicalproperties.conductivity.Conductivity;
import neqsim.physicalproperties.methods.liquidphysicalproperties.density.Density;
import neqsim.physicalproperties.methods.liquidphysicalproperties.diffusivity.SiddiqiLucasMethod;
import neqsim.physicalproperties.methods.liquidphysicalproperties.viscosity.Water;
import neqsim.physicalproperties.methods.methodinterface.ConductivityInterface;
import neqsim.physicalproperties.methods.methodinterface.DensityInterface;
import neqsim.physicalproperties.methods.methodinterface.DiffusivityInterface;
import neqsim.physicalproperties.methods.methodinterface.ViscosityInterface;
import neqsim.physicalproperties.system.PhysicalProperties;
import neqsim.thermo.phase.PhaseInterface;
import neqsim.thermo.phase.PhaseWaterIAPWS;

/**
 * WaterPhysicalProperties class.
 *
 * @author esol
 * @version $Id: $Id
 */
public class WaterPhysicalProperties extends LiquidPhysicalProperties {
  /** Serialization version UID. */
  private static final long serialVersionUID = 1000;

  /**
   * Constructor for WaterPhysicalProperties.
   *
   * @param phase a {@link neqsim.thermo.phase.PhaseInterface} object
   * @param binaryDiffusionCoefficientMethod a int
   * @param multicomponentDiffusionMethod a int
   */
  public WaterPhysicalProperties(PhaseInterface phase, int binaryDiffusionCoefficientMethod,
      int multicomponentDiffusionMethod) {
    this(phase, binaryDiffusionCoefficientMethod, multicomponentDiffusionMethod, waterConductivityFactory(phase),
        phase instanceof PhaseWaterIAPWS ? ReferenceWaterTransportProperties::new
            : properties -> new Water(properties, true),
        SiddiqiLucasMethod::new,
        phase instanceof PhaseWaterIAPWS ? ReferenceWaterTransportProperties::new : Density::new);
  }

  /**
   * Constructs water physical properties with subclass-supplied calculator factories.
   *
   * @param phase owning thermodynamic phase
   * @param binaryDiffusionCoefficientMethod binary diffusion method identifier
   * @param multicomponentDiffusionMethod multicomponent diffusion method identifier
   * @param conductivityFactory thermal conductivity calculator factory
   * @param viscosityFactory dynamic viscosity calculator factory
   * @param diffusivityFactory diffusivity calculator factory
   * @param densityFactory mass density calculator factory
   */
  protected WaterPhysicalProperties(PhaseInterface phase, int binaryDiffusionCoefficientMethod,
      int multicomponentDiffusionMethod, Function<PhysicalProperties, ConductivityInterface> conductivityFactory,
      Function<PhysicalProperties, ViscosityInterface> viscosityFactory,
      Function<PhysicalProperties, DiffusivityInterface> diffusivityFactory,
      Function<PhysicalProperties, DensityInterface> densityFactory) {
    super(phase, binaryDiffusionCoefficientMethod, multicomponentDiffusionMethod, conductivityFactory, viscosityFactory,
        diffusivityFactory, densityFactory);
  }

  /**
   * Selects the default water conductivity calculator factory for the given phase.
   *
   * @param phase owning phase
   * @return conductivity calculator factory
   */
  protected static Function<PhysicalProperties, ConductivityInterface> waterConductivityFactory(PhaseInterface phase) {
    return phase instanceof PhaseWaterIAPWS ? ReferenceWaterTransportProperties::new : Conductivity::new;
  }
}
