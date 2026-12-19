package io.github.saltanovas.bpmnfmt.cli;

import java.util.concurrent.Callable;

import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;

@Command(
    name = "check",
    description = "Report BPMN files that are not formatted, without changing them.",
    mixinStandardHelpOptions = true
)
final class CheckCommand implements Callable<Integer> {
    private final Main.Streams streams;

    @Mixin
    Inputs inputs = new Inputs();

    CheckCommand(Main.Streams streams) {
        this.streams = streams;
    }

    @Override
    public Integer call() {
        return new Run(Run.Mode.CHECK, inputs, streams).execute();
    }
}
