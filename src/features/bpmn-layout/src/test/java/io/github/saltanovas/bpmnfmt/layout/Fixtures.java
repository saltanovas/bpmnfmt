package io.github.saltanovas.bpmnfmt.layout;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.stream.Stream;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;

/** Access to the shared fixture collection in {@code fixtures/}. */
final class Fixtures {
    /** The settings that the expected layouts in {@code fixtures/} were made with. */
    static final LayoutOptions LAYOUT_OPTIONS = new LayoutOptions(50, 40, 100, 80, 50, 36, 10, 30);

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

    static BpmnDocument read(String fixture) {
        return read(fixture, "input.bpmn");
    }

    static BpmnDocument read(String fixture, String file) {
        try {
            return BpmnDocument.read(Files.readAllBytes(ROOT.resolve(fixture).resolve(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
