package foj.fractal.engine;

public class JuliaFractalContext extends AbstractFractalContext {

    protected final DoubleComplex constant;

    public JuliaFractalContext(
            final int width,
            final int height) {

        this.width = width;
        this.height = height;
        this.origRe = -2;
        this.origIm = -2;
        this.zoom = 1.0;
        this.range = 4.0;
        this.constant = new DoubleComplex(-0.8, 0.156);
    }
}
