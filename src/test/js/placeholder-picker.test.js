// Unit tests for the pure logic of static/js/placeholder-picker.js. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const { tokenAt, filter, unknownIn, apply } = require(path.join(__dirname, '../../main/resources/static/js/placeholder-picker.js'));

const LIST = [
    { name: 'panel.name', description: 'Name des Panels' },
    { name: 'staff.mention', description: 'Erwähnung des Teammitglieds' },
    { name: 'staff.name', description: 'Name des Teammitglieds' },
    { name: 'reason', description: 'Angegebener Grund' },
    { name: 'info', description: 'Hinweis für Spieler' },
];

test('tokenAt finds the open brace before the caret', () => {
    assert.deepEqual(tokenAt('Von: {', 6), { start: 5, end: 6, query: '' });
    assert.deepEqual(tokenAt('Von: {sta', 9), { start: 5, end: 9, query: 'sta' });
});

test('tokenAt covers the rest of an existing token including the closing brace', () => {
    // caret between "sta" and "ff.name}"
    assert.deepEqual(tokenAt('A {staff.name} B', 6), { start: 2, end: 14, query: 'sta' });
});

test('tokenAt is null outside a token', () => {
    assert.equal(tokenAt('Von: staff', 10), null);
    assert.equal(tokenAt('{a} b', 5), null);
    assert.equal(tokenAt('{staff name', 11), null);
    assert.equal(tokenAt('', 0), null);
});

test('filter ranks prefix matches before contained names before descriptions', () => {
    assert.deepEqual(filter(LIST, 'sta').map((p) => p.name), ['staff.mention', 'staff.name']);
    assert.deepEqual(filter(LIST, 'name').map((p) => p.name), ['panel.name', 'staff.name']);
    assert.deepEqual(filter(LIST, 'grund').map((p) => p.name), ['reason']);
    assert.deepEqual(filter(LIST, 'STA').map((p) => p.name), ['staff.mention', 'staff.name']);
    assert.equal(filter(LIST, '').length, LIST.length);
    assert.deepEqual(filter(LIST, 'zzz'), []);
});

test('unknownIn reports each unknown placeholder once, in order', () => {
    const allowed = LIST.map((p) => p.name);
    assert.deepEqual(unknownIn('**Von:** {staff.name}\n{info}', allowed), []);
    assert.deepEqual(unknownIn('{nope} {staff.name} {other} {nope}', allowed), ['nope', 'other']);
    // like TemplateRenderer: only lower-case names count as placeholders
    assert.deepEqual(unknownIn('{Nope} {not a token} {}', allowed), []);
});

test('apply inserts the token and puts the caret behind it', () => {
    assert.deepEqual(apply('Von: {', { start: 5, end: 6 }, 'staff.name'), { text: 'Von: {staff.name}', caret: 17 });
    assert.deepEqual(apply('A {sta} B', { start: 2, end: 7 }, 'staff.name'), { text: 'A {staff.name} B', caret: 14 });
    assert.deepEqual(apply('AB', { start: 1, end: 1 }, 'info'), { text: 'A{info}B', caret: 7 });
});
