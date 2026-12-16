// Client loops of the te_ resources: no export of another resource inside a loop that waits Wait(0). Such a loop runs
// every frame, and every cross-resource export call serializes its arguments and results (the profiler of the test
// PC showed it as the largest idle cost). Values that change rarely belong in a cache fed by events or state bags.
// Heuristic: only exports written in the loop body itself count, not those inside functions the loop calls.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');

// Loops that are allowed to call an export every frame, with the reason. Keep this list short.
const ALLOWED = {
};

function luaFiles(dir, out = []) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        if (entry.name.startsWith('.') || entry.name === 'node_modules' || entry.name === 'html' || entry.name === 'web') continue;
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) luaFiles(full, out);
        else if (entry.name.endsWith('.lua')) out.push(full);
    }
    return out;
}

function resources() {
    return fs.readdirSync(ROOT, { withFileTypes: true })
        .filter(e => e.isDirectory() && e.name.startsWith('te_') && fs.existsSync(path.join(ROOT, e.name, 'fxmanifest.lua')))
        .map(e => e.name);
}

const indentOf = line => line.match(/^\s*/)[0].length;
const stripComment = line => line.replace(/--.*$/, '');

/** Loops (`while … do` up to the `end` at the same indent) whose own body waits Wait(0) and calls an export. */
function hotLoopsWithExports(source) {
    const lines = source.split(/\r?\n/);
    const found = [];
    for (let i = 0; i < lines.length; i++) {
        const head = stripComment(lines[i]);
        if (!/^\s*while\b.*\bdo\s*$/.test(head)) continue;
        const indent = indentOf(lines[i]);
        let end = i + 1;
        while (end < lines.length && !(indentOf(lines[end]) === indent && /^\s*end\b/.test(lines[end]))) end++;
        const body = lines.slice(i + 1, end).map(stripComment);
        const everyFrame = body.some(l => /\bWait\(\s*0\s*\)/.test(l));
        const exportLine = body.findIndex(l => /\bexports\s*[.[]/.test(l));
        if (everyFrame && exportLine >= 0) found.push({ line: i + 1, exportLine: i + 2 + exportLine });
    }
    return found;
}

test('detector: finds an export in a Wait(0) loop and ignores slow loops', () => {
    const hot = 'CreateThread(function()\n    while true do\n        exports.x:y()\n        Wait(0)\n    end\nend)\n';
    const slow = 'CreateThread(function()\n    while true do\n        exports.x:y()\n        Wait(500)\n    end\nend)\n';
    assert.equal(hotLoopsWithExports(hot).length, 1);
    assert.equal(hotLoopsWithExports(slow).length, 0);
});

test('no export of another resource inside a Wait(0) loop', () => {
    const problems = [];
    for (const resource of resources()) {
        for (const file of luaFiles(path.join(ROOT, resource))) {
            const rel = path.relative(ROOT, file).split(path.sep).join('/');
            for (const hit of hotLoopsWithExports(fs.readFileSync(file, 'utf8'))) {
                const key = `${rel}:${hit.line}`;
                if (!ALLOWED[key]) problems.push(`${key} (export in line ${hit.exportLine})`);
            }
        }
    }
    assert.deepEqual(problems, [], 'cache the value (event, state bag) instead of calling an export every frame');
});

// The own character on the client (job, character id, loaded flag) is read through TE.getJob(), TE.getCharacterId()
// and TE.isLoaded() of te_bridge/imports/lib.lua: they keep a cache in the calling resource, fed by te_bridge's
// events. Calling the exports directly serializes the job table across the resource border on every call (up to
// 2.4 ms each in the profiler, from a garage loop every 750 ms). Only lib.lua (the cache) and client/player.lua
// (the exports themselves) may name them.
const PLAYER_GETTERS = /:\s*(getPlayerJob|getPlayerCharacterId|isPlayerLoaded)\s*\(/;
const PLAYER_GETTER_OWNERS = new Set(['te_bridge/imports/lib.lua', 'te_bridge/client/player.lua']);

test('detector: finds a direct call of a client player getter', () => {
    assert.ok(PLAYER_GETTERS.test("local job = exports.te_bridge:getPlayerJob()"));
    assert.ok(PLAYER_GETTERS.test("if bridge:isPlayerLoaded() then"));
    assert.ok(!PLAYER_GETTERS.test("local job = TE.getJob()"));
});

test('client player getters only through the TE cache', () => {
    const problems = [];
    for (const resource of resources()) {
        for (const file of luaFiles(path.join(ROOT, resource))) {
            const rel = path.relative(ROOT, file).split(path.sep).join('/');
            if (PLAYER_GETTER_OWNERS.has(rel)) continue;
            fs.readFileSync(file, 'utf8').split(/\r?\n/).forEach((line, i) => {
                if (PLAYER_GETTERS.test(stripComment(line))) problems.push(`${rel}:${i + 1}`);
            });
        }
    }
    assert.deepEqual(problems, [], 'use TE.getJob() / TE.getCharacterId() / TE.isLoaded() (cached) instead of the export');
});
