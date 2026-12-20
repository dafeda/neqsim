package neqsim.process.processmodel.diagram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for XML DOM symbol substitution in {@link GraphvizPfdSymbols}.
 *
 * @author NeqSim
 * @version 1.0
 */
class GraphvizPfdSymbolsTest {
  /** Verifies symbol rewriting for Graphviz SVG without {@code xml:space} attributes. */
  @Test
  void decoratesLegacyGraphvizSvg() {
    String svg = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n"
        + "<!DOCTYPE svg PUBLIC \"-//W3C//DTD SVG 1.1//EN\" \"http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd\">\n"
        + "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 100 100\">\n"
        + "<g id=\"node1\" class=\"node pfd_HEAT_EXCHANGER\">\n" + "<title>E-101</title>\n"
        + "<ellipse fill=\"none\" stroke=\"black\" cx=\"55\" cy=\"-22\" rx=\"22\" ry=\"22\"/>\n"
        + "<text text-anchor=\"middle\" x=\"55\" y=\"-16.95\" font-size=\"14.00\">E</text>\n"
        + "<text text-anchor=\"middle\" x=\"16.5\" y=\"-47.2\" font-size=\"14.00\">E-101</text>\n" + "</g>\n"
        + "</svg>";

    String decorated = GraphvizPfdSymbols.decorate(svg);

    assertTrue(decorated.contains("pfd_HEAT_EXCHANGER"));
    assertTrue(decorated.contains("<polyline"));
    assertTrue(decorated.contains("translate(55 -22) scale(2)"));
    assertFalse(decorated.contains("<ellipse"));
    assertFalse(decorated.contains(">E</text>"));
    assertTrue(decorated.contains("x=\"55\""));
    assertTrue(decorated.contains("y=\"13.0\""));
    assertTrue(decorated.contains(">E-101</text>"));
  }

  /** Verifies symbol rewriting when Graphviz 16 emits {@code xml:space="preserve"} and XML entities. */
  @Test
  void decoratesGraphviz16SvgWithXmlSpaceAndEntities() {
    String svg = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n"
        + "<!DOCTYPE svg PUBLIC \"-//W3C//DTD SVG 1.1//EN\" \"http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd\">\n"
        + "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 100 150\">\n"
        + "<g id=\"node1\" class=\"node pfd_CONTROL_VALVE\">\n" + "<title>V &amp; B</title>\n"
        + "<ellipse fill=\"none\" stroke=\"black\" cx=\"55\" cy=\"-104\" rx=\"18\" ry=\"24\"/>\n"
        + "<text xml:space=\"preserve\" text-anchor=\"middle\" x=\"55\" y=\"-98.95\">VLV</text>\n"
        + "<text xml:space=\"preserve\" text-anchor=\"middle\" x=\"18.62\" y=\"-131.2\">V &amp; B</text>\n" + "</g>\n"
        + "</svg>";

    String decorated = GraphvizPfdSymbols.decorate(svg);

    assertTrue(decorated.contains("V &amp; B"));
    assertTrue(decorated.contains("<polyline"));
    assertFalse(decorated.contains("<ellipse"));
    assertFalse(decorated.contains(">VLV</text>"));
    assertTrue(decorated.contains("x=\"55\""));
    assertTrue(decorated.contains("y=\"-67.0\""));
  }

  /** Verifies rewriting is independent of XML attribute ordering and repositions multi-line external labels. */
  @Test
  void handlesReorderedAttributesAndMultilineLabels() {
    String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 200\">\n"
        + "<g class=\"pfd_COMPRESSOR node\" id=\"node2\">\n" + "<title>K-100</title>\n"
        + "<ellipse ry=\"22\" rx=\"22\" cy=\"-50\" cx=\"80\" stroke=\"black\" fill=\"none\"/>\n"
        + "<text y=\"-45\" x=\"80\" font-family=\"Times\" text-anchor=\"middle\">K</text>\n"
        + "<text y=\"-90\" x=\"10\" font-size=\"14\" text-anchor=\"middle\">K-100</text>\n"
        + "<text y=\"-74\" x=\"10\" font-size=\"14\" text-anchor=\"middle\">1st Stage</text>\n" + "</g>\n"
        + "<g class=\"node\" id=\"node3\">\n" + "<title>Plain</title>\n"
        + "<ellipse cx=\"10\" cy=\"10\" rx=\"5\" ry=\"5\"/>\n" + "<text x=\"10\" y=\"10\">Plain</text>\n" + "</g>\n"
        + "</svg>";

    String decorated = GraphvizPfdSymbols.decorate(svg);

    assertFalse(decorated.contains(">K</text>"));
    assertTrue(decorated.contains("translate(80 -50) scale(2)"));
    // Both label lines centred under x=80, with original 16pt vertical spacing preserved (-15.0 and 1.0).
    assertTrue(decorated.contains("x=\"80\" y=\"-15.0\"") || decorated.contains("y=\"-15.0\" x=\"80\""));
    assertTrue(decorated.contains("x=\"80\" y=\"1.0\"") || decorated.contains("y=\"1.0\" x=\"80\""));
    assertTrue(decorated.contains(">K-100</text>"));
    assertTrue(decorated.contains(">1st Stage</text>"));
    // Unmarked node remains untouched.
    assertTrue(decorated.contains(">Plain</text>"));
    assertTrue(decorated.contains("<ellipse"));
  }

  /** Verifies unrecognised or non-XML content is returned unchanged. */
  @Test
  void preservesUnrecognisedOutput() {
    String nonXml = "not-xml pfd_COMPRESSOR";
    assertEquals(nonXml, GraphvizPfdSymbols.decorate(nonXml));
    String unmarked = "<svg xmlns=\"http://www.w3.org/2000/svg\"><g class=\"node\"/></svg>";
    assertEquals(unmarked, GraphvizPfdSymbols.decorate(unmarked));
  }
}
