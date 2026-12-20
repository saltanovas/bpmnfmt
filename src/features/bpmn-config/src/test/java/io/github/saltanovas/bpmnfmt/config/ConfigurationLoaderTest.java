package io.github.saltanovas.bpmnfmt.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.saltanovas.bpmnfmt.format.FormatOptions;
import io.github.saltanovas.bpmnfmt.layout.LayoutOptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ConfigurationLoaderTest {
    @TempDir
    Path root;

    @Test
    void loadsTheIndentation() throws IOException {
        Path file = writeConfigurationFile(root, "version: 1\nformat:\n  indentation: 4\n");

        assertThat(ConfigurationLoader.loadFrom(file).format()).isEqualTo(new FormatOptions(4));
        assertThat(ConfigurationLoader.loadFrom(file).layout()).isEqualTo(ConfigurationLoader.loadDefaults().layout());
    }

    @Test
    void setsEveryDefault() {
        FormatOptions format = ConfigurationLoader.loadDefaults().format();
        LayoutOptions layout = ConfigurationLoader.loadDefaults().layout();

        assertThat(
            List.of(
                format.indentSize(),
                layout.horizontalSpacing(),
                layout.verticalSpacing(),
                layout.activityWidth(),
                layout.activityHeight(),
                layout.gatewaySize(),
                layout.eventSize(),
                layout.gridSize(),
                layout.subprocessPadding()
            )
        ).allSatisfy(value -> assertThat(value).isPositive());
    }

    @Test
    void usesDefaultsForWhatTheFileLeavesOut() throws IOException {
        Path file = writeConfigurationFile(root, "version: 1\n");

        assertThat(ConfigurationLoader.loadFrom(file)).isEqualTo(ConfigurationLoader.loadDefaults());
    }

    @ParameterizedTest
    @ValueSource(
        strings = {"format:", "format:\n  indentation:", "layout:", "layout: {}", "layout:\n  spacing:",
            "layout:\n  spacing:\n    horizontal:", "format: {}", "layout:\n  spacing: {}", "layout:\n  activity: {}",
            "layout:\n  gateway: {}", "layout:\n  event: {}", "layout:\n  grid: {}", "layout:\n  subprocess: {}"}
    )
    void usesDefaultsForKeysWithoutAValue(String yaml) throws IOException {
        Path file = writeConfigurationFile(root, "version: 1\n" + yaml + "\n");

        assertThat(ConfigurationLoader.loadFrom(file)).isEqualTo(ConfigurationLoader.loadDefaults());
    }

    @Test
    void loadsTheLayoutSettingsAndKeepsTheDefaultsForTheRest() throws IOException {
        Path file = writeConfigurationFile(root, """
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

        LayoutOptions defaults = ConfigurationLoader.loadDefaults().layout();
        assertThat(ConfigurationLoader.loadFrom(file).layout()).isEqualTo(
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
        value = {"empty file | '' | empty", "only null | 'null' | the file is empty",
            "only a document start | '---\n' | the file is empty",
            "no version | 'format:\n  indentation: 4\n' | \"version: 1\" is missing",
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
        Path file = writeConfigurationFile(root, yaml);

        assertThatThrownBy(() -> ConfigurationLoader.loadFrom(file)).as(problem)
            .isInstanceOf(ConfigurationException.class)
            .hasMessageStartingWith(file.toString())
            .hasMessageContaining(reason);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = {"unknown key | 'version: 1\nformat:\n  indent: 4\n' | 3",
            "wrong type | 'version: 1\nformat:\n  indentation: four\n' | 3",
            "duplicate key | 'version: 1\nversion: 1\n' | 2",
            "unknown section | 'version: 1\n\nlint: {}\n' | 3",
            "nested key | 'version: 1\nlayout:\n  spacing:\n    vertical: 3\n    horizontl: 5\n' | 5",
            "same name twice | 'version: 1\nlayout:\n  grid:\n    size: 5\nsize: 4\nformat: {}\n' | 5",
            "slash in key | 'version: 1\nformat:\n  a/b: 4\n' | 3",
            "tilde in key | 'version: 1\nformat:\n  a~1b: 4\n' | 3",
            "empty key | 'version: 1\nformat:\n  \"\": 4\n' | 3",
            "number as key | 'version: 1\nformat:\n  5: 4\n' | 3",
            "null as key | 'version: 1\nformat:\n  ~: 4\n' | 3",
            "quoted key | 'version: 1\nformat:\n  \"in dent\": 4\n' | 3",
            "section as value | 'version: 1\nformat:\n  x:\n    indent: 4\n' | 3",
            "two unknown keys | 'version: 1\nformat:\n  one: 4\n  two: 4\n' | 3",
            "broken YAML below | 'version: 1\nformat:\n  indent: 4\nlayout: [\n' | 3",
            "Windows line endings | 'version: 1\r\nformat:\r\n  indent: 4\r\n' | 3"}
    )
    void reportsTheLineOfTheProblem(String problem, String yaml, int line) throws IOException {
        Path file = writeConfigurationFile(root, yaml);

        assertThatThrownBy(() -> ConfigurationLoader.loadFrom(file)).as(problem)
            .isInstanceOfSatisfying(ConfigurationException.class, e -> assertThat(e.getLine()).hasValue(line));
    }

    @Test
    void findsTheNearestFileAboveTheDocument() throws IOException {
        Files.createDirectory(root.resolve(".git"));
        Path outer = writeConfigurationFile(root, "version: 1\n");
        Path inner = writeConfigurationFile(Files.createDirectories(root.resolve("a/b")), "version: 1\n");

        assertThat(ConfigurationLoader.findNearestConfigurationFileFor(root.resolve("a/b/c/process.bpmn"))).contains(
            inner
        );
        assertThat(ConfigurationLoader.findNearestConfigurationFileFor(root.resolve("a/process.bpmn"))).contains(outer);
    }

    @Test
    void neverLooksOutsideTheRepository() throws IOException {
        writeConfigurationFile(root, "version: 1\nformat:\n  indentation: 8\n");
        Path repository = root.resolve("repo");
        Files.createDirectories(repository.resolve(".git"));

        assertThat(ConfigurationLoader.findNearestConfigurationFileFor(repository.resolve("process.bpmn"))).isEmpty();
    }

    private static Path writeConfigurationFile(Path directory, String yaml) throws IOException {
        return Files.writeString(directory.resolve(ConfigurationLoader.FILE_NAME), yaml);
    }
}
