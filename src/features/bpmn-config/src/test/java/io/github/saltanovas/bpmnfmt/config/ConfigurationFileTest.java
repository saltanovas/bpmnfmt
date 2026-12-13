package io.github.saltanovas.bpmnfmt.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.saltanovas.bpmnfmt.format.FormatOptions;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ConfigurationFileTest {
    @TempDir
    Path root;

    @Test
    void readsTheIndentation() throws IOException {
        Path file = write(root, "version: 1\nformat:\n  indentation: 4\n");

        assertThat(ConfigurationFile.read(file).format()).isEqualTo(new FormatOptions(4));
    }

    @Test
    void usesDefaultsForWhatTheFileLeavesOut() throws IOException {
        Path file = write(root, "version: 1\n");

        assertThat(ConfigurationFile.read(file)).isEqualTo(Configuration.defaults());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = {"empty file | '' | empty",
            "no version | 'format:\n  indentation: 4\n' | \"version: 1\" is missing",
            "newer version | 'version: 2\n' | version 2 is not supported",
            "unknown key | 'version: 1\nformat:\n  indent: 4\n' | unknown key \"format.indent\"; known keys here: indentation",
            "unknown section | 'version: 1\nlayout: {}\n' | unknown key \"layout\"",
            "text for a number | 'version: 1\nformat:\n  indentation: \"4\"\n' | \"format.indentation\" must be a whole number",
            "out of range | 'version: 1\nformat:\n  indentation: 9\n' | between 0 and 8, was 9",
            "duplicate key | 'version: 1\nversion: 1\n' | Duplicate",
            "not YAML | 'version: [1\n' | ''"}
    )
    void refusesAFileItDoesNotUnderstand(String problem, String yaml, String reason)
        throws IOException {
        Path file = write(root, yaml);

        assertThatThrownBy(() -> ConfigurationFile.read(file)).as(problem)
            .isInstanceOf(ConfigurationException.class)
            .hasMessageStartingWith(file.toString())
            .hasMessageContaining(reason);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = {"unknown key | 'version: 1\nformat:\n  indent: 4\n' | 3",
            "wrong type | 'version: 1\nformat:\n  indentation: four\n' | 3",
            "duplicate key | 'version: 1\nversion: 1\n' | 2"}
    )
    void reportsTheLineOfTheProblem(String problem, String yaml, int line) throws IOException {
        Path file = write(root, yaml);

        assertThatThrownBy(() -> ConfigurationFile.read(file)).as(problem)
            .isInstanceOfSatisfying(
                ConfigurationException.class,
                e -> assertThat(e.line()).hasValue(line)
            );
    }

    @Test
    void findsTheNearestFileAboveTheDocument() throws IOException {
        Files.createDirectory(root.resolve(".git"));
        Path outer = write(root, "version: 1\n");
        Path inner = write(Files.createDirectories(root.resolve("a/b")), "version: 1\n");

        assertThat(ConfigurationFile.find(root.resolve("a/b/c/process.bpmn"))).contains(inner);
        assertThat(ConfigurationFile.find(root.resolve("a/process.bpmn"))).contains(outer);
    }

    @Test
    void neverLooksOutsideTheRepository() throws IOException {
        write(root, "version: 1\nformat:\n  indentation: 8\n");
        Path repository = root.resolve("repo");
        Files.createDirectories(repository.resolve(".git"));

        assertThat(ConfigurationFile.find(repository.resolve("process.bpmn"))).isEmpty();
        assertThat(ConfigurationFile.forDocument(repository.resolve("process.bpmn")))
            .isEqualTo(Configuration.defaults());
    }

    private static Path write(Path directory, String yaml) throws IOException {
        return Files.writeString(directory.resolve(ConfigurationFile.NAME), yaml);
    }
}
