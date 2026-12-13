package foj.fractal.engine;

import static foj.fractal.engine.Statics.encodePixel;

@SuppressWarnings({
        "DuplicatedCode",
        "CommentedOutCode"
})

public class MultipliedExponentFractalWorker extends AbstractFractalWorker {

    private static final int MAX_ITERATIONS_INT = 500;
    private static final double MAX_ITERATIONS_DBL = MAX_ITERATIONS_INT;
    private static final double MAX_VALUE = 10.0;

    // The column this worker renders, from top to bottom.
    private final int xpx;
    private final MultipliedExponentFractalContext params;
    private final WorkPublisher publisher;

    public MultipliedExponentFractalWorker(
            final int xpx,
            final MultipliedExponentFractalContext params,
            final WorkPublisher publisher) {

        this.xpx = xpx;
        this.params = params;
        this.publisher = publisher;
    }

    @Override
    public void work() {
        final int size = params.height;
        final StringBuilder builder = new StringBuilder(size * params.maxEncodedPixelLength);
        for (int ypx = 0; ypx < size; ypx++) {
            calculate(builder, xpx, ypx);
        }

        publisher.publish(builder.toString());
    }

    final void calculate(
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
        DoubleComplex z = cur;
        int it = 0;
        for (; it < MAX_ITERATIONS_INT && abs <= MAX_VALUE; it++) {
            // c * e^z
            z = DoubleComplex.multiply(
                    params.constant,
                    DoubleComplex.exponent(z));

            abs = DoubleComplex.absolute(z);
        }

        final ColorScheme colorScheme = ColorScheme.LESS_32_GREEN_64_MIN;
        final int red = colorScheme.red(it / MAX_ITERATIONS_DBL);
        final int green = colorScheme.green(it / MAX_ITERATIONS_DBL);
        final int blue = colorScheme.blue(it / MAX_ITERATIONS_DBL);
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