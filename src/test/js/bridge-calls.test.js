// te_bridge/imports/lib.lua handles a call to exports.te_bridge by its class while te_bridge restarts (keep it,
// wait for it, give up, repeat a registration). The class must be written down, never guessed: every export of
// te_bridge has exactly one entry in the table CALLS of lib.lua, and every entry names an export that exists.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');
const BRIDGE = path.join(ROOT, 'te_bridge');
const LIB = path.join(BRIDGE, 'imports/lib.lua');

function luaFiles(dir) {
    const out = [];
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) out.push(...luaFiles(full));
        else if (entry.name.endsWith('.lua')) out.push(full);
    }
    return out;
}

function bridgeExports() {
    const names = new Set();
    for (const file of luaFiles(BRIDGE)) {
        if (file === LIB) continue;
        const text = fs.readFileSync(file, 'utf8');
        for (const m of text.matchAll(/\bexports\(\s*["']([A-Za-z_]\w*)["']/g)) names.add(m[1]);
    }
    return names;
}

// The failure values of a callback (fail = { … }) may hold tables of their own: cut them out, braces balanced.
function withoutFailValues(block) {
    let out = '';
    let i = 0;
    for (const m of block.matchAll(/\bfail\s*=\s*\{/g)) {
        if (m.index < i) continue;
        out += block.slice(i, m.index);
        let depth = 0;
        let j = m.index + m[0].length - 1;
        for (; j < block.length; j++) {
            if (block[j] === '{') depth++;
            else if (block[j] === '}' && --depth === 0) break;
        }
        i = j + 1;
    }
    return out + block.slice(i);
}

function classified() {
    const text = fs.readFileSync(LIB, 'utf8');
    const start = text.indexOf('local CALLS = {');
    const end = text.indexOf('for kind, list in pairs(CALLS)', start);
    assert.ok(start > 0 && end > start, 'table CALLS in lib.lua');
    const block = withoutFailValues(text.slice(start + 'local CALLS = {'.length, end).replace(/--[^\n]*/g, ''));
    const counts = new Map();
    // the class tables themselves (queue = {, skip = { …) sit at the first level of the block
    const kinds = new Set(['queue', 'skip', 'register', 'forget', 'write', 'read']);
    for (const m of block.matchAll(/\b([A-Za-z_]\w*)\s*=\s*\{/g)) {
        if (kinds.has(m[1])) continue;
        counts.set(m[1], (counts.get(m[1]) || 0) + 1);
    }
    return counts;
}

test('every export of te_bridge has a class in lib.lua', () => {
    const counts = classified();
    const missing = [...bridgeExports()].filter((name) => !counts.has(name)).sort();
    assert.deepEqual(missing, [], 'add these exports to CALLS in te_bridge/imports/lib.lua');
});

test('every class entry names an existing export, once', () => {
    const exportsSet = bridgeExports();
    const counts = classified();
    const unknown = [...counts.keys()].filter((name) => !exportsSet.has(name)).sort();
    assert.deepEqual(unknown, [], 'entries in CALLS without an export of te_bridge');
    const twice = [...counts].filter(([, n]) => n > 1).map(([name]) => name).sort();
    assert.deepEqual(twice, [], 'entries in CALLS more than once');
});
