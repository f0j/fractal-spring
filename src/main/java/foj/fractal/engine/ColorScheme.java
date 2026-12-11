package foj.fractal.engine;

import java.util.Arrays;

@SuppressWarnings({
        "FieldCanBeLocal",
        "unused",
        "NonStrictComparisonCanBeEquality"
})

public class ColorScheme {

    public final static int MAX_COLOR = 255;

    public final static ColorScheme SIMPLE_MONOCHROME =  new ColorScheme(0);
    public final static ColorScheme SIMPLE_HALF_LIGHTER_MONOCHROME =  new ColorScheme(1);
    public final static ColorScheme MIDDLE_64_MONOCHROME = new ColorScheme(2);
    public final static ColorScheme LESS_32_GREEN_64_MIN = new ColorScheme(3);
    public final static ColorScheme LESS48RED_LESS16GREEN_64MIN_248MAX = new ColorScheme(4);

    private final int[] red = new int[MAX_COLOR + 1];
    private final int[] green = new int[MAX_COLOR + 1];
    private final int[] blue = new int[MAX_COLOR + 1];

    /**
     * @param ix Expects int between >= 0 and < {@link #MAX_COLOR}
     * @return int corresponding exactly to underlying color
     * @throws ArrayIndexOutOfBoundsException when parameter not valid
     */
    public int red(final int ix) throws ArrayIndexOutOfBoundsException {
        return red[ix];
    }

    /**
     * @param ix Expects int between >= 0 and < {@link #MAX_COLOR}
     * @return int corresponding exactly to underlying color
     * @throws ArrayIndexOutOfBoundsException when parameter not valid
     */
    public int green(final int ix) throws ArrayIndexOutOfBoundsException {
        return green[ix];
    }

    /**
     * @param ix Expects int between >= 0 and < {@link #MAX_COLOR}
     * @return int corresponding exactly to underlying color
     * @throws ArrayIndexOutOfBoundsException when parameter not valid
     */
    public int blue(final int ix) throws ArrayIndexOutOfBoundsException {
        return blue[ix];
    }

    /**
     * @param frac Expects fraction between >= 0 and <= 1
     * @return int between 0 and {@link #MAX_COLOR}
     * @throws ArrayIndexOutOfBoundsException when parameter not valid
     */
    public int red(final double frac) throws ArrayIndexOutOfBoundsException{
        return red[(int) (MAX_COLOR * frac)];
    }

    /**
     * @param frac Expects fraction between >= 0 and <= 1
     * @return int between 0 and {@link #MAX_COLOR}
     * @throws ArrayIndexOutOfBoundsException when parameter not valid
     */
    public int green(final double frac) throws ArrayIndexOutOfBoundsException{
        return green[(int) (MAX_COLOR * frac)];
    }

    /**
     * @param frac Expects fraction between >= 0 and <= 1
     * @return int between 0 and {@link #MAX_COLOR}
     * @throws ArrayIndexOutOfBoundsException when parameter not valid
     */
    public int blue(final double frac) throws ArrayIndexOutOfBoundsException{
        return blue[(int) (MAX_COLOR * frac)];
    }

    // Palette indexes at or below this get the base colour, i.e. points that escaped quickly.
    private static final int BASE_MAX_INDEX = 64;
    // Palette indexes at or above this get the inside colour, i.e. points that escaped late or never.
    private static final int INSIDE_MIN_INDEX = MAX_COLOR - 8;
    // How much lighter the inside colour is than the base colour, per channel.
    private static final int LIGHTER = INSIDE_MIN_INDEX - BASE_MAX_INDEX;

    /**
     * Palette derived from one base colour: the base up to index {@value #BASE_MAX_INDEX},
     * a much lighter shade of it (each channel + {@value #LIGHTER}, capped at {@link #MAX_COLOR})
     * from {@value #INSIDE_MIN_INDEX}, and a linear blend in between.
     * A base of (16, 48, 64) gives exactly {@link #LESS48RED_LESS16GREEN_64MIN_248MAX}.
     */
    public static ColorScheme fromBase(
            final int baseRed,
            final int baseGreen,
            final int baseBlue) {

        final ColorScheme scheme = new ColorScheme();
        fillFromBase(scheme.red, baseRed);
        fillFromBase(scheme.green, baseGreen);
        fillFromBase(scheme.blue, baseBlue);
        return scheme;
    }

    private static void fillFromBase(
            final int[] channel,
            final int base) {

        final int inside = Math.min(base + LIGHTER, MAX_COLOR);
        for (int i = 0; i < channel.length; i++) {
            if (i <= BASE_MAX_INDEX) {
                channel[i] = base;
            } else if (i >= INSIDE_MIN_INDEX) {
                channel[i] = inside;
            } else {
                channel[i] = base + (inside - base) * (i - BASE_MAX_INDEX) / LIGHTER;
            }
        }
    }

    private ColorScheme() {
        Arrays.fill(red, 0);
        Arrays.fill(green, 0);
        Arrays.fill(blue, 0);
    }

    private ColorScheme(final int type) {
        switch (type) {
            case 0: {
                for (int i = 0; i < red.length; i++) {
                    red[i] = i;
                    green[i] = i;
                    blue[i] = i;
                }
                break;
            }
            case 1: {
                for (int i = 0; i < red.length; i++) {
                    red[i] = i / 2;
                    green[i] = i / 2;
                    blue[i] = i / 2;
                }
                break;
            }
            case 2: {
                final int min = 64;
                final int max = MAX_COLOR - min;
                for (int i = 0; i < red.length; i++) {
                    if (i <= min) {
                        red[i] = min;
                        green[i] = min;
                        blue[i] = min;
                    } else if (i >= max) {
                        red[i] = max;
                        green[i] = max;
                        blue[i] = max;
                    } else {
                        red[i] = i;
                        green[i] = i;
                        blue[i] = i;
                    }
                }
                break;
            }
            case 3: {
                final int min = 64;
                final int max = MAX_COLOR;
                final int lessGreen = 32;
                for (int i = 0; i < red.length; i++) {
                    if (i <= min) {
                        red[i] = min;
                        green[i] = min - lessGreen;
                        blue[i] = min;
                    } else if (i >= max) {
                        red[i] = max;
                        green[i] = max - lessGreen;
                        blue[i] = max;
                    } else {
                        red[i] = i;
                        green[i] = i - lessGreen;
                        blue[i] = i;
                    }
                }
            } break;
            case 4: {
                final int min = 64;
                final int max = MAX_COLOR - 8;
                final int lessRed = 48;
                final int lessGreen = 16;
                for (int i = 0; i < red.length; i++) {
                    if (i <= min) {
                        red[i] = min - lessRed;
                        green[i] = min - lessGreen;
                        blue[i] = min;
                    } else if (i >= max) {
                        red[i] = max - lessRed;
                        green[i] = max - lessGreen;
                        blue[i] = max;
                    } else {
                        red[i] = i - lessRed;
                        green[i] = i - lessGreen;
                        blue[i] = i;
                    }
                }
            } break;
            default: {
            }
        }
    }
}
