package foj.fractal.handler;

import foj.fractal.engine.MandelbrotFractalContext;
import foj.fractal.engine.MandelbrotFractalMaster;
import foj.fractal.engine.MandelbrotMode;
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
    // From fractal.log-iteration-counts in application.properties.
    private final boolean logIterationCounts;

    public MandelbrotFractalHandler(final boolean logIterationCounts) {
        this.logIterationCounts = logIterationCounts;
    }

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
                    getColour(payload, split),
                    getShift(payload, split),
                    getAmplify(payload, split),
                    getMode(payload, split),
                    logIterationCounts);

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

        final String colour = getParam(payload, split, COLOUR_NAME);
        return colour == null ? DEFAULT_COLOUR : colour;
    }

    /**
     * @return the integer following "shift" in the request, or {@link foj.fractal.engine.Statics#DEFAULT_SHIFT}
     * @throws NumberFormatException when it is not an integer
     */
    private int getShift(
            final String payload,
            final String[] split) {

        final String shift = getParam(payload, split, SHIFT_NAME);
        return shift == null ? DEFAULT_SHIFT : Integer.parseInt(shift);
    }

    /**
     * @return the number following "amplify" in the request, or {@link foj.fractal.engine.Statics#DEFAULT_AMPLIFY}
     * @throws NumberFormatException when it is not a number
     */
    private double getAmplify(
            final String payload,
            final String[] split) {

        final String amplify = getParam(payload, split, AMPLIFY_NAME);
        return amplify == null ? DEFAULT_AMPLIFY : Double.parseDouble(amplify);
    }

    /**
     * @return the mode following "mode" in the request, or {@link foj.fractal.engine.Statics#DEFAULT_MODE}
     * @throws IllegalArgumentException when no mode has that name
     */
    private MandelbrotMode getMode(
            final String payload,
            final String[] split) {

        final String mode = getParam(payload, split, MODE_NAME);
        return mode == null ? DEFAULT_MODE : MandelbrotMode.fromWireName(mode);
    }

    /**
     * @return the field following the given name in the request, or null when the name is absent
     */
    private String getParam(
            final String payload,
            final String[] split,
            final String name) {

        if (payload.contains(FIELD_DELIM + name + FIELD_DELIM)) {
            for (int i = 0; i < split.length - 1; i++) {
                if (split[i].equals(name)) {
                    return split[i + 1];
                }
            }
        }

        return null;
    }
}
