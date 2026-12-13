package foj.fractal.engine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static foj.fractal.engine.Statics.FIELD_DELIM;
import static foj.fractal.engine.Statics.decodeColour;

public class MandelbrotFractalContext extends AbstractFractalContext {

    private static final Logger LOG = LoggerFactory.getLogger(MandelbrotFractalContext.class);

    protected final String colour;
    protected final ColorScheme colorScheme;
    // Added to each pixel's iteration count before it picks a colour.
    protected final int shift;
    // Multiplies each pixel's shifted iteration count before it picks a colour.
    protected final double amplify;
    // How the worker represents complex numbers while it iterates.
    protected final MandelbrotMode mode;

    // Whether to fill iterationCounts and log it; off by default, since every pixel updates the same shared map.
    private final boolean logIterationCounts;
    // Pixels per iteration count ("it" in the worker), filled by every column's worker at once.
    private final Map<Integer, Integer> iterationCounts = new ConcurrentHashMap<>();
    private final AtomicInteger columnsLeft;

    /**
     * @param colour "#rrggbb" of the points that escape quickly; the palette is derived from it
     * @param shift added to each pixel's iteration count before it picks a colour, from -MAX_SHIFT to MAX_SHIFT
     * @param amplify multiplies each pixel's shifted iteration count before it picks a colour, from 0 to MAX_AMPLIFY
     * @param mode how the worker represents complex numbers while it iterates
     * @param logIterationCounts whether to count pixels per iteration count and log them once every column is done
     * @throws IllegalArgumentException when the colour is not in that format or the shift or amplify is out of range
     */
    public MandelbrotFractalContext(
            final int width,
            final int height,
            final String colour,
            final int shift,
            final double amplify,
            final MandelbrotMode mode,
            final boolean logIterationCounts) {

        if (Math.abs(shift) > Statics.MAX_SHIFT) {
            throw new IllegalArgumentException("bad shift: " + shift);
        }

        // Also refuses NaN.
        if (!(amplify >= 0 && amplify <= Statics.MAX_AMPLIFY)) {
            throw new IllegalArgumentException("bad amplify: " + amplify);
        }

        this.shift = shift;
        this.amplify = amplify;
        this.mode = mode;
        this.logIterationCounts = logIterationCounts;
        this.width = width;
        this.height = height;
        this.columnsLeft = new AtomicInteger(width);
        this.origRe = -2.5;
        this.origIm = -2.0;
        this.zoom = 1.0;
        this.range = 4.0;

        final int[] rgb = decodeColour(colour);
        this.colour = colour;
        this.colorScheme = ColorScheme.fromBase(rgb[0], rgb[1], rgb[2]);

        final int widthSize = String.valueOf(width).length();
        final int heightSize = String.valueOf(height).length();
        final int delimSize = FIELD_DELIM.length();
        this.maxEncodedPixelLength =
                widthSize + delimSize +
                        heightSize + delimSize +
                        Statics.ENCODED_COLOUR_LENGTH + delimSize;

    }

    @Override
    public String describe() {
        return super.describe() + ", colour=" + colour + ", shift=" + shift + ", amplify=" + amplify + ", mode=" + mode.wireName();
    }

    /**
     * Counts one pixel that took the given number of iterations, when iteration counts are logged.
     */
    void countIterations(final int it) {
        if (logIterationCounts) {
            iterationCounts.merge(it, 1, Integer::sum);
        }
    }

    /**
     * Called once per column after it is published; the last column logs the iteration counts, when enabled.
     */
    void columnDone() {
        if (logIterationCounts && columnsLeft.decrementAndGet() == 0) {
            logIterationCounts();
        }
    }

    /**
     * Logs every iteration count with its number of pixels, most pixels first.
     */
    private void logIterationCounts() {
        final List<Map.Entry<Integer, Integer>> entries = new ArrayList<>(iterationCounts.entrySet());
        entries.sort(Map.Entry.<Integer, Integer>comparingByValue(Comparator.reverseOrder())
                .thenComparing(Map.Entry.comparingByKey()));

        final double total = (double) width * height;
        final StringBuilder sb = new StringBuilder(64 + entries.size() * 40);
        sb.append("iteration counts for ").append(describe())
                .append(": ").append(entries.size()).append(" distinct, most pixels first");
        for (final Map.Entry<Integer, Integer> entry : entries) {
            final double percent = 100.0 * entry.getValue() / total;
            if (entry.getKey() == MandelbrotFractalWorker.MAX_ITERATIONS_INT
                    || percent <= 1) {

                continue;
            }

            sb.append(System.lineSeparator())
                    .append("    it=").append(entry.getKey())
                    .append(" pixels=").append(entry.getValue())
                    .append(String.format(" (%.3f%%)", percent));
        }

        LOG.info(sb.toString());
    }
}
