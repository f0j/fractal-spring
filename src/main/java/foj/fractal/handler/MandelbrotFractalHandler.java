package foj.fractal.handler;

import foj.fractal.engine.MandelbrotFractalContext;
import foj.fractal.engine.MandelbrotFractalMaster;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Sinks;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static foj.fractal.engine.Statics.*;

@SuppressWarnings({
        "StringBufferReplaceableByString",
        "DuplicatedCode"
})

public class MandelbrotFractalHandler extends AbstractStreamHandler {

    private final Logger log = LoggerFactory.getLogger(MandelbrotFractalHandler.class);
    private final ExecutorService executorService = Executors.newFixedThreadPool(THREAD_COUNT); // shutdown on kill

    protected String process(
            final WebSocketSession session,
            final String payload,
            final Sinks.Many<String> sink) {

        final String supret = super.process(session, payload, sink);
        if (supret != null) {
            return supret;
        }

        final String[] split = payload.split(FIELD_DELIM);
        if (split.length < 2) {
            final String sent = encodeMessage("wrong-input");
            {
                final StringBuilder sb = new StringBuilder();
                sb.append("    sent=").append(sent);
                log.info(sb.toString());
            }
            return sent;
        }

        try {
            final MandelbrotFractalContext context = new MandelbrotFractalContext(
                    getWidth(split),
                    getHeight(split),
                    getColour(payload, split));

            checkMoveParams(payload, split, context);
            checkZoomInParams(payload, split, context);
            checkZoomOutParams(payload, split, context);
            checkViewParams(payload, split, context);

            log.info(context.describe());

            final MandelbrotFractalMaster master = new MandelbrotFractalMaster(
                    executorService,
                    context,
                    new SinkPublisher(sink));

            final String sent = encodeState(master);
            {
                final StringBuilder sb = new StringBuilder();
                sb.append("    sent=").append(sent);
                log.info(sb.toString());
            }
            return sent;
        } catch (final Exception e) {
            log.warn("{}:{}", e.getClass().getSimpleName(), e.getMessage());
            final String sent = encodeMessage("error");
            {
                final StringBuilder sb = new StringBuilder();
                sb.append("    sent=").append(sent);
                log.info(sb.toString());
            }
            return sent;
        }
    }

    /**
     * @return the "#rrggbb" following "colour" in the request, or {@link foj.fractal.engine.Statics#DEFAULT_COLOUR}
     */
    private String getColour(
            final String payload,
            final String[] split) {

        if (payload.contains(FIELD_DELIM + COLOUR_NAME + FIELD_DELIM)) {
            for (int i = 0; i < split.length - 1; i++) {
                if (split[i].equals(COLOUR_NAME)) {
                    return split[i + 1];
                }
            }
        }

        return DEFAULT_COLOUR;
    }
}
