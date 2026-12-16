// Lua of the te_* resources: rules against expensive calls.
// 1. The core object of a framework (exports["qb-core"]:GetCoreObject(), exports.es_extended:getSharedObject())
//    is serialized across the resource border on every call (about 27 ms on the client). Only
//    te_bridge/shared/framework_object.lua fetches and caches it (FrameworkObject.get).
// 2. A loop that waits Wait(0) runs every frame: no export call directly inside it (listen to an event or keep a
//    value from outside the loop instead).
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');
const CACHE_FILE = 'te_bridge/shared/framework_object.lua';

function luaFiles() {
    const out = [];
    const walk = (dir) => {
        for (const entry of fs.readdirSync(path.join(ROOT, dir), { withFileTypes: true })) {
            const rel = path.posix.join(dir, entry.name);
            if (entry.isDirectory()) {
                if (entry.name === 'node_modules' || entry.name.startsWith('.')) continue;
                walk(rel);
            } else if (entry.name.endsWith('.lua')) {
                out.push(rel);
            }
        }
    };
    for (const entry of fs.readdirSync(ROOT, { withFileTypes: true })) {
        if (entry.isDirectory() && entry.name.startsWith('te_')) walk(entry.name);
    }
    return out;
}

// Lua without comments; strings stay (a call inside a string would not run, but none is written that way).
function code(src) {
    return src.replace(/--\[(=*)\[[\s\S]*?\]\1\]/g, '').replace(/--.*$/gm, '');
}

const FILES = luaFiles();

test('the te_* resources have Lua files', () => {
    assert.ok(FILES.length > 50, `only ${FILES.length} Lua files found`);
    assert.ok(FILES.includes(CACHE_FILE), `${CACHE_FILE} is missing`);
});

test('only the cache fetches the framework core object', () => {
    const found = [];
    for (const file of FILES) {
        if (file === CACHE_FILE) continue;
        code(fs.readFileSync(path.join(ROOT, file), 'utf8')).split('\n').forEach((line, i) => {
            if (/\b(GetCoreObject|getSharedObject|GetSharedObject)\b/.test(line)) found.push(`${file}:${i + 1}: ${line.trim()}`);
        });
    }
    assert.deepEqual(found, [], 'use FrameworkObject.get("qb" | "esx") from te_bridge instead:\n' + found.join('\n'));
});

test('no export call directly inside a Wait(0) loop', () => {
    const found = [];
    for (const file of FILES) {
        const lines = code(fs.readFileSync(path.join(ROOT, file), 'utf8')).split('\n');
        for (let i = 0; i < lines.length; i++) {
            const open = lines[i].match(/^(\s*)while\b.*\bdo\s*$/);
            if (!open) continue;
            const indent = open[1].length;
            let end = i + 1;
            while (end < lines.length && !(lines[end].match(/^(\s*)end\b/) && lines[end].match(/^(\s*)/)[1].length === indent)) end++;
            const body = lines.slice(i + 1, end);
            if (!body.some((l) => /\bWait\(\s*0\s*\)/.test(l))) continue;
            body.forEach((l, k) => {
                if (/\bexports\s*(\.|\[)/.test(l)) found.push(`${file}:${i + 2 + k}: ${l.trim()}`);
            });
        }
    }
    assert.deepEqual(found, [], 'export calls in a loop that runs every frame:\n' + found.join('\n'));
});
