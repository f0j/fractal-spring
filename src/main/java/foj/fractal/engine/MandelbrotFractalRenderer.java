package foj.fractal.engine;

/**
 * z^2 + c, where c is the pixel's point and z starts from 0. The {@link MandelbrotMode#PRIMITIVE} mode.
 *
 * <p>Points of the Mandelbrot set keep z small forever; the others make z grow without limit. The number of steps z takes
 * to get further than {@link #MAX_VALUE} from 0 picks the colour, and points still within it after {@link #maxIterations}
 * steps count as inside the set.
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
public class MandelbrotFractalRenderer extends FractalRenderer {

    public MandelbrotFractalRenderer(
            final MandelbrotFractalContext context,
            final int maxIterations) {

        super(context, maxIterations);
    }

    @Override
    protected int iterations(
            final double re,
            final double im) {

        double zRe = 0.0;
        double zIm = 0.0;
        double abs = 0.0;
        int it = 0;
        for (; it < maxIterations && abs <= MAX_VALUE; it++) {
            // z^2 = (zRe*zRe - zIm*zIm) + (2*zRe*zIm)i, as explained above. Both parts use the old zRe and zIm, so
            // they are kept apart until both are worked out.
            final double squaredRe = zRe * zRe - zIm * zIm;
            final double squaredIm = 2.0 * (zRe * zIm);

            // z^2 + c: complex numbers add part by part, real to real and imaginary to imaginary.
            zRe = squaredRe + re;
            zIm = squaredIm + im;

            // |z| = sqrt(zRe^2 + zIm^2), Pythagoras on the complex plane. Comparing zRe^2 + zIm^2 with MAX_VALUE^2
            // would skip the square root, but could colour a pixel right on the limit differently from the
            // DoubleComplex mode. The two modes are compared, so they must draw the same image.
            abs = Math.sqrt(zRe * zRe + zIm * zIm);
        }

        return it;
    }
}
