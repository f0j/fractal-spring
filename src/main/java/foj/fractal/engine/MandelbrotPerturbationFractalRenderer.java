package foj.fractal.engine;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * Same picture as {@link MandelbrotFractalRenderer}, drawn by <em>perturbation</em>: the
 * {@link MandelbrotMode#PERTURBATION} mode. Every pixel is drawn this way, not only the ones where the plain
 * {@code double} loop runs out of precision.
 *
 * <h2>The problem</h2>
 * A {@code double} holds about 16 significant digits. Deep in a zoom, all the points of the image look like
 * {@code -0.7436447860 + 0.0000000000000001}: the first digits are the same everywhere, and the digits that tell pixels
 * apart are at the very end, where a {@code double} has no room for them. The plain loop adds c to z at every step, so
 * it keeps throwing those last digits away, and neighbouring pixels end up with identical (wrong) counts.
 *
 * <h2>The idea</h2>
 * <ol>
 *   <li>Pick one <b>reference point</b> C, the centre of the view, and iterate it <em>once</em> with many digits
 *       ({@link BigDecimal}). Its orbit Z0, Z1, Z2... is rounded to {@code double} and stored. That rounding is harmless:
 *       Z is a number of ordinary size, and only needs ~16 digits <em>relative to itself</em>.
 *   <li>Every pixel is C plus a tiny distance, <b>Δ</b> (a "delta"). Its own orbit is the reference's orbit plus a
 *       small difference, <b>δ</b>: after n steps, z<sub>n</sub> = Z<sub>n</sub> + δ<sub>n</sub>.
 *   <li>Instead of tracking z, track only δ. Subtract the reference's step (Z' = Z² + C) from the pixel's step
 *       (z' = z² + c) with z = Z + δ and c = C + Δ:
 *       <pre>
 *   z' - Z' = (Z + δ)² + (C + Δ) - Z² - C
 *           = 2Zδ + δ² + Δ          so          δ' = 2Zδ + δ² + Δ  =  (2Z + δ)·δ + Δ
 *       </pre>
 *       The big parts have cancelled. δ and Δ are tiny, but a {@code double} stores a tiny number as precisely as a big
 *       one (1e-50 has as many digits as 1): the loss only happens when a tiny number is <em>added to</em> a big one,
 *       and this formula never does that.
 * </ol>
 * The cost is one reference orbit per image, plus one array read per step in the pixel loop.
 *
 * <h2>Rebasing</h2>
 * The formula goes wrong in two cases, so the loop restarts the pixel's "split" when either could happen:
 * <ul>
 *   <li>The pixel's orbit passes very close to 0 while the reference's does not. Then δ is nearly -Z, and Z + δ cancels
 *       to a few correct digits (the classic "glitch": patches of wrong pixels).
 *   <li>The reference ends before the pixel's orbit does (the reference escaped, or hit the iteration cap).
 * </ul>
 * The fix is that the next step depends only on the pixel's current value z and on its c, not on how it got there. So z
 * may be re-split any way we like. Re-split it as "reference at step 0 (which is 0) plus offset z": set δ = z and go back
 * to the start of the reference (m = 0). The pixel has not moved, only the way it is written down has.
 * <p>"Close to 0" is tested as |z| &lt; |δ|: if z is smaller than the offset, the offset is the bigger problem.
 *
 * <h2>Where the coordinates come from</h2>
 * Δ is worked out straight from the pixel's distance to the centre of the image, never as "pixel's c minus the centre's
 * c", which would subtract two nearly equal numbers and lose exactly the digits we need.
 * <p>The view itself (origin and zoom) is still held as {@code double}s, so this mode cannot go deeper than the view
 * can describe; what it fixes is the arithmetic <em>inside</em> the iteration. Rendering is limited to what the
 * double-valued view can name (see {@code 2026-12-13_1646-precision-for-zooming.md}, step 2).
 */
public class MandelbrotPerturbationFractalRenderer extends FractalRenderer {

    // The orbit is abandoned once |Z| passes this, like the pixels'. Squared, so no square root is needed.
    private static final double MAX_VALUE_SQUARED = MAX_VALUE * MAX_VALUE;

    // Digits beyond what one pixel's size needs, so rounding of the reference orbit does not reach the pixels' digits.
    // The orbit amplifies rounding errors, so this is generous.
    private static final int SPARE_DIGITS = 25;
    private static final int MIN_DIGITS = 40;

    private final AbstractFractalContext context;

    // The reference orbit, rounded to double: Z_k = (refRe[k], refIm[k]) for k = 0 until refLength. Never changed after
    // the constructor, so the render threads share it without locks.
    private final double[] refRe;
    private final double[] refIm;
    private final int refLength;

    // Δ of a pixel is its distance from the centre pixel (centreX, centreY), scaled to the complex plane.
    private final double centreX;
    private final double centreY;
    private final double unitRe;
    private final double unitIm;

    public MandelbrotPerturbationFractalRenderer(
            final MandelbrotFractalContext context,
            final int maxIterations) {

        super(context, maxIterations);
        this.context = context;

        // Size of one pixel on the complex plane. Fixes how many digits the reference needs.
        this.unitRe = context.range * context.zoom / context.width;
        this.unitIm = context.range * context.zoom / context.height;
        this.centreX = context.width / 2.0;
        this.centreY = context.height / 2.0;

        // The reference point C: the middle of the image. Built from the view's doubles with BigDecimal, which holds
        // each of them exactly, so the sum is exact too (a double + a double added as doubles would round).
        final BigDecimal centreRe = new BigDecimal(context.origRe).add(new BigDecimal(unitRe * centreX));
        final BigDecimal centreIm = new BigDecimal(context.origIm).add(new BigDecimal(unitIm * centreY));

        final double pixel = Math.min(unitRe, unitIm);
        final int digits = Math.max(MIN_DIGITS, (int) Math.ceil(-Math.log10(pixel)) + SPARE_DIGITS);
        final MathContext mc = new MathContext(digits);

        final double[] re = new double[maxIterations + 1];
        final double[] im = new double[maxIterations + 1];

        // Z_0 = 0, and Z_{k+1} = Z_k^2 + C, in high precision. Every operation rounds to `digits` digits: without
        // that, each multiplication would about double the length of the numbers.
        BigDecimal zRe = BigDecimal.ZERO;
        BigDecimal zIm = BigDecimal.ZERO;
        int n = 0;
        while (true) {
            re[n] = zRe.doubleValue();
            im[n] = zIm.doubleValue();
            n++;
            // Stop at the cap, or once the reference has escaped. The escaping point is stored too (above), so that the
            // pixels can still see it.
            if (n > maxIterations || re[n - 1] * re[n - 1] + im[n - 1] * im[n - 1] > MAX_VALUE_SQUARED) {
                break;
            }

            // (a + bi)^2 = (a*a - b*b) + 2ab i, as in MandelbrotFractalRenderer.
            final BigDecimal squaredRe = zRe.multiply(zRe, mc).subtract(zIm.multiply(zIm, mc), mc);
            final BigDecimal squaredIm = zRe.multiply(zIm, mc).multiply(BigDecimal.TWO, mc);
            zRe = squaredRe.add(centreRe, mc);
            zIm = squaredIm.add(centreIm, mc);
        }

        this.refRe = re;
        this.refIm = im;
        this.refLength = n;
    }

    @Override
    public byte[] renderColumn(final int xpx) {
        final byte[] column = new byte[context.height * BYTES_PER_COUNT];
        for (int ypx = 0; ypx < context.height; ypx++) {
            final int it = pixelIterations(xpx, ypx);
            column[ypx * BYTES_PER_COUNT] = (byte) it;
            column[ypx * BYTES_PER_COUNT + 1] = (byte) (it >> 8);
        }

        return column;
    }

    @Override
    int renderPixel(
            final int xpx,
            final int ypx) {

        return pixelIterations(xpx, ypx);
    }

    /**
     * Only here because the base class asks for it; its callers are overridden above. Takes absolute coordinates, so it
     * can only be as accurate as they are.
     */
    @Override
    protected int iterations(
            final double re,
            final double im) {

        return iterate(
                re - (context.origRe + unitRe * centreX),
                im - (context.origIm + unitIm * centreY));
    }

    private int pixelIterations(
            final int xpx,
            final int ypx) {

        // Δ: how far this pixel is from the reference point, on the complex plane. Small, and accurate.
        return iterate((xpx - centreX) * unitRe, (ypx - centreY) * unitIm);
    }

    /**
     * @param dRe Δ's real part: the pixel's c, minus the reference point's
     * @param dIm Δ's imaginary part
     */
    private int iterate(
            final double dRe,
            final double dIm) {

        // δ, the pixel's orbit minus the reference's, as of the current step. Both start at 0, as z does.
        double eRe = 0.0;
        double eIm = 0.0;
        // m: which step of the reference the offset is measured from. It runs alongside `it`, except that a rebase
        // sends it back to 0.
        int m = 0;
        int it = 0;
        final int last = refLength - 1;

        while (it < maxIterations) {
            // 1. δ' = (2Z + δ)·δ + Δ, with Z the reference's value at step m. Let p + qi = 2Z + δ, then multiply
            //    (p + qi)(δre + δim·i) = (p·δre - q·δim) + (p·δim + q·δre)i. Both lines use the old δ.
            final double p = 2.0 * refRe[m] + eRe;
            final double q = 2.0 * refIm[m] + eIm;
            final double nextRe = p * eRe - q * eIm + dRe;
            final double nextIm = p * eIm + q * eRe + dIm;
            eRe = nextRe;
            eIm = nextIm;

            // 2. Move on one step, in the reference and in the count.
            m++;
            it++;

            // 3. The pixel's real value: z = Z + δ. Only this one addition mixes the large and the small, and its
            //    result is the pixel's z itself, which needs no more precision than a plain loop gives.
            final double zRe = refRe[m] + eRe;
            final double zIm = refIm[m] + eIm;
            final double zAbs2 = zRe * zRe + zIm * zIm;

            // 4. Escaped: the same test as the other modes, on the squares so that no square root is needed.
            if (zAbs2 > MAX_VALUE_SQUARED) {
                return it;
            }

            // 5. Rebase if z is smaller than δ (z is near 0, where Z + δ would cancel), or if the reference has no
            //    more steps to give. Checked after the escape test and before the next step, so step 1 never reads past
            //    the end of the reference.
            if (zAbs2 < eRe * eRe + eIm * eIm || m == last) {
                eRe = zRe;
                eIm = zIm;
                m = 0;
            }
        }

        return it;
    }
}
