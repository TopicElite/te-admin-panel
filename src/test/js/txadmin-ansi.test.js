// static/js/txadmin.js: pure ANSI helpers of the console (SGR state, xterm colours, cut sequences).
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');

function load() {
    const window = {};
    // No #txadmin-root: the page part returns early, only the helpers remain.
    const document = { getElementById() { return null; } };
    vm.runInContext(fs.readFileSync(path.join(JS, 'txadmin.js'), 'utf8'), vm.createContext({ window, document }));
    return window.TETxAdminAnsi;
}

test('applySgr sets and resets colours and bold', () => {
    const { applySgr, emptyStyle } = load();
    const style = emptyStyle();
    applySgr(style, '1;31;44');
    assert.deepEqual({ ...style }, { fg: 31, bg: 44, bold: true, fgStyle: null });
    applySgr(style, '22;39;49');
    assert.deepEqual({ ...style }, { fg: null, bg: null, bold: false, fgStyle: null });
    applySgr(style, '92');
    applySgr(style, '');
    assert.deepEqual({ ...style }, { fg: null, bg: null, bold: false, fgStyle: null });
});

test('applySgr turns 256 and RGB foregrounds into inline colours and skips backgrounds', () => {
    const { applySgr, emptyStyle } = load();
    const style = emptyStyle();
    applySgr(style, '38;2;10;20;30');
    assert.equal(style.fgStyle, 'rgb(10,20,30)');
    assert.equal(style.fg, null);
    applySgr(style, '38;5;196;1');
    assert.equal(style.fgStyle, 'rgb(255,0,0)');
    assert.equal(style.bold, true);
    applySgr(style, '48;2;1;2;3;33');
    assert.equal(style.bg, null);
    assert.equal(style.fg, 33);
});

test('xterm256 leaves the base colours to the classes', () => {
    const { xterm256 } = load();
    assert.equal(xterm256(7), null);
    assert.equal(xterm256(16), 'rgb(0,0,0)');
    assert.equal(xterm256(232), 'rgb(8,8,8)');
    assert.equal(xterm256(255), 'rgb(238,238,238)');
});

test('splitPending holds back only the start of a real sequence', () => {
    const { splitPending } = load();
    const ESC = String.fromCharCode(27);
    assert.deepEqual([...splitPending('abc' + ESC + '[3')], ['abc', ESC + '[3']);
    assert.deepEqual([...splitPending('abc' + ESC)], ['abc', ESC]);
    assert.deepEqual([...splitPending('abc' + ESC + '[31m')], ['abc' + ESC + '[31m', '']);
    assert.deepEqual([...splitPending('a' + ESC + 'xyz')], ['a' + ESC + 'xyz', '']);
});
