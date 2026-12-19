package io.github.saltanovas.bpmnfmt.layout;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import org.junit.jupiter.api.Test;

class GridSnapTest {
    private static final Box EVENT = new Box(2, 2, 36, 36);
    private static final Box TASK = new Box(88, -20, 100, 80);
    private static final Box BELOW = new Box(88, 100, 100, 80);

    @Test
    void movesCentresRightAndDownToTheNextGridLine() {
        GridSnap grid = GridSnap.of(List.of(EVENT, TASK, BELOW), 10);

        assertThat(grid.box(EVENT)).isEqualTo(new Box(2, 2, 36, 36));
        // 138 + 2 already moved = 140; 20 + 0 = 20; 140 is already on the grid.
        assertThat(grid.box(TASK)).isEqualTo(new Box(90, -20, 100, 80));
        assertThat(grid.box(BELOW)).isEqualTo(new Box(90, 100, 100, 80));
    }

    @Test
    void neverMovesThingsCloserTogether() {
        Box first = new Box(0, 0, 10, 10);
        Box second = new Box(12, 0, 10, 10);
        GridSnap grid = GridSnap.of(List.of(first, second), 10);

        assertThat(grid.box(first)).isEqualTo(new Box(5, 5, 10, 10));
        assertThat(grid.box(second)).isEqualTo(new Box(25, 5, 10, 10));
    }

    @Test
    void movesPointsWithTheNearestCentreBeforeThem() {
        GridSnap grid = GridSnap.of(List.of(EVENT, TASK), 10);

        // Right of the event's centre (20, moved 0) and left of the task's (138, moved 2).
        assertThat(grid.point(new Point(100, 20))).isEqualTo(new Point(100, 20));
        assertThat(grid.point(new Point(138, 20))).isEqualTo(new Point(140, 20));
        // Before every centre: moves with the first.
        assertThat(grid.point(new Point(-50, -50))).isEqualTo(new Point(-50, -50));
    }

    @Test
    void aGridOfOnePutsCentresOnWholeNumbers() {
        Box box = new Box(0.25, 0.5, 10, 10);

        assertThat(GridSnap.of(List.of(box), 1).box(box)).isEqualTo(new Box(1, 1, 10, 10));
    }
}
