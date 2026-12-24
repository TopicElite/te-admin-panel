// Voice scripts are only reached through te_bridge's area voice: their resource names, exports and events appear in
// code only inside the providers (te_bridge/integrations/areas/voice/). Comments and documentation may name them.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');
const PROVIDERS = 'te_bridge/integrations/areas/voice/';
const NAMES = /yaca|pma-voice|saltychat|mumble-voip|mumble:|tokovoip/i;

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

/** Lines of Lua code naming a voice script, comments removed (`--` to the end of the line, `--[[ ]]` blocks). */
function voiceNames(source) {
    const code = source.replace(/--\[(=*)\[[\s\S]*?\]\1\]/g, m => m.replace(/[^\n]/g, ' '));
    const found = [];
    code.split(/\r?\n/).forEach((line, i) => {
        if (NAMES.test(line.replace(/--.*$/, ''))) found.push(i + 1);
    });
    return found;
}

test('detector: finds a voice script in code, not in a comment', () => {
    assert.deepEqual(voiceNames('exports["pma-voice"]:setRadioChannel(1)\n'), [1]);
    assert.deepEqual(voiceNames('-- F11 = pma-voice\nlocal x = 1 -- saltychat\n--[[ yaca ]]\n'), []);
});

test('voice scripts appear in code only inside the te_bridge voice providers', () => {
    const offenders = [];
    for (const resource of resources()) {
        for (const file of luaFiles(path.join(ROOT, resource))) {
            const rel = path.relative(ROOT, file).split(path.sep).join('/');
            if (rel.startsWith(PROVIDERS)) continue;
            for (const line of voiceNames(fs.readFileSync(file, 'utf8'))) offenders.push(`${rel}:${line}`);
        }
    }
    assert.deepEqual(offenders, [], 'call the voice area of te_bridge instead of a voice script');
});
