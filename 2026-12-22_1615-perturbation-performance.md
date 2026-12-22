# Why `Perturbation` is slower than `Primitive`

2026-12-22. Follows "Step 4: perturbation with rebasing" in `2026-12-13_1646-precision-for-zooming.md`, which estimates
`Perturbation` at about 1.5 times the cost of `Primitive` per step. `Perturbation` is now implemented
(`MandelbrotPerturbationFractalRenderer`). Is it 1.5 times slower, and where does the extra time go?

**Status:** measured. Nothing here is changed; the last section lists what could be.

## Conclusion

- **The loop is about 1.3 to 1.6 times slower per step**, which agrees with the estimate. End to end, through the server, it
  is 1.46 to 1.55 times slower.
- **Three things add to it**, in order of size:
  1. The step itself is longer: about 1.3 times.
  2. Rebasing, which fires often where orbits stay near 0 (the starting view): up to 1.58 times.
  3. The reference orbit, computed in `BigDecimal` on one thread before the first pixel is sent, on every render. It is 5 to 20
     ms at a cap of 500, and seconds at the largest caps and depths.
- **So "more than 1.5x" shows in the starting view and in short renders**, where rebasing and the serial setup weigh most.
- Compare only at zooms `Primitive` can still draw: beyond about 2^-46 its image is wrong, and it takes about as long to
  draw it.

## How it was measured

On this machine (16 threads), JDK 25. Throwaway programs in the scratchpad, not in the repository.

- **Per step:** one thread, 640 x 480 pixels, calling `renderPixel` for every pixel, best of 7 runs after a warm-up. The
  time is divided by the steps taken (the sum of the counts). Both modes took the same number of steps within 0.01% in
  every view (the largest gap: 150,759,887 against 150,767,655), so the same work was compared.
- **End to end:** `curl` against the running server, 1920 x 1080, best of 6 requests, all render threads.
- **Reference orbit:** the constructor alone, best of 3, for a view whose centre is inside the set. The orbit then never
  escapes, which is the slowest case.
- **Rebases per step:** counted in a copy of the renderer that adds a counter.

## Results

### Per step, one thread

| View | Cap | Primitive | Perturbation | Ratio | Rebases per step |
|---|---|---|---|---|---|
| Start view (centre inside the set) | 500 | 4.96 ns | 7.84 ns | 1.58x | 0.52 |
| Seahorse, zoom 2e-3 | 500 | 5.21 ns | 7.68 ns | 1.47x | 0.042 |
| Boundary, zoom 1e-4 | 500 | 5.29 ns | 7.90 ns | 1.49x | 0.039 |
| Boundary, zoom 1e-8 | 3,000 | 5.19 ns | 6.89 ns | 1.33x | 0.010 |

### End to end, through the server

| View | Cap | Primitive | Perturbation | Ratio |
|---|---|---|---|---|
| Start view | 500 | 49 ms | 76 ms | 1.55x |
| Boundary, zoom 1e-4 | 500 | 114 ms | 173 ms | 1.51x |
| Boundary, zoom 1e-8 | 3,000 | 396 ms | 580 ms | 1.46x |

### The reference orbit, on its own

| Zoom | Cap 500 | Cap 5,000 | Cap 20,000 | Cap 65,534 |
|---|---|---|---|---|
| 1e-4 | 9 ms | 42 ms | 91 ms | 243 ms |
| 1e-30 | 5 ms | 23 ms | 77 ms | 251 ms |
| 1e-100 | 9 ms | 48 ms | 188 ms | 606 ms |
| 1e-250 | 18 ms | 162 ms | 655 ms | 2,129 ms |

The first one after a server start is slower: 35 ms against 3 to 9 ms at a cap of 500 for the views above.

## Where the time goes

### 1. The step is longer (about 1.3 times)

- **Cost at the lowest rebase rate:** the deep view, where rebasing is rare (0.010 per step), is 1.33 times `Primitive`. That is
  the cost of the step itself.
- **A longer chain of dependent operations.** Each step needs the one before. `Primitive` runs multiply, subtract, add.
  `Perturbation` runs add (2Z + δ), multiply, subtract, add (Δ). The CPU cannot overlap the steps of one pixel, so the
  longer chain is longer in time.
- **Two array reads per step** (the reference's real and imaginary parts), with bounds checks, which `Primitive` does not have.
- **No square root,** which helps `Perturbation` slightly: it compares squares.

### 2. Rebasing

- **The start view rebases once every two steps** (0.52 per step) and is the slowest per step (1.58x). Its centre is inside the
  set, so the reference never escapes, and many pixels have orbits that stay near 0, where `|z| < |δ|` is often true.
- **Every other view rebases 0.01 to 0.04 times per step.**
- **Likely cause, not proven:** the test depends on the data and does not repeat in a pattern, so the CPU's branch
  prediction does badly on it. Only the rebase rate and the ratio were measured together; no profiler was used. An attempt to
  time the loop without rebasing is not usable: without it the pixels follow a different (wrong) path, so the steps differ.

### 3. The reference orbit

- **It is serial.** It runs in the renderer's constructor, on the request's virtual thread, before the response starts. The 16
  render threads wait for it.
- **It repeats on every render:** each move, zoom, reload and export. A change of colour does not render, so it is spared.
- **It grows with the cap** (about linearly) **and with the digits** (about 40 plus the zoom's digits, so deeper views cost
  more per step). Digits matter most at the largest caps: 655 ms at zoom 1e-250 and a cap of 20,000, against 91 ms at
  zoom 1e-4.
- **It matters most for short renders.** At the start view it is 5 to 9 ms of 76 ms. At a cap of 20,000 or more, a move
  takes a visible pause with no progress shown, since no pixel has been sent yet.
- **Cold start:** a server just started takes longer for its first orbit, 35 ms against 3 to 9 ms, while the code is compiled.

## What could be done

None of these is built.

| Change | Helps with | Notes |
|---|---|---|
| Keep the reference orbit between renders that share a centre, digits and cap | Reloads, exports of the view on screen, a changed colour after a render | A move or zoom changes the centre, so it does not help those. |
| Send the response headers before computing the orbit | The progress bar appearing at once | The `View-*` headers do not depend on it. The first pixel still waits. |
| Run the orbit on the render pool instead of a request thread | Fairness with queued exports | It does not make one render faster. |
| Skip the main cardioid and the circle to its left (a short test) | The start view's rebasing, and its interior pixels | It also helps `Primitive`, so the ratio there may not change. |
| A cheaper rebase test, for example comparing the larger of each part's absolute value | The start view | Needs measuring: the unpredictable branch may be what costs. |

## Not covered

- A profile to confirm the cause of the cost of rebasing.
- Other machines. The ratio between the modes should be similar, the absolute times will not be.
- Memory: the reference arrays take 16 bytes per step (about 1 MB at a cap of 65,534), which no longer fits the CPU's fastest
  cache. Whether that slows the loop at the largest caps was not measured.
