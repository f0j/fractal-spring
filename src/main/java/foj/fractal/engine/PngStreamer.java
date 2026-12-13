package foj.fractal.engine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * Renders a fractal straight into a PNG, without ever holding the whole image.
 *
 * <p>The image is cut into bands of rows, since a PNG is stored by rows. Each band is rendered and compressed on its own,
 * in parallel, and becomes one IDAT chunk. Together the chunks must hold a single zlib stream: a 2 byte header, the
 * compressed data, and a checksum of all the uncompressed data. So every band but the last ends with a SYNC_FLUSH, which
 * lets the next one follow on, and the header and the checksum have an IDAT chunk each.
 *
 * <p>The PNG is indexed (1 byte per pixel plus a palette), which loses nothing as a {@link ColorScheme} has 256 colours.
 */
public class PngStreamer {

    private static final int BAND_ROWS = 16;
    // Smaller than for columns, since a band is up to 15360 x 16 pixels and an on-screen render waits behind those queued.
    private static final int BAND_WINDOW = 32;

    private static final byte[] SIGNATURE = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n' };
    private static final byte[] ZLIB_HEADER = { 0x78, (byte) 0x9c };

    private final FractalRenderer renderer;
    private final FractalPalette palette;
    private final int width;
    private final int height;

    private record Band(
            byte[] rows, // uncompressed, for the checksum
            byte[] chunk) {
    }

    public PngStreamer(
            final FractalRenderer renderer,
            final FractalPalette palette) {

        this.renderer = renderer;
        this.palette = palette;
        this.width = renderer.getWidth();
        this.height = renderer.getHeight();
    }

    /**
     * How many bands the image has. The PNG has an IDAT chunk for each, after the one with the zlib header.
     */
    public int getBandCount() {
        return (height + BAND_ROWS - 1) / BAND_ROWS;
    }

    /**
     * Flushes after every band, so the client can follow the progress.
     *
     * @throws IOException when the output cannot be written, usually because the client has left
     */
    public void write(
            final ExecutorService pool,
            final OutputStream out) throws IOException {

        out.write(SIGNATURE);
        out.write(chunk("IHDR", ByteBuffer.allocate(13)
                .putInt(width)
                .putInt(height)
                .put((byte) 8) // bits per pixel
                .put((byte) 3) // indexed colour
                .put((byte) 0) // compression: deflate, the only one
                .put((byte) 0) // filter method: the only one
                .put((byte) 0) // not interlaced
                .array()));
        out.write(chunk("PLTE", palette.encodeByIndex()));
        out.write(chunk("IDAT", ZLIB_HEADER));

        final Adler32 checksum = new Adler32();
        OrderedStreamer.stream(getBandCount(), BAND_WINDOW, pool, this::renderBand, band -> {
            checksum.update(band.rows);
            out.write(band.chunk);
            out.flush();
        });

        out.write(chunk("IDAT", ByteBuffer.allocate(4).putInt((int) checksum.getValue()).array()));
        out.write(chunk("IEND", new byte[0]));
    }

    private Band renderBand(final int band) {
        final int firstRow = band * BAND_ROWS;
        final int endRow = Math.min(firstRow + BAND_ROWS, height);

        // Each row starts with its filter type: 0, none.
        final byte[] rows = new byte[(endRow - firstRow) * (1 + width)];
        int i = 0;
        for (int ypx = firstRow; ypx < endRow; ypx++) {
            i++;
            for (int xpx = 0; xpx < width; xpx++) {
                rows[i++] = (byte) palette.index(renderer.renderPixel(xpx, ypx));
            }
        }

        return new Band(rows, chunk("IDAT", deflate(rows, endRow == height)));
    }

    private static byte[] deflate(
            final byte[] rows,
            final boolean last) {

        // true: without the zlib header and checksum, which belong to the whole image.
        final Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        try {
            deflater.setInput(rows);
            if (last) {
                deflater.finish();
            }

            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            final byte[] buffer = new byte[8192];
            int length;
            do {
                length = deflater.deflate(
                        buffer, 0, buffer.length, last ? Deflater.NO_FLUSH : Deflater.SYNC_FLUSH);
                out.write(buffer, 0, length);
            } while (length == buffer.length); // a full buffer may mean there is more
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    /**
     * A PNG chunk: the data's length, the type, the data, and a checksum of the type and data.
     */
    private static byte[] chunk(
            final String type,
            final byte[] data) {

        final byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        final CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        return ByteBuffer.allocate(4 + typeBytes.length + data.length + 4)
                .putInt(data.length)
                .put(typeBytes)
                .put(data)
                .putInt((int) crc.getValue())
                .array();
    }
}
