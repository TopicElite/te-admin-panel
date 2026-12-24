// What an export returns has to survive the way to the other resource. FiveM packs the results without holes
// (scheduler.lua, set_array('without_hole')): from the first nil on everything is lost, so `return nil, reason` arrives
// as nothing at all. An export that gives a reason starts with false (or a value), never with nil.
// Followed are the returns of the export itself, of the functions it hands its result on from, and of wrappers.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { tokenize, readResource, holesIn } = require('./lua-exports.js');

const ROOT = path.join(__dirname, '../../..');

test('holesIn finds the reason that gets lost', () => {
    const check = (body, args = '') => {
        const dir = fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'exports-'));
        fs.mkdirSync(path.join(dir, 'te_x'));
        fs.writeFileSync(path.join(dir, 'te_x/a.lua'), `${args}\n${body}`);
        const found = holesIn(readResource(dir, 'te_x')).map((f) => f.name);
        fs.rmSync(dir, { recursive: true });
        return found;
    };
    assert.deepEqual(check("exports('a', function() return nil, 'why' end)"), ['a']);
    assert.deepEqual(check("exports('a', function() return true, nil, 'why' end)"), ['a']);
    assert.deepEqual(check("exports('a', function() return x and y or nil, 'why' end)"), ['a']);
    assert.deepEqual(check("exports('a', function() local v, why = f() return v, why end)"), ['a']);
    assert.deepEqual(check("exports('a', function() return false, 'why' end)"), []);
    assert.deepEqual(check("exports('a', function() local v, why = f() return v or false, why end)"), []);
    assert.deepEqual(check("exports('a', function() return nil end)"), []);
    assert.deepEqual(check("exports('a', function() return { cb = function() return nil, 1 end } end)"), []);
    assert.deepEqual(check("exports('a', A.b)", "function A.b() return helper() end local function helper() return nil, 'x' end"), ['a']);
    assert.deepEqual(check("exports('a', wrap(function() return nil, 'x' end))",
        'local function wrap(fn) return function(...) return fn(...) end end'), ['a']);
    assert.deepEqual(check("exports('a', wrap(function() return nil, 'x' end))",
        'local function wrap(fn) return function(...) local v, r = fn(...) return v or { error = r } end end'), []);
    assert.equal(tokenize("a -- nil, 'x'\n--[[ b ]] c").map((t) => t.v).join(' '), 'a c');
});

test('no export of a te_ resource returns nil and a reason', () => {
    const resources = fs.readdirSync(ROOT)
        .filter((name) => name.startsWith('te_') && fs.existsSync(path.join(ROOT, name, 'fxmanifest.lua')));
    assert.ok(resources.length > 0);
    const problems = [];
    let exportsSeen = 0;
    for (const folder of resources) {
        const resource = readResource(ROOT, folder);
        exportsSeen += resource.exported.length;
        for (const hole of holesIn(resource)) {
            problems.push(`${folder}: export ${hole.name}: ${hole.file}:${hole.line} returns ${hole.text}`);
        }
    }
    assert.ok(exportsSeen > 0, 'exports found');
    assert.deepEqual(problems, [], 'return false and the reason (`value or false, reason`), then adapt the callers that compare with nil');
});
