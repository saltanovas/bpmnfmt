package io.github.saltanovas.bpmnfmt.spotless;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.diffplug.spotless.FormatterStep;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BpmnfmtStepTest {
    private static final Path FIXTURES = Path.of(
        Objects.requireNonNull(
            System.getProperty("bpmnfmt.fixtures"),
            "System property bpmnfmt.fixtures is not set: run the tests through Maven"
        )
    );
    private static final Path LINEAR = FIXTURES.resolve("linear/linear");

    @TempDir
    Path root;

    @Test
    void formatsWithTheSettingsOfTheConfigurationFile() throws Exception {
        FormatterStep two = BpmnfmtStep.create(config("version: 1\n"));
        Path other = Files.createDirectory(root.resolve("other"));
        FormatterStep four = BpmnfmtStep.create(
            Files
                .writeString(
                    other.resolve(".bpmnfmt.yaml"),
                    "version: 1\nformat:\n  indentation: 4\n"
                )
                .toFile()
        );
        String input = read(LINEAR.resolve("input.bpmn"));
        File file = root.resolve("process.bpmn").toFile();

        assertThat(two.format(input, file)).isEqualTo(read(LINEAR.resolve("expected-format.bpmn")));
        assertThat(four.format(input, file)).contains("\n            <bpmn:incoming>");
    }

    @Test
    void keepsTheByteOrderMark() throws Exception {
        FormatterStep step = BpmnfmtStep.create(config("version: 1\n"));
        String input = "﻿" + read(LINEAR.resolve("input.bpmn"));

        assertThat(step.format(input, root.resolve("process.bpmn").toFile())).startsWith("﻿<?xml");
    }

    @Test
    void reportsARefusedFileWithBpmnfmtsReasonAndLine() throws IOException {
        FormatterStep step = BpmnfmtStep.create(config("version: 1\n"));

        assertThatThrownBy(() -> step.format("<x", root.resolve("broken.bpmn").toFile()))
            .hasMessageContaining("bpmnfmt")
            .hasMessageContaining("not well-formed XML")
            .hasMessageNotContaining("arguments");
    }

    @Test
    void reportsABrokenConfigurationFile() throws IOException {
        File config = config("version: 1\nindent: 4\n");
        FormatterStep step = BpmnfmtStep.create(config);

        assertThatThrownBy(() -> step.format("<x", root.resolve("p.bpmn").toFile()))
            .hasMessageContaining(config.toString())
            .hasMessageContaining("unknown key \"indent\"");
    }

    @Test
    void aChangedConfigurationFileMakesADifferentStep() throws IOException {
        File config = config("version: 1\n");
        byte[] before = serialized(BpmnfmtStep.create(config));
        Files.writeString(config.toPath(), "version: 1\nformat:\n  indentation: 4\n");
        Files.setLastModifiedTime(config.toPath(), FileTime.from(Instant.now().plusSeconds(60)));

        assertThat(serialized(BpmnfmtStep.create(config))).isNotEqualTo(before);
        assertThat(BpmnfmtStep.create(config)).isEqualTo(BpmnfmtStep.create(config));
    }

    @Test
    void refusesAMissingConfigurationFile() {
        File missing = root.resolve("missing.yaml").toFile();

        assertThatThrownBy(() -> BpmnfmtStep.create(missing).format("", missing))
            .hasMessageContaining("missing.yaml");
    }

    private File config(String yaml) throws IOException {
        return Files.writeString(root.resolve(".bpmnfmt.yaml"), yaml).toFile();
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private static byte[] serialized(FormatterStep step) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(step);
        }
        return bytes.toByteArray();
    }
}
