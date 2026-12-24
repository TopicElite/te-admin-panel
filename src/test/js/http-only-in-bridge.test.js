// HTTP in the game resources lives in one file: te_bridge/server/core/http.lua signs every request and holds the
// keys. Any other te_* Lua file calling SetHttpHandler or PerformHttpRequest would bypass the signature, the IP list
// and the fixed external targets, so it fails here. Comments do not count.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');
const ALLOWED = 'te_bridge/server/core/http.lua';
const SKIP_DIRS = new Set(['node_modules', '.git', 'build', 'dist']);

function stripComments(src) {
    // Block comments, then line comments outside of strings. Long strings are rare in these files and kept.
    src = src.replace(/--\[(=*)\[[\s\S]*?\]\1\]/g, '');
    return src.split('\n').map((line) => {
        let quote = null;
        for (let i = 0; i < line.length; i++) {
            const c = line[i];
            if (quote) {
                if (c === '\\') { i++; continue; }
                if (c === quote) quote = null;
                continue;
            }
            if (c === '\'' || c === '"') quote = c;
            else if (c === '-' && line[i + 1] === '-') return line.slice(0, i);
        }
        return line;
    }).join('\n');
}

function luaFiles(dir, out) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        if (SKIP_DIRS.has(entry.name)) continue;
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) luaFiles(full, out);
        else if (entry.name.endsWith('.lua')) out.push(full);
    }
    return out;
}

function offenders(files) {
    const found = [];
    for (const file of files) {
        const rel = path.relative(ROOT, file).split(path.sep).join('/');
        if (rel === ALLOWED) continue;
        const code = stripComments(fs.readFileSync(file, 'utf8'));
        code.split('\n').forEach((line, i) => {
            if (/\b(SetHttpHandler|PerformHttpRequest)\b/.test(line)) found.push(`${rel}:${i + 1}: ${line.trim()}`);
        });
    }
    return found;
}

test('comments are ignored, calls are found', () => {
    assert.equal(stripComments('-- PerformHttpRequest(url)\nlocal x = 1').includes('PerformHttpRequest'), false);
    assert.equal(stripComments('--[[ SetHttpHandler ]] local y').includes('SetHttpHandler'), false);
    assert.equal(stripComments('local s = "--" PerformHttpRequest(u)').includes('PerformHttpRequest'), true);
});

test('only te_bridge/server/core/http.lua uses SetHttpHandler or PerformHttpRequest', () => {
    const dirs = fs.readdirSync(ROOT, { withFileTypes: true })
        .filter((e) => e.isDirectory() && e.name.startsWith('te_'))
        .map((e) => path.join(ROOT, e.name));
    assert.ok(dirs.length > 0, 'no te_* resources found');
    const files = dirs.flatMap((d) => luaFiles(d, []));
    assert.ok(files.some((f) => f.endsWith(path.join('te_bridge', 'server', 'core', 'http.lua'))), 'http.lua not found');
    assert.deepEqual(offenders(files), []);
});
