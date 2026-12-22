package foj.fractal.engine;

/**
 * Same counts as {@link MandelbrotFractalRenderer}, with {@link DoubleComplex} objects: the
 * {@link MandelbrotMode#DOUBLE_COMPLEX} mode, kept to compare their performance.
 */
public class MandelbrotDoubleComplexFractalRenderer extends FractalRenderer {

    public MandelbrotDoubleComplexFractalRenderer(
            final MandelbrotFractalContext context,
            final int maxIterations) {

        super(context, maxIterations);
    }

    @Override
    protected int iterations(
            final double re,
            final double im) {

        final DoubleComplex cur = new DoubleComplex(re, im);
        double abs = 0.0;
        DoubleComplex z = new DoubleComplex();
        int it = 0;
        for (; it < maxIterations && abs <= MAX_VALUE; it++) {
            // z^2 + <current>
            z = DoubleComplex.multiply(z, z);
            z = DoubleComplex.add(z, cur);
            abs = DoubleComplex.absolute(z);
        }

        return it;
    }
}
