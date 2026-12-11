// _url set above

const DELIM = ",";
const BACKGROUND = "#444444";
const HEADER_FOOTER_HEIGHT = 100;

const _scene = document.getElementById("scene");
const _scene2d = _scene && _scene.getContext("2d", { alpha: false }); // { alpha: false } turns off the transparency to improve paint consistency and performance
const _move = document.getElementById("move");
const _zoomIn = document.getElementById("zoom-in");
const _zoomOut = document.getElementById("zoom-out");
const _download = document.getElementById("download");
const _exportWidth = document.getElementById("export-width");
const _exportHeight = document.getElementById("export-height");
const _exportButton = document.getElementById("export");
const _exportProgress = document.getElementById("export-progress");
const _exportStatus = document.getElementById("export-status");
const _colourPicker = document.getElementById("colour");
const _shiftInput = document.getElementById("shift");
const _amplifyInput = document.getElementById("amplify");
const _saveStateButton = document.getElementById("save-state");
const _stateFile = document.getElementById("state-file");
const _title = document.title;
const _origCursor = _scene && _scene.style.cursor;
let _subscribed = false;
let _stream = false;
let _progress = 0;
let _minRe = null;
let _minIm = null;
let _maxRe = null;
let _maxIm = null;
let _zoomed = null;
let _viewId = null;
let _exportJob = null;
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
    if (_subscribed) {
        stopStream();
    }

    setCanvasDimensions();
    setDownload(false);
    _progress = 0;
    setProgress();

    _stream = new WebSocket(_url);
    _stream.onopen = function() {
        _subscribed = true;
        console.log("_stream.onopen", _stream);
        _stream.send(_scene.width + DELIM + _scene.height + DELIM + state + paletteParams());
    }

    _stream.onclose = function(msg) {
        _subscribed = false;
        console.log("_stream.onclose", _stream, msg);
    }

    _stream.onerror = function(msg) {
        _subscribed = false;
        console.log("_stream.onerror", _stream, msg);
    }

    _stream.onmessage = function(msg) {
        // console.log("_stream.onmessage", _stream, msg);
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
            }

            console.log(msg.data);
            return;
        }

        // FORMAT: xpx,ypx,r10,g10,b10,[every 5]...
        const pixels = msg.data.split(DELIM);

        // if (pixels[0] === "0") {
        //     console.log(msg.data);
        // }

        let count = 0;
        for (let i = 0; i < pixels.length; i = i + 5) {
            const xpx = parseInt(pixels[i]);
            // Last split is always ','
            if (xpx >= 0 && xpx < _scene.width) { // || xpx === 0 // _scene.width - 1
                const ypx = parseInt(pixels[i + 1]);
                const red = parseInt(pixels[i + 2]);
                const green = parseInt(pixels[i + 3]);
                const blue = parseInt(pixels[i + 4]);
                const colour = '#' + toHex(red) + toHex(green) + toHex(blue);

                // if (ypx === 0) {
                //     console.info(i + '=' + xpx + '/' + ypx + '/' + colour);
                // }

                // requestAnimationFrame(() => {
                _scene2d.fillStyle = colour;
                _scene2d.fillRect(xpx, ypx, 1, 1);
                // });

                count++;
            }
        }

        _progress += count;
        setProgress();
    }
}

// Two hex digits per channel, so channels below 16 still form a valid colour.
function toHex(channel) {
    return channel.toString(16).padStart(2, '0');
}

function stopStream() {
    if (!_subscribed) {
        console.log("Already closed ... returning early");
        return;
    }

    if (!_stream) {
        console.log("Never started or something happened ... returning early")
        return;
    }

    _stream.send(",close");
    _stream.close();
    _subscribed = false;
}

function setCanvasDimensions() {
    if (_scene) {
        const width = window.innerWidth;
        const height = window.innerHeight - HEADER_FOOTER_HEIGHT;

        // Resizing the canvas will clear it so only resize when there is a change of canvas size to reduce flicker effect.
        if (_scene.width !== width || _scene.height !== height) {
            _scene.width = window.innerWidth;
            _scene.height = window.innerHeight - HEADER_FOOTER_HEIGHT;

            // When resizing, set the canvas to a dark grey instead of the default black when transparency is turned off
            _scene2d.fillStyle = BACKGROUND;
            _scene2d.fillRect(0, 0, _scene.width, _scene.height);
        }
    }
}

setCanvasDimensions();

function setProgress() {
    const progO = document.getElementById("progress");
    if (progO) {
        const total = _scene.width * _scene.height;
        progO.innerText = _progress + " / " + (_scene.width * _scene.height);
        if (_progress >= total) {
            console.info("Received all data, closing ws ...");
            stopStream();
            setDownload(true);
        }
    }
}

setProgress();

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

function toggleMoveCursor() {
    if (_move) {
        if (canMove()) {
            _scene.style.cursor = "crosshair"; // grabbing
        } else {
            _scene.style.cursor = _origCursor;
        }
    }
}

// Moving and zooming are relative to the current coordinates, which are unknown until the server sends the first state.
function setNavigation() {
    const disabled = _minRe === null;
    for (const control of [_zoomIn, _zoomOut, _move, _saveStateButton]) {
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

// PNG is lossless, and each pixel was painted as an exact 1x1 rect, so the file matches the server's output.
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
        setExportStatus("size must be whole numbers from 1 to " + _exportWidth.max + " x " + _exportHeight.max);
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
    // The colour, shift and amplify are captured with the coordinates, so the file matches the image on screen.
    const request = width + DELIM + height + DELIM + "view" + DELIM + _minRe + DELIM + _minIm + DELIM + _zoomed + paletteParams();

    _exportJob = job;
    setNavigation();
    _exportProgress.hidden = false;
    _exportProgress.removeAttribute("value"); // indeterminate until the first pixels arrive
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
                endExport("too large: the maximum is " + fields[2] + " x " + fields[3]);
            } else if (fields[1] !== "closed") {
                endExport("failed: " + fields[1]);
            }
            return;
        }

        if (job.firstPixel === null) {
            job.firstPixel = Date.now();
        }

        // FORMAT: xpx,ypx,r10,g10,b10,[every 5]...
        const pixels = msg.data.split(DELIM);
        const data = job.image.data;
        let count = 0;
        for (let i = 0; i + 4 < pixels.length; i = i + 5) {
            const offset = (parseInt(pixels[i + 1]) * width + parseInt(pixels[i])) * 4;
            data[offset] = parseInt(pixels[i + 2]);
            data[offset + 1] = parseInt(pixels[i + 3]);
            data[offset + 2] = parseInt(pixels[i + 4]);
            data[offset + 3] = 255;
            count++;
        }

        job.received += count;
        if (job.received >= job.total) {
            job.done = true;
            job.socket.close();
            saveExport(job);
        }
    }

    job.socket.onclose = function() {
        if (!job.done) {
            endExport("failed: connection closed at " + percent(job) + "%");
        }
    }
}

async function saveExport(job) {
    clearInterval(job.timer);
    _exportProgress.removeAttribute("value");
    setExportStatus("encoding PNG ...");
    document.title = "encoding - " + _title;

    try {
        const canvas = new OffscreenCanvas(job.width, job.height);
        canvas.getContext("2d").putImageData(job.image, 0, 0);
        const blob = await canvas.convertToBlob({ type: "image/png" });
        // e.g. mandelbrot-<viewId>-1920x1080-shift-20-amp1.5.png
        const filename = fractalName() + "-" + job.viewId + "-" + job.width + "x" + job.height +
            paletteSuffix(job.shift, job.amplify) + ".png";
        saveBlob(blob, filename);
        endExport("saved " + filename + " in " + formatSeconds((Date.now() - job.started) / 1000));
    } catch (e) {
        console.log("saveExport", e);
        endExport("failed: " + e.message);
    }
}

function endExport(status) {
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
    _exportProgress.hidden = true;
    document.title = _title;
    setExportStatus(status);
    setNavigation();
}

function showExportProgress() {
    const job = _exportJob;
    if (!job || job.done) {
        return;
    }

    const elapsed = (Date.now() - job.started) / 1000;
    if (job.received === 0) {
        setExportStatus("computing " + job.width + " x " + job.height + " ... " + formatSeconds(elapsed));
        document.title = "computing - " + _title;
        return;
    }

    // Remaining time from the average rate since the first pixel. Columns through the set cost more, so it wobbles.
    const rate = job.received / Math.max((Date.now() - job.firstPixel) / 1000, 0.001);
    const remaining = (job.total - job.received) / rate;
    _exportProgress.value = job.received / job.total;
    setExportStatus(percent(job) + "% (" + job.received.toLocaleString() + " / " + job.total.toLocaleString() + " px), " +
        formatSeconds(elapsed) + " elapsed, about " + formatSeconds(remaining) + " left");
    document.title = percent(job) + "% - " + _title;
}

function percent(job) {
    return Math.floor(100 * job.received / job.total);
}

function formatSeconds(seconds) {
    const whole = Math.round(seconds);
    const minutes = Math.floor(whole / 60);
    return minutes > 0 ? minutes + "m " + (whole % 60) + "s" : whole + "s";
}

function setExportStatus(status) {
    if (_exportStatus) {
        _exportStatus.innerText = status;
    }
}

