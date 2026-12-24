// scripts/ci/check-update-keep.sh: the globs of te_update_keep in a manifest must be usable for the panel's updates.
// Each case builds resources in a temporary folder and runs the script there. Needs bash (Git Bash on Windows).
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');

const SCRIPT = path.join(__dirname, '../../../scripts/ci/check-update-keep.sh');

function run(manifests) {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'update-keep-'));
    try {
        for (const [name, text] of Object.entries(manifests)) {
            fs.mkdirSync(path.join(dir, name), { recursive: true });
            fs.writeFileSync(path.join(dir, name, 'fxmanifest.lua'), "fx_version 'cerulean'\nversion '1.0.0'\n" + text + '\n');
        }
        const env = { ...process.env };
        delete env.GITHUB_ACTIONS;
        const res = spawnSync('bash', [SCRIPT], { cwd: dir, env, encoding: 'utf8' });
        return { status: res.status, output: res.stdout + res.stderr };
    } finally {
        fs.rmSync(dir, { recursive: true, force: true });
    }
}

test('relative globs over several lines pass, a manifest without the entry too', () => {
    const r = run({
        te_a: "te_update_keep {\n    'config/garages.lua', -- generated\n    \"data/*.json\",\n}",
        te_b: "te_update_keep 'stream/custom/**'",
        te_c: '',
    });
    assert.equal(r.status, 0, r.output);
    assert.match(r.output, /2 manifest\(s\)/);
});

test('absolute, escaping and all-covering globs fail', () => {
    for (const glob of ['/etc/x', '../x', 'a/../b', 'a//b', '**', 'fxmanifest.lua', 'a\\\\b']) {
        const r = run({ te_a: `te_update_keep { '${glob}' }` });
        assert.equal(r.status, 1, `${glob}: ${r.output}`);
    }
});

test('a second entry fails, a commented one does not count', () => {
    assert.equal(run({ te_a: "te_update_keep { 'a.lua' }\nte_update_keep { 'b.lua' }" }).status, 1);
    assert.equal(run({ te_a: "-- te_update_keep { '**' }\nte_update_keep { 'b.lua' }" }).status, 0);
});
