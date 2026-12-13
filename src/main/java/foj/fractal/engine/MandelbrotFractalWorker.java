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
}
