// scripts/ci/check-staff-optional.sh: no resource may require te_staff (manifest dependency or direct exports call).
// Each case builds resources in a temporary folder and runs the script there. Needs bash (Git Bash on Windows).
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');

const SCRIPT = path.join(__dirname, '../../../scripts/ci/check-staff-optional.sh');

function run(resources) {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'staff-optional-'));
    try {
        for (const [name, r] of Object.entries(resources)) {
            fs.mkdirSync(path.join(dir, name), { recursive: true });
            fs.writeFileSync(path.join(dir, name, 'fxmanifest.lua'), ["fx_version 'cerulean'", ...(r.manifest || []), ''].join('\n'));
            for (const [file, text] of Object.entries(r.files || {})) {
                fs.mkdirSync(path.dirname(path.join(dir, name, file)), { recursive: true });
                fs.writeFileSync(path.join(dir, name, file), text);
            }
        }
        const env = { ...process.env };
        delete env.GITHUB_ACTIONS;
        const res = spawnSync('bash', [SCRIPT], { cwd: dir, env, encoding: 'utf8' });
        return { status: res.status, output: res.stdout + res.stderr };
    } finally {
        fs.rmSync(dir, { recursive: true, force: true });
    }
}

test('resources without te_staff pass', () => {
    const r = run({
        te_a: { manifest: ["dependencies { 'te_bridge' }"], files: { 'server/main.lua': 'exports.te_bridge:version()\n' } },
        te_staff: { manifest: ["dependency 'te_bridge'"], files: { 'server/x.lua': 'exports.te_staff:foo()\n' } },
    });
    assert.equal(r.status, 0, r.output);
});

test('a dependency on te_staff fails, in every spelling', () => {
    for (const line of ["dependency 'te_staff'", "dependencies { 'te_bridge', 'te_staff' }", "shared_script '@te_staff/x.lua'"]) {
        const r = run({ te_a: { manifest: [line] } });
        assert.equal(r.status, 1, line);
        assert.match(r.output, /te_staff/);
    }
    const multi = run({ te_a: { manifest: ['dependencies {', "    'te_bridge',", "    'te_staff',", '}'] } });
    assert.equal(multi.status, 1, multi.output);
    assert.match(multi.output, /1 finding/);
});

test('a direct call of te_staff fails, a comment or te_bridge does not', () => {
    assert.equal(run({ te_a: { files: { 'server/a.lua': 'exports["te_staff"]:openMenu()\n' } } }).status, 1);
    assert.equal(run({ te_a: { files: { 'server/a.lua': 'local x = exports.te_staff\n' } } }).status, 1);
    assert.equal(run({ te_a: { files: { 'server/a.lua': '-- exports.te_staff:openMenu() is not used\n' } } }).status, 0);
    assert.equal(run({ te_a: { files: { 'server/a.lua': 'local exports_te_staffish = 1\n' } } }).status, 0);
    assert.equal(run({ te_bridge: { files: { 'server/a.lua': 'pcall(function() return exports.te_staff:x() end)\n' } } }).status, 0);
});

test('a dependency named like te_staff is no finding', () => {
    assert.equal(run({ te_a: { manifest: ["dependency 'te_staff_extra'"] } }).status, 0);
});
