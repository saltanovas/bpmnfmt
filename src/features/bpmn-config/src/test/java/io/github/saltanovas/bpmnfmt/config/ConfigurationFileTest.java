package io.github.saltanovas.bpmnfmt.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import io.github.saltanovas.bpmnfmt.format.FormatOptions;
import io.github.saltanovas.bpmnfmt.layout.LayoutOptions;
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

        assertThat(ConfigurationFile.readConfigurationFrom(file).format()).isEqualTo(new FormatOptions(4));
        assertThat(ConfigurationFile.readConfigurationFrom(file).layout()).isEqualTo(LayoutOptions.defaults());
    }

    @Test
    void usesDefaultsForWhatTheFileLeavesOut() throws IOException {
        Path file = write(root, "version: 1\n");

        assertThat(ConfigurationFile.readConfigurationFrom(file)).isEqualTo(Configuration.buildWithDefaults());
    }

    @Test
    void readsTheLayoutSettingsAndKeepsTheDefaultsForTheRest() throws IOException {
        Path file = write(root, """
            version: 1
            layout:
              spacing:
                horizontal: 70
              activity:
                width: 120
              event:
                size: 30
              grid:
                size: 5
              subprocess:
                padding: 20
            """);

        LayoutOptions defaults = LayoutOptions.defaults();
        assertThat(ConfigurationFile.readConfigurationFrom(file).layout()).isEqualTo(
            new LayoutOptions(
                70,
                defaults.verticalSpacing(),
                120,
                defaults.activityHeight(),
                defaults.gatewaySize(),
                30,
                5,
                20
            )
        );
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = {"empty file | '' | empty", "no version | 'format:\n  indentation: 4\n' | \"version: 1\" is missing",
            "newer version | 'version: 2\n' | version 2 is not supported",
            "unknown key | 'version: 1\nformat:\n  indent: 4\n' | unknown key \"format.indent\"; known keys here: indentation",
            "unknown section | 'version: 1\nlint: {}\n' | unknown key \"lint\"",
            "unknown layout key | 'version: 1\nlayout:\n  lanes: 10\n' | unknown key \"layout.lanes\"; known keys here: activity, event, gateway, grid, spacing, subprocess",
            "grid out of range | 'version: 1\nlayout:\n  grid:\n    size: 101\n' | layout.grid.size must be between 1 and 100, was 101",
            "layout size out of range | 'version: 1\nlayout:\n  gateway:\n    size: 0\n' | layout.gateway.size must be between 1 and 1000, was 0",
            "layout spacing out of range | 'version: 1\nlayout:\n  spacing:\n    vertical: -1\n' | layout.spacing.vertical must be between 0 and 1000, was -1",
            "number for a section | 'version: 1\nlayout:\n  spacing: 5\n' | \"layout.spacing\" must be a section of keys",
            "text for a number | 'version: 1\nformat:\n  indentation: \"4\"\n' | \"format.indentation\" must be a whole number",
            "out of range | 'version: 1\nformat:\n  indentation: 9\n' | between 0 and 8, was 9",
            "duplicate key | 'version: 1\nversion: 1\n' | Duplicate", "not YAML | 'version: [1\n' | ''"}
    )
    void refusesAFileItDoesNotUnderstand(String problem, String yaml, String reason) throws IOException {
        Path file = write(root, yaml);

        assertThatThrownBy(() -> ConfigurationFile.readConfigurationFrom(file)).as(problem)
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

        assertThatThrownBy(() -> ConfigurationFile.readConfigurationFrom(file)).as(problem)
            .isInstanceOfSatisfying(ConfigurationException.class, e -> assertThat(e.getLine()).hasValue(line));
    }

    @Test
    void findsTheNearestFileAboveTheDocument() throws IOException {
        Files.createDirectory(root.resolve(".git"));
        Path outer = write(root, "version: 1\n");
        Path inner = write(Files.createDirectories(root.resolve("a/b")), "version: 1\n");

        assertThat(ConfigurationFile.findNearestTo(root.resolve("a/b/c/process.bpmn"))).contains(inner);
        assertThat(ConfigurationFile.findNearestTo(root.resolve("a/process.bpmn"))).contains(outer);
    }

    @Test
    void neverLooksOutsideTheRepository() throws IOException {
        write(root, "version: 1\nformat:\n  indentation: 8\n");
        Path repository = root.resolve("repo");
        Files.createDirectories(repository.resolve(".git"));

        assertThat(ConfigurationFile.findNearestTo(repository.resolve("process.bpmn"))).isEmpty();
        assertThat(ConfigurationFile.resolveConfigurationFor(repository.resolve("process.bpmn"))).isEqualTo(
            Configuration.buildWithDefaults()
        );
    }

    private static Path write(Path directory, String yaml) throws IOException {
        return Files.writeString(directory.resolve(ConfigurationFile.NAME), yaml);
    }
}
