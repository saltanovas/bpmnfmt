package io.github.saltanovas.bpmnfmt.cli;

import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;

@Command(
    name = "layout",
    description = {
        "Lay out the diagrams of BPMN files in place, or of standard input to standard output.",
        "Only coordinates change; the process stays exactly as it was."},
    mixinStandardHelpOptions = true
)
final class LayoutCommand implements Callable<Integer> {
    private final Main.Streams streams;

    @Mixin
    Inputs inputs = new Inputs();

    LayoutCommand(Main.Streams streams) {
        this.streams = streams;
    }

    @Override
    public Integer call() {
        return new Run(Run.Mode.LAYOUT, inputs, streams).execute();
    }
}
