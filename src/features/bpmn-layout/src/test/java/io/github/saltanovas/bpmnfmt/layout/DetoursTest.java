package io.github.saltanovas.bpmnfmt.layout;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class DetoursTest {
    private static final Box FIRST = new Box(100, 100, 100, 80);
    private static final Box SECOND = new Box(250, 100, 100, 80);
    private static final Box THIRD = new Box(400, 100, 100, 80);

    @Test
    void runsALoopBackBelowTheShapesItPasses() {
        Map<String, List<Point>> routes = Detours.route(
            List.of(new Detours.Detour("Back", "Second", "First")),
            boxes(),
            List.of(),
            40,
            10
        );

        assertThat(routes.get("Back")).containsExactly(
            new Point(300, 180),
            new Point(300, 220),
            new Point(150, 220),
            new Point(150, 180)
        );
    }

    @Test
    void runsAConnectionFromAShapeToItselfCloseBelowIt() {
        Map<String, List<Point>> routes = Detours.route(
            List.of(new Detours.Detour("Again", "Second", "Second")),
            boxes(),
            List.of(),
            40,
            10
        );

        assertThat(routes.get("Again")).containsExactly(
            new Point(330, 180),
            new Point(330, 200),
            new Point(280, 200),
            new Point(280, 180)
        );
    }

    @Test
    void runsAnOuterLoopBelowAnInnerOneEnteringBesideIt() {
        Map<String, List<Point>> routes = Detours.route(
            List.of(
                new Detours.Detour("Outer", "Third", "First"),
                new Detours.Detour("Inner", "Second", "First")
            ),
            boxes(),
            List.of(),
            40,
            10
        );

        assertThat(route(routes, "Inner").get(1).y()).isEqualTo(220);
        // The inner loop takes the middle of First's bottom, so the outer one enters a quarter
        // along.
        assertThat(routes.get("Outer")).containsExactly(
            new Point(450, 180),
            new Point(450, 240),
            new Point(130, 240),
            new Point(130, 180)
        );
    }

    @Test
    void stacksLoopsThatShareNoEnds() {
        Map<String, Box> boxes = boxes();
        boxes.put("Fourth", new Box(550, 100, 100, 80));
        Map<String, List<Point>> routes = Detours.route(
            List.of(
                new Detours.Detour("Outer", "Fourth", "First"),
                new Detours.Detour("Inner", "Third", "Second")
            ),
            boxes,
            List.of(),
            40,
            10
        );

        assertThat(route(routes, "Inner").get(1).y()).isEqualTo(220);
        assertThat(route(routes, "Outer").get(1).y()).isEqualTo(240);
    }

    @Test
    void goesOverTheTopWhenTheBottomIsTaken() {
        List<Point> taken = List.of(new Point(300, 180), new Point(300, 300));

        Map<String, List<Point>> routes = Detours.route(
            List.of(new Detours.Detour("Back", "Second", "First")),
            boxes(),
            List.of(taken),
            40,
            10
        );

        assertThat(route(routes, "Back").get(0)).isEqualTo(new Point(300, 100));
    }

    @Test
    void takesAForwardConnectionRoundTheShapeInTheWay() {
        Map<String, List<Point>> routes = Detours.route(
            List.of(new Detours.Detour("Skip", "First", "Third")),
            boxes(),
            List.of(),
            40,
            10
        );

        assertThat(routes.get("Skip")).containsExactly(
            new Point(150, 180),
            new Point(150, 220),
            new Point(450, 220),
            new Point(450, 180)
        );
    }

    @Test
    void drawsForwardDetoursBeforeLoops() {
        Map<String, List<Point>> routes = Detours.route(
            List.of(
                new Detours.Detour("Back", "Third", "Second"),
                new Detours.Detour("Skip", "First", "Third")
            ),
            boxes(),
            List.of(),
            40,
            10
        );

        assertThat(route(routes, "Skip").get(0)).isEqualTo(new Point(150, 180));
        assertThat(route(routes, "Back").get(0)).isEqualTo(new Point(450, 100));
        assertThat(routes.keySet()).containsExactly("Back", "Skip");
    }

    @Test
    void leavesOutADetourThatFitsNeitherWay() {
        Map<String, Box> boxes = boxes();
        boxes.put("Above", new Box(250, -40, 100, 80));
        boxes.put("Below", new Box(250, 220, 100, 80));
        boxes.put("Over", new Box(100, -40, 100, 80));
        boxes.put("Under", new Box(100, 220, 100, 80));

        assertThat(
            Detours.route(
                List.of(new Detours.Detour("Back", "Second", "First")),
                boxes,
                List.of(),
                40,
                10
            )
        ).isEmpty();
    }

    private static List<Point> route(Map<String, List<Point>> routes, String id) {
        return Objects.requireNonNull(routes.get(id), id);
    }

    private static Map<String, Box> boxes() {
        Map<String, Box> boxes = new LinkedHashMap<>();
        boxes.put("First", FIRST);
        boxes.put("Second", SECOND);
        boxes.put("Third", THIRD);
        return boxes;
    }
}
