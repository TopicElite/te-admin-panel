// deploy/jar/start.sh and start.ps1 pick the JAR to start: the file named in `current`, otherwise the highest
// version (a pre-release is older than its release). start.sh runs in a temporary folder with a fake `java`
// (prints the JAR) and a fake `id` (never root). For start.ps1 only the function Select-PanelJar runs, and only
// where pwsh is installed: the rest of the script needs Windows.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');

const JAR_DIR = path.join(__dirname, '../../../deploy/jar');

function folder(jars, current) {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'start-jar-'));
    for (const jar of jars) fs.writeFileSync(path.join(dir, jar), '');
    if (current !== undefined) fs.writeFileSync(path.join(dir, 'current'), current);
    return dir;
}

function runSh(jars, current) {
    const dir = folder(jars, current);
    const bin = path.join(dir, 'bin');
    try {
        fs.mkdirSync(bin);
        fs.copyFileSync(path.join(JAR_DIR, 'start.sh'), path.join(dir, 'start.sh'));
        fs.writeFileSync(path.join(dir, 'panel.env'), 'PANEL_BASE_URL=http://localhost\n');
        fs.writeFileSync(path.join(bin, 'java'), '#!/bin/sh\nwhile [ "$1" != "-jar" ]; do shift; done\necho "JAR=$2"\n');
        fs.writeFileSync(path.join(bin, 'id'), '#!/bin/sh\necho 1000\n');
        fs.chmodSync(path.join(bin, 'java'), 0o755);
        fs.chmodSync(path.join(bin, 'id'), 0o755);
        const env = { ...process.env, PATH: `${bin}${path.delimiter}${process.env.PATH}` };
        delete env.PANEL_DATA_DIR;
        // A runner with JAVA_HOME would start the real java instead of the stub on PATH.
        delete env.JAVA_HOME;
        const res = spawnSync('sh', [path.join(dir, 'start.sh')], { cwd: dir, env, encoding: 'utf8' });
        const chosen = /JAR=(.*)/.exec(res.stdout);
        // start.sh passes the full path: the JAR may sit in the app folder or next to the script.
        return { status: res.status, jar: chosen ? path.basename(chosen[1]) : null, output: res.stdout + res.stderr };
    } finally {
        fs.rmSync(dir, { recursive: true, force: true });
    }
}

const CASES = [
    ['single JAR starts as before', ['te-admin-panel-1.2.0.jar'], undefined, 'te-admin-panel-1.2.0.jar'],
    ['JAR without a version still starts', ['te-admin-panel.jar'], undefined, 'te-admin-panel.jar'],
    ['newer minor wins over the older one', ['te-admin-panel-1.2.0.jar', 'te-admin-panel-1.3.0.jar'], undefined,
        'te-admin-panel-1.3.0.jar'],
    ['numbers compare as numbers', ['te-admin-panel-1.9.0.jar', 'te-admin-panel-1.10.0.jar'], undefined,
        'te-admin-panel-1.10.0.jar'],
    ['release wins over its snapshot', ['te-admin-panel-1.2.0-SNAPSHOT.jar', 'te-admin-panel-1.2.0.jar'], undefined,
        'te-admin-panel-1.2.0.jar'],
    ['snapshot of the next version wins over the release', ['te-admin-panel-1.2.0.jar', 'te-admin-panel-1.3.0-SNAPSHOT.jar'],
        undefined, 'te-admin-panel-1.3.0-SNAPSHOT.jar'],
    ['a versioned JAR wins over one without a version', ['te-admin-panel.jar', 'te-admin-panel-0.1.0.jar'], undefined,
        'te-admin-panel-0.1.0.jar'],
    ['current wins over the highest version', ['te-admin-panel-1.2.0.jar', 'te-admin-panel-1.3.0.jar'],
        'te-admin-panel-1.2.0.jar\n', 'te-admin-panel-1.2.0.jar'],
];

const FAILURES = [
    ['no JAR', [], undefined, /No te-admin-panel\*\.jar/],
    ['current names a missing JAR', ['te-admin-panel-1.3.0.jar'], 'te-admin-panel-1.2.0.jar', /not in/],
    ['current with a path', ['te-admin-panel-1.3.0.jar'], '../te-admin-panel-1.3.0.jar', /must name/],
    ['current naming another file', ['te-admin-panel-1.3.0.jar'], 'evil.jar', /must name/],
];

for (const [name, jars, current, expected] of CASES) {
    test(`start.sh: ${name}`, () => {
        const r = runSh(jars, current);
        assert.equal(r.status, 0, r.output);
        assert.equal(r.jar, expected);
    });
}

for (const [name, jars, current, message] of FAILURES) {
    test(`start.sh refuses: ${name}`, () => {
        const r = runSh(jars, current);
        assert.equal(r.status, 1, r.output);
        assert.equal(r.jar, null);
        assert.match(r.output, message);
    });
}

const pwsh = spawnSync('pwsh', ['-NoProfile', '-Command', '$PSVersionTable.PSVersion.Major'], { encoding: 'utf8' });
const hasPwsh = pwsh.status === 0;

function runPs(jars, current) {
    const source = fs.readFileSync(path.join(JAR_DIR, 'start.ps1'), 'utf8');
    const fn = /^function Select-PanelJar[\s\S]*?^\}$/m.exec(source);
    assert.ok(fn, 'start.ps1 defines Select-PanelJar');
    const dir = folder(jars, current);
    try {
        const script = `${fn[0]}\n$r = Select-PanelJar '${dir.replace(/'/g, "''")}'\n` +
            "if ($r -is [string]) { 'ERROR=' + $r } else { 'JAR=' + $r.Name }";
        const res = spawnSync('pwsh', ['-NoProfile', '-NonInteractive', '-Command', script], { encoding: 'utf8' });
        return res.stdout.trim();
    } finally {
        fs.rmSync(dir, { recursive: true, force: true });
    }
}

for (const [name, jars, current, expected] of CASES) {
    test(`start.ps1: ${name}`, { skip: !hasPwsh && 'pwsh not installed' }, () => {
        assert.equal(runPs(jars, current), `JAR=${expected}`);
    });
}

for (const [name, jars, current, message] of FAILURES) {
    test(`start.ps1 refuses: ${name}`, { skip: !hasPwsh && 'pwsh not installed' }, () => {
        const out = runPs(jars, current);
        assert.ok(out.startsWith('ERROR='), out);
        assert.match(out, message);
    });
}
