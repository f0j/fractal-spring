package foj.fractal.engine;

/**
 * How complex numbers are represented while counting iterations, chosen per request with the "mode"
 * radio on the Mandelbrot page, so that representations can be compared on the same view.
 */
public enum MandelbrotMode {

    /**
     * Immutable {@link DoubleComplex} objects, i.e. the original implementation.
     */
    DOUBLE_COMPLEX("DoubleComplex"),

    /**
     * Two {@code double}s per complex number, its real and imaginary parts, so the loop allocates nothing.
     * Draws the same image as {@link #DOUBLE_COMPLEX}.
     */
    PRIMITIVE("Primitive"),

    /**
     * Perturbation: one reference orbit in {@link java.math.BigDecimal}, and each pixel as a small {@code double}
     * offset from it. See {@link MandelbrotPerturbationFractalRenderer}.
     */
    PERTURBATION("Perturbation");

    // As sent by the client: the value of the radio in mandelbrot.html.
    private final String wireName;

    MandelbrotMode(final String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    /**
     * @return the mode the client names, e.g. "DoubleComplex"
     * @throws IllegalArgumentException when no mode has that name
     */
    public static MandelbrotMode fromWireName(final String wireName) {
        for (final MandelbrotMode mode : values()) {
            if (mode.wireName.equals(wireName)) {
                return mode;
            }
        }

        throw new IllegalArgumentException("bad mode: " + wireName);
    }
}
