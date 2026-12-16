// Every te_* resource: each file and glob its fxmanifest.lua names (scripts, files, ui_page, data_file, …) has to
// match at least one file in the repository. FXServer warns on a glob without a match ("could not find …") and fails
// on a missing script, which only shows on a real server start.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');

// Entries that are produced or supplied outside the repository, per resource. Keep this list short and say why.
const EXTERNAL = {
    // Item files the panel writes at run time (generated/ only holds a .gitignore in the repository).
    te_bridge: ['generated/*.lua'],
    // The UI is built by Vite (npm run build) into html/, the build output is not committed.
    te_mechanic: ['html/index.html', 'html/assets/*.js', 'html/assets/*.css', 'html/assets/*.woff2',
        // Game data of the chameleon paints and the streamed props, shipped separately.
        'data/carcols_gen9.meta', 'data/carmodcols_gen9.meta', 'data/carmodcols.ymt', 'stream/vehicle_paint_ramps.ytd',
        'stream/ina_workshop_props.ytyp', 'stream/ina_mechanic_props.ytyp', 'stream/ina_mechanic_parts.ytyp',
        'stream/ina_hdlift.ytyp', 'stream/ina_lkwlift.ytyp', 'stream/ina_mech_orange.ytyp'],
};

// Directives whose string arguments are paths inside the resource.
const PATH_DIRECTIVES = new Set(['client_script', 'client_scripts', 'server_script', 'server_scripts',
    'shared_script', 'shared_scripts', 'file', 'files', 'ui_page', 'loadscreen', 'data_file']);

function stripComments(src) {
    // Lua block comments, then line comments outside of strings (manifests keep strings on one line).
    src = src.replace(/--\[(=*)\[[\s\S]*?\]\1\]/g, '');
    return src.split('\n').map((line) => {
        let quote = null;
        for (let i = 0; i < line.length; i++) {
            const c = line[i];
            if (quote) { if (c === quote) quote = null; continue; }
            if (c === '\'' || c === '"') quote = c;
            else if (c === '-' && line[i + 1] === '-') return line.slice(0, i);
        }
        return line;
    }).join('\n');
}

// [{ directive, value }] of all path strings of a manifest.
function manifestPaths(src) {
    const out = [];
    const tokens = stripComments(src).match(/[A-Za-z_]\w*|'[^']*'|"[^"]*"|\S/g) || [];
    let directive = null;
    let depth = 0;
    let first = false; // data_file: the first string is the type, not a path
    for (const t of tokens) {
        if (depth === 0 && /^[A-Za-z_]\w*$/.test(t)) { directive = t; first = t === 'data_file'; continue; }
        if (t === '{' || t === '(') { depth++; continue; }
        if (t === '}' || t === ')') { depth--; continue; }
        if (/^['"]/.test(t) && directive && PATH_DIRECTIVES.has(directive)) {
            if (first) { first = false; continue; }
            const value = t.slice(1, -1);
            if (!value.startsWith('@') && !/^https?:/.test(value)) out.push({ directive, value });
        }
    }
    return out;
}

function globToRegExp(glob) {
    let re = '';
    for (let i = 0; i < glob.length; i++) {
        const c = glob[i];
        if (c === '*' && glob[i + 1] === '*') { re += '.*'; i++; if (glob[i + 1] === '/') i++; }
        else if (c === '*') re += '[^/]*';
        else if (c === '?') re += '[^/]';
        else re += c.replace(/[.+^${}()|[\]\\]/g, '\\$&');
    }
    return new RegExp('^' + re + '$');
}

function filesOf(dir, prefix = '') {
    const out = [];
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        const rel = prefix + entry.name;
        if (entry.isDirectory()) { if (entry.name !== 'node_modules') out.push(...filesOf(path.join(dir, entry.name), rel + '/')); }
        else out.push(rel);
    }
    return out;
}

const resources = fs.readdirSync(ROOT).filter((name) => name.startsWith('te_')
    && fs.existsSync(path.join(ROOT, name, 'fxmanifest.lua')));

test('manifest parser reads paths of all directives', () => {
    const paths = manifestPaths(`
        fx_version 'cerulean'
        description 'a -- b'
        shared_scripts { '@te_bridge/imports/lib.lua', 'shared/a.lua', -- 'shared/off.lua'
        }
        data_file 'DLC_ITYP_REQUEST' 'stream/x.ytyp'
        ui_page "html/index.html"
        --[[ files { 'gone.lua' } ]]
        files { 'html/*.js' }`).map((p) => p.value);
    assert.deepEqual(paths, ['shared/a.lua', 'stream/x.ytyp', 'html/index.html', 'html/*.js']);
    assert.ok(globToRegExp('html/**/*.png').test('html/a/b/c.png'));
    assert.ok(globToRegExp('html/**').test('html/a/b.js'));
    assert.ok(!globToRegExp('html/*.js').test('html/a/b.js'));
});

test('there are te_ resources to check', () => {
    assert.ok(resources.length > 0);
});

for (const name of resources) {
    test(`${name}: every manifest entry matches a file`, () => {
        const dir = path.join(ROOT, name);
        const files = filesOf(dir);
        const external = new Set(EXTERNAL[name] || []);
        const missing = [];
        for (const { directive, value } of manifestPaths(fs.readFileSync(path.join(dir, 'fxmanifest.lua'), 'utf8'))) {
            if (external.has(value)) continue;
            const re = globToRegExp(value);
            if (!files.some((f) => re.test(f))) missing.push(`${directive} '${value}'`);
        }
        assert.deepEqual(missing, [], `${name}/fxmanifest.lua names files that do not exist`);
    });
}
