package io.github.saltanovas.bpmnfmt.layout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.saltanovas.bpmnfmt.graph.ControlFlowEdge;
import io.github.saltanovas.bpmnfmt.graph.ControlFlowGraph;
import io.github.saltanovas.bpmnfmt.graph.DeferredJoinTraversal;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.Collaboration.Lane;
import io.github.saltanovas.bpmnfmt.model.Collaboration.MessageFlow;
import io.github.saltanovas.bpmnfmt.model.Collaboration.Pool;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Lays out every valid fixture and checks what must hold for all of them. */
class FixtureLayoutTest {
    /** Fixtures layout refuses for now, with what the refusal must say. */
    private static final Map<String, String> REFUSED = Map.ofEntries(
        Map.entry("collaborations/multiple-pools", "isn't drawn in the diagram"),
        Map.entry("diagram-interchange/missing-coordinates", "isn't drawn in the diagram"),
        Map.entry("diagram-interchange/multiple-diagrams", "more than one diagram"),
        Map.entry("linear/disconnected-nodes", "isn't drawn in the diagram")
    );

    private static final Pattern DIAGRAM = Pattern
        .compile("<bpmndi:BPMNDiagram\\b.*?</bpmndi:BPMNDiagram>", Pattern.DOTALL);

    private static final LayoutOptions OPTIONS = LayoutOptions.defaults();

    static Stream<String> supported() throws IOException {
        return Fixtures.valid().filter(fixture -> !REFUSED.containsKey(fixture));
    }

    static Stream<String> refused() {
        return REFUSED.keySet().stream().sorted();
    }

    @Test
    void everyRefusedFixtureExists() throws IOException {
        assertThat(Fixtures.valid().collect(Collectors.toSet())).containsAll(REFUSED.keySet());
    }

    @ParameterizedTest
    @MethodSource("refused")
    void refusesWhatIsNotSupportedYet(String fixture) {
        BpmnDocument input = Fixtures.read(fixture);

        assertThatThrownBy(() -> layout(input))
            .isInstanceOfSatisfying(
                BpmnLayoutException.class,
                e -> assertThat(e.isUnsupported()).isTrue()
            )
            .hasMessageContaining(REFUSED.get(fixture));
    }

    @ParameterizedTest
    @MethodSource("supported")
    void layingOutTwiceChangesNothingMore(String fixture) {
        LayoutResult once = layout(Fixtures.read(fixture));
        LayoutResult twice = layout(once.document());

        assertThat(twice.isChanged()).isFalse();
        assertThat(twice.document().toBytes()).isEqualTo(once.document().toBytes());
    }

    @ParameterizedTest
    @MethodSource("supported")
    void changesNothingOutsideTheDiagram(String fixture) {
        BpmnDocument input = Fixtures.read(fixture);
        BpmnDocument output = layout(input).document();

        assertThat(DIAGRAM.matcher(output.text()).replaceAll(""))
            .isEqualTo(DIAGRAM.matcher(input.text()).replaceAll(""));
    }

    @ParameterizedTest
    @MethodSource("supported")
    void givesShapesTheirSizesWithoutOverlaps(String fixture) {
        BpmnDocument output = layout(Fixtures.read(fixture)).document();
        DiagramGeometry geometry = output.geometry();

        for (ControlFlowGraph graph : graphs(output)) {
            List<String> nodes = graph.nodes();
            for (String id : nodes) {
                Box box = geometry.box(id).orElseThrow();
                String type = output.summary(id).type();
                if (output.scope(id).isEmpty()) {
                    int width = type.endsWith("Gateway")
                        ? OPTIONS.gatewaySize()
                        : type.endsWith("Event") ? OPTIONS.eventSize() : OPTIONS.activityWidth();
                    assertThat(box.width()).as(id).isEqualTo(width);
                }
                for (String other : nodes) {
                    if (!other.equals(id) && !isAttachedTo(graph, id, other)) {
                        assertThat(hasOverlap(box, geometry.box(other).orElseThrow()))
                            .as(id + " and " + other)
                            .isFalse();
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @MethodSource("supported")
    void putsTheContentOfSubprocessesInsideThemWithPadding(String fixture) {
        BpmnDocument output = layout(Fixtures.read(fixture)).document();
        DiagramGeometry geometry = output.geometry();

        for (ControlFlowGraph graph : graphs(output)) {
            if (output.scope(graph.scope().id()).orElseThrow().parentId() == null) {
                continue;
            }
            Box frame = geometry.box(graph.scope().id()).orElseThrow();
            for (String id : graph.nodes()) {
                Box box = geometry.box(id).orElseThrow();
                int padding = OPTIONS.subprocessPadding();
                assertThat(box.x()).as(id).isGreaterThanOrEqualTo(frame.x() + padding);
                assertThat(box.y()).as(id).isGreaterThanOrEqualTo(frame.y() + padding);
                assertThat(box.x() + box.width()).as(id)
                    .isLessThanOrEqualTo(frame.x() + frame.width() - padding);
                assertThat(box.y() + box.height()).as(id)
                    .isLessThanOrEqualTo(frame.y() + frame.height() - padding);
            }
        }
    }

    @ParameterizedTest
    @MethodSource("supported")
    void stacksLanesInsideTheirPoolAndShapesInsideTheirLane(String fixture) {
        BpmnDocument output = layout(Fixtures.read(fixture)).document();
        DiagramGeometry geometry = output.geometry();

        for (Pool pool : output.collaboration().pools()) {
            Box box = geometry.box(pool.id()).orElseThrow();
            if (pool.processId() == null) {
                continue;
            }
            double top = box.y();
            List<Lane> lanes = output.lanes(pool.processId())
                .stream()
                .sorted(
                    Comparator.comparingDouble(lane -> geometry.box(lane.id()).orElseThrow().y())
                )
                .toList();
            for (Lane lane : lanes) {
                Box band = geometry.box(lane.id()).orElseThrow();
                assertThat(band).as(lane.id())
                    .isEqualTo(new Box(box.x() + 30, top, box.width() - 30, band.height()));
                top += band.height();
                for (String id : lane.flowNodeIds()) {
                    if (output.summary(id).type().equals("boundaryEvent")) {
                        continue;
                    }
                    Box shape = geometry.box(id).orElseThrow();
                    assertThat(shape.y()).as(id).isGreaterThan(band.y());
                    assertThat(shape.y() + shape.height()).as(id)
                        .isLessThan(band.y() + band.height());
                    assertThat(shape.x()).as(id).isGreaterThan(band.x() + 30);
                }
            }
            if (!output.lanes(pool.processId()).isEmpty()) {
                assertThat(top).as(pool.id()).isEqualTo(box.y() + box.height());
            }
        }
    }

    @ParameterizedTest
    @MethodSource("supported")
    void drawsMessageFlowsAtRightAnglesFromShapeToShape(String fixture) {
        BpmnDocument output = layout(Fixtures.read(fixture)).document();
        DiagramGeometry geometry = output.geometry();

        for (MessageFlow flow : output.collaboration().messageFlows()) {
            List<Point> points = geometry.waypoints(flow.id());
            for (int i = 1; i < points.size(); i++) {
                Point from = points.get(i - 1);
                Point to = points.get(i);
                assertThat(from.x() == to.x() || from.y() == to.y()).as(flow.id()).isTrue();
            }
            assertThat(isOnBorder(points.get(0), geometry.box(flow.source()).orElseThrow()))
                .as(flow.id() + " starts on " + flow.source())
                .isTrue();
            assertThat(
                isOnBorder(points.get(points.size() - 1), geometry.box(flow.target()).orElseThrow())
            ).as(flow.id() + " ends on " + flow.target()).isTrue();
        }
    }

    @ParameterizedTest
    @MethodSource("supported")
    void putsEventSubprocessesBelowEverythingElseInTheirScope(String fixture) {
        BpmnDocument output = layout(Fixtures.read(fixture)).document();
        DiagramGeometry geometry = output.geometry();

        for (ControlFlowGraph graph : graphs(output)) {
            List<String> handlers = graph.eventSubProcesses();
            for (String handler : handlers) {
                double top = geometry.box(handler).orElseThrow().y();
                for (String id : graph.nodes()) {
                    if (!handlers.contains(id) && isInOneLane(output, graph, handler, id)) {
                        Box box = geometry.box(id).orElseThrow();
                        assertThat(box.y() + box.height()).as(id).isLessThan(top);
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @MethodSource("supported")
    void drawsConnectionsAtRightAnglesFromShapeToShape(String fixture) {
        BpmnDocument output = layout(Fixtures.read(fixture)).document();
        DiagramGeometry geometry = output.geometry();

        for (ControlFlowEdge flow : edges(output)) {
            if (!flow.isSequenceFlow()) {
                continue;
            }
            List<Point> points = geometry.waypoints(flow.id());
            for (int i = 1; i < points.size(); i++) {
                Point from = points.get(i - 1);
                Point to = points.get(i);
                assertThat(from.x() == to.x() || from.y() == to.y()).as(flow.id()).isTrue();
            }
            assertThat(isOnBorder(points.get(0), geometry.box(flow.source()).orElseThrow()))
                .as(flow.id() + " starts on " + flow.source())
                .isTrue();
            assertThat(
                isOnBorder(points.get(points.size() - 1), geometry.box(flow.target()).orElseThrow())
            ).as(flow.id() + " ends on " + flow.target()).isTrue();
        }
    }

    @ParameterizedTest
    @MethodSource("supported")
    void drawsNoConnectionThroughAShape(String fixture) {
        BpmnDocument output = layout(Fixtures.read(fixture)).document();
        DiagramGeometry geometry = output.geometry();
        Map<String, List<String>> ends = new LinkedHashMap<>();
        edges(output).stream()
            .filter(ControlFlowEdge::isSequenceFlow)
            .forEach(flow -> ends.put(flow.id(), List.of(flow.source(), flow.target())));
        output.collaboration()
            .messageFlows()
            .forEach(flow -> ends.put(flow.id(), List.of(flow.source(), flow.target())));
        List<String> obstacles = nodes(output).stream()
            .filter(id -> output.scope(id).isEmpty())
            .filter(id -> !output.summary(id).type().equals("boundaryEvent"))
            .toList();

        ends.forEach((flow, between) -> {
            List<Point> points = geometry.waypoints(flow);
            for (String id : obstacles) {
                if (between.contains(id)) {
                    continue;
                }
                Box box = geometry.box(id).orElseThrow();
                for (int i = 1; i < points.size(); i++) {
                    assertThat(isPassingThrough(points.get(i - 1), points.get(i), box))
                        .as(flow + " through " + id)
                        .isFalse();
                }
            }
        });
    }

    @ParameterizedTest
    @MethodSource("supported")
    void runsLeftToRightExceptForLoops(String fixture) {
        BpmnDocument output = layout(Fixtures.read(fixture)).document();

        for (ControlFlowGraph graph : graphs(output)) {
            Set<ControlFlowEdge> loops = Set
                .copyOf(DeferredJoinTraversal.traverse(graph).backEdges());
            for (ControlFlowEdge flow : graph.edges()) {
                if (flow.isSequenceFlow() && !loops.contains(flow)) {
                    Box source = output.geometry().box(flow.source()).orElseThrow();
                    Box target = output.geometry().box(flow.target()).orElseThrow();
                    assertThat(target.x()).as(flow.id()).isGreaterThan(source.x() + source.width());
                }
            }
        }
    }

    @ParameterizedTest
    @MethodSource("supported")
    void keepsTheTopLeftCornerOfTheDiagramUpToTheGrid(String fixture) {
        BpmnDocument input = Fixtures.read(fixture);
        BpmnDocument output = layout(input).document();
        List<String> pools = input.collaboration().pools().stream().map(Pool::id).toList();
        List<String> nodes = pools.isEmpty() ? graph(input).nodes() : pools;

        Point before = corner(input, nodes);
        Point after = corner(output, nodes);
        assertThat(after.x() - before.x()).isGreaterThanOrEqualTo(0).isLessThan(OPTIONS.gridSize());
        assertThat(after.y() - before.y()).isGreaterThanOrEqualTo(0).isLessThan(OPTIONS.gridSize());
    }

    @ParameterizedTest
    @MethodSource("supported")
    void putsTheCentresOfShapesOnTheGrid(String fixture) {
        BpmnDocument output = layout(Fixtures.read(fixture)).document();

        for (String id : nodes(output)) {
            Box box = output.geometry().box(id).orElseThrow();
            assertThat(box.centerX() % OPTIONS.gridSize()).as(id).isZero();
            assertThat(box.centerY() % OPTIONS.gridSize()).as(id).isZero();
        }
    }

    @ParameterizedTest
    @MethodSource("supported")
    void matchesTheExpectedLayout(String fixture) {
        if (Files.exists(Fixtures.ROOT.resolve(fixture).resolve("expected-layout.bpmn"))) {
            assertThat(layout(Fixtures.read(fixture)).document().text())
                .isEqualTo(Fixtures.read(fixture, "expected-layout.bpmn").text());
        }
    }

    private static LayoutResult layout(BpmnDocument document) {
        return new BpmnLayout(OPTIONS).layout(document);
    }

    private static ControlFlowGraph graph(BpmnDocument document) {
        return ControlFlowGraph.of(document.scopes().get(0));
    }

    /** Whether the two are in the same lane of their process, or their scope has no lanes. */
    private static boolean isInOneLane(
        BpmnDocument document,
        ControlFlowGraph graph,
        String one,
        String other
    ) {
        if (document.scope(graph.scope().id()).orElseThrow().parentId() != null) {
            return true;
        }
        List<Lane> lanes = document.lanes(graph.scope().id());
        return lanes.isEmpty()
               || lanes.stream()
                   .anyMatch(
                       lane -> lane.flowNodeIds().contains(one)
                               && lane.flowNodeIds().contains(other)
                   );
    }

    private static List<ControlFlowGraph> graphs(BpmnDocument document) {
        return ControlFlowGraph.of(document);
    }

    private static List<String> nodes(BpmnDocument document) {
        return graphs(document).stream().flatMap(graph -> graph.nodes().stream()).toList();
    }

    private static List<ControlFlowEdge> edges(BpmnDocument document) {
        return graphs(document).stream().flatMap(graph -> graph.edges().stream()).toList();
    }

    /** Whether one of the two is a boundary event attached to the other. */
    private static boolean isAttachedTo(ControlFlowGraph graph, String one, String other) {
        return graph.outgoing(one)
            .stream()
            .anyMatch(edge -> !edge.isSequenceFlow() && edge.target().equals(other))
               || graph.outgoing(other)
                   .stream()
                   .anyMatch(edge -> !edge.isSequenceFlow() && edge.target().equals(one));
    }

    @ParameterizedTest
    @MethodSource("supported")
    void putsBoundaryEventsOnTheBottomOfTheirActivity(String fixture) {
        BpmnDocument output = layout(Fixtures.read(fixture)).document();

        for (ControlFlowEdge attachment : edges(output)) {
            if (!attachment.isSequenceFlow()) {
                Box host = output.geometry().box(attachment.source()).orElseThrow();
                Box event = output.geometry().box(attachment.target()).orElseThrow();
                assertThat(event.centerY()).isEqualTo(host.y() + host.height());
                assertThat(event.centerX()).isBetween(host.x(), host.x() + host.width());
            }
        }
    }

    /** Whether a horizontal or vertical segment runs through the inside of the box. */
    private static boolean isPassingThrough(Point from, Point to, Box box) {
        if (from.x() == to.x()) {
            return box.x() < from.x()
                   && from.x() < box.x() + box.width()
                   && Math.max(Math.min(from.y(), to.y()), box.y()) < Math
                       .min(Math.max(from.y(), to.y()), box.y() + box.height());
        }
        return box.y() < from.y()
               && from.y() < box.y() + box.height()
               && Math.max(Math.min(from.x(), to.x()), box.x()) < Math
                   .min(Math.max(from.x(), to.x()), box.x() + box.width());
    }

    private static boolean hasOverlap(Box a, Box b) {
        return a.x() < b.x() + b.width()
               && b.x() < a.x() + a.width()
               && a.y() < b.y() + b.height()
               && b.y() < a.y() + a.height();
    }

    private static boolean isOnBorder(Point point, Box box) {
        boolean isInsideX = point.x() >= box.x() && point.x() <= box.x() + box.width();
        boolean isInsideY = point.y() >= box.y() && point.y() <= box.y() + box.height();
        boolean isOnVertical = point.x() == box.x() || point.x() == box.x() + box.width();
        boolean isOnHorizontal = point.y() == box.y() || point.y() == box.y() + box.height();
        return isInsideX && isInsideY && (isOnVertical || isOnHorizontal);
    }

    private static Point corner(BpmnDocument document, List<String> nodes) {
        DiagramGeometry geometry = document.geometry();
        return new Point(
            nodes.stream()
                .mapToDouble(id -> geometry.box(id).orElseThrow().x())
                .min()
                .orElseThrow(),
            nodes.stream().mapToDouble(id -> geometry.box(id).orElseThrow().y()).min().orElseThrow()
        );
    }
}
