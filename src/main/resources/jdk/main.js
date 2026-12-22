// Shared by every page except the home page. Each render is one HTTP request.
// _name and _format set by the page

const BACKGROUND = "#444444";
const HEADER_FOOTER_HEIGHT = 100;

const _scene = document.getElementById("scene");
// Pages with the floating side menu (Mandelbrot) give the canvas the whole window; the others keep a header and footer.
const _sideMenu = document.getElementById("side-menu");
const _sideMenuToggle = document.getElementById("side-menu-toggle");
const _reservedHeight = _sideMenu ? 0 : HEADER_FOOTER_HEIGHT;
const _scene2d = _scene.getContext("2d", { alpha: false }); // { alpha: false } turns off the transparency to improve paint consistency and performance
// Any control below may be missing: the randomized page has only the "generate" and "download" buttons.
// "center on click": a toggle button on the Mandelbrot page, a checkbox on the others. Both follow _moveOn (see showMove).
const _move = document.getElementById("move");
// The corner button for "center on click" (Mandelbrot page only).
const _quickMove = document.getElementById("quick-move");
const _zoomIn = document.getElementById("zoom-in");
const _zoomOut = document.getElementById("zoom-out");
// Copies of zoom-in and zoom-out that stay on screen when the side menu is hidden (Mandelbrot page only).
const _quickZoomIn = document.getElementById("quick-zoom-in");
const _quickZoomOut = document.getElementById("quick-zoom-out");
const _download = document.getElementById("download");
const _exportWidth = document.getElementById("export-width");
const _exportHeight = document.getElementById("export-height");
const _exportButton = document.getElementById("export");
const _exportProgress = document.getElementById("export-progress");
const _exportStatus = document.getElementById("export-status"); // none on the Mandelbrot page: the bar stands alone
// The on-screen render's progress bar, alone, with its time in the tooltip (Mandelbrot page only; the others show "Progress").
const _renderProgress = document.getElementById("render-progress");
const _colourPicker = document.getElementById("colour");
const _shiftInput = document.getElementById("shift");
const _amplifyInput = document.getElementById("amplify");
// The most steps a point gets before it counts as inside the set (Mandelbrot page only).
const _iterationsInput = document.getElementById("iterations");
// The iteration count at which the colours start (Mandelbrot page only). A colour input: changing it recolours.
const _floorInput = document.getElementById("floor");
// "suggest" fills in the colour inputs from the image on screen, and says what it found in the hint under it (Mandelbrot page only).
const _suggestButton = document.getElementById("suggest");
const _suggestion = document.getElementById("suggestion");
const _saveStateButton = document.getElementById("save-state");
const _stateFile = document.getElementById("state-file");
// The palette drawn as a strip under the colour inputs, and the hint shown until the first render (Mandelbrot page only).
const _paletteStrip = document.getElementById("palette-strip");
const _firstRenderHint = document.getElementById("first-render-hint");
const _title = document.title;
const _origCursor = _scene.style.cursor;
// The on-screen image in memory, always the canvas's size. Pixels are written here as they arrive, and reach the canvas
// together, at most once per frame (see requestDraw).
let _image = null;
// The iteration count of each pixel of _image, row by row, so it can be coloured again without rendering it again.
let _counts = null;
const NO_COUNT = 0xffff; // in _counts, a pixel that has never been rendered
// The pending requestAnimationFrame id, or null when the canvas is up to date with _image.
let _drawRequest = null;
// The current render, finished or not: { controller, received, started, firstPixel, timer }. Null before the first one and
// after one that failed. Aborting its controller closes the connection, which stops the server's work too.
let _render = null;
// The view on screen, or null before the first render and on the randomized page (see readView).
let _view = null;
// The colour of each iteration count, and the parameters it was made from: { key, colours } (see loadPalette).
let _palette = null;
// The palette request in progress, as a promise, or null.
let _paletteLoad = null;
let _recolouring = false;
let _exportJob = null;
// Whether "center on click" is on.
let _moveOn = false;
// The colour, shift and amplify sent with every request that needs them: the last valid value of each input. They are null
// on pages without these inputs.
let _colour = null;
let _shift = null;
let _amplify = null;
let _floor = null;
// The iterations cap sent with the next render and export: the last valid value of the input. null without the input.
let _iterations = null;
// The cap of the image on screen, or of the one arriving. The palette has one colour per count up to it, so recolouring
// must use this one, not the input's, which only takes effect with the next render. Before the first render, the input's.
let _paletteIterations = null;
// How much one tick of the mouse wheel changes the shift input by.
const SHIFT_WHEEL_STEP = 100;
// How much one tick of the mouse wheel changes the iterations input by.
const ITERATIONS_WHEEL_STEP = 100;

// Browsers can restore the last values on reload; start from the server's defaults instead.
for (const input of [_colourPicker, _shiftInput, _amplifyInput, _floorInput, _iterationsInput]) {
    if (input) {
        input.value = input.defaultValue;
    }
}

readPaletteInputs();
readIterationsInput();
_paletteIterations = _iterations;

// An input that is not valid, e.g. while a number is being typed, keeps its previous value.
function readPaletteInputs() {
    if (_colourPicker) {
        _colour = _colourPicker.value;
        _shift = _shiftInput.checkValidity() ? String(Number(_shiftInput.value)) : _shift;
        _amplify = _amplifyInput.checkValidity() ? String(Number(_amplifyInput.value)) : _amplify;
        if (_floorInput) {
            _floor = _floorInput.checkValidity() ? String(Number(_floorInput.value)) : _floor;
        }
    }
}

// An input that is not valid, e.g. while a number is being typed, keeps its previous value.
function readIterationsInput() {
    if (_iterationsInput) {
        _iterations = _iterationsInput.checkValidity() ? String(Number(_iterationsInput.value)) : _iterations;
    }
}

// Pages without these inputs send none. The iterations are those of the image on screen, see _paletteIterations.
function paletteParams() {
    if (!_colourPicker) {
        return {};
    }

    const params = { colour: _colour, shift: _shift, amplify: _amplify };
    if (_iterationsInput) {
        params.iterations = _paletteIterations;
    }

    if (_floorInput) {
        params.floor = _floor;
    }

    return params;
}

// The cap for a render or export: the input's value now, which can differ from _paletteIterations until the render arrives.
// Pages without the input send none, and the server uses its default.
function iterationsParam() {
    return _iterationsInput ? { iterations: _iterations } : {};
}

// The checked "mode" radio (Mandelbrot page only), i.e. how the server represents complex numbers, for every render
// and export. Read when each request is built, so choosing one renders nothing. Pages without the radios send none.
function modeParam() {
    const mode = document.querySelector("input[name=\"mode\"]:checked");
    return mode ? { mode: mode.value } : {};
}

// Renders the starting view, or the one these parameters ask for (see FractalEndpoints on the server).
async function generate(params) {
    if (_render) {
        _render.controller.abort();
        clearInterval(_render.timer);
    }

    // Captured now: the input can change while this render is under way.
    const iterations = _iterations;
    const render = {
        controller: new AbortController(),
        received: 0,
        started: Date.now(),
        firstPixel: null,
        timer: _renderProgress ? setInterval(showRenderProgress, 500) : null
    };
    _render = render;

    setCanvasDimensions();
    _download.disabled = true;
    setProgress(0);
    showRenderProgress();

    try {
        const response = await request(
            "pixels",
            { width: _scene.width, height: _scene.height, ...params, ...iterationsParam(), ...modeParam() },
            render.controller.signal);
        if (render !== _render) {
            return;
        }

        if (_format === "counts") {
            // The pixels about to arrive are counts up to this cap, which the palette must cover.
            _paletteIterations = iterations;
            await loadPalette();
            // Only when the inputs changed while it was loading.
            if (!isPaletteCurrent()) {
                recolour();
            }
        }

        // A response may already be on its way here when a newer render takes over the image.
        if (render !== _render) {
            return;
        }

        // Known before the pixels arrive, so moving and zooming again need not wait for them.
        _view = readView(response);
        setOrig();
        setZoomed();
        setNavigation();

        const writePixels = _format === "counts" ? countWriter(_image, _counts) : rgbWriter(_image);
        const reader = response.body.getReader();
        while (true) {
            // Rejects when the connection is cut before the whole image has arrived.
            const { done, value } = await reader.read();
            if (render !== _render) {
                return;
            }

            if (done) {
                break;
            }

            if (render.firstPixel === null) {
                render.firstPixel = Date.now();
            }

            render.received = writePixels(value);
            setProgress(render.received);
            requestDraw();
        }

        // Not left to the next frame: a background tab has none, and "download" reads the canvas.
        drawImage();
        _download.disabled = false;
        clearInterval(render.timer);
        const took = formatSeconds(secondsSince(render.started));
        showBar(_renderProgress, null, 1, took, "rendered " + _scene.width + " x " + _scene.height + " in " + took);
    } catch (e) {
        // A replaced render fails because it was aborted, and the page already shows the newer one.
        if (render === _render) {
            failRender(e);
        }
    }
}

// Re-renders the view on screen, or the starting view when nothing has been rendered yet.
function rerender() {
    generate(_view ? viewParams("view") : {});
}

// A failed render stops its bar at the pixels received and says why.
function failRender(error) {
    console.log("render", error);
    const message = "failed: " + error.message;
    const progO = document.getElementById("progress");
    if (progO) {
        progO.innerText = message;
    }

    clearInterval(_render.timer);
    showBar(_renderProgress, null, _render.received / (_scene.width * _scene.height), message, "");
    _render.controller.abort();
    _render = null;
}

// Asks for one of this page's resources. Throws with the server's reason when it refuses.
async function request(resource, params, signal) {
    const response = await fetch("/" + _name + "/" + resource + "?" + new URLSearchParams(params), { signal: signal });
    if (!response.ok) {
        throw new Error(await response.text());
    }

    return response;
}

// The view the server rendered. Every value stays the string it was, to be sent back unchanged (see CONSTRAINTS.md).
function readView(response) {
    if (!response.headers.has("View-Id")) {
        return null;
    }

    return {
        minRe: response.headers.get("View-Min-Re"),
        minIm: response.headers.get("View-Min-Im"),
        maxRe: response.headers.get("View-Max-Re"),
        maxIm: response.headers.get("View-Max-Im"),
        zoom: response.headers.get("View-Zoom"),
        id: response.headers.get("View-Id")
    };
}

function paletteKey() {
    return new URLSearchParams(paletteParams()).toString();
}

function isPaletteCurrent() {
    return _palette !== null && _palette.key === paletteKey();
}

// Loads the palette for the current inputs into _palette, unless it is there already. One request at a time, so palettes
// always arrive in the order they were asked for: with one in progress, this waits for that one, which can be outdated.
function loadPalette() {
    if (!_paletteLoad && !isPaletteCurrent()) {
        _paletteLoad = fetchPalette().finally(function() { _paletteLoad = null; });
    }

    return _paletteLoad;
}

async function fetchPalette() {
    const key = paletteKey();
    const response = await request("palette", paletteParams());
    // One 32 bit RGBA colour per iteration count.
    _palette = { key: key, colours: new Uint32Array(await response.arrayBuffer()) };
    drawPaletteStrip();
}

// Draws _palette across the strip, from iteration count 0 on the left to the most on the right, so changing shift visibly
// slides the bands and changing amp squeezes them. The last colour, of the points that never escape, is left out.
function drawPaletteStrip() {
    if (!_paletteStrip || !_palette) {
        return;
    }

    const width = _paletteStrip.width;
    const height = _paletteStrip.height;
    const colours = _palette.colours;
    const counts = colours.length - 1;
    const strip = new ImageData(width, height);
    const pixels = new Uint32Array(strip.data.buffer);
    for (let x = 0; x < width; x++) {
        const colour = colours[Math.floor(x * counts / width)];
        for (let y = 0; y < height; y++) {
            pixels[y * width + x] = colour;
        }
    }

    _paletteStrip.getContext("2d").putImageData(strip, 0, 0);
}

// Colours the image on screen with the current inputs, without rendering it again. Also works during a render: the pixels
// still to come are coloured with _palette as they arrive.
// The inputs can change faster than this follows, e.g. while dragging in the colour picker. Calls made while it is busy only
// make it go round again, so the image keeps changing during the drag, skips what it has no time for, and ends on the last.
async function recolour() {
    if (_recolouring) {
        return;
    }

    _recolouring = true;
    try {
        do {
            await loadPalette();
            // Before the first render there is no image, only the strip, which loadPalette has drawn.
            if (_view && _image) {
                paintCounts();
            }
        } while (!isPaletteCurrent());
    } catch (e) {
        // The image keeps its colours. The next change, or the next render, tries again.
        console.log("recolour", e);
        showBar(_renderProgress, null, 0, "failed: " + e.message, "");
    } finally {
        _recolouring = false;
    }
}

function paintCounts() {
    const colours = _palette.colours;
    const pixels = new Uint32Array(_image.data.buffer);
    for (let i = 0; i < pixels.length; i++) {
        if (_counts[i] !== NO_COUNT) {
            pixels[i] = colours[_counts[i]];
        }
    }

    drawImage();
}

// Both writers return a function that writes the next chunk of the response into the image, and returns the pixels
// written so far. The pixels come column by column from the left, each from top to bottom. A chunk can end anywhere, even
// inside a pixel, so the position is kept from one chunk to the next.

// FORMAT: an unsigned 16 bit iteration count per pixel, low byte first.
function countWriter(image, counts) {
    const pixels = new Uint32Array(image.data.buffer); // row by row
    const width = image.width;
    const height = image.height;
    let received = 0;
    let xpx = 0;
    let ypx = 0;
    let offset = 0; // of pixel [xpx,ypx] in pixels
    let low = -1; // the low byte of a count whose high byte is still to come, otherwise -1

    return function(bytes) {
        for (let i = 0; i < bytes.length; i++) {
            if (low < 0) {
                low = bytes[i];
                continue;
            }

            const count = low | (bytes[i] << 8);
            counts[offset] = count;
            pixels[offset] = _palette.colours[count];
            low = -1;
            if (++ypx === height) {
                ypx = 0;
                offset = ++xpx;
            } else {
                offset += width;
            }
        }

        received += bytes.length;
        return Math.floor(received / 2);
    }
}

// FORMAT: red, green, blue (1 byte each) per pixel.
function rgbWriter(image) {
    const data = image.data;
    const height = image.height;
    const rowBytes = image.width * 4; // ImageData has 4 bytes per pixel (red, green, blue, alpha), row by row
    let received = 0;
    let xpx = 0;
    let ypx = 0;
    let channel = 0; // the next byte's: 0 is red, 1 is green, 2 is blue
    let offset = 0; // of pixel [xpx,ypx] in data

    return function(bytes) {
        for (let i = 0; i < bytes.length; i++) {
            // Alpha is never written: _image comes from an opaque canvas, so it is 255 already.
            data[offset + channel] = bytes[i];
            if (++channel === 3) {
                channel = 0;
                if (++ypx === height) {
                    ypx = 0;
                    xpx++;
                    offset = xpx * 4;
                } else {
                    offset += rowBytes;
                }
            }
        }

        received += bytes.length;
        return Math.floor(received / 3);
    }
}

// Draws _image on the next frame. Further calls before that frame do nothing, as that one draw covers their pixels too.
function requestDraw() {
    if (_drawRequest === null) {
        _drawRequest = requestAnimationFrame(drawImage);
    }
}

// Copies the whole of _image to the canvas now, in one call, replacing any pending draw.
function drawImage() {
    if (_drawRequest !== null) {
        cancelAnimationFrame(_drawRequest);
        _drawRequest = null;
    }

    _scene2d.putImageData(_image, 0, 0);
}

function setCanvasDimensions() {
    const width = window.innerWidth;
    const height = window.innerHeight - _reservedHeight;

    // Resizing the canvas will clear it so only resize when there is a change of canvas size to reduce flicker effect.
    if (!_image || _scene.width !== width || _scene.height !== height) {
        _scene.width = width;
        _scene.height = height;

        // When resizing, set the canvas to a dark grey instead of the default black when transparency is turned off
        _scene2d.fillStyle = BACKGROUND;
        _scene2d.fillRect(0, 0, _scene.width, _scene.height);

        // Starts as that same grey. Kept between renders of the same size, so a new image replaces the old one gradually.
        // An ImageData cannot be empty, but a window can (e.g. a tab opened in the background).
        _image = _scene.width > 0 && _scene.height > 0
            ? _scene2d.getImageData(0, 0, _scene.width, _scene.height)
            : null;
        _counts = new Uint16Array(_scene.width * _scene.height).fill(NO_COUNT);
    }
}

setCanvasDimensions();

// Shows or hides the floating side menu. The toggle button itself always stays on screen.
function toggleSideMenu() {
    const hidden = _sideMenu.classList.toggle("hidden");
    _sideMenuToggle.setAttribute("aria-expanded", String(!hidden));
    _sideMenuToggle.title = hidden ? "Show menu" : "Hide menu";
}

// Pages show either this "Progress" text or the progress bar (see showRenderProgress).
function setProgress(pixels) {
    const progO = document.getElementById("progress");
    if (progO) {
        progO.innerText = pixels + " / " + _scene.width * _scene.height;
    }
}

setProgress(0);

// The render's progress bar, in the same states as the export's (see showBar).
function showRenderProgress() {
    if (_render.received === 0) {
        const elapsed = formatSeconds(secondsSince(_render.started));
        showBar(_renderProgress, null, null, elapsed, "computing: " + elapsed + " elapsed");
        return;
    }

    const total = _scene.width * _scene.height;
    const left = formatSeconds(secondsLeft(_render.received, total, _render.firstPixel));
    showBar(_renderProgress, null, _render.received / total, left,
        "about " + left + " left (" + _render.received.toLocaleString() + " / " + total.toLocaleString() + " px)");
}

// The other pages show the region on one line, as complex numbers; the Mandelbrot page shows the range of each part.
function setOrig() {
    const origO = document.getElementById("orig");
    if (origO) {
        origO.innerText = _view
            ? complex(_view.minRe, _view.minIm) + " to " + complex(_view.maxRe, _view.maxIm)
            : "-+-i to -+-i";
    }

    const reO = document.getElementById("view-re");
    const imO = document.getElementById("view-im");
    if (reO && imO) {
        reO.innerText = _view ? _view.minRe + " \u2026 " + _view.maxRe : "-";
        imO.innerText = _view ? _view.minIm + " \u2026 " + _view.maxIm : "-";
    }
}

// Keeps the strings as they are, only avoiding "+-" when the imaginary part is negative.
function complex(re, im) {
    return re + (im.startsWith("-") ? "" : "+") + im + "i";
}

setOrig();

function setZoomed() {
    const zoomedO = document.getElementById("zoomed");
    if (zoomedO) {
        zoomedO.innerText = (_view ? _view.zoom : "1") + "x";
    }
}

setZoomed();

// "center on click" can be turned on at any time, but a click only moves once there is a view to move.
function canMove() {
    return _moveOn;
}

// Every "center on click" control flips the same state, so the cursor and all of them always match.
function toggleMove() {
    _moveOn = !_moveOn;
    showMove();
}

function showMove() {
    _scene.style.cursor = _moveOn ? "crosshair" : _origCursor;

    for (const control of [_move, _quickMove]) {
        if (!control) {
            continue;
        }

        if (control.type === "checkbox") {
            control.checked = _moveOn;
        } else {
            control.setAttribute("aria-pressed", String(_moveOn));
        }
    }
}

// Zooming and saving are relative to the current coordinates, which are unknown until the server sends the first view.
// "center on click" stays enabled: it only waits for a view when the image is clicked (see the mousedown listener).
function setNavigation() {
    for (const control of [_zoomIn, _zoomOut, _quickZoomIn, _quickZoomOut, _saveStateButton, _suggestButton]) {
        if (control) {
            control.disabled = _view === null;
        }
    }

    if (_firstRenderHint) {
        _firstRenderHint.hidden = _view !== null;
    }

    // One export at a time.
    if (_exportButton) {
        _exportButton.disabled = _view === null || _exportJob !== null;
    }

    showMove();
}

setNavigation();

// The parameters for an action on the view on screen.
function viewParams(action) {
    return { action: action, re: _view.minRe, im: _view.minIm, zoom: _view.zoom };
}

_scene.addEventListener("mousedown", function(event) {
    if (canMove() && _view) {
        const moveX = event.clientX - event.target.offsetLeft;
        const moveY = event.clientY - event.target.offsetTop;
        generate({
            ...viewParams("move"),
            // Server expects integers
            shiftX: Math.floor(moveX - _scene.width / 2),
            shiftY: Math.floor(moveY - _scene.height / 2)
        });
    }
});

function twoZoomIn() {
    generate(viewParams("two-zoom-in"));
}

function twoZoomOut() {
    generate(viewParams("two-zoom-out"));
}

// Runs on every change of the colour, shift or amp, also while dragging or typing.
// Runs when the iterations input changes. It renders nothing: the counts on screen cannot be changed to another cap by
// colouring, so the value is used by the next render or export, whichever way it is started.
function iterationsChanged() {
    readIterationsInput();
    if (!_view) {
        // Nothing rendered yet: only the strip, which shows the palette of the cap the first render will use.
        _paletteIterations = _iterations;
        recolour();
    }
}

// The largest and smallest shift the server takes: a Java int.
const MAX_SHIFT_VALUE = 2147483647;

// Doubles the shift shown, or the last valid one when the input holds something invalid, keeping it a number the server takes. Recolours at once, and
// a shift of 0 stays 0.
function doubleShift() {
    const doubled = Math.max(-MAX_SHIFT_VALUE, Math.min(2 * Number(_shiftInput.checkValidity() ? _shiftInput.value : _shift), MAX_SHIFT_VALUE));
    _shiftInput.value = String(doubled);
    paletteChanged();
}

// Halves the shift shown, or the last valid one when the input holds something invalid, rounding towards 0.
function halveShift() {
    _shiftInput.value = String(Math.trunc(Number(_shiftInput.checkValidity() ? _shiftInput.value : _shift) / 2));
    paletteChanged();
}

// Halves the iterations shown, or the last valid ones when the input holds something invalid, rounding down to the input's
// minimum at least.
function halveIterations() {
    const iterations = Number(_iterationsInput.checkValidity() ? _iterationsInput.value : _iterations);
    _iterationsInput.value = String(Math.max(Math.floor(iterations / 2), Number(_iterationsInput.min)));
    iterationsChanged();
}

// Doubles the iterations shown, or the last valid ones when the input holds something invalid, up to its maximum. Renders nothing, like any change.
function doubleIterations() {
    _iterationsInput.value = String(Math.min(2 * Number(_iterationsInput.checkValidity() ? _iterationsInput.value : _iterations), Number(_iterationsInput.max)));
    iterationsChanged();
}

if (_iterationsInput) {
    _iterationsInput.addEventListener("input", iterationsChanged);
    // Once done typing, an out of range, empty or off-step number gets the browser's own message.
    _iterationsInput.addEventListener("change", function() { _iterationsInput.reportValidity(); });
}

function paletteChanged() {
    readPaletteInputs();
    // Before the first render this only redraws the strip, and that render will use these values.
    if (!isPaletteCurrent()) {
        recolour();
    }
}

// The strip shows the starting palette before anything is rendered.
if (_paletteStrip) {
    recolour();
}

for (const input of [_colourPicker, _shiftInput, _amplifyInput, _floorInput]) {
    if (input) {
        input.addEventListener("input", paletteChanged);
        // Once done typing, an out of range, empty or off-step number gets the browser's own message.
        input.addEventListener("change", function() { input.reportValidity(); });
    }
}

// The mouse wheel over the input changes its value by `steps` steps, within min and max, without scrolling the page.
// Browsers differ here: some ignore the wheel, others use it only while the input has focus.
function stepOnWheel(input, changed, steps) {
    input.addEventListener("wheel", function(e) {
        if (e.deltaY === 0) {
            return;
        }

        e.preventDefault();
        if (e.deltaY < 0) {
            input.stepUp(steps);
        } else {
            input.stepDown(steps);
        }
        // stepUp() and stepDown() fire no input event.
        changed();
    }, { passive: false });
}

// The arrows step the shift by 1, as any whole number is valid; the wheel moves it SHIFT_WHEEL_STEP at a time.
if (_shiftInput) {
    stepOnWheel(_shiftInput, paletteChanged, SHIFT_WHEEL_STEP);
}

if (_amplifyInput) {
    stepOnWheel(_amplifyInput, paletteChanged, 1);
}

if (_floorInput) {
    // As for the iterations, 100 a tick: the counts run to thousands.
    stepOnWheel(_floorInput, paletteChanged, ITERATIONS_WHEEL_STEP);
}

if (_iterationsInput) {
    // Any whole number is valid, so the input steps by 1 (the arrows); the wheel moves 100 at a time.
    stepOnWheel(_iterationsInput, iterationsChanged, ITERATIONS_WHEEL_STEP);
}

// ColorScheme.java: palette indexes up to BASE_INDEX are one flat colour, and from INSIDE_INDEX on the colour of the points
// that never escape. Detail shows only in between, so that is where the counts of the image are spread.
const BASE_INDEX = 64;
const INSIDE_INDEX = 247;
const PALETTE_INDEXES = 255;
// The share of the escaped counts, from the lowest, that the colours start at, and the share they end at. The counts
// beyond are few, and would only squeeze the rest.
const SUGGEST_LOW = 0.05;
const SUGGEST_HIGH = 0.98;
// Fewer escaped pixels than this tell nothing about the colours.
const SUGGEST_MIN_ESCAPED = 20;

// Sets shift, floor and amp so that the colours cover the iteration counts of the image on screen, and says in the hint
// whether the iterations look right. The colours change at once; the iterations are only advice, as they need a render.
//
// A count c gets the palette index PALETTE_INDEXES * (c - floor + shift) * amp / (cap - floor) (see FractalPalette). With
// shift 0, choosing floor and amp puts a low count (SUGGEST_LOW) at BASE_INDEX and a high one (SUGGEST_HIGH) just short of
// INSIDE_INDEX, which spreads the counts over all of the palette that has detail.
function suggest() {
    if (_view === null || !_image) {
        return;
    }

    const cap = Number(_paletteIterations);
    const histogram = new Uint32Array(cap + 1);
    let escaped = 0;
    let atCap = 0;
    let unseen = 0;
    let highest = 0;
    for (const count of _counts) {
        if (count === NO_COUNT) {
            unseen++;
        } else if (count >= cap) {
            atCap++;
        } else {
            histogram[count]++;
            escaped++;
            highest = Math.max(highest, count);
        }
    }

    const notes = [];
    if (unseen > 0) {
        notes.push("The render is not finished: only the pixels so far count.");
    }

    if (escaped < SUGGEST_MIN_ESCAPED) {
        notes.push("Almost every pixel reached the " + cap + " iterations. Try <b>x2</b> and reload.");
        showSuggestion(notes);
        return;
    }

    // The count below which this share of the escaped pixels lie.
    const percentile = function(share) {
        const target = share * escaped;
        let seen = 0;
        for (let count = 0; count < cap; count++) {
            seen += histogram[count];
            if (seen >= target) {
                return count;
            }
        }
        return cap - 1;
    };
    const low = percentile(SUGGEST_LOW);
    const high = Math.max(percentile(SUGGEST_HIGH), low + 1);

    // low goes to BASE_INDEX and high to INSIDE_INDEX - 1, which fixes the floor, then amp. A floor cannot be below 0: then
    // high alone sets amp, and low lands lower in the base colour.
    const usable = INSIDE_INDEX - 1 - BASE_INDEX;
    let floor = Math.round(low - BASE_INDEX * (high - low) / usable);
    let amp;
    if (floor >= 0) {
        amp = usable * (cap - floor) / (PALETTE_INDEXES * (high - low));
    } else {
        floor = 0;
        amp = (INSIDE_INDEX - 1) * cap / (PALETTE_INDEXES * high);
    }

    // The amp input takes steps of 0.1, and has a maximum.
    amp = Math.min(Math.max(Math.round(amp * 10) / 10, 0.1), Number(_amplifyInput.max));
    _shiftInput.value = "0";
    _floorInput.value = String(floor);
    _amplifyInput.value = String(amp);
    readPaletteInputs();
    paletteChanged();
    notes.unshift("Colours fitted to the counts " + low + " to " + high + " of the " + escaped.toLocaleString() +
        " pixels that escaped: shift 0, floor " + floor + ", amp " + amp + ".");

    // Whether the cap fits. A few counts just under it mean points were still escaping when the count stopped.
    const nearCap = histogram.subarray(Math.ceil(0.9 * cap), cap).reduce((sum, n) => sum + n, 0);
    if (atCap > 0 && nearCap > 0.02 * escaped) {
        notes.push("Many counts pile up just under the " + cap + " iterations, so it is probably too low. Try <b>x2</b>" +
            " (" + Math.min(2 * cap, Number(_iterationsInput.max)) + ") and reload.");
    } else if (highest < 0.5 * cap) {
        const lower = Math.max(Math.ceil(highest * 1.5 / 100) * 100, Number(_iterationsInput.min));
        notes.push("The highest count is " + highest + ", so the " + cap + " iterations are more than needed. About " +
            lower + " would render faster.");
    } else {
        notes.push("The " + cap + " iterations look adequate for this view. This is a guess from the counts alone.");
    }

    showSuggestion(notes);
}

function showSuggestion(notes) {
    _suggestion.innerHTML = notes.join(" ");
    _suggestion.hidden = false;
}

function saveBlob(blob, filename) {
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    link.download = filename;
    link.click();
    URL.revokeObjectURL(link.href);
}

// e.g. "-it2000-floor300-shift-20-amp1.5"; pages without the iterations, floor, shift or amp input have no suffix.
function paletteSuffix(iterations, floor, shift, amplify) {
    return (iterations !== null ? "-it" + iterations : "") +
        (floor !== null ? "-floor" + floor : "") +
        (shift !== null ? "-shift" + shift : "") +
        (amplify !== null ? "-amp" + amplify : "");
}

// The version of the saved state's format, to be raised when it changes incompatibly.
const STATE_VERSION = 1;

// Saves the view and palette of the image on screen as <name>-<viewId>[-it<n>][-floor<n>][-shift<n>][-amp<n>].json.
// Every value is a string, as received from the server, so no precision is lost however long the number.
function saveState() {
    if (_view === null) {
        return;
    }

    const state = {
        version: STATE_VERSION,
        fractal: _name,
        re: _view.minRe,
        im: _view.minIm,
        zoom: _view.zoom,
        colour: _colour,
        shift: _shift,
        amplify: _amplify,
        // The cap the image on screen was rendered with. Files saved before it existed load as the default.
        iterations: _paletteIterations,
        // Files saved before it existed load as 0.
        floor: _floor,
        // For reference only: a load renders at the current canvas size (see CONSTRAINTS.md).
        width: String(_scene.width),
        height: String(_scene.height),
        viewId: _view.id,
        saved: new Date().toISOString()
    };
    const blob = new Blob([JSON.stringify(state, null, 2) + "\n"], { type: "application/json" });
    saveBlob(blob, _name + "-" + _view.id + paletteSuffix(_paletteIterations, _floor, _shift, _amplify) + ".json");
}

function chooseStateFile() {
    // Cleared so that choosing the same file again still fires "change".
    _stateFile.value = "";
    _stateFile.click();
}

if (_stateFile) {
    _stateFile.addEventListener("change", async function() {
        const file = _stateFile.files[0];
        if (!file) {
            return;
        }

        try {
            loadState(JSON.parse(await file.text()));
        } catch (e) {
            console.log("loadState", e);
            alert("Could not load " + file.name + ": " + e.message);
        }
    });
}

// A non-empty string. Numbers are refused, not converted: JSON.parse has already rounded them to doubles.
function stateField(state, name) {
    const value = state[name];
    if (typeof value !== "string" || value === "") {
        throw new Error("\"" + name + "\" must be a non-empty string");
    }

    return value;
}

// Renders the saved view in the saved palette at the current canvas size. The server validates the numbers.
// Throws, changing nothing, when the file is not a state saved from this fractal's page.
function loadState(state) {
    if (state === null || typeof state !== "object") {
        throw new Error("not a saved state");
    }

    if (state.version !== STATE_VERSION) {
        throw new Error("unsupported version " + state.version + ", expected " + STATE_VERSION);
    }

    if (state.fractal !== _name) {
        throw new Error("saved from " + state.fractal + ", not " + _name);
    }

    const re = stateField(state, "re");
    const im = stateField(state, "im");
    const zoom = stateField(state, "zoom");

    const colour = stateField(state, "colour");
    if (!/^#[0-9a-fA-F]{6}$/.test(colour)) {
        throw new Error("\"colour\" must be #rrggbb");
    }

    const numbers = [
        [_shiftInput, stateField(state, "shift")],
        [_amplifyInput, stateField(state, "amplify")],
        [_iterationsInput, state.iterations === undefined ? _iterationsInput.defaultValue : stateField(state, "iterations")],
        [_floorInput, state.floor === undefined ? _floorInput.defaultValue : stateField(state, "floor")]
    ];

    // The inputs' own min, max and step decide, as when typing. On failure they get their values back.
    for (const [input, value] of numbers) {
        const previous = input.value;
        input.value = value;
        const valid = input.checkValidity();
        input.value = previous;
        if (!valid) {
            throw new Error("\"" + input.id + "\" " + value + " is out of range or off-step");
        }
    }

    _colourPicker.value = colour.toLowerCase();
    for (const [input, value] of numbers) {
        input.value = value;
    }

    readPaletteInputs();
    readIterationsInput();
    generate({ action: "view", re: re, im: im, zoom: zoom });
}

// PNG is lossless, and putImageData copies opaque pixels exactly, so the file matches the server's output.
function download() {
    // The id matches a server log entry holding the coordinates and zoom. The randomized page has no id.
    const filename = _view ? _name + "-" + _view.id + ".png" : _name + ".png";

    _scene.toBlob(function(blob) { saveBlob(blob, filename); }, "image/png");
}

// Export: the server renders the current view at a chosen size into a PNG, which is only saved here.
// Large sizes take a while, so it reports progress in the menu and the tab title until the file is saved.

if (_exportWidth && !_exportWidth.value) {
    _exportWidth.value = _scene.width;
}

if (_exportHeight && !_exportHeight.value) {
    _exportHeight.value = _scene.height;
}

function readSize(input) {
    const value = Number(input.value);
    const max = Number(input.max);
    return Number.isInteger(value) && value >= 1 && value <= max ? value : null;
}

async function exportImage() {
    const width = readSize(_exportWidth);
    const height = readSize(_exportHeight);
    if (width === null || height === null) {
        if (_exportStatus) {
            showBar(_exportProgress, _exportStatus, 0,
                "size must be whole numbers from 1 to " + _exportWidth.max + " x " + _exportHeight.max, "");
        } else {
            // A bar without text (Mandelbrot page) cannot say why; the browser's own message does, as for shift and amp.
            (width === null ? _exportWidth : _exportHeight).reportValidity();
        }
        return;
    }

    const job = {
        width: width,
        height: height,
        total: width * height,
        received: 0,
        started: Date.now(),
        firstPixel: null,
        timer: setInterval(showExportProgress, 500)
    };
    // All captured now, so moving, zooming or changing the colours on screen changes neither the export nor its name.
    // The cap comes from the input, not the image on screen: the export is rendered afresh.
    const params = {
        width: width,
        height: height,
        ...viewParams("view"),
        ...paletteParams(),
        ...iterationsParam(),
        ...modeParam()
    };
    const suffix = paletteSuffix(_iterations, _floor, _shift, _amplify);

    _exportJob = job;
    setNavigation();
    showExportProgress();

    try {
        const response = await request("image.png", params);
        const bands = Number(response.headers.get("Image-Bands"));
        const countChunks = pngChunkCounter();
        const parts = [];
        const reader = response.body.getReader();
        let chunks = null;
        while (true) {
            const { done, value } = await reader.read();
            if (done) {
                break;
            }

            parts.push(value);
            chunks = countChunks(value);
            // The first IDAT chunk and the last hold no pixels (see PngStreamer on the server).
            job.received = job.total * Math.min(Math.max(chunks.data - 1, 0), bands) / bands;
            if (job.firstPixel === null && job.received > 0) {
                job.firstPixel = Date.now();
            }
        }

        if (!chunks || !chunks.complete) {
            throw new Error("the image is incomplete");
        }

        // e.g. mandelbrot-<viewId>-1920x1080-it2000-floor300-shift-20-amp1.5.png
        const filename = _name + "-" + response.headers.get("View-Id") + "-" + width + "x" + height +
            suffix + ".png";
        saveBlob(new Blob(parts, { type: "image/png" }), filename);
        const took = formatSeconds(secondsSince(job.started));
        endExport(1, took, "saved " + filename + " in " + took);
    } catch (e) {
        console.log("exportImage", e);
        // A failed export stops its bar at the pixels received and says why.
        endExport(job.received / job.total, "failed: " + e.message, "");
    }
}

// Follows a PNG as it arrives, in pieces that can end anywhere. Returns a function that takes the next piece and returns
// how many image data (IDAT) chunks have started so far, and whether the last chunk (IEND) has arrived in full.
// FORMAT: an 8 byte signature, then chunks: the data's length (4 bytes, high byte first), the type (4 letters), the data,
// and a checksum (4 bytes).
function pngChunkCounter() {
    const header = new Uint8Array(8);
    let headerLength = 0;
    let skip = 8; // bytes to pass over before the next header: the signature, then each chunk's data and checksum
    let type = "";
    let data = 0;

    return function(bytes) {
        let i = 0;
        while (i < bytes.length) {
            if (skip > 0) {
                const skipped = Math.min(skip, bytes.length - i);
                skip -= skipped;
                i += skipped;
                continue;
            }

            header[headerLength++] = bytes[i++];
            if (headerLength === header.length) {
                headerLength = 0;
                skip = new DataView(header.buffer).getUint32(0) + 4;
                type = String.fromCharCode(...header.subarray(4));
                if (type === "IDAT") {
                    data++;
                }
            }
        }

        return { data: data, complete: type === "IEND" && skip === 0 };
    }
}

function endExport(value, text, tooltip) {
    clearInterval(_exportJob.timer);
    _exportJob = null;
    document.title = _title;
    showBar(_exportProgress, _exportStatus, value, text, tooltip);
    setNavigation();
}

function showExportProgress() {
    const job = _exportJob;
    if (job.received === 0) {
        const elapsed = formatSeconds(secondsSince(job.started));
        showBar(_exportProgress, _exportStatus, null, elapsed,
            "computing " + job.width + " x " + job.height + ": " + elapsed + " elapsed");
        document.title = "computing - " + _title;
        return;
    }

    const left = formatSeconds(secondsLeft(job.received, job.total, job.firstPixel));
    showBar(_exportProgress, _exportStatus, job.received / job.total, left, "about " + left + " left (" +
        Math.floor(job.received).toLocaleString() + " / " + job.total.toLocaleString() + " px)");
    document.title = Math.floor(100 * job.received / job.total) + "% - " + _title;
}

// Both progress bars (render and export) show one short time and nothing else, so the line hardly changes length:
//   idle:      empty bar, no time (the page's initial markup)
//   computing: moving bar (value null), time elapsed
//   filling:   bar at value, time left
//   done:      full bar (value 1), time taken
// The time's tooltip says which time it is and gives the detail. Failures replace the time with a message.
// A bar without a status element (the render's, and the export's on the Mandelbrot page) shows only the bar, and its own tooltip gives
// the detail, or the failure message.
function showBar(bar, status, value, text, tooltip) {
    if (!bar) {
        return;
    }

    bar.hidden = false;
    if (value === null) {
        bar.removeAttribute("value");
    } else {
        bar.value = value;
    }

    if (status) {
        status.innerText = text;
        status.title = tooltip;
    } else {
        bar.title = tooltip || text;
    }
}

function secondsSince(time) {
    return (Date.now() - time) / 1000;
}

// Remaining time from the average rate since the first pixel. Rows through the set cost more, so it wobbles.
function secondsLeft(received, total, firstPixel) {
    const rate = received / Math.max(secondsSince(firstPixel), 0.001);
    return (total - received) / rate;
}

function formatSeconds(seconds) {
    const whole = Math.round(seconds);
    const minutes = Math.floor(whole / 60);
    return minutes > 0 ? minutes + "m " + (whole % 60) + "s" : whole + "s";
}
