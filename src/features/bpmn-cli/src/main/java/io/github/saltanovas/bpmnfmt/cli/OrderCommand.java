package io.github.saltanovas.bpmnfmt.cli;

import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;

@Command(
    name = "order",
    description = "List the flow nodes of BPMN files in the order formatting puts them, per process"
        + " and subprocess, without changing anything.",
    mixinStandardHelpOptions = true
)
final class OrderCommand implements Callable<Integer> {
    private final Main.Streams streams;

    @Mixin
    Inputs inputs = new Inputs();

    OrderCommand(Main.Streams streams) {
        this.streams = streams;
    }

    @Override
    public Integer call() {
        return new Run(Run.Mode.ORDER, inputs, streams).execute();
    }
}
