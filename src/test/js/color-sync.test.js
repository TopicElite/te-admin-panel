// static/js/color-sync.js: picker and text field of the game UI accent. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');

function load(elements) {
    const window = {};
    const document = {
        readyState: 'complete',
        addEventListener() {},
        querySelectorAll() { return elements ? [elements.picker] : []; },
        getElementById(id) { return elements && elements.field.id === id ? elements.field : null; },
    };
    vm.runInContext(fs.readFileSync(path.join(JS, 'color-sync.js'), 'utf8'), vm.createContext({ window, document }));
    return window.TEColorSync;
}

function input(props) {
    const listeners = {};
    return Object.assign({
        dataset: {},
        addEventListener(type, fn) { listeners[type] = fn; },
        fire(type) { listeners[type](); },
    }, props);
}

test('normalize accepts #rgb and #rrggbb in any case and nothing else', () => {
    const { normalize } = load();
    assert.equal(normalize(' #AABBCC '), '#aabbcc');
    assert.equal(normalize('#abc'), '#aabbcc');
    assert.equal(normalize(''), null);
    assert.equal(normalize(null), null);
    assert.equal(normalize('aabbcc'), null);
    assert.equal(normalize('#abcd'), null);
    assert.equal(normalize('red'), null);
});

test('picker and text field follow each other, an invalid text leaves the picker alone', () => {
    const field = input({ id: 'setting-game-ui-accent', value: '#112233' });
    const picker = input({ value: '#000000', dataset: { colorSync: 'setting-game-ui-accent' } });
    load({ field, picker });
    assert.equal(picker.value, '#112233');
    picker.value = '#445566';
    picker.fire('input');
    assert.equal(field.value, '#445566');
    field.value = 'nope';
    field.fire('input');
    assert.equal(picker.value, '#445566');
    field.value = '#FFF';
    field.fire('input');
    assert.equal(picker.value, '#ffffff');
});
