package io.github.saltanovas.bpmnfmt.layout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import io.github.saltanovas.bpmnfmt.model.SourceSpan;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TextEditsTest {
    @Test
    void writesWholeNumbersWithoutADecimalPoint() {
        assertThat(TextEdits.number(100.0)).isEqualTo("100");
        assertThat(TextEdits.number(-0.0)).isEqualTo("0");
        assertThat(TextEdits.number(12.5)).isEqualTo("12.5");
    }

    @Test
    void replacesOnlyTheValues() {
        String text = "<dc:Bounds  y = '2' x=\"1\" width=\"3\" height=\"4\"/>";
        TextEdits edits = new TextEdits(text);

        edits.setCoordinates(new SourceSpan(0, text.length()), Map.of("x", 10.0, "y", 20.0));

        assertThat(edits.apply())
            .isEqualTo("<dc:Bounds  y = '20' x=\"10\" width=\"3\" height=\"4\"/>");
    }

    @Test
    void writesNewWaypointsLikeTheOldOnes() {
        String text = "<e>\n  <di:waypoint x='1' y='2'/>\n  <di:waypoint x='3' y='4'/>\n</e>";
        int first = text.indexOf("<di:");
        int second = text.indexOf("<di:", first + 1);
        TextEdits edits = new TextEdits(text);

        edits.setWaypoints(
            List.of(
                new SourceSpan(first, text.indexOf("/>", first) + 2),
                new SourceSpan(second, text.indexOf("/>", second) + 2)
            ),
            List.of(new Point(5, 6), new Point(7, 6), new Point(7, 8))
        );

        assertThat(edits.apply()).isEqualTo(
            "<e>\n  <di:waypoint x='5' y='6'/>\n  <di:waypoint x='7' y='6'/>\n"
                + "  <di:waypoint x='7' y='8'/>\n</e>"
        );
    }

    @Test
    void refusesToSetACoordinateTheTagDoesNotHave() {
        String text = "<dc:Bounds x=\"1\"/>";
        TextEdits edits = new TextEdits(text);

        assertThatThrownBy(
            () -> edits.setCoordinates(new SourceSpan(0, text.length()), Map.of("y", 2.0))
        ).isInstanceOf(IllegalStateException.class);
    }
}
