package foj.fractal.engine;

public abstract class AbstractFractalContext {

    private static final int ZOOM = 2;
    private static final int RANGE = 4;

    protected int width;
    protected int height;
    protected double range;

    protected double origRe;
    protected double origIm;
    protected double zoom;

    /**
     * Renders exactly the given origin and zoom, at whatever width and height this context has.
     */
    public void addView(
            final double origRe,
            final double origIm,
            final double zoom) {

        this.origRe = origRe;
        this.origIm = origIm;
        this.zoom = zoom;
    }

    public void addMoveParams(
            final int shiftX,
            final int shiftY,
            final double origRe,
            final double origIm,
            final double zoom) {

        addView(origRe, origIm, zoom);
        moveOrigin(shiftX, shiftY);
    }

    public void addZoomIn(
            final double origRe,
            final double origIm,
            final double zoom) {

        addView(origRe, origIm, zoom / ZOOM);
        moveOrigin(this.width / ZOOM, this.height / ZOOM);
    }

    public void addZoomOut(
            final double origRe,
            final double origIm,
            final double zoom) {

        addView(origRe, origIm, zoom * ZOOM);
        moveOrigin(this.width / -RANGE, this.height / -RANGE);
    }

    private void moveOrigin(
            final int xpx,
            final int ypx) {

        this.origRe = re(xpx);
        this.origIm = im(ypx);
    }

    // Convert pixel [x,y] on an image sized [width,height] into a complex value, based on a fixed range, zoom factor and
    // origin at pixel [0,0].

    double re(final int xpx) {
        return origRe + (range * zoom * (xpx / (double) width));
    }

    double im(final int ypx) {
        return origIm + (range * zoom * (ypx / (double) height));
    }
}
