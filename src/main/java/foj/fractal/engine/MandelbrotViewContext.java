package foj.fractal.engine;

/**
 * The Mandelbrot set's view alone, starting where {@link MandelbrotFractalContext} does. That one also holds the colours,
 * which are not needed to count iterations, and logs through SLF4J, which is not there without Spring.
 */
public class MandelbrotViewContext extends AbstractFractalContext {

    public MandelbrotViewContext(
            final int width,
            final int height) {

        this.width = width;
        this.height = height;
        this.origRe = -2.5;
        this.origIm = -2.0;
        this.zoom = 1.0;
        this.range = 4.0;
    }
}
