package foj.fractal.jdk;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Serves one fixed file from {@code src/main/resources/jdk}.
 *
 * <p>Run from the repo root, the file is read from the sources on every request, so an edit shows up on refresh. Anywhere
 * else, it comes from the classpath. Either way, each {@code ${name}} in it is replaced by the value given for that name.
 */
class ResourceHandler implements HttpHandler {

    private final String name;
    private final String contentType;
    private final Map<String, String> values;

    ResourceHandler(
            final String name,
            final String contentType) {

        this(name, contentType, Map.of());
    }

    ResourceHandler(
            final String name,
            final String contentType,
            final Map<String, String> values) {

        this.name = name;
        this.contentType = contentType;
        this.values = values;
    }

    @Override
    public void handle(final HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");

        String text = new String(read(), StandardCharsets.UTF_8);
        for (final Map.Entry<String, String> value : values.entrySet()) {
            text = text.replace("${" + value.getKey() + "}", value.getValue());
        }

        JdkServer.send(exchange, 200, contentType, text.getBytes(StandardCharsets.UTF_8));
    }

    private byte[] read() throws IOException {
        final Path source = Path.of("src/main/resources/jdk", name);
        if (Files.isRegularFile(source)) {
            return Files.readAllBytes(source);
        }

        try (InputStream in = ResourceHandler.class.getResourceAsStream("/jdk/" + name)) {
            if (in == null) {
                throw new FileNotFoundException("/jdk/" + name);
            }

            return in.readAllBytes();
        }
    }
}
