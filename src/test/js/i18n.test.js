// static/js/i18n.js: dates in the pattern of the language (format.date / format.date-time). Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');

function load(messages, zone) {
    const metas = {
        'meta[name="te-i18n"]': { content: JSON.stringify(messages) },
        'meta[name="te-time-zone"]': { content: zone || 'UTC' },
    };
    const context = vm.createContext({
        Intl,
        document: {
            documentElement: { lang: 'en' },
            querySelector: selector => metas[selector] || null,
            querySelectorAll: () => [],
            addEventListener() {},
        },
    });
    vm.runInContext(fs.readFileSync(path.join(JS, 'i18n.js'), 'utf8') + '\nthis.TEI18n = TEI18n;', context);
    return context.TEI18n;
}

const GERMAN = { 'format.date': 'dd.MM.yyyy', 'format.date-time': 'dd.MM.yyyy HH:mm' };
const ENGLISH = { 'format.date': 'yyyy-MM-dd', 'format.date-time': 'yyyy-MM-dd HH:mm' };

test('date prints a wall-clock value in the pattern of the language, without a time zone shift', () => {
    assert.equal(load(GERMAN).date('2026-09-25T23:30:00'), '25.09.2026');
    assert.equal(load(ENGLISH).date('2026-09-25T23:30:00'), '2026-09-25');
    assert.equal(load(GERMAN, 'America/New_York').date('2026-09-25T23:30:00', true), '25.09.2026 23:30');
    assert.equal(load(ENGLISH).date('2026-09-25'), '2026-09-25');
});

test('date leaves empty and unreadable values alone', () => {
    const t = load(ENGLISH);
    assert.equal(t.date(null), '');
    assert.equal(t.date(''), '');
    assert.equal(t.date('yesterday'), 'yesterday');
});

test('dateTime without options uses format.date-time in the system time zone', () => {
    assert.equal(load(GERMAN, 'Europe/Berlin').dateTime('2026-12-08T09:30:00Z'), '08.12.2026 10:30');
    assert.equal(load(ENGLISH, 'UTC').dateTime('2026-12-08T09:30:00Z'), '2026-12-08 09:30');
});

test('stored resolves tokens of stored texts and keeps unknown ones', () => {
    const t = load({ 'js.deploy.log.backup-saved': '{0} saved' });
    assert.equal(t.stored('[Backup] ⟦js.deploy.log.backup-saved|[esx]/res⟧'), '[Backup] [esx]/res saved');
    assert.equal(t.stored('⟦js.gone|x⟧ rest'), '⟦js.gone|x⟧ rest');
    assert.equal(t.stored('plain line'), 'plain line');
});
