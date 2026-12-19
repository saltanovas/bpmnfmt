package io.github.saltanovas.bpmnfmt.layout;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import org.junit.jupiter.api.Test;

class RoutesTest {
    private static final Box TASK = new Box(100, 100, 100, 80);
    private static final Box GATEWAY = new Box(100, 115, 50, 50);

    @Test
    void connectsShapesInOneRowWithAStraightLine() {
        Box next = new Box(250, 100, 100, 80);

        assertThat(Routes.modelerStyle(TASK, false, next, List.of())).hasValue(
            List.of(new Point(200, 140), new Point(250, 140))
        );
    }

    @Test
    void leavesAGatewayThroughTheCornerFacingTheTarget() {
        Box below = new Box(250, 220, 100, 80);
        Box above = new Box(250, -20, 100, 80);

        assertThat(Routes.modelerStyle(GATEWAY, true, below, List.of())).hasValue(
            List.of(new Point(125, 165), new Point(125, 260), new Point(250, 260))
        );
        assertThat(Routes.modelerStyle(GATEWAY, true, above, List.of())).hasValue(
            List.of(new Point(125, 115), new Point(125, 20), new Point(250, 20))
        );
    }

    @Test
    void entersATargetAboveFromItsBottomAndBelowFromItsTop() {
        Box above = new Box(300, -15, 50, 50);
        Box below = new Box(300, 245, 50, 50);

        assertThat(Routes.modelerStyle(TASK, false, above, List.of())).hasValue(
            List.of(new Point(200, 140), new Point(325, 140), new Point(325, 35))
        );
        assertThat(Routes.modelerStyle(TASK, false, below, List.of())).hasValue(
            List.of(new Point(200, 140), new Point(325, 140), new Point(325, 245))
        );
    }

    @Test
    void leavesConnectionsThatWouldCrossAShapeToElk() {
        Box next = new Box(400, 100, 100, 80);
        Box between = new Box(250, 100, 100, 80);

        assertThat(Routes.modelerStyle(TASK, false, next, List.of(between))).isEmpty();
    }

    @Test
    void leavesConnectionsThatGoBackToElk() {
        Box behind = new Box(0, 100, 50, 80);

        assertThat(Routes.modelerStyle(TASK, false, behind, List.of())).isEmpty();
    }
}
