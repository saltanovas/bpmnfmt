package io.github.saltanovas.bpmnfmt.checks;

import com.google.errorprone.VisitorState;

/** The settings of our checks, given to Error Prone as {@code -XepOpt:<name>=<value>} in the root pom.xml. */
final class Setting {
    private Setting() {}

    /** A number that has to be set: there is no default, so that the pom.xml always shows the value in use. */
    static int integer(VisitorState state, String name) {
        return state.errorProneOptions()
            .getFlags()
            .getInteger(name)
            .orElseThrow(() -> new IllegalStateException("Set -XepOpt:" + name + " in the root pom.xml"));
    }
}
