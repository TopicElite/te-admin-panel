// static/js/table-labels.js: column names for stacked .user-table cells. Arrays come from the vm realm,
// hence the spread before deepEqual. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');

function load() {
    const window = {};
    const document = { readyState: 'loading', addEventListener() {}, querySelectorAll() { return []; } };
    vm.runInContext(fs.readFileSync(path.join(JS, 'table-labels.js'), 'utf8'), vm.createContext({ window, document }));
    return window.TETableLabels;
}

test('cleanLabel drops sort arrows and collapses whitespace', () => {
    const { cleanLabel } = load();
    assert.equal(cleanLabel('  Kennzeichen <span>↕</span> '.replace(/<[^>]+>/g, '')), 'Kennzeichen');
    assert.equal(cleanLabel('Last\n      join ▲'), 'Last join');
    assert.equal(cleanLabel(''), '');
    assert.equal(cleanLabel(null), '');
});

test('columnLabels repeats a header over its colspan', () => {
    const { columnLabels } = load();
    assert.deepEqual(
        [...columnLabels([{ text: 'Name', colspan: 1 }, { text: 'Money ↕', colspan: 2 }, { text: ' ', colspan: 1 }])],
        ['Name', 'Money', 'Money', '']);
});

test('columnLabels treats a missing or broken colspan as 1', () => {
    const { columnLabels } = load();
    assert.deepEqual([...columnLabels([{ text: 'A' }, { text: 'B', colspan: 0 }, { text: 'C', colspan: 'x' }])], ['A', 'B', 'C']);
});
