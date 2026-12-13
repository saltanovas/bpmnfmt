package io.github.saltanovas.bpmnfmt.cli;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalInt;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes what happened to standard error, as text or as one JSON object per line.
 *
 * <p>
 * A JSON message has a {@code kind} ({@code formatted}, {@code unformatted}, {@code warning} or
 * {@code error}), the {@code file} it is about if any, a {@code line} and {@code column} where
 * known, and a {@code message} for warnings and errors.
 */
final class Reporter {
    private static final JsonMapper JSON = JsonMapper.shared();

    private final PrintStream err;
    private final boolean json;

    Reporter(PrintStream err, boolean json) {
        this.err = err;
        this.json = json;
    }

    void formatted(Path file) {
        if (json) {
            write(Map.of("kind", "formatted", "file", file.toString()));
        } else {
            err.println("Formatted " + file);
        }
    }

    void unformatted(Path file) {
        if (json) {
            write(Map.of("kind", "unformatted", "file", file.toString()));
        } else {
            err.println("Not formatted: " + file);
        }
    }

    void warning(Path file, String message) {
        if (json) {
            write(Map.of("kind", "warning", "file", file.toString(), "message", message));
        } else {
            err.println("Warning: " + file + ": " + message);
        }
    }

    /** A problem with no particular file, such as a wrong command line. */
    void error(String message) {
        if (json) {
            write(Map.of("kind", "error", "message", message));
        } else {
            err.println("Error: " + message);
        }
    }

    /** A problem in a file, at a position where known. */
    void error(Path file, OptionalInt line, OptionalInt column, String reason) {
        if (!json) {
            String position = "";
            if (line.isPresent()) {
                position = ":" + line.getAsInt();
                if (column.isPresent()) {
                    position += ":" + column.getAsInt();
                }
            }
            err.println("Error: " + file + position + ": " + reason);
            return;
        }
        Map<String, Object> object = new LinkedHashMap<>();
        object.put("kind", "error");
        object.put("file", file.toString());
        line.ifPresent(value -> object.put("line", value));
        column.ifPresent(value -> object.put("column", value));
        object.put("message", reason);
        write(object);
    }

    /** Writes the keys in a stable order: kind, file, line, column, message. */
    private void write(Map<String, Object> object) {
        Map<String, Object> ordered = new LinkedHashMap<>();
        for (String key : new String[]{"kind", "file", "line", "column", "message"}) {
            if (object.containsKey(key)) {
                ordered.put(key, object.get(key));
            }
        }
        err.println(JSON.writeValueAsString(ordered));
    }
}
