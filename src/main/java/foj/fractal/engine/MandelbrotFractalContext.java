package foj.fractal.engine;

import static foj.fractal.engine.Statics.FIELD_DELIM;
import static foj.fractal.engine.Statics.decodeColour;

public class MandelbrotFractalContext extends AbstractFractalContext {

    protected final String colour;
    protected final ColorScheme colorScheme;

    /**
     * @param colour "#rrggbb" of the points that escape quickly; the palette is derived from it
     * @throws IllegalArgumentException when the colour is not in that format
     */
    public MandelbrotFractalContext(
            final int width,
            final int height,
            final String colour) {

        this.width = width;
        this.height = height;
        this.origRe = -2.5;
        this.origIm = -2.0;
        this.zoom = 1.0;
        this.range = 4.0;

        final int[] rgb = decodeColour(colour);
        this.colour = colour;
        this.colorScheme = ColorScheme.fromBase(rgb[0], rgb[1], rgb[2]);

        final int widthSize = String.valueOf(width).length();
        final int heightSize = String.valueOf(height).length();
        final int delimSize = FIELD_DELIM.length();
        final int colorSize = String.valueOf(ColorScheme.MAX_COLOR).length();
        this.maxEncodedPixelLength =
                widthSize + delimSize +
                        heightSize + delimSize +
                        colorSize + delimSize +
                        colorSize + delimSize +
                        colorSize + delimSize;

    }

    @Override
    public String describe() {
        return super.describe() + ", colour=" + colour;
    }
}
