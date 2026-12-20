package neqsim.thermodynamicoperations.flashops;

import static neqsim.thermo.ThermodynamicModelSettings.phaseFractionMinimumLimit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import neqsim.thermo.phase.PhaseInterface;
import neqsim.thermo.phase.PhaseType;
import neqsim.thermo.system.SystemInterface;
import neqsim.thermodynamicoperations.ThermodynamicOperations;

/**
 * Temperature-pressure flash with fluid phases and one pure solid phase.
 *
 * <p>
 * The component solid-check flags select the allowed solids. Simultaneous precipitation of multiple selected components
 * is unsupported because the equilibrium equations and phase storage represent one pure solid.
 * </p>
 *
 * <p>
 * <b>Mathematical formulation and provenance:</b> At fixed fugacity coefficients, the inner phase-split problem
 * minimizes Michelsen's convex pure-solid multiphase objective {@code Q(beta)} over non-negative fluid phase fractions
 * ({@code beta_f >= 0}), after eliminating the pure-solid fraction {@code beta_s} analytically. Outer successive
 * substitution updates fluid compositions and fugacity coefficients until the active-set KKT conditions, solid-fluid
 * fugacity equality, and phase-fraction balance close. When active-set elimination leaves a single fluid carrier phase,
 * the solver reduces to a bracketed scalar solve of the pure-solid fugacity equality coupled to the non-solid material
 * balance.
 * </p>
 *
 * <p>
 * <b>Primary references:</b>
 * </p>
 * <ul>
 * <li>M. L. Michelsen (1994), "Calculation of multiphase equilibrium", <i>Computers &amp; Chemical Engineering</i>,
 * 18(7), 545–550, <a href="https://doi.org/10.1016/0098-1354(93)E0017-4">doi:10.1016/0098-1354(93)E0017-4</a>.</li>
 * <li>M. L. Michelsen and J. M. Mollerup (2007), <i>Thermodynamic Models: Fundamentals &amp; Computational Aspects</i>,
 * 2nd ed., Tie-Line Publications, ISBN 87-989961-3-4, Chapter 11 ("The Multiphase Isothermal Flash"), Section 11.1
 * (Eqs. 10–17, pp. 283–285), Section 11.2 ("Pure phases and solids", Eqs. 18–26, pp. 286–289), and pure-solid
 * solubility Eq. (151).</li>
 * <li>P. E. Gill and W. Murray (1974), "Newton-type methods for unconstrained and linearly constrained optimization",
 * <i>Mathematical Programming</i>, 7(1), 311–350,
 * <a href="https://doi.org/10.1007/BF01585529">doi:10.1007/BF01585529</a>; P. E. Gill, W. Murray, and M. H. Wright
 * (1981), <i>Practical Optimization</i>, Academic Press, Section 4.4.2.2 (pp. 108–111).</li>
 * <li>J. Nocedal and S. J. Wright (2006), <i>Numerical Optimization</i>, 2nd ed., Springer,
 * <a href="https://doi.org/10.1007/978-0-387-40065-5">doi:10.1007/978-0-387-40065-5</a>, Section 3.1 (Armijo condition
 * Eqs. 3.4/3.6a, pp. 33–37), Section 3.4 (Modified Cholesky Algorithm 3.4 &amp; Eqs. 3.48–3.50, pp. 52–54), and Section
 * 16.5 (Primal active-set Algorithm 16.3 &amp; Eqs. 16.41–16.42, pp. 468–477).</li>
 * <li>L. Armijo (1966), "Minimization of functions having Lipschitz continuous first partial derivatives", <i>Pacific
 * Journal of Mathematics</i>, 16(1), 1–3,
 * <a href="https://doi.org/10.2140/pjm.1966.16.1">doi:10.2140/pjm.1966.16.1</a>.</li>
 * </ul>
 *
 * @author Even Solbraa
 * @version $Id: $Id
 */
public class SolidFlash1 extends TPflash {
  /** Serialization version UID. */
  private static final long serialVersionUID = 1000;
  /** Logger object for class. */
  static Logger logger = LogManager.getLogger(SolidFlash1.class);
  private static final double SINGLE_FLUID_FUGACITY_TOLERANCE = 1.0e-10;
  private static final int SINGLE_FLUID_BRACKET_SAMPLES = 128;
  private static final int MAX_INNER_BETA_ITERATIONS = 100;
  private static final int MAX_OUTER_ITERATIONS = 100;
  private static final int MAX_LINE_SEARCH_STEPS = 20;
  private static final double INNER_GRADIENT_TOLERANCE = 1.0e-10;
  private static final double INNER_STEP_TOLERANCE = 1.0e-11;
  private static final double INNER_REACTIVATION_TOLERANCE = 1.0e-8;
  private static final double OUTER_REACTIVATION_TOLERANCE = 1.0e-6;
  private static final double OUTER_GRADIENT_TOLERANCE = 1.0e-9;
  private static final double OUTER_CLOSURE_TOLERANCE = 1.0e-8;
  private static final double ARMIJO_SLOPE = 1.0e-4;
  private static final double REACTIVATION_SEED_BETA = 1.0e-4;
  private static final double MAX_TRIAL_FLUID_BETA = 10.0;

  // SystemInterface clonedSystem;
  boolean multiPhaseTest = false;
  double[] dQdbeta;
  double[][] Qmatrix;
  double[] E;
  double Q = 0;
  int solidsNumber = 0;
  int solidIndex = 0;
  double totalSolidFrac = 0.0;
  int[] FluidPhaseActiveDescriptors; // 1 = active; 0 = inactive

  /**
   * Constructor for SolidFlash1.
   *
   * @param system a {@link neqsim.thermo.system.SystemInterface} object
   */
  public SolidFlash1(SystemInterface system) {
    super(system);
  }

  /**
   * calcMultiPhaseBeta.
   */
  public void calcMultiPhaseBeta() {
  }

  /**
   * Updates fluid-phase component mole fractions from the current {@code E} vector and fugacity coefficients.
   *
   * <p>
   * Implements Michelsen &amp; Mollerup (2007), Chapter 11, Eq. (14) (p. 284) and Section 11.2 (p. 289): {@code x_{i,f}
   * = z_i / (E_i * phi_{i,f})} for non-solid components {@code i != s}, and {@code x_{s,f} = phi_s^solid / phi_{s,f}}
   * for the pure-solid-forming component {@code s}.
   * </p>
   */
  public void setXY() {
    int fluidPhases = system.getNumberOfPhases() - solidsNumber;
    int numComponents = system.getPhases()[0].getNumberOfComponents();
    double solidPhi = system.getPhase(PhaseType.SOLID).getComponent(solidIndex).getFugacityCoefficient();
    for (int k = 0; k < fluidPhases; k++) {
      for (int i = 0; i < numComponents; i++) {
        if (i != solidIndex) {
          double feedFraction = system.getPhase(0).getComponent(i).getz();
          if (feedFraction <= 0.0 || E == null || !(E[i] > 0.0)) {
            system.getPhase(k).getComponent(i).setx(0.0);
          } else {
            system.getPhase(k).getComponent(i)
                .setx(feedFraction / E[i] / system.getPhase(k).getComponent(i).getFugacityCoefficient());
          }
        } else {
          system.getPhase(k).getComponent(i)
              .setx(solidPhi / system.getPhase(k).getComponent(i).getFugacityCoefficient());
        }
      }
    }
  }

  /**
   * checkX.
   */
  public void checkX() {
    for (int k = 0; k < system.getNumberOfPhases() - 1; k++) {
      double x = 0.0;
      for (int i = 0; i < system.getPhases()[0].getNumberOfComponents(); i++) {
        x += system.getPhase(k).getComponent(i).getx();
      }
      // logger.info("x tot " + x + " PHASE " + k);
      if (x < 1.0 - 1e-6) {
        // logger.info("removing phase " + k);
        system.setBeta(system.getNumberOfPhases() - 2, system.getBeta(system.getNumberOfPhases() - 1));
        system.setBeta(0, 1.0 - system.getBeta(system.getNumberOfPhases() - 1));
        system.setNumberOfPhases(system.getNumberOfPhases() - 1);
        system.setPhaseIndex(system.getNumberOfPhases() - 1, 3);
        system.init(1);
        calcE();
        setXY();
        return;
      }
    }
  }

  /**
   * Computes Michelsen's denominator {@code E_i = sum_f beta_f / phi_{i,f}} over active fluid phases.
   *
   * <p>
   * Implements Michelsen &amp; Mollerup (2007), Chapter 11, Eq. (11) (p. 283) and Section 11.2 (p. 288) (see also
   * Michelsen 1994, <a href="https://doi.org/10.1016/0098-1354(93)E0017-4">doi:10.1016/0098-1354(93)E0017-4</a>).
   * Inactive fluid phases ({@code beta_f = 0}) are excluded so {@code E_i} stays consistent with the active-set
   * objective {@link #calcQ()}.
   * </p>
   */
  public void calcE() {
    int numComponents = system.getPhases()[0].getNumberOfComponents();
    int fluidPhases = system.getNumberOfPhases() - solidsNumber;
    E = new double[numComponents];

    for (int i = 0; i < numComponents; i++) {
      E[i] = 0.0;
      for (int k = 0; k < fluidPhases; k++) {
        if (isFluidPhaseActive(k)) {
          E[i] += system.getBeta(k) / system.getPhase(k).getComponent(i).getFugacityCoefficient();
        }
      }
    }
  }

  /**
   * Evaluates Michelsen's reduced pure-solid multiphase objective {@code Q(beta)} over the active fluid phases.
   *
   * <p>
   * After eliminating {@code beta_s} via Eq. (21)/(23), implements Michelsen &amp; Mollerup (2007), Chapter 11, Section
   * 11.2, Eqs. (22) and (24) (pp. 287–288): {@code Q(beta) = sum_f beta_f * (1 - phi_s^solid / phi_{s,f}) + z_s * (1 -
   * ln(z_s / phi_s^solid)) - sum_{i != s} z_i * ln(E_i)}, where {@code z_s * (1 - ln(z_s / phi_s^solid))} is
   * algebraically identical to Eq. (22)'s {@code z_s - z_s * ln(z_s / phi_{ss})}.
   * </p>
   *
   * @return objective value {@code Q}
   */
  public double calcQ() {
    int fluidPhases = system.getNumberOfPhases() - solidsNumber;
    Q = 0.0;
    double betaTotal = 0.0;
    dQdbeta = new double[fluidPhases];
    Qmatrix = new double[fluidPhases][fluidPhases];

    for (int k = 0; k < fluidPhases; k++) {
      if (isFluidPhaseActive(k)) {
        betaTotal += system.getBeta(k);
      }
    }

    Q = betaTotal;
    for (int i = 0; i < system.getPhases()[0].getNumberOfComponents(); i++) {
      if (i != solidIndex) {
        double z = system.getPhase(0).getComponent(i).getz();
        if (z > 0.0) {
          Q -= Math.log(E[i]) * z;
        }
      }
    }
    for (int i = 0; i < solidsNumber; i++) {
      double solidPhi = system.getPhase(PhaseType.SOLID).getComponent(solidIndex).getFugacityCoefficient();
      double solidZ = system.getPhase(0).getComponent(solidIndex).getz();
      if (solidZ > 0.0) {
        Q += solidZ * (1.0 - Math.log(solidZ / solidPhi));
      }
      for (int j = 0; j < fluidPhases; j++) {
        if (isFluidPhaseActive(j)) {
          Q -= system.getBeta(j) * solidPhi / system.getPhase(j).getComponent(solidIndex).getFugacityCoefficient();
        }
      }
    }
    return Q;
  }

  /**
   * Computes the gradient {@code g_f = dQ/dbeta_f} for every fluid phase, including inactive phases for KKT optimality
   * checks.
   *
   * <p>
   * Implements Michelsen &amp; Mollerup (2007), Chapter 11, Section 11.2, Eq. (25) (p. 288): {@code g_f = 1 -
   * phi_s^solid / phi_{s,f} - sum_{i != s} z_i / (E_i * phi_{i,f}) = 1 - sum_i x_{i,f}}. At a bound- constrained
   * minimum over {@code beta_f >= 0}, the KKT conditions (Chapter 11, Eq. 12, p. 283) require {@code g_f = 0} for
   * active phases ({@code beta_f > 0}) and {@code g_f >= 0} for inactive phases ({@code beta_f = 0}).
   * </p>
   */
  public void calcQbeta() {
    int fluidPhases = system.getNumberOfPhases() - solidsNumber;
    if (dQdbeta == null || dQdbeta.length != fluidPhases) {
      dQdbeta = new double[fluidPhases];
    }
    int numComponents = system.getPhases()[0].getNumberOfComponents();
    double solidPhi = system.getPhase(PhaseType.SOLID).getComponent(solidIndex).getFugacityCoefficient();
    for (int k = 0; k < fluidPhases; k++) {
      dQdbeta[k] = 1.0;
      for (int i = 0; i < numComponents; i++) {
        if (i == solidIndex) {
          dQdbeta[k] -= solidPhi / system.getPhase(k).getComponent(solidIndex).getFugacityCoefficient();
        } else {
          double z = system.getPhase(0).getComponent(i).getz();
          if (z > 0.0) {
            dQdbeta[k] -= z / E[i] / system.getPhase(k).getComponent(i).getFugacityCoefficient();
          }
        }
      }
    }
  }

  /**
   * Assembles the symmetric gradient and positive-semidefinite Hessian of {@code Q(beta)} over the active fluid phases.
   *
   * <p>
   * Implements Michelsen &amp; Mollerup (2007), Chapter 11, Section 11.2, Eq. (26) (p. 288) (cf. Eq. 17, p. 284):
   * {@code H_{fk} = d^2 Q / (dbeta_f dbeta_k) = sum_{i != s} z_i / (E_i^2 * phi_{i,f} * phi_{i,k})}. Because {@code H}
   * is a sum of at most {@code N_nonSolid} rank-1 outer products, {@code rank(H) <= N_nonSolid}; it is structurally
   * singular whenever active fluid phases exceed non-solid components (Chapter 11, p. 284). Inactive phases are masked
   * by zeroing their gradient entries and off-diagonal rows/columns with unit diagonal (Chapter 11, Section 11.1, Step
   * iv, p. 285).
   * </p>
   */
  public void calcGradientAndHesian() {
    int fluidPhases = system.getNumberOfPhases() - solidsNumber;
    int numComponents = system.getPhases()[0].getNumberOfComponents();
    Qmatrix = new double[fluidPhases][fluidPhases];
    dQdbeta = new double[fluidPhases];

    calcQbeta();

    for (int i = 0; i < fluidPhases; i++) {
      if (!isFluidPhaseActive(i)) {
        continue;
      }
      for (int j = i; j < fluidPhases; j++) {
        if (!isFluidPhaseActive(j)) {
          continue;
        }
        double sum = 0.0;
        for (int k = 0; k < numComponents; k++) {
          if (k != solidIndex) {
            double z = system.getPhase(0).getComponent(k).getz();
            if (z > 0.0) {
              sum += z / (E[k] * E[k] * system.getPhase(j).getComponent(k).getFugacityCoefficient()
                  * system.getPhase(i).getComponent(k).getFugacityCoefficient());
            }
          }
        }
        Qmatrix[i][j] = sum;
        Qmatrix[j][i] = sum;
      }
    }

    for (int i = 0; i < fluidPhases; i++) {
      if (!isFluidPhaseActive(i)) {
        dQdbeta[i] = 0.0;
        for (int j = 0; j < fluidPhases; j++) {
          Qmatrix[i][j] = 0.0;
          Qmatrix[j][i] = 0.0;
        }
        Qmatrix[i][i] = 1.0;
      }
    }
  }

  /**
   * Minimizes Michelsen's convex objective {@code Q(beta)} over non-negative fluid phase fractions
   * ({@code beta_f >= 0}) using an active-set modified-Cholesky method with exact step-to-boundary and Armijo
   * backtracking.
   *
   * <p>
   * Follows Michelsen &amp; Mollerup (2007), Chapter 11, Section 11.2, Steps (i)–(v) (pp. 288–289), coupled with
   * standard bound-constrained optimization rules from Nocedal &amp; Wright (2006):
   * </p>
   * <ul>
   * <li><b>Search direction:</b> closed-form optimum when one fluid phase is active
   * ({@link #solveSingleActivePhaseBeta(int)}), otherwise diagonally equilibrated Gill–Murray–Wright modified Cholesky
   * descent ({@link #solveModifiedCholeskyDescent(double[][], double[])}; Nocedal &amp; Wright §3.4, Algorithm
   * 3.4).</li>
   * <li><b>Blocking step-to-boundary:</b> {@code alpha_max = min(1, min_{p_r < 0} (-beta_r / p_r))} so at most one
   * active phase hits {@code beta = 0} per step (Nocedal &amp; Wright §16.5, Eq. 16.41 &amp; Algorithm 16.3, p. 469;
   * Michelsen &amp; Mollerup §11.2, Step iii).</li>
   * <li><b>Line search:</b> halving backtracking {@code alpha <- alpha / 2} checking Armijo sufficient decrease
   * {@code Q(beta + alpha*p) <= Q(beta) + c_1 * alpha * g^T * p} with {@code c_1 = 1e-4} on freshly evaluated
   * {@code E(beta_trial)} and {@code Q(beta_trial)} (Armijo 1966, Corollary 2, Eq. 2,
   * <a href="https://doi.org/10.2140/pjm.1966.16.1">doi:10.2140/pjm.1966.16.1</a>; Nocedal &amp; Wright §3.1, Eqs.
   * 3.4/3.6a, pp. 33–37; Michelsen &amp; Mollerup §11.2, Step iv).</li>
   * <li><b>KKT reactivation:</b> once converged on the working set, reactivates at most one inactive phase with the
   * most negative multiplier {@code g_k < -tol} (Michelsen &amp; Mollerup §11.1–11.2, Step v; Nocedal &amp; Wright
   * §16.5, Algorithm 16.3).</li>
   * </ul>
   *
   * <p>
   * <b>NeqSim safeguards:</b> falls back to steepest descent ({@code p = -g}) if numerical error yields
   * {@code g^T * p >= 0}; caps trial fluid fractions at {@code MAX_TRIAL_FLUID_BETA = 10.0} when early fugacities
   * temporarily give {@code phi_s^solid / phi_{s,f} >= 1}; adds a {@code 1e-12} floating-point cushion to the Armijo
   * test near the minimum; and bounds per-phase reactivations to prevent active-set cycling.
   * </p>
   */
  public void solveBeta() {
    int fluidPhases = system.getNumberOfPhases() - solidsNumber;
    if (fluidPhases <= 0) {
      return;
    }
    ensureActiveDescriptors(fluidPhases);

    double[] betas = new double[fluidPhases];
    int[] reactivations = new int[fluidPhases];
    for (int k = 0; k < fluidPhases; k++) {
      betas[k] = isFluidPhaseActive(k) ? Math.max(system.getBeta(k), phaseFractionMinimumLimit) : 0.0;
    }

    for (int iter = 0; iter < MAX_INNER_BETA_ITERATIONS; iter++) {
      applyTrialBetas(betas);
      calcE();
      double qOld = calcQ();
      calcGradientAndHesian();

      int[] activeIndices = activeFluidPhaseIndices(fluidPhases);
      int activeCount = activeIndices.length;
      if (activeCount == 0) {
        return;
      }

      if (activeCount == 1) {
        int activePhase = activeIndices[0];
        betas[activePhase] = solveSingleActivePhaseBeta(activePhase);
        applyTrialBetas(betas);
        calcE();
        calcQbeta();
        if (!reactivateMostNegativeInactivePhase(betas, reactivations, INNER_REACTIVATION_TOLERANCE)) {
          return;
        }
        continue;
      }

      double maxActiveGradient = 0.0;
      for (int r = 0; r < activeCount; r++) {
        maxActiveGradient = Math.max(maxActiveGradient, Math.abs(dQdbeta[activeIndices[r]]));
      }
      if (maxActiveGradient <= INNER_GRADIENT_TOLERANCE) {
        calcQbeta();
        if (!reactivateMostNegativeInactivePhase(betas, reactivations, INNER_REACTIVATION_TOLERANCE)) {
          return;
        }
        continue;
      }

      double[][] subHessian = new double[activeCount][activeCount];
      double[] subGradient = new double[activeCount];
      for (int r = 0; r < activeCount; r++) {
        int pr = activeIndices[r];
        subGradient[r] = dQdbeta[pr];
        for (int c = 0; c < activeCount; c++) {
          subHessian[r][c] = Qmatrix[pr][activeIndices[c]];
        }
      }

      double[] step = solveModifiedCholeskyDescent(subHessian, subGradient);
      double directionalDerivative = 0.0;
      for (int r = 0; r < activeCount; r++) {
        directionalDerivative += subGradient[r] * step[r];
      }
      if (!Double.isFinite(directionalDerivative) || directionalDerivative >= 0.0) {
        directionalDerivative = 0.0;
        for (int r = 0; r < activeCount; r++) {
          step[r] = -subGradient[r];
          directionalDerivative += subGradient[r] * step[r];
        }
      }
      double maxRelStep = 0.0;
      for (int r = 0; r < activeCount; r++) {
        int phase = activeIndices[r];
        double denom = Math.max(betas[phase], phaseFractionMinimumLimit);
        maxRelStep = Math.max(maxRelStep, Math.abs(step[r]) / denom);
      }
      if (!(maxRelStep > INNER_STEP_TOLERANCE)) {
        calcQbeta();
        if (!reactivateMostNegativeInactivePhase(betas, reactivations, INNER_REACTIVATION_TOLERANCE)) {
          return;
        }
        continue;
      }

      // Exact step-to-boundary for beta_r >= 0 (Nocedal & Wright 2006, Eq. 16.41; Michelsen & Mollerup 2007, Ch. 11
      // §11.2 Step iii).
      double alphaMax = 1.0;
      int blockingSubIndex = -1;
      for (int r = 0; r < activeCount; r++) {
        if (step[r] < 0.0) {
          double ratio = -betas[activeIndices[r]] / step[r];
          if (ratio < alphaMax) {
            alphaMax = ratio;
            blockingSubIndex = r;
          }
        }
      }
      // NeqSim safeguard: bound trial fluid beta if an early fugacity gives 1 - phi_s^solid / phi_{s,f} <= 0.
      for (int r = 0; r < activeCount; r++) {
        if (step[r] > 0.0) {
          double room = MAX_TRIAL_FLUID_BETA - betas[activeIndices[r]];
          if (room <= 0.0) {
            alphaMax = Math.min(alphaMax, 0.0);
          } else {
            double upperRatio = room / step[r];
            if (upperRatio < alphaMax) {
              alphaMax = upperRatio;
              blockingSubIndex = -1;
            }
          }
        }
      }

      boolean accepted = false;
      double alpha = alphaMax;
      for (int ls = 0; ls < MAX_LINE_SEARCH_STEPS && alpha > 0.0; ls++) {
        boolean hittingBoundary = blockingSubIndex >= 0 && ls == 0;
        double[] trialBetas = betas.clone();
        boolean[] trialActive = new boolean[fluidPhases];
        for (int k = 0; k < fluidPhases; k++) {
          trialActive[k] = isFluidPhaseActive(k);
        }
        int activeRemaining = 0;
        for (int r = 0; r < activeCount; r++) {
          int phase = activeIndices[r];
          if (hittingBoundary && r == blockingSubIndex) {
            trialBetas[phase] = 0.0;
            trialActive[phase] = false;
          } else {
            double next = betas[phase] + alpha * step[r];
            if (next <= phaseFractionMinimumLimit) {
              trialBetas[phase] = 0.0;
              trialActive[phase] = false;
            } else {
              trialBetas[phase] = next;
              activeRemaining++;
            }
          }
        }
        if (activeRemaining == 0) {
          alpha *= 0.5;
          continue;
        }
        double qTrial = evaluateTrialQ(trialBetas, trialActive);
        // Armijo sufficient decrease (Armijo 1966, Cor. 2 Eq. 2; Nocedal & Wright 2006, Eq. 3.4) with a 1e-12
        // floating-point cushion near convergence.
        if (Double.isFinite(qTrial) && qTrial <= qOld + ARMIJO_SLOPE * alpha * directionalDerivative + 1.0e-12) {
          for (int k = 0; k < fluidPhases; k++) {
            betas[k] = trialBetas[k];
            FluidPhaseActiveDescriptors[k] = trialActive[k] ? 1 : 0;
          }
          accepted = true;
          break;
        }
        alpha *= 0.5;
      }

      if (!accepted) {
        return;
      }
    }
    applyTrialBetas(betas);
  }

  /**
   * checkGibbs.
   */
  public void checkGibbs() {
    double gibbs1 = 0;
    double gibbs2 = 0;
    for (int i = 0; i < system.getNumberOfPhases() - 1; i++) {
      system.setPhaseType(i, PhaseType.LIQUID);
      system.init(1);
      gibbs1 = system.getPhase(i).getGibbsEnergy();
      system.setPhaseType(i, PhaseType.GAS);
      system.init(1);
      gibbs2 = system.getPhase(i).getGibbsEnergy();
      if (gibbs1 < gibbs2) {
        system.setPhaseType(i, PhaseType.LIQUID);
      } else {
        system.setPhaseType(i, PhaseType.GAS);
      }
      system.init(1);
    }
  }

  /**
   * Calculates and applies the pure-solid phase fraction from the active fluid phases' solid-component fugacities.
   *
   * <p>
   * Implements Michelsen &amp; Mollerup (2007), Chapter 11, Section 11.2, Eqs. (21) and (23) (p. 287): {@code beta_s =
   * z_s - sum_f beta_f * (phi_s^solid / phi_{s,f})}.
   * </p>
   *
   * @return calculated solid phase fraction
   */
  public double calcSolidBeta() {
    double tempVar = system.getPhase(0).getComponents()[solidIndex].getz();
    double solidPhi = system.getPhase(PhaseType.SOLID).getComponent(solidIndex).getFugacityCoefficient();
    for (int i = 0; i < system.getNumberOfPhases() - solidsNumber; i++) {
      if (isFluidPhaseActive(i)) {
        tempVar -= system.getBeta(i) * solidPhi / system.getPhase(i).getComponent(solidIndex).getFugacityCoefficient();
      }
    }
    if (tempVar > 0 && tempVar < 1.0) {
      system.setBeta(system.getNumberOfPhases() - 1, tempVar);
    }
    return tempVar;
  }

  /** {@inheritDoc} */
  @Override
  public void run() {
    solidsNumber = 0;
    totalSolidFrac = 0.0;

    ThermodynamicOperations ops = new ThermodynamicOperations(system);
    if (!system.doSolidPhaseCheck()) {
      system.setSolidPhaseCheck(true);
    }
    boolean[] selectedSolids = new boolean[system.getNumberOfComponents()];
    for (int i = 0; i < system.getNumberOfComponents(); i++) {
      selectedSolids[i] = system.getPhase(0).getComponent(i).doSolidCheck();
    }
    // Nested multiphase refinements also inspect the system flag, so the operation flag alone is insufficient.
    system.setSolidPhaseCheck(false);
    try {
      ops.TPflash(false);
    } finally {
      system.setSolidPhaseCheck(true);
      // Newly activated phase buffers must inherit the same selection as the feed phase.
      for (PhaseInterface phase : system.getPhases()) {
        if (phase != null) {
          for (int i = 0; i < selectedSolids.length; i++) {
            phase.getComponent(i).setSolidCheck(selectedSolids[i]);
          }
        }
      }
    }

    FluidPhaseActiveDescriptors = new int[system.getNumberOfPhases()];
    for (int i = 0; i < FluidPhaseActiveDescriptors.length; i++) {
      FluidPhaseActiveDescriptors[i] = 1;
    }

    if (checkAndAddSolidPhase() == 0) {
      system.init(1);
      return;
    }
    if (system.getPhase(0).getNumberOfComponents() == 1) {
      system.init(1);
      if (system.getPhase(0).getFugacity(0) > system.getPhase(PhaseType.SOLID).getFugacity(0)) {
        system.setPhaseIndex(0, 3);
      }
      system.setBeta(0, 1.0);
      system.setNumberOfPhases(1);
      system.init(1);
      return;
    }
    if (system.getNumberOfPhases() - solidsNumber == 1) {
      if (removeSubResolutionOrUndersaturatedSolid()) {
        solidsNumber = 0;
        totalSolidFrac = 0.0;
        system.init(1);
        return;
      }
      solveSingleFluidPhase();
      system.init(1);
      return;
    }

    int fluidPhases = system.getNumberOfPhases() - solidsNumber;
    int[] outerReactivations = new int[fluidPhases];
    double oldBeta = 0.0;
    double beta = 0.0;
    for (int iter = 0; iter < MAX_OUTER_ITERATIONS; iter++) {
      oldBeta = beta;
      this.solveBeta();
      calcE();
      setXY();
      normalizeFluidCompositions();
      system.init(1);
      calcE();
      calcQbeta();
      beta = calcSolidBeta();

      if (reactivateOuterInactivePhase(outerReactivations)) {
        continue;
      }

      int activeFluidCount = countActiveFluidPhases(fluidPhases);
      if (activeFluidCount <= 1) {
        break;
      }

      boolean solidBetaConverged = Double.isFinite(beta) && beta > 0.0 && beta < 1.0
          && Math.abs(beta - oldBeta) <= OUTER_CLOSURE_TOLERANCE * Math.max(1.0, Math.abs(beta));
      if (solidBetaConverged && maxActiveGradientNorm(fluidPhases) <= OUTER_GRADIENT_TOLERANCE
          && maxActiveSolidFugacityResidual(fluidPhases) <= OUTER_CLOSURE_TOLERANCE
          && Math.abs(sumActiveFluidBetas(fluidPhases) + beta - 1.0) <= OUTER_CLOSURE_TOLERANCE) {
        break;
      }
    }

    retainCarrierPhaseIfAllDeactivated();
    for (int i = system.getNumberOfPhases() - solidsNumber - 1; i >= 0; i--) {
      if (FluidPhaseActiveDescriptors[i] == 0) {
        int removedPhaseIndex = system.getPhaseIndex(i);
        system.deleteFluidPhase(i);
        // Keep the removed buffer addressable by phaseToSystem and subsequent flashes.
        system.setPhaseIndex(system.getNumberOfPhases(), removedPhaseIndex);
      }
    }
    if (system.getNumberOfPhases() - solidsNumber == 1) {
      if (removeSubResolutionOrUndersaturatedSolid()) {
        solidsNumber = 0;
        totalSolidFrac = 0.0;
        system.init(1);
        return;
      }
      solveSingleFluidPhase();
    }
    system.init(1);
  }

  /**
   * Ensures the active-phase descriptor array covers every fluid phase.
   *
   * @param fluidPhases number of candidate fluid phases
   */
  private void ensureActiveDescriptors(int fluidPhases) {
    if (FluidPhaseActiveDescriptors == null || FluidPhaseActiveDescriptors.length < fluidPhases) {
      FluidPhaseActiveDescriptors = new int[system.getNumberOfPhases()];
      for (int i = 0; i < FluidPhaseActiveDescriptors.length; i++) {
        FluidPhaseActiveDescriptors[i] = 1;
      }
    }
  }

  /**
   * Checks whether a candidate fluid phase is active in the current active set.
   *
   * @param phaseIndex fluid phase index
   * @return true if the phase is active
   */
  private boolean isFluidPhaseActive(int phaseIndex) {
    return FluidPhaseActiveDescriptors == null || phaseIndex >= FluidPhaseActiveDescriptors.length
        || FluidPhaseActiveDescriptors[phaseIndex] == 1;
  }

  /**
   * Collects the indices of currently active fluid phases.
   *
   * @param fluidPhases number of candidate fluid phases
   * @return array of active fluid phase indices in ascending order
   */
  private int[] activeFluidPhaseIndices(int fluidPhases) {
    int count = countActiveFluidPhases(fluidPhases);
    int[] indices = new int[count];
    int pos = 0;
    for (int k = 0; k < fluidPhases; k++) {
      if (isFluidPhaseActive(k)) {
        indices[pos++] = k;
      }
    }
    return indices;
  }

  /**
   * Counts the currently active fluid phases.
   *
   * @param fluidPhases number of candidate fluid phases
   * @return active fluid phase count
   */
  private int countActiveFluidPhases(int fluidPhases) {
    int count = 0;
    for (int k = 0; k < fluidPhases; k++) {
      if (isFluidPhaseActive(k)) {
        count++;
      }
    }
    return count;
  }

  /**
   * Writes trial phase fractions to the system, keeping inactive storage slots above zero for EOS initialization.
   *
   * @param betas trial fluid phase fractions (zero for inactive phases)
   */
  private void applyTrialBetas(double[] betas) {
    for (int k = 0; k < betas.length; k++) {
      if (isFluidPhaseActive(k)) {
        system.setBeta(k, Math.max(betas[k], phaseFractionMinimumLimit));
      } else {
        system.setBeta(k, phaseFractionMinimumLimit);
      }
    }
  }

  /**
   * Solves the exact closed-form single-active-fluid-phase {@code Q(beta)} optimum at fixed fugacity coefficients.
   *
   * <p>
   * Direct specialization of Michelsen &amp; Mollerup (2007), Chapter 11, Section 11.2, Eq. (25) (p. 288): with only
   * one active fluid phase {@code f}, {@code E_i = beta_f / phi_{i,f}} for all {@code i != s}, so {@code g_f = 1 -
   * phi_s^solid / phi_{s,f} - (1 - z_s) / beta_f = 0}, yielding the exact root {@code beta_f* = (1 - z_s) / (1 -
   * phi_s^solid / phi_{s,f})}, clamped to {@code [phaseFractionMinimumLimit, 1 - phaseFractionMinimumLimit]}.
   * </p>
   *
   * @param phaseIndex sole active fluid phase index
   * @return optimal bounded fluid phase fraction
   */
  private double solveSingleActivePhaseBeta(int phaseIndex) {
    double solidZ = system.getPhase(0).getComponent(solidIndex).getz();
    double solidPhi = system.getPhase(PhaseType.SOLID).getComponent(solidIndex).getFugacityCoefficient();
    double fluidSolidPhi = system.getPhase(phaseIndex).getComponent(solidIndex).getFugacityCoefficient();
    double nonSolidFluidFraction = 1.0 - solidPhi / fluidSolidPhi;
    if (!Double.isFinite(nonSolidFluidFraction) || nonSolidFluidFraction <= 0.0) {
      return 1.0 - phaseFractionMinimumLimit;
    }
    double optimalBeta = (1.0 - solidZ) / nonSolidFluidFraction;
    if (!Double.isFinite(optimalBeta) || optimalBeta >= 1.0 - phaseFractionMinimumLimit) {
      return 1.0 - phaseFractionMinimumLimit;
    }
    return Math.max(optimalBeta, phaseFractionMinimumLimit);
  }

  /**
   * Computes a guaranteed descent direction {@code p = -(H + D)^(-1) g} for a symmetric positive-semidefinite active
   * Hessian via diagonally equilibrated Gill–Murray–Wright modified Cholesky factorization.
   *
   * <p>
   * Implements the modified {@code L * Delta * L^T} Cholesky factorization of Gill &amp; Murray (1974,
   * <a href="https://doi.org/10.1007/BF01585529">doi:10.1007/BF01585529</a>), Gill, Murray &amp; Wright (1981,
   * <i>Practical Optimization</i>, Section 4.4.2.2, pp. 108–111), and Nocedal &amp; Wright (2006, Section 3.4,
   * Algorithm 3.4 &amp; Eqs. 3.48–3.50, pp. 52–54): {@code nu = max(1, sqrt(n^2 - 1))},
   * {@code beta^2 = max(gamma, xi / nu, u)}, and {@code d_j = max(|c_jj|, (theta_j / beta)^2, delta)} with
   * {@code theta_j = max_{i > j} |c_ij|}.
   * </p>
   *
   * <p>
   * <b>NeqSim adaptations:</b>
   * </p>
   * <ul>
   * <li><i>Diagonal equilibration:</i> scales {@code H_tilde = S H S} with {@code S = diag(1 / sqrt(H_ii))} before
   * factorization so {@code gamma = 1} on positive diagonals and pivot bounds are invariant to phase-fraction scale
   * disparities (e.g., trace liquid alongside bulk gas).</li>
   * <li><i>No symmetric pivoting:</i> omitted because the active fluid phase count {@code n} is small (typically 2–3)
   * and equilibration already normalizes all positive diagonals to unity.</li>
   * <li><i>Elevated pivot floor:</i> uses {@code delta = max(1e-8 * gamma, 1e-12)} instead of machine epsilon {@code u}
   * (replacing Michelsen &amp; Mollerup's unscaled {@code +1e-10} diagonal shift on p. 285, Step ii) so structurally
   * rank-deficient Hessians ({@code rank(H) <= N_nonSolid}) produce deterministic, well-conditioned descent steps
   * without perturbing strictly positive-definite Hessians ({@code D = 0}).</li>
   * </ul>
   *
   * @param hessian symmetric positive-semidefinite active Hessian
   * @param gradient active gradient vector
   * @return descent direction {@code p} satisfying {@code g^T p <= 0}
   */
  private static double[] solveModifiedCholeskyDescent(double[][] hessian, double[] gradient) {
    int n = gradient.length;
    double[] scale = new double[n];
    for (int i = 0; i < n; i++) {
      double diagVal = hessian[i][i];
      scale[i] = (Double.isFinite(diagVal) && diagVal > 0.0) ? (1.0 / Math.sqrt(diagVal)) : 1.0;
    }

    double[][] scaledH = new double[n][n];
    double[] scaledG = new double[n];
    double maxDiag = 0.0;
    double maxOffDiag = 0.0;
    for (int i = 0; i < n; i++) {
      scaledG[i] = scale[i] * gradient[i];
      for (int j = 0; j < n; j++) {
        double sym = 0.5 * (hessian[i][j] + hessian[j][i]);
        scaledH[i][j] = scale[i] * sym * scale[j];
      }
      maxDiag = Math.max(maxDiag, Math.abs(scaledH[i][i]));
      for (int j = i + 1; j < n; j++) {
        maxOffDiag = Math.max(maxOffDiag, Math.abs(scaledH[i][j]));
      }
    }

    // Gill, Murray & Wright (1981), Section 4.4.2.2 (p. 110): nu = max(1, sqrt(n^2 - 1)),
    // beta^2 = max(gamma, xi / nu, u); elevated delta = max(1e-8 * gamma, 1e-12) bounds nullspace curvature.
    double nu = Math.max(1.0, Math.sqrt(Math.max(1.0, (double) n * n - 1.0)));
    double betaSq = Math.max(Math.max(maxDiag, maxOffDiag / nu), 1.0e-15);
    double minPivot = Math.max(1.0e-8 * maxDiag, 1.0e-12);

    double[][] lower = new double[n][n];
    double[] diag = new double[n];
    for (int i = 0; i < n; i++) {
      lower[i][i] = 1.0;
    }

    for (int j = 0; j < n; j++) {
      double cjj = scaledH[j][j];
      for (int s = 0; s < j; s++) {
        cjj -= diag[s] * lower[j][s] * lower[j][s];
      }
      double theta = 0.0;
      double[] col = new double[n];
      for (int i = j + 1; i < n; i++) {
        double cij = scaledH[i][j];
        for (int s = 0; s < j; s++) {
          cij -= diag[s] * lower[i][s] * lower[j][s];
        }
        col[i] = cij;
        theta = Math.max(theta, Math.abs(cij));
      }
      // Nocedal & Wright (2006), Eq. (3.49): d_j = max(|c_jj|, (theta_j / beta)^2, delta).
      double pivot = Math.max(Math.abs(cjj), Math.max((theta * theta) / betaSq, minPivot));
      diag[j] = pivot;
      for (int i = j + 1; i < n; i++) {
        lower[i][j] = col[i] / pivot;
      }
    }

    // Solve L * y = -scaledG
    double[] y = new double[n];
    for (int i = 0; i < n; i++) {
      double sum = -scaledG[i];
      for (int s = 0; s < i; s++) {
        sum -= lower[i][s] * y[s];
      }
      y[i] = sum;
    }
    // Solve Delta * L^T * scaledStep = y, then unscale p = S * scaledStep.
    double[] step = new double[n];
    for (int i = n - 1; i >= 0; i--) {
      double sum = y[i] / diag[i];
      for (int s = i + 1; s < n; s++) {
        sum -= lower[s][i] * step[s];
      }
      step[i] = sum;
    }
    for (int i = 0; i < n; i++) {
      step[i] *= scale[i];
    }
    return step;
  }

  /**
   * Evaluates {@code Q(beta)} for a candidate trial state without mutating system state, recomputing {@code E} fresh.
   *
   * <p>
   * Implements the trial objective evaluation in Michelsen &amp; Mollerup (2007), Chapter 11, Section 11.2, Eqs. (22),
   * (24) and Step (iv) (pp. 287–288).
   * </p>
   *
   * @param trialBetas candidate fluid phase fractions
   * @param trialActive candidate active-phase flags
   * @return exact {@code Q} value, or {@link Double#POSITIVE_INFINITY} if any active non-solid component vanishes
   */
  private double evaluateTrialQ(double[] trialBetas, boolean[] trialActive) {
    int fluidPhases = trialBetas.length;
    int numComponents = system.getPhases()[0].getNumberOfComponents();
    double qVal = 0.0;
    for (int k = 0; k < fluidPhases; k++) {
      if (trialActive[k]) {
        qVal += trialBetas[k];
      }
    }
    for (int i = 0; i < numComponents; i++) {
      if (i == solidIndex) {
        continue;
      }
      double z = system.getPhase(0).getComponent(i).getz();
      if (z <= 0.0) {
        continue;
      }
      double ei = 0.0;
      for (int k = 0; k < fluidPhases; k++) {
        if (trialActive[k]) {
          ei += trialBetas[k] / system.getPhase(k).getComponent(i).getFugacityCoefficient();
        }
      }
      if (!(ei > 0.0) || !Double.isFinite(ei)) {
        return Double.POSITIVE_INFINITY;
      }
      qVal -= Math.log(ei) * z;
    }
    double solidPhi = system.getPhase(PhaseType.SOLID).getComponent(solidIndex).getFugacityCoefficient();
    double solidZ = system.getPhase(0).getComponent(solidIndex).getz();
    for (int s = 0; s < solidsNumber; s++) {
      if (solidZ > 0.0) {
        qVal += solidZ * (1.0 - Math.log(solidZ / solidPhi));
      }
      for (int k = 0; k < fluidPhases; k++) {
        if (trialActive[k]) {
          qVal -= trialBetas[k] * solidPhi / system.getPhase(k).getComponent(solidIndex).getFugacityCoefficient();
        }
      }
    }
    return qVal;
  }

  /**
   * Reactivates the inactive fluid phase with the most negative KKT multiplier {@code dQ/dbeta_k}, if any.
   *
   * <p>
   * Follows Michelsen &amp; Mollerup (2007), Chapter 11, Section 11.1 Step (v) (p. 285) and Section 11.2 Step (v) (p.
   * 288) — reactivating at most one phase at a time — and Nocedal &amp; Wright (2006), Section 16.5, Algorithm 16.3 (p.
   * 472, dropping the constraint with the most negative multiplier {@code g_k < 0}). The reactivation seed
   * ({@code REACTIVATION_SEED_BETA}) and per-phase cap (at most 2 inner reactivations) are NeqSim safeguards against
   * cycling.
   * </p>
   *
   * @param betas inner beta vector to seed upon reactivation
   * @param reactivations per-phase reactivation counter
   * @param tolerance negative-gradient threshold required to reactivate
   * @return true if an inactive phase was reactivated
   */
  private boolean reactivateMostNegativeInactivePhase(double[] betas, int[] reactivations, double tolerance) {
    int candidate = -1;
    double mostNegative = -tolerance;
    for (int k = 0; k < betas.length; k++) {
      if (!isFluidPhaseActive(k) && reactivations[k] < 2 && Double.isFinite(dQdbeta[k]) && dQdbeta[k] < mostNegative) {
        mostNegative = dQdbeta[k];
        candidate = k;
      }
    }
    if (candidate < 0) {
      return false;
    }
    FluidPhaseActiveDescriptors[candidate] = 1;
    betas[candidate] = REACTIVATION_SEED_BETA;
    reactivations[candidate]++;
    return true;
  }

  /**
   * Reactivates an inactive fluid phase after an outer fugacity update if its KKT gradient {@code dQ/dbeta_k} is
   * negative (Michelsen &amp; Mollerup 2007, Chapter 11, Section 11.2 Step v; Nocedal &amp; Wright 2006, Algorithm
   * 16.3). Capped at three outer reactivations per phase as a NeqSim anti-cycling safeguard.
   *
   * @param outerReactivations per-phase outer reactivation counter
   * @return true if an inactive phase was reactivated
   */
  private boolean reactivateOuterInactivePhase(int[] outerReactivations) {
    int candidate = -1;
    double mostNegative = -OUTER_REACTIVATION_TOLERANCE;
    for (int k = 0; k < outerReactivations.length; k++) {
      if (!isFluidPhaseActive(k) && outerReactivations[k] < 3 && Double.isFinite(dQdbeta[k])
          && dQdbeta[k] < mostNegative) {
        mostNegative = dQdbeta[k];
        candidate = k;
      }
    }
    if (candidate < 0) {
      return false;
    }
    FluidPhaseActiveDescriptors[candidate] = 1;
    system.setBeta(candidate, REACTIVATION_SEED_BETA);
    outerReactivations[candidate]++;
    return true;
  }

  /**
   * Normalizes inactive fluid-phase trial compositions (and any severely unnormalized active trial) onto the simplex
   * before EOS initialization, without perturbing converged active-phase balances.
   */
  private void normalizeFluidCompositions() {
    int fluidPhases = system.getNumberOfPhases() - solidsNumber;
    int numComponents = system.getPhases()[0].getNumberOfComponents();
    for (int k = 0; k < fluidPhases; k++) {
      double sum = 0.0;
      for (int i = 0; i < numComponents; i++) {
        double x = system.getPhase(k).getComponent(i).getx();
        if (Double.isFinite(x) && x > 0.0) {
          sum += x;
        }
      }
      boolean mustNormalize = !isFluidPhaseActive(k) || Math.abs(sum - 1.0) > 1.0e-3;
      if (mustNormalize && sum > 0.0 && Double.isFinite(sum)) {
        for (int i = 0; i < numComponents; i++) {
          double x = system.getPhase(k).getComponent(i).getx();
          system.getPhase(k).getComponent(i).setx(Double.isFinite(x) && x > 0.0 ? x / sum : 0.0);
        }
      }
    }
  }

  /**
   * Removes an undersaturated or sub-resolution incipient pure solid when one fluid carrier remains.
   *
   * <p>
   * <b>NeqSim solver-resolution boundary safeguard:</b> Evaluates the selected-component log-fugacity residual
   * {@code ln(x_{s,f} * phi_{s,f} / phi_s^solid)} (Michelsen &amp; Mollerup 2007, Eq. 151) on the retained carrier root
   * at overall feed composition {@code z} ({@code beta_solid = 0}) and at the upper single-fluid bracket {@code x_max}
   * ({@code beta_solid = 2 * phaseFractionMinimumLimit}). If the feed is already saturated/undersaturated
   * ({@code r(z) <= tol}) or the equilibrium crossing lies strictly inside the sub-resolution sliver {@code (x_max, z]}
   * ({@code r(x_max) <= tol}), no solid above {@code phaseFractionMinimumLimit} exists; the solid is omitted and the
   * single-fluid feed state {@code x = z} is restored without altering component inventories.
   * </p>
   *
   * @return true if the solid phase was removed and the single-fluid feed state restored
   */
  private boolean removeSubResolutionOrUndersaturatedSolid() {
    PhaseType carrierRoot = system.getPhase(0).getType() == PhaseType.GAS ? PhaseType.GAS : PhaseType.LIQUID;
    double solidFeedFraction = system.getPhase(0).getComponent(solidIndex).getz();
    double solidCoefficient = system.getPhase(1).getComponent(solidIndex).fugcoef(system.getPhase(1));

    // Check residual at beta_solid = 0 (x = z) on a clone so system is untouched if solid is kept.
    SystemInterface feedTrial = system.clone();
    feedTrial.setBeta(1, 0.0);
    feedTrial.removePhaseKeepTotalComposition(1);
    feedTrial.setBeta(0, 1.0);
    PhaseInterface feedFluid = feedTrial.getPhase(0);
    for (int i = 0; i < feedTrial.getNumberOfComponents(); i++) {
      feedFluid.getComponent(i).setx(feedFluid.getComponent(i).getz());
    }
    feedTrial.setPhaseType(0, carrierRoot);
    feedTrial.init(1);
    if ((carrierRoot == PhaseType.GAS) != (feedFluid.getType() == PhaseType.GAS)) {
      return false;
    }
    double feedResidual = Math
        .log(solidFeedFraction * feedFluid.getComponent(solidIndex).getFugacityCoefficient() / solidCoefficient);
    if (!Double.isFinite(feedResidual)) {
      return false;
    }
    boolean omitSolid = feedResidual <= SINGLE_FLUID_FUGACITY_TOLERANCE;

    if (!omitSolid) {
      double upperMoleFraction = singleFluidUpperMoleFraction(solidFeedFraction);
      double lowerMoleFraction = singleFluidLowerMoleFraction(solidFeedFraction);
      if (upperMoleFraction <= lowerMoleFraction) {
        omitSolid = solidFeedFraction <= 2.0 * phaseFractionMinimumLimit;
      } else {
        SystemInterface sliverTrial = system.clone();
        SolidFlash1 helper = new SolidFlash1(sliverTrial);
        helper.solidIndex = solidIndex;
        helper.solidsNumber = solidsNumber;
        double sliverResidual = helper.setSingleFluidState(upperMoleFraction, solidFeedFraction, carrierRoot);
        if (Double.isFinite(sliverResidual) && sliverResidual <= SINGLE_FLUID_FUGACITY_TOLERANCE) {
          omitSolid = true;
        }
      }
    }

    if (!omitSolid) {
      return false;
    }
    system.setBeta(1, 0.0);
    system.removePhaseKeepTotalComposition(1);
    system.setBeta(0, 1.0);
    PhaseInterface fluid = system.getPhase(0);
    for (int i = 0; i < system.getNumberOfComponents(); i++) {
      fluid.getComponent(i).setx(fluid.getComponent(i).getz());
    }
    system.setPhaseType(0, carrierRoot);
    return true;
  }

  /**
   * Computes the lower mole-fraction search bound for the single-fluid/solid bracketed solve.
   *
   * @param solidFeedFraction overall mole fraction of the selected solid component
   * @return strictly positive lower mole-fraction bound
   */
  private static double singleFluidLowerMoleFraction(double solidFeedFraction) {
    return Math.max(Double.MIN_NORMAL, Math.min(phaseFractionMinimumLimit, 1.0e-6 * solidFeedFraction));
  }

  /**
   * Computes the upper mole-fraction search bound corresponding to the minimum resolvable solid phase fraction.
   *
   * @param solidFeedFraction overall mole fraction of the selected solid component
   * @return upper mole-fraction bound strictly below {@code solidFeedFraction}
   */
  private static double singleFluidUpperMoleFraction(double solidFeedFraction) {
    double upperMargin = Math.max(16.0 * Math.ulp(solidFeedFraction),
        2.0 * phaseFractionMinimumLimit * (1.0 - solidFeedFraction));
    return solidFeedFraction - upperMargin;
  }

  /**
   * Returns the maximum absolute {@code dQ/dbeta_k} across active fluid phases.
   *
   * @param fluidPhases number of candidate fluid phases
   * @return maximum active gradient magnitude
   */
  private double maxActiveGradientNorm(int fluidPhases) {
    double maxGrad = 0.0;
    for (int k = 0; k < fluidPhases; k++) {
      if (isFluidPhaseActive(k)) {
        if (!Double.isFinite(dQdbeta[k])) {
          return Double.POSITIVE_INFINITY;
        }
        maxGrad = Math.max(maxGrad, Math.abs(dQdbeta[k]));
      }
    }
    return maxGrad;
  }

  /**
   * Returns the maximum logarithmic solid-component fugacity residual across active fluid phases.
   *
   * @param fluidPhases number of candidate fluid phases
   * @return maximum absolute log fugacity ratio
   */
  private double maxActiveSolidFugacityResidual(int fluidPhases) {
    double solidPhi = system.getPhase(PhaseType.SOLID).getComponent(solidIndex).getFugacityCoefficient();
    double maxResidual = 0.0;
    for (int k = 0; k < fluidPhases; k++) {
      if (isFluidPhaseActive(k)) {
        double xSolid = system.getPhase(k).getComponent(solidIndex).getx();
        double fluidPhi = system.getPhase(k).getComponent(solidIndex).getFugacityCoefficient();
        double residual = Math.abs(Math.log(xSolid * fluidPhi / solidPhi));
        if (!Double.isFinite(residual)) {
          return Double.POSITIVE_INFINITY;
        }
        maxResidual = Math.max(maxResidual, residual);
      }
    }
    return maxResidual;
  }

  /**
   * Sums phase fractions over currently active fluid phases.
   *
   * @param fluidPhases number of candidate fluid phases
   * @return total active fluid phase fraction
   */
  private double sumActiveFluidBetas(int fluidPhases) {
    double total = 0.0;
    for (int k = 0; k < fluidPhases; k++) {
      if (isFluidPhaseActive(k)) {
        total += system.getBeta(k);
      }
    }
    return total;
  }

  /**
   * Retains one fluid storage root when the general beta solve deactivates every carrier phase.
   *
   * <p>
   * The retained root is the one with the largest trial beta. The one-fluid bracketed solve then replaces its trial
   * composition and beta with the component-conservative equilibrium solution.
   * </p>
   */
  private void retainCarrierPhaseIfAllDeactivated() {
    int retainedPhase = -1;
    double largestBeta = Double.NEGATIVE_INFINITY;
    for (int phase = 0; phase < system.getNumberOfPhases() - solidsNumber; phase++) {
      if (FluidPhaseActiveDescriptors[phase] == 1) {
        return;
      }
      if (system.getBeta(phase) > largestBeta) {
        largestBeta = system.getBeta(phase);
        retainedPhase = phase;
      }
    }
    if (retainedPhase < 0) {
      throw new IllegalStateException("Solid equilibrium has no fluid carrier phase");
    }
    FluidPhaseActiveDescriptors[retainedPhase] = 1;
  }

  /**
   * Solves one fluid phase in equilibrium with one selected pure solid.
   *
   * <p>
   * Reduces the two-phase solid-fluid problem directly to Michelsen &amp; Mollerup's pure-solid fugacity equality
   * {@code ln(x_{s,f} * phi_{s,f} / phi_s^solid) = 0} (2007, solid solubility Eq. 151) coupled with the non-solid
   * component material balance {@code beta_f * (1 - x_{s,f}) = 1 - z_s}, giving {@code beta_f = (1 - z_s) / (1 -
   * x_{s,f})} and {@code x_{i,f} = z_i / beta_f} for {@code i != s}. Solving this scalar system directly avoids rank
   * deficiency of the general multiphase beta Hessian when one fluid phase remains, prevents deactivation of the last
   * carrier phase, and conserves every non-solid component.
   * </p>
   *
   * @throws IllegalStateException if the one-fluid-phase equilibrium is nonphysical or does not converge
   */
  private void solveSingleFluidPhase() {
    PhaseType preferredCarrierRoot = system.getPhase(0).getType() == PhaseType.GAS ? PhaseType.GAS : PhaseType.LIQUID;
    double solidFeedFraction = system.getPhase(0).getComponent(solidIndex).getz();
    double lowerMoleFraction = singleFluidLowerMoleFraction(solidFeedFraction);
    double upperMoleFraction = singleFluidUpperMoleFraction(solidFeedFraction);
    if (upperMoleFraction <= lowerMoleFraction) {
      throw new IllegalStateException("Selected solid inventory is below the one-fluid equilibrium resolution");
    }
    if (solveSingleFluidRoot(preferredCarrierRoot, lowerMoleFraction, upperMoleFraction, solidFeedFraction)) {
      return;
    }
    PhaseType alternativeCarrierRoot = preferredCarrierRoot == PhaseType.GAS ? PhaseType.LIQUID : PhaseType.GAS;
    if (solveSingleFluidRoot(alternativeCarrierRoot, lowerMoleFraction, upperMoleFraction, solidFeedFraction)) {
      return;
    }
    throw new IllegalStateException("Single-fluid solid equilibrium is not bracketed on a gas or liquid carrier root");
  }

  /**
   * Locates and solves a continuous fugacity bracket on one requested cubic-EOS carrier root.
   *
   * @param carrierRootType gas or liquid cubic-EOS root
   * @param lowerMoleFraction lower selected-component mole fraction
   * @param upperMoleFraction upper selected-component mole fraction
   * @param solidFeedFraction selected-component overall mole fraction
   * @return true if a continuous root was found and applied
   */
  private boolean solveSingleFluidRoot(PhaseType carrierRootType, double lowerMoleFraction, double upperMoleFraction,
      double solidFeedFraction) {
    double previousMoleFraction = Double.NaN;
    double previousResidual = Double.NaN;
    for (int sample = 0; sample <= SINGLE_FLUID_BRACKET_SAMPLES; sample++) {
      double moleFraction = lowerMoleFraction
          + (upperMoleFraction - lowerMoleFraction) * sample / SINGLE_FLUID_BRACKET_SAMPLES;
      double residual = setSingleFluidState(moleFraction, solidFeedFraction, carrierRootType);
      if (!Double.isFinite(residual)) {
        previousMoleFraction = Double.NaN;
        previousResidual = Double.NaN;
        continue;
      }
      if (Math.abs(residual) <= SINGLE_FLUID_FUGACITY_TOLERANCE) {
        return true;
      }
      if (Double.isFinite(previousResidual) && previousResidual * residual < 0.0) {
        return solveSingleFluidBracket(carrierRootType, previousMoleFraction, moleFraction, previousResidual,
            solidFeedFraction);
      }
      previousMoleFraction = moleFraction;
      previousResidual = residual;
    }
    return false;
  }

  /**
   * Bisects a continuous single-fluid fugacity bracket on a fixed cubic-EOS root.
   *
   * @param carrierRootType gas or liquid cubic-EOS root
   * @param lowerMoleFraction lower bracket composition
   * @param upperMoleFraction upper bracket composition
   * @param lowerResidual residual at the lower bracket
   * @param solidFeedFraction selected-component overall mole fraction
   * @return true if the bracket converged to the fugacity tolerance
   */
  private boolean solveSingleFluidBracket(PhaseType carrierRootType, double lowerMoleFraction, double upperMoleFraction,
      double lowerResidual, double solidFeedFraction) {
    final int maxIterations = 100;
    for (int iteration = 0; iteration < maxIterations; iteration++) {
      double middleMoleFraction = 0.5 * (lowerMoleFraction + upperMoleFraction);
      double middleResidual = setSingleFluidState(middleMoleFraction, solidFeedFraction, carrierRootType);
      if (!Double.isFinite(middleResidual)) {
        return false;
      }
      if (Math.abs(middleResidual) <= SINGLE_FLUID_FUGACITY_TOLERANCE) {
        return true;
      }
      // At trace concentrations a narrow absolute interval can still span a large log-fugacity residual.
      // Stop only when there is no representable interior point left.
      if (middleMoleFraction <= lowerMoleFraction || middleMoleFraction >= upperMoleFraction) {
        return false;
      }
      if (lowerResidual * middleResidual <= 0.0) {
        upperMoleFraction = middleMoleFraction;
      } else {
        lowerMoleFraction = middleMoleFraction;
        lowerResidual = middleResidual;
      }
    }
    return false;
  }

  /**
   * Applies a component-conservative one-fluid/one-solid trial and returns its fugacity residual.
   *
   * @param solidFluidMoleFraction selected-solid component mole fraction in the fluid phase
   * @param solidFeedFraction selected-solid component overall mole fraction
   * @param carrierRootType gas or liquid cubic-EOS root retained from the multiphase solve
   * @return logarithmic selected-component fugacity residual
   */
  private double setSingleFluidState(double solidFluidMoleFraction, double solidFeedFraction,
      PhaseType carrierRootType) {
    double fluidBeta = (1.0 - solidFeedFraction) / (1.0 - solidFluidMoleFraction);
    if (!Double.isFinite(fluidBeta) || fluidBeta <= phaseFractionMinimumLimit
        || fluidBeta >= 1.0 - phaseFractionMinimumLimit) {
      throw new IllegalStateException("Invalid single-fluid solid equilibrium phase fraction");
    }
    system.setBeta(0, fluidBeta);
    system.setBeta(1, 1.0 - fluidBeta);
    for (int component = 0; component < system.getNumberOfComponents(); component++) {
      double moleFraction = component == solidIndex ? solidFluidMoleFraction
          : system.getPhase(0).getComponent(component).getz() / fluidBeta;
      system.getPhase(0).getComponent(component).setx(moleFraction);
    }
    // Preserve the retained carrier's cubic root. Letting init reuse a stale liquid selector can
    // create a discontinuous gas-to-liquid root jump inside an otherwise bracketed solid solve.
    system.setPhaseType(0, carrierRootType);
    system.init(1);
    if ((carrierRootType == PhaseType.GAS) != (system.getPhase(0).getType() == PhaseType.GAS)) {
      return Double.NaN;
    }
    double solidFugacityCoefficient = system.getPhase(PhaseType.SOLID).getComponent(solidIndex)
        .getFugacityCoefficient();
    double fluidFugacityCoefficient = system.getPhase(0).getComponent(solidIndex).getFugacityCoefficient();
    return Math.log(solidFluidMoleFraction * fluidFugacityCoefficient / solidFugacityCoefficient);
  }

  /**
   * Check the selected components after a fluid-only flash and add a single stable pure solid.
   *
   * <p>
   * Evaluates Michelsen &amp; Mollerup's pure-solid onset condition (2007, Chapter 11, Section 11.2, Eqs. 20–21 &amp;
   * 23, p. 287): {@code beta_s = z_s - sum_f beta_f * (phi_s^solid / phi_{s,f}) > 0} (equivalent to {@code f_{s,fluid}
   * > f_s^solid} at converged fluid equilibrium).
   * </p>
   *
   * @return the number of solid phases added, zero or one
   * @throws UnsupportedOperationException if multiple selected components are predicted to precipitate
   */
  public int checkAndAddSolidPhase() {
    int candidateIndex = -1;
    double candidateFraction = 0.0;
    for (int k = 0; k < system.getPhase(0).getNumberOfComponents(); k++) {
      if (!system.getPhase(0).getComponent(k).doSolidCheck()
          || system.getTemperature() > system.getPhase(0).getComponent(k).getTriplePointTemperature()) {
        continue;
      }
      // Each stability trial uses a normalized pure-component reference phase.
      // Keep non-candidate solid components at trace fractions during fugacity evaluation.
      for (int j = 0; j < system.getNumberOfComponents(); j++) {
        system.getPhases()[3].getComponent(j).setx(j == k ? 1.0 : 1e-50);
      }
      double fraction = system.getPhase(0).getComponent(k).getz();
      double solidFugacityCoefficient = system.getPhases()[3].getComponent(k).fugcoef(system.getPhases()[3]);
      for (int i = 0; i < system.getNumberOfPhases(); i++) {
        fraction -= system.getBeta(i) * solidFugacityCoefficient
            / system.getPhase(i).getComponent(k).getFugacityCoefficient();
      }
      if (fraction > 1e-20) {
        if (candidateIndex >= 0) {
          throw new UnsupportedOperationException("TPSolidflash does not support multiple solid phases: "
              + system.getPhase(0).getComponent(candidateIndex).getName() + " and "
              + system.getPhase(0).getComponent(k).getName() + ". Select a single solid component.");
        }
        candidateIndex = k;
        candidateFraction = fraction;
      }
    }
    if (candidateIndex < 0) {
      return 0;
    }

    solidIndex = candidateIndex;
    solidsNumber = 1;
    totalSolidFrac = candidateFraction;
    for (int i = 0; i < system.getNumberOfComponents(); i++) {
      system.getPhases()[3].getComponent(i).setz(system.getPhase(0).getComponent(i).getz());
      system.getPhases()[3].getComponent(i).setx(i == solidIndex ? 1.0 : 1e-50);
    }
    system.setNumberOfPhases(system.getNumberOfPhases() + 1);
    system.setPhaseIndex(system.getNumberOfPhases() - 1, 3);
    system.setBeta(system.getNumberOfPhases() - 1, candidateFraction);
    return solidsNumber;
  }

  /**
   * solvebeta1.
   *
   * @return a double
   */
  public double solvebeta1() {
    // double numberOfMolesFreeze =
    // system.getPhase(0).getComponent(solidIndex).getNumberOfmoles();
    double solidCandidate = 0;
    int iter = 0;
    double dn = -0.01;
    double solidCandidateOld = 0;
    do {
      solidCandidateOld = solidCandidate;
      system.addComponent(system.getPhase(0).getComponent(solidIndex).getComponentName(), dn);
      ThermodynamicOperations ops = new ThermodynamicOperations(system);
      // system.init(0);
      system.setSolidPhaseCheck(false);
      ops.TPflash();
      // system.setSolidPhaseCheck(true);

      iter++;
      solidCandidate = system.getPhase(0).getComponents()[solidIndex].getz();
      for (int i = 0; i < system.getNumberOfPhases(); i++) {
        solidCandidate -= system.getPhase(PhaseType.SOLID).getComponent(solidIndex).fugcoef(
            system.getPhase(PhaseType.SOLID)) / system.getPhase(i).getComponent(solidIndex).getFugacityCoefficient();
      }
      double dsoliddn = (solidCandidate - solidCandidateOld) / dn;
      dn = -0.5 * solidCandidate / dsoliddn;
      logger.info("solid cand " + solidCandidate);
    } while (solidCandidate > 1e-5 && iter < 50);

    return 1.0;
  }
}
