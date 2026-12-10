package bpmnfmt.experiments;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;
import org.operaton.bpm.model.bpmn.instance.FlowNode;

/**
 * Reorders flow-node declarations by moving their original source text. Everything that is not a
 * flow-node declaration keeps its exact position and bytes, so attribute order, namespace
 * prefixes, entity escaping, CDATA, comments and whitespace survive unchanged.
 */
final class SourcePreservingReorder {

  private SourcePreservingReorder() {}

  static String format(String source) {
    BpmnModelInstance model = Bpmn.readModelFromStream(
        new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
    Map<String, List<String>> orderByScope = new HashMap<>();
    for (ScopeGraph scope : ScopeGraph.allScopes(model)) {
      List<String> order = new ArrayList<>(
          new DeclarationOrdering(scope).order().stream().map(FlowNode::getId).toList());
      // Flow nodes first, then sequence flows and other flow elements in their original
      // relative order. The engine evaluates outgoing flows per source in declaration order,
      // which this keeps.
      Set<String> nodes = new HashSet<>(order);
      scope.documentIndex().entrySet().stream()
          .filter(entry -> !nodes.contains(entry.getKey()))
          .sorted(Map.Entry.comparingByValue())
          .forEach(entry -> order.add(entry.getKey()));
      orderByScope.put(scope.scope().getId(), order);
    }
    SourceTree tree = SourceTree.parse(source);
    return source.substring(0, tree.root().start())
        + render(source, tree.root(), orderByScope)
        + source.substring(tree.root().end());
  }

  private static String render(String source, SourceTree.Element element,
      Map<String, List<String>> orderByScope) {
    List<SourceTree.Element> children = element.children();
    if (children.isEmpty()) {
      return source.substring(element.start(), element.end());
    }
    List<String> order = orderByScope.getOrDefault(element.id(), List.of());
    Set<String> ordered = new HashSet<>(order);
    Map<String, SourceTree.Element> movable = new HashMap<>();
    for (SourceTree.Element child : children) {
      if (child.id() != null && ordered.contains(child.id())) {
        movable.put(child.id(), child);
      }
    }
    if (movable.size() != order.size()) {
      throw new IllegalStateException("Scope " + element.id() + " has flow nodes the source"
          + " tree cannot place; refusing to reorder");
    }
    Iterator<String> nextInOrder = order.iterator();
    StringBuilder out = new StringBuilder(source.substring(element.start(), children.get(0).chunkStart()));
    for (SourceTree.Element slot : children) {
      SourceTree.Element child = movable.containsKey(slot.id())
          ? movable.get(nextInOrder.next())
          : slot;
      out.append(source, child.chunkStart(), child.start());
      out.append(render(source, child, orderByScope));
    }
    out.append(source, children.get(children.size() - 1).end(), element.end());
    return out.toString();
  }
}
