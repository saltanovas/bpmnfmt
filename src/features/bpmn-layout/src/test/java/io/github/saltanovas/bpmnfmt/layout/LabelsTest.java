package io.github.saltanovas.bpmnfmt.layout;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import java.util.List;
import org.junit.jupiter.api.Test;

class LabelsTest {
    private static final Box GATEWAY = new Box(100, 100, 50, 50);

    @Test
    void putsAShapeLabelCentredBelowTheShape() {
        assertThat(Labels.outside(GATEWAY, 60, 14, false, false)).isEqualTo(new Point(95, 157));
    }

    @Test
    void putsItAboveWhenAConnectionUsesTheBottom() {
        assertThat(Labels.outside(GATEWAY, 60, 14, true, false)).isEqualTo(new Point(95, 79));
    }

    @Test
    void putsItAboveAndLeftOfTheConnectionWhenTopAndBottomAreTaken() {
        assertThat(Labels.outside(GATEWAY, 60, 14, true, true)).isEqualTo(new Point(58, 79));
    }

    @Test
    void putsABoundaryEventLabelBelowItRightOfItsConnection() {
        Box event = new Box(132, 162, 36, 36);

        assertThat(Labels.boundary(event)).isEqualTo(new Point(157, 205));
    }

    @Test
    void putsAConnectionLabelAboveAHorizontalMiddleSegment() {
        List<Point> route = List.of(new Point(150, 125), new Point(200, 125));

        assertThat(Labels.flow(route, 20, 14)).isEqualTo(new Point(165, 104));
    }

    @Test
    void putsItRightOfAVerticalMiddleSegment() {
        List<Point> route = List.of(new Point(125, 150), new Point(125, 250), new Point(200, 250));

        assertThat(Labels.flow(route, 20, 14)).isEqualTo(new Point(132, 193));
    }

    @Test
    void putsItBelowTheBottomOfALoop() {
        List<Point> route = List
            .of(new Point(0, 0), new Point(0, 20), new Point(40, 20), new Point(40, 0));

        assertThat(Labels.flow(route, 20, 14)).isEqualTo(new Point(10, 27));
    }

    @Test
    void usesTheMiddleSegmentOfLongerRoutes() {
        List<Point> route = List.of(
            new Point(0, 0),
            new Point(10, 0),
            new Point(10, 100),
            new Point(50, 100),
            new Point(50, 0)
        );

        // Five points: the segment from the second to the third.
        assertThat(Labels.flow(route, 20, 14)).isEqualTo(new Point(17, 43));
    }
}
