package foj.fractal.jdk;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import foj.fractal.engine.AbstractFractalContext;
import foj.fractal.engine.ColorScheme;
import foj.fractal.engine.FractalPalette;
import foj.fractal.engine.FractalRenderer;
import foj.fractal.engine.JuliaFractalContext;
import foj.fractal.engine.JuliaFractalRenderer;
import foj.fractal.engine.MandelbrotFractalContext;
import foj.fractal.engine.MultipliedExponentFractalContext;
import foj.fractal.engine.MultipliedExponentFractalRenderer;
import foj.fractal.engine.SquaredDividedFractalContext;
import foj.fractal.engine.SquaredDividedFractalRenderer;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiFunction;
import java.util.function.Function;

import static foj.fractal.engine.Statics.DEFAULT_AMPLIFY;
import static foj.fractal.engine.Statics.DEFAULT_COLOUR;
import static foj.fractal.engine.Statics.DEFAULT_FLOOR;
import static foj.fractal.engine.Statics.DEFAULT_ITERATIONS;
import static foj.fractal.engine.Statics.DEFAULT_SHIFT;
import static foj.fractal.engine.Statics.MAX_ITERATIONS_INPUT;
import static foj.fractal.engine.Statics.MIN_ITERATIONS;
import static foj.fractal.engine.Statics.MAX_AMPLIFY;
import static foj.fractal.engine.Statics.MAX_HEIGHT;
import static foj.fractal.engine.Statics.MAX_WIDTH;
import static foj.fractal.engine.Statics.THREAD_COUNT;

/**
 * Serves fractals over plain HTTP with the JDK's own server. The whole application uses nothing but the JDK.
 *
 * <p>Each request has its own virtual thread, which mostly waits: for columns to be rendered, or for the client to read.
 * Rendering keeps a CPU busy, so it happens on a fixed pool of platform threads instead.
 */
public class JdkServer {

    public static final String PORT_PROPERTY = "fractal.port";
    public static final int DEFAULT_PORT = 8080;

    private static final String HTML = "text/html; charset=utf-8";

    private static final Logger LOG = System.getLogger(JdkServer.class.getName());

    private final HttpServer server;
    private final ExecutorService requestThreads = Executors.newVirtualThreadPerTaskExecutor();
    private final ExecutorService renderPool = Executors.newFixedThreadPool(THREAD_COUNT);

    /**
     * Takes the port, on this machine only, but answers nothing until {@link #start()}.
     *
     * @throws IOException when the port is not available
     */
    public JdkServer(final int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        // Without this, one render would block every other request.
        server.setExecutor(requestThreads);

        route("/", new ResourceHandler("index.html", HTML));
        route("/main.css", new ResourceHandler("main.css", "text/css; charset=utf-8"));
        route("/main.js", new ResourceHandler("main.js", "text/javascript; charset=utf-8"));
        route("/randomized", new ResourceHandler("randomized.html", HTML));
        route("/randomized/pixels", new RandomPixelsHandler(renderPool));

        mandelbrot();
        fractal("julia", "Julia",
                JuliaFractalContext::new, JuliaFractalRenderer::new);
        fractal("squared-divided", "Squared Divided",
                SquaredDividedFractalContext::new, SquaredDividedFractalRenderer::new);
        fractal("multiplied-exponent", "Multiplied Exponent",
                MultipliedExponentFractalContext::new, MultipliedExponentFractalRenderer::new);
    }

    private void mandelbrot() {
        route("/mandelbrot", new ResourceHandler("mandelbrot.html", HTML, Map.ofEntries(
                Map.entry("maxWidth", String.valueOf(MAX_WIDTH)),
                Map.entry("maxHeight", String.valueOf(MAX_HEIGHT)),
                Map.entry("defaultColour", DEFAULT_COLOUR),
                Map.entry("defaultFloor", String.valueOf(DEFAULT_FLOOR)),
                Map.entry("defaultIterations", String.valueOf(DEFAULT_ITERATIONS)),
                Map.entry("minIterations", String.valueOf(MIN_ITERATIONS)),
                Map.entry("maxIterations", String.valueOf(MAX_ITERATIONS_INPUT)),
                Map.entry("defaultShift", String.valueOf(DEFAULT_SHIFT)),
                Map.entry("defaultAmplify", String.valueOf(DEFAULT_AMPLIFY)),
                Map.entry("maxAmplify", String.valueOf(MAX_AMPLIFY)))));
        endpoints("mandelbrot", new FractalEndpoints<>(
                renderPool,
                MandelbrotParams::palette,
                MandelbrotFractalContext::new,
                MandelbrotParams::renderer));
    }

    /**
     * Adds a fractal's page and everything the page asks for. These fractals share one page and one set of colours.
     */
    private <C extends AbstractFractalContext> void fractal(
            final String name,
            final String title,
            final BiFunction<Integer, Integer, C> contexts,
            final Function<C, FractalRenderer> renderers) {

        route("/" + name, new ResourceHandler("fractal.html", HTML, Map.of(
                "name", name,
                "title", title,
                "maxWidth", String.valueOf(MAX_WIDTH),
                "maxHeight", String.valueOf(MAX_HEIGHT))));

        final FractalPalette palette =
                new FractalPalette(ColorScheme.LESS_32_GREEN_64_MIN, FractalRenderer.MAX_ITERATIONS);
        endpoints(name, new FractalEndpoints<>(
                renderPool,
                query -> palette,
                contexts,
                (context, query) -> renderers.apply(context)));
    }

    private void endpoints(
            final String name,
            final FractalEndpoints<?> endpoints) {

        route("/" + name + "/pixels", endpoints::pixels);
        route("/" + name + "/palette", endpoints::palette);
        route("/" + name + "/image.png", endpoints::image);
    }

    public static void main(final String[] args) throws IOException {
        new JdkServer(Integer.getInteger(PORT_PROPERTY, DEFAULT_PORT)).start();
    }

    public void start() {
        server.start();
        LOG.log(Level.INFO, "Started on http://localhost:" + server.getAddress().getPort());
    }

    /**
     * Answers GET on exactly this path. The JDK matches by prefix, so "/" also receives every path nothing else matches.
     */
    private void route(
            final String path,
            final HttpHandler handler) {

        server.createContext(path, exchange -> {
            if (!exchange.getRequestURI().getPath().equals(path)) {
                sendText(exchange, 404, "not found");
            } else if (!exchange.getRequestMethod().equals("GET")) {
                exchange.getResponseHeaders().set("Allow", "GET");
                sendText(exchange, 405, "only GET is supported");
            } else {
                handle(exchange, handler);
            }

            // Not in a finally block: closing ends the response normally, so one that failed halfway would look complete
            // when its length is not known in advance. When this throws instead, the JDK drops the connection.
            exchange.close();
        });
    }

    private static void handle(
            final HttpExchange exchange,
            final HttpHandler handler) throws IOException {

        final String uri = exchange.getRequestURI().toString();
        try {
            handler.handle(exchange);
        } catch (final BadRequestException e) {
            LOG.log(Level.INFO, "refused " + uri + ": " + e.getMessage());
            sendText(exchange, 400, e.getMessage());
        } catch (final IOException | RuntimeException e) {
            final boolean started = exchange.getResponseCode() != -1;
            if (started && e instanceof IOException) {
                // Normal: the browser starts a new render by abandoning the one in progress.
                LOG.log(Level.INFO, "client left " + uri);
            } else {
                LOG.log(Level.ERROR, "failed " + uri, e);
            }

            if (started) {
                throw e;
            }

            sendText(exchange, 500, "error");
        }
    }

    static void send(
            final HttpExchange exchange,
            final int status,
            final String contentType,
            final byte[] body) throws IOException {

        exchange.getResponseHeaders().set("Content-Type", contentType);
        // 0 would mean "length unknown" to the JDK, and -1 means "no body".
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static void sendText(
            final HttpExchange exchange,
            final int status,
            final String text) throws IOException {

        send(exchange, status, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
    }
}
