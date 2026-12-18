package io.github.saltanovas.bpmnfmt.graph;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds small, schema-valid BPMN processes for graph tests.
 *
 * <p>
 * The element type follows the id: {@code Start*} start event, {@code End*} end event, {@code G*}
 * exclusive gateway, {@code Boundary*} boundary event (attached with {@link #boundary}),
 * {@code Esub*} event subprocess, anything else a task. Nodes and flows are declared in the order
 * they are added.
 */
final class TestProcess {
    private final Map<String, String> nodes = new LinkedHashMap<>();
    private final Map<String, String> attachedTo = new LinkedHashMap<>();
    private final List<String[]> flows = new ArrayList<>();
    private final Map<String, int[]> positions = new LinkedHashMap<>();
    private final Map<String, int[]> routes = new LinkedHashMap<>();

    /**
     * Adds flows written as {@code "Start->A"}; ids are {@code F_Start_A}, suffixed if repeated.
     */
    TestProcess flows(String... arrows) {
        for (String arrow : arrows) {
            int arrowAt = arrow.indexOf("->");
            String source = arrow.substring(0, arrowAt).trim();
            String target = arrow.substring(arrowAt + 2).trim();
            flow("F_" + source + "_" + target, source, target);
        }
        return this;
    }

    TestProcess flow(String id, String source, String target) {
        node(source);
        node(target);
        String flowId = id;
        while (flowIds().contains(flowId)) {
            flowId = flowId + "x";
        }
        flows.add(new String[]{flowId, source, target});
        return this;
    }

    TestProcess node(String id) {
        nodes.putIfAbsent(id, element(id));
        return this;
    }

    TestProcess boundary(String id, String host) {
        node(host);
        nodes.put(id, element(id));
        attachedTo.put(id, host);
        return this;
    }

    /** Draws the node as a 100 by 80 box whose top left corner is at (x, y). */
    TestProcess at(String id, int x, int y) {
        node(id);
        positions.put(id, new int[]{x, y});
        return this;
    }

    /** Draws the flow through these points, given as x1, y1, x2, y2 and so on. */
    TestProcess route(String flowId, int... points) {
        routes.put(flowId, points);
        return this;
    }

    /** Declares nodes in this order instead of the order they were added. */
    TestProcess declare(List<String> order) {
        Map<String, String> reordered = new LinkedHashMap<>();
        order.forEach(id -> reordered.put(id, nodes.get(id)));
        nodes.forEach(reordered::putIfAbsent);
        nodes.clear();
        nodes.putAll(reordered);
        return this;
    }

    /** Declares flows in this order of ids. */
    TestProcess declareFlows(List<String> order) {
        flows.sort(Comparator.comparingInt(flow -> order.indexOf(flow[0])));
        return this;
    }

    List<String> flowIds() {
        return flows.stream().map(flow -> flow[0]).toList();
    }

    BpmnDocument document() {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            .append("<bpmn:definitions xmlns:bpmn=\"http://www.omg.org/spec/BPMN/20100524/MODEL\"")
            .append(" xmlns:bpmndi=\"http://www.omg.org/spec/BPMN/20100524/DI\"")
            .append(" xmlns:dc=\"http://www.omg.org/spec/DD/20100524/DC\"")
            .append(" xmlns:di=\"http://www.omg.org/spec/DD/20100524/DI\"")
            .append(" id=\"Definitions\" targetNamespace=\"http://bpmn.io/schema/bpmn\">\n")
            .append("  <bpmn:process id=\"Process\" isExecutable=\"true\">\n");
        nodes.forEach((id, element) -> {
            String attached = attachedTo.containsKey(id)
                ? " attachedToRef=\"" + attachedTo.get(id) + "\""
                : "";
            String trigger = id.startsWith("Esub") ? " triggeredByEvent=\"true\"" : "";
            xml.append("    <bpmn:")
                .append(element)
                .append(" id=\"")
                .append(id)
                .append('"')
                .append(attached)
                .append(trigger)
                .append(" />\n");
        });
        for (String[] flow : flows) {
            xml.append("    <bpmn:sequenceFlow id=\"")
                .append(flow[0])
                .append("\" sourceRef=\"")
                .append(flow[1])
                .append("\" targetRef=\"")
                .append(flow[2])
                .append("\" />\n");
        }
        xml.append("  </bpmn:process>\n");
        if (!positions.isEmpty() || !routes.isEmpty()) {
            xml.append("  <bpmndi:BPMNDiagram id=\"Diagram\">\n")
                .append("    <bpmndi:BPMNPlane id=\"Plane\" bpmnElement=\"Process\">\n");
            positions.forEach(
                (id, at) -> xml.append("      <bpmndi:BPMNShape id=\"")
                    .append(id)
                    .append("_di\" bpmnElement=\"")
                    .append(id)
                    .append("\"><dc:Bounds x=\"")
                    .append(at[0])
                    .append("\" y=\"")
                    .append(at[1])
                    .append("\" width=\"100\" height=\"80\" /></bpmndi:BPMNShape>\n")
            );
            routes.forEach((id, points) -> {
                xml.append("      <bpmndi:BPMNEdge id=\"")
                    .append(id)
                    .append("_di\" bpmnElement=\"")
                    .append(id)
                    .append("\">");
                for (int i = 0; i < points.length; i += 2) {
                    xml.append("<di:waypoint x=\"")
                        .append(points[i])
                        .append("\" y=\"")
                        .append(points[i + 1])
                        .append("\" />");
                }
                xml.append("</bpmndi:BPMNEdge>\n");
            });
            xml.append("    </bpmndi:BPMNPlane>\n  </bpmndi:BPMNDiagram>\n");
        }
        xml.append("</bpmn:definitions>\n");
        return BpmnDocument.read(xml.toString().getBytes(StandardCharsets.UTF_8));
    }

    ControlFlowGraph graph() {
        return ControlFlowGraph.of(document().scopes().get(0));
    }

    private static String element(String id) {
        if (id.startsWith("Start")) {
            return "startEvent";
        } else if (id.startsWith("End")) {
            return "endEvent";
        } else if (id.startsWith("Esub")) {
            return "subProcess";
        } else if (id.startsWith("G")) {
            return "exclusiveGateway";
        } else if (id.startsWith("Boundary")) {
            return "boundaryEvent";
        }
        return "task";
    }
}
