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
    public final static int MAX_WIDTH = 7680;
    public final static int MAX_HEIGHT = 4320;

    public static String encodePixel(
            final int xpx,
            final int ypx,
            final int red,
            final int green,
            final int blue) {

        final String ret = xpx + FIELD_DELIM +
                ypx + FIELD_DELIM +
                red + FIELD_DELIM +
                green + FIELD_DELIM +
                blue + FIELD_DELIM;

        return ret;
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
