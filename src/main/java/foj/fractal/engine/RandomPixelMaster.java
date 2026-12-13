package foj.fractal.engine;

import java.util.concurrent.ExecutorService;

@SuppressWarnings({
        "CommentedOutCode"
})

public class RandomPixelMaster {

    public RandomPixelMaster(
            final int maxx,
            final int maxy,
            final ExecutorService executorService,
            final WorkPublisher publisher) {

        // One worker per pixel column, 1 px wide, queued from left to right; a worker needs only its x.
        for (int x = 0; x < maxx; x++) {
            executorService.execute(new RandomPixelWorker(x, maxy, publisher)::work);
        }

//        {
//            final StringBuilder sb = new StringBuilder();
//            sb.append("maxx=").append(maxx).append(COMMENT_DELIM);
//            sb.append("maxy=").append(maxy).append(COMMENT_DELIM);
//            sb.append("workers=").append(workers.size()).append(COMMENT_DELIM);
//            log.info(sb.toString());
//        }
    }
}
