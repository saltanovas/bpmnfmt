package io.github.saltanovas.bpmnfmt.format;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Access to the shared fixture collection in {@code fixtures/}. */
final class Fixtures {
    /** Set by Maven (see the root pom); a test run without it is a setup error, not a fallback. */
    static final Path ROOT = Path.of(
        Objects.requireNonNull(
            System.getProperty("bpmnfmt.fixtures"),
            "System property bpmnfmt.fixtures is not set: run the tests through Maven"
        )
    );

    private Fixtures() {}

    /** Fixture directories outside {@code invalid/}, as paths relative to the collection. */
    static Stream<String> valid() throws IOException {
        try (Stream<Path> files = Files.walk(ROOT)) {
            return files.filter(file -> file.getFileName().toString().equals("input.bpmn"))
                .map(file -> ROOT.relativize(file.getParent()))
                .filter(dir -> !dir.startsWith("invalid") && !dir.startsWith("src"))
                .map(dir -> dir.toString().replace('\\', '/'))
                .sorted()
                .toList()
                .stream();
        }
    }

    static byte[] bytes(String fixture) {
        try {
            return Files.readAllBytes(ROOT.resolve(fixture).resolve("input.bpmn"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static BpmnDocument read(String fixture) {
        return BpmnDocument.read(bytes(fixture));
    }

    static Map<String, List<String>> expectedOrder(String fixture) {
        return JsonMapper.shared()
            .readValue(
                ROOT.resolve(fixture).resolve("expected-order.json").toFile(),
                new TypeReference<>() {
                }
            );
    }
}
