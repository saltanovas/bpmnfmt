package io.github.saltanovas.bpmnfmt.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {
    private static final Path FIXTURES = Path.of(
        Objects.requireNonNull(
            System.getProperty("bpmnfmt.fixtures"),
            "System property bpmnfmt.fixtures is not set: run the tests through Maven"
        )
    );
    private static final Path LINEAR = FIXTURES.resolve("linear/linear");
    private static final Path CRLF = FIXTURES.resolve("encoding/crlf-bom-tabs");

    @TempDir
    Path root;

    @Test
    void formatsFilesInPlace() throws IOException {
        Path file = copy(LINEAR, "process.bpmn");

        Result result = run("format", file.toString());

        assertThat(result.code()).isEqualTo(Main.OK);
        assertThat(file).hasSameBinaryContentAs(LINEAR.resolve("expected-format.bpmn"));
        assertThat(result.err()).isEqualTo("Formatted " + file + System.lineSeparator());
        assertThat(result.out()).isEmpty();
        assertThat(leftovers()).isEmpty();
    }

    @Test
    void leavesFormattedFilesAloneAndQuiet() throws IOException {
        Path file = Files.copy(LINEAR.resolve("expected-format.bpmn"), root.resolve("p.bpmn"));
        var modified = Files.getLastModifiedTime(file);

        Result result = run("format", file.toString());

        assertThat(result.code()).isEqualTo(Main.OK);
        assertThat(result.err()).isEmpty();
        assertThat(Files.getLastModifiedTime(file)).isEqualTo(modified);
    }

    @Test
    void keepsWindowsLineEndingsAndTheByteOrderMark() throws IOException {
        Path file = copy(CRLF, "process.bpmn");

        assertThat(run("format", file.toString()).code()).isEqualTo(Main.OK);

        assertThat(file).hasSameBinaryContentAs(CRLF.resolve("expected-format.bpmn"));
    }

    @Test
    void checkReportsUnformattedFilesWithoutChangingThem() throws IOException {
        Path file = copy(LINEAR, "process.bpmn");
        byte[] before = Files.readAllBytes(file);

        Result result = run("check", file.toString());

        assertThat(result.code()).isEqualTo(Main.NOT_FORMATTED);
        assertThat(result.err()).isEqualTo("Not formatted: " + file + System.lineSeparator());
        assertThat(file).hasBinaryContent(before);
        assertThat(run("format", file.toString()).code()).isEqualTo(Main.OK);
        assertThat(run("check", file.toString()).code()).isEqualTo(Main.OK);
    }

    @Test
    void formatsStandardInputToStandardOutput() throws IOException {
        Result result = run(Files.readAllBytes(LINEAR.resolve("input.bpmn")), "format", "--stdin");

        assertThat(result.code()).isEqualTo(Main.OK);
        assertThat(result.outBytes())
            .isEqualTo(Files.readAllBytes(LINEAR.resolve("expected-format.bpmn")));
        assertThat(result.err()).isEmpty();
    }

    @Test
    void checksStandardInputWithoutWritingIt() throws IOException {
        Result result = run(Files.readAllBytes(LINEAR.resolve("input.bpmn")), "check", "--stdin");

        assertThat(result.code()).isEqualTo(Main.NOT_FORMATTED);
        assertThat(result.out()).isEmpty();
        assertThat(result.err()).contains("Not formatted: <stdin>");
    }

    @Test
    void writesNothingToStandardOutputWhenStandardInputCannotBeFormatted() {
        Result result = run("<x".getBytes(StandardCharsets.UTF_8), "format", "--stdin");

        assertThat(result.code()).isEqualTo(Main.ERROR);
        assertThat(result.out()).isEmpty();
        assertThat(result.err())
            .startsWith("Error: <stdin>:1:2: The document is not well-formed XML");
    }

    @Test
    void findsTheConfigurationOfStandardInputThroughItsPath() throws IOException {
        Files.createDirectory(root.resolve(".git"));
        Files.writeString(root.resolve(".bpmnfmt.yaml"), "version: 1\nformat:\n  indentation: 4\n");
        byte[] input = Files.readAllBytes(LINEAR.resolve("input.bpmn"));

        Result located = run(
            input,
            "format",
            "--stdin",
            "--stdin-filepath",
            root.resolve("sub/p.bpmn").toString()
        );

        assertThat(located.code()).isEqualTo(Main.OK);
        assertThat(located.out()).contains("\n            <bpmn:incoming>");
    }

    @Test
    void usesTheNearestConfigurationFile() throws IOException {
        Files.createDirectory(root.resolve(".git"));
        Files.writeString(root.resolve(".bpmnfmt.yaml"), "version: 1\nformat:\n  indentation: 4\n");
        Path file = copy(LINEAR, "process.bpmn");

        run("format", file.toString());

        assertThat(Files.readString(file)).contains("\n            <bpmn:incoming>");
    }

    @Test
    void anExplicitConfigurationFileWins() throws IOException {
        Files.createDirectory(root.resolve(".git"));
        Files.writeString(root.resolve(".bpmnfmt.yaml"), "version: 1\nformat:\n  indentation: 4\n");
        Path explicit = Files.createDirectory(root.resolve("config")).resolve("custom.yaml");
        Files.writeString(explicit, "version: 1\n");
        Path file = copy(LINEAR, "process.bpmn");

        run("format", "--config", explicit.toString(), file.toString());

        assertThat(file).hasSameBinaryContentAs(LINEAR.resolve("expected-format.bpmn"));
    }

    @Test
    void refusesToWorkWithABrokenConfigurationFile() throws IOException {
        Files.createDirectory(root.resolve(".git"));
        Path config = Files.writeString(root.resolve(".bpmnfmt.yaml"), "version: 1\nindent: 4\n");
        Path first = copy(LINEAR, "first.bpmn");
        Path second = copy(LINEAR, "second.bpmn");
        byte[] before = Files.readAllBytes(first);

        Result result = run("format", root.toString());

        assertThat(result.code()).isEqualTo(Main.ERROR);
        assertThat(result.err()).isEqualTo(
            "Error: " + config
                + ":2: unknown key \"indent\"; known keys here: format, layout, version"
                + System.lineSeparator()
        );
        assertThat(first).hasBinaryContent(before);
        assertThat(second).hasBinaryContent(before);
    }

    @Test
    void leavesAFileThatCannotBeReadUnchangedAndCarriesOn() throws IOException {
        Path broken = Files.writeString(root.resolve("a-broken.bpmn"), "<x");
        Path good = copy(LINEAR, "b-good.bpmn");

        Result result = run("format", root.toString());

        assertThat(result.code()).isEqualTo(Main.ERROR);
        assertThat(broken).hasContent("<x");
        assertThat(good).hasSameBinaryContentAs(LINEAR.resolve("expected-format.bpmn"));
        assertThat(result.err()).contains("Error: " + broken + ":1:2: ");
    }

    @Test
    void searchesFoldersForBpmnFilesButNotHiddenFolders() throws IOException {
        Path top = copy(LINEAR, "top.bpmn");
        Path nested = copy(LINEAR, "a/b/nested.bpmn");
        Path hidden = copy(LINEAR, ".history/hidden.bpmn");
        Path other = copy(LINEAR, "a/notes.xml");

        Result result = run("check", root.toString());

        assertThat(result.err()).isEqualTo(
            "Not formatted: " + nested + System.lineSeparator() + "Not formatted: " + top
                + System.lineSeparator()
        );
        assertThat(result.err()).doesNotContain(hidden.toString(), other.toString());
    }

    @Test
    void includeAndExcludePatternsChooseFilesInFolders() throws IOException {
        copy(LINEAR, "keep/one.bpmn");
        copy(LINEAR, "keep/generated/two.bpmn");
        Path xml = copy(LINEAR, "keep/three.xml");

        Result result = run(
            "check",
            "--include",
            "**/*.xml",
            "--include",
            "**/*.bpmn",
            "--exclude",
            "**/generated/**",
            root.toString()
        );

        assertThat(result.err()).contains(xml.toString(), "one.bpmn").doesNotContain("two.bpmn");
    }

    @Test
    void aFileNamedOnTheCommandLineIsAlwaysProcessed() throws IOException {
        Path xml = copy(LINEAR, "process.xml");

        assertThat(run("check", "--exclude", "*.xml", xml.toString()).code())
            .isEqualTo(Main.NOT_FORMATTED);
    }

    @Test
    void handlesPathsWithSpacesAndNonEnglishLetters() throws IOException {
        Path file = copy(LINEAR, "Šaltinis ir 流程/procesas.bpmn");

        assertThat(run("format", root.toString()).code()).isEqualTo(Main.OK);
        assertThat(file).hasSameBinaryContentAs(LINEAR.resolve("expected-format.bpmn"));
    }

    @Test
    void keepsTheFilePermissions() throws IOException {
        Path file = copy(LINEAR, "process.bpmn");
        assumeTrue(Files.getFileAttributeView(file, PosixFileAttributeView.class) != null);
        Set<PosixFilePermission> permissions = PosixFilePermissions.fromString("rw-r-----");
        Files.setPosixFilePermissions(file, permissions);

        run("format", file.toString());

        assertThat(Files.getPosixFilePermissions(file)).isEqualTo(permissions);
    }

    @Test
    void replacesTheTargetOfALinkNotTheLink() throws IOException {
        Path file = copy(LINEAR, "process.bpmn");
        Path link;
        try {
            link = Files.createSymbolicLink(root.resolve("link.bpmn"), file.getFileName());
        } catch (UnsupportedOperationException | IOException e) {
            assumeTrue(false, "symbolic links are not available: " + e);
            return;
        }

        run("format", link.toString());

        assertThat(Files.isSymbolicLink(link)).isTrue();
        assertThat(file).hasSameBinaryContentAs(LINEAR.resolve("expected-format.bpmn"));
    }

    @Test
    void writesJsonMessagesWhenAsked() throws IOException {
        Path file = copy(LINEAR, "process.bpmn");
        Path broken = Files.writeString(root.resolve("broken.bpmn"), "<x");

        Result result = run("check", "--json", file.toString(), broken.toString());

        assertThat(result.err().lines()).containsExactly(
            "{\"kind\":\"unformatted\",\"file\":" + json(file) + "}",
            "{\"kind\":\"error\",\"file\":" + json(broken)
                + ",\"line\":1,\"column\":2,\"message\":\"The document is not well-formed XML:"
                + " Unexpected end of input block; expected an identifier\"}"
        );
    }

    @Test
    void explainsTheOrderAsOneTablePerScopeWithoutChangingTheFile() throws IOException {
        Path file = copy(FIXTURES.resolve("subprocesses/embedded-subprocesses"), "process.bpmn");
        byte[] before = Files.readAllBytes(file);

        Result result = run("explain", file.toString());

        assertThat(result.code()).isEqualTo(Main.OK);
        assertThat(result.out()).isEqualTo(
            String.join(
                System.lineSeparator(),
                file.toString(),
                "Process (Process_Sub)",
                "   #  Name         Type              Id",
                "   1  -            start event       Start",
                "   2  Sub process  subprocess        Sub",
                "   3  -            task              Task_After",
                "   4  -            end event         End",
                "   5  On error     event subprocess  Event_Sub",
                "",
                "Subprocess \"Sub process\" (Sub), in Process_Sub",
                "   #  Name  Type         Id",
                "   1  -     start event  Sub_Start",
                "   2  -     task         Sub_A",
                "   3  -     task         Sub_B",
                "   4  -     end event    Sub_End",
                "",
                "Event subprocess \"On error\" (Event_Sub), in Process_Sub",
                "   #  Name  Type         Id",
                "   1  -     start event  ESub_Start",
                "   2  -     user task    ESub_Handle",
                "   3  -     end event    ESub_End",
                ""
            )
        );
        assertThat(result.err()).isEmpty();
        assertThat(file).hasBinaryContent(before);
    }

    @Test
    void explainsSeveralFilesAndStandardInput() throws IOException {
        Path first = copy(LINEAR, "a.bpmn");
        Path second = copy(LINEAR, "b.bpmn");

        Result files = run("explain", root.toString());
        Result stdin = run(Files.readAllBytes(LINEAR.resolve("input.bpmn")), "explain", "--stdin");

        String linear = String.join(
            System.lineSeparator(),
            "Process (Process_Linear)",
            "   #  Name            Type          Id",
            "   1  Order received  start event   Start",
            "   2  Check order     user task     Task_A",
            "   3  Reserve stock   service task  Task_B"
        );
        assertThat(files.out()).startsWith(first + System.lineSeparator() + linear)
            .contains(
                System.lineSeparator() + System.lineSeparator() + second + System.lineSeparator()
                    + linear
            );
        assertThat(stdin.out()).startsWith("<stdin>" + System.lineSeparator() + linear);
    }

    @Test
    void explainsNothingForAFileThatCannotBeFormatted() throws IOException {
        Path broken = Files.writeString(root.resolve("broken.bpmn"), "<x");

        Result result = run("explain", broken.toString());

        assertThat(result.code()).isEqualTo(Main.ERROR);
        assertThat(result.out()).isEmpty();
        assertThat(result.err()).startsWith("Error: " + broken);
    }

    @Test
    void explainsAWrongCommandLine() throws IOException {
        Path file = copy(LINEAR, "process.bpmn");

        assertThat(run("format").err()).contains("Nothing to do");
        assertThat(run("format", "--stdin", file.toString()).err()).contains("not both");
        assertThat(run("format", "--stdin-filepath", "x.bpmn", file.toString()).err())
            .contains("only applies together with --stdin");
        assertThat(run("format", root.resolve("missing.bpmn").toString()).err())
            .contains("No such file or folder");
        assertThat(run("format", "--indent", "4").err()).contains("Unknown option");
        Stream
            .of(
                run("format"),
                run("format", "--stdin", file.toString()),
                run("format", "--indent", "4"),
                run()
            )
            .forEach(result -> assertThat(result.code()).isEqualTo(Main.ERROR));
    }

    @Test
    void laysOutFilesInPlace() throws IOException {
        Path file = copy(LINEAR, "process.bpmn");

        Result result = run("layout", file.toString());

        assertThat(result.code()).isEqualTo(Main.OK);
        assertThat(file).hasSameBinaryContentAs(LINEAR.resolve("expected-layout.bpmn"));
        assertThat(result.err()).isEqualTo("Laid out " + file + System.lineSeparator());
        assertThat(leftovers()).isEmpty();
    }

    @Test
    void laysOutStandardInputToStandardOutput() throws IOException {
        Result result = run(Files.readAllBytes(LINEAR.resolve("input.bpmn")), "layout", "--stdin");

        assertThat(result.code()).isEqualTo(Main.OK);
        assertThat(result.outBytes())
            .isEqualTo(Files.readAllBytes(LINEAR.resolve("expected-layout.bpmn")));
    }

    @Test
    void laysOutWithTheSettingsOfTheConfigurationFile() throws IOException {
        Path file = copy(LINEAR, "process.bpmn");
        Files.writeString(root.resolve(".bpmnfmt.yaml"), """
            version: 1
            layout:
              activity:
                width: 140
            """);

        assertThat(run("layout", file.toString()).code()).isEqualTo(Main.OK);

        assertThat(Files.readString(file)).contains("width=\"140\" height=\"80\"")
            .doesNotContain("width=\"100\" height=\"80\"");
    }

    @Test
    void refusesToLayOutWhatIsNotSupportedAndCarriesOn() throws IOException {
        Path refused = copy(FIXTURES.resolve("diagram-interchange/multiple-diagrams"), "a.bpmn");
        Path laidOut = copy(LINEAR, "b.bpmn");
        byte[] before = Files.readAllBytes(refused);

        Result result = run("layout", refused.toString(), laidOut.toString());

        assertThat(result.code()).isEqualTo(Main.ERROR);
        assertThat(result.err())
            .contains(
                "Error: " + refused
                    + ": Laying out a document with more than one diagram isn't supported yet"
            )
            .contains("Laid out " + laidOut);
        assertThat(Files.readAllBytes(refused)).isEqualTo(before);
    }

    @Test
    void printsHelpAndVersionToStandardError() {
        Result help = run("--help");
        Result version = run("--version");

        assertThat(help.code()).isEqualTo(Main.OK);
        assertThat(help.err()).contains("format", "check");
        assertThat(version.err()).startsWith("bpmnfmt ");
        assertThat(help.out() + version.out()).isEmpty();
    }

    private Path copy(Path fixture, String relative) throws IOException {
        Path target = root.resolve(relative);
        Files.createDirectories(target.getParent());
        return Files.copy(fixture.resolve("input.bpmn"), target);
    }

    private Stream<Path> leftovers() throws IOException {
        try (Stream<Path> files = Files.list(root)) {
            return files.filter(file -> file.getFileName().toString().endsWith(".tmp"))
                .toList()
                .stream();
        }
    }

    private static String json(Path file) {
        return "\"" + file.toString().replace("\\", "\\\\") + "\"";
    }

    private static Result run(String... args) {
        return run(new byte[0], args);
    }

    private static Result run(byte[] in, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Main.run(
            args,
            new ByteArrayInputStream(in),
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8)
        );
        return new Result(code, out.toByteArray(), err.toString(StandardCharsets.UTF_8));
    }

    private static final class Result {
        private final int code;
        private final byte[] out;
        private final String err;

        Result(int code, byte[] out, String err) {
            this.code = code;
            this.out = out.clone();
            this.err = err;
        }

        int code() {
            return code;
        }

        byte[] outBytes() {
            return out.clone();
        }

        String out() {
            return new String(out, StandardCharsets.UTF_8);
        }

        String err() {
            return err;
        }
    }
}
