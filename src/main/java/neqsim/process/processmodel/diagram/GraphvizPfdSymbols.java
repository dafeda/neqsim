package neqsim.process.processmodel.diagram;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.w3c.dom.Document;
import org.w3c.dom.DocumentType;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.EntityResolver;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import neqsim.process.equipment.ProcessEquipmentInterface;
import neqsim.process.processmodel.diagram.NativeEngineeringDiagramRenderer.Command;
import neqsim.process.processmodel.diagram.NativeEngineeringDiagramRenderer.Page;
import neqsim.process.processmodel.diagram.ProfessionalPidSymbolLibrary.Family;

/**
 * Bridges Graphviz layout to the native vector catalogue. DOT retains short equipment codes as a portable fallback.
 *
 * @author NeqSim
 * @version 1.0
 */
final class GraphvizPfdSymbols {
  private static final Logger logger = LogManager.getLogger(GraphvizPfdSymbols.class);
  private static final String SVG_NAMESPACE = "http://www.w3.org/2000/svg";
  private static final double LABEL_OFFSET_BELOW_SYMBOL = 13.0;
  private static final double DEFAULT_MULTILINE_STEP = 14.0;

  /** Prevents construction. */
  private GraphvizPfdSymbols() {
  }

  /**
   * Reserves a fixed footprint independent of tag length.
   *
   * @param equipment source unit
   * @param label DOT-escaped equipment label
   * @return DOT attributes or an empty string for an unsupported unit
   */
  static String attributes(ProcessEquipmentInterface equipment, String label) {
    Family family = ProfessionalPidSymbolLibrary.family(equipment);
    String code = fallbackCode(family);
    if (code.isEmpty()) {
      return "";
    }
    int width = 44;
    int height = 44;
    switch (family) {
    case VERTICAL_VESSEL:
      height = 80;
      break;
    case HORIZONTAL_VESSEL:
      width = 80;
      break;
    case CHECK_VALVE:
    case CONTROL_VALVE:
    case SHUTDOWN_VALVE:
      width = 36;
      height = 48;
      break;
    default:
      break;
    }
    return "shape=ellipse, fixedsize=true, class=\"pfd_" + family + "\", width=" + width / 72.0 + ", height="
        + height / 72.0 + ", label=\"" + code + "\", xlabel=\"" + label + "\"";
  }

  /**
   * Inserts the catalogue geometry into Graphviz's local coordinate system, preserving unrecognised output.
   *
   * <p>
   * Rewrites marked {@code pfd_<FAMILY>} SVG node groups via XML DOM rather than regular expressions so attribute
   * additions or reorderings across Graphviz versions (such as {@code xml:space="preserve"}) and multi-line external
   * labels are handled cleanly.
   * </p>
   *
   * @param svg Graphviz SVG document
   * @return self-contained diagram
   */
  static String decorate(String svg) {
    if (svg == null || svg.isEmpty() || !svg.contains("pfd_")) {
      return svg;
    }
    try {
      DocumentBuilder builder = createSecureDocumentBuilder();
      Document document = builder.parse(new InputSource(new StringReader(svg)));
      boolean modified = decorateDocument(document, builder);
      if (!modified) {
        return svg;
      }
      return serializeDocument(document);
    } catch (ParserConfigurationException | SAXException | IOException | TransformerException ex) {
      logger.debug("Could not rewrite Graphviz SVG symbols via XML DOM; preserving original SVG", ex);
      return svg;
    }
  }

  /**
   * Maps a supported equipment symbol family to its portable DOT fallback code.
   *
   * @param family symbol family
   * @return short fallback code, or an empty string if the family is unsupported
   */
  private static String fallbackCode(Family family) {
    if (family == null) {
      return "";
    }
    switch (family) {
    case VERTICAL_VESSEL:
    case HORIZONTAL_VESSEL:
      return "V";
    case COMPRESSOR:
      return "K";
    case PUMP:
      return "P";
    case HEAT_EXCHANGER:
      return "E";
    case CHECK_VALVE:
    case CONTROL_VALVE:
    case SHUTDOWN_VALVE:
      return "VLV";
    default:
      return "";
    }
  }

  /**
   * Walks all {@code <g>} elements in the parsed SVG document and replaces marked placeholder footprints with vector
   * catalogue geometry.
   *
   * @param document parsed Graphviz SVG document
   * @param builder secure document builder used to parse generated symbol fragments
   * @return true if at least one node group was rewritten
   * @throws SAXException if a generated symbol fragment cannot be parsed
   * @throws IOException if reading a symbol fragment fails
   */
  private static boolean decorateDocument(Document document, DocumentBuilder builder) throws SAXException, IOException {
    NodeList groups = document.getElementsByTagNameNS("*", "g");
    // Snapshot candidate groups first because symbol insertion appends nested <g> nodes to the live NodeList.
    List<Element> candidates = new ArrayList<Element>();
    for (int i = 0; i < groups.getLength(); i++) {
      Node node = groups.item(i);
      if (node instanceof Element) {
        Element element = (Element) node;
        if (extractMarkedFamily(element.getAttribute("class")) != null) {
          candidates.add(element);
        }
      }
    }

    boolean modified = false;
    for (Element group : candidates) {
      Family family = extractMarkedFamily(group.getAttribute("class"));
      if (family != null && decorateNodeGroup(document, builder, group, family)) {
        modified = true;
      }
    }
    return modified;
  }

  /**
   * Replaces a single marked Graphviz node group's ellipse and fallback code with the vector symbol and centres any
   * external label lines beneath the symbol.
   *
   * @param document owning SVG document
   * @param builder secure document builder used to parse generated symbol fragments
   * @param group Graphviz node {@code <g>} element
   * @param family parsed symbol family
   * @return true if the node group matched the placeholder structure and was rewritten
   * @throws SAXException if a generated symbol fragment cannot be parsed
   * @throws IOException if reading a symbol fragment fails
   */
  private static boolean decorateNodeGroup(Document document, DocumentBuilder builder, Element group, Family family)
      throws SAXException, IOException {
    String expectedCode = fallbackCode(family);
    if (expectedCode.isEmpty()) {
      return false;
    }

    Element ellipse = null;
    Element codeText = null;
    List<Element> labelTexts = new ArrayList<Element>();
    for (Node child = group.getFirstChild(); child != null; child = child.getNextSibling()) {
      if (!(child instanceof Element)) {
        continue;
      }
      Element element = (Element) child;
      String localName = localName(element);
      if ("ellipse".equals(localName) && ellipse == null) {
        ellipse = element;
      } else if ("text".equals(localName)) {
        String content = element.getTextContent() == null ? "" : element.getTextContent().trim();
        if (codeText == null && expectedCode.equals(content)) {
          codeText = element;
        } else {
          labelTexts.add(element);
        }
      }
    }

    if (ellipse == null || codeText == null) {
      return false;
    }

    String cxAttr = ellipse.getAttribute("cx");
    String cyAttr = ellipse.getAttribute("cy");
    Double cx = parseFiniteDouble(cxAttr);
    Double cy = parseFiniteDouble(cyAttr);
    Double rx = parseFiniteDouble(ellipse.getAttribute("rx"));
    Double ry = parseFiniteDouble(ellipse.getAttribute("ry"));
    if (cx == null || cy == null || rx == null || ry == null || rx.doubleValue() <= 0.0 || ry.doubleValue() <= 0.0) {
      return false;
    }

    double height = ry.doubleValue();
    // Leave clearance for the actuator above the inline valve body.
    if (family == Family.CONTROL_VALVE || family == Family.SHUTDOWN_VALVE || family == Family.CHECK_VALVE) {
      height = 12.0;
    }
    Page page = new Page("pfd", rx.doubleValue(), height);
    ProfessionalPidSymbolLibrary.draw(page, family, 0.0, 0.0, rx.doubleValue(), height, "");

    String namespace = group.getNamespaceURI();
    StringBuilder fragment = new StringBuilder();
    fragment.append("<g");
    if (namespace != null && !namespace.isEmpty()) {
      fragment.append(" xmlns=\"").append(namespace).append('"');
    } else if (SVG_NAMESPACE.equals(document.getDocumentElement().getNamespaceURI())) {
      fragment.append(" xmlns=\"").append(SVG_NAMESPACE).append('"');
    }
    fragment.append(" transform=\"translate(").append(cxAttr).append(' ').append(cyAttr)
        .append(") scale(2)\" stroke-linejoin=\"round\">");
    for (Command command : page.commands) {
      fragment.append(command.toSvg());
    }
    fragment.append("</g>");

    Document fragmentDoc = builder.parse(new InputSource(new StringReader(fragment.toString())));
    Node symbolNode = document.importNode(fragmentDoc.getDocumentElement(), true);
    group.replaceChild(symbolNode, ellipse);
    group.removeChild(codeText);

    // Centre the equipment tag (including multi-line labels) under the symbol rather than beside upstream stream data.
    double firstBaseline = cy.doubleValue() + ry.doubleValue() + LABEL_OFFSET_BELOW_SYMBOL;
    Double firstOriginalY = labelTexts.isEmpty() ? null : parseFiniteDouble(labelTexts.get(0).getAttribute("y"));
    for (int index = 0; index < labelTexts.size(); index++) {
      Element labelText = labelTexts.get(index);
      double lineY = firstBaseline;
      if (index > 0) {
        Double originalY = parseFiniteDouble(labelText.getAttribute("y"));
        if (firstOriginalY != null && originalY != null) {
          lineY = firstBaseline + (originalY.doubleValue() - firstOriginalY.doubleValue());
        } else {
          lineY = firstBaseline + index * DEFAULT_MULTILINE_STEP;
        }
      }
      labelText.setAttribute("x", cxAttr);
      labelText.setAttribute("y", Double.toString(lineY));
    }
    return true;
  }

  /**
   * Extracts the {@link Family} from a Graphviz node's {@code class} attribute when both {@code node} and
   * {@code pfd_<FAMILY>} tokens are present.
   *
   * @param classAttribute value of the SVG {@code class} attribute
   * @return resolved symbol family, or {@code null} when not a marked PFD node
   */
  private static Family extractMarkedFamily(String classAttribute) {
    if (classAttribute == null || classAttribute.isEmpty()) {
      return null;
    }
    boolean isNode = false;
    Family family = null;
    for (String token : classAttribute.trim().split("\\s+")) {
      if ("node".equals(token)) {
        isNode = true;
      } else if (token.startsWith("pfd_") && token.length() > 4) {
        try {
          family = Family.valueOf(token.substring(4));
        } catch (IllegalArgumentException ex) {
          return null;
        }
      }
    }
    return isNode ? family : null;
  }

  /**
   * Returns an element's local name with fallback to tag name when parsed without a namespace.
   *
   * @param element XML element
   * @return local element name
   */
  private static String localName(Element element) {
    String local = element.getLocalName();
    return local != null ? local : element.getTagName();
  }

  /**
   * Parses a finite double attribute value.
   *
   * @param raw raw attribute text
   * @return parsed finite value, or {@code null} if blank or invalid
   */
  private static Double parseFiniteDouble(String raw) {
    if (raw == null) {
      return null;
    }
    String trimmed = raw.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    try {
      double value = Double.parseDouble(trimmed);
      return Double.isFinite(value) ? Double.valueOf(value) : null;
    } catch (NumberFormatException ex) {
      return null;
    }
  }

  /**
   * Creates an offline, XXE-hardened namespace-aware XML document builder that accepts Graphviz SVG DOCTYPE
   * declarations without fetching external DTDs.
   *
   * @return configured document builder
   * @throws ParserConfigurationException if required security features are unavailable
   */
  private static DocumentBuilder createSecureDocumentBuilder() throws ParserConfigurationException {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setNamespaceAware(true);
    factory.setXIncludeAware(false);
    factory.setExpandEntityReferences(false);
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    DocumentBuilder builder = factory.newDocumentBuilder();
    builder.setEntityResolver(new EntityResolver() {
      @Override
      public InputSource resolveEntity(String publicId, String systemId) {
        return new InputSource(new StringReader(""));
      }
    });
    builder.setErrorHandler(new ErrorHandler() {
      @Override
      public void warning(SAXParseException exception) {
        logger.debug("XML parse warning while decorating Graphviz SVG", exception);
      }

      @Override
      public void error(SAXParseException exception) throws SAXException {
        throw exception;
      }

      @Override
      public void fatalError(SAXParseException exception) throws SAXException {
        throw exception;
      }
    });
    return builder;
  }

  /**
   * Serializes the rewritten SVG DOM back to UTF-8 XML text, preserving any original DOCTYPE declaration.
   *
   * @param document rewritten SVG document
   * @return XML string representation
   * @throws TransformerException if XML serialization fails
   */
  private static String serializeDocument(Document document) throws TransformerException {
    TransformerFactory factory = TransformerFactory.newInstance();
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
    Transformer transformer = factory.newTransformer();
    transformer.setOutputProperty(OutputKeys.METHOD, "xml");
    transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
    DocumentType doctype = document.getDoctype();
    if (doctype != null) {
      if (doctype.getPublicId() != null) {
        transformer.setOutputProperty(OutputKeys.DOCTYPE_PUBLIC, doctype.getPublicId());
      }
      if (doctype.getSystemId() != null) {
        transformer.setOutputProperty(OutputKeys.DOCTYPE_SYSTEM, doctype.getSystemId());
      }
    }
    StringWriter writer = new StringWriter();
    transformer.transform(new DOMSource(document), new StreamResult(writer));
    return writer.toString();
  }
}
