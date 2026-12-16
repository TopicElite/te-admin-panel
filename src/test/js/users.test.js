// static/js/users.js: duration texts of the user list and the user record. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');

function load() {
    const context = vm.createContext({
        document: { addEventListener() {} },
        // "key:arg" makes the chosen key and its argument visible
        TEI18n: { t: (key, arg) => (arg === undefined ? key : key + ':' + arg) },
    });
    vm.runInContext(fs.readFileSync(path.join(JS, 'users.js'), 'utf8'), context);
    return context;
}

test('formatDurationMinutes names days, hours and minutes with singular and plural', () => {
    const { formatDurationMinutes } = load();
    assert.equal(formatDurationMinutes(1440 + 60 + 1), 'js.user.duration.day:1, js.user.duration.hour:1, js.user.duration.minute:1');
    assert.equal(formatDurationMinutes(2 * 1440 + 3 * 60), 'js.user.duration.days:2, js.user.duration.hours:3');
    assert.equal(formatDurationMinutes(45), 'js.user.duration.minutes:45');
});

test('formatDurationMinutes shows zero minutes instead of an empty text', () => {
    assert.equal(load().formatDurationMinutes(0), 'js.user.duration.minutes:0');
});

test('formatListPlayTime shortens to hours and minutes and hides unknown or zero', () => {
    const { formatListPlayTime } = load();
    assert.equal(formatListPlayTime(185), '3h 5m');
    assert.equal(formatListPlayTime(60), '1h 0m');
    assert.equal(formatListPlayTime(45), '45m');
    assert.equal(formatListPlayTime(0), '—');
    assert.equal(formatListPlayTime(null), '—');
    assert.equal(formatListPlayTime(undefined), '—');
});

test('an empty list after a FiveM search says that the characters belong to no known player', () => {
    const { emptyUserCount } = load();
    assert.equal(emptyUserCount(null), 'js.user.list.count:0');
    assert.equal(emptyUserCount({ licenses: [], characters: [] }), 'js.user.list.count:0');
    assert.equal(emptyUserCount({ licenses: ['abc'], characters: [{ name: 'Anna', job: 'police' }] }),
        'js.user.list.count:0 — js.user.list.fivem-filter.no-users');
});
