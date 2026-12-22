# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

fojFractal: a Java web app that computes complex fractals on the server and streams them over plain HTTP to a browser canvas. It uses nothing but the JDK (its own `HttpServer`): no framework, no dependencies, no build tool, no database, no frontend build.

It used to be a Spring WebFlux app that sent pixels as text over a WebSocket. Commit `9c02c85` is the last one with both, side by side. `2026-12-13_1256-transport-analysis.md` explains the change, with measurements.

## Commands

Requires JDK 25 (22 is the minimum, for running several source files directly). If the default `java` is older, use the full path of a newer one, e.g. under `~/.jdks/`. An older one fails with "package foj.fractal.engine does not exist" or similar.

There is no build tool and no build step. From the repo root:

```
java src/main/java/foj/fractal/jdk/JdkServer.java                       # compile in memory and serve at http://localhost:8080
java -Dfractal.port=8081 src/main/java/foj/fractal/jdk/JdkServer.java   # on another port
```

To hand the application to someone as a single file, which runs from any directory:

```
javac -d build --source-path src/main/java src/main/java/foj/fractal/jdk/JdkServer.java
jar --create --file fractal.jar --main-class foj.fractal.jdk.JdkServer -C build . -C src/main/resources .
java -jar fractal.jar
```

Both only compile the classes that `JdkServer` uses, directly or not. To check every file: `javac -d build $(find src/main/java -name '*.java')`.

`out/` is IntelliJ IDEA's output directory, so keep the jar's classes out of it. `README.md` has the IDE setup.

There are no tests. No linter is configured.

No heap settings are needed: the largest image (15360 x 15360) renders with `-Xmx256m`.

Run from the repo root, pages, JS and CSS are read from `src/main/resources/jdk` on every request, so edits show up on browser refresh without a restart. Anywhere else, they come from the jar. Java changes need a restart.

## Git

Commit directly to `master`. Don't create branches.

## Architecture

- `jdk/` is the web side. `JdkServer` holds `main`, the routes and the HTTP plumbing. It listens on this machine only. Each request has a virtual thread, which mostly waits; rendering happens on one fixed pool of platform threads.
- `engine/` computes. It knows nothing about HTTP: its boundary is an `OutputStream` or a function that writes bytes. Log with `System.Logger`.
- `resources/jdk/` holds the pages, JS and CSS. `fractal.html` is shared by all the fractals except Mandelbrot, `main.js` by every page except the home page. `ResourceHandler` replaces `${name}` in them.

Request flow for one image:

1. `main.js` sends one `GET` per render, with the canvas size and, after the first, the view and what to do with it. A new render aborts the previous request.
2. `FractalEndpoints` reads the query into a `*Context` (viewport, constant) and makes a `FractalRenderer` (formula).
3. `OrderedStreamer` renders the columns on the pool and writes them in order, with a limited number ahead of the client. That window is what gives backpressure and cancellation: a slow client slows the rendering down, and one that leaves ends it.
4. `main.js` colours the counts as they arrive, writes them to an in-memory `ImageData` (`_image`), and copies it to the canvas at most once per frame.

The server keeps no view state. The client stores the view from the last response's headers and sends it back, as the strings it received, for the next move or zoom (see `CONSTRAINTS.md`).

A handler that fails after its response has started must let the exception through, not close the exchange: closing ends a response of unknown length normally, so a cut-off PNG would look complete (see `JdkServer.route`).

### HTTP endpoints

Below each fractal's path:

- `pixels?width&height`: iteration counts, unsigned 16 bit, low byte first, column by column, with no framing. `FractalRenderer.renderColumn` writes them and `countWriter` in `main.js` reads them, so change them together.
- `palette`: the colour of each iteration count, RGBA. The colour logic stays in Java (`FractalPalette`); the browser only looks colours up.
- `image.png?width&height`: the "download at size" export, rendered and compressed in parallel bands of rows (`PngStreamer`). The page counts the PNG's chunks to show progress, then saves `<name>-<viewId>-<width>x<height>.png`.

`pixels` and `image.png` render the starting view, or take `action` (`view`, `move`, `two-zoom-in`, `two-zoom-out`) with `re`, `im`, `zoom` (and `shiftX`, `shiftY` for `move`). The view rendered comes back in `View-*` headers. `View-Id` is a short SHA-256 of its coordinates, logged next to them, so a downloaded image can be traced back.

Mandelbrot also takes `colour`, `shift` and `amplify` (`palette`, `image.png`), `mode` (`pixels`, `image.png`) and `iterations` (`pixels`, `palette`, `image.png`, which must agree: the most steps a point gets, 1 to 65534, default 500) and `floor` (`palette`, `image.png`: the count at which the colours start, default 0), all optional; see `MandelbrotParams`. `mode` picks how complex numbers are represented (`MandelbrotMode`), so that representations can be compared on the same view. The colours are spread from `floor` to `iterations` (`FractalPalette`), so a count has a different colour at a different cap, and counts up to the floor get the first colour. `Perturbation` iterates one high-precision (`BigDecimal`) reference orbit, and every pixel as a small `double` offset from it (`MandelbrotPerturbationFractalRenderer`); the view itself is still `double`s.

`/randomized/pixels` has no counts, and sends 3 bytes per pixel (red, green, blue) instead.

Bad parameters get a 400 with the reason as the body. Width and height are limited to `Statics.MAX_WIDTH` / `Statics.MAX_HEIGHT` (15360 x 15360), which the pages also get as the `max` of the export size inputs.

### The Mandelbrot page

- It keeps the iteration counts of the image on screen (`_counts`). Every change of the colour, shift, amp or floor fetches a new palette and colours the image again, live, without rendering (`recolour`).
- `iterations` is read at each render, so changing it renders nothing ("x2" doubles it). "suggest" (`suggest` in `main.js`) sets shift 0 and a floor and amp that spread the image's counts over the palette's detailed part, and advises on the iterations from the counts alone.
- The menu has titled sections (Mandelbrot, Colours, Image, File, a collapsed Advanced) with short always-visible hints. Under the colour inputs, a strip draws the current palette (`drawPaletteStrip`), from the page's opening onwards, so shift and amp can be seen sliding and squeezing it.
- "save view" and "load view" write and read a JSON file holding the view on screen and its colours (`version`, `fractal`, `re`, `im`, `zoom`, `colour`, `shift`, `amplify`, plus `width`, `height`, `viewId` and `saved` for reference). Every value is a string, passed through unchanged, so precision is never lost in the browser. A load renders at the current canvas size. Raise `STATE_VERSION` in `main.js` when the format changes incompatibly.

### Adding a fractal

Add a `*Context` (starting view and constant) and a `FractalRenderer` (formula) in `engine/`, a `fractal(...)` line in `JdkServer`, and a link in `resources/jdk/index.html`. `RandomPixel*` is a simpler demo without a formula or a view.
