package io.github.saltanovas.bpmnfmt.config;

import java.nio.file.Path;
import java.util.OptionalInt;

import org.jspecify.annotations.Nullable;

/** A configuration file that cannot be used, and why. */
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

    /** The configuration file. */
    public Path getFile() {
        return file;
    }

    /** What is wrong, without the file and position. */
    public String getReason() {
        return reason;
    }

    /** The 1-based line of the problem, if known. */
    public OptionalInt getLine() {
        return line > 0 ? OptionalInt.of(line) : OptionalInt.empty();
    }
}
