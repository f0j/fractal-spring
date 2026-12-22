# Moving the view's origin to `BigDecimal`: what breaks, and how to do it

2026-12-22. Follows "Step 2: the view's coordinates as `BigDecimal`" in `2026-12-13_1646-precision-for-zooming.md`. The
`Perturbation` mode (`MandelbrotPerturbationFractalRenderer`) fixes the precision of the iteration, but the view's origin
is still a `double`, so the mode cannot go deeper than a `double` can name. What would changing the origin touch, and how
could it be done?

**Status:** analysis only. Nothing here is implemented.

## Conclusion

- **The change reaches further than the context class.** The origin is read from the URL, held in the context, used for
  every pixel's coordinates, written to the `View-*` headers, and hashed into the view id that names downloaded files.
- **What the `double` origin already buys:** `Perturbation` draws correct images to at least 2^-600 (1e-181), where
  `Primitive` fails at about 2^-46 (1e-14): at least 13 times as many zoom-ins. But the browser can only navigate to about
  2^-52, so the `BigDecimal` origin is what makes that depth usable (see "What the `double` origin affords").
- **The risky parts are the id, the digit growth and the input limits**, not the arithmetic.
- **Recommended:** make the origin a `BigDecimal` in `AbstractFractalContext`, and keep `re()` and `im()` returning
  `double`, so the existing renderers and their images do not change. `zoom` stays a `double`.
- **Order:** `Query` and `getView` first, then the context, comparing `pixels` responses before and after each step.

## What would break

| Area | Where | What breaks |
|---|---|---|
| Context fields | `AbstractFractalContext`: `origRe` and `origIm` are `double`; used by `re()`, `im()`, `moveOrigin`, `addView` and the zoom methods | Every use has to change. `JuliaFractalContext`, `MultipliedExponentFractalContext` and `SquaredDividedFractalContext` assign `origRe = -2` directly, so the other fractals are affected too. |
| Renderers | `FractalRenderer.renderColumn` and `renderPixel` pass `context.re(x)` and `context.im(y)` as `double`s | The existing renderers need a `double`, so `re()` must keep returning one. `MandelbrotPerturbationFractalRenderer` reads the fields directly and would have to read the `BigDecimal`s. |
| HTTP in | `FractalEndpoints` reads `re`, `im` and `zoom` with `Query.number`, which uses `Double.parseDouble` | The digits are lost before the server sees them. A `Query` method for `BigDecimal` must limit the digits and the exponent: `1e999999999` is short to type and expensive to calculate with. |
| HTTP out | `FractalRenderer.getView` writes `String.valueOf(double)`; `View-Max-Re` and `View-Max-Im` come from `context.re(width)` | Both have to be written in `BigDecimal`. The headers get longer, but are far below the limits in `CONSTRAINTS.md`. |
| View id and file names | The id is `shortSha256` of `"minRe=" + origRe + ...`, and names the PNG and JSON files (`main.js`, `saveBlob` callers) | `BigDecimal` writes some numbers differently (`0.000010` instead of `1.0E-5`) and keeps more digits, so the id of many views changes, and old file names no longer match the same view. |
| Saved JSON | `main.js` keeps the values as strings and sends them back unchanged | Nothing. Old files still parse, and `STATE_VERSION` stays 1. |
| Digit growth | Every move adds an exact `BigDecimal` to the corner | The text grows without limit unless it is rounded. Rounding to suit the current zoom forgets the digits needed on the way back out. |
| Zoom validation | `zoom` of 0 or less is accepted today | The number of decimal places cannot be worked out from it. |
| Page | `view-re` and `view-im` show the strings | They reach 50 or more digits at 100 zoom-ins, so they must wrap. |

## How to avoid each break

- **Context fields.** Hold the corner as `BigDecimal`. `re(x)` is `origRe` converted to `double`, plus the offset, as today.
  Converting through `BigDecimal` gave the same `double` as `Double.parseDouble` for all of 2.5 million random coordinates
  (see the precision document), so the existing modes should draw the same images.
- **HTTP in.** Add `Query.decimal`, limited to about 400 digits and an exponent of about 400. Require
  `1e-300 <= zoom`, with a 400 for anything else, and refuse a zoom-in that would pass the limit.
- **HTTP out.** Write the corner in full, without stripping trailing zeros: its length carries the number of places that
  were kept. Work out `View-Max-*` as corner plus `range * zoom`, in `BigDecimal`.
- **View id.** Strip trailing zeros from the coordinates **for the hash only**, so one place has one id however it was
  reached. Ids of views already saved will change once; say so in `CLAUDE.md`.
- **Digit growth.** After each move, round the corner to the larger of (a) the places one pixel at the largest width
  (15360) needs, plus 15 as a margin, and (b) the places the incoming corner already has. The length then follows the
  deepest zoom reached, not the number of clicks.
- **Perturbation renderer.** Read the exact corner, and add `range * zoom / 2` to it in `BigDecimal` for the reference point.
  Its pixel offsets (`range * zoom * (px / size - 0.5)`) stay `double`s, as now.

## Options

1. **Change the base context, convert for the old renderers (recommended).**
   - All fractals get the longer coordinates in their view headers; the other fractals draw the same images.
   - One code path for move and zoom.
   - Touches the three other context classes (their `origRe = -2` lines).
2. **Do it for Mandelbrot only**, with the `BigDecimal` corner in `MandelbrotFractalContext`.
   - No risk to the other fractals.
   - Move, zoom and `getView` have to be duplicated or made overridable, giving two code paths for the same logic.
   - The other pages stay limited to `double` depth.
3. **Send the centre instead of the corner.**
   - Perturbation needs the centre anyway.
   - Every request, header, saved file and the `View-Max-*` logic change, and old saved files need converting.
   - The gain is small: adding half the span to the corner is one cheap `BigDecimal` addition.
   - The most invasive of the three.

## What the `double` origin affords

Measured on 2026-12-22 with `Perturbation` as implemented and the origin still a `double`.

### Drawing: `Primitive` against `Perturbation`

24 x 24 pixel views, cap 500, each pixel compared with a `BigDecimal` calculation of the same view. The view has its corner
at c = i (a Misiurewicz point on the boundary, exact as a `double`), so that it stays detailed at every depth. In every
row up to 2^-600, none of the correct pixels were at the cap.

| Zoom (2^-k) | Zoom | `Primitive`: pixels wrong | `Perturbation`: pixels wrong |
|---|---|---|---|
| 40 | 9e-13 | 0% | 0.2% |
| 44 | 6e-14 | 0.2% | 0.2% |
| 46 | 1e-14 | 0.5% | 0.2% |
| 50 | 9e-16 | 9.7% (0.5% off by more than 5 steps) | 0.2% |
| 55 | 3e-17 | 99.8% (55% off by more than 5) | 0.2% |
| 60 to 400 | 9e-19 to 4e-121 | 99.8% | 0.2% |
| 600 | 2e-181 | 99.8% | 0% |

- **`Primitive`** is clean to about 2^-44, visibly wrong by 2^-50, and wrong everywhere from 2^-55. This agrees with the
  "about 45 zoom-ins" in the precision document.
- **`Perturbation`** was correct at every depth tested. The 0.2% is one pixel of 576: the corner, exactly c = i. That
  point never escapes, so rounding tips it over. Expect scattered pixels like this, not connected patches.
- **Gain:** about 45 zoom-ins become 600 or more, at least 13 times as deep. The limit should be 2^-990 (1e-298), where
  `zoom` stops fitting a `double`, but that was not tested: every pixel is at the cap there, so the comparison says nothing.
- **The cap comes first.** At 500 iterations, a typical view is one solid colour long before precision matters. A
  Seahorse-valley view with a 15-digit origin was at the cap everywhere from zoom 1e-9, so it could not tell the modes apart.

### Navigating: moving and zooming in the browser

Simulated with the server's own `addZoomIn` and `addMoveParams`, at 1000 x 1000.

| Action | With a `double` origin |
|---|---|
| Zoom-in clicks on the centre | The centre stays put up to about 52 zoom-ins (2^-52). From about 55, the corner cannot move by less than about 1e-16, so the view shrinks towards the corner instead (500 pixels of drift at 1000 wide). |
| 100-pixel pan | Exact to 2^-45. At 2^-50 it moves 6% too little, at 2^-52 25% too much, and from 2^-55 it does not move at all. |

So `Perturbation` can draw to 2^-600, but a user can only navigate to about 2^-52. Deeper views can only be reached by
loading a view whose origin is exactly a `double`. To pan and zoom freely at depth, the origin has to be a `BigDecimal`.

## Managing the iteration cap

With a cap of 500, a deep view turns into one solid colour before precision matters (the Seahorse view above is at the cap
everywhere from zoom 1e-9). The cap was 500 because most of what a `double` could reach resolved within it.

### Is there a relationship between the origin and the cap needed?

Only a loose one:

- **Depth sets the order of magnitude.** Boundary detail at a magnification needs roughly as many steps as the zoom is deep,
  so the cap needed grows about linearly with the number of zoom-ins. There is no trustworthy constant: other fractal
  programs' defaults differ by a factor of several.
- **The place sets the rest.** In the precision document's Step 1 table, view A at 25 zoom-ins is solid at a cap of 500 and
  still 38% unresolved at 2,000; at 30 zoom-ins 2,000 resolves everything; at 40 zoom-ins 2,000 leaves 80% unresolved and
  5,000 resolves everything. The steps depend on how close each pixel is to the boundary and to the nearest minibrot,
  which the origin does not give.
- That is why the precision document makes the cap an input and rejects an automatic rule.

### Suggestions

1. **Make the cap an input**, 500 by default so nothing changes.
2. **Separate the colour scale from the cap.** `FractalPalette` spreads its 256 colours over 0 to the cap, so a higher
   cap squeezes shallow views into one flat colour. Keep the scale at 500 and cycle the colours above it. (Built and tried,
   then dropped in favour of spreading the colours from 0 to the cap.)
3. **Colour by the counts that occur** (an alternative to 2): spread the colours between the smallest and largest escaped
   count of the image. The client holds the counts, so recolouring stays live, and shift and amp become relative tweaks
   that work at any depth. The catch: the same count gets a different colour in different views.
4. **An "auto" cap that measures:** render a coarse sample (say 1/16 of the pixels) at 500, 1,000, 2,000... and stop when the
   share of unresolved pixels stops falling. Points really inside the set never escape, so the share levels off at a
   floor. The server would return the cap it used.
5. **Offset the cost.** Points inside the set always run the full cap. Skipping the main cardioid and the circle to its
   left helps shallow views only; at depth the cost follows the cap almost linearly, and `Perturbation` also computes a
   longer reference orbit.

### Implemented: 1 (and 2, tried and dropped)

- **`iterations`** is a query parameter of `/mandelbrot` `pixels`, `palette` and `image.png`, from 1 to 65,534 (default
  500). The three must be given the same value. The page has an input in the Mandelbrot section (any whole number; the
  mouse wheel steps by 100, the arrows by 1). Changing it renders nothing: the value
  is used by the next render or export (re-render, move, zoom, load or download at size).
- **Colours** (`FractalPalette`): spread from 0 to the cap, as they always were. This was chosen over suggestion 2, so
  suggestion 2 is **not** implemented.
  - A count has a different colour at a different cap. A count of 500 is the top of the palette at a cap of 500, and a
    quarter of the way up at a cap of 2,000.
  - The first quarter of the palette is one flat base colour (`ColorScheme`), so at a cap of 5,000 it covers counts up to
    about 1,270. Shift and amp are the way to bring the detail back.
  - The cost is the one the precision document predicted: raising the cap changes how shallow views look.
- **Floor:** a second input beside iterations, `floor` on `palette` and `image.png` (0 or more, default 0). The colours
  are spread from the floor to the cap: a count at or below the floor gets the first colour, and shift and amp count from
  the floor. A palette change, so it recolours live without rendering. At 0 the palette is byte-identical to before
  (checked against the old class). Any floor is accepted, including one at or above the cap or the iterations input, where only the inside colour differs. It is saved
  in saved views (files without it load as 0) and named in file names (`-floor<n>`).
- **"x2" and "/2"** buttons beside iterations: double it (up to the maximum) and halve it (rounding down, to at least 1). Renders nothing, like any change of it.
- **"suggest"** button in Colours (enabled once an image exists). From the counts of the image on screen:
  - Sets shift 0, floor and amp so that the 5th to the 98th percentile of the escaped counts spread over the part of the
    palette that has detail: from index 64 (the end of the flat base colour) to just short of the inside colour. The
    colours change at once. Amp is rounded to the input's step of 0.1, so the fit is within a few percent.
  - Says whether the iterations look right, as advice only (a render is needed to change them): many counts just under the
    cap mean it is probably too low; a highest count under half the cap means it is more than needed; otherwise "adequate",
    as a guess. An image with almost no escaped pixels is told to raise the iterations.
  - Limits: it fits the colours linearly (it cannot equalise the histogram), it applies to the view on screen only, and
    the iterations advice cannot tell unresolved points from points really inside the set.
- **Shift** accepts any whole number (a Java int). The wheel steps it by 100, the arrows by 1, and its own "x2" and "/2"
  buttons double and halve it (0 stays 0; halving rounds towards 0; doubling stops at the int limits). Amp keeps its range.
- **The palette strip** draws every count up to the cap.
- **Recolouring uses the cap of the image on screen**, not the input's, which only takes effect with the next render.
- **Saved views** hold `iterations` (files without it load as 500), and file names get `-it<n>` (for example
  `mandelbrot-<viewId>-1920x1080-it2000-shift0-amp1.png`).
- **Not done:** suggestions 3 and 4, and the cardioid shortcut. `MAX_SHIFT` and `MAX_AMPLIFY` are still 500, not the cap, so at
  a high cap a shift or amp moves the colours by a small part of the range.

## How to check it

1. Before changing anything, record `pixels` responses for a set of views in `Primitive` and `DoubleComplex`, for each
   fractal. After each step they must be byte-identical.
2. Zoom in 60 times, all the way out, and back in: the corner must return to the same string.
3. Load an old saved file: it renders the same view, with a new id.
4. Send `re=1e999999999`, a 10,000-digit number, and `zoom=0`: each gets a 400.
5. Compare `Perturbation` at depth with a `BigDecimal`-only calculation, as in the precision document. A few scattered
   differing pixels are expected; connected patches are not.

## Not covered

- **The iteration cap.** `MAX_ITERATIONS` is still 500, so deep views turn into one colour whatever the precision (Step 1
  of the precision document).
- **Below about 1e-300**, `zoom` and the offsets no longer fit a `double`, and need a wider exponent.
- **Stretching of non-square images**, which the precision document asks to settle before Step 2.
