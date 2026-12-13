package foj.fractal.engine;

/**
 * Turns iteration counts into colours, the same ones as the workers that send text.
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

    /**
     * @param shift added to each iteration count below the maximum before it picks a colour
     * @param amplify multiplies each of those shifted iteration counts before it picks a colour
     */
    public FractalPalette(
            final ColorScheme colorScheme,
            final int maxIterations,
            final int shift,
            final double amplify) {

        this.colorScheme = colorScheme;
        this.indexes = new int[maxIterations + 1];
        for (int it = 0; it <= maxIterations; it++) {
            final double amplified;
            if (it < maxIterations) {
                // Both kept within [0,maxIterations], the range the colours cover, as in MandelbrotFractalWorker.
                final int shifted = Math.max(0, Math.min(it + shift, maxIterations));
                amplified = Math.min(shifted * amplify, maxIterations);
            } else {
                amplified = it;
            }

            // As in ColorScheme.red(double).
            indexes[it] = (int) (ColorScheme.MAX_COLOR * (amplified / maxIterations));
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
