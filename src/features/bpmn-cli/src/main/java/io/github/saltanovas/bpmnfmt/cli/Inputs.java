package io.github.saltanovas.bpmnfmt.cli;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** What to process, and how to report it; shared by {@code format} and {@code check}. */
final class Inputs {
    @Parameters(
        paramLabel = "PATH",
        arity = "0..*",
        description = "BPMN files, or folders to search for them."
    )
    List<Path> paths = new ArrayList<>();

    @Option(
        names = "--stdin",
        description = "Read one BPMN document from standard input instead of files."
    )
    boolean isStdin;

    @Option(
        names = "--stdin-filepath",
        paramLabel = "PATH",
        description = "Where the document on standard input lives, to find its configuration file"
            + " and to name it in messages. The file does not have to exist."
    )
    @Nullable
    Path stdinFilepath;

    @Option(
        names = "--config",
        paramLabel = "FILE",
        description = "Use this configuration file instead of looking for .bpmnfmt.yaml."
    )
    @Nullable
    Path config;

    @Option(
        names = "--include",
        paramLabel = "GLOB",
        description = "In folders, process only files matching this pattern, relative to the folder."
            + " Repeatable. Default: every .bpmn file."
    )
    List<String> include = new ArrayList<>();

    @Option(
        names = "--exclude",
        paramLabel = "GLOB",
        description = "In folders, skip files matching this pattern, relative to the folder."
            + " Repeatable."
    )
    List<String> exclude = new ArrayList<>();

    @Option(
        names = "--json",
        description = "Write messages to standard error as JSON, one object per line."
    )
    boolean isJson;
}
