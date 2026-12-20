package io.github.saltanovas.bpmnfmt.config;

import java.nio.file.Path;
import java.util.OptionalInt;

import org.jspecify.annotations.Nullable;

public final class ConfigurationException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final transient Path file;
    private final String reason;
    private final int line;

    ConfigurationException(Path file, int line, String reason, @Nullable Throwable cause) {
        super(file + (line > 0 ? ":" + line : "") + ": " + reason, cause);
        this.reason = reason;
        this.file = file;
        this.line = line;
    }

    ConfigurationException(Path file, String reason, @Nullable Throwable cause) {
        super(file + ": " + reason, cause);
        this.reason = reason;
        this.file = file;
        this.line = -1;
    }

    public Path getFile() {
        return file;
    }

    /** Leaves out the file and line, which {@link #getMessage()} includes. */
    public String getReason() {
        return reason;
    }

    /** Counts from 1, and is empty if the line is unknown. */
    public OptionalInt getLine() {
        return line > 0 ? OptionalInt.of(line) : OptionalInt.empty();
    }
}
