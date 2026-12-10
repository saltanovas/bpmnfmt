package bpmnfmt.experiments;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Writes layout geometry into BPMN DI by replacing only dc:Bounds and di:waypoint text spans;
 * the rest of the document keeps its exact bytes. Stale BPMNLabel bounds are dropped so that
 * renderers fall back to their default label placement (label layout is a later iteration).
 */
final class DiagramWriter {

  private record Replacement(int start, int end, String text) {}

  private DiagramWriter() {}

  static String apply(String source, ElkLayout.Result layout) {
    SourceTree tree = SourceTree.parse(source);
    List<Replacement> replacements = new ArrayList<>();
    collect(source, tree.root(), layout, replacements);
    replacements.sort(Comparator.comparingInt(Replacement::start));
    StringBuilder out = new StringBuilder(source.length());
    int copied = 0;
    for (Replacement replacement : replacements) {
      out.append(source, copied, replacement.start()).append(replacement.text());
      copied = replacement.end();
    }
    return out.append(source, copied, source.length()).toString();
  }

  private static void collect(String source, SourceTree.Element element, ElkLayout.Result layout,
      List<Replacement> out) {
    String bpmnElement = attribute(source, element, "bpmnElement");
    if ("BPMNShape".equals(element.localName()) && layout.shapes().containsKey(bpmnElement)) {
      ElkLayout.Bounds b = layout.shapes().get(bpmnElement);
      for (SourceTree.Element child : element.children()) {
        if ("Bounds".equals(child.localName())) {
          String prefix = prefixOf(source, child);
          out.add(new Replacement(child.start(), child.end(), String.format(
              "<%sBounds x=\"%d\" y=\"%d\" width=\"%d\" height=\"%d\" />", prefix,
              Math.round(b.x()), Math.round(b.y()), Math.round(b.width()), Math.round(b.height()))));
        } else if ("BPMNLabel".equals(child.localName())) {
          out.add(new Replacement(child.chunkStart(), child.end(), ""));
        }
      }
    } else if ("BPMNEdge".equals(element.localName()) && layout.edges().containsKey(bpmnElement)) {
      List<SourceTree.Element> waypoints = element.children().stream()
          .filter(child -> "waypoint".equals(child.localName())).toList();
      SourceTree.Element first = waypoints.get(0);
      String indentation = source.substring(first.chunkStart(), first.start());
      String prefix = prefixOf(source, first);
      StringBuilder text = new StringBuilder();
      for (ElkLayout.Point point : layout.edges().get(bpmnElement)) {
        text.append(indentation).append(String.format("<%swaypoint x=\"%d\" y=\"%d\" />", prefix,
            Math.round(point.x()), Math.round(point.y())));
      }
      out.add(new Replacement(first.chunkStart(), waypoints.get(waypoints.size() - 1).end(),
          text.toString()));
      for (SourceTree.Element child : element.children()) {
        if ("BPMNLabel".equals(child.localName())) {
          out.add(new Replacement(child.chunkStart(), child.end(), ""));
        }
      }
    } else {
      element.children().forEach(child -> collect(source, child, layout, out));
    }
  }

  private static String prefixOf(String source, SourceTree.Element element) {
    int nameEnd = element.start() + 1;
    while (" \t\r\n/>".indexOf(source.charAt(nameEnd)) < 0) {
      nameEnd++;
    }
    String name = source.substring(element.start() + 1, nameEnd);
    int colon = name.indexOf(':');
    return colon < 0 ? "" : name.substring(0, colon + 1);
  }

  /** Reads an attribute from the start tag text; adequate for the prototype only. */
  private static String attribute(String source, SourceTree.Element element, String name) {
    String tag = source.substring(element.start(), source.indexOf('>', element.start()));
    int at = tag.indexOf(" " + name + "=\"");
    if (at < 0) {
      return null;
    }
    int valueStart = at + name.length() + 3;
    return tag.substring(valueStart, tag.indexOf('"', valueStart));
  }
}
