# Precision for zooming

2026-12-13. Follows "Next: precision and zoom depth" in `2026-12-13_0843-backend-performance-analysis.md`. Why does the
image lose resolution after enough zooming in, and what would fix it? Only Mandelbrot is in scope; the other fractals
stay as they are.

**Status:** analysis only. Nothing here is implemented.

## Conclusion

Two separate limits spoil deep zooms:

- **Precision.** After about 45 zoom-ins, neighbouring pixels are closer together than a `double` can tell apart, so the
  image turns into blocks.
- **The iteration cap.** `MAX_ITERATIONS` is 500. Depending on the place, a view can turn into one solid colour long
  before precision runs out: after 25 zoom-ins in one of the views tested.

The proposal is perturbation with rebasing: compute one point per image in high precision, and every pixel as a small
`double` offset from it. It costs about 1.5 times as much per step as `Primitive`, at any practical depth. In this order:

1. Separate the colour scale from the iteration cap, then make the cap an input.
2. Move the view's coordinates to `BigDecimal`.
3. Add a slow `BigDecimal` mode, as the most trustworthy answers to check against.
4. Add perturbation with rebasing, and check it against that mode.

## How it was measured

- **Machine:** 16 hardware threads, so 14 render threads. JDK 25 (Azul 25.0.4.1).
- **Today's behaviour** comes from the running server, by requesting `/mandelbrot/pixels` and counting distinct columns
  and rows, or by comparing its counts with a separate 50-digit calculation ("The existing code, checked").
- **Everything else** comes from throwaway programs outside the project, which were not kept. They are small prototypes, so
  treat their times as rough.
- **"Zoom-ins"** are clicks from the starting view. Each halves `zoom`, so after n of them `zoom` is 2^-n.

Two places are used throughout:

| Name | Centre |
|---|---|
| A | -0.743643887037151 + 0.131825904205330i |
| B | -0.10109636384562216 + 0.95628651080914150i |

## Why the resolution suffers

`AbstractFractalContext.re()` and `im()` turn a pixel into a coordinate:

```
origRe + (range * zoom * (xpx / width))
```

The step between pixels, `4 * zoom / width`, halves with each zoom-in. The origin stays around 0.1 to 2, where a `double`
has about 16 significant digits; between 0.5 and 1, neighbouring `double`s are 1.1e-16 apart. The offset itself is
accurate. The detail is lost when it is **added to the much larger origin**, because the sum is rounded. Several pixels
then get the same coordinate, and so the same colour.

Measured at B, 1000 x 1000:

| Zoom-ins | Distinct columns | Distinct rows |
|---|---|---|
| up to 45 | 1000 | 1000 |
| 46 | 1000 | 512 |
| 47 | 1000 | 257 |
| 48 | 1000 | 129 |
| 50 | 257 | 33 |
| 52 | 65 | 9 |

- **Rows fail before columns here**, because 0.956 has coarser spacing than 0.101. So there can be stretched rectangles
  before there are square blocks.
- **Counts go wrong before blocks appear**, since the loop rounds as well. At A after 40 zoom-ins, every pixel still has its
  own coordinate, but 19% of the counts differ from a 50-digit calculation.
- **A larger image reaches the limit sooner:** each doubling of the width costs about one zoom-in.
- **The browser is not the cause.** It returns the coordinates as the strings it received.
- **The modes don't differ.** `DoubleComplex` and `Primitive` both use `double`.

## The existing code, checked

Is any of this a bug? None was found that affects the accuracy of the counts. The running server's counts, compared with a
separate 50-digit calculation of the same points, at 160 x 160 (25,600 pixels) with the cap at 500:

| View | Pixels that differ | Largest difference, in steps |
|---|---|---|
| Starting view | 4 (0.02%) | 81 |
| A, 10 zoom-ins | 8 (0.03%) | 78 |
| B, 20 zoom-ins | 1 (0.004%) | 9 |
| B, 40 zoom-ins | 396 (1.5%) | 42 |

`Primitive` and `DoubleComplex` gave identical counts in all four. A few sensitive pixels at shallow zooms, and more with
depth, is what `double` rounding looks like. A mistake in the formula or the coordinates would most likely show up as
widespread differences, even in the starting view.

Two other things affect **which area is shown**, not whether the counts are right.

### The image is stretched unless it is square

`re()` spreads `range` (4) over the full width, and `im()` spreads the same 4 over the full height. So a pixel only covers
as much of the real axis as of the imaginary axis when the image is square. At 1920 x 1080, shapes are about 1.8 times too
wide. Exports are stretched according to their own size, so one with other proportions than the window looks different
from the screen.

It is not known whether this is intentional. If it isn't:

- **The fix** is one step between pixels for both axes, for example `range * zoom / height`. The wider side then shows more
  of the plane.
- **Decide before step 2**, since both change the same calculation. The centre, the offsets and the number of decimal
  places below assume today's formula, and would have to follow.
- **Saved views would show a different area**, because a file holds the corner and the zoom, and the area is worked out from
  those. Raise `STATE_VERSION`, or convert old files using the `width` and `height` they contain.
- **An export with other proportions than the window** would need a rule for what to keep. Keeping the centre is the natural
  one, but the view is sent as its corner.

### Zooming can drift by less than a pixel

`addZoomIn` and `addZoomOut` move the corner by `width / 2` and `width / -4` (and the same for the height), in whole
numbers. When the size does not divide evenly, the centre moves by less than a pixel at each click. This is minor, and can
be fixed in step 2 by calculating the move from `range * zoom` directly.

## How accurate can it get?

No method here has zero chance of error, at any zoom. They all round, and near the edge of the set a tiny rounding error can
grow with each step until it changes the count.

| Method | Errors |
|---|---|
| `double` | Never zero, even in the starting view. Depends on the place as well as the depth. |
| Double-double, fixed point | The same, but starting deeper. |
| Perturbation | Never zero, since δ and the stored reference are `double`s. 0 to 0.7% in the samples, in no clear pattern with depth. |
| `BigDecimal` with rounding | Extremely unlikely with enough digits, but not proven. |

"Wrong" in this file means "differs from a 50-digit calculation", so it is not proven either.

- **Escape counts can be proven**, leaving aside mistakes in the code. Never rounding is not practical, because the number of
  digits about doubles at each step. Interval arithmetic is: each value carries a guaranteed range, and a count is proven
  when the whole range is clearly on one side of the escape limit at every step. Otherwise, that pixel is repeated with more
  digits. It would be slower than the `BigDecimal` mode, so only for small test images.
- **"Inside the set" can't be proven in general.** Reaching the cap only shows that a point has not escaped yet. Some regions
  can be proven, such as the two largest, but no cap settles every point.
- **A pixel is one point** standing in for a small area, which may contain endless detail. So even perfect counts don't make
  a perfect picture.

A few scattered wrong pixels are practically invisible. The target is **no connected patches of wrong pixels**, and a
`BigDecimal` mode whose counts don't change with 20 more digits. Interval arithmetic is only worth adding if proof is needed.

## Approaches compared

Depths are for a screen-sized image. Costs are per step, relative to `Primitive`.

| Approach | Usable zoom | Cost | Trade-off |
|---|---|---|---|
| `double` (today) | ~1e-13, ~43 zoom-ins | 1x | Simplest |
| Double-double (a pair of `double`s per number) | ~1e-29, ~96 zoom-ins | ~10-20x (estimate) | No glitches, but only moves the wall |
| Fixed point on `long`s | Any | Tens of times or more (estimate) | Custom carry and multiplication code |
| `BigDecimal` for every pixel | Any | ~500x (measured, 35 digits) | Easiest to get right |
| **Perturbation** | ~1e-300, ~1,000 zoom-ins | **~1.5x (measured)** | Trickiest maths, and specific to the formula |

The difference is where the high-precision work happens. The middle three do it for every pixel, about 2 million times at
1920 x 1080. Perturbation does it once per image.

Perturbation is an established approach for deep Mandelbrot zooms, used by programs such as Ultra Fractal [2], Kalles
Fraktaler [8] and Fraktaler 3 [3]. Numbers in brackets refer to "References" at the end.

- **2013:** K.I. Martin publishes the method [1] with the program SuperFractalThing [9]. Related methods go back to at least
  1992 [7].
- **2014:** Pauldelbrot finds a way to detect glitches, which then have to be repaired with more reference points. This was
  the usual method until 2021 [5], so older tutorials describe it.
- **December 2021:** Zhuoran proposes rebasing [6, 7], which avoids glitches instead of detecting them, and needs only one
  reference for the Mandelbrot set [4].

It also works for Julia sets, where c is the same for every pixel and drops out of the offset formula. Rebasing would need
a second reference orbit, starting from 0. This follows from the formulas; no source was found that covers Julia sets
directly.

## Step 1: the iteration cap

### What a higher cap gains

A pixel that has not escaped after 500 steps is coloured as inside the set. The share of points still unresolved at A, on a
40 x 40 grid:

| Zoom-ins | Cap 500 | Cap 2,000 | Cap 5,000 |
|---|---|---|---|
| 20 | 57% | 42% | 40% |
| 25 | 100% | 38% | 27% |
| 30 | 100% | 0% | 0% |
| 35 | 100% | 4% | 0.1% |
| 40 | 100% | 80% | 0% |

More precision alone would leave most of these views a solid colour.

### Separate the colour scale first

`FractalPalette` spreads its 256 colours evenly from 0 to `MAX_ITERATIONS`, and `ColorScheme` gives about the first quarter
of them one flat base colour. Today, that covers counts up to 127. With a cap of 5,000, it would cover counts up to about
1,270, and most shallow views would lose their detail. An amp of 10 would bring today's colours back, but then everything
above about 485 gets the inside colour, which hides the new detail.

Instead:

- Keep the colour scale at 500, so that existing images keep their colours.
- Above 500, run back down the colours and up again, repeatedly.
- Give the inside colour only to counts that reach the actual cap.

PNG export still works, because the same 256 colours are reused.

### Make the cap an input

An optional "iterations" input on the Mandelbrot page, with 500 as the default. As the table shows, the cap needed does not
simply follow from the zoom, so an automatic rule would often be wrong.

| Part | Change |
|---|---|
| `MandelbrotParams` | Read and validate the parameter. |
| `FractalRenderer` | The cap becomes a value per render. The other fractals stay at 500. |
| `FractalPalette` | Its own colour scale, and one entry per count up to the cap. |
| `Statics` | `MAX_SHIFT` and `MAX_AMPLIFY` follow the cap today, and need values of their own. |
| `main.js` | Send the cap with renders, palettes and exports, and save it. A saved file without it loads as 500. |

- **Upper limit.** Counts are unsigned 16 bit, and `main.js` uses 65535 for "never rendered" (`NO_COUNT`), so the format
  allows 65534. About 20,000 is a more reasonable maximum for the input.
- **Recolouring must use the cap the image was rendered with**, not the one in the input. Colour, shift and amp can change
  without a render; the cap cannot.

### Cost

Points inside the set always take the full cap. In the samples, going from 500 to 5,000 took about 9 times the steps for the
starting view, and 2 to 6 times for the views at A from 20 zoom-ins on.

Most of the starting view's extra cost is avoidable. A short formula tells whether a point is in the main cardioid or the
circle to its left, the two largest regions of the set. Those points can skip the loop.

## Step 2: the view's coordinates as `BigDecimal`

This is groundwork for both new modes. **It does not make the image sharper by itself:** `Primitive` still calculates with
`double`s. It makes sure that the server knows exactly which view it is showing.

### What changes type

| Value | Type | Why |
|---|---|---|
| `origRe`, `origIm` | `BigDecimal` | A large number with a tiny detail that matters. |
| `zoom`, `range` | `double`, as now | Only their size matters, and a `double` can be tiny: halving is exact down to about 1e-300. |
| A pixel's offset, `range * zoom * (px / size)` | `double`, as now | It is small and accurate on its own. |

Only the addition to the origin has to be exact enough, so that is the one thing done in `BigDecimal`.

### Move and zoom

`moveOrigin` keeps its logic:

1. Calculate the offset in `double`, as today.
2. Convert it to `BigDecimal`, which is exact.
3. Add it to the corner.
4. Round the corner to a number of **decimal places**.

`addZoomIn` and `addZoomOut` still change `zoom` first and then move the corner.

### How many decimal places

Enough to tell neighbouring pixels apart, plus 15 as a margin. Using the largest width allowed, so that exports are covered:

```
places = decimal places in (4 * zoom / 15360), plus 15
```

| Zoom-ins | Pixel spacing at 15360 | Places |
|---|---|---|
| 20 | 2e-10 | 25 |
| 50 | 2e-19 | 34 |
| 100 | 2e-34 | 49 |
| ~1,000 (zoom 1e-300) | 3e-304 | 319 |

Without rounding, the text grows much longer than needed: 156 characters instead of 52 after 100 rounds of one move and one
zoom-in.

**Never round to fewer places than the corner already has.** Rounding to suit the current zoom alone forgets the place when
zooming out, because the digits dropped there are needed again on the way back in. Simulated by zooming in, all the way out,
and back in, at a width of 1920, the error in pixels on return is:

| Zoom-ins | `double` (today) | Rounded to suit the zoom | Keeping the digits it has |
|---|---|---|---|
| 40 | 0 | 0.000004 | 0 |
| 60 | 120,000 | 1.9 | 0 |
| 100 | 1e17 | 1e13 | 0 |

So the places are the larger of what the zoom needs and what the corner that came in has. The length then depends on the
deepest zoom reached, not on the number of clicks. This also means not stripping trailing zeros from the corner that is
sent to the browser, since its length carries the number of places.

### Reading and writing

- **`Query`** gets a method that reads a `BigDecimal`, for `re` and `im`. It must limit both the digits and the exponent, to
  400 for example. `1e999999999` is short to type, but expensive to calculate with.
- **`zoom`** must be more than 0, and at least about 1e-300, or a 400. Today, 0 and negative values are accepted, and the
  number of places cannot be calculated from them. Zooming in past the limit is refused in the same way.
- **`FractalRenderer.getView`** writes the corner's `BigDecimal` in full, and works out `View-Max-Re` and `View-Max-Im` in
  `BigDecimal` too.
- **`main.js`** needs no change for this. It keeps the strings and returns them as they are, also in saved files, so
  `STATE_VERSION` stays 1. Request and header limits are far away (see `CONSTRAINTS.md`).
- **The page** shows the corner as "Origin", with about 50 digits per number at 100 zoom-ins. Check that it wraps.

### What happens to existing views and images

- **Saved files still load.** Their strings are valid `BigDecimal`s.
- **A given view should render the same in the existing modes**, if those convert the corner to `double` and then use
  today's formula unchanged. Converting through `BigDecimal` gave the same `double` as `Double.parseDouble` for all of 2.5
  million random coordinates.
- **After moving and zooming, the corner can differ in the last digits** from what today's server would give, because
  it is no longer rounded to a `double` at each click.
- **View ids change for many views.** The id is a hash of the coordinates as text, and `BigDecimal` writes some numbers
  differently (`0.000010` instead of `1.0E-5`) and keeps more digits. Old file names then no longer match new ones for the
  same view. For the id alone, strip trailing zeros first, so that the same place has the same id however it was reached.

### How the renderers get their coordinates

`FractalRenderer` calls `iterations(re, im)` from `renderColumn` (screen) and `renderPixel` (PNG), with coordinates that are
already rounded. The new modes can't start from those. So which coordinate a pixel has should be up to the renderer:

- **Existing renderers:** the corner as a `double` plus the offset, exactly as today.
- **New renderers:** the offset from the centre of the view, `range * zoom * (px / size - 0.5)`. The centre is the corner
  plus `range * zoom / 2`, added in `BigDecimal`.

Switching the existing renderers to the centre as well would be tidier, but would round some coordinates differently and
change some sensitive pixels.

### How to check it

1. Request the same views from the server before and after the change, in both existing modes. The `pixels` responses should
   be identical, byte for byte.
2. Zoom in 60 times, out 60 times and in again. The corner should come back to the same place.
3. Send bad values: an empty string, `NaN`, a huge exponent, too many digits, a zoom of 0. Each should get a 400.

## Step 3: the `BigDecimal` mode

Today's loop, z^2 + c from z = 0, for every pixel, with every operation rounded to the digits from step 2 (plus a few, since
the places only count those after the point). The check for escape can use `double` copies of z. There is no reference and
no rebasing, so it has none of perturbation's failure modes. That makes its answers the most trustworthy ones to check
against, which is needed because a glitch can look like real detail. They are not proven; see "How accurate can it get?".

### Cost

About 2.6 µs per step and thread at 35 digits: about 500 times `Primitive`.

| View | Small image, measured | 1920 x 1080, estimated |
|---|---|---|
| Starting view, cap 500 | 0.4 s (200 x 200) | ~20 s |
| A, 50 zoom-ins, cap 5,000 | 6 s (100 x 100) | ~20 minutes |

**It needs a size limit**, for example a 400 above 200 x 200, which takes about 25 s at 50 zoom-ins. The page renders at the
size of the window, so one click could otherwise start a 20 minute render. Aborting would not end it at once: `OrderedStreamer`
drops the columns still waiting, but those running finish, and one deep column of 1080 pixels takes about 9 s. With the
limit, the mode is for direct requests and small exports, not for the screen.

### Where it fits

A new `MandelbrotMode`, a renderer, a case in `MandelbrotParams`, and optionally a radio button in `mandelbrot.html`. The
streaming, the colours and `main.js` stay as they are.

### How to compare

Compare `pixels` responses, not PNGs: a PNG has only 256 colours, so different counts can look the same.

| Check | What it shows |
|---|---|
| `BigDecimal` against `Primitive`, shallow zoom | The new mode is right. |
| `BigDecimal` against itself with 20 more digits | There are enough digits. Going from 35 to 55 changed no counts in the two views above. |
| Perturbation against `BigDecimal`, deep zoom | Perturbation is right. |

The first check matters because the two new modes share the corner and the digits, so a mistake there could affect both
in the same way.

## Step 4: perturbation with rebasing

### The idea

Take a reference point C, and compute its orbit Z0, Z1, Z2... in high precision. A pixel is C + Δ, and its orbit is
Z + δ. Subtracting the reference's formula from the pixel's leaves (equation 1 in [1]):

```
δ -> 2Zδ + δ^2 + Δ
```

The large numbers have cancelled out. What is left is small (δ and Δ), or only needs ordinary precision (Z, rounded to
`double`). A `double` holds 1e-50 as precisely as it holds 1; detail is only lost by adding the two together.

### The reference orbit

Computed once per request, in `BigDecimal`:

1. **The point** is the centre of the view. It does not have to be a special point, since rebasing covers a reference that
   escapes early. It does not depend on the image size, so the screen and an export use the same one.
2. **The digits** are those of the `BigDecimal` mode, as a `MathContext` on **every** operation. Otherwise, each
   multiplication about doubles the length of the numbers.
3. **The loop** is the normal one. Each step is rounded to `double` and stored in two arrays, starting with step 0, which
   is 0. The loop itself always continues from the full-precision values.
4. **It ends** at the cap, or once the point is more than 10 from 0. That last point is stored too.

Measured for a reference that never escapes, which is the slowest case (best of six runs):

| Cap | 35 digits | 100 digits | 320 digits |
|---|---|---|---|
| 500 | ~5 ms | ~6 ms | ~18 ms |
| 5,000 | ~26 ms | ~40 ms | ~140 ms |
| 20,000 | ~42 ms | ~83 ms | ~540 ms |

- **`BigDecimal` is fast enough for this**, so there is no need for custom fixed-point arithmetic.
- **It can run in the renderer's constructor**, on the request's virtual thread. `JdkServer` otherwise keeps CPU work on the
  render pool, but there it would wait behind any export already queued.
- **The arrays never change afterwards**, so the render threads can share them without locks. At a cap of 5,000, they
  take about 80 KB.
- **No cache is needed at first.** Moving and zooming change the centre, and recolouring does not render.

### The pixel loop

Each pixel has a fixed Δ, and three values that change, all starting at 0: the offset δ, the position m in the reference, and
the step count. Until the pixel escapes or reaches the cap:

1. **Update the offset.** Written as (2Z + δ)δ + Δ, it takes one complex multiplication. Both lines use the old δ:

   ```
   p = 2*Zre + δre            q = 2*Zim + δim            (Z at position m)
   new δre = p*δre - q*δim + Δre
   new δim = p*δim + q*δre + Δim
   ```

2. **Move on.** Add 1 to m and to the step count.
3. **Rebuild the real value:** z = Z + δ, with Z at the new m.
4. **Check for escape.** If |z|^2 > 100, return the step count.
5. **Check for rebasing.** If |z|^2 < |δ|^2, or m is at the end of the reference, set δ = z and m = 0.

The order matters: with escape before rebasing, and rebasing before the next step, the loop never reads past the end of the
reference. The first step gives δ = Δ and z = C + Δ, which is the pixel's own c, as in today's loop.

It returns an ordinary step count and allocates nothing. The streaming, the colours and the browser don't need to know which
loop ran.

| | `Primitive` | Perturbation |
|---|---|---|
| Tracks | z, the full value | δ, the offset |
| Added at each step | c, rounded to ~16 digits | Δ, tiny but accurate |
| Memory reads | None | Z at each step |
| Square root | At each step | None, it compares squares |
| Time per step, one thread | ~5.0 ns | ~7.2 ns (~8 ns in the starting view) |

### Why rebasing works

The check in step 5 of the loop is the one given in [3] and [5]. [5] also has the check for the end of the reference, and
quotes Zhuoran's original pseudocode.

Without it, perturbation fails in two situations:

- **The pixel passes close to 0.** Then δ is almost -Z, and adding them leaves few correct digits. This causes the
  classic glitches: connected patches of wrong pixels.
- **The reference ends before the pixel does**, because the reference has escaped.

The next step depends only on the pixel's current value and its c, not on how many steps came before. So the current value
can be split into "reference + offset" in any way. The reference starts at 0, which gives a convenient split:

| | Position | Reference | Offset |
|---|---|---|---|
| Before | m | Z at m | δ |
| After | 0 | 0 | Z + δ |

The sum is the same, so the pixel has not moved. The step count and Δ stay as they are.

### Does it work?

Prototype on 24 x 24 grids with a cap of 5,000, compared with a 50-digit calculation:

| View | Wrong with `double` | Pixels that outlived the reference | Wrong with rebasing | Rebases per pixel |
|---|---|---|---|---|
| A, 20 zoom-ins | 2.1% | 41% | 0.3% | 42 |
| A, 30 zoom-ins | 4.9% | 0% | 0% | 6 |
| A, 40 zoom-ins | 19% | 0% | 0.7% | 6 |
| A, 50 zoom-ins | 73% | 57% | 0% | 6 |
| B, 60 zoom-ins | 100% | 7% | 0% | 2 |

- **The reference ending early was the bigger problem here.** Without rebasing, those pixels can't be finished. These views
  showed no large glitches even without it, but others can.
- **A few pixels were still wrong:** 4 of 576 at A after 40 zoom-ins, by up to 57 steps. There were about as many without
  rebasing, so they are probably points so sensitive that ordinary rounding changes the result.
- **So don't expect identical counts.** A few scattered differences from `BigDecimal` are normal. Connected patches are not.
- **Don't test it against `Primitive` at depth**, where `Primitive` is the one that is mostly wrong.

### Limits

- **Below about 1e-154** (some 510 zoom-ins), squaring δ can underflow to 0, and the check for rebasing becomes
  unreliable. Comparing the larger of the real and imaginary parts, instead of squares, avoids that.
- **Below about 1e-300**, `zoom` and δ themselves no longer fit a `double`, and need a wider exponent [5].
- **Rebasing adds no precision.** The reference still needs enough digits for the depth.
- **It needs the higher cap.** Every pixel at A after 50 zoom-ins took more than 3,000 steps.

## Order of work

Each step can be checked on its own before the next one starts.

| Step | How to check it |
|---|---|
| 1a. Separate the colour scale from the cap, still at 500 | Images are identical. |
| 1b. Add the iterations input | A at 30 zoom-ins shows detail with 2,000 instead of a solid colour. |
| 1c. Skip the loop for the two largest regions | Counts are identical, and the starting view is faster. |
| Before 2. Decide whether the stretching is intentional, and fix it if not | A circle is round at 1920 x 1080. Square images are identical. |
| 2. Move the coordinates to `BigDecimal` | Counts are identical for the same views; zooming out and back in returns to the same place. |
| 3. Add the `BigDecimal` mode | Agrees with `Primitive` at shallow zooms, and with itself with more digits. |
| 4. Add perturbation with rebasing | Agrees with `BigDecimal` at deep zooms, apart from a few scattered pixels. |

Keep `Primitive` as the default for shallow zooms, where it is faster and accurate enough. Whether the server should switch
to perturbation by itself below some zoom can be decided once both are there to compare.

When this is implemented, update `CLAUDE.md` (modes, parameters, view id) and `CONSTRAINTS.md`, which describes coordinates
as `double`s.

## References

About perturbation and rebasing. Looked up on 2026-12-13, and read except where noted. The measurements in this file are our
own, not from these sources.

**Start with [5]**, which explains the whole method step by step, and [3], which is the shortest exact description.

1. K.I. Martin, "Superfractalthing Maths", 2013. The original paper, two pages, with the derivation of the offset formula.
   The original site is gone; this is an
   [archived copy](https://web.archive.org/web/20160408070057/http://superfractalthing.co.nf/sft_maths.pdf). It has no date;
   the year is from [10].
2. Ultra Fractal help, ["Perturbation calculations"](https://www.ultrafractal.com/help/formulas/perturbationcalculations.html).
   A short explanation without formulas. Credits K.I. Martin and SuperFractalThing.
3. mathr (Claude Heiland-Allen), ["Deep Zoom"](https://mathr.co.uk/web/deep-zoom.html), 2024. The formulas for perturbation and
   rebasing, and for skipping steps (bivariate linear approximation), a possible later speed-up.
4. mathr (Claude Heiland-Allen),
   ["Deep zoom theory and practice (again)"](https://mathr.co.uk/blog/2022-02-21_deep_zoom_theory_and_practice_again.html),
   2022. Why rebasing is better than detecting glitches. Follows
   ["Deep zoom theory and practice"](https://mathr.co.uk/blog/2021-05-14_deep_zoom_theory_and_practice.html), 2021, which
   covers the earlier way.
5. Phil Thompson,
   ["Perturbation Theory and the Mandelbrot set"](https://philthompson.me/2022/Perturbation-Theory-and-the-Mandelbrot-set.html),
   2022. The method, its history and the rebasing loop, for readers who are not mathematicians.
6. Zhuoran,
   ["Another solution to perturbation glitches"](https://fractalforums.org/fractal-mathematics-and-new-theories/28/another-solution-to-perturbation-glitches/4360),
   fractalforums.org, 2021. Where rebasing was proposed. **Not read:** the forum did not respond (503). The title, author
   and year are from [4], [5] and [10].
7. Robert Munafo, Mu-Ency:
   ["Perturbation Methods"](https://www.mrob.com/pub/muency/perturbationmethods.html), for the history since 1992, and
   ["Bivariate Linear Approximation"](https://mrob.com/pub/muency/bivariatelinearapproximati.html), which dates Zhuoran's
   proposal to December 2021.
8. ["Kalles Fraktaler 2 +"](https://mathr.co.uk/kf/kf.html). The program's page, which says that it uses perturbation.
9. [SuperFractalThing](https://sourceforge.net/projects/suprfractalthng/) on SourceForge, registered in May 2013. Written in
   Java, like this project, and licensed under the GPL version 3, so its code can't simply be copied into a project with
   another licence.
10. Fractalshades documentation, ["Mathematical background"](https://gbillotey.github.io/Fractalshades-doc/math.html). The same
    method with more mathematics. **Its text gives the rebasing check as |z| <= |Z|**, comparing with the reference instead of
    the offset. That differs from [3] and [5]; use theirs.
