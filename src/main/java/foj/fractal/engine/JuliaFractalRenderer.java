package foj.fractal.engine;

/**
 * z^2 + c, starting from the pixel's point. Same counts as {@link JuliaFractalWorker}.
 */
public class JuliaFractalRenderer extends FractalRenderer {

    private final double cRe;
    private final double cIm;

    public JuliaFractalRenderer(final JuliaFractalContext context) {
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
            // z^2 = (zRe*zRe - zIm*zIm) + (2*zRe*zIm)i
            final double squaredRe = zRe * zRe - zIm * zIm;
            final double squaredIm = 2.0 * (zRe * zIm);

            zRe = squaredRe + cRe;
            zIm = squaredIm + cIm;
            abs = Math.sqrt(zRe * zRe + zIm * zIm);
        }

        return it;
    }
}
