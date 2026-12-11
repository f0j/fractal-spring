# Constraints

Size and precision limits that matter if render parameters (coordinates, zoom, shift, amp) grow beyond what a
`double` can represent, for example as strings parsed into Java `BigDecimal` or a custom scheme on the server.

## Summary

- The client can carry arbitrarily large or precise values, as long as it keeps them as strings and never does
  arithmetic on them. It already does this for coordinates and zoom.
- The tightest limit is on the server: Reactor Netty rejects incoming WebSocket frames over 64 KB by default.
- For saving and loading, a URL fragment holds hundreds to thousands of digits comfortably. Beyond that, a PNG text
  chunk or a JSON file has no practical limit.

## WebSocket

### Browser (`WebSocket.send`)

- The WebSocket standard sets no maximum message size.
- `send()` queues the data, and `bufferedAmount` reports how much is still waiting. A browser may close the
  connection if that queue overflows, but its limits are far above anything parameters need. Firefox, for example,
  defaults to a 2 GB maximum message (`network.websocket.max-message-size`).

### Server (Spring WebFlux on Reactor Netty)

- Reactor Netty's default `maxFramePayloadLength` is **65536 bytes (64 KB)** per incoming frame. Larger messages
  from the client fail.
- The app does not configure this today (no `RequestUpgradeStrategy` or `WebSocketService` bean in `WebConfig`).
- To raise it, register a `ReactorNettyRequestUpgradeStrategy` built with
  `WebsocketServerSpec.builder().maxFramePayloadLength(...)`.
- Even the default allows tens of thousands of digits per message.

## Numbers in JavaScript

- `Number` is an IEEE 754 64-bit double, the same as Java's `double`: about 15 to 17 significant digits.
- `BigInt` holds arbitrarily large integers, but has no fractional part.
- JavaScript has no built-in arbitrary-precision decimal type; a TC39 proposal for one has not shipped. Decimal
  arithmetic would need a library, or a scaled `BigInt` scheme.
- The simplest approach: the server does all the arithmetic, and the client only stores the strings it receives and
  sends them back unchanged.

## Current state of `main.js`

### Coordinates and zoom are already precision-safe

- `_minRe`, `_minIm`, `_maxRe`, `_maxIm` and `_zoomed` are the raw strings from splitting the `state` message
  (`main.js:182-186`).
- They are displayed as received, and sent back verbatim in the move, zoom, apply and export requests. Nothing
  parses them into numbers.
- The one exception is the display fallback `_zoomed = 1.0` when it is empty.

### Shift and amp are not

- Both are normalised with `String(Number(...))`, which rounds to a double.
- Both use `<input type="number">`, whose `min`, `max` and `step` validation is done with doubles.
- The pending-edit cue (`markPending`) compares values in that same `String(Number(...))` form.
- To support large or high-precision values, they would need text inputs with custom validation, and a different
  comparison for the cue.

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
