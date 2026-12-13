# Constraints

Size and precision limits that matter if render parameters (coordinates, zoom, shift, amp) grow beyond what a
`double` can represent, for example as strings parsed into Java `BigDecimal` or a custom scheme on the server.

## Summary

- The client can carry arbitrarily large or precise values, as long as it keeps them as strings and never does
  arithmetic on them. It already does this for coordinates and zoom.
- The tightest limit is on the server: the JDK's `HttpServer` accepts about 384 KB of request headers, including the URL.
- For saving and loading, a URL fragment holds hundreds to thousands of digits comfortably. Beyond that, a PNG text
  chunk or a JSON file has no practical limit.

## HTTP requests

Every parameter travels in the URL of a `GET` request.

### Browser (`fetch`)

- The standards set no maximum URL length. Chrome's is about 2 MB, above the server's.

### Server (the JDK's `HttpServer`)

- The request line and headers together are limited to **393216 bytes (384 KB)** by default. Beyond that, the server drops
  the connection without an answer. Measured: a coordinate of 380,000 digits is accepted, one of 400,000 is not.
- To raise it, start Java with `-Dsun.net.httpserver.maxReqHeaderSize=<bytes>`.
- The view comes back in response headers, where browsers have limits of their own (Chrome's should be 256 KB for all the headers
  together; not measured). That only starts to matter once the server sends more digits than a `double` has.
- A `POST` body has none of these limits, if parameters ever outgrow the URL.

## Numbers in JavaScript

- `Number` is an IEEE 754 64-bit double, the same as Java's `double`: about 15 to 17 significant digits.
- `BigInt` holds arbitrarily large integers, but has no fractional part.
- JavaScript has no built-in arbitrary-precision decimal type; a TC39 proposal for one has not shipped. Decimal
  arithmetic would need a library, or a scaled `BigInt` scheme.
- The simplest approach: the server does all the arithmetic, and the client only stores the strings it receives and
  sends them back unchanged.

## Current state of `main.js`

### Coordinates and zoom are already precision-safe

- `_view` holds the raw strings from the `View-*` response headers (`readView`).
- They are displayed as received, and sent back verbatim in the move, zoom, re-render and export requests (`viewParams`).
  Nothing parses them into numbers.

### Shift and amp are not

- Both are normalised with `String(Number(...))`, which rounds to a double.
- Both use `<input type="number">`, whose `min`, `max` and `step` validation is done with doubles.
- To support large or high-precision values, they would need text inputs with custom validation.

## Storage for saving and loading a render

| Where | Practical limit | Notes |
|-------|-----------------|-------|
| URL fragment (`#...`) | About 2 MB in Chrome | Never sent to the server, so server header limits don't apply. The address bar shows only the start of a long URL, but bookmarks keep all of it. Links of thousands of characters are awkward to paste into chat or email. |
| `localStorage` | About 5 MB per origin | Stays in one browser on one machine. |
| PNG `tEXt` / `iTXt` chunk | About 2 GB per chunk | Format limit is 2^31 - 1 bytes. Each exported image becomes its own save file. |
| JSON file (download / file picker) | Effectively none | Same idea as the PNG chunk, without the image. |

## Canvas size

A saved view is an origin and a zoom. The visible region also depends on the canvas width and height, so loading a
view in a window of a different size or shape shows the same spot, cropped or widened differently. Store the canvas
size too if loads must match exactly.
