package io.github.saltanovas.bpmnfmt.format;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.saltanovas.bpmnfmt.model.SourceSpan;
import java.util.List;
import org.junit.jupiter.api.Test;

class TextChunksTest {
    @Test
    void aChunkTakesTheCommentLinesAboveItsElementAndEndsAtTheLineBreakAfterIt() {
        String text = "<p>\n  <!-- about a -->\n  <a/>\n  <b/> <!-- about b -->\n</p>";
        SourceSpan a = span(text, "<a/>");
        SourceSpan b = span(text, "<b/>");

        List<Integer> boundaries = TextChunks.boundaries(text, List.of(a, b));

        assertThat(text.substring(boundaries.get(0), boundaries.get(1)))
            .isEqualTo("\n  <!-- about a -->\n  <a/>");
        assertThat(text.substring(boundaries.get(1), boundaries.get(2)))
            .isEqualTo("\n  <b/> <!-- about b -->");
    }

    @Test
    void elementsCanMoveOnlyIfNothingButWhitespaceAndCommentsSeparatesThem() {
        String clean = "<a/>\n<!-- c -->\n<b/>";
        String withText = "<a/>\ntext\n<b/>";

        assertThat(
            TextChunks.isSeparatedOnlyByWhitespaceAndComments(
                clean,
                List.of(span(clean, "<a/>"), span(clean, "<b/>"))
            )
        ).isTrue();
        assertThat(
            TextChunks.isSeparatedOnlyByWhitespaceAndComments(
                withText,
                List.of(span(withText, "<a/>"), span(withText, "<b/>"))
            )
        ).isFalse();
    }

    private static SourceSpan span(String text, String element) {
        int start = text.indexOf(element);
        return new SourceSpan(start, start + element.length());
    }
}
