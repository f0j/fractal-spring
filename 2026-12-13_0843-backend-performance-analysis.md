# Back-end performance analysis

**Outdated in part:** this describes the Spring and WebSocket version, removed since. See
`2026-12-13_1256-transport-analysis.md`. Topics 1 and 10 and the notes on precision and zoom depth still apply.

2026-12-13. Ten topics about the performance of the Java back-end (`engine/`, `handler/`, config), each with what the
code does now and what is worth discussing or measuring.

## Status at the end of the session

| Topic | Outcome |
|---|---|
| 1. Allocation in the iteration loop | Confirmed: C2 does not remove the `DoubleComplex` allocations. Added `MandelbrotMode.PRIMITIVE` (two `double`s, same pixels), now the default. `DoubleComplex` kept for comparison. See "DoubleComplex vs Primitive at 8K". |
| 2. A String for every pixel | Done: pixels are appended straight into the column's `StringBuilder`. |
| 3. Wire format size | Open, next. Now the main cost of a render. See "Next: wire format". |
| 4. Coordinate arrays | Done: a worker holds only its `x`. Vertical slices kept on purpose. See "Vertical slices: keep them?". |
| 5. Unbounded sink | Accepted as is: single user, and the buffer fits in the heap. Topics 1, 3 and 4 shrink it instead. |
| 6. Iteration histogram | Behind `fractal.log-iteration-counts`, off by default. Contention was never measured. |
| 7. `SinkPublisher` | Unchanged. |
| 8. Thread pools and cancellation | Unchanged; not a goal for a single-user tool. |
| 9. Measurement | Done for 8K and 15360²: GC logs, a compute-only harness, end-to-end runs. `spring-boot:run` runs C1 only (`optimizedLaunch`), still unchanged. |
| 10. Algorithmic shortcuts | Open. Precision is next; see "Next: precision and zoom depth". |

Other changes: the app heap is set in `pom.xml` (`-Xms2g -Xmx16g`), because `MAVEN_OPTS` never reached the app JVM. The
size limit is now 15360×15360.

Where a 15360×15360 render stands now (`Primitive`, C1): about 50 s end to end, 0.02 s to the `state` reply, 3.4 GB
peak live heap, 5.4 GB peak RSS, 0.5 s of GC pauses. Computing is a small part of that; sending and parsing the text
is most of it.

## 1. Allocation in the iteration loop

`MandelbrotFractalWorker.mandelbrot`, `DoubleComplex`

Each iteration creates two `DoubleComplex` objects, one from `multiply` and one from `add`. A point inside the set runs
all 500 iterations, so it creates about 1,000 objects. Escape analysis may remove them once the code is inlined, but
nothing guarantees it. Using plain `double zr, zi` locals takes the question away.

A smaller point: `absolute()` takes a `sqrt` every iteration, when comparing `zr²+zi²` against 100 gives the same
result.

## 2. A String for every pixel

`Statics.encodePixel`

Every pixel gets its own `StringBuilder` and `String`, which is then copied into the column's builder. That is about
33M short-lived objects at 7680×4320. Writing straight into the column builder removes them.

## 3. Wire format size

`x,y,rrggbb,` takes about 17 bytes per pixel at 8K, and `x` is the same for a whole column. A full 8K export is roughly
560 MB of text. A binary frame per column (x, then 3 RGB bytes per row) would be about 100 MB. This affects heap use,
Netty and the JS parser, not just the network.

## 4. Coordinate arrays built up front

`AbstractFractalMaster.sliceWorkHorizontally`

Every worker gets `int[] xpxs` and `int[] ypxs` of size `height`, and all workers are built before any of them is
submitted. At 8K that is about 265 MB of arrays whose values are just `x` and `0..height-1`. A worker could hold only
its `x`.

## 5. Unbounded sink and heap growth

`AbstractStreamHandler.handle`

`Sinks.many().unicast().onBackpressureBuffer()` has no limit. Workers produce columns faster than the socket sends
them, so most of the image can sit in the heap as Strings. Each column's `StringBuilder.toString()` also briefly
doubles its size.

Likely, this, together with topics 2 to 4, explains needing `-Xmx8g` and the GC pauses noted in the TODO in
`FractalApplication`.

## 6. Possible contention hotspot: the iteration histogram

`MandelbrotFractalContext.countIterations`

Every pixel on every thread calls `ConcurrentHashMap.merge` with a boxed `Integer`. `merge` locks the hash bin, and
most pixels land on a few keys (500 for points inside the set). So the threads may be taking turns on one lock for
every pixel, which could matter more than anything else here.

It's cheap to check: give each worker its own `int[501]` and merge it in `columnDone()`.

## 7. `SinkPublisher` lock and ignored emit results

The lock is probably cheap, since it is taken once per column, not per pixel. But `tryEmitNext` returns a result that
is ignored. If the session is cancelled or terminated, columns are dropped silently and the workers keep computing.

## 8. Thread pools, queueing and cancellation

`*Handler`

- **Pool size:** each handler has its own fixed pool of `cores - 2` threads, so 5 pools across 5 handlers.
- **Queue:** the queue has no limit, and nothing is cancelled when the socket closes. A move or zoom started before the
  previous render finishes waits behind all of the old render's columns.
- **Abandoned renders:** a render the user has left still uses the CPU until it ends.
- **Shared sink:** two generations on the same session would interleave on one sink.

## 9. How it's being measured

- **Warm-up:** the first renders run in the interpreter and C1, so cold timings mislead (the TODO in
  `FractalApplication` mentions this).
- **What to compare:** JMH for the worker loop, JFR or async-profiler for allocation and lock profiles, and different
  GCs (G1 vs Parallel vs ZGC) under the 8K case.
- **Profiler:** JProfiler sampling can blur inlined hot loops.

## 10. Algorithmic shortcuts before micro-tuning

- **Interior points:** at the default view a large share of pixels are inside the set and always cost the full 500
  iterations. A main cardioid / period-2 bulb test skips most of them, and periodicity detection catches the rest.
- **Precision:** `double` limits zoom depth. Perturbation or `BigDecimal` changes the whole cost model, which
  `CONSTRAINTS.md` already anticipates.

## Expected order of impact

A guess, to be confirmed by measurement: topic 6, then topic 5 with topics 2–4 (memory and GC), then topic 10, then
topic 1.

# Runtime tuning for an 8K render

Measured after topic 2 was implemented and the iteration-count logging (topic 6) was put behind
`fractal.log-iteration-counts`, which was off. The goal was to fine-tune the runtime for one 8K export, not to change
the WebSocket queuing.

## Setup

- **Image:** the default Mandelbrot view at 7680×4320, requested over the WebSocket.
- **Client:** a small Java WebSocket client that counts the pixels it receives. It is not the browser.
- **Server:** JDK 25 (Azul 25.0.4.1), G1, `-Xms2048m -Xmx8192m`, `-Xlog:gc`, started with `./mvnw spring-boot:run`.
- **Machine:** 16 hardware threads, 125 GB RAM.
- **Runs:** two renders per JVM.

## Results

| | C1 only (the current `spring-boot:run` default) | C2 enabled |
|---|---|---|
| Server compute phase, from the GC log | ~4.5 s | ~2.5 s |
| End to end, as the client saw it | ~10.3 s | ~10.0 s |
| GC pauses, both renders | 78 pauses, 844 ms | 46 pauses, 585 ms |
| Live heap after GC, at peak | ~1 GB | ~1 GB |
| Process memory (peak RSS) | 6.4 GB | 6.4 GB |

## Observations

1. **`spring-boot:run` turns C2 off.** The plugin's `optimizedLaunch` option is on by default and adds
   `-XX:TieredStopAtLevel=1`. With `-XX:+PrintCompilation`, about 4,200 methods compiled at tier 1 and only one at
   tier 4. Turning it off (`-Dspring-boot.run.optimizedLaunch=false`) nearly halved compute time, from about 4.5 s to
   about 2.5 s. Running `java -jar target/fractal-0.0.1-SNAPSHOT.jar` avoids it too.

2. **Topic 1 is real, even with C2.** While columns are being computed, the heap fills at roughly 30 GB/s. That fits
   two `DoubleComplex` objects per iteration over about 1.8 billion iterations, so escape analysis isn't removing
   them. A likely reason is that `z` carries from one loop iteration to the next. This is the main remaining compute
   and GC cost, and switching to `double` locals should remove nearly all of it.

3. **GC isn't the problem.** Pauses add up to about 0.3–0.4 s per render, and the live data never goes above about
   1 GB. Switching to ZGC or Parallel wouldn't change the wall time noticeably.

4. **The heap is larger than it needs to be.** With `-Xmx8g`, G1 grows the heap to about 6 GB because it can, not
   because it needs to. For a smaller, steadier footprint, try `-Xms3g -Xmx3g -XX:+AlwaysPreTouch`. Pre-touching
   memory could also prevent the 0.5–0.6 s early pauses seen once on a fresh heap, though that cause isn't proven.

5. **Most of the 10 s is spent after computing.** About 7 s of each render is sending and parsing the text format,
   and server tuning can't change that. The browser will probably be slower than the Java test client. This is where
   topic 3 (the wire format) comes in.

6. **One run is unexplained.** In the very first test, the first render took 61 s instead of about 10 s. Part of it
   ran at very low speed with early GC pauses of 600 ms. It didn't happen again in two further JVMs, so it remains
   unexplained. It might have been other load on the machine.

These are two renders per setup on one machine, with a test client instead of the browser. The direction is clear,
but the exact numbers will vary.

## Suggestions, in order of payoff

1. Set `<optimizedLaunch>false</optimizedLaunch>` for the Spring Boot plugin in `pom.xml`, or run the jar. This is a
   one-line config change.
2. Topic 1: use `double` locals in the iteration loops. This is a code change, but it's where the remaining compute
   and GC cost is.
3. Optionally, a fixed 3 GB heap with pre-touch, as in observation 4.

# DoubleComplex vs Primitive at 8K

Topic 1, measured. `MandelbrotMode.PRIMITIVE` holds each complex number as two `double`s, so its loop allocates
nothing. It draws the same image as `DOUBLE_COMPLEX`; five views, up to 1920×1080 and down to a 1e-12 zoom, gave
identical pixels.

The image is the default Mandelbrot view at 7680×4320, on JDK 25 (Azul 25.0.4.1) with `-Xms2048m -Xmx8192m`, on a
machine with 16 hardware threads.

## Compute only

A small harness runs the real `MandelbrotFractalMaster` and workers on a pool of `THREAD_COUNT` threads, like the
handler, and discards the columns instead of sending them. Each row is one fresh JVM with five renders; the times are
the last three renders, after warm-up.

| | DoubleComplex | Primitive | Speedup |
|---|---|---|---|
| C1 only (today's `spring-boot:run`) | ~3.8 s | ~1.34 s | ~2.9× |
| C2 | ~1.87 s | ~0.95 s | ~2× |
| Collections per render (C2) | 17–22 | 0–2 | |

## End to end, through the server

`./mvnw spring-boot:run` (C1 only), three renders per mode over the WebSocket with a Java test client:

| | DoubleComplex | Primitive |
|---|---|---|
| Render time | 9.9–10.1 s | 9.4–9.8 s |
| GC over 3 renders | 116 pauses, 1.15 s | 8 pauses, 0.22 s |
| Process memory (peak RSS) | 6.3 GB | 2.2 GB |

## What this shows

- **Most of the GC load was `DoubleComplex` garbage.** With primitives, collections almost disappear, and the
  server's memory footprint drops from 6.3 GB to 2.2 GB. The 560 MB of pixel text alone fits easily in a much smaller
  heap.
- **The JIT can't remove the allocation here.** Even with C2, `DoubleComplex` is about 2× slower. Complex algebra with
  objects is hard for the runtime to optimize, so each new representation needs measuring rather than trusting C2.
- **The render time is bounded by transfer.** Compute is now about 1.3 s of a roughly 9.5 s render. The rest is
  encoding, sending and parsing the text format (topic 3), so further speedups in the representation won't show in
  the full render time. The browser will probably be slower than the Java test client.
- **C1 vs C2 matters less now.** `optimizedLaunch` costs about 0.4 s with `Primitive`, compared with about 2 s with
  `DoubleComplex`.

These are single JVMs per setup on one machine, so treat the numbers as ±10%. The harness discards columns instead of
buffering them, so its GC counts are lower than the server's. The direction matches the end-to-end runs.

To compare future representations, the compute-only measurement is the more useful one, because the end-to-end
number mostly measures the transfer.

# Vertical slices: keep them?

Topic 4 was left alone until it was clear that vertical slices (one column per task, `x` fixed) are mechanically
sympathetic enough to beat other approaches. The left-to-right sweep on the front end is a feature worth keeping.

Conclusion: keep the vertical slices. On the server they are as mechanically sympathetic as rows or tiles. Topic 4
doesn't require changing the approach; it's a smaller fix inside it.

## Why columns are fine on the server

- **There's no pixel buffer on the server.** Cache layout matters when writing into a row-major image, and the server
  never does. A worker reads a few doubles from the context and appends to one `StringBuilder` in order. Rows or
  tiles would touch memory the same way.
- **Load balancing is good.** Pixel cost varies a lot (a few iterations outside the set, 500 inside). 7680 columns
  spread over 14 threads through a shared queue balance that well. Each column takes well under a millisecond to a few
  milliseconds, so the cost of handing out tasks doesn't matter. Rows would balance the same; wider strips wouldn't
  gain anything.
- **Neighbouring pixels behave alike.** Consecutive pixels in a column share `cRe` and usually need similar iteration
  counts, so branches predict well. Rows have the same property.
- **Left to right comes from the queue.** Columns are submitted 0..width−1 into a FIFO queue, so they come out roughly
  in that order. Any change should keep that submission order.

## Where columns aren't ideal

- **The browser side.** `ImageData` is row-major, so writing one column steps `width × 4` bytes per pixel, and at 8K
  nearly every pixel write lands in a different cache line. Rows would write contiguously. In practice the parsing of
  about 17 characters per pixel probably costs more. A browser profile of `readPixels` would settle it, but it isn't a
  reason to change direction.
- **The one approach that could really win: tiles with a border check.** If every pixel on a rectangle's border has
  the same iteration count, the whole rectangle can be filled without computing its inside (Mariani–Silver). That
  pays off hugely in large areas inside the set. It's an algorithm change, it needs 2D tiles, and it would break the
  left-to-right sweep. That's a lot of added complexity; leave it unless deep interior renders become the bottleneck.
- **SIMD, for later.** The Vector API could compute 4 pixels at once with AVX2. In a column, those would be 4
  consecutive `y` values with the same `cRe`, so columns suit it just as well. That would fit as another
  `MandelbrotMode`.

## Topic 4 without changing the approach

The `xpxs`/`ypxs` arrays hold only `x`, which is the same for the whole column, and `0..height−1`, which is the same
for every column. A worker only needs its `x`; it loops `y` from `0` to `height − 1` itself. That removes code, the
slicing stays exactly as it is, and the reason to do it got stronger with the new size limit:

| Size | Arrays today | Share of measured peak live heap |
|---|---|---|
| 7680×4320 | 265 MB | ~25% (of ~1 GB) |
| 15360×15360 | 1.9 GB | ~40% (of 4.5 GB) |

All of the arrays are also allocated and filled before the first column is submitted, which delays the `state` reply
and the first pixels. At 8K, the time from request to `state` was about 2 s on a cold JVM.

Proposed change: workers take only `x`, in `MandelbrotFractalWorker` and `AbstractFractalMaster`, and in the other
fractals too since they share the base class. Then check that every mode still produces identical pixels, and
re-measure the 15360² render.

## Result

Done. Each worker holds only its `x` (and the context's height); the slicing and the left-to-right order are
unchanged. All four fractals, both Mandelbrot modes and a 1e-12 deep zoom gave identical pixels before and after.

15360×15360, `Primitive`, `-Xmx24g`, same settings before and after:

| | Before | After |
|---|---|---|
| Request to `state` reply | 1.43 s | 0.02 s |
| Peak live heap after GC | 4.5 GB | 3.4 GB |
| Process memory (peak RSS) | 7.7 GB | 5.4 GB |
| GC pauses | 43, 0.73 s | 42, 0.49 s |
| Render time | 52 s | 50 s (within noise) |

The live heap fell by 1.1 GB rather than the full 1.9 GB, because before, many columns had already freed their arrays
by the time the pixel text built up to its peak.

# Next: wire format (topic 3)

## Where the time goes now

- At 8K, computing takes about 1.3 s of a roughly 9.5 s render; at 15360², a few seconds of about 50 s. The rest is
  the text format: encoding on the server, sending, and parsing on the client.
- The end-to-end numbers so far come from a Java test client. The browser is the real client, and its JavaScript
  parsing is probably slower, so measure with "download at size" in Firefox before and after.
- On localhost, bandwidth isn't the limit; the cost is the bytes each side has to produce and walk through.

## The current format, in numbers

`x,y,rrggbb,` per pixel: about 17 bytes at 8K and 19 at 15360², because the coordinates get longer.

| Size | Pixels | Text today | RGB, 3 B/px | Iteration count, 2 B/px |
|---|---|---|---|---|
| 7680×4320 | 33M | ~560 MB | ~100 MB | ~66 MB |
| 15360×15360 | 236M | ~4.5 GB | ~710 MB | ~470 MB |

Copies on the server per column today: the `StringBuilder`, its `toString()`, then `session.textMessage` encoding the
String to UTF-8 bytes for Netty. Most of the 3.4 GB peak live heap at 15360² is that text waiting to be sent.

## Options

1. **Binary pixel frames, text control messages.** Keep `,state`, `,error` and the rest as text, and send each column
   as a binary frame. The client tells them apart with `typeof msg.data === "string"`, after setting
   `ws.binaryType = "arraybuffer"`. On the server, a worker fills a `byte[]` and the handler sends
   `session.binaryMessage(f -> f.wrap(bytes))`, which removes the `toString()` and UTF-8 copies. A column frame needs
   only a small header (`x`, and the height or a count) followed by 3 bytes per pixel, because `y` is implied by the
   position in the column. The client's parse becomes a loop over a `Uint8Array` with no character decoding.
2. **Send iteration counts instead of colours.** 2 bytes per pixel (`uint16`; the cap is 500). The client applies the
   palette, so changing the colour, shift or amp could re-colour the image on screen without asking the server to
   render again. The cost is that the palette logic (`ColorScheme.fromBase`, shift and amplify clamping) has to exist
   in JavaScript too, or move there, and it has to match the Java version exactly or exports differ from the screen.
   The iteration-count histogram could also move to the client then.
3. **Compression (permessage-deflate).** Reactor Netty can enable it, and browsers support it. Fractal images compress
   well, but on localhost it trades CPU for bandwidth that isn't scarce. Probably not worth it unless the server and
   browser run on different machines.

Option 1 is the smallest change with the biggest effect, and it keeps the palette on the server. Option 2 can follow
on top of it.

## Things to keep in mind

- Pixels are written into a row-major `ImageData`, so a column still has to be written one pixel at a time. Binary
  doesn't change that, but it removes the text parsing around each write.
- The client counts pixels to know when a render is done (`width * height`). With column frames it could count
  columns instead.
- The 64 KB frame limit in `CONSTRAINTS.md` applies only to messages from the client to the server. A binary column at
  15360² is about 46 KB anyway.
- The protocol is encoded and parsed by hand on both sides (`Statics`, `AbstractStreamHandler`, `main.js`), so change
  them together. It could be made selectable like `mode`, so both formats can be compared in the browser on the same
  view.
- With the text gone, the peak live heap at 15360² should fall to well under 1 GB. The 16 GB heap in `pom.xml` could
  then shrink.

# Next: precision and zoom depth

## Where `double` runs out

`translateDouble` computes a pixel's coordinate as `origRe + (4 * zoom) * (x / width)`. Once the step between pixels
gets close to the gap between neighbouring doubles (about 1.1e-16 near 0.74, 2.2e-16 near 1.5), neighbouring pixels
get the same coordinate and the image turns into blocks.

Measured with that formula at re = -0.7436447860: the share of distinct `re` values across a row.

| Width | zoom 1e-12 | 1e-13 | 1e-14 | 1e-15 |
|---|---|---|---|---|
| 1920 | 100% | 100% | 19% | 2% |
| 7680 | 100% | 47% | 5% | 0% |
| 15360 | 100% | 23% | 2% | 0% |

So with `double`, a large export stays clean down to a zoom of about 1e-12, and the screen to about 1e-13. Each
zoom-in halves `zoom`, so 1e-12 is about 40 clicks from the start.

## What has to change, not just the iteration

- **The view, not only the loop.** `origRe`, `origIm`, `zoom` and `range` are `double` fields in
  `AbstractFractalContext`, and the request parsers use `Double.parseDouble`. The pixel-to-coordinate step loses the
  precision before the iteration even starts. So a new representation needs the context, the move and zoom
  arithmetic, and `translateDouble` in that representation as well.
- **The protocol is ready.** The client already keeps coordinates and zoom as strings and sends them back unchanged
  (`CONSTRAINTS.md`). The server writes them with `Double.toString` today; a new representation needs its own exact
  string form, both ways. Shift and amp are still doubles in the browser, which doesn't matter for depth.
- **The view id.** `viewId` hashes `describeView()`, which prints the doubles. With more digits, the id changes for
  the same view, so old exports and logs won't match new ones.
- **The iteration cap.** `MAX_ITERATIONS_INT` is 500, and deep zooms near the boundary need many more iterations to
  show detail; the cap may become the limit before precision does. It is tied to the palette (`amplified /
  MAX_ITERATIONS_DBL`), `MAX_SHIFT`, `MAX_AMPLIFY` and the histogram, so raising it changes how images are coloured.

## Representations to compare

| Representation | Precision | Notes |
|---|---|---|
| `double` (today) | ~16 digits, zoom to ~1e-13 | The baseline. |
| double-double | ~32 digits, zoom to ~1e-29 | Each number is a pair of doubles. Fits the `Primitive` style: no allocation if written with locals. Typically about 10–20× slower than `double`. |
| Fixed point on `long`s (custom) | Chosen by the number of limbs | Fast for a known depth. Needs care with carries and multiplication. |
| `BigDecimal` | Arbitrary | Easy to write, but it allocates on every operation. `DoubleComplex` was already about 2× slower than primitives because of allocation; `BigDecimal` will be far slower. Useful as a correctness reference. |
| Perturbation | Depth of the reference orbit | Compute one point's orbit in high precision, then every pixel as a small `double` offset from it. Close to `double` speed at any depth. Needs glitch detection, and an extended exponent beyond about 1e-300. The reference orbit is computed once per render and shared read-only by the column workers, so it fits the vertical slices. |

The lesson from topic 1 applies: the JIT can't remove allocation from complex arithmetic loops, so any representation
built from objects needs measuring with the compute-only harness, not trusting C2.

## How to compare them

- **Use the compute-only harness for speed.** It runs the real master and workers without the WebSocket (see "Compute
  only" above). The end-to-end number mostly measures the transfer.
- **Pixels won't be identical.** A new representation rounds differently from `double`, so a byte-for-byte comparison
  like the one between `DoubleComplex` and `Primitive` won't work. Compare how many pixels differ and by how many
  iterations, at a zoom where `double` is still accurate (1e-10, say). Then check below 1e-13 that the new one stays
  sharp where `double` turns into blocks.
- **Each representation can be a `MandelbrotMode`**, chosen with the radio, so they can be compared on the same view
  in the browser.
