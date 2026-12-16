// static/js/txadmin-config.js: .cfg syntax highlighting (escaped HTML with hl-* spans).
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
    // No #cfg-root: the page part returns early, only the highlighter remains.
    const document = { getElementById() { return null; } };
    vm.runInContext(fs.readFileSync(path.join(JS, 'txadmin-config.js'), 'utf8'), vm.createContext({ window, document }));
    return window.TETxConfigHighlight;
}

test('set: command, convar name, value', () => {
    const { line } = load();
    assert.equal(line('set sv_hostname "My <Server>"'),
        '<span class="hl-cmd">set</span> <span class="hl-var">sv_hostname</span> <span class="hl-str">&quot;My &lt;Server&gt;&quot;</span>');
    assert.equal(line('setr game_mode relaxed'),
        '<span class="hl-cmd">setr</span> <span class="hl-var">game_mode</span> <span class="hl-str">relaxed</span>');
});

test('resources, exec paths and principals', () => {
    const { classifyWord } = load();
    assert.equal(classifyWord('ox_lib', 1, 'ensure'), 'res');
    assert.equal(classifyWord('configs/perms.cfg', 1, 'exec'), 'path');
    assert.equal(classifyWord('@ox_lib/x.cfg', 1, 'exec'), 'res');
    assert.equal(classifyWord('allow', 3, 'add_ace'), 'allow');
    assert.equal(classifyWord('DENY', 3, 'add_ace'), 'deny');
    assert.equal(classifyWord('group.admin', 1, 'add_ace'), 'prin');
    assert.equal(classifyWord('[core]', 1, 'unknown'), 'res');
    assert.equal(classifyWord('plain', 1, 'unknown'), null);
});

test('comments, numbers and booleans', () => {
    const { line } = load();
    assert.equal(line('  # note'), '<span class="hl-cmt">  # note</span>');
    assert.equal(line('sv_maxclients 48 // max'),
        '<span class="hl-cmd">sv_maxclients</span> <span class="hl-num">48</span> <span class="hl-cmt">// max</span>');
    assert.equal(line('set x true'), '<span class="hl-cmd">set</span> <span class="hl-var">x</span> <span class="hl-bool">true</span>');
});

test('JSON continuation lines colour numbers inside brackets', () => {
    const { line } = load();
    assert.equal(line('[150,true]'),
        '<span class="hl-punct">[</span><span class="hl-num">150</span><span class="hl-punct">,</span><span class="hl-bool">true</span><span class="hl-punct">]</span>');
});

test('cfg keeps an empty last line visible', () => {
    const { cfg } = load();
    assert.equal(cfg('a\n'), '<span class="hl-cmd">a</span>\n\n ');
});
