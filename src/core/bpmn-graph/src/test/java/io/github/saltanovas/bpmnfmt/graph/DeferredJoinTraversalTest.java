package io.github.saltanovas.bpmnfmt.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class DeferredJoinTraversalTest {
    @Test
    void followsEachBranchCompletelyBeforeTheSharedContinuation() {
        // The specification's example: D is shared by both branches, so it follows both.
        ControlFlowGraph graph = new TestProcess().flows(
            "Start->Gateway",
            "Gateway->A",
            "Gateway->C",
            "A->B",
            "B->D",
            "C->D",
            "D->End"
        ).graph();

        assertThat(order(graph)).containsExactly("Start", "Gateway", "A", "B", "C", "D", "End");
    }

    @Test
    void waitsForEveryBranchWhenBranchesMergeIntoAnOrdinaryTask() {
        ControlFlowGraph graph = new TestProcess().flows(
            "Start->G",
            "G->A",
            "G->B1",
            "B1->B2",
            "B2->B3",
            "A->D",
            "B3->D",
            "D->End"
        ).graph();

        assertThat(order(graph)).containsExactly("Start", "G", "A", "B1", "B2", "B3", "D", "End");
    }

    @Test
    void continuesAfterPartialMergeBeforeTheRemainingBranch() {
        ControlFlowGraph graph = new TestProcess().flows(
            "Start->G",
            "G->A",
            "G->B",
            "G->C",
            "A->J",
            "B->J",
            "J->D",
            "D->End",
            "C->End"
        ).graph();

        assertThat(order(graph)).containsExactly("Start", "G", "A", "B", "J", "D", "C", "End");
    }

    @Test
    void classifiesLoopBackEdgesByTopologyNotDirection() {
        ControlFlowGraph graph = new TestProcess().flows("Start->Merge", "Merge->Work", "Work->G", "G->End", "G->Merge")
            .graph();

        DeferredJoinTraversal.Result result = DeferredJoinTraversal.traverse(graph);

        assertThat(result.backEdges()).extracting(ControlFlowEdge::id).containsExactly("F_G_Merge");
        assertThat(result.order()).containsExactly("Start", "Merge", "Work", "G", "End");
    }

    @Test
    void findsBothBackEdgesOfNestedLoops() {
        ControlFlowGraph graph = ControlFlowGraph.of(Fixtures.read("cyclic/nested-loops").scopes().get(0));

        assertThat(DeferredJoinTraversal.traverse(graph).backEdges()).extracting(ControlFlowEdge::id)
            .containsExactlyInAnyOrder("F_G2_M2", "F_G1_M1");
    }

    @Test
    void visitsAllStartEventsFirst() {
        ControlFlowGraph graph = new TestProcess().flows("Start1->A", "Start2->B", "A->J", "B->J", "J->End").graph();

        assertThat(order(graph)).containsExactly("Start1", "Start2", "A", "B", "J", "End");
    }

    @Test
    void visitsBoundaryEventsWithTheirHostAndTheirPathsAsBranches() {
        ControlFlowGraph graph = new TestProcess().flows("Start->Work", "Work->Next", "Next->End")
            .boundary("BoundaryTimeout", "Work")
            .flows("BoundaryTimeout->Escalate", "Escalate->EndLate")
            .graph();

        assertThat(order(graph)).containsExactly(
            "Start",
            "Work",
            "BoundaryTimeout",
            "Next",
            "End",
            "Escalate",
            "EndLate"
        );
    }

    @Test
    void placesDisconnectedNodesAfterTheWalkAndEventSubprocessesLast() {
        ControlFlowGraph graph = new TestProcess().node("EsubCancel")
            .node("Orphan")
            .flows("Start->A", "A->End")
            .graph();

        DeferredJoinTraversal.Result result = DeferredJoinTraversal.traverse(graph);

        assertThat(result.order()).containsExactly("Start", "A", "End", "Orphan", "EsubCancel");
    }

    @Test
    void usesTheGivenBranchOrder() {
        ControlFlowGraph graph = new TestProcess().flows("Start->G", "G->Low", "G->High", "Low->J", "High->J").graph();
        Comparator<ControlFlowEdge> highFirst = Comparator.comparing(
            (ControlFlowEdge edge) -> !edge.target().equals("High")
        );

        assertThat(DeferredJoinTraversal.traverse(graph, graph.declarationOrder(), highFirst).order()).containsExactly(
            "Start",
            "G",
            "High",
            "Low",
            "J"
        );
    }

    static List<String> validFixtures() throws Exception {
        return Fixtures.valid().toList();
    }

    @ParameterizedTest
    @MethodSource("validFixtures")
    void visitsEveryNodeOfEveryFixtureOnceWithoutFallback(String fixture) {
        for (ControlFlowGraph graph : ControlFlowGraph.of(Fixtures.read(fixture))) {
            DeferredJoinTraversal.Result result = DeferredJoinTraversal.traverse(graph);

            assertThat(result.order()).containsExactlyInAnyOrderElementsOf(graph.nodes());
            assertForwardEdgesPointForward(graph, result);
        }
    }

    static IntStream seeds() {
        return IntStream.range(0, 300);
    }

    /**
     * Arbitrary, also unstructured, graphs with cross and back edges, self-loops, parallel flows and boundary events:
     * the traversal is total, places every forward flow's source before its target, and does not depend on declaration
     * order.
     */
    @ParameterizedTest
    @MethodSource("seeds")
    void isTotalOrderedAndIndependentOfDeclarationOrderOnRandomGraphs(int seed) {
        Random random = new Random(seed);
        TestProcess process = randomProcess(random);
        TestProcess shuffled = randomProcess(new Random(seed));
        List<String> nodes = new ArrayList<>(process.graph().nodes());
        Collections.shuffle(nodes, random);
        List<String> flows = new ArrayList<>(process.flowIds());
        Collections.shuffle(flows, random);
        shuffled.declare(nodes).declareFlows(flows);

        DeferredJoinTraversal.Result result = byId(process.graph());
        assertThat(result.order()).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(process.graph().nodes());
        assertThat(result.order().get(0)).isEqualTo("Start");
        assertForwardEdgesPointForward(process.graph(), result);

        DeferredJoinTraversal.Result again = byId(shuffled.graph());
        assertThat(again.order()).isEqualTo(result.order());
        assertThat(again.backEdges()).extracting(ControlFlowEdge::id)
            .containsExactlyInAnyOrderElementsOf(result.backEdges().stream().map(ControlFlowEdge::id).toList());
    }

    private static TestProcess randomProcess(Random random) {
        TestProcess process = new TestProcess();
        int size = 3 + random.nextInt(30);
        List<String> ids = new ArrayList<>();
        ids.add("Start");
        for (int i = 1; i < size; i++) {
            ids.add((random.nextInt(3) == 0 ? "G" : "N") + i);
        }
        for (int i = 1; i < size; i++) {
            // Everything is reachable from the start.
            process.flows(ids.get(random.nextInt(i)) + "->" + ids.get(i));
        }
        for (int i = random.nextInt(size + 1); i > 0; i--) {
            String source = ids.get(random.nextInt(size));
            String target = ids.get(1 + random.nextInt(size - 1));
            process.flows(source + "->" + target);
        }
        List<String> tasks = ids.stream().filter(id -> id.startsWith("N")).toList();
        for (int i = 0; i < Math.min(2, tasks.size()); i++) {
            process.boundary("Boundary" + i, tasks.get(i)).flows("Boundary" + i + "->" + ids.get(1 + i));
        }
        process.flows(ids.get(random.nextInt(size)) + "->End");
        return process;
    }

    private static DeferredJoinTraversal.Result byId(ControlFlowGraph graph) {
        return DeferredJoinTraversal.traverse(
            graph,
            Comparator.naturalOrder(),
            Comparator.comparing(ControlFlowEdge::id)
        );
    }

    private static List<String> order(ControlFlowGraph graph) {
        return DeferredJoinTraversal.traverse(graph).order();
    }

    private static void assertForwardEdgesPointForward(ControlFlowGraph graph, DeferredJoinTraversal.Result result) {
        for (ControlFlowEdge edge : graph.edges()) {
            if (!result.backEdges().contains(edge) && !edge.isSelfLoop()) {
                assertThat(result.order().indexOf(edge.source())).as(edge.id())
                    .isLessThan(result.order().indexOf(edge.target()));
            }
        }
    }
}
