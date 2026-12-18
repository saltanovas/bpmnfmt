package io.github.saltanovas.bpmnfmt.cli;

import java.io.InputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import picocli.CommandLine;
import picocli.CommandLine.Command;

/**
 * The {@code bpmnfmt} command.
 *
 * <p>
 * Exit codes: 0 success; 1 {@code check} found files that are not formatted; 2 an error, such as a
 * file that cannot be read or formatted, an invalid configuration file or a wrong command line.
 */
@Command(
    name = "bpmnfmt",
    description = "Tidies up BPMN files.",
    mixinStandardHelpOptions = true,
    versionProvider = Main.Version.class,
    subcommands = {FormatCommand.class, CheckCommand.class, ExplainCommand.class,
        LayoutCommand.class}
)
public final class Main {
    /** Every file was processed, and in {@code check}, every file was formatted. */
    static final int OK = 0;
    /** {@code check} found files that are not formatted. */
    static final int NOT_FORMATTED = 1;
    /** Something could not be done; see the messages on standard error. */
    static final int ERROR = 2;

    private Main() {}

    public static void main(String[] args) {
        System.exit(run(args, System.in, System.out, System.err));
    }

    /** Runs the command with the given streams; returns the exit code. */
    static int run(String[] args, InputStream in, PrintStream out, PrintStream err) {
        Streams streams = new Streams(in, out, err);
        CommandLine command = new CommandLine(new Main(), new Factory(streams));
        command.setOut(new PrintWriter(err, true, StandardCharsets.UTF_8));
        command.setErr(new PrintWriter(err, true, StandardCharsets.UTF_8));
        command.setExitCodeExceptionMapper(exception -> ERROR);
        return command.execute(args);
    }

    /** Standard input, output and error of one run. */
    record Streams(InputStream in, PrintStream out, PrintStream err) {}

    /** Gives the commands the streams of the run instead of the process's own. */
    private record Factory(Streams streams) implements CommandLine.IFactory {
        @Override
        public <K> K create(Class<K> type) throws Exception {
            if (type == FormatCommand.class) {
                return type.cast(new FormatCommand(streams));
            }
            if (type == CheckCommand.class) {
                return type.cast(new CheckCommand(streams));
            }
            if (type == ExplainCommand.class) {
                return type.cast(new ExplainCommand(streams));
            }
            if (type == LayoutCommand.class) {
                return type.cast(new LayoutCommand(streams));
            }
            return CommandLine.defaultFactory().create(type);
        }
    }

    /** The version of the jar this class was loaded from. */
    static final class Version implements CommandLine.IVersionProvider {
        @Override
        public String[] getVersion() {
            String version = Main.class.getPackage().getImplementationVersion();
            return new String[]{"bpmnfmt " + (version == null ? "(development build)" : version)};
        }
    }
}
