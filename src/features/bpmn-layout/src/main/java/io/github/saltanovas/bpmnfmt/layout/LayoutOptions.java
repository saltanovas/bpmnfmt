package io.github.saltanovas.bpmnfmt.layout;

/**
 * Settings for {@link BpmnLayout}. Every value is in diagram units (pixels in Camunda Modeler).
 *
 * @param horizontalSpacing the gap between shapes that follow each other, left to right
 * @param verticalSpacing the gap between shapes above each other, such as the branches of a gateway
 * @param activityWidth the width of tasks and other activities
 * @param activityHeight the height of tasks and other activities
 * @param gatewaySize the width and height of gateways
 * @param eventSize the width and height of events
 * @param gridSize the grid that the centres of shapes are snapped to; 1 means no grid
 * @param subprocessPadding the space between the edge of a subprocess and its content
 */
public record LayoutOptions(
    int horizontalSpacing,
    int verticalSpacing,
    int activityWidth,
    int activityHeight,
    int gatewaySize,
    int eventSize,
    int gridSize,
    int subprocessPadding
) {
    public static final int MIN_SPACING = 0;
    public static final int MAX_SPACING = 1000;

    public static final int MIN_SIZE = 1;
    public static final int MAX_SIZE = 1000;

    public static final int MIN_GRID = 1;
    public static final int MAX_GRID = 100;

    /**
     * Rejects spacing and padding outside {@link #MIN_SPACING} to {@link #MAX_SPACING},
     * sizes outside {@link #MIN_SIZE} to {@link #MAX_SIZE},
     * and a grid outside {@link #MIN_GRID} to {@link #MAX_GRID}.
     */
    public LayoutOptions {
        spacing("horizontalSpacing", horizontalSpacing);
        spacing("verticalSpacing", verticalSpacing);
        size("activityWidth", activityWidth);
        size("activityHeight", activityHeight);
        size("gatewaySize", gatewaySize);
        size("eventSize", eventSize);
        spacing("subprocessPadding", subprocessPadding);
        if (gridSize < MIN_GRID || gridSize > MAX_GRID) {
            throw new IllegalArgumentException(
                "gridSize must be between " + MIN_GRID + " and " + MAX_GRID + ", was " + gridSize
            );
        }
    }

    private static void spacing(String name, int value) {
        if (value < MIN_SPACING || value > MAX_SPACING) {
            throw new IllegalArgumentException(
                name + " must be between " + MIN_SPACING + " and " + MAX_SPACING + ", was " + value
            );
        }
    }

    private static void size(String name, int value) {
        if (value < MIN_SIZE || value > MAX_SIZE) {
            throw new IllegalArgumentException(
                name + " must be between " + MIN_SIZE + " and " + MAX_SIZE + ", was " + value
            );
        }
    }
}
