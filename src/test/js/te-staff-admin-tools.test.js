// Admin tools of other resources in te_staff's bottom bar (te_staff/html/js/admin-tools.js): tabs from the server's
// list, icons with a neutral fallback, pages only inside the tool's own resource, messages only from that frame and
// origin, and how many tabs fit before "More".
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const tools = require('../../../te_staff/html/js/admin-tools.js');

global.window = global;
require('../../../te_bridge/ui/te-icons.js');
const icons = global.TEIcons;

test('tabs keep order, language and the registered icon of each tool', () => {
    const tabs = tools.tabs([
        { key: 'te_economy:economy', resource: 'te_economy', label: { en: 'Price catalogue', de: 'Preiskatalog' }, icon: 'cash',
            page: 'https://cfx-nui-te_economy/web/index.html' },
        { key: 'te_hud:presets', resource: 'te_hud', label: { en: 'HUD presets' }, icon: 'desktop' },
        { key: 'te_x:y', resource: 'te_x', label: 'X', icon: 'no-such-icon' },
        { label: 'no key' },
    ], 'de', icons);
    assert.deepEqual(tabs.map((t) => t.id), ['tool:te_economy:economy', 'tool:te_hud:presets', 'tool:te_x:y']);
    assert.deepEqual(tabs.map((t) => t.title), ['Preiskatalog', 'HUD presets', 'X']);
    assert.deepEqual(tabs.map((t) => t.icon), ['cash', 'desktop', tools.FALLBACK_ICON]);
    assert.equal(tabs[0].page, 'https://cfx-nui-te_economy/web/index.html');
    assert.equal(tabs[0].origin, 'https://cfx-nui-te_economy');
    assert.equal(tabs[1].page, null, 'a tool without page opens its own UI');
});

test('Font Awesome names map onto the set, unknown names get the fallback', () => {
    assert.equal(tools.icon('fa-solid fa-car', icons), 'car');
    assert.equal(tools.icon(undefined, icons), tools.FALLBACK_ICON);
    assert.equal(tools.icon('cash', null), tools.FALLBACK_ICON);
    assert.ok(icons.has(tools.FALLBACK_ICON));
});

test('a page outside the tool\'s own resource is never loaded', () => {
    const page = (resource, url) => tools.pageOf({ resource, page: url });
    assert.equal(page('te_economy', 'https://cfx-nui-te_economy/web/index.html'), 'https://cfx-nui-te_economy/web/index.html');
    assert.equal(page('te_economy', 'https://cfx-nui-te_staff/html/index.html'), null);
    assert.equal(page('te_economy', 'https://cfx-nui-te_economy.evil/x.html'), null);
    assert.equal(page('te_economy', 'https://cfx-nui-te_economy/../te_staff/x.html'), null);
    assert.equal(page('te_economy', 'https://example.com/x.html'), null);
    assert.equal(page('bad name', 'https://cfx-nui-bad name/x.html'), null);
});

test('the frame address carries the host and the language', () => {
    assert.equal(tools.frameUrl('https://cfx-nui-r/web/index.html', 'de'), 'https://cfx-nui-r/web/index.html?embed=te_staff&lang=de');
    assert.equal(tools.frameUrl('https://cfx-nui-r/a.html?x=1', 'en'), 'https://cfx-nui-r/a.html?x=1&embed=te_staff&lang=en');
    assert.equal(tools.frameUrl('https://cfx-nui-r/a.html', 'en', 'r:a b'), 'https://cfx-nui-r/a.html?embed=te_staff&lang=en&tool=r%3Aa%20b');
});

test('only messages of our frame and its origin count', () => {
    const frame = {}, other = {};
    const origin = 'https://cfx-nui-te_economy';
    assert.equal(tools.accept({ source: frame, origin, data: { teAdmin: 'ready' } }, frame, origin), true);
    assert.equal(tools.accept({ source: other, origin, data: { teAdmin: 'ready' } }, frame, origin), false, 'another window');
    assert.equal(tools.accept({ source: frame, origin: 'https://cfx-nui-te_x', data: { teAdmin: 'close' } }, frame, origin), false,
        'another origin');
    assert.equal(tools.accept({ source: frame, origin, data: { action: 'openPanel' } }, frame, origin), false, 'not of the contract');
    assert.equal(tools.accept({ source: frame, origin, data: { teAdmin: 'ready' } }, null, origin), false, 'no frame');
});

test('fit: all tabs when they fit, else as many as fit next to More (0, 1, 3, 12 tools)', () => {
    const builtin = [110, 100, 96, 120, 110, 110, 96, 96, 120];      // nine tabs of the menu
    const withTools = (n) => builtin.slice(0, 8).concat(Array(n).fill(130), [120]);
    for (const n of [0, 1, 3, 12]) {
        const widths = withTools(n);
        const wide = tools.fit(widths, 3440, 96, 3);
        const narrow = tools.fit(widths, 1100, 96, 3);
        const sum = (k) => widths.slice(0, k).reduce((a, b) => a + b, 0) + Math.max(0, k - 1) * 3;
        assert.ok(wide === widths.length || sum(wide) + 3 + 96 <= 3440, n + ' tools, ultrawide');
        if (narrow < widths.length) assert.ok(sum(narrow) + 3 + 96 <= 1100 && sum(narrow + 1) + 3 + 96 > 1100, n + ' tools, narrow');
    }
    assert.equal(tools.fit([100, 100], 203, 96, 3), 2, 'exactly fitting needs no More');
    assert.equal(tools.fit([100, 100, 100], 250, 96, 3), 1);
    assert.equal(tools.fit([], 500, 96, 3), 0);
});

test('a tool at a known place leaves the bar, an unknown or missing place keeps it there', () => {
    const tabs = tools.tabs([
        { key: 'te_mechanic:admintuning', resource: 'te_mechanic', label: 'Admin tuning', placement: 'vehicles.tuning' },
        { key: 'x:y', resource: 'x', label: 'Y', placement: 'players.nowhere' },
        { key: 'te_economy:economy', resource: 'te_economy', label: 'Prices' },
    ], 'en', icons);
    assert.deepEqual(tools.inBar(tabs).map((t) => t.key), ['x:y', 'te_economy:economy']);
    assert.deepEqual(tools.placed(tabs, 'vehicles.tuning').map((t) => t.key), ['te_mechanic:admintuning']);
    assert.deepEqual(tools.placed(tools.tabs([], 'en', icons), 'vehicles.tuning'), [],
        'without the tool (no te_mechanic, no right) the place stays empty');
});

test('the NUI offers the same places as the server', () => {
    const lua = require('node:fs').readFileSync(require('node:path').join(__dirname,
        '../../../te_staff/server/features/admintools.lua'), 'utf8');
    const block = lua.slice(lua.indexOf('StaffAdminTools.PLACES = {'), lua.indexOf('}', lua.indexOf('StaffAdminTools.PLACES = {')));
    const server = [...block.matchAll(/\['([a-z_.]+)'\]\s*=\s*true/g)].map((m) => m[1]).sort();
    assert.deepEqual(server, [...tools.PLACES].sort());
});

test('the scheme tokens come from the light rule of the style sheets, TE UI variables only', () => {
    const style = (names) => Object.assign(names.slice(), { length: names.length });
    const locked = {};
    Object.defineProperty(locked, 'cssRules', { get() { throw new Error('SecurityError'); } });
    const sheets = [
        locked,
        { cssRules: [
            { selectorText: ':root', style: style(['--te-bg', '--te-other']) },
            { selectorText: ':root[data-theme="dark"]', style: style(['--te-raised']) },
            { selectorText: ':root[data-theme="light"]', style: style(['--te-bg', '--te-fg', '--st-hud', '--te-bg']) },
        ] },
    ];
    assert.deepEqual(tools.schemeNames(sheets), ['--te-bg', '--te-fg']);
    assert.deepEqual(tools.schemeNames(null), []);
});

test('panel.css names every surface and text colour in its light rule', () => {
    const css = require('node:fs').readFileSync(require('node:path').join(__dirname, '../../../te_staff/html/css/panel.css'), 'utf8');
    const block = css.slice(css.indexOf(':root[data-theme="light"]'));
    const light = block.slice(0, block.indexOf('\n}'));
    for (const name of ['--te-bg', '--te-panel', '--te-fg', '--te-fg-3', '--te-line', '--te-bad', '--te-ok']) {
        assert.ok(light.includes(name + ':'), name);
    }
});

test('the embedded pages lay the tokens of the menu over the theme', () => {
    const fs = require('node:fs');
    const path = require('node:path');
    for (const resource of ['te_economy', 'te_jobs', 'te_world']) {
        const file = path.join(__dirname, '../../..', resource, 'web/app.js');
        // te_economy is not part of the panel repository.
        if (!fs.existsSync(file)) continue;
        const js = fs.readFileSync(file, 'utf8');
        assert.equal(js.split('hostTokens(d.tokens)').length - 1, 2, resource + ': on init and on a theme change');
    }
});
