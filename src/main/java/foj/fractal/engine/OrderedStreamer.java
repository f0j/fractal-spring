package foj.fractal.engine;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

/**
 * Renders the parts of an image (columns, or bands of rows) in parallel and writes them in order.
 */
public class OrderedStreamer {

    // Columns rendered, or waiting to be, ahead of the one being written. Enough to keep every thread busy, and the
    // most a slow client can make the server hold: 256 columns of 15360 RGB pixels are about 12 MB.
    public static final int COLUMN_WINDOW = 256;

    private OrderedStreamer() {
    }

    public interface PartWriter<T> {

        void write(final T part) throws IOException;

    }

    /**
     * Returns once every part is written. The calling thread only waits and writes; the pool renders.
     *
     * <p>A part is submitted only when there is room in the window, and room is made only by writing. So a slow client
     * slows the rendering down, and a client that leaves ends it: the next write throws, and no more is submitted.
     *
     * @param count how many parts there are
     * @param window the most parts to have rendered, or waiting to be, ahead of the one being written
     * @param renderer renders the part with the given number, from 0; called from many threads at once
     * @param writer writes a part; called on this thread only, in order
     * @throws IOException when a part cannot be written, usually because the client has left
     */
    public static <T> void stream(
            final int count,
            final int window,
            final ExecutorService pool,
            final IntFunction<T> renderer,
            final PartWriter<T> writer) throws IOException {

        final Deque<Future<T>> pending = new ArrayDeque<>(window);
        try {
            for (int i = 0; i < count; i++) {
                if (pending.size() == window) {
                    writer.write(pending.remove().get());
                }

                final int part = i;
                pending.add(pool.submit(() -> renderer.apply(part)));
            }

            while (!pending.isEmpty()) {
                writer.write(pending.remove().get());
            }
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("interrupted while rendering");
        } catch (final ExecutionException e) {
            throw new IllegalStateException("part of the image failed to render", e.getCause());
        } finally {
            // Empty unless something was thrown. Parts still waiting in the pool then never start.
            pending.forEach(part -> part.cancel(false));
        }
    }
}
