package foj.fractal.engine;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

public class Statics {

    public final static int THREAD_COUNT = Math.max(Runtime.getRuntime().availableProcessors() - 2, 1);
    public final static int MAX_WIDTH = 15360;
    public final static int MAX_HEIGHT = 15360;
    public final static String COLOUR_NAME = "colour";
    public final static String DEFAULT_COLOUR = "#1d526d";
    public final static String SHIFT_NAME = "shift";
    public final static int DEFAULT_SHIFT = 0;
    public final static String ITERATIONS_NAME = "iterations";
    public final static int DEFAULT_ITERATIONS = FractalRenderer.MAX_ITERATIONS;
    public final static int MIN_ITERATIONS = 1;
    // The most the format can hold: counts are unsigned 16 bit, and 65535 means "not rendered" in main.js.
    public final static int MAX_ITERATIONS_INPUT = 65534;
    public final static String FLOOR_NAME = "floor";
    public final static int DEFAULT_FLOOR = 0;
    public final static String AMPLIFY_NAME = "amplify";
    public final static double DEFAULT_AMPLIFY = 1.0;
    // An amplify of MAX_AMPLIFY moves any shifted iteration count of 1 or more to the top of the palette.
    public final static double MAX_AMPLIFY = FractalRenderer.MAX_ITERATIONS;
    public final static String MODE_NAME = "mode";
    public final static MandelbrotMode DEFAULT_MODE = MandelbrotMode.PRIMITIVE;

    /**
     * First 8 bytes of the SHA-256 of the text, as 16 lowercase hex characters.
     */
    public static String shortSha256(final String text) {
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(Arrays.copyOf(digest, 8));
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JVM", e);
        }
    }

    /**
     * Decodes "#rrggbb", the format of the browser's colour picker.
     *
     * @return {red, green, blue}, each from 0 to {@link ColorScheme#MAX_COLOR}
     * @throws IllegalArgumentException when the colour is not in that format
     */
    public static int[] decodeColour(final String colour) {
        if (colour == null || !colour.matches("#[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException("bad colour: " + colour);
        }

        final int rgb = Integer.parseInt(colour.substring(1), 16);
        return new int[] { (rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff };
    }
}
