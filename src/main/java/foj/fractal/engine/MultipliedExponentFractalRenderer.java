package foj.fractal.engine;

/**
 * c * e^z, starting from the pixel's point. Same counts as {@link MultipliedExponentFractalWorker}.
 */
public class MultipliedExponentFractalRenderer extends FractalRenderer {

    private final double cRe;
    private final double cIm;

    public MultipliedExponentFractalRenderer(final MultipliedExponentFractalContext context) {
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
            // e^z = e^zRe * (cos(zIm) + sin(zIm)i)
            final double r = Math.exp(zRe);
            final double expRe = r * Math.cos(zIm);
            final double expIm = r * Math.sin(zIm);

            zRe = cRe * expRe - cIm * expIm;
            zIm = cRe * expIm + cIm * expRe;
            abs = Math.sqrt(zRe * zRe + zIm * zIm);
        }

        return it;
    }
}
