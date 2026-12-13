package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import io.github.saltanovas.bpmnfmt.model.SourceSpan;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replacements of ranges of a document's text, applied together.
 *
 * <p>
 * Coordinates are changed in place: only the values of {@code x}, {@code y}, {@code width} and
 * {@code height} are replaced, so quotes, attribute order and spacing stay as they were. A list of
 * waypoints is replaced by new waypoints written like the first one, separated like the first two.
 */
final class TextEdits {
    private static final Pattern COORDINATE = Pattern
        .compile("(\\s(x|y|width|height)\\s*=\\s*)([\"'])([^\"']*)\\3");

    private record Edit(SourceSpan span, String text) {}

    private final String text;
    private final List<Edit> edits = new ArrayList<>();

    TextEdits(String text) {
        this.text = text;
    }

    /** The coordinates in a start tag, by attribute name. */
    static Map<String, Double> coordinates(String text, SourceSpan tag) {
        Matcher matcher = COORDINATE.matcher(tag.of(text));
        Map<String, Double> values = new HashMap<>();
        while (matcher.find()) {
            values.put(matcher.group(2), Double.parseDouble(matcher.group(4).trim()));
        }
        return values;
    }

    /** Replaces the given coordinates of a start tag; every one of them must be in the tag. */
    void setCoordinates(SourceSpan tag, Map<String, Double> values) {
        String original = tag.of(text);
        Matcher matcher = COORDINATE.matcher(original);
        StringBuilder result = new StringBuilder();
        int found = 0;
        while (matcher.find()) {
            Double value = values.get(matcher.group(2));
            String replacement = value == null
                ? matcher.group()
                : matcher.group(1) + matcher.group(3) + number(value) + matcher.group(3);
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
            found += value == null ? 0 : 1;
        }
        matcher.appendTail(result);
        if (found != values.size()) {
            throw new IllegalStateException("Missing coordinates in " + original);
        }
        edits.add(new Edit(tag, result.toString()));
    }

    /** Replaces a run of waypoint elements with new ones, written like the first one. */
    void setWaypoints(List<SourceSpan> waypoints, List<Point> points) {
        SourceSpan first = waypoints.get(0);
        SourceSpan last = waypoints.get(waypoints.size() - 1);
        String separator = waypoints.size() > 1
            ? text.substring(first.end(), waypoints.get(1).start())
            : "";
        StringBuilder result = new StringBuilder();
        for (Point point : points) {
            if (result.length() > 0) {
                result.append(separator);
            }
            Matcher matcher = COORDINATE.matcher(first.of(text));
            StringBuilder waypoint = new StringBuilder();
            while (matcher.find()) {
                double value = matcher.group(2).equals("x") ? point.x() : point.y();
                matcher.appendReplacement(
                    waypoint,
                    Matcher.quoteReplacement(
                        matcher.group(1) + matcher.group(3) + number(value) + matcher.group(3)
                    )
                );
            }
            matcher.appendTail(waypoint);
            result.append(waypoint);
        }
        edits.add(new Edit(new SourceSpan(first.start(), last.end()), result.toString()));
    }

    /** The text with every replacement made; replacements must not overlap. */
    String apply() {
        List<Edit> sorted = new ArrayList<>(edits);
        sorted.sort(Comparator.comparingInt(edit -> edit.span().start()));
        StringBuilder result = new StringBuilder(text.length());
        int copied = 0;
        for (Edit edit : sorted) {
            if (edit.span().start() < copied) {
                throw new IllegalStateException("Overlapping edits at " + edit.span().start());
            }
            result.append(text, copied, edit.span().start()).append(edit.text());
            copied = edit.span().end();
        }
        return result.append(text, copied, text.length()).toString();
    }

    /** Whole numbers without a decimal point, as Camunda Modeler writes them. */
    static String number(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
