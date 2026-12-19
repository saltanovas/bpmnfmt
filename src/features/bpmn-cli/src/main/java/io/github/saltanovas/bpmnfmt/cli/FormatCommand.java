package io.github.saltanovas.bpmnfmt.cli;

import java.util.concurrent.Callable;

import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;

@Command(
    name = "format",
    description = "Format BPMN files in place, or standard input to standard output.",
    mixinStandardHelpOptions = true
)
final class FormatCommand implements Callable<Integer> {
    private final Main.Streams streams;

    @Mixin
    Inputs inputs = new Inputs();

    FormatCommand(Main.Streams streams) {
        this.streams = streams;
    }

    @Override
    public Integer call() {
        return new Run(Run.Mode.FORMAT, inputs, streams).execute();
    }
}
