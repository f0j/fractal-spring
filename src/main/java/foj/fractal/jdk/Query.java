package foj.fractal.jdk;

import com.sun.net.httpserver.HttpExchange;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static foj.fractal.engine.Statics.MAX_HEIGHT;
import static foj.fractal.engine.Statics.MAX_WIDTH;

/**
 * A request's query parameters. Asking for one that is missing or malformed throws a {@link BadRequestException}.
 */
class Query {

    private final Map<String, String> params = new HashMap<>();

    Query(final HttpExchange exchange) {
        final String query = exchange.getRequestURI().getRawQuery();
        if (query == null) {
            return;
        }

        for (final String param : query.split("&")) {
            final String[] pair = param.split("=", 2);
            params.put(decode(pair[0]), pair.length == 2 ? decode(pair[1]) : "");
        }
    }

    private static String decode(final String text) {
        return URLDecoder.decode(text, StandardCharsets.UTF_8);
    }

    boolean has(final String name) {
        return params.containsKey(name);
    }

    String text(
            final String name,
            final String defaultValue) {

        return params.getOrDefault(name, defaultValue);
    }

    int width() {
        return size("width", MAX_WIDTH);
    }

    int height() {
        return size("height", MAX_HEIGHT);
    }

    private int size(
            final String name,
            final int max) {

        final int size = integer(name);
        if (size < 1 || size > max) {
            throw new BadRequestException(name + " must be from 1 to " + max);
        }

        return size;
    }

    int integer(final String name) {
        try {
            return Integer.parseInt(text(name, ""));
        } catch (final NumberFormatException e) {
            throw new BadRequestException(name + " must be a whole number");
        }
    }

    double number(final String name) {
        try {
            final double number = Double.parseDouble(text(name, ""));
            if (Double.isFinite(number)) {
                return number;
            }
        } catch (final NumberFormatException e) {
            // Refused below, like NaN and infinity.
        }

        throw new BadRequestException(name + " must be a number");
    }
}
