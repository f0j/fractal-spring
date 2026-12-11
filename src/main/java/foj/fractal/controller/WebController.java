package foj.fractal.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.nio.file.Files;
import java.nio.file.Path;

import static foj.fractal.engine.Statics.DEFAULT_AMPLIFY;
import static foj.fractal.engine.Statics.DEFAULT_COLOUR;
import static foj.fractal.engine.Statics.DEFAULT_SHIFT;
import static foj.fractal.engine.Statics.MAX_SHIFT;
import static foj.fractal.engine.Statics.MAX_AMPLIFY;
import static foj.fractal.engine.Statics.MAX_HEIGHT;
import static foj.fractal.engine.Statics.MAX_WIDTH;

@SuppressWarnings({
        "CommentedOutCode",
        "FieldCanBeLocal",
        "FieldMayBeFinal"
})

@Controller
public class WebController {

    private static final Logger LOG = LoggerFactory.getLogger(WebController.class);
    private static final String INLINE_CSS_NAME = "inlineCss";
    private static final String INLINE_JS_NAME =  "inlineJs";

    private static boolean USE_DYNAMIC = true;
    private static String INLINE_CSS = null;
    private static String INLINE_JS = null;
    static {

//        {
//            final StringBuilder sb = new StringBuilder();
//            sb.append("absolute=").append(Path.of("").toAbsolutePath());
//            LOG.info(sb.toString());
//        }

        try {
            INLINE_CSS = Files.readString(Path.of("src/main/resources/static/css/main.css"));
        } catch (final Exception e) {
            LOG.warn(e.getMessage());
        }

        try {
            INLINE_JS = Files.readString(Path.of("src/main/resources/static/js/main.js"));
        } catch (final Exception e) {
            LOG.warn(e.getMessage());
        }
    }

    /**
     * Largest image the server accepts, shown as the limits of the export size inputs.
     */
    private void addSizeLimits(final Model model) {
        model.addAttribute("maxWidth", MAX_WIDTH);
        model.addAttribute("maxHeight", MAX_HEIGHT);
    }

    /**
     * Inline the JS and CSS so that changes to these files are
     * reflected without worrying about client caching or server restarts.
     */
    private void addInline(final Model model) {
        if (USE_DYNAMIC) {
            try {
                model.addAttribute(
                        INLINE_CSS_NAME,
                        Files.readString(Path.of("src/main/resources/static/css/main.css")));

            } catch (final Exception e) {
                LOG.warn(e.getMessage());
            }

            try {
                model.addAttribute(
                        INLINE_JS_NAME,
                        Files.readString(Path.of("src/main/resources/static/js/main.js")));

            } catch (final Exception e) {
                LOG.warn(e.getMessage());
            }
        } else {
            model.addAttribute(INLINE_CSS_NAME, INLINE_CSS);
            model.addAttribute(INLINE_JS_NAME, INLINE_JS);
        }
    }

    @GetMapping("/")
    public String index(final Model model) {
        addInline(model);
        return "index";
    }

    @GetMapping("/randomized")
    public String randomized(final Model model) {
        addInline(model);
        return "randomized";
    }

    @GetMapping("/mandelbrot")
    public String mandelbrot(final Model model) {
        addInline(model);
        addSizeLimits(model);
        model.addAttribute("defaultColour", DEFAULT_COLOUR);
        model.addAttribute("defaultShift", DEFAULT_SHIFT);
        model.addAttribute("maxShift", MAX_SHIFT);
        model.addAttribute("defaultAmplify", DEFAULT_AMPLIFY);
        model.addAttribute("maxAmplify", MAX_AMPLIFY);
        return "mandelbrot";
    }

    @GetMapping("/squared-divided")
    public String squaredDivided(final Model model) {
        addInline(model);
        addSizeLimits(model);
        return "squared-divided";
    }

    @GetMapping("/multiplied-exponent")
    public String multipliedExponent(final Model model) {
        addInline(model);
        addSizeLimits(model);
        return "multiplied-exponent";
    }

    @GetMapping("/julia")
    public String julia(final Model model) {
        addInline(model);
        addSizeLimits(model);
        return "julia";
    }
}
