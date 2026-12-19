package io.github.saltanovas.bpmnfmt.checks;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Editors follow .editorconfig and the build follows the formatter's settings, so the two must agree. */
class EditorConfigTest {
    private static final Path ROOT = Path.of(
        Objects.requireNonNull(
            System.getProperty("bpmnfmt.root"),
            "Run the tests through Maven: bpmnfmt.root is not set"
        )
    );

    @ParameterizedTest
    @CsvSource(
        {
            "max_line_length, lineSplit",
            "max_line_length, comment.line_length",
            "indent_size, indentation.size",
            "indent_size, tabulation.size",
            "indent_style, tabulation.char",
        }
    )
    void editorConfigMatchesTheFormatter(String editorKey, String formatterKey) throws IOException {
        String editor = value(".editorconfig", "(?m)^" + editorKey + " = (\\S+)$");
        String formatter = value(
            "config/eclipse-formatter.xml",
            "\"org\\.eclipse\\.jdt\\.core\\.formatter\\." + Pattern.quote(formatterKey) + "\" value=\"([^\"]+)\""
        );

        assertThat(editor).as(editorKey + " in .editorconfig, " + formatterKey + " in eclipse-formatter.xml")
            .isEqualTo(formatter);
    }

    private static String value(String file, String pattern) throws IOException {
        Matcher matcher = Pattern.compile(pattern).matcher(Files.readString(ROOT.resolve(file)));
        assertThat(matcher.find()).as(pattern + " in " + file).isTrue();
        return matcher.group(1);
    }
}
