package foj.fractal.engine;

import static foj.fractal.engine.Statics.shortSha256;

/**
 * Renders any part of a fractal's view as iteration counts. A fractal only adds its formula, in {@link #iterations}.
 *
 * <p>The formulas hold each complex number as two {@code double}s, its real and imaginary parts, instead of a
 * {@link DoubleComplex}, so their loops allocate nothing. {@link MandelbrotFractalRenderer} explains the arithmetic.
 */
public abstract class FractalRenderer {

    // The cap of every fractal but the Mandelbrot set, which takes one per render (see MandelbrotParams), and its default.
    public static final int MAX_ITERATIONS = 500;
    // A point this far from 0 is taken to grow without limit.
    protected static final double MAX_VALUE = 10.0;

    public static final int BYTES_PER_COUNT = 2;

    private final AbstractFractalContext context;
    // Where this render stops counting: a point still within reach after this many steps counts as inside the set.
    protected final int maxIterations;

    protected FractalRenderer(final AbstractFractalContext context) {
        this(context, MAX_ITERATIONS);
    }

    protected FractalRenderer(
            final AbstractFractalContext context,
            final int maxIterations) {

        this.context = context;
        this.maxIterations = maxIterations;
    }

    /**
     * The view rendered, as strings: the client sends them back unchanged, so no precision is lost (see CONSTRAINTS.md).
     *
     * @param id short hash of the description; names the downloaded image and keys the server log entry
     */
    public record View(
            String minRe,
            String minIm,
            String maxRe,
            String maxIm,
            String zoom,
            String id,
            String description) {
    }

    /**
     * @return how many steps the point takes to get further than {@link #MAX_VALUE} from 0, or {@link #maxIterations}
     */
    protected abstract int iterations(
            final double re,
            final double im);

    public int getWidth() {
        return context.width;
    }

    public int getHeight() {
        return context.height;
    }

    public View getView() {
        final String description = "minRe=" + context.origRe +
                ", minIm=" + context.origIm +
                ", zoom=" + context.zoom + "x";

        return new View(
                String.valueOf(context.origRe),
                String.valueOf(context.origIm),
                String.valueOf(context.re(context.width)),
                String.valueOf(context.im(context.height)),
                String.valueOf(context.zoom),
                shortSha256(description),
                description);
    }

    /**
     * @return the column's iteration counts from top to bottom, {@link #BYTES_PER_COUNT} bytes each, low byte first
     */
    public byte[] renderColumn(final int xpx) {
        final byte[] column = new byte[context.height * BYTES_PER_COUNT];
        final double re = context.re(xpx);
        for (int ypx = 0; ypx < context.height; ypx++) {
            final int it = iterations(re, context.im(ypx));
            column[ypx * BYTES_PER_COUNT] = (byte) it;
            column[ypx * BYTES_PER_COUNT + 1] = (byte) (it >> 8);
        }

        return column;
    }

    /**
     * The iteration count of one pixel.
     */
    int renderPixel(
            final int xpx,
            final int ypx) {

        return iterations(context.re(xpx), context.im(ypx));
    }
}
