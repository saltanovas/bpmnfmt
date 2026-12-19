package io.github.saltanovas.bpmnfmt.cli;

import java.io.PrintStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalInt;

import tools.jackson.databind.json.JsonMapper;

/**
 * Writes what happened to standard error, as text or as one JSON object per line.
 *
 * <p>
 * A JSON message has a {@code kind} ({@code formatted}, {@code laidOut}, {@code unformatted}, {@code warning} or
 * {@code error}), the {@code file} it is about if any, a {@code line} and {@code column} where known, and a
 * {@code message} for warnings and errors.
 *
 * <p>
 * Files are given as names to show, because standard input has no path ({@code <stdin>} is not a valid path on
 * Windows).
 */
final class Reporter {
    private static final JsonMapper JSON = JsonMapper.shared();

    private final PrintStream err;
    private final boolean isJson;

    Reporter(PrintStream err, boolean isJson) {
        this.err = err;
        this.isJson = isJson;
    }

    void formatted(String file) {
        if (isJson) {
            write(Map.of("kind", "formatted", "file", file));
        } else {
            err.println("Formatted " + file);
        }
    }

    void laidOut(String file) {
        if (isJson) {
            write(Map.of("kind", "laidOut", "file", file));
        } else {
            err.println("Laid out " + file);
        }
    }

    void unformatted(String file) {
        if (isJson) {
            write(Map.of("kind", "unformatted", "file", file));
        } else {
            err.println("Not formatted: " + file);
        }
    }

    void warning(String file, String message) {
        if (isJson) {
            write(Map.of("kind", "warning", "file", file, "message", message));
        } else {
            err.println("Warning: " + file + ": " + message);
        }
    }

    /** A problem with no particular file, such as a wrong command line. */
    void error(String message) {
        if (isJson) {
            write(Map.of("kind", "error", "message", message));
        } else {
            err.println("Error: " + message);
        }
    }

    /** A problem in a file, at a position where known. */
    void error(String file, OptionalInt line, OptionalInt column, String reason) {
        if (!isJson) {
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
        object.put("file", file);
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
