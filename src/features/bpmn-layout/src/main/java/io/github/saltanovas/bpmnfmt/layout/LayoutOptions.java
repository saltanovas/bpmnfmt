package io.github.saltanovas.bpmnfmt.layout;

/**
 * Settings for {@link BpmnLayout}. Every value is in diagram units (pixels in Camunda Modeler).
 *
 * @param horizontalSpacing
 *            the gap between shapes that follow each other, left to right
 * @param verticalSpacing
 *            the gap between shapes above each other, such as the branches of a gateway
 * @param activityWidth
 *            the width of tasks and other activities
 * @param activityHeight
 *            the height of tasks and other activities
 * @param gatewaySize
 *            the width and height of gateways
 * @param eventSize
 *            the width and height of events
 */
public record LayoutOptions(
    int horizontalSpacing,
    int verticalSpacing,
    int activityWidth,
    int activityHeight,
    int gatewaySize,
    int eventSize
) {
    /** The largest spacing accepted. */
    public static final int MAX_SPACING = 1000;

    /** The largest width or height accepted. */
    public static final int MAX_SIZE = 1000;

    /**
     * Rejects spacing outside 0 to {@link #MAX_SPACING} and sizes outside 1 to {@link #MAX_SIZE}.
     */
    public LayoutOptions {
        spacing("horizontalSpacing", horizontalSpacing);
        spacing("verticalSpacing", verticalSpacing);
        size("activityWidth", activityWidth);
        size("activityHeight", activityHeight);
        size("gatewaySize", gatewaySize);
        size("eventSize", eventSize);
    }

    /** Camunda Modeler's sizes, with gaps like the ones it leaves by default. */
    public static LayoutOptions defaults() {
        return new LayoutOptions(50, 40, 100, 80, 50, 36);
    }

    private static void spacing(String name, int value) {
        if (value < 0 || value > MAX_SPACING) {
            throw new IllegalArgumentException(
                name + " must be between 0 and " + MAX_SPACING + ", was " + value
            );
        }
    }

    private static void size(String name, int value) {
        if (value < 1 || value > MAX_SIZE) {
            throw new IllegalArgumentException(
                name + " must be between 1 and " + MAX_SIZE + ", was " + value
            );
        }
    }
}
