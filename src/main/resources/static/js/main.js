// _url set above

const DELIM = ",";
const DELIM_CODE = DELIM.charCodeAt(0);
const BACKGROUND = "#444444";
const HEADER_FOOTER_HEIGHT = 100;

const _scene = document.getElementById("scene");
// Pages with the floating side menu (Mandelbrot) give the canvas the whole window; the others keep a header and footer.
const _sideMenu = document.getElementById("side-menu");
const _sideMenuToggle = document.getElementById("side-menu-toggle");
const _reservedHeight = _sideMenu ? 0 : HEADER_FOOTER_HEIGHT;
const _scene2d = _scene && _scene.getContext("2d", { alpha: false }); // { alpha: false } turns off the transparency to improve paint consistency and performance
const _move = document.getElementById("move");
// The corner button for "center on click" (Mandelbrot page only); it follows the checkbox (see toggleMoveCursor).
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
const _saveStateButton = document.getElementById("save-state");
const _stateFile = document.getElementById("state-file");
const _title = document.title;
const _origCursor = _scene && _scene.style.cursor;
// The on-screen image in memory, always the canvas's size. Pixels are written here as they arrive, in any order and any
// number per message, and reach the canvas together, at most once per frame (see requestDraw).
let _image = null;
// The pending requestAnimationFrame id, or null when the canvas is up to date with _image.
let _drawRequest = null;
let _stream = false;
let _progress = 0;
let _minRe = null;
let _minIm = null;
let _maxRe = null;
let _maxIm = null;
let _zoomed = null;
let _viewId = null;
let _exportJob = null;
// The on-screen render in progress, for its progress bar: { started, firstPixel, timer }, or null when none is.
let _render = null;
// The colour sent with every render and export. Only "apply" changes it, so picking alone renders nothing.
let _colour = null;

if (_colourPicker) {
    // Browsers can restore the last picked value on reload; start from the server's default instead.
    _colourPicker.value = _colourPicker.defaultValue;
    _colour = _colourPicker.value;
}

// The shift sent with every render and export. Only "apply" changes it, like the colour.
let _shift = null;

if (_shiftInput) {
    _shiftInput.value = _shiftInput.defaultValue;
    _shift = _shiftInput.value;
}

// The amplify sent with every render and export. Only "apply" changes it, like the shift.
let _amplify = null;

if (_amplifyInput) {
    _amplifyInput.value = _amplifyInput.defaultValue;
    _amplify = String(Number(_amplifyInput.value));
}

// The applied colour, shift and amplify, for every render and export. Pages without these inputs send none.
function paletteParams() {
    return (_colour ? DELIM + "colour" + DELIM + _colour : "") +
        (_shift !== null ? DELIM + "shift" + DELIM + _shift : "") +
        (_amplify !== null ? DELIM + "amplify" + DELIM + _amplify : "");
}

// The checked "mode" radio (Mandelbrot page only), i.e. how the server represents complex numbers, for every render
// and export. Read when each request is built, so choosing one renders nothing. Pages without the radios send none.
function modeParam() {
    const mode = document.querySelector("input[name=\"mode\"]:checked");
    return mode ? DELIM + "mode" + DELIM + mode.value : "";
}

// Re-renders the view on screen, or the starting view when nothing has been rendered yet.
function rerender() {
    generate(_minRe === null ? "" : "view" + DELIM + _minRe + DELIM + _minIm + DELIM + _zoomed);
}

// The apply button gets the "pending" class (a coloured border) while any of its inputs differs from the applied value.
const _applyButton = document.getElementById("apply");

// The input's value in the same form as the applied value; an empty number input never matches.
function numberValue(input) {
    return input.value === "" ? null : String(Number(input.value));
}

function markPending() {
    if (!_applyButton) {
        return;
    }

    const pending = (_colourPicker && _colourPicker.value !== _colour) ||
        (_shiftInput && numberValue(_shiftInput) !== _shift) ||
        (_amplifyInput && numberValue(_amplifyInput) !== _amplify);
    _applyButton.classList.toggle("pending", Boolean(pending));
}

for (const input of [_colourPicker, _shiftInput, _amplifyInput]) {
    if (input) {
        input.addEventListener("input", markPending);
    }
}

// Applies the colour, shift and amp together and renders once. An out of range, empty or off-step shift or amp
// is refused with the browser's own message, and then nothing is applied.
function applyPalette() {
    for (const input of [_shiftInput, _amplifyInput]) {
        if (input && !input.reportValidity()) {
            return;
        }
    }

    if (_colourPicker) {
        _colour = _colourPicker.value;
    }

    if (_shiftInput) {
        _shift = numberValue(_shiftInput);
    }

    if (_amplifyInput) {
        _amplify = numberValue(_amplifyInput);
    }

    markPending();
    rerender();
}

// The mouse wheel over the input changes its value by one step, within min and max, without scrolling the page.
// Browsers differ here: some ignore the wheel, others use it only while the input has focus. Like typing, it
// renders nothing until "apply" is pressed.
function stepOnWheel(input) {
    input.addEventListener("wheel", function(e) {
        if (e.deltaY === 0) {
            return;
        }

        e.preventDefault();
        if (e.deltaY < 0) {
            input.stepUp();
        } else {
            input.stepDown();
        }
        // stepUp() and stepDown() fire no input event.
        markPending();
    }, { passive: false });
}

for (const input of [_shiftInput, _amplifyInput]) {
    if (input) {
        stepOnWheel(input);
    }
}

function generate(state) {
    // Closes the previous render's socket whether it is still connecting or open.
    stopStream();

    setCanvasDimensions();
    setDownload(false);
    _progress = 0;
    startRenderProgress();
    setProgress();

    // A replaced socket's events can still arrive after a newer render has started, so each handler acts only
    // while its own socket is the current one, and uses that socket, never _stream.
    const stream = new WebSocket(_url);
    _stream = stream;
    stream.onopen = function() {
        console.log("_stream.onopen", stream);
        if (stream !== _stream) {
            stream.close();
            return;
        }

        stream.send(_scene.width + DELIM + _scene.height + DELIM + state + paletteParams() + modeParam());
    }

    stream.onclose = function(msg) {
        console.log("_stream.onclose", stream, msg);
        if (stream === _stream) {
            failRenderProgress("failed: connection closed at " + renderPercent() + "%");
        }
    }

    stream.onerror = function(msg) {
        console.log("_stream.onerror", stream, msg);
    }

    stream.onmessage = function(msg) {
        if (stream !== _stream) {
            return;
        }

        // console.log("_stream.onmessage", stream, msg);
        // console.log(msg.data);

        // FORMAT: ,<message>
        if (msg.data[0] === DELIM) {
            if (msg.data.includes('state')) {
                // FORMAT ,state,<re>,<im>
                const state = msg.data.split(DELIM);
                _minRe = state[2];
                _minIm = state[3];
                _maxRe = state[4];
                _maxIm = state[5];
                _zoomed = state[6];
                _viewId = state[7];
                setOrig();
                setZoomed();
                setNavigation();
            } else {
                // The same failures the export reports (see job.socket.onmessage in exportImage).
                const fields = msg.data.split(DELIM);
                if (fields[1] === "too-large") {
                    failRenderProgress("too large: the maximum is " + fields[2] + " x " + fields[3]);
                    stopStream();
                } else if (fields[1] !== "closed" && fields[1] !== "pong" && fields[1] !== "started") {
                    failRenderProgress("failed: " + fields[1]);
                    stopStream();
                }
            }

            console.log(msg.data);
            return;
        }

        if (_render && _render.firstPixel === null) {
            _render.firstPixel = Date.now();
        }

        // Only writes to memory: nothing is drawn until requestDraw or drawImage below.
        _progress += readPixels(msg.data, _image);
        if (_progress >= _scene.width * _scene.height) {
            // Not left to the next frame: a background tab has none, and "download" reads the canvas.
            drawImage();
        } else {
            requestDraw();
        }
        setProgress();
    }
}

// Writes a message's pixels into an ImageData and returns how many there were.
// FORMAT: xpx,ypx,rrggbb,[repeated]... with xpx and ypx in decimal and rrggbb in lowercase hex.
// Reads the text once, one character at a time, building each number as its digits go by. Splitting it instead would
// create three strings per pixel, used once and thrown away.
function readPixels(text, image) {
    const data = image.data;
    const width = image.width;
    let count = 0;
    let field = 0; // the field being read: 0 is xpx, 1 is ypx, 2 is rrggbb
    let value = 0; // that field's value so far
    let xpx = 0;
    let ypx = 0;

    for (let i = 0; i < text.length; i++) {
        const code = text.charCodeAt(i);
        if (code !== DELIM_CODE) {
            if (field < 2) {
                value = value * 10 + code - 48; // "0" is 48
            } else {
                value = value * 16 + (code < 58 ? code - 48 : code - 87); // "9" is 57, and "a" (97) is worth 10
            }
            continue;
        }

        // A delimiter ends the field.
        if (field === 0) {
            xpx = value;
            field = 1;
        } else if (field === 1) {
            ypx = value;
            field = 2;
        } else {
            if (xpx < width) {
                // 4 bytes per pixel (red, green, blue, alpha), row by row.
                const offset = (ypx * width + xpx) * 4;
                data[offset] = value >> 16;
                data[offset + 1] = (value >> 8) & 0xff;
                data[offset + 2] = value & 0xff;
                data[offset + 3] = 255;
                count++;
            }
            field = 0;
        }
        value = 0;
    }

    return count;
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

// Closes the current render's socket, if any. One still connecting is closed too, so it never starts a render.
function stopStream() {
    if (!_stream || _stream.readyState === WebSocket.CLOSING || _stream.readyState === WebSocket.CLOSED) {
        console.log("Never started or already closed ... returning early");
        return;
    }

    if (_stream.readyState === WebSocket.OPEN) {
        _stream.send(",close");
    }

    _stream.close();
}

function setCanvasDimensions() {
    if (_scene) {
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
        }
    }
}

setCanvasDimensions();

// Shows or hides the floating side menu. The toggle button itself always stays on screen.
function toggleSideMenu() {
    const hidden = _sideMenu.classList.toggle("hidden");
    _sideMenuToggle.setAttribute("aria-expanded", String(!hidden));
    _sideMenuToggle.title = hidden ? "Show menu" : "Hide menu";
}

function setProgress() {
    // Pages show either the "Progress" text (progO) or the progress bar (_render, from startRenderProgress).
    const progO = document.getElementById("progress");
    const total = _scene.width * _scene.height;
    if (progO) {
        progO.innerText = _progress + " / " + total;
    }

    if ((progO || _render) && _progress >= total) {
        console.info("Received all data, closing ws ...");
        stopStream();
        setDownload(true);
        if (_render) {
            const took = secondsSince(_render.started);
            endRenderProgress(1, formatSeconds(took),
                "rendered " + _scene.width + " x " + _scene.height + " in " + formatSeconds(took));
        }
    }
}

setProgress();

// The render's progress bar, in the same states as the export's (see showBar).
function startRenderProgress() {
    if (!_renderProgress) {
        return;
    }

    if (_render) {
        clearInterval(_render.timer);
    }

    _render = { started: Date.now(), firstPixel: null, timer: null };
    _render.timer = setInterval(showRenderProgress, 500);
    showRenderProgress();
}

function showRenderProgress() {
    if (!_render) {
        return;
    }

    const total = _scene.width * _scene.height;
    if (_progress === 0) {
        const elapsed = formatSeconds(secondsSince(_render.started));
        showBar(_renderProgress, null, null, elapsed, "computing: " + elapsed + " elapsed");
        return;
    }

    const left = formatSeconds(secondsLeft(_progress, total, _render.firstPixel));
    showBar(_renderProgress, null, _progress / total, left,
        "about " + left + " left (" + _progress.toLocaleString() + " / " + total.toLocaleString() + " px)");
}

// Does nothing when no render is in progress, so a late failure or close cannot overwrite the final state.
function endRenderProgress(value, text, tooltip) {
    if (!_render) {
        return;
    }

    clearInterval(_render.timer);
    _render = null;
    showBar(_renderProgress, null, value, text, tooltip);
}

// A failed render stops its bar at the pixels received and says why.
function failRenderProgress(message) {
    endRenderProgress(_progress / (_scene.width * _scene.height), message, "");
}

function renderPercent() {
    return Math.floor(100 * _progress / (_scene.width * _scene.height));
}

function setOrig() {
    const origO = document.getElementById("orig");
    if (origO) {
        if (!_minRe || !_minIm || !_maxRe || !_maxIm) {
            origO.innerText = "-+-i to -+-i";
        } else {
            origO.innerText = _minRe + "+" + _minIm + "i to " + _maxRe + "+" + _maxIm + "i";
        }
    }
}

setOrig();

function canMove() {
    return _move && !_move.disabled && _move.checked;
}

// Runs whenever "center on click" may have changed: the checkbox, the corner button and setNavigation all end here,
// so the cursor and the corner button always match the checkbox.
function toggleMoveCursor() {
    if (_move) {
        if (canMove()) {
            _scene.style.cursor = "crosshair"; // grabbing
        } else {
            _scene.style.cursor = _origCursor;
        }
    }

    if (_quickMove) {
        _quickMove.setAttribute("aria-pressed", String(canMove()));
    }
}

// The corner button flips the checkbox, as clicking it would.
function toggleMove() {
    if (_move && !_move.disabled) {
        _move.checked = !_move.checked;
        toggleMoveCursor();
    }
}

// Moving and zooming are relative to the current coordinates, which are unknown until the server sends the first state.
function setNavigation() {
    const disabled = _minRe === null;
    for (const control of [_zoomIn, _zoomOut, _quickZoomIn, _quickZoomOut, _move, _quickMove, _saveStateButton]) {
        if (control) {
            control.disabled = disabled;
        }
    }

    // One export at a time: the job keeps its own socket and buffer.
    if (_exportButton) {
        _exportButton.disabled = disabled || _exportJob !== null;
    }

    toggleMoveCursor();
}

setNavigation();

function sceneMouseDown(event) {
    if (canMove()) {
        const moveX = event.clientX - event.target.offsetLeft;
        const moveY = event.clientY - event.target.offsetTop;
        const middleX = _scene.width / 2;
        const middleY = _scene.height / 2;
        // console.log("moveX=" + moveX + ", moveY=" + moveY + ", middleX=" + middleX + ", middleY=" + middleY);

        const state = "move" + DELIM +
            // Server expects integers
            Math.floor(moveX - middleX) + DELIM +
            Math.floor(moveY - middleY) + DELIM +
            _minRe + DELIM +
            _minIm + DELIM +
            _zoomed;

        generate(state);
    }
}

_scene && _scene.addEventListener('mousedown', function(event) { sceneMouseDown(event); })

function setZoomed() {
    const zoomedO = document.getElementById("zoomed");
    if (zoomedO) {
        if (!_zoomed) {
            _zoomed = 1.0;
        }
        zoomedO.innerText = _zoomed + "x";
    }
}

setZoomed();

function twoZoomIn() {
    const state = "two-zoom-in" + DELIM +
        _minRe + DELIM +
        _minIm + DELIM +
        _zoomed;

    generate(state);
}

function twoZoomOut() {
    const state = "two-zoom-out" + DELIM +
        _minRe + DELIM +
        _minIm + DELIM +
        _zoomed;

    generate(state);
}

// Only offered once every pixel has arrived, so a partial image is never saved.
function setDownload(enabled) {
    if (_download) {
        _download.disabled = !enabled;
    }
}

// "mandelbrot" from "ws://localhost:8080/mandelbrot-ws"
function fractalName() {
    return _url.substring(_url.lastIndexOf("/") + 1).replace(/-ws$/, "");
}

function saveBlob(blob, filename) {
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    link.download = filename;
    link.click();
    URL.revokeObjectURL(link.href);
}

// e.g. "-shift-20-amp1.5"; pages without the shift or amp input have no suffix.
function paletteSuffix(shift, amplify) {
    return (shift !== null ? "-shift" + shift : "") + (amplify !== null ? "-amp" + amplify : "");
}

// The version of the saved state's format, to be raised when it changes incompatibly.
const STATE_VERSION = 1;

// Saves the view and palette of the image on screen as <name>-<viewId>[-shift<n>][-amp<n>].json.
// Every value is a string, as received from the server, so no precision is lost however long the number.
function saveState() {
    if (_minRe === null) {
        return;
    }

    const state = {
        version: STATE_VERSION,
        fractal: fractalName(),
        re: _minRe,
        im: _minIm,
        zoom: _zoomed,
        colour: _colour,
        shift: _shift,
        amplify: _amplify,
        // For reference only: a load renders at the current canvas size (see CONSTRAINTS.md).
        width: String(_scene.width),
        height: String(_scene.height),
        viewId: _viewId,
        saved: new Date().toISOString()
    };
    const blob = new Blob([JSON.stringify(state, null, 2) + "\n"], { type: "application/json" });
    saveBlob(blob, fractalName() + "-" + _viewId + paletteSuffix(_shift, _amplify) + ".json");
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

// A non-empty string that cannot break the comma-delimited protocol. Numbers are refused, not converted:
// JSON.parse has already rounded them to doubles.
function stateField(state, name) {
    const value = state[name];
    if (typeof value !== "string" || value === "" || value.includes(DELIM)) {
        throw new Error("\"" + name + "\" must be a non-empty string without commas");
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

    if (state.fractal !== fractalName()) {
        throw new Error("saved from " + state.fractal + ", not " + fractalName());
    }

    const re = stateField(state, "re");
    const im = stateField(state, "im");
    const zoom = stateField(state, "zoom");

    // Each palette value is only read when this page has its input.
    const colour = _colourPicker ? stateField(state, "colour") : null;
    if (colour !== null && !/^#[0-9a-fA-F]{6}$/.test(colour)) {
        throw new Error("\"colour\" must be #rrggbb");
    }

    const numbers = [];
    if (_shiftInput) {
        numbers.push([_shiftInput, stateField(state, "shift")]);
    }

    if (_amplifyInput) {
        numbers.push([_amplifyInput, stateField(state, "amplify")]);
    }

    // The inputs' own min, max and step decide, as when applying by hand. On failure they get their values back.
    for (const [input, value] of numbers) {
        const previous = input.value;
        input.value = value;
        const valid = input.checkValidity();
        input.value = previous;
        if (!valid) {
            throw new Error("\"" + input.id + "\" " + value + " is out of range or off-step");
        }
    }

    if (_colourPicker) {
        _colourPicker.value = colour.toLowerCase();
        _colour = _colourPicker.value;
    }

    for (const [input, value] of numbers) {
        input.value = value;
    }

    if (_shiftInput) {
        _shift = numberValue(_shiftInput);
    }

    if (_amplifyInput) {
        _amplify = numberValue(_amplifyInput);
    }

    markPending();
    generate("view" + DELIM + re + DELIM + im + DELIM + zoom);
}

// PNG is lossless, and putImageData copies opaque pixels exactly, so the file matches the server's output.
function download() {
    const name = fractalName();
    // The id matches a server log entry holding the coordinates and zoom. Pages without coordinates have no id.
    const filename = _viewId ? name + "-" + _viewId + ".png" : name + ".png";

    _scene.toBlob(function(blob) { saveBlob(blob, filename); }, "image/png");
}

// Export: renders the current view at a chosen size, off screen, on its own socket, then saves it as a PNG.
// Large sizes take minutes, so it reports progress in the menu and the tab title until the file is saved.

if (_exportWidth && !_exportWidth.value) {
    _exportWidth.value = _scene.width;
}

if (_exportHeight && !_exportHeight.value) {
    _exportHeight.value = _scene.height;
}

function readSize(input) {
    const value = Number(input.value);
    const max = Number(input.max);
    return Number.isInteger(value) && value >= 1 && (!max || value <= max) ? value : null;
}

function exportImage() {
    const width = readSize(_exportWidth);
    const height = readSize(_exportHeight);
    if (width === null || height === null) {
        if (_exportStatus) {
            showBar(_exportProgress, _exportStatus, 0,
                "size must be whole numbers from 1 to " + _exportWidth.max + " x " + _exportHeight.max, "");
        } else {
            // A bar without text (Mandelbrot page) cannot say why; the browser's own message does, as for "apply".
            (width === null ? _exportWidth : _exportHeight).reportValidity();
        }
        return;
    }

    // Coordinates are captured now, so moving or zooming on screen does not change the export.
    const job = {
        width: width,
        height: height,
        total: width * height,
        received: 0,
        image: new ImageData(width, height),
        viewId: null,
        shift: _shift, // captured now, so applying another shift during the export does not rename the file
        amplify: _amplify, // likewise
        started: Date.now(),
        firstPixel: null,
        done: false,
        timer: null,
        socket: new WebSocket(_url)
    };
    // The colour, shift, amplify and mode are captured with the coordinates, so the file matches the image on screen.
    const request = width + DELIM + height + DELIM + "view" + DELIM + _minRe + DELIM + _minIm + DELIM + _zoomed +
        paletteParams() + modeParam();

    _exportJob = job;
    setNavigation();
    job.timer = setInterval(showExportProgress, 500);
    showExportProgress();

    job.socket.onopen = function() {
        job.socket.send(request);
    }

    job.socket.onmessage = function(msg) {
        if (msg.data[0] === DELIM) {
            const fields = msg.data.split(DELIM);
            if (fields[1] === "state") {
                job.viewId = fields[7];
            } else if (fields[1] === "too-large") {
                failExport("too large: the maximum is " + fields[2] + " x " + fields[3]);
            } else if (fields[1] !== "closed") {
                failExport("failed: " + fields[1]);
            }
            return;
        }

        if (job.firstPixel === null) {
            job.firstPixel = Date.now();
        }

        job.received += readPixels(msg.data, job.image);
        if (job.received >= job.total) {
            job.done = true;
            job.socket.close();
            saveExport(job);
        }
    }

    job.socket.onclose = function() {
        if (!job.done) {
            failExport("failed: connection closed at " + percent(job) + "%");
        }
    }
}

async function saveExport(job) {
    // Encoding a large PNG takes a while: the bar works again, with the time elapsed still counting (see showExportProgress).
    job.encoding = true;
    showExportProgress();

    try {
        const canvas = new OffscreenCanvas(job.width, job.height);
        canvas.getContext("2d").putImageData(job.image, 0, 0);
        const blob = await canvas.convertToBlob({ type: "image/png" });
        // e.g. mandelbrot-<viewId>-1920x1080-shift-20-amp1.5.png
        const filename = fractalName() + "-" + job.viewId + "-" + job.width + "x" + job.height +
            paletteSuffix(job.shift, job.amplify) + ".png";
        saveBlob(blob, filename);
        const took = formatSeconds(secondsSince(job.started));
        endExport(1, took, "saved " + filename + " in " + took);
    } catch (e) {
        console.log("saveExport", e);
        failExport("failed: " + e.message);
    }
}

function endExport(value, text, tooltip) {
    const job = _exportJob;
    if (!job) {
        return;
    }

    job.done = true;
    clearInterval(job.timer);
    if (job.socket.readyState === WebSocket.CONNECTING || job.socket.readyState === WebSocket.OPEN) {
        job.socket.close();
    }

    _exportJob = null;
    document.title = _title;
    showBar(_exportProgress, _exportStatus, value, text, tooltip);
    setNavigation();
}

// A failed export stops its bar at the pixels received and says why.
function failExport(message) {
    const job = _exportJob;
    endExport(job ? job.received / job.total : 0, message, "");
}

function showExportProgress() {
    const job = _exportJob;
    if (!job || (job.done && !job.encoding)) {
        return;
    }

    const elapsed = formatSeconds(secondsSince(job.started));
    if (job.encoding) {
        showBar(_exportProgress, _exportStatus, null, elapsed, "encoding PNG: " + elapsed + " elapsed");
        document.title = "encoding - " + _title;
        return;
    }

    if (job.received === 0) {
        showBar(_exportProgress, _exportStatus, null, elapsed, "computing " + job.width + " x " + job.height + ": " + elapsed + " elapsed");
        document.title = "computing - " + _title;
        return;
    }

    const left = formatSeconds(secondsLeft(job.received, job.total, job.firstPixel));
    showBar(_exportProgress, _exportStatus, job.received / job.total, left,
        "about " + left + " left (" + job.received.toLocaleString() + " / " + job.total.toLocaleString() + " px)");
    document.title = percent(job) + "% - " + _title;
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

// Remaining time from the average rate since the first pixel. Columns through the set cost more, so it wobbles.
function secondsLeft(received, total, firstPixel) {
    const rate = received / Math.max(secondsSince(firstPixel), 0.001);
    return (total - received) / rate;
}

function percent(job) {
    return Math.floor(100 * job.received / job.total);
}

function formatSeconds(seconds) {
    const whole = Math.round(seconds);
    const minutes = Math.floor(whole / 60);
    return minutes > 0 ? minutes + "m " + (whole % 60) + "s" : whole + "s";
}

