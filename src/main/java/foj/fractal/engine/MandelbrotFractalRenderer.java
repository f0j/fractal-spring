package foj.fractal.engine;

/**
 * z^2 + c, where c is the pixel's point and z starts from 0. The {@link MandelbrotMode#PRIMITIVE} mode: same counts as
 * {@link MandelbrotFractalWorker#mandelbrotPrimitive}, which explains the arithmetic.
 */
public class MandelbrotFractalRenderer extends FractalRenderer {

    public MandelbrotFractalRenderer(final MandelbrotViewContext context) {
        super(context);
    }

    @Override
    protected int iterations(
            final double re,
            final double im) {

        double zRe = 0.0;
        double zIm = 0.0;
        double abs = 0.0;
        int it = 0;
        for (; it < MAX_ITERATIONS && abs <= MAX_VALUE; it++) {
            // z^2 = (zRe*zRe - zIm*zIm) + (2*zRe*zIm)i
            final double squaredRe = zRe * zRe - zIm * zIm;
            final double squaredIm = 2.0 * (zRe * zIm);

            zRe = squaredRe + re;
            zIm = squaredIm + im;
            abs = Math.sqrt(zRe * zRe + zIm * zIm);
        }

        return it;
    }
}
