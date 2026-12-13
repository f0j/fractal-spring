package foj.fractal.engine;

import java.awt.*;
import java.util.Random;

import static foj.fractal.engine.Statics.encodePixel;

@SuppressWarnings({
        "CommentedOutCode"
})

public class RandomPixelWorker {

    // The column this worker renders, from top to bottom.
    private final int xpx;
    private final int height;
    private final WorkPublisher publisher;
    private final Random rand = new Random();

    public RandomPixelWorker(
            final int xpx,
            final int height,
            final WorkPublisher publisher) {

        this.xpx = xpx;
        this.height = height;
        this.publisher = publisher;
    }

    public void work() {
        final int size = height;
        final StringBuilder builder = new StringBuilder(4 * 4 * 4 * 3 * 3 * 3 * size);
        for (int ypx = 0; ypx < size; ypx++) {
            final ColorScheme colorScheme = ColorScheme.MIDDLE_64_MONOCHROME;
            final int red =  colorScheme.red(rand.nextInt(ColorScheme.MAX_COLOR));
            final int green = colorScheme.green(rand.nextInt(ColorScheme.MAX_COLOR));
            final int blue = colorScheme.blue(rand.nextInt(ColorScheme.MAX_COLOR));

            encodePixel(builder, xpx, ypx, red, green, blue);

//            {
//                final StringBuilder sb = new StringBuilder();
//                sb.append("work=").append(result);
//                log.info(sb.toString());
//            }

        }

        publisher.publish(builder.toString());
    }
}
