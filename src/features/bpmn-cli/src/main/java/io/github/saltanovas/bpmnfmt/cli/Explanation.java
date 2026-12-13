package io.github.saltanovas.bpmnfmt.cli;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.ElementSummary;
import io.github.saltanovas.bpmnfmt.model.Scope;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The flow nodes of a document as one table per scope (process or subprocess), in declaration
 * order, so a person can compare the order with the diagram. A subprocess is one row of its
 * parent's table and gets its own table right after it.
 *
 * <pre>
 * Process "Order handling" (Process_Order)
 *    #  Name            Type         Id
 *    1  Order received  start event  Start
 *    2  Ship            subprocess   Sub
 *    3  Done            end event    End
 *
 * Subprocess "Ship" (Sub), in Process_Order
 *    #  Name  Type         Id
 *    1  -     start event  Sub_Start
 *    2  Pack  task         Sub_A
 * </pre>
 */
final class Explanation {
    private static final String NEWLINE = System.lineSeparator();
    private static final String NO_NAME = "-";

    private Explanation() {}

    static String of(BpmnDocument document) {
        List<String> tables = new ArrayList<>();
        for (Scope scope : document.scopes()) {
            if (scope.parentId() == null) {
                addTables(tables, document, scope);
            }
        }
        return String.join(NEWLINE, tables);
    }

    /** The scope's table, then the tables of its subprocesses, depth first. */
    private static void addTables(List<String> tables, BpmnDocument document, Scope scope) {
        tables.add(table(document, scope));
        for (String id : scope.flowNodeIds()) {
            Optional<Scope> nested = document.scope(id);
            if (nested.isPresent()) {
                addTables(tables, document, nested.get());
            }
        }
    }

    private static String table(BpmnDocument document, Scope scope) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"#", "Name", "Type", "Id"});
        List<String> ids = scope.flowNodeIds();
        for (int i = 0; i < ids.size(); i++) {
            ElementSummary node = document.summary(ids.get(i));
            rows.add(
                new String[]{String.valueOf(i + 1), name(node).orElse(NO_NAME),
                    words(node.type()).toLowerCase(Locale.ROOT), node.id()}
            );
        }
        int[] widths = new int[4];
        for (String[] row : rows) {
            for (int column = 0; column < widths.length; column++) {
                widths[column] = Math.max(widths[column], row[column].length());
            }
        }
        StringBuilder table = new StringBuilder(heading(document, scope)).append(NEWLINE);
        for (String[] row : rows) {
            StringBuilder line = new StringBuilder("  ")
                .append(" ".repeat(widths[0] - row[0].length() + 1))
                .append(row[0]);
            for (int column = 1; column < widths.length; column++) {
                line.append("  ").append(row[column]);
                if (column < widths.length - 1) {
                    line.append(" ".repeat(widths[column] - row[column].length()));
                }
            }
            table.append(line).append(NEWLINE);
        }
        return table.toString();
    }

    /** {@code Subprocess "Ship" (Sub), in Process_Order}. */
    private static String heading(BpmnDocument document, Scope scope) {
        ElementSummary element = document.summary(scope.id());
        return words(element.type()) + name(element).map(name -> " \"" + name + "\"").orElse("")
            + " (" + element.id() + ")"
            + (scope.parentId() == null ? "" : ", in " + scope.parentId());
    }

    /** The label on one line, if there is one. */
    private static Optional<String> name(ElementSummary element) {
        String name = element.name() == null ? "" : element.name().strip().replaceAll("\\s+", " ");
        return name.isEmpty() ? Optional.empty() : Optional.of(name);
    }

    /** {@code intermediateCatchEvent} to {@code Intermediate catch event}. */
    static String words(String type) {
        String spaced = type.replaceAll("(?<=[a-z])(?=[A-Z])", " ")
            .toLowerCase(Locale.ROOT)
            .replace("sub process", "subprocess");
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }
}
