package foj.fractal.engine;

import java.util.Random;

/**
 * The same random colours as {@link RandomPixelWorker}, as 3 bytes per pixel (red, green, blue) instead of text.
 */
public class RandomPixelColumnRenderer {

    public static final int BYTES_PER_PIXEL = 3;

    private final int height;

    public RandomPixelColumnRenderer(final int height) {
        this.height = height;
    }

    /**
     * @return the column's pixels from top to bottom
     */
    public byte[] render() {
        final ColorScheme colorScheme = ColorScheme.MIDDLE_64_MONOCHROME;
        final Random rand = new Random();
        final byte[] column = new byte[height * BYTES_PER_PIXEL];
        for (int i = 0; i < column.length; i += BYTES_PER_PIXEL) {
            column[i] = (byte) colorScheme.red(rand.nextInt(ColorScheme.MAX_COLOR));
            column[i + 1] = (byte) colorScheme.green(rand.nextInt(ColorScheme.MAX_COLOR));
            column[i + 2] = (byte) colorScheme.blue(rand.nextInt(ColorScheme.MAX_COLOR));
        }

        return column;
    }
}
