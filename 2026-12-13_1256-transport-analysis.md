# Transport analysis: how pixels reach the browser

2026-12-13. Follows topic 3 ("Next: wire format") of `2026-12-13_0843-backend-performance-analysis.md`, but with a wider
question: is Spring + WebFlux + WebSocket the right approach at all? Fixed for this project: Java on the back-end, an
up-to-date popular browser on the front-end.

## Conclusion

Replace the WebSocket with plain HTTP:

- **Screen:** stream iteration counts, 2 bytes per pixel, and colour them in the browser with a palette table made by the
  server.
- **Export:** the server encodes the PNG and streams it. The browser only saves it.
- **Framework:** keep Spring and WebFlux. Three HTTP servers were equally fast, so speed is no reason to change.
  Having fewer dependencies is one; see "Further JDK-only details", which revises this point.

**Status:** done. The application now runs on the JDK's own server alone, on port 8080, and Spring, WebFlux and the
WebSocket are gone. Commit `9c02c85` is the last one with both versions side by side, for comparing them again or going
back. Everything below was written before the removal, so "today", "both paths" and port 8081 refer to that commit. Maven was removed
afterwards as well, so the commands below that use it only work there.

"Implementation notes" near the end has the final results, what the analysis missed, and what to know before going
further or back. The sections before it are the analysis as written before that; their numbers come from prototypes in a
scratch copy of the app.

## Why the WebSocket doesn't fit

`main.js` opens a socket per render, sends one message, reads until it has every pixel, and closes. The server keeps no
view state. That is one HTTP request and its response, and the two-way channel is never used. It has costs, though:

- **No backpressure.** Workers push every column into an unbounded sink, however slowly the browser reads. The browser's
  `WebSocket` can't slow the sender down either; `WebSocketStream` can, but only Chrome has it. This is why the heap
  needs gigabytes.
- **No cancellation.** Closing the socket leaves the queued columns in the pool, and the next render waits behind them.
- **A hand-made protocol.** Leading-comma control messages, `,close`, and counting pixels to know when a render is done.
  HTTP already has status codes, headers, abort and end of body.

## How it was measured

- **Machine:** 16 hardware threads, 125 GB RAM, everything on localhost.
- **Server:** JDK 25 (Azul 25.0.4.1), running the packaged jar, so C2 was on. `spring-boot:run` turns it off and computes
  more slowly.
- **Browsers:** headless Chrome 159 and Firefox 162. The "today" numbers use the real page and the real `main.js`.
- **View:** the default Mandelbrot view and palette, unless stated otherwise.
- **Prototype worker:** a copy of the `PRIMITIVE` arithmetic that writes a `byte[]` instead of text.
- **Same image:** every variant, the server's PNG included, gave the same SHA-256 of its RGBA pixels as today's text
  format, at 2560×1440 and at 7680×4320.

## Baseline: today's app in a real browser

The previous analysis only had a Java test client, and guessed that the browser would be slower. It is faster.

| | Chrome | Firefox |
|---|---|---|
| On screen, 2560×1353 (Firefox 2560×1354) | ~0.9 s | ~0.4–0.5 s |
| Export 7680×4320, until saved | 5.7–5.8 s | 4.9–5.1 s |
| of which parsing the text in JavaScript | 3.5 s | 2.7 s |
| Export 15360×15360, until saved | 46 s | 45 s |
| of which parsing the text in JavaScript | 29 s | 23 s |

The 8K export sends 551 MB of text for a PNG of about 1 MB. At 15360² it is 4.1 GB for a PNG of 3.5–7 MB.

## Transports and payloads

Request to last pixel written in an `ImageData`, without drawing. Medians in ms: 7 runs at 2560×1440, and 3 at
7680×4320, after one discarded run.

| Transport and payload | 2560×1440 Chrome | 2560×1440 Firefox | 8K Chrome | 8K Firefox |
|---|---|---|---|---|
| WebSocket, text (today) | 626 | 417 | 5779 | 4316 |
| WebSocket, binary RGB (3 B/px) | 223 | 176 | 1448 | 1317 |
| WebSocket, binary counts (2 B/px) | 215 | 133 | 1469 | 918 |
| WebSocket, binary palette index (1 B/px) | 200 | 133 | 1186 | 926 |
| HTTP, WebFlux, RGB | 137 | 105 | 1152 | 1042 |
| **HTTP, WebFlux, counts** | **119** | **98** | **1045** | **953** |
| HTTP, WebFlux, palette index | 110 | 99 | 900 | 820 |
| HTTP, Spring MVC + virtual threads, counts | 117 | 118 | 1083 | 956 |
| HTTP, Spring MVC + virtual threads, counts, gzip | 121 | 124 | 936 | 917 |
| HTTP, JDK `HttpServer` + virtual threads, counts | 113 | 117 | 1049 | 1002 |

Computing the 8K image and discarding it takes about 650 ms, so that is the floor.

- **Dropping the text is the biggest gain.** Any binary format gets most of it.
- **HTTP beats the binary WebSocket in Chrome**, and is at least about as fast in Firefox.
- **The server framework doesn't matter.** WebFlux, Tomcat and the JDK's server are within noise of each other.
- **Counts cost little more than palette indexes**, and allow recolouring without a new render (see below).

On screen with the real canvas and drawing included, the count stream over HTTP took 111 ms in Chrome (today 949 ms) and
101 ms in Firefox (today 421 ms).

### Not measured, and why not chosen

- **WebTransport.** In all major browsers since March 2026, but it needs HTTP/3 and TLS, even on localhost, and Reactor
  Netty doesn't expose what it requires. Its strengths are lossy networks and many independent streams; this app has
  neither.
- **Server-Sent Events.** Text only, so it keeps today's main problem.
- **Computing in the browser.** WebGPU shaders only have 32-bit floats, which goes against the deep zoom plans, and it
  would take the work away from Java.
- **Map-style image tiles.** Cacheable, but they lose the left-to-right sweep.

## Cancellation and overlapping renders

How long a 2560×1440 render takes, depending on what else is going on (one run each; pixels received but not decoded):

| | Today, Chrome | Today, Firefox | HTTP, Chrome | HTTP, Firefox |
|---|---|---|---|---|
| Alone | 217 ms | 190 ms | 88 ms | 100 ms |
| Just after abandoning a 15360² render | 6173 ms | 6281 ms | 89 ms | 103 ms |
| While a 15360² render is still streaming | 6402 ms | 8523 ms | 104 ms | 384 ms |

The previous analysis left cancellation alone as "not a goal for a single-user tool" (topic 8). But one user meets it by
moving or zooming away from a large render, so it is worth having. With the design below it needs no code of its own.

## Server memory

| | Peak RSS |
|---|---|
| Today, 15360² over the WebSocket, `-Xmx16g` | 5.5–5.9 GB |
| WebFlux count stream, 8K and 15360², plus a slow client (5 MB/s for 10 s), `-Xmx512m` | 0.55 GB |
| Server-side PNG, 8K and 15360², `-Xmx512m` (Spring MVC) | 0.41 GB |

The 15360² count stream took 4.7 s with `-Xmx512m`, read by curl, and nothing ran out of memory.

## Proposed design

### 1. Pixels

`GET /mandelbrot/pixels?w=…&h=…&re=…&im=…&zoom=…` returns `w × h` little-endian `uint16` iteration counts, column by
column, each from top to bottom.

- The order is fixed, so there are no coordinates and no framing. The position in the body gives `x` and `y`.
- Vertical slices and the left-to-right sweep stay as they are.
- The view (`re`, `im`, `zoom`, `viewId`, …) goes in response headers, as strings, so `CONSTRAINTS.md` still holds.
- Errors such as `too-large` become HTTP status codes.
- The client reads with `fetch` and cancels with an `AbortController`. Chunks end anywhere, even in the middle of a count,
  so the reader has to carry a leftover byte over to the next chunk.

Only a limited window of columns is computed ahead of the client. In WebFlux that is one operator:

```java
Flux.range(0, width)
        .flatMapSequential(
                x -> Mono.fromCallable(() -> column(x)).subscribeOn(scheduler),
                256, 1) // at most 256 columns in flight
        .map(bufferFactory::wrap);
```

The same in plain Java, which would keep Reactor out of `engine/`:

```java
final Deque<Future<byte[]>> window = new ArrayDeque<>();
for (int x = 0; x < width; x++) {
    if (window.size() == 256) {
        out.write(window.remove().get()); // waits for a slow client; throws once the client has gone
    }
    final int column = x;
    window.add(pool.submit(() -> column(column)));
}
while (!window.isEmpty()) {
    out.write(window.remove().get());
}
```

WebFlux can host the second form through `DataBufferUtils.outputStreamPublisher`. Both gave the same bytes at the same
speed (8K in about 0.7 s with curl). The window is what gives backpressure and cancellation: in the plain Java form, a
client that left a 15360-column render after 5 MB stopped it at 420 columns.

### 2. Palette

`GET /mandelbrot/palette?colour=…&shift=…&amplify=…` returns 501 RGBA colours, one per iteration count from 0 to 500.

- The browser only looks colours up. `ColorScheme`, shift and amplify stay in Java alone, which removes the drawback the
  previous analysis saw in sending counts (the palette logic existing twice).
- Recolouring 2560×1440 from counts already in the browser took 7 ms, and 8K 62–66 ms. Colour, shift and amp could follow
  the inputs live, with no new render.
- The browser has to keep the counts of the image on screen, 2 bytes per pixel.

### 3. Export

`GET /mandelbrot/image.png?…` renders and encodes the PNG on the server.

- The palette has 256 entries, so an indexed PNG (1 byte per pixel before compression) is lossless.
- PNG is stored by rows, so an export is cut into bands of rows, not columns. Nobody watches it fill in, so the sweep
  doesn't matter here.
- Each worker renders and deflates its own band (16 rows in the prototype) and ends it with `SYNC_FLUSH`. The bands are
  written in order as `IDAT` chunks, through the same kind of window. The Adler-32 checksum is updated as they are written.
- The browser no longer needs the `ImageData` (944 MB at 15360²) or its own PNG encoding.
- For the progress bar, the client can count `IDAT` chunks as they arrive. This was not prototyped.

| | Today, Chrome / Firefox | Server PNG |
|---|---|---|
| 7680×4320 | 5.7 / 4.9 s | 0.68 / 0.66 s, fetched as a blob in the browser |
| 15360×15360 | 46 / 45 s | 4.7 s, with curl |

The default view compresses unusually well, so three other views were tried at 8K, with curl:

| View | Compute only | PNG | PNG size | Counts, raw | Counts, gzip |
|---|---|---|---|---|---|
| Default | 0.65 s | 0.66 s | 0.6 MB | 66 MB | 1.6 MB |
| Seahorse valley, zoom 1e-2 | 3.17 s | 3.23 s | 2.9 MB | 66 MB | 5.3 MB |
| Seahorse valley, zoom 2e-5 | 1.74 s | 1.87 s | 7.4 MB | 66 MB | 14.4 MB |
| Entirely inside the set | 6.14 s | 6.23 s | 0.05 MB | 66 MB | 0.3 MB |

Encoding adds at most 0.13 s.

## What to leave alone

- **WebFlux.** Without the WebSocket, Spring MVC with virtual threads (JDK 21+) would be simpler to read, but not faster.
  It can be a separate decision, later. (Revised in "Further JDK-only details".)
- **Compressing the count stream.** Nearly free, but only useful when the browser is on another machine.

## What becomes the bottleneck

Compute. An 8K view entirely inside the set takes 6.1 s, almost all of it iterating to the 500 cap. Skipping interior
points (topic 10: cardioid and bulb test, periodicity detection) is the next real speed-up.

## Order of work

Revised in "Further JDK-only details".

1. Pixels and palette for Mandelbrot, next to the WebSocket, so both can be compared on the same view.
2. Server-side PNG export.
3. The other fractals. They also colour from an iteration count, so the format fits. `RandomPixel*` has no counts, and
   needs RGB or its own small format.
4. Remove the WebSocket code, shrink the heap in `pom.xml`, and update `CLAUDE.md` and `CONSTRAINTS.md`.

Separately: open-source support for Spring Boot 3.5 ended in June 2026. The project is on 3.5.7; the last free release is
3.5.16, and 4.1 is the newer line.

## Further JDK-only details

Added after the analysis above, to limit the number of dependencies. The HTTP design doesn't need Spring: the JDK's own
server, `com.sun.net.httpserver`, can serve it. For a tool one person runs locally, this is now the preferred end state,
in place of "keep Spring and WebFlux".

It is a supported, documented part of the JDK (module `jdk.httpserver`), despite the `com.sun` name. It has no WebSocket
support, so it can only take over once the WebSocket is gone.

### What it looks like

A handler writes to a blocking `OutputStream`. The plain Java window loop from "Proposed design" then gives backpressure
and cancellation without Reactor:

```java
final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 8080), 0);
server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
server.createContext("/mandelbrot/pixels", exchange -> {
    try (exchange) {
        exchange.sendResponseHeaders(200, 2L * width * height);
        renderer.writeTo(exchange.getResponseBody());
    }
});
server.start();
```

### Measured

A small server with no dependencies, on the same machine and JDK: pixels, palette, size checks and 404s. It had no real
pages, PNG, or move and zoom. Its pixel stream was byte for byte the same as the other HTTP prototypes'.

| | Spring | JDK only |
|---|---|---|
| Third-party jars at runtime | 52 | 0 |
| Jar size | 25 MB | 11 KB, before the pages and the other fractals |
| JVM start to ready | 3.1 s | 0.07 s |
| 8K count stream, curl | ~0.7 s (WebFlux prototype) | ~0.67 s |
| 15360² count stream, curl | 4.7 s (WebFlux prototype) | 4.6 s |
| Columns submitted when the client leaves a 15360² render after 5 MB | all 15360 (today's app queues them up front) | 618 |

The browser timings for this server are in "Transports and payloads" (JDK `HttpServer`).

### What replaces Spring

| Today | JDK only |
|---|---|
| Routing, 6 pages | One `createContext` per path |
| Thymeleaf | String replacement: the templates only insert the CSS, the JS, and a few default and limit values |
| SLF4J, in 12 files (5 of them in `engine/`) | `System.Logger` |
| `fractal.log-iteration-counts` in `application.properties` | A system property |
| `spring-boot:run` and the runnable jar | `java -jar`, with the main class set by Maven's jar plugin |

Maven still downloads its own build plugins, and JUnit would be a test-only dependency. Moving off Spring Boot 3.5, which
is out of open-source support, would no longer be needed.

### Catches

- **Its documentation calls it a simple server**, for "local testing, development, and debugging", and not full-featured.
  That suits one user on localhost. Don't expose it directly to the internet.
- **HTTP/1.1 only.** Enough for one render and perhaps one export at a time.
- **Paths match by prefix.** `/` also receives every unknown path, so a handler has to compare the full path and answer 404.
- **An executor must be set.** Without one, requests are handled one at a time, so a render blocks everything else.
- **Query parsing and error responses** are written by hand.
- **Virtual threads need Java 21**, and `pom.xml` targets 17. Either raise it, or use `Executors.newCachedThreadPool()`,
  which is enough for one user.

### Effect on the order of work

1. Write the pixel, palette and PNG code in `engine/` against a plain `OutputStream`, with no framework types.
2. Serve it from the current Spring app through `DataBufferUtils.outputStreamPublisher`, next to the WebSocket, and
   compare both on the same view.
3. Move the other fractals and the random-pixel demo over, then remove the WebSocket.
4. Replace Spring with the JDK server, as a small, separate change.

## Implementation notes

Written after the JDK-only path was built, later on the same day. The sections above are the analysis as it was before,
and are left as they were; where they differ from this one, this one is right. `CLAUDE.md` describes how the code works.
This section is about what was learned, and what to know before going further, or back.

### What exists

Both approaches run side by side, with every page in both: the WebSocket on port 8080, and the JDK server on port 8081.
Neither uses the other's client files. The JDK server also runs alone, with no jars.

The order of work above was not followed. The code went straight onto the JDK server, started by Spring on a port of its
own (`JdkServerConfig`), instead of into WebFlux through `outputStreamPublisher`. That left the original untouched, and
skipped a step that would have been thrown away.

### Results

Real pages in headless Chrome and Firefox, at about 2560×1253 (2560×1353 for Mandelbrot), default views, WebSocket → HTTP:

| | On screen, Chrome | On screen, Firefox | 8K export, Chrome | 8K export, Firefox |
|---|---|---|---|---|
| Mandelbrot (`Primitive` in both) | 972 → 132 ms | 431 → 151 ms | 5.8 → 0.67 s | 4.8 → 0.69 s |
| Julia | 984 → 88 ms | 419 → 124 ms | 6.2 → 0.28 s | 5.2 → 0.29 s |
| Squared-Divided | 1170 → 280 ms | 491 → 294 ms | 7.2 → 2.6 s | 5.3 → 2.6 s |
| Multiplied-Exponent | 3982 → 3695 ms | not compared | not compared | not compared |
| Randomized | 1095 → 117 ms | 639 → 119 ms | no export | no export |

- **Only the Mandelbrot and Randomized rows compare the transports alone.** The other fractals' workers still use
  `DoubleComplex` on the WebSocket path, and plain `double`s on the new one. On one thread, that alone made Julia 3.4×
  and Squared-Divided 1.8× faster, and Multiplied-Exponent about 5%.
- **Multiplied-Exponent is all compute** (`exp`, `sin` and `cos` in every step). Its 8K export takes about 37 s on the
  server, whatever the transport. It was measured before its constant was corrected to 0.5444 - 0.0622i.
- **Changing the Mandelbrot colours** went from a full render (947 / 423 ms) to fetching a palette and colouring again
  (40 / 15 ms). That is fast enough to follow the inputs live, so the new page has no "apply" button.
- **Abandoning a 15360² Randomized render** delayed the next on-screen one by 30 s in Chrome and 13 s in Firefox (one run
  each). On the new path it took as long as any other: 0.11 and 0.15 s.

The new path draws the same image. Coordinates, view ids, pixels and exported PNGs were identical to the WebSocket path's
in 30 views of each fractal, and in 23 of Mandelbrot with random colours, shifts and amps, in both modes.

### What the analysis missed

- **A cut-off PNG can look complete.** The PNG's length isn't known in advance, so it is sent in chunks, and closing the
  `HttpExchange` ends such a response normally, even halfway through an image. So `JdkServer.route` closes it only on
  success and otherwise lets the exception through, which drops the connection. The client also checks that the PNG's last
  chunk arrived. The pixel stream has a known length, so the browser notices by itself.
- **Live colours need one palette request at a time.** Dragging in a colour picker changes the colour faster than palettes
  arrive. Throwing away every outdated palette would freeze the image until the drag ends. `recolour` paints each palette
  that arrives, and goes round again until it has the latest.
- **Cancelling stops new work, not work already started.** Each thread finishes the column or band it is on. In the slowest
  case, a 15360² Multiplied-Exponent export, that took about 4 s. Checking for interruption in the row loop would
  shorten it.
- **SLF4J hides in `engine/`.** `MandelbrotFractalContext` logs through it, so it can't load without the jars, and the new
  path has `MandelbrotViewContext` instead. A new `engine/` class used by `jdk/` has to avoid it as well. The compiler
  doesn't notice, because the jars are there when it runs; only running the server alone does.

### Limits built into the formats

- **At most 65534 iterations.** A count is an unsigned 16 bit number, and the client uses 0xffff for "never rendered"
  (`NO_COUNT`). Enough for the current cap of 500, and for a much higher one.
- **Whole counts only.** Smooth colouring needs fractions, for example 32 bit floats, and then a table with one colour per
  count no longer works either.
- **At most 256 colours in an export.** The PNG is indexed, which is lossless only because a `ColorScheme` has 256 entries.
  More colours need an RGB PNG.
- **The view has to fit in the URL.** The JDK server accepts 384 KB of request headers by default, including the request
  line, so there is room for a great many digits. This takes the place of the 64 KB frame limit in `CONSTRAINTS.md`.
- **Deep zoom needs the same work as before.** The view travels as strings and is sent back unchanged, so the protocol is
  ready. But both paths share the `*Context` classes, which hold `double`s. A new representation would be another
  `FractalRenderer`, plus a context in that representation.

### Not done

- **Automated tests.** All the checks were done with temporary scripts, which are not in the repo. The most useful ones to
  add: the renderers' counts against the `DoubleComplex` arithmetic, a PNG decoded and compared with the counts, and an
  `OrderedStreamer` whose output fails halfway. Compare counts, not only colours: Squared-Divided's default palette
  shows just two reds, so wrong counts can look right.
- **An on-screen render during a slow export was not measured.** They share one pool, and up to 32 bands of the export are
  queued ahead of it. For a slow formula that can be seconds. Smaller bands, a smaller window (`PngStreamer`), or a pool
  for each would help.
- **The iteration counts log** (`fractal.log-iteration-counts`) has no equivalent. The browser has every count, so a
  histogram on the page would be more useful than a log.
- **A real colour picker.** Dragging was only simulated. Some systems' pickers may report a colour only once it is confirmed.
- **Use by others.** The server listens on this machine only, with no TLS, no login and no limit on renders. All of that
  has to be decided before opening it up. On a real network, gzip on the pixel stream becomes worth it as well.

### If the JDK-only path is kept

What has to happen to remove Spring. Steps 1 and 2 were tried in a scratch copy: what is left compiles with plain `javac`
and no jars, into a jar of 55 KB that serves every page.

1. Delete `handler/`, `controller/`, `configuration/`, `FractalApplication`, `templates/`, `static/` and
   `application.properties`, and the `*Master`, `*Worker`, `WorkPublisher` and `MandelbrotFractalContext` classes in `engine/`.
2. Before that, move what is still needed out of them. `Statics` takes `MAX_SHIFT` and `MAX_AMPLIFY` from
   `MandelbrotFractalWorker`, the contexts take `translateDouble` from `AbstractFractalWorker`, and some comments in the new
   classes point to the workers.
3. Drop `maxEncodedPixelLength` from the contexts, and the text encoding from `Statics`.
4. In `pom.xml`, remove the Spring parent and dependencies and the 16 GB heap, and set the compiler release and the jar's
   main class. A 15360² Julia export ran with `-Xmx256m`.
5. Decide on the port, and update `README.md`, `CLAUDE.md` and `CONSTRAINTS.md`, which describe the WebSocket.

### If it is dropped

Delete `jdk/`, `resources/jdk/`, `JdkServerConfig`, and the `engine/` classes only they use: `*Renderer`, `FractalPalette`,
`OrderedStreamer`, `PngStreamer` and `MandelbrotViewContext`. The WebSocket path doesn't depend on any of them: without them,
it still compiled in a scratch copy.

Three ideas are worth keeping without the rest:

- binary columns instead of text, which is most of the speed
- counts plus a palette from the server, for instant colours
- the PNG made by the server, which also works from a WebFlux controller

### When to look at this again

- **The server has to send things nobody asked for**, such as a render shared live between several people. That is what a
  WebSocket is for, and plain HTTP isn't.
- **Many small renders at once**, such as map-style tiles. Browsers open about 6 HTTP/1.1 connections per server, and the
  JDK server has no HTTP/2.
- **Public or multi-user hosting.** The JDK describes its server as meant for testing and development. The same `engine/`
  code can be served by Jetty, Tomcat or Spring MVC, since it only needs an `OutputStream`.
- **WebTransport in the JDK or in a mainstream Java server.** Even then, it only pays off on lossy networks.

### For whoever measures again

- **Use real browsers.** The Java test client was slower than both, and pointed to the wrong bottleneck. Chrome and Firefox
  also differ by a factor of two on the text format.
- **Wait for warm-up.** The first few renders after a start are slower; they were discarded.
- **Use the packaged jar, or `java -cp`.** `spring-boot:run` turns C2 off, and so understates compute speed on both paths.
- **Don't run `mvnw clean` or `compile` under a server started from `target/classes`**, because it loads classes as it
  needs them.

## Limits of these numbers

These are about the prototypes in the analysis, not the implementation.

- One machine, localhost, headless browsers. Drawing may cost differently with a real display and GPU.
- Few runs per case, and one for each overlap figure and for each 15360² browser export. The large gaps are clear;
  differences of 10–20% are not.
- The PNG and gzip prototypes ran on Spring MVC, not WebFlux. The response headers for the view were not prototyped.
- The prototypes rendered Mandelbrot only, without the move and zoom requests.

## Sources

- [WebTransport is now Baseline](https://webrtc.ventures/2026/04/webtransport-is-now-baseline-what-it-means-for-real-time-media/)
  and [MDN: WebTransport API](https://developer.mozilla.org/docs/Web/API/WebTransport_API)
- [Atmosphere: WebTransport over HTTP/3](https://atmosphere.github.io/docs/reference/webtransport), on Reactor Netty
- [Chrome: WebSocketStream](https://developer.chrome.com/docs/capabilities/web-apis/websocketstream), on backpressure
- [Spring Boot 3.5.16](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/) and
  [Spring Boot 3.5 end of life](https://blog.codercops.com/blog/spring-boot-3-5-end-of-life-upgrade-to-4-1-2026)
