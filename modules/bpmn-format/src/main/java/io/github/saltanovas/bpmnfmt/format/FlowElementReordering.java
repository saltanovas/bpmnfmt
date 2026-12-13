package io.github.saltanovas.bpmnfmt.format;

import io.github.saltanovas.bpmnfmt.graph.ControlFlowGraph;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.Scope;
import io.github.saltanovas.bpmnfmt.model.SourceSpan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Moves the flow elements of every scope into declaration order by cutting and pasting their
 * original text.
 *
 * <p>
 * The flow elements of a scope are one contiguous block (the BPMN schema requires it). The block is
 * cut into chunks, one per flow element. A chunk starts at the first line break after the previous
 * element, so it carries the element's indentation and any comment lines directly above it, and
 * ends at the first line break after the element, so a comment on the element's own line stays with
 * it. The chunks are put back with the flow nodes first, in {@link DeclarationOrder}, followed by
 * the other flow elements (sequence flows, data objects and so on) in their original relative
 * order. No character is added, removed or changed.
 */
final class FlowElementReordering {
    private final BpmnDocument document;
    private final String text;
    private final List<String> warnings = new ArrayList<>();
    private final Map<String, Region> regions = new HashMap<>();

    private FlowElementReordering(BpmnDocument document) {
        this.document = document;
        this.text = document.text();
    }

    /** The reordered text, and warnings for scopes that were left as they were. */
    static Result apply(BpmnDocument document) {
        FlowElementReordering reordering = new FlowElementReordering(document);
        return new Result(reordering.run(), reordering.warnings);
    }

    record Result(String text, List<String> warnings) {}

    private String run() {
        List<Scope> roots = new ArrayList<>();
        for (Scope scope : document.scopes()) {
            region(scope).ifPresent(region -> regions.put(scope.id(), region));
            if (scope.parentId() == null) {
                roots.add(scope);
            }
        }
        return substitute(0, text.length(), roots);
    }

    /**
     * The text from {@code start} to {@code end}, with the regions of the given scopes rendered.
     */
    private String substitute(int start, int end, List<Scope> scopes) {
        List<Region> inside = scopes.stream()
            .filter(scope -> regions.containsKey(scope.id()))
            .map(scope -> regions.get(scope.id()))
            .filter(region -> region.start() >= start && region.end() <= end)
            .sorted(Comparator.comparingInt(Region::start))
            .toList();
        StringBuilder result = new StringBuilder(end - start);
        int position = start;
        for (Region region : inside) {
            result.append(text, position, region.start()).append(render(region));
            position = region.end();
        }
        return result.append(text, position, end).toString();
    }

    private String render(Region region) {
        List<Chunk> ordered = region.safe() ? reorder(region) : region.chunks();
        StringBuilder result = new StringBuilder(region.end() - region.start());
        for (Chunk chunk : ordered) {
            result.append(
                substitute(
                    chunk.start(),
                    chunk.end(),
                    document.scope(chunk.id()).map(List::of).orElse(List.of())
                )
            );
        }
        return result.toString();
    }

    private List<Chunk> reorder(Region region) {
        Map<String, Chunk> byId = new HashMap<>();
        region.chunks().forEach(chunk -> byId.put(chunk.id(), chunk));
        ControlFlowGraph graph = ControlFlowGraph.of(region.scope());
        warnings.addAll(graph.warnings());
        List<String> nodes = DeclarationOrder.of(graph);
        Set<String> nodeSet = new HashSet<>(nodes);
        if (nodeSet.size() != nodes.size() || !byId.keySet().containsAll(nodeSet)) {
            throw new BpmnFormatException(
                "The order computed for scope " + region.scope().id()
                    + " does not match its flow nodes"
            );
        }
        List<Chunk> ordered = new ArrayList<>(region.chunks().size());
        nodes.forEach(id -> ordered.add(byId.get(id)));
        region.chunks()
            .stream()
            .filter(chunk -> !nodeSet.contains(chunk.id()))
            .forEach(ordered::add);
        return ordered;
    }

    private Optional<Region> region(Scope scope) {
        List<String> ids = scope.flowElementIds();
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        List<SourceSpan> spans = ids.stream().map(this::span).toList();
        boolean safe = true;
        for (int i = 1; i < spans.size(); i++) {
            if (!onlyWhitespaceAndComments(spans.get(i - 1).end(), spans.get(i).start())) {
                safe = false;
            }
        }
        if (!safe) {
            warnings.add(
                "Scope " + scope.id() + " was not reordered: it contains flow elements that"
                    + " cannot be ordered, such as an ad-hoc subprocess"
            );
        }
        List<Integer> boundaries = new ArrayList<>(spans.size() + 1);
        boundaries.add(leadingBoundary(spans.get(0).start()));
        for (int i = 1; i < spans.size(); i++) {
            boundaries.add(lineBreakOr(spans.get(i - 1).end(), spans.get(i).start()));
        }
        SourceSpan last = spans.get(spans.size() - 1);
        boundaries.add(lineBreakOr(last.end(), skipWhitespaceAndComments(last.end())));
        List<Chunk> chunks = new ArrayList<>(ids.size());
        for (int i = 0; i < ids.size(); i++) {
            chunks.add(new Chunk(ids.get(i), boundaries.get(i), boundaries.get(i + 1)));
        }
        return Optional
            .of(new Region(scope, boundaries.get(0), boundaries.get(spans.size()), chunks, safe));
    }

    private SourceSpan span(String id) {
        return document.span(id)
            .orElseThrow(() -> new BpmnFormatException("No source position for element " + id));
    }

    /**
     * Where the chunk of the first flow element starts: the first line break after the preceding
     * markup, so comment lines directly above the element move with it.
     */
    private int leadingBoundary(int elementStart) {
        int position = elementStart;
        while (true) {
            int beforeSpace = position;
            while (beforeSpace > 0 && Character.isWhitespace(text.charAt(beforeSpace - 1))) {
                beforeSpace--;
            }
            if (beforeSpace >= 3 && text.startsWith("-->", beforeSpace - 3)) {
                position = text.lastIndexOf("<!--", beforeSpace - 3);
            } else {
                return lineBreakOr(beforeSpace, elementStart);
            }
        }
    }

    /** The first line break in the range, or {@code from} if there is none. */
    private int lineBreakOr(int from, int to) {
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') {
                return i;
            }
        }
        return from;
    }

    private int skipWhitespaceAndComments(int from) {
        int position = from;
        while (true) {
            while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
                position++;
            }
            if (text.startsWith("<!--", position)) {
                position = text.indexOf("-->", position) + 3;
            } else {
                return position;
            }
        }
    }

    private boolean onlyWhitespaceAndComments(int from, int to) {
        return skipWhitespaceAndComments(from) >= to;
    }

    private record Chunk(String id, int start, int end) {}

    private record Region(Scope scope, int start, int end, List<Chunk> chunks, boolean safe) {}
}
