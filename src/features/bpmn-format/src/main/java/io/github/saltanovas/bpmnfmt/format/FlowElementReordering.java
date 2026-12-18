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
 * cut into chunks, one per flow element (see {@link TextChunks}). The chunks are put back with the
 * flow nodes first, in {@link DeclarationOrder}, followed by the other flow elements (sequence
 * flows, data objects and so on) in their original relative order. No character is added, removed
 * or changed.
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
        List<Chunk> ordered = region.isSafe() ? reorder(region) : region.chunks();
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
        List<String> nodes = DeclarationOrder.of(graph, document.geometry());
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
        boolean isSafe = TextChunks.isSeparatedOnlyByWhitespaceAndComments(text, spans);
        if (!isSafe) {
            warnings.add(
                "Scope " + scope.id() + " was not reordered: it contains flow elements that"
                    + " cannot be ordered, such as an ad-hoc subprocess"
            );
        }
        List<Integer> boundaries = TextChunks.boundaries(text, spans);
        List<Chunk> chunks = new ArrayList<>(ids.size());
        for (int i = 0; i < ids.size(); i++) {
            chunks.add(new Chunk(ids.get(i), boundaries.get(i), boundaries.get(i + 1)));
        }
        return Optional
            .of(new Region(scope, boundaries.get(0), boundaries.get(spans.size()), chunks, isSafe));
    }

    private SourceSpan span(String id) {
        return document.span(id)
            .orElseThrow(() -> new BpmnFormatException("No source position for element " + id));
    }

    private record Chunk(String id, int start, int end) {}

    private record Region(Scope scope, int start, int end, List<Chunk> chunks, boolean isSafe) {}
}
