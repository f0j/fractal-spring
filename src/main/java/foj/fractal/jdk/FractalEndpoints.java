package foj.fractal.jdk;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import foj.fractal.engine.AbstractFractalContext;
import foj.fractal.engine.FractalPalette;
import foj.fractal.engine.FractalRenderer;
import foj.fractal.engine.OrderedStreamer;
import foj.fractal.engine.PngStreamer;

import java.io.IOException;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.concurrent.ExecutorService;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * What one fractal answers, besides its page: its pixels, its palette and its PNG.
 *
 * <p>The pixels and the PNG take the same query: {@code width}, {@code height} and which view to render. Without an
 * {@code action}, that is the starting view. Otherwise {@code re}, {@code im} and {@code zoom} give a view, as received in
 * the headers of an earlier response, and the action says what to do with it:
 * <ul>
 *   <li>{@code view}: render it as it is
 *   <li>{@code move}: move it by {@code shiftX} and {@code shiftY} pixels first
 *   <li>{@code two-zoom-in}, {@code two-zoom-out}: zoom first
 * </ul>
 * A fractal can take more parameters (see {@link MandelbrotParams}). The response's {@code View-*} headers hold the view rendered.
 */
class FractalEndpoints<C extends AbstractFractalContext> {

    private static final Logger LOG = System.getLogger(FractalEndpoints.class.getName());

    private final ExecutorService renderPool;
    private final Function<Query, FractalPalette> palettes;
    // From a width and height to the starting view.
    private final BiFunction<Integer, Integer, C> contexts;
    private final BiFunction<C, Query, FractalRenderer> renderers;

    FractalEndpoints(
            final ExecutorService renderPool,
            final Function<Query, FractalPalette> palettes,
            final BiFunction<Integer, Integer, C> contexts,
            final BiFunction<C, Query, FractalRenderer> renderers) {

        this.renderPool = renderPool;
        this.palettes = palettes;
        this.contexts = contexts;
        this.renderers = renderers;
    }

    /**
     * The iteration counts as {@code width * height} unsigned 16 bit numbers, low byte first, column by column from the
     * left, each from top to bottom. A count's position in the body gives its x and y.
     */
    void pixels(final HttpExchange exchange) throws IOException {
        final FractalRenderer renderer = renderer(exchange, new Query(exchange));

        exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
        // The length lets the browser tell a complete image from one cut short.
        exchange.sendResponseHeaders(
                200,
                (long) renderer.getWidth() * renderer.getHeight() * FractalRenderer.BYTES_PER_COUNT);
        OrderedStreamer.stream(
                renderer.getWidth(),
                OrderedStreamer.COLUMN_WINDOW,
                renderPool,
                renderer::renderColumn,
                exchange.getResponseBody()::write);
    }

    /**
     * The colour of each iteration count from 0 up, 4 bytes each: red, green, blue, alpha.
     */
    void palette(final HttpExchange exchange) throws IOException {
        final FractalPalette palette = palettes.apply(new Query(exchange));

        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        JdkServer.send(exchange, 200, "application/octet-stream", palette.encodeByIterations());
    }

    /**
     * The same image as a PNG. The {@code Image-Bands} header says how many parts it comes in (see {@link PngStreamer}).
     */
    void image(final HttpExchange exchange) throws IOException {
        final Query query = new Query(exchange);
        final PngStreamer png = new PngStreamer(renderer(exchange, query), palettes.apply(query));

        exchange.getResponseHeaders().set("Content-Type", "image/png");
        exchange.getResponseHeaders().set("Image-Bands", String.valueOf(png.getBandCount()));
        exchange.sendResponseHeaders(200, 0); // 0: the length is not known yet
        png.write(renderPool, exchange.getResponseBody());
    }

    /**
     * Reads the query, and sets the headers that describe the view.
     */
    private FractalRenderer renderer(
            final HttpExchange exchange,
            final Query query) {

        final C context = contexts.apply(query.width(), query.height());
        applyAction(query, context);

        final FractalRenderer renderer = renderers.apply(context, query);
        final FractalRenderer.View view = renderer.getView();
        // So a downloaded image, named after the id, can be traced back to its coordinates.
        LOG.log(Level.INFO, exchange.getRequestURI() + " viewID=" + view.id() + " @ " + view.description());

        final Headers headers = exchange.getResponseHeaders();
        headers.set("Cache-Control", "no-store");
        headers.set("View-Min-Re", view.minRe());
        headers.set("View-Min-Im", view.minIm());
        headers.set("View-Max-Re", view.maxRe());
        headers.set("View-Max-Im", view.maxIm());
        headers.set("View-Zoom", view.zoom());
        headers.set("View-Id", view.id());
        return renderer;
    }

    private static void applyAction(
            final Query query,
            final AbstractFractalContext context) {

        final String action = query.text("action", "");
        if (action.isEmpty()) {
            return;
        }

        final double re = query.number("re");
        final double im = query.number("im");
        final double zoom = query.number("zoom");
        switch (action) {
            case "view" -> context.addView(re, im, zoom);
            case "move" -> context.addMoveParams(query.integer("shiftX"), query.integer("shiftY"), re, im, zoom);
            case "two-zoom-in" -> context.addZoomIn(re, im, zoom);
            case "two-zoom-out" -> context.addZoomOut(re, im, zoom);
            default -> throw new BadRequestException("unknown action");
        }
    }
}
