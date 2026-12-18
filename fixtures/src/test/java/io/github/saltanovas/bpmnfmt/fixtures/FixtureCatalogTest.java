package io.github.saltanovas.bpmnfmt.fixtures;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;
import org.operaton.bpm.model.bpmn.instance.FlowNode;
import org.operaton.bpm.model.bpmn.instance.Process;
import org.operaton.bpm.model.bpmn.instance.SubProcess;
import org.operaton.bpm.model.xml.instance.ModelElementInstance;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the fixture collection trustworthy before any feature relies on it.
 *
 * <p>
 * bpmnfmt refuses documents that are not valid against the BPMN schema, so every fixture outside
 * {@code invalid/} must be schema-valid, and every fixture inside it must be refused.
 */
class FixtureCatalogTest {
    /** Set by Maven (see the root pom); a test run without it is a setup error, not a fallback. */
    private static final Path ROOT = Path.of(
        Objects.requireNonNull(
            System.getProperty("bpmnfmt.fixtures"),
            "System property bpmnfmt.fixtures is not set: run the tests through Maven"
        )
    );
    private static final String INPUT = "input.bpmn";
    private static final String EXPECTED_ORDER = "expected-order.json";
    private static final String EXPECTED_FORMAT = "expected-format.bpmn";
    private static final String EXPECTED_LAYOUT = "expected-layout.bpmn";

    static Stream<Path> validFixtures() throws IOException {
        return fixtures().filter(dir -> !dir.startsWith(ROOT.resolve("invalid")));
    }

    static Stream<Path> invalidFixtures() throws IOException {
        return fixtures().filter(dir -> dir.startsWith(ROOT.resolve("invalid")));
    }

    static Stream<Path> fixturesWithExpectedOrder() throws IOException {
        return validFixtures().filter(dir -> Files.exists(dir.resolve(EXPECTED_ORDER)));
    }

    static Stream<Path> fixturesWithExpectedFormat() throws IOException {
        return validFixtures().filter(dir -> Files.exists(dir.resolve(EXPECTED_FORMAT)));
    }

    static Stream<Path> fixturesWithExpectedLayout() throws IOException {
        return validFixtures().filter(dir -> Files.exists(dir.resolve(EXPECTED_LAYOUT)));
    }

    @Test
    void collectionCoversEveryCategory() throws IOException {
        assertThat(fixtures().map(dir -> ROOT.relativize(dir).getName(0).toString()).distinct())
            .contains(
                "linear",
                "branching",
                "cyclic",
                "subprocesses",
                "events",
                "collaborations",
                "embedded-groovy",
                "extensions",
                "invalid"
            );
    }

    @ParameterizedTest
    @MethodSource("validFixtures")
    void validFixtureIsSchemaValidBpmn(Path dir) {
        assertThat(read(dir)).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("fixturesWithExpectedFormat")
    void expectedFormatIsSchemaValidBpmn(Path dir) {
        assertThat(read(dir, EXPECTED_FORMAT)).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("fixturesWithExpectedLayout")
    void expectedLayoutIsSchemaValidBpmn(Path dir) {
        assertThat(read(dir, EXPECTED_LAYOUT)).isNotNull();
    }

    @ParameterizedTest
    @MethodSource("invalidFixtures")
    void invalidFixtureIsRefused(Path dir) {
        assertThatThrownBy(() -> read(dir)).isInstanceOf(RuntimeException.class);
    }

    @ParameterizedTest
    @MethodSource("validFixtures")
    void fixtureHasNoDocumentTypeDeclaration(Path dir) throws IOException {
        // Fixtures must be safe to open anywhere; DOCTYPE is refused by bpmnfmt on principle.
        String text = Files.readString(dir.resolve(INPUT), StandardCharsets.UTF_8);
        assertThat(text).doesNotContain("<!DOCTYPE");
    }

    @ParameterizedTest
    @MethodSource("fixturesWithExpectedOrder")
    void expectedOrderListsEveryFlowNodeOfItsScopeOnce(Path dir) throws IOException {
        BpmnModelInstance model = read(dir);
        Map<String, List<String>> expected = JsonMapper.shared()
            .readValue(dir.resolve(EXPECTED_ORDER).toFile(), new TypeReference<>() {
            });

        assertThat(expected).isNotEmpty();
        expected.forEach((scopeId, order) -> {
            ModelElementInstance scope = Objects
                .requireNonNull(model.getModelElementById(scopeId), scopeId);
            assertThat(scope).as(scopeId).isInstanceOfAny(Process.class, SubProcess.class);
            List<String> flowNodes = scope.getChildElementsByType(FlowNode.class)
                .stream()
                .map(FlowNode::getId)
                .toList();
            assertThat(order).as(scopeId).doesNotHaveDuplicates();
            assertThat(order).as(scopeId).containsExactlyInAnyOrderElementsOf(flowNodes);
        });
    }

    private static Stream<Path> fixtures() throws IOException {
        try (Stream<Path> files = Files.walk(ROOT)) {
            return files.filter(file -> file.getFileName().toString().equals(INPUT))
                .filter(file -> !file.startsWith(ROOT.resolve("src")))
                .filter(file -> !file.startsWith(ROOT.resolve("target")))
                .map(Path::getParent)
                .sorted()
                .toList()
                .stream();
        }
    }

    private static BpmnModelInstance read(Path dir) {
        return read(dir, INPUT);
    }

    private static BpmnModelInstance read(Path dir, String file) {
        try (InputStream in = Files.newInputStream(dir.resolve(file))) {
            return Bpmn.readModelFromStream(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
