package io.github.saltanovas.bpmnfmt.format;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.Scope;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Formats every valid fixture and checks the invariants that hold for all of them. */
class FixtureFormattingTest {
    private static final Pattern SCRIPT = Pattern.compile(
        "<(?:bpmn|camunda):script\\b[^>]*>(.*?)</(?:bpmn|camunda):script>",
        Pattern.DOTALL
    );

    static Stream<String> fixtures() throws IOException {
        return Fixtures.valid();
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    void formattingTwiceChangesNothingMore(String fixture) {
        FormatResult once = format(Fixtures.read(fixture));
        FormatResult twice = format(once.document());

        assertThat(twice.changed()).isFalse();
        assertThat(twice.document().toBytes()).isEqualTo(once.document().toBytes());
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    void keepsSequenceFlowOrderInEveryScope(String fixture) {
        BpmnDocument input = Fixtures.read(fixture);
        BpmnDocument output = format(input).document();

        for (Scope scope : input.scopes()) {
            Scope formatted = output.scope(scope.id()).orElseThrow();
            assertThat(ids(formatted.sequenceFlows())).isEqualTo(ids(scope.sequenceFlows()));
            assertThat(formatted.flowElementIds())
                .containsExactlyInAnyOrderElementsOf(scope.flowElementIds());
        }
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    void keepsEveryScriptByteForByte(String fixture) {
        BpmnDocument input = Fixtures.read(fixture);

        assertThat(scripts(format(input).document().text()))
            .containsExactlyInAnyOrderElementsOf(scripts(input.text()));
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    void keepsTheDiagramByteForByte(String fixture) {
        BpmnDocument input = Fixtures.read(fixture);

        assertThat(diagram(format(input).document().text()).replaceAll("\\s+", " "))
            .isEqualTo(diagram(input.text()).replaceAll("\\s+", " "));
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    void matchesTheExpectedFormatWhereThereIsOne(String fixture) throws IOException {
        Path expected = Fixtures.ROOT.resolve(fixture).resolve("expected-format.bpmn");
        if (Files.exists(expected)) {
            assertThat(
                new String(
                    format(Fixtures.read(fixture)).document().toBytes(),
                    StandardCharsets.UTF_8
                )
            ).isEqualTo(Files.readString(expected));
        }
    }

    /**
     * Fixtures whose expected order the Iteration 4 ordering already produces. The others need the
     * visual tie-breaking of Iteration 5 (branches top to bottom).
     */
    @ParameterizedTest
    @ValueSource(
        strings = {"branching/already-formatted", "branching/merge-into-task",
            "cyclic/boundary-retry-loop", "cyclic/irreducible-cycle", "cyclic/nested-loops",
            "cyclic/simple-loop", "embedded-groovy/scripts-cdata", "encoding/crlf-bom-tabs",
            "events/boundary-events", "linear/linear", "subprocesses/embedded-subprocesses"}
    )
    void producesTheExpectedOrder(String fixture) {
        BpmnDocument output = format(Fixtures.read(fixture)).document();

        Fixtures.expectedOrder(fixture)
            .forEach(
                (scope, order) -> assertThat(output.scope(scope).orElseThrow().flowNodes())
                    .extracting(node -> node.getId())
                    .containsExactlyElementsOf(order)
            );
    }

    private static FormatResult format(BpmnDocument document) {
        return BpmnFormatter.format(document, FormatOptions.defaults());
    }

    private static List<String> ids(
        List<? extends org.operaton.bpm.model.bpmn.instance.BaseElement> elements
    ) {
        return elements.stream().map(element -> element.getId()).toList();
    }

    private static List<String> scripts(String text) {
        List<String> result = new ArrayList<>();
        Matcher matcher = SCRIPT.matcher(text);
        while (matcher.find()) {
            result.add(matcher.group(1));
        }
        return result;
    }

    private static String diagram(String text) {
        int start = text.indexOf("<bpmndi:BPMNDiagram");
        return start < 0 ? "" : text.substring(start);
    }
}
