package io.github.saltanovas.bpmnfmt.cli;

import java.util.concurrent.Callable;

import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;

@Command(
    name = "explain",
    description = "Show, per process and subprocess, the order formatting gives the flow nodes,"
        + " without changing anything.",
    mixinStandardHelpOptions = true
)
final class ExplainCommand implements Callable<Integer> {
    private final Main.Streams streams;

    @Mixin
    Inputs inputs = new Inputs();

    ExplainCommand(Main.Streams streams) {
        this.streams = streams;
    }

    @Override
    public Integer call() {
        return new Run(Run.Mode.EXPLAIN, inputs, streams).execute();
    }
}
