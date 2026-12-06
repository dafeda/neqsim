package neqsim.documentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.io.StringWriter;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Compiles and executes examples from the thermodynamic operations and fluid model guides.
 *
 * @author NeqSim Development Team
 * @version 1.0
 */
class ThermodynamicOperationsReadmeDocumentationTest {
  private static final Path GUIDE = Paths.get("docs", "thermodynamicoperations", "README.md");
  private static final String MARKER = "<!-- thermodynamic-operations-example: pt-phase-envelope -->";
  private static final Pattern JAVA_FENCE = Pattern.compile("```java\\r?\\n(.*?)\\r?\\n```", Pattern.DOTALL);

  @TempDir
  Path temporaryDirectory;

  /**
   * Verifies the literal guide source returns finite positive named extrema.
   *
   * @throws Exception if the source cannot be compiled or executed
   */
  @Test
  void phaseEnvelopeExampleCompilesAndRunsFromGuide() throws Exception {
    String source = markedExampleSource(GUIDE, MARKER);

    assertTrue(source.contains("public final class PhaseEnvelopeExample"));
    assertFalse(source.contains("System.out"));
    assertFalse(source.contains("System.err"));
    assertTrue(source.contains("operations.calcPTphaseEnvelope();"));
    assertTrue(source.contains("operations.get(\"cricondenbar\")"));
    assertTrue(source.contains("operations.get(\"cricondentherm\")"));

    try (URLClassLoader loader = compile("PhaseEnvelopeExample", source)) {
      Class<?> example = loader.loadClass("PhaseEnvelopeExample");
      double[] result = (double[]) example.getMethod("run").invoke(null);

      assertEquals(4, result.length);
      for (double value : result) {
        assertTrue(Double.isFinite(value));
        assertTrue(value > 0.0);
      }
    }
  }

  /**
   * Compiles the published brine example and verifies that it reaches an aqueous equilibrium with dissolved salt.
   *
   * @throws Exception if the source cannot be compiled or executed
   */
  @Test
  void soreideWhitsonExampleCompilesAndProducesAqueousSalinity() throws Exception {
    Path guide = Paths.get("docs", "thermo", "SoreideWhitsonModel.md");
    String fragment = markedExampleSource(guide, "### Java Example: Basic Usage");
    String className = "SoreideWhitsonBrineExample";
    String source = "import neqsim.thermo.system.SystemSoreideWhitson;\n"
        + "import neqsim.thermodynamicoperations.ThermodynamicOperations;\n" + "public final class " + className
        + " { public static double run() {\n" + fragment.replaceAll("(?m)^import .*;\\r?\\n", "") + "\n"
        + "return ((neqsim.thermo.phase.PhaseSoreideWhitson) fluid.getPhase(\"aqueous\")).getSalinityConcentration();\n"
        + "} }";
    try (URLClassLoader loader = compile(className, source)) {
      double salinity = (Double) loader.loadClass(className).getMethod("run").invoke(null);
      assertTrue(Double.isFinite(salinity) && salinity > 0.0, "aqueous salinity must be finite and positive");
    }
  }

  /**
   * Extracts the uniquely marked Java fence.
   *
   * @param guide Markdown guide containing the example
   * @param marker unique heading or comment preceding the fence
   * @return exact published Java source
   * @throws Exception if the guide cannot be read
   */
  private static String markedExampleSource(Path guide, String marker) throws Exception {
    String markdown = new String(Files.readAllBytes(guide), StandardCharsets.UTF_8);
    int markerPosition = markdown.indexOf(marker);
    assertTrue(markerPosition >= 0, "Missing marker: " + marker);
    assertEquals(markerPosition, markdown.lastIndexOf(marker), "Marker must be unique: " + marker);

    Matcher fence = JAVA_FENCE.matcher(markdown.substring(markerPosition));
    assertTrue(fence.find(), "Missing Java fence after marker: " + marker);
    return fence.group(1);
  }

  /**
   * Compiles one Java 8 documentation source and returns its class loader.
   *
   * @param className public class name
   * @param source exact Java source
   * @return class loader for the compiled source
   * @throws Exception if the source or class output cannot be created
   */
  private URLClassLoader compile(String className, String source) throws Exception {
    Path classes = Files.createDirectories(temporaryDirectory.resolve(className));
    Path javaFile = classes.resolve(className + ".java");
    Files.write(javaFile, source.getBytes(StandardCharsets.UTF_8));

    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    assertNotNull(compiler, "A JDK is required to validate documentation examples");
    String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
    StringWriter diagnostics = new StringWriter();
    try (StandardJavaFileManager manager = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
      Boolean successful = compiler
          .getTask(diagnostics, manager, null, Arrays.asList("-source", "8", "-target", "8", "-proc:none", "-classpath",
              classpath, "-d", classes.toString()), null, manager.getJavaFileObjects(javaFile.toFile()))
          .call();
      assertTrue(successful, diagnostics.toString());
    }
    return new URLClassLoader(new URL[] {classes.toUri().toURL()}, getClass().getClassLoader());
  }
}
