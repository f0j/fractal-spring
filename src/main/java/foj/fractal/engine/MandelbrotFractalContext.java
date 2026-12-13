package foj.fractal.engine;

public class MandelbrotFractalContext extends AbstractFractalContext {

    public MandelbrotFractalContext(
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
