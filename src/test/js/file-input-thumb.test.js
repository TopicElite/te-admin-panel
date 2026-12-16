// static/js/file-input.js must register teThumbMissing with TEActions (static/js/actions.js).
// Both files run as classic scripts in one global scope, as in fragments/layout.html. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');

function page(images) {
    const docListeners = {};
    const winListeners = {};
    const warnings = [];
    const document = {
        addEventListener(type, fn) { (docListeners[type] = docListeners[type] || []).push(fn); },
        querySelectorAll(selector) { return selector === 'img[data-action-error]' ? images : []; },
    };
    const window = {
        addEventListener(type, fn) { (winListeners[type] = winListeners[type] || []).push(fn); },
    };
    const context = vm.createContext({
        document, window, setTimeout,
        console: { warn: (msg) => warnings.push(msg), log() {}, error() {} },
    });
    // `const` at the top of actions.js lands in the shared global lexical scope, not on `window`.
    vm.runInContext(fs.readFileSync(path.join(JS, 'actions.js'), 'utf8'), context);
    vm.runInContext(fs.readFileSync(path.join(JS, 'file-input.js'), 'utf8'), context);
    return { docListeners, winListeners, warnings };
}

function brokenImage() {
    return {
        complete: true, naturalWidth: 0, hidden: false,
        dataset: { actionError: 'teThumbMissing' },
        getAttribute: (name) => (name === 'src' ? '/pictures/missing.png' : null),
    };
}

test('an image that failed before load is hidden by teThumbMissing', () => {
    const img = brokenImage();
    const { winListeners, warnings } = page([img]);
    winListeners.load.forEach((fn) => fn());
    assert.equal(img.hidden, true);
    assert.deepEqual(warnings, []);
});

test('an image that fails later is hidden through the error capture', () => {
    const img = brokenImage();
    const { docListeners, warnings } = page([]);
    docListeners.error.forEach((fn) => fn({ target: img }));
    assert.equal(img.hidden, true);
    assert.deepEqual(warnings, []);
});
