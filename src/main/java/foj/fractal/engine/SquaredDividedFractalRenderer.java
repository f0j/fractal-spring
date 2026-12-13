package foj.fractal.engine;

/**
 * z^2 + c/z, starting from the pixel's point. Same counts as {@link SquaredDividedFractalWorker}.
 */
public class SquaredDividedFractalRenderer extends FractalRenderer {

    private final double cRe;
    private final double cIm;

    public SquaredDividedFractalRenderer(final SquaredDividedFractalContext context) {
        super(context);
        this.cRe = context.constant.re;
        this.cIm = context.constant.im;
    }

    @Override
    protected int iterations(
            final double re,
            final double im) {

        double zRe = re;
        double zIm = im;
        double abs = 0.0;
        int it = 0;
        for (; it < MAX_ITERATIONS && abs <= MAX_VALUE; it++) {
            // c/z: multiplying top and bottom by z's conjugate (zRe - zIm*i) leaves a real number below,
            // zRe*zRe + zIm*zIm. At z = 0 this is NaN, which ends the loop, as it does in the worker.
            final double denominator = zRe * zRe + zIm * zIm;
            final double dividedRe = (cRe * zRe + cIm * zIm) / denominator;
            final double dividedIm = (cIm * zRe - cRe * zIm) / denominator;

            // z^2 = (zRe*zRe - zIm*zIm) + (2*zRe*zIm)i
            final double squaredRe = zRe * zRe - zIm * zIm;
            final double squaredIm = 2.0 * (zRe * zIm);

            zRe = squaredRe + dividedRe;
            zIm = squaredIm + dividedIm;
            abs = Math.sqrt(zRe * zRe + zIm * zIm);
        }

        return it;
    }
}
