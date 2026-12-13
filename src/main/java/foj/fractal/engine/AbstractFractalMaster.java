package foj.fractal.engine;

import java.util.concurrent.ExecutorService;

import static foj.fractal.engine.Statics.FIELD_DELIM;
import static foj.fractal.engine.Statics.STATE_NAME;
import static foj.fractal.engine.Statics.shortSha256;

public abstract class AbstractFractalMaster {

    abstract AbstractFractalContext getContext();

    abstract AbstractFractalWorker getWorker(
            final int xpx,
            final WorkPublisher publisher);

    public void sliceWorkHorizontally(
            final ExecutorService executorService,
            final WorkPublisher publisher) {

        final AbstractFractalContext context = getContext();

        // One worker per pixel column, 1 px wide: worker x renders x/0, x/1, ..., x/(height - 1). A worker needs only
        // its x. They are queued from left to right, so the image fills in from left to right on the client.
        for (int x = 0; x < context.width; x++) {
            executorService.execute(getWorker(x, publisher)::work);
        }
    }

    /**
     * The viewport this master renders, as logged next to {@link #getViewId()}.
     */
    public String describeView() {
        final AbstractFractalContext context = getContext();
        return "minRe=" + context.origRe +
                ", minIm=" + context.origIm +
                ", zoom=" + context.zoom + "x";
    }

    /**
     * Short hash of {@link #describeView()}; names the downloaded image and keys the server log entry.
     */
    public String getViewId() {
        return shortSha256(describeView());
    }

    public String getEncodedState() {
        final AbstractFractalContext context = getContext();

        final DoubleComplex max = AbstractFractalWorker.translateDouble(
                context.width,
                context.height,
                context.width,
                context.height,
                context.range,
                context.zoom,
                context.origRe,
                context.origIm);

        return STATE_NAME + FIELD_DELIM +
                context.origRe + FIELD_DELIM +
                context.origIm + FIELD_DELIM +
                max.re + FIELD_DELIM +
                max.im + FIELD_DELIM +
                context.zoom + FIELD_DELIM +
                getViewId() + FIELD_DELIM;
    }
}
