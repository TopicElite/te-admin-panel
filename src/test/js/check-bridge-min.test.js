// scripts/ci/check-bridge-min.sh: a resource that uses te_bridge must carry `te_bridge_min 'X.Y.Z'` in its manifest.
// Each case builds resources in a temporary folder and runs the script there. Needs bash (Git Bash on Windows).
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');

const SCRIPT = path.join(__dirname, '../../../scripts/ci/check-bridge-min.sh');

function manifest(lines) {
    return ["fx_version 'cerulean'", "game 'gta5'", "version '1.0.0'", ...lines, ''].join('\n');
}

// resources: { name: { manifest: [lines], files: { 'server/main.lua': 'text' } } } → { status, output }
function run(resources, args = []) {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'bridge-min-'));
    try {
        for (const [name, r] of Object.entries(resources)) {
            fs.mkdirSync(path.join(dir, name), { recursive: true });
            fs.writeFileSync(path.join(dir, name, 'fxmanifest.lua'), manifest(r.manifest || []));
            for (const [file, text] of Object.entries(r.files || {})) {
                fs.mkdirSync(path.dirname(path.join(dir, name, file)), { recursive: true });
                fs.writeFileSync(path.join(dir, name, file), text);
            }
        }
        const env = { ...process.env };
        delete env.GITHUB_ACTIONS;
        const res = spawnSync('bash', [SCRIPT, ...args], { cwd: dir, env, encoding: 'utf8' });
        return { status: res.status, output: res.stdout + res.stderr };
    } finally {
        fs.rmSync(dir, { recursive: true, force: true });
    }
}

test('dependency on te_bridge with te_bridge_min passes', () => {
    const r = run({ te_example: { manifest: ["dependencies { 'te_bridge', 'ox_lib' }", "te_bridge_min '1.1.0'"] } });
    assert.equal(r.status, 0, r.output);
});

test('dependency on te_bridge without te_bridge_min fails', () => {
    const r = run({ te_example: { manifest: ['dependencies {', "    'te_bridge',", '}'] } });
    assert.equal(r.status, 1, r.output);
    assert.match(r.output, /te_example uses te_bridge but its manifest has no te_bridge_min/);
});

test('loading @te_bridge/imports/lib.lua counts as use', () => {
    const r = run({ te_example: { manifest: ["shared_script '@te_bridge/imports/lib.lua'"] } });
    assert.equal(r.status, 1, r.output);
});

test('a call through exports in code counts as use, without any manifest entry', () => {
    for (const call of ['exports["te_bridge"]:getJob(src)', "exports['te_bridge']:getJob(src)", 'exports.te_bridge:getJob(src)']) {
        const r = run({ te_example: { files: { 'server/main.lua': `local job = ${call}\n` } } });
        assert.equal(r.status, 1, `${call}: ${r.output}`);
    }
});

test('a resource without te_bridge passes, even when a comment names it', () => {
    const r = run({
        te_example: {
            manifest: ['-- works with or without te_bridge', "dependency 'ox_lib'"],
            files: { 'client/main.lua': '-- exports.te_bridge is not needed here\nprint("hi")\n' },
        },
    });
    assert.equal(r.status, 0, r.output);
});

test('a te_bridge_min that is not X.Y.Z fails', () => {
    for (const value of ['1.1', '1.1.0-rc.1', 'latest', '']) {
        const r = run({ te_example: { manifest: ["dependency 'te_bridge'", `te_bridge_min '${value}'`] } });
        assert.equal(r.status, 1, `'${value}': ${r.output}`);
    }
});

test('two te_bridge_min entries fail', () => {
    const r = run({ te_example: { manifest: ["dependency 'te_bridge'", "te_bridge_min '1.0.0'", "te_bridge_min '1.1.0'"] } });
    assert.equal(r.status, 1, r.output);
});

test('te_bridge itself is skipped', () => {
    const r = run({ te_bridge: { files: { 'server/x.lua': 'exports.te_bridge:version()\n' } } });
    assert.equal(r.status, 0, r.output);
});

test('--max: te_bridge_min newer than the shipped te_bridge fails, a pre-release counts as its version', () => {
    const res = { te_example: { manifest: ["dependency 'te_bridge'", "te_bridge_min '1.1.0'"] } };
    assert.equal(run(res, ['--max', '1.0.3']).status, 1);
    assert.equal(run(res, ['--max', '1.1.0']).status, 0);
    assert.equal(run(res, ['--max', '1.1.0-rc.1']).status, 0);
    // the working tree between releases: te_bridge 1.1.0-SNAPSHOT ships what 1.1.0 will (te_bridge judges it the same)
    assert.equal(run(res, ['--max', '1.1.0-SNAPSHOT']).status, 0);
    assert.equal(run(res, ['--max', '1.0.5-SNAPSHOT']).status, 1);
    assert.equal(run(res, ['--max', '1.10.0']).status, 0);
    assert.equal(run(res, ['--max', 'x']).status, 2);
});

test('named folders: only those are checked', () => {
    const resources = {
        te_good: { manifest: ["dependency 'te_bridge'", "te_bridge_min '1.0.0'"] },
        te_bad: { manifest: ["dependency 'te_bridge'"] },
    };
    assert.equal(run(resources, ['te_good']).status, 0);
    assert.equal(run(resources).status, 1);
});
