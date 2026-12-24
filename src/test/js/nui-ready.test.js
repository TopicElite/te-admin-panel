// The page side of TE.nui: TEUI.ready() of te_bridge/ui/te-ui.js reports te:ready until the client script answers, and
// every resource whose client script waits for it (TE.nui) has a page that reports. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '../../..');
const SOURCE = fs.readFileSync(path.join(ROOT, 'te_bridge/ui/te-ui.js'), 'utf8');

/** te-ui.js in a page of its own; answers are taken in turn, timers run by hand. */
function page({ answers = [], readyState = 'complete', nui = true } = {}) {
    const calls = [], timers = [], listeners = {};
    const window = {
        fetch(url, init) {
            calls.push({ url, method: init.method });
            const answer = answers.shift();
            if (answer === 'hang') return new Promise(() => {});
            if (answer === undefined) return Promise.reject(new Error('no callback'));
            return Promise.resolve({ json: () => Promise.resolve(answer) });
        },
    };
    if (nui) window.GetParentResourceName = () => 'te_test';
    const document = { documentElement: {}, readyState, addEventListener: (name, fn) => { listeners[name] = fn; } };
    vm.runInNewContext(SOURCE, { window, document, console, setTimeout: (fn, ms) => timers.push({ fn, ms }) });
    const settle = () => new Promise(resolve => setImmediate(resolve));
    return {
        TEUI: window.TEUI, calls, listeners, timers, settle,
        /** Runs the timers up to `ms` that wait now. */
        async tick(ms) {
            for (const t of timers.splice(0).filter(t => t.ms <= ms || (timers.push(t), false))) t.fn();
            await settle();
        },
    };
}

test('ready() reports once and stops at the answer', async () => {
    const p = page({ answers: [{ ok: true }] });
    p.TEUI.ready();
    p.TEUI.ready();
    await p.settle();
    await p.tick(5000);
    assert.deepEqual(p.calls, [{ url: 'https://te_test/te:ready', method: 'POST' }]);
});

test('ready() repeats while nobody answers', async () => {
    const p = page({ answers: [undefined, {}, { ok: true }] });
    p.TEUI.ready();
    await p.settle();
    await p.tick(1000);
    await p.tick(1000);
    assert.equal(p.calls.length, 3);
    await p.tick(5000);
    assert.equal(p.calls.length, 3, 'answered: no further report');
});

test('ready() goes on after a request that hangs', async () => {
    const p = page({ answers: ['hang', { ok: true }] });
    p.TEUI.ready();
    await p.tick(1000);
    assert.equal(p.calls.length, 1);
    await p.tick(3000);
    await p.tick(1000);
    assert.equal(p.calls.length, 2);
});

test('ready() gives up in the end (older te_bridge)', async () => {
    const p = page();
    p.TEUI.ready();
    await p.settle();
    for (let i = 0; i < 100; i++) await p.tick(5000);
    assert.equal(p.calls.length, 60);
});

test('ready() waits for the rest of the page', async () => {
    const p = page({ answers: [{ ok: true }], readyState: 'loading' });
    p.TEUI.ready();
    await p.settle();
    assert.equal(p.calls.length, 0);
    p.listeners.DOMContentLoaded();
    await p.settle();
    assert.equal(p.calls.length, 1);
});

test('ready() does nothing in a browser preview', async () => {
    const p = page({ nui: false });
    p.TEUI.ready();
    await p.settle();
    assert.equal(p.calls.length, 0);
});

function files(dir, match, skip = /node_modules|te-ui$/) {
    if (!fs.existsSync(dir)) return [];
    return fs.readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) return skip.test(full) ? [] : files(full, match, skip);
        return match.test(entry.name) ? [full] : [];
    });
}

test('client scripts that wait for the page have a page that reports ready', () => {
    const resources = fs.readdirSync(ROOT).filter(name => /^te_/.test(name));
    for (const name of resources) {
        const dir = path.join(ROOT, name);
        const waits = files(path.join(dir, 'client'), /\.lua$/).some(f => /\bTE\.nui\b/.test(fs.readFileSync(f, 'utf8')));
        const manifest = fs.readFileSync(path.join(dir, 'fxmanifest.lua'), 'utf8');
        const uiPage = manifest.match(/^ui_page\s+['"]([^'"]+)['"]/m);
        const reports = uiPage && files(path.dirname(path.join(dir, uiPage[1])), /\.js$/)
            .some(f => /TEUI\.ready\b/.test(fs.readFileSync(f, 'utf8')));
        assert.equal(Boolean(reports), waits, `${name}: TE.nui in client/ and TEUI.ready() in the page belong together`);
    }
});
