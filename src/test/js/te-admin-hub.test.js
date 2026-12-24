// The admin hub of te_bridge (te_bridge/hub/hub-model.js): labels in the player's language, groups in the order the
// server sent, and both languages for the hub's own texts.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const hub = require('../../../te_bridge/hub/hub-model.js');

test('a label in the language, else English, else the first text', () => {
    assert.equal(hub.label({ en: 'Price catalogue', de: 'Preiskatalog' }, 'de'), 'Preiskatalog');
    assert.equal(hub.label({ en: 'Price catalogue' }, 'de'), 'Price catalogue');
    assert.equal(hub.label({ fr: 'Catalogue' }, 'de'), 'Catalogue');
    assert.equal(hub.label('Plain', 'de'), 'Plain');
    assert.equal(hub.label(null, 'en'), '');
});

test('tools are grouped in the order of the list', () => {
    const groups = hub.groups([
        { key: 'te_economy:economy', resource: 'te_economy', group: 'te_economy', label: { en: 'Prices', de: 'Preise' } },
        { key: 'te_hud:presets', resource: 'te_hud', group: 'te_hud', label: { en: 'HUD presets' }, description: { en: 'For all' } },
        { key: 'te_economy:flow', resource: 'te_economy', label: { en: 'Flow' } },
        { label: { en: 'no key' } },
    ], 'de');
    assert.deepEqual(groups.map((g) => g.group), ['te_economy', 'te_hud']);
    assert.deepEqual(groups[0].tools.map((t) => t.title), ['Preise', 'Flow']);
    assert.equal(groups[1].tools[0].description, 'For all');
});

test('an empty or broken list gives no group', () => {
    assert.deepEqual(hub.groups(undefined, 'en'), []);
    assert.deepEqual(hub.groups([], 'en'), []);
});

test('the hub texts exist in English and German with the same keys', () => {
    const en = hub.texts('en');
    const de = hub.texts('de');
    assert.deepEqual(Object.keys(de).sort(), Object.keys(en).sort());
    assert.equal(hub.texts('fr'), en);
});

test('icons: a name of the set, a Font Awesome name it maps, else the neutral fallback', () => {
    global.window = global;
    require('../../../te_bridge/ui/te-icons.js');
    const icons = global.TEIcons;
    assert.equal(hub.icon('cash', icons), 'cash');
    assert.equal(hub.icon('desktop', icons), 'desktop');
    assert.equal(hub.icon('fa-solid fa-gear', icons), 'gear');
    assert.equal(hub.icon('no-such-icon', icons), hub.FALLBACK_ICON);
    assert.equal(hub.icon('', icons), hub.FALLBACK_ICON);
    assert.equal(hub.icon('cash', undefined), hub.FALLBACK_ICON);
    assert.ok(icons.has(hub.FALLBACK_ICON), 'the fallback is part of the set');
});
