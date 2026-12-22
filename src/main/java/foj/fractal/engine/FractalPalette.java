package foj.fractal.engine;

/**
 * Turns iteration counts into colours.
 */
public class FractalPalette {

    // The most colours a PNG palette can hold, and exactly what a ColorScheme has.
    static final int COLOURS = ColorScheme.MAX_COLOR + 1;

    private final ColorScheme colorScheme;
    // The ColorScheme index of each iteration count.
    private final int[] indexes;

    public FractalPalette(
            final ColorScheme colorScheme,
            final int maxIterations) {

        this(colorScheme, maxIterations, 0, 1.0);
    }

    public FractalPalette(
            final ColorScheme colorScheme,
            final int maxIterations,
            final int shift,
            final double amplify) {

        this(colorScheme, maxIterations, shift, amplify, 0);
    }

    /**
     * The colours are spread over the counts from {@code floor} to {@code maxIterations}, instead of from 0: a count at or
     * below the floor gets the first colour, and the floor plays the part of 0 for the shift and the amplify.
     *
     * @param shift added to each iteration count below the maximum, after the floor is taken off, before it picks a colour
     * @param amplify multiplies each of those shifted iteration counts before it picks a colour
     * @param floor the count at which the colours start, from 0; at or above the maximum, only the inside colour differs
     */
    public FractalPalette(
            final ColorScheme colorScheme,
            final int maxIterations,
            final int shift,
            final double amplify,
            final int floor) {

        // The counts the colours are spread over.
        final int span = Math.max(1, maxIterations - floor);
        this.colorScheme = colorScheme;
        this.indexes = new int[maxIterations + 1];
        for (int it = 0; it <= maxIterations; it++) {
            final double amplified;
            if (it < maxIterations) {
                // How far the count is above the floor. Both steps below keep it within [0,span], the range the colours cover.
                final int aboveFloor = Math.max(0, it - floor);
                // A long: a shift can be any int, and the sum would wrap around.
                final long shifted = Math.max(0L, Math.min((long) aboveFloor + shift, (long) span));
                amplified = Math.min(shifted * amplify, span);
            } else {
                // The inside colour.
                amplified = span;
            }

            // As in ColorScheme.red(double).
            indexes[it] = (int) (ColorScheme.MAX_COLOR * (amplified / span));
        }
    }

    /**
     * @return the {@link ColorScheme} index of an iteration count
     */
    int index(final int iterations) {
        return indexes[iterations];
    }

    /**
     * @return the colour of each iteration count from 0 to the maximum, 4 bytes each: red, green, blue, alpha
     */
    public byte[] encodeByIterations() {
        final byte[] table = new byte[indexes.length * 4];
        for (int it = 0; it < indexes.length; it++) {
            final int index = index(it);
            table[it * 4] = (byte) colorScheme.red(index);
            table[it * 4 + 1] = (byte) colorScheme.green(index);
            table[it * 4 + 2] = (byte) colorScheme.blue(index);
            table[it * 4 + 3] = (byte) 255;
        }

        return table;
    }

    /**
     * @return the colour of each {@link #index}, 3 bytes each: red, green, blue
     */
    byte[] encodeByIndex() {
        final byte[] table = new byte[COLOURS * 3];
        for (int index = 0; index < COLOURS; index++) {
            table[index * 3] = (byte) colorScheme.red(index);
            table[index * 3 + 1] = (byte) colorScheme.green(index);
            table[index * 3 + 2] = (byte) colorScheme.blue(index);
        }

        return table;
    }
}
