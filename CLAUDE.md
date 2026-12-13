# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

fojFractal: a Spring Boot (WebFlux + Thymeleaf) web app that computes complex fractals on the server and streams the pixels over a WebSocket to a browser canvas. No database, no frontend build.

## Commands

Requires JDK 21+ (virtual threads). If the default `java` is older, set `JAVA_HOME` (e.g. to a JDK under `~/.jdks/`).

```
./mvnw spring-boot:run                      # serve at http://localhost:8080
./mvnw package                              # build target/fractal-0.0.1-SNAPSHOT.jar
./mvnw test                                 # all tests
./mvnw test -Dtest=ClassName#methodName     # single test
```

There are currently no tests (no `src/test`), though `spring-boot-starter-test` and `reactor-test` are already dependencies. No linter is configured.

`spring-boot:run` starts the app in its own JVM, so `MAVEN_OPTS` does not size it. Its heap comes from `spring-boot.run.jvmArguments` in `pom.xml` (`-Xms2g -Xmx16g`, enough for the largest render: a 15360 x 15360 image keeps up to ~4.5 GB live). Override it with `-Dspring-boot.run.jvmArguments="..."`. When running the jar, pass the same flags: `java -Xms2g -Xmx16g -jar target/fractal-0.0.1-SNAPSHOT.jar`.

## Git

Commit directly to `master`. Don't create branches.

Run from the repo root, including when running the jar: `WebController` reads `main.css` and `main.js` from `src/main/resources/static/...` relative to the working directory and inlines them into each page. Elsewhere, pages still return 200 but have no JS or CSS. The files are re-read on every request, so edits to them show up on browser refresh without a restart.

## Architecture

Request flow for one image:

1. `WebController` serves a template per fractal. Each template sets `_url` (hardcoded to `ws://localhost:8080/<name>-ws`) before the inlined, shared `main.js`.
2. `main.js` opens a new WebSocket per generation and sends the canvas size plus optional navigation state.
3. `WebConfig` maps the `-ws` path to a handler. The handler (`handler/`) parses the message, builds a `*Context` (viewport, constant), and constructs a `*Master`.
4. Constructing the `*Master` starts the work: it submits one `*Worker` per pixel column to the handler's fixed thread pool and returns immediately. The handler then replies with the `state` message.
5. Each worker publishes its whole column as one string through `WorkPublisher`. `SinkPublisher` implements it with a lock around the Reactor sink, because workers emit from many threads. `engine/` has no dependency on Spring or Reactor; keep that boundary at `WorkPublisher`.

The server keeps no view state. The client stores the origin and zoom from the last `state` message and sends them back for the next move or zoom. Closing the socket does not cancel queued work.

`AbstractStreamHandler` rejects any request whose width or height is not positive or exceeds `Statics.MAX_WIDTH` / `Statics.MAX_HEIGHT` (15360 x 15360). `WebController` passes the same limits to the templates as the `max` of the export size inputs.

The "download at size" export in `main.js` renders the current view at any size up to that limit. It uses its own WebSocket and an off-screen `ImageData`, so the on-screen canvas and controls are unaffected. It shows progress in the menu and the tab title, then saves `<name>-<viewId>-<width>x<height>.png`. `viewId` is a short SHA-256 of the view's coordinates, logged by `AbstractStreamHandler` next to them.

`fractal.log-iteration-counts` in `application.properties` (default `false`) makes the Mandelbrot context count pixels per iteration count and log them when a render finishes, to help pick a shift and amplify. `WebConfig` reads it and passes it down through the handler, so `engine/` stays free of Spring. Leave it off when measuring performance: every pixel updates one shared `ConcurrentHashMap`.

"save" and "load" (Mandelbrot page only) write and read a JSON file holding the view on screen and its applied palette (`version`, `fractal`, `re`, `im`, `zoom`, `colour`, `shift`, `amplify`, plus `width`, `height`, `viewId` and `saved` for reference). Every value is a string, passed through unchanged, so precision is never lost in the browser (see `CONSTRAINTS.md`). A load renders at the current canvas size using the existing `view` request. Raise `STATE_VERSION` in `main.js` when the format changes incompatibly.

### WebSocket protocol

Comma-delimited text, encoded and parsed by hand on both sides (`Statics`, `AbstractStreamHandler`, `AbstractFractalMaster.getEncodedState`, `main.js`), so change them together.

- Client to server: `width,height,` followed by nothing, `move,shiftX,shiftY,re,im,zoom`, `two-zoom-in,re,im,zoom`, `two-zoom-out,re,im,zoom` or `view,re,im,zoom` (the given view at the requested size, used by the export). The Mandelbrot page then appends `,colour,#rrggbb`, `,shift,n`, `,amplify,x` and `,mode,Primitive` (or `DoubleComplex`); each is optional and has a server default (`Primitive` for the mode). `mode` picks how `MandelbrotFractalWorker` represents complex numbers (`MandelbrotMode`), so that representations can be compared on the same view. Also `,close` and `,ping`.
- Server to client: a leading comma marks a control message (`,state,minRe,minIm,maxRe,maxIm,zoom,viewId,`, `,too-large,maxWidth,maxHeight`, `,bad-size`, `,error`, ...). Anything else is pixel data, as repeating `x,y,rrggbb,` groups. The client writes them to an in-memory `ImageData` (`_image`), in any order, and copies it to the canvas at most once per frame.

The client closes the socket once it has received `width * height` pixels.

### The JDK-only path (under evaluation)

A second approach runs beside the one above, to compare them: plain HTTP instead of a WebSocket, on the JDK's own `HttpServer`, at http://localhost:8081 (the original stays at http://localhost:8080). It has every page the original has. The reasons are in `2026-12-13_1256-transport-analysis.md`. The two share no client files; leave the original path unchanged while they are being compared.

- `jdk/JdkServer` holds the routes and the HTTP plumbing. `jdk/` must not depend on Spring, Reactor or SLF4J (it logs through `System.Logger`), and neither may the `engine/` classes it uses, so it also runs alone, after a build: `java -cp target/classes foj.fractal.jdk.JdkServer`.
- `configuration/JdkServerConfig` is the only link to Spring: it starts and stops the `JdkServer` with the application. If the port is taken, it logs a warning and the rest still starts. `fractal.jdk-port` changes the port.
- `engine/OrderedStreamer` renders parts of an image on a pool and writes them in order, with a limited number ahead of the client. That window is what gives backpressure and cancellation.
- A handler that fails after its response has started must let the exception through, not close the exchange: closing ends a response of unknown length normally, so a cut-off PNG would look complete (see `JdkServer.route`).
- `resources/jdk/` holds its pages (`fractal.html` is shared by all the fractals except Mandelbrot), JS and CSS. Like the originals, they are re-read on every request when run from the repo root; elsewhere they come from the classpath.

Each fractal answers, below its own path (`FractalEndpoints`):

- `pixels?width&height`: iteration counts, unsigned 16 bit, low byte first, column by column, with no framing. `FractalRenderer.renderColumn` writes them and `countWriter` in `main.js` reads them, so change them together.
- `palette`: the colour of each iteration count, RGBA. The colour logic stays in Java (`FractalPalette`); the browser only looks colours up.
- `image.png?width&height`: the export, rendered and compressed in parallel bands of rows (`PngStreamer`). The page counts the PNG's chunks to show progress.

`pixels` and `image.png` render the starting view, or take `action` (`view`, `move`, `two-zoom-in`, `two-zoom-out`) with `re`, `im`, `zoom` (and `shiftX`, `shiftY` for `move`). The view rendered comes back in `View-*` headers, with the same `viewId` as the original. Mandelbrot also takes `colour`, `shift` and `amplify` (`palette`, `image.png`) and `mode` (`pixels`, `image.png`), all optional; see `MandelbrotParams`. Bad parameters get a 400 with the reason. `/randomized/pixels` has no counts, and sends 3 bytes per pixel (red, green, blue) instead.

The page keeps the iteration counts of the image on screen (`_counts` in `main.js`), so the Mandelbrot page has no "apply" button: every change of the colour, shift or amp fetches a new palette and colours the image again, live, without rendering (`recolour`). Saved states have the same format as the original's, so files load in both.

Mandelbrot uses `MandelbrotViewContext` here, not `MandelbrotFractalContext`, which logs through SLF4J. `fractal.log-iteration-counts` has no effect on this path.

To add a fractal here: a `FractalRenderer` with its formula, a `*Context` for its starting view and constant (shared with the original path), a `fractal(...)` line in `JdkServer`, and a link in `resources/jdk/index.html`.

### Adding a fractal (original path)

Each fractal is a parallel set of near-identical classes; the duplication is the existing pattern. Add a `*Context`, `*Master` and `*Worker` in `engine/` and a `*Handler` in `handler/`, then register the handler in `WebConfig`, add a route in `WebController`, add a template, and link it from `index.html`. The classes mostly differ in the iteration formula in the worker and the origin/constant in the context. `RandomPixel*` is a simpler demo that does not use the abstract base classes.
