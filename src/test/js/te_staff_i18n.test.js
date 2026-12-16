// te_staff/html/js/i18n.js: texts of the in-game menu in German and English. Both tables carry the same keys and
// placeholders, every t('…') of the menu exists, and lookup, fallback and placeholders behave.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const HTML = path.join(__dirname, '../../../te_staff/html');

function load() {
    const context = vm.createContext({ window: {} });
    vm.runInContext(fs.readFileSync(path.join(HTML, 'js/i18n.js'), 'utf8'), context);
    return context.window.TE_I18N;
}

const placeholders = (text) => [...String(text).matchAll(/\{([\w.]+)\}/g)].map((m) => m[1]).sort().join(',');

test('German and English carry the same keys and placeholders', () => {
    const { texts } = load();
    const de = Object.keys(texts.de).sort();
    const en = Object.keys(texts.en).sort();
    assert.deepEqual(de, en);
    for (const key of de) {
        assert.notEqual(texts.de[key], '', 'German text of ' + key);
        assert.notEqual(texts.en[key], '', 'English text of ' + key);
        assert.equal(placeholders(texts.de[key]), placeholders(texts.en[key]), 'placeholders of ' + key);
    }
});

test('every fixed key the menu uses exists', () => {
    const { texts } = load();
    const sources = ['index.html', 'js/app.js'].map((f) => fs.readFileSync(path.join(HTML, f), 'utf8')).join('\n');
    const used = new Set([...sources.matchAll(/\bt\('([\w.]+)'/g)].map((m) => m[1]).filter((k) => !k.endsWith('.')));
    const missing = [...used].filter((key) => !(key in texts.de));
    assert.deepEqual(missing, []);
});

test('lookup, fallback and placeholders', () => {
    const i18n = load();
    assert.equal(i18n.DEFAULT, 'en');
    assert.equal(i18n.normalize('EN-gb'), 'en');
    assert.equal(i18n.normalize('fr'), null);
    assert.equal(i18n.t('de', 'ui.app.einstellungen'), 'Einstellungen');
    assert.equal(i18n.t('en', 'ui.app.einstellungen'), 'Settings');
    assert.equal(i18n.t('fr', 'ui.app.einstellungen'), 'Settings');
    assert.equal(i18n.t('en', 'js.give_done', { given: 2, total: 3 }), 'Run done: 2 of 3 given.');
    assert.equal(i18n.t('en', 'js.give_done', { given: 2 }), 'Run done: 2 of {total} given.');
    assert.equal(i18n.t('en', 'no.such.key'), 'no.such.key');
});
