package foj.fractal.engine;

public class MultipliedExponentFractalContext extends AbstractFractalContext {

    protected final DoubleComplex constant;

    public MultipliedExponentFractalContext(
            final int width,
            final int height) {

        this.width = width;
        this.height = height;
        this.origRe = -2;
        this.origIm = -2;
        this.zoom = 1.0;
        this.range = 4.0;
        this.constant = new DoubleComplex(0.5444, -0.0622);
    }
}
