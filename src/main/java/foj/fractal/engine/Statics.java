package foj.fractal.engine;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.NumberFormat;
import java.util.Arrays;
import java.util.HexFormat;

@SuppressWarnings({
        "CommentedOutCode",
        "UnnecessaryLocalVariable"
})

public class Statics {

    public final static int THREAD_COUNT = Math.max(Runtime.getRuntime().availableProcessors() - 2, 1);
    public final static String FIELD_DELIM = ",";
    public final static String STATE_NAME = "state";
    public final static int MAX_WIDTH = 15360;
    public final static int MAX_HEIGHT = 15360;
    public final static String COLOUR_NAME = "colour";
    public final static String DEFAULT_COLOUR = "#1d526d";
    public final static String SHIFT_NAME = "shift";
    public final static int DEFAULT_SHIFT = 0;
    // A shift can move any iteration count from one end of the palette to the other, in either direction.
    public final static int MAX_SHIFT = MandelbrotFractalWorker.MAX_ITERATIONS_INT;
    public final static String AMPLIFY_NAME = "amplify";
    public final static double DEFAULT_AMPLIFY = 1.0;
    // An amplify of MAX_AMPLIFY moves any shifted iteration count of 1 or more to the top of the palette.
    public final static double MAX_AMPLIFY = MandelbrotFractalWorker.MAX_ITERATIONS_INT;
    public final static String MODE_NAME = "mode";
    public final static MandelbrotMode DEFAULT_MODE = MandelbrotMode.DOUBLE_COMPLEX;

    // "rrggbb"
    public final static int ENCODED_COLOUR_LENGTH = 6;

    private final static HexFormat HEX = HexFormat.of();

    /**
     * Appends a pixel as "x,y,rrggbb," to the column being built, without allocating per pixel.
     * The client decodes it in readPixels (main.js), which expects lowercase hex.
     */
    public static void encodePixel(
            final StringBuilder sb,
            final int xpx,
            final int ypx,
            final int red,
            final int green,
            final int blue) {

        sb.append(xpx).append(FIELD_DELIM);
        sb.append(ypx).append(FIELD_DELIM);
        HEX.toHexDigits(sb, (byte) red);
        HEX.toHexDigits(sb, (byte) green);
        HEX.toHexDigits(sb, (byte) blue);
        sb.append(FIELD_DELIM);
    }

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

    public static String encodeMessage(final String message) {
        return FIELD_DELIM + message;
    }

    public static String describeMem() {
        final StringBuilder sb = new StringBuilder();
        final long freeMem = Runtime.getRuntime().freeMemory();
        final long totalMem = Runtime.getRuntime().totalMemory();

        sb.append("memory=").append(
                NumberFormat.getNumberInstance().format(totalMem - freeMem));

        sb.append("/").append(
                NumberFormat.getInstance().format(Runtime.getRuntime().freeMemory()));

//            sb.append(", totalMem=").append(
//                    NumberFormat.getInstance().format(Runtime.getRuntime().totalMemory()));

//            sb.append(", maxmem=").append(
//                    NumberFormat.getInstance().format(Runtime.getRuntime().maxMemory()));

        return sb.toString();
    }
}
