// deploy/jar/start.sh as the launcher of panel updates, with a fake java on the PATH: each start of "java" runs the
// next step script of the test, which plays the panel (exit 75, write the update state, fail before or after the schema).
const { test } = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');

const SCRIPT = path.join(__dirname, '../../../deploy/jar/start.sh');
const skip = process.platform === 'win32' || (process.getuid && process.getuid() === 0)
    ? 'needs a POSIX shell and a user other than root' : false;

function setup(jars, steps) {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'te-launcher-'));
    fs.copyFileSync(SCRIPT, path.join(dir, 'start.sh'));
    fs.writeFileSync(path.join(dir, 'panel.env'), '');
    for (const jar of jars) fs.writeFileSync(path.join(dir, jar), '');
    const bin = path.join(dir, 'bin');
    fs.mkdirSync(bin);
    fs.writeFileSync(path.join(bin, 'java'), [
        '#!/bin/sh',
        'n=$(cat "$FAKE/count" 2>/dev/null || echo 0); n=$((n + 1)); echo $n > "$FAKE/count"',
        'while [ $# -gt 0 ]; do if [ "$1" = -jar ]; then shift 2; break; fi; shift; done',
        'echo "$PANEL_LAUNCHER_JAR $*" | sed "s/ *$//" >> "$FAKE/log"',
        '[ -f "$FAKE/step$n" ] || exit 0',
        '. "$FAKE/step$n"',
    ].join('\n'), { mode: 0o755 });
    const fake = path.join(dir, 'fake');
    fs.mkdirSync(fake);
    steps.forEach((body, i) => fs.writeFileSync(path.join(fake, `step${i + 1}`), body));
    return { dir, fake, update: path.join(dir, 'data/update') };
}

function run(env, ...args) {
    const r = spawnSync('sh', [path.join(env.dir, 'start.sh'), ...args], {
        env: { ...process.env, PATH: `${path.join(env.dir, 'bin')}:${process.env.PATH}`, FAKE: env.fake, JAVA_HOME: '' },
        encoding: 'utf8',
    });
    const log = fs.existsSync(path.join(env.fake, 'log')) ? fs.readFileSync(path.join(env.fake, 'log'), 'utf8').trim().split('\n') : [];
    return { status: r.status, stderr: r.stderr, log };
}

function pending(env, target, previous) {
    fs.mkdirSync(env.update, { recursive: true });
    fs.writeFileSync(path.join(env.update, 'pending'), `target=${target}\nprevious=${previous}\nattempts=0\nchangesets=10\n`);
}

const current = env => fs.readFileSync(path.join(env.dir, 'current'), 'utf8').trim();
const STATE = '"$PANEL_DATA_DIR/update"';

test('the highest version wins over the name order, current wins over both', { skip }, () => {
    const env = setup(['te-admin-panel-1.9.0.jar', 'te-admin-panel-1.10.0.jar'], []);
    assert.deepStrictEqual(run(env).log, ['te-admin-panel-1.10.0.jar']);
    fs.writeFileSync(path.join(env.dir, 'current'), 'te-admin-panel-1.9.0.jar\n');
    assert.strictEqual(run(env).log.at(-1), 'te-admin-panel-1.9.0.jar');
});

test('the launcher switches never reach the panel', { skip }, () => {
    const env = setup(['te-admin-panel.jar'], []);
    fs.unlinkSync(path.join(env.dir, 'panel.env'));
    assert.deepStrictEqual(run(env, '--env-from-service', '--server.port=9090').log, ['te-admin-panel.jar --server.port=9090']);
});

test('exit 75 starts the new JAR, which then reports healthy', { skip }, () => {
    const env = setup(['te-admin-panel-1.0.0.jar', 'te-admin-panel-1.1.0.jar'], [
        `mkdir -p ${STATE}; printf 'target=te-admin-panel-1.1.0.jar\\nprevious=te-admin-panel-1.0.0.jar\\nattempts=0\\n' > ${STATE}/pending; exit 75`,
        `rm ${STATE}/pending; exit 0`,
    ]);
    fs.writeFileSync(path.join(env.dir, 'current'), 'te-admin-panel-1.0.0.jar\n');
    const r = run(env);
    assert.strictEqual(r.status, 0, r.stderr);
    assert.deepStrictEqual(r.log, ['te-admin-panel-1.0.0.jar', 'te-admin-panel-1.1.0.jar']);
    assert.strictEqual(current(env), 'te-admin-panel-1.1.0.jar');
});

test('a failure before the schema changed goes back to the previous JAR by itself', { skip }, () => {
    const env = setup(['te-admin-panel-1.0.0.jar', 'te-admin-panel-1.1.0.jar'], [
        `printf 'changesets=0\\nreason=database unreachable\\n' > ${STATE}/failed; exit 1`,
        'exit 0',
    ]);
    pending(env, 'te-admin-panel-1.1.0.jar', 'te-admin-panel-1.0.0.jar');
    const r = run(env);
    assert.strictEqual(r.status, 0, r.stderr);
    assert.deepStrictEqual(r.log, ['te-admin-panel-1.1.0.jar', 'te-admin-panel-1.0.0.jar']);
    assert.strictEqual(current(env), 'te-admin-panel-1.0.0.jar');
    assert.match(fs.readFileSync(path.join(env.update, 'rolled-back'), 'utf8'), /reason=database unreachable/);
    assert.ok(!fs.existsSync(path.join(env.update, 'pending')));
});

test('a failure after the schema changed tries once more, then stops with the way back', { skip }, () => {
    const env = setup(['te-admin-panel-1.0.0.jar', 'te-admin-panel-1.1.0.jar'], [
        `printf 'changesets=2\\n' > ${STATE}/failed; exit 1`,
        `printf 'changesets=2\\n' > ${STATE}/failed; exit 1`,
    ]);
    pending(env, 'te-admin-panel-1.1.0.jar', 'te-admin-panel-1.0.0.jar');
    const r = run(env);
    assert.strictEqual(r.status, 1);
    assert.deepStrictEqual(r.log, ['te-admin-panel-1.1.0.jar', 'te-admin-panel-1.1.0.jar']);
    assert.match(r.stderr, /--rollback/);

    const back = run(env, '--rollback');
    assert.strictEqual(back.status, 0, back.stderr);
    assert.strictEqual(current(env), 'te-admin-panel-1.0.0.jar');
});

test('a pending target that is no JAR name is ignored', { skip }, () => {
    const env = setup(['te-admin-panel-1.0.0.jar'], []);
    pending(env, '../evil.jar', 'te-admin-panel-1.0.0.jar');
    const r = run(env);
    assert.deepStrictEqual(r.log, ['te-admin-panel-1.0.0.jar']);
    assert.ok(fs.existsSync(path.join(env.update, 'abandoned')));
});

test('with its own app folder the shipped JAR next to the script is the way back', { skip }, () => {
    const env = setup(['te-admin-panel-1.0.0.jar'], [
        `printf 'changesets=0\\nreason=x\\n' > ${STATE}/failed; exit 1`,
        'exit 0',
    ]);
    const app = path.join(env.dir, 'app');
    fs.mkdirSync(app);
    fs.writeFileSync(path.join(app, 'te-admin-panel-1.1.0.jar'), '');
    fs.writeFileSync(path.join(env.dir, 'panel.env'), `PANEL_APP_DIR=${app}\n`);
    pending(env, 'te-admin-panel-1.1.0.jar', 'te-admin-panel-1.0.0.jar');
    const r = run(env);
    assert.strictEqual(r.status, 0, r.stderr);
    assert.deepStrictEqual(r.log, ['te-admin-panel-1.1.0.jar', 'te-admin-panel-1.0.0.jar']);
    assert.strictEqual(fs.readFileSync(path.join(app, 'current'), 'utf8').trim(), 'te-admin-panel-1.0.0.jar');
});
