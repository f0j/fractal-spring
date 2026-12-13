package foj.fractal.engine;

import static foj.fractal.engine.Statics.shortSha256;

/**
 * Renders any part of a fractal's view as iteration counts. A fractal only adds its formula, in {@link #iterations}.
 *
 * <p>Each formula gives the same counts as its {@code *Worker}, which sends text, but holds complex numbers as two
 * {@code double}s, so its loop allocates nothing (see {@link MandelbrotFractalWorker#mandelbrotPrimitive}).
 */
public abstract class FractalRenderer {

    public static final int MAX_ITERATIONS = 500;
    // A point this far from 0 is taken to grow without limit.
    protected static final double MAX_VALUE = 10.0;

    public static final int BYTES_PER_COUNT = 2;

    private final AbstractFractalContext context;

    protected FractalRenderer(final AbstractFractalContext context) {
        this.context = context;
    }

    /**
     * The view rendered, as strings: the client sends them back unchanged, so no precision is lost (see CONSTRAINTS.md).
     *
     * @param id the same short hash as {@link AbstractFractalMaster#getViewId()} gives for the same view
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
     * @return how many steps the point takes to get further than {@link #MAX_VALUE} from 0, or {@link #MAX_ITERATIONS}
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
                String.valueOf(re(context.width)),
                String.valueOf(im(context.height)),
                String.valueOf(context.zoom),
                shortSha256(description),
                description);
    }

    /**
     * @return the column's iteration counts from top to bottom, {@link #BYTES_PER_COUNT} bytes each, low byte first
     */
    public byte[] renderColumn(final int xpx) {
        final byte[] column = new byte[context.height * BYTES_PER_COUNT];
        final double re = re(xpx);
        for (int ypx = 0; ypx < context.height; ypx++) {
            final int it = iterations(re, im(ypx));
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

        return iterations(re(xpx), im(ypx));
    }

    // Both use the same arithmetic as AbstractFractalWorker.translateDouble, which returns a DoubleComplex.

    private double re(final int xpx) {
        return context.origRe + (context.range * context.zoom * (xpx / (double) context.width));
    }

    private double im(final int ypx) {
        return context.origIm + (context.range * context.zoom * (ypx / (double) context.height));
    }
}
