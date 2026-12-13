package foj.fractal.engine;

import static foj.fractal.engine.Statics.encodePixel;

@SuppressWarnings({
        "ExtractMethodRecommender",
        "UnnecessaryLocalVariable",
        "CommentedOutCode",
        "DuplicatedCode"
})

public class MandelbrotFractalWorker extends AbstractFractalWorker {

    static final int MAX_ITERATIONS_INT = 500;

    private static final double MAX_ITERATIONS_DBL = MAX_ITERATIONS_INT;
    private static final double MAX_VALUE = 10.0;

    private final int[] xpxs;
    private final int[] ypxs;
    private final MandelbrotFractalContext params;
    private final WorkPublisher publisher;

    public MandelbrotFractalWorker(
            final int[] xpxs,
            final int[] ypxs,
            final MandelbrotFractalContext params,
            final WorkPublisher publisher) {

        this.xpxs = xpxs;
        this.ypxs = ypxs;
        this.params = params;
        this.publisher = publisher;
    }

    @Override
    public void work() {
        final int size = xpxs.length;
        final StringBuilder builder = new StringBuilder(size * params.maxEncodedPixelLength);
        // Chosen once per column, not per pixel, so each mode's loop stays as simple for the JIT as the original.
        switch (params.mode) {
            case DOUBLE_COMPLEX -> {
                for (int i = 0; i < size; i++) {
                    final int xpx = xpxs[i];
                    final int ypx = ypxs[i];
                    mandelbrotDoubleComplex(builder, xpx, ypx);
                }
            }
            case PRIMITIVE -> {
                for (int i = 0; i < size; i++) {
                    final int xpx = xpxs[i];
                    final int ypx = ypxs[i];
                    mandelbrotPrimitive(builder, xpx, ypx);
                }
            }
        }

        publisher.publish(builder.toString());
        params.columnDone();
    }

    final void mandelbrotDoubleComplex(
            final StringBuilder builder,
            final int xpx,
            final int ypx) {

        final DoubleComplex cur = translateDouble(
                xpx,
                ypx,
                params.width,
                params.height,
                params.range,
                params.zoom,
                params.origRe,
                params.origIm);

        double abs = 0.0;
        DoubleComplex z = new DoubleComplex();
        int it = 0;
        for (; it < MAX_ITERATIONS_INT && abs <= MAX_VALUE; it++) {
            // z^2 + <current>
            z = DoubleComplex.multiply(z, z);
            z = DoubleComplex.add(z, cur);
            abs = DoubleComplex.absolute(z);
        }

        final double amplified;
        if (it < MAX_ITERATIONS_INT) {
            // Kept within [0,MAX_ITERATIONS_INT], the range the palette covers.
            final int shifted = Math.max(0, Math.min(it + params.shift, MAX_ITERATIONS_INT));

            // Applied after the shift, and kept within the same range.
            amplified = Math.min(shifted * params.amplify, MAX_ITERATIONS_DBL);
        } else {
            amplified = it;
        }

        final ColorScheme colorScheme = params.colorScheme;
        final int red = colorScheme.red(amplified / MAX_ITERATIONS_DBL);
        final int green = colorScheme.green(amplified / MAX_ITERATIONS_DBL);
        final int blue = colorScheme.blue(amplified / MAX_ITERATIONS_DBL);
        params.countIterations((int) amplified);
        encodePixel(builder, xpx, ypx, red, green, blue);

//        {
//            final StringBuilder sb = new StringBuilder();
//            sb.append("xpx=").append(xpx);
//            sb.append(", ypx=").append(ypx);
//            sb.append(", cur=").append(cur);
//            sb.append(", i=").append(i);
//            sb.append(", red=").append(red);
//            sb.append(", green=").append(green);
//            sb.append(", blue=").append(blue);
//            sb.append(", abs=").append(abs);
//            log.info(sb.toString());
//        }
    }

    /**
     * Same result as {@link #mandelbrotDoubleComplex}, pixel for pixel, but each complex number is held as two
     * {@code double}s, its real and imaginary parts, instead of a {@link DoubleComplex}. The loop allocates nothing.
     *
     * <p>The pixel stands for a point c on the complex plane. Starting from z = 0, the loop repeats z = z^2 + c. Points
     * of the Mandelbrot set keep z small forever; the others make z grow without limit. The number of steps z takes to
     * get further than {@link #MAX_VALUE} from 0 picks the colour, and points still within it after
     * {@link #MAX_ITERATIONS_INT} steps count as inside the set.
     *
     * <p>Complex multiplication multiplies out the brackets, like any two-term expressions, and then uses i*i = -1:
     * <pre>
     *   (a + bi)(c + di) = ac + adi + bci + bd(i*i)
     *                    = (ac - bd) + (ad + bc)i
     * </pre>
     * Squaring is the case where both factors are z = a + bi:
     * <pre>
     *   (a + bi)(a + bi) = (aa - bb) + (ab + ba)i
     *                    = (aa - bb) + 2abi
     * </pre>
     */
    final void mandelbrotPrimitive(
            final StringBuilder builder,
            final int xpx,
            final int ypx) {

        // c, the point this pixel stands for. Same arithmetic as translateDouble, which returns it as a DoubleComplex.
        final double factor = params.range * params.zoom;
        final double cRe = params.origRe + (factor * (xpx / (double) params.width));
        final double cIm = params.origIm + (factor * (ypx / (double) params.height));

        // z = 0 + 0i
        double zRe = 0.0;
        double zIm = 0.0;
        // |z|, the distance from z to 0
        double abs = 0.0;

        int it = 0;
        for (; it < MAX_ITERATIONS_INT && abs <= MAX_VALUE; it++) {
            // z^2 = (zRe*zRe - zIm*zIm) + (2*zRe*zIm)i, as explained above. Both parts use the old zRe and zIm, so
            // they are kept apart until both are worked out.
            final double squaredRe = zRe * zRe - zIm * zIm;
            final double squaredIm = 2.0 * (zRe * zIm);

            // z^2 + c: complex numbers add part by part, real to real and imaginary to imaginary.
            zRe = squaredRe + cRe;
            zIm = squaredIm + cIm;

            // |z| = sqrt(zRe^2 + zIm^2), Pythagoras on the complex plane. Comparing zRe^2 + zIm^2 with MAX_VALUE^2
            // would skip the square root, but could colour a pixel right on the limit differently from the
            // DoubleComplex mode. The two modes are compared, so they must draw the same image.
            abs = Math.sqrt(zRe * zRe + zIm * zIm);
        }

        paintPixel(builder, xpx, ypx, it);
    }

    /**
     * Colours the pixel from its iteration count, with the applied shift and amplify, and appends it to the column.
     * Repeats the end of {@link #mandelbrotDoubleComplex}, which is left as it is so the original stays unchanged.
     */
    private void paintPixel(
            final StringBuilder builder,
            final int xpx,
            final int ypx,
            final int it) {

        final double amplified;
        if (it < MAX_ITERATIONS_INT) {
            // Kept within [0,MAX_ITERATIONS_INT], the range the palette covers.
            final int shifted = Math.max(0, Math.min(it + params.shift, MAX_ITERATIONS_INT));

            // Applied after the shift, and kept within the same range.
            amplified = Math.min(shifted * params.amplify, MAX_ITERATIONS_DBL);
        } else {
            amplified = it;
        }

        final ColorScheme colorScheme = params.colorScheme;
        final int red = colorScheme.red(amplified / MAX_ITERATIONS_DBL);
        final int green = colorScheme.green(amplified / MAX_ITERATIONS_DBL);
        final int blue = colorScheme.blue(amplified / MAX_ITERATIONS_DBL);
        params.countIterations((int) amplified);
        encodePixel(builder, xpx, ypx, red, green, blue);
    }
}
