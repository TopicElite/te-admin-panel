// The shared in-game UI in te_bridge/ui is the only source of its files; resources that bundle a copy get it from
// scripts/sync-te-ui.sh. Checks: every copy equals the source (after its one generated header line for .css/.js) and
// has no extra files; no color-mix() and no :has() (the game's browser is Chromium 103); no fonts from the network;
// every var(--te-…) of the core files is declared in a core stylesheet or set by te-ui.js.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');
const SOURCE = 'te_bridge/ui';
const SYNC_SCRIPT = 'scripts/sync-te-ui.sh';
const CORE_CSS = ['te-tokens.css', 'te-ui.css', 'te-fonts.css'];
const CORE_JS = ['te-icons.js', 'te-mesh.js', 'te-ui.js'];
const CORE = [...CORE_CSS, ...CORE_JS];
const HEADER = '/* generated from te_bridge/ui by scripts/sync-te-ui.sh — do not edit here, edit te_bridge/ui */\n';

function filesOf(dir, prefix = '') {
    const out = [];
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        const rel = prefix + entry.name;
        if (entry.isDirectory()) out.push(...filesOf(path.join(dir, entry.name), rel + '/'));
        else out.push(rel);
    }
    return out.sort();
}

function sourceDir() {
    const dir = path.join(ROOT, SOURCE);
    assert.ok(fs.existsSync(dir), `${SOURCE} is missing: the shared in-game UI lives there`);
    return dir;
}

/** Target folders of the sync script: the quoted entries between `TARGETS=(` and `)`, comments left out. */
function parseTargets(script) {
    const block = script.match(/^TARGETS=\(([\s\S]*?)^\)/m);
    if (!block) throw new Error(`${SYNC_SCRIPT}: no TARGETS=( … ) block`);
    const targets = [];
    for (const raw of block[1].split('\n')) {
        const line = raw.replace(/^\s*#.*$/, '').trim();
        if (!line) continue;
        const m = line.match(/^"([^"]+)"$|^'([^']+)'$|^([^\s"'#]+)$/);
        if (!m) throw new Error(`${SYNC_SCRIPT}: unreadable target line: ${raw.trim()}`);
        targets.push(m[1] || m[2] || m[3]);
    }
    return targets;
}

/** The source set the script copies: the core files and everything below fonts/ (hidden files left out). */
function sourceSet(dir) {
    const fonts = fs.existsSync(path.join(dir, 'fonts'))
        ? filesOf(path.join(dir, 'fonts'), 'fonts/').filter((f) => !path.basename(f).startsWith('.'))
        : [];
    return [...CORE, ...fonts];
}

function targets() {
    const file = path.join(ROOT, SYNC_SCRIPT);
    // The public export of the panel does not carry the script (its targets are resources of another repository).
    if (!fs.existsSync(file)) return null;
    return parseTargets(fs.readFileSync(file, 'utf8'));
}

const isText = (f) => /\.(css|js)$/.test(f);

/** The code of a css/js/html file without comments (a comment may name what is forbidden), line numbers kept. */
function codeOf(rel) {
    const keepLines = (c) => c.replace(/[^\n]/g, '');
    let text = fs.readFileSync(path.join(ROOT, rel), 'utf8')
        .replace(/\/\*[\s\S]*?\*\//g, keepLines)
        .replace(/<!--[\s\S]*?-->/g, keepLines);
    // line comments of JS; "//" after ":" is an address (https://…), not a comment
    if (/\.(js|html)$/.test(rel)) text = text.replace(/(^|[^:\\])\/\/[^\n]*/g, '$1');
    return text;
}

/** css/js/html files of the source and of every copy: the files the browser rules apply to. */
function webFiles() {
    const out = [];
    const dirs = [SOURCE, ...(targets() || [])];
    for (const rel of dirs) {
        const dir = path.join(ROOT, rel);
        if (!fs.existsSync(dir)) continue;
        for (const f of filesOf(dir)) if (/\.(css|js|html)$/.test(f)) out.push(`${rel}/${f}`);
    }
    return out;
}

test('comments are left out of the code checks', () => {
    const tmp = fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'te-ui-'));
    try {
        fs.writeFileSync(path.join(tmp, 'a.js'), '/* no color-mix()\n here */ a();\n// :has( too\nfetch("https://x/y");\n');
        const code = codeOf(path.relative(ROOT, path.join(tmp, 'a.js')));
        assert.equal(code.split('\n').length, 5);
        assert.ok(!/color-mix|:has\(/.test(code));
        assert.ok(code.includes('https://x/y'));
    } finally {
        fs.rmSync(tmp, { recursive: true, force: true });
    }
});

test('target parser reads quoted and plain entries, skips comments', () => {
    const script = 'X=1\nTARGETS=(\n    # "<resource>/web/public/te-ui"\n    "a/web/te-ui"\n    \'b/ui\'\n    c/x\n)\nY=(z)\n';
    assert.deepEqual(parseTargets(script), ['a/web/te-ui', 'b/ui', 'c/x']);
    assert.deepEqual(parseTargets('TARGETS=(\n    # "<resource>/web"\n)\n'), []);
    assert.throws(() => parseTargets('nothing here'));
});

test('the core files of te_bridge/ui exist', () => {
    const dir = sourceDir();
    const missing = CORE.filter((f) => !fs.existsSync(path.join(dir, f)));
    assert.deepEqual(missing, [], `${SOURCE} lacks core files`);
});

test('every copy equals te_bridge/ui and has no extra files', (t) => {
    const list = targets();
    if (list === null) return t.skip(`${SYNC_SCRIPT} is not part of this checkout`);
    const dir = sourceDir();
    const wanted = sourceSet(dir);
    const problems = [];
    for (const target of list) {
        const tdir = path.join(ROOT, target);
        if (!fs.existsSync(tdir)) { problems.push(`missing folder: ${target}`); continue; }
        for (const f of wanted) {
            const src = path.join(dir, f);
            const copy = path.join(tdir, f);
            if (!fs.existsSync(src)) continue;   // reported by the core-file test
            if (!fs.existsSync(copy)) { problems.push(`missing: ${target}/${f}`); continue; }
            const expected = isText(f)
                ? Buffer.concat([Buffer.from(HEADER, 'utf8'), fs.readFileSync(src)])
                : fs.readFileSync(src);
            if (!expected.equals(fs.readFileSync(copy))) problems.push(`differs: ${target}/${f}`);
        }
        for (const f of filesOf(tdir)) if (!wanted.includes(f)) problems.push(`extra: ${target}/${f}`);
    }
    assert.deepEqual(problems, [], `run ${SYNC_SCRIPT}`);
});

test('the hidden attribute beats the display of every te-* block', () => {
    // .te-scrim and friends set display; without !important a closed modal keeps its scrim over the window
    const css = codeOf(`${SOURCE}/te-ui.css`);
    assert.match(css, /\[hidden\]\s*\{\s*display\s*:\s*none\s*!important\s*;?\s*\}/);
});

test('no color-mix() and no :has() (Chromium 103 in the game)', () => {
    sourceDir();
    const hits = [];
    for (const rel of webFiles()) {
        codeOf(rel).split('\n').forEach((line, i) => {
            if (/color-mix\(|:has\(/.test(line)) hits.push(`${rel}:${i + 1}`);
        });
    }
    assert.deepEqual(hits, [], 'compute colours in te-ui.js (--te-accent-*) instead');
});

test('no fonts or stylesheets from the network', () => {
    sourceDir();
    const pattern = /fonts\.googleapis|fonts\.gstatic|@import\s+url\(\s*['"]?https?:|src:\s*url\(\s*['"]?https?:/i;
    const hits = [];
    for (const rel of webFiles()) {
        codeOf(rel).split('\n').forEach((line, i) => {
            if (pattern.test(line)) hits.push(`${rel}:${i + 1}`);
        });
    }
    assert.deepEqual(hits, [], 'ship fonts in te_bridge/ui/fonts/');
});

test('every var(--te-…) of the core files is declared', () => {
    const dir = sourceDir();
    const read = (f) => (fs.existsSync(path.join(dir, f)) ? fs.readFileSync(path.join(dir, f), 'utf8') : '');
    const declared = new Set();
    for (const f of CORE_CSS) for (const m of read(f).matchAll(/(--te-[\w-]+)\s*:/g)) declared.add(m[1]);
    // te-ui.js sets the computed ones (accent shades, scale, logo). Any string literal naming a --te- property counts,
    // so a table of names handed to setProperty in a loop is understood; a name built by concatenation is not.
    for (const m of read('te-ui.js').matchAll(/['"`](--te-[\w-]+)['"`]/g)) declared.add(m[1]);
    const missing = new Set();
    for (const f of CORE) {
        for (const m of read(f).matchAll(/var\(\s*(--te-[\w-]+)/g)) {
            if (!declared.has(m[1])) missing.add(`${m[1]} (${f})`);
        }
    }
    assert.deepEqual([...missing].sort(), [], 'declare the variable in te-tokens.css or set it in te-ui.js');
});

test('window surfaces are opaque by default, only data-surface="translucent" lets the game through', () => {
    const tokens = codeOf(`${SOURCE}/te-tokens.css`);
    const at = tokens.indexOf(':root[data-surface="translucent"]');
    assert.ok(at > 0, 'the operator can still choose translucent surfaces');
    const root = tokens.slice(0, tokens.indexOf(':root[data-font='));
    const valueOf = (name) => (root.match(new RegExp(`${name}\\s*:\\s*([^;]+);`)) || [])[1];
    for (const name of ['--te-bg', '--te-panel', '--te-pop', '--te-raised', '--te-sunk', '--te-panel-deep']) {
        let value = valueOf(name);
        const ref = value && value.match(/^var\((--te-[\w-]+)\)$/);
        if (ref) value = valueOf(ref[1]);
        assert.match(value || '', /^#[0-9a-f]{6}$/i, `${name} is a solid colour`);
    }
    // The same default in every place a theme can come from without the operator choosing one.
    const places = {
        'te_bridge/ui/te-ui.js': /surface:\s*'(\w+)',/,
        'te_bridge/shared/uitheme.lua': /surface = "(\w+)",/,
        'te_bridge/imports/lib.lua': /surface = "(\w+)",/,
        'te_bridge/config/config.default.lua': /surface = "(\w+)",/,
    };
    for (const [file, pattern] of Object.entries(places)) {
        const found = fs.readFileSync(path.join(ROOT, file), 'utf8').match(pattern);
        assert.equal(found && found[1], 'opaque', file);
    }
});

test('a list row that is a button drops the look of the browser', () => {
    const rule = codeOf(`${SOURCE}/te-ui.css`).match(/button\.te-item\s*\{([^}]*)\}/);
    assert.ok(rule, 'button.te-item is reset');
    for (const part of ['background:none', 'border:0', 'color:inherit', 'font:inherit']) assert.ok(rule[1].includes(part), part);
});

test('icons sit in the centre of a button: plates, icon-only buttons of every size', () => {
    const css = codeOf(`${SOURCE}/te-ui.css`);
    const rule = (selector) => (css.match(new RegExp(`(?:^|\\n)${selector.replace(/[.[\]]/g, '\\$&')}\\s*\\{([^}]*)\\}`)) || [])[1] || '';
    assert.match(rule('.te-btn [data-icon]'), /justify-content:center/);
    assert.match(rule('.te-btn--icon'), /padding:0;\s*gap:0/);
    assert.match(rule('.te-btn--icon.te-btn--sm'), /width:var\(--te-h-btn-sm\)/);
    assert.match(rule('.te-btn--icon.te-btn--lg'), /width:var\(--te-h-btn-lg\)/);
});

test('control sizes follow the text on wide screens and stay plain pixels below', () => {
    const tokens = codeOf(`${SOURCE}/te-tokens.css`);
    const root = tokens.slice(0, tokens.indexOf(':root[data-font='));
    assert.match(root, /--te-px\s*:\s*1px;/);
    assert.match(tokens, /@media \(min-width:2400px\)\{[^@]*--te-px\s*:\s*\.0625rem;/);
    for (const [, name, value] of root.matchAll(/(--te-(?:s\d|h-[\w-]+|pad-[\w-]+))\s*:\s*([^;]+);/g)) {
        assert.match(value, /^calc\(\d+ \* var\(--te-px\)\)$/, name);
    }
    // A height or width in real pixels stays behind when the text grows. Drawn marks (pseudo elements with
    // content, scrollbar, corner node, structure rail) and hairlines are exempt.
    const fixed = [];
    for (const [, selector, body] of codeOf(`${SOURCE}/te-ui.css`).matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
        if (/::|\.te-node|\.te-rail|__scale|__edge|^\s*(from|to|\d+%)/.test(selector)) continue;
        for (const [, value] of body.matchAll(/(?:^|[;\s])(?:min-|max-)?(?:height|width)\s*:\s*([^;]+)/g)) {
            if (/(^|[^\d.])([2-9]|\d{2,})px/.test(value)) fixed.push(`${selector.trim().split('\n').pop()}: ${value.trim()}`);
        }
    }
    assert.deepEqual(fixed, [], 'write it as calc(N * var(--te-px))');
});

test('square corners by default: every radius token is 0, components take their radius from a token', () => {
    const tokens = codeOf(`${SOURCE}/te-tokens.css`);
    const root = tokens.slice(0, tokens.indexOf(':root[data-corners="rounded"]'));
    const radii = [...root.matchAll(/(--te-r-[\w-]+)\s*:\s*([^;]+);/g)];
    assert.ok(radii.length >= 7, 'radius tokens found');
    for (const [, name, value] of radii) assert.equal(value.trim(), '0', `${name} is square like the panel`);
    // 50 % and 999px stay round on purpose (dots, avatars, scrollbar thumbs); inherit follows the parent.
    const ui = codeOf(`${SOURCE}/te-ui.css`);
    const fixed = [...ui.matchAll(/border-radius\s*:\s*([^;}]+)/g)].map((m) => m[1].trim())
        .filter((v) => !v.split(/\s+/).every((part) => /^(var\(--te-r-[\w-]+\)|50%|999px|inherit|0)$/.test(part)));
    assert.deepEqual(fixed, [], 'use a --te-r-* token, so data-corners="sharp" stays square');
});
