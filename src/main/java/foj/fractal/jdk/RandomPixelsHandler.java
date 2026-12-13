package foj.fractal.jdk;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import foj.fractal.engine.OrderedStreamer;
import foj.fractal.engine.RandomPixelColumnRenderer;

import java.io.IOException;
import java.util.concurrent.ExecutorService;

/**
 * {@code GET /randomized/pixels?width=<w>&height=<h>}: the image as {@code w * h * 3} bytes, red, green and blue for each
 * pixel, column by column from the left, each from top to bottom. A pixel's position in the body gives its x and y.
 */
class RandomPixelsHandler implements HttpHandler {

    private final ExecutorService renderPool;

    RandomPixelsHandler(final ExecutorService renderPool) {
        this.renderPool = renderPool;
    }

    @Override
    public void handle(final HttpExchange exchange) throws IOException {
        final Query query = new Query(exchange);
        final int width = query.width();
        final int height = query.height();
        final RandomPixelColumnRenderer renderer = new RandomPixelColumnRenderer(height);

        exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        // The length lets the browser tell a complete image from one cut short.
        exchange.sendResponseHeaders(200, (long) width * height * RandomPixelColumnRenderer.BYTES_PER_PIXEL);
        OrderedStreamer.stream(
                width,
                OrderedStreamer.COLUMN_WINDOW,
                renderPool,
                xpx -> renderer.render(),
                exchange.getResponseBody()::write);
    }
}
