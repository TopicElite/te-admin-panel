// te_bridge/ui/te-icons.js: name lookup and the Font Awesome mapping for icon strings from te_bridge menu/hud.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');

require(path.join(__dirname, '../../../te_bridge/ui/te-icons.js'));
const TEIcons = globalThis.TEIcons;

test('every alias points to an icon of the set', () => {
    const aliases = TEIcons.aliases();
    assert.ok(Object.keys(aliases).length > 0);
    for (const [fa, icon] of Object.entries(aliases)) {
        assert.ok(TEIcons.has(icon), `${fa} -> ${icon}`);
        assert.ok(!TEIcons.has(fa), `${fa} is an own icon, the alias would never apply`);
    }
});

test('resolve accepts plain names and Font Awesome strings', () => {
    assert.equal(TEIcons.resolve('car'), 'car');
    assert.equal(TEIcons.resolve('fa-solid fa-gear'), 'gear');
    assert.equal(TEIcons.resolve('fas fa-sack-dollar'), 'cash');
    assert.equal(TEIcons.resolve('fa-solid fa-screwdriver-wrench'), 'wrench');
    assert.equal(TEIcons.resolve('fa-solid fa-shield-halved'), 'shield');
    assert.equal(TEIcons.resolve('fa-light fa-snowflake'), 'snow');
    assert.equal(TEIcons.resolve('light'), 'light');
    assert.equal(TEIcons.resolve('fa-solid'), '');
});

test('resolve gives "" for unknown names and non-strings', () => {
    assert.equal(TEIcons.resolve('fa-solid fa-door-open'), '');
    assert.equal(TEIcons.resolve(''), '');
    assert.equal(TEIcons.resolve(null), '');
    assert.equal(TEIcons.resolve(42), '');
});

test('aliases() returns a copy', () => {
    const a = TEIcons.aliases();
    a['fa-test'] = 'car';
    assert.equal(TEIcons.aliases()['fa-test'], undefined);
});
