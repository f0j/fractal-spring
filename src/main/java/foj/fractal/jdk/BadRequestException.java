package foj.fractal.jdk;

/**
 * The request cannot be served as sent. {@link JdkServer} answers 400 with the message as the body.
 */
class BadRequestException extends RuntimeException {

    BadRequestException(final String message) {
        super(message);
    }
}
