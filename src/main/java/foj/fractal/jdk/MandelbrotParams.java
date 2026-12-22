package foj.fractal.jdk;

import foj.fractal.engine.ColorScheme;
import foj.fractal.engine.FractalPalette;
import foj.fractal.engine.FractalRenderer;
import foj.fractal.engine.MandelbrotDoubleComplexFractalRenderer;
import foj.fractal.engine.MandelbrotFractalRenderer;
import foj.fractal.engine.MandelbrotMode;
import foj.fractal.engine.MandelbrotPerturbationFractalRenderer;
import foj.fractal.engine.MandelbrotFractalContext;

import static foj.fractal.engine.Statics.AMPLIFY_NAME;
import static foj.fractal.engine.Statics.COLOUR_NAME;
import static foj.fractal.engine.Statics.DEFAULT_AMPLIFY;
import static foj.fractal.engine.Statics.DEFAULT_COLOUR;
import static foj.fractal.engine.Statics.DEFAULT_FLOOR;
import static foj.fractal.engine.Statics.DEFAULT_ITERATIONS;
import static foj.fractal.engine.Statics.FLOOR_NAME;
import static foj.fractal.engine.Statics.DEFAULT_MODE;
import static foj.fractal.engine.Statics.ITERATIONS_NAME;
import static foj.fractal.engine.Statics.MAX_ITERATIONS_INPUT;
import static foj.fractal.engine.Statics.MIN_ITERATIONS;
import static foj.fractal.engine.Statics.DEFAULT_SHIFT;
import static foj.fractal.engine.Statics.MAX_AMPLIFY;
import static foj.fractal.engine.Statics.MODE_NAME;
import static foj.fractal.engine.Statics.SHIFT_NAME;
import static foj.fractal.engine.Statics.decodeColour;

/**
 * The query parameters only the Mandelbrot set has. Each is optional:
 * <ul>
 *   <li>{@code colour} ({@code #rrggbb}), {@code shift}, {@code amplify} and {@code floor} (the count at which the colours
 *   start) for the palette and the PNG
 *   <li>{@code iterations}, the most steps a point gets before it counts as inside the set, for the pixels, the palette
 *   and the PNG
 *   <li>{@code mode} (see {@link MandelbrotMode}) for the pixels and the PNG
 * </ul>
 */
class MandelbrotParams {

    private MandelbrotParams() {
    }

    static FractalPalette palette(final Query query) {
        final int[] rgb;
        try {
            rgb = decodeColour(query.text(COLOUR_NAME, DEFAULT_COLOUR));
        } catch (final IllegalArgumentException e) {
            throw new BadRequestException(COLOUR_NAME + " must be #rrggbb");
        }

        final int shift = query.has(SHIFT_NAME) ? query.integer(SHIFT_NAME) : DEFAULT_SHIFT;

        final double amplify = query.has(AMPLIFY_NAME) ? query.number(AMPLIFY_NAME) : DEFAULT_AMPLIFY;
        if (amplify < 0 || amplify > MAX_AMPLIFY) {
            throw new BadRequestException(AMPLIFY_NAME + " must be from 0 to " + MAX_AMPLIFY);
        }

        final int floor = query.has(FLOOR_NAME) ? query.integer(FLOOR_NAME) : DEFAULT_FLOOR;
        if (floor < 0) {
            throw new BadRequestException(FLOOR_NAME + " must be 0 or more");
        }

        return new FractalPalette(
                ColorScheme.fromBase(rgb[0], rgb[1], rgb[2]),
                iterations(query),
                shift,
                amplify,
                floor);
    }

    /**
     * @return the cap on the iteration count, for the pixels, the palette and the PNG, which must all be given the same
     */
    private static int iterations(final Query query) {
        final int iterations = query.has(ITERATIONS_NAME) ? query.integer(ITERATIONS_NAME) : DEFAULT_ITERATIONS;
        if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS_INPUT) {
            throw new BadRequestException(
                    ITERATIONS_NAME + " must be from " + MIN_ITERATIONS + " to " + MAX_ITERATIONS_INPUT);
        }

        return iterations;
    }

    static FractalRenderer renderer(
            final MandelbrotFractalContext context,
            final Query query) {

        final MandelbrotMode mode;
        try {
            mode = MandelbrotMode.fromWireName(query.text(MODE_NAME, DEFAULT_MODE.wireName()));
        } catch (final IllegalArgumentException e) {
            throw new BadRequestException("unknown " + MODE_NAME);
        }

        return switch (mode) {
            case DOUBLE_COMPLEX -> new MandelbrotDoubleComplexFractalRenderer(context, iterations(query));
            case PERTURBATION -> new MandelbrotPerturbationFractalRenderer(context, iterations(query));
            case PRIMITIVE -> new MandelbrotFractalRenderer(context, iterations(query));
        };
    }
}
