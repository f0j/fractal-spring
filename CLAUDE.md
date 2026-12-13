# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

fojFractal: a Spring Boot (WebFlux + Thymeleaf) web app that computes complex fractals on the server and streams the pixels over a WebSocket to a browser canvas. No database, no frontend build.

## Commands

Requires JDK 17+. If the default `java` is older, set `JAVA_HOME` (e.g. to a JDK under `~/.jdks/`).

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

### Adding a fractal

Each fractal is a parallel set of near-identical classes; the duplication is the existing pattern. Add a `*Context`, `*Master` and `*Worker` in `engine/` and a `*Handler` in `handler/`, then register the handler in `WebConfig`, add a route in `WebController`, add a template, and link it from `index.html`. The classes mostly differ in the iteration formula in the worker and the origin/constant in the context. `RandomPixel*` is a simpler demo that does not use the abstract base classes.
