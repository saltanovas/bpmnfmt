package io.github.saltanovas.bpmnfmt.cli;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.ElementSummary;
import io.github.saltanovas.bpmnfmt.model.Scope;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The flow nodes of a document as a numbered list per process, with each subprocess's contents
 * listed under it, so a person can compare the order with the diagram.
 *
 * <pre>
 * Process "Order handling" (Process_Order)
 *   1. Start event "Order received" (Start)
 *   2. Subprocess "Ship" (Sub)
 *        1. Start event (Sub_Start)
 *        2. Task "Pack" (Sub_A)
 *   3. End event (End)
 * </pre>
 */
final class OrderListing {
    private static final String NEWLINE = System.lineSeparator();

    private OrderListing() {}

    static String of(BpmnDocument document) {
        StringBuilder listing = new StringBuilder();
        for (Scope process : document.scopes()) {
            if (process.parentId() == null) {
                listing.append(label(document.summary(process.id()))).append(NEWLINE);
                appendNodes(listing, document, process, "  ");
            }
        }
        return listing.toString();
    }

    private static void appendNodes(
        StringBuilder listing,
        BpmnDocument document,
        Scope scope,
        String indent
    ) {
        List<String> ids = scope.flowNodeIds();
        for (int i = 0; i < ids.size(); i++) {
            String number = (i + 1) + ". ";
            listing.append(indent)
                .append(number)
                .append(label(document.summary(ids.get(i))))
                .append(NEWLINE);
            Optional<Scope> nested = document.scope(ids.get(i));
            if (nested.isPresent()) {
                appendNodes(listing, document, nested.get(), indent + " ".repeat(number.length()));
            }
        }
    }

    /** {@code User task "Check order" (Task_A)}; the name is left out when there is none. */
    private static String label(ElementSummary element) {
        String name = element.name() == null ? "" : element.name().strip().replaceAll("\\s+", " ");
        return words(element.type()) + (name.isEmpty() ? "" : " \"" + name + "\"") + " ("
            + element.id() + ")";
    }

    /** {@code intermediateCatchEvent} to {@code Intermediate catch event}. */
    static String words(String type) {
        String spaced = type.replaceAll("(?<=[a-z])(?=[A-Z])", " ")
            .toLowerCase(Locale.ROOT)
            .replace("sub process", "subprocess");
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }
}
