package io.github.saltanovas.bpmnfmt.model;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import org.junit.jupiter.api.Test;

class DiagramGeometryTest {
    @Test
    void readsShapesAndEdges() {
        DiagramGeometry geometry = Fixtures.read("linear/linear").geometry();

        assertThat(geometry.box("Task_A")).contains(new Box(300, 100, 100, 80));
        assertThat(geometry.box("Task_A").orElseThrow().centerY()).isEqualTo(140);
        assertThat(geometry.waypoints("Flow_Start_Task_A"))
            .containsExactly(new Point(218, 140), new Point(300, 140));
        assertThat(geometry.box("Nothing")).isEmpty();
        assertThat(geometry.waypoints("Nothing")).isEmpty();
    }

    @Test
    void takesTheFirstDiagramWhenAnElementIsDrawnTwice() {
        DiagramGeometry geometry = Fixtures.read("diagram-interchange/multiple-diagrams")
            .geometry();

        assertThat(geometry.box("Top")).contains(new Box(450, -20, 100, 80));
    }
}
