package io.github.saltanovas.bpmnfmt.graph;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Ties the control flow leaves open are broken by the drawing: top to bottom. */
class VisualOrderTest {
    @Test
    void takesBranchesTopToBottomWhateverTheirDeclarationOrder() {
        TestProcess process = new TestProcess().flows("Start->G", "G->Low", "G->High")
            .at("Start", 0, 100)
            .at("G", 100, 100)
            .at("Low", 300, 300)
            .at("High", 300, 0);

        assertThat(order(process)).containsExactly("Start", "G", "High", "Low");
    }

    @Test
    void takesTheRowFromTheLastHorizontalSegmentOfTheBranch() {
        // Around is drawn on top, but its branch runs along y=500, below Middle's row, and then
        // comes up into Around from below.
        TestProcess process = new TestProcess().flows("Start->G", "G->Around", "G->Middle")
            .at("Start", 0, 100)
            .at("G", 100, 100)
            .at("Around", 300, 0)
            .at("Middle", 300, 200)
            .route("F_G_Around", 150, 180, 150, 500, 350, 500, 350, 80)
            .route("F_G_Middle", 150, 180, 150, 240, 300, 240);

        assertThat(order(process)).containsExactly("Start", "G", "Middle", "Around");
    }

    @Test
    void takesUndrawnBranchesLastInDeclarationOrder() {
        TestProcess process = new TestProcess().flows("Start->G", "G->Hidden", "G->Drawn")
            .at("Drawn", 300, 900);

        assertThat(order(process)).containsExactly("Start", "G", "Drawn", "Hidden");
    }

    @Test
    void ordersUnconnectedNodesTopToBottomThenLeftToRight() {
        TestProcess process = new TestProcess().flows("Start->A")
            .node("Right")
            .node("Left")
            .node("Top")
            .at("Start", 0, 0)
            .at("A", 100, 0)
            .at("Right", 400, 200)
            .at("Left", 100, 200)
            .at("Top", 300, 100);

        assertThat(order(process)).containsExactly("Start", "A", "Top", "Left", "Right");
    }

    private static List<String> order(TestProcess process) {
        BpmnDocument document = process.document();
        ControlFlowGraph graph = ControlFlowGraph.of(document.scopes().get(0));
        VisualOrder visual = VisualOrder.of(document.geometry());
        return DeferredJoinTraversal.traverse(graph, visual.nodes(), visual.branches()).order();
    }
}
