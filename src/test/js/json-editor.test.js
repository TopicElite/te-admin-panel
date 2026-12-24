// static/js/json-editor.js: highlighting of one line, the place of a mistake, the formatter, Tab and Enter.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const window = {};
vm.runInContext(
    fs.readFileSync(path.join(__dirname, '../../main/resources/static/js/json-editor.js'), 'utf8'),
    // No textarea[data-json-editor]: only the functions remain.
    vm.createContext({ window, document: { querySelectorAll: () => [] } }));
const { lineHtml, check, format, indent, lineBreak, difference } = window.TEJson;
const plain = value => JSON.parse(JSON.stringify(value));
const text = html => html.replace(/<[^>]*>/g, '').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&');

test('highlight: key, string, number, literal, unknown word', () => {
    assert.equal(lineHtml('  "id": "a<b", 1.5'),
        '  <span class="jsx-key">"id"</span><span class="jsx-punct">:</span> <span class="jsx-str">"a&lt;b"</span>' +
        '<span class="jsx-punct">,</span> <span class="jsx-num">1.5</span>');
    assert.match(lineHtml('true null'), /jsx-lit">true.*jsx-lit">null/);
    assert.match(lineHtml('[ 01, nope ]'), /jsx-bad">01.*jsx-bad">nope/);
});

test('highlight: never changes the text, whatever is typed', () => {
    for (const line of ['', '   ', '"open', '"a\\"b": "c\\\\"', '<script>&amp;', '{"a":[1,,2]}}', '"\\', 'ä "ü" 🚗\t:']) {
        assert.equal(text(lineHtml(line)), line);
    }
});

test('check: valid objects and lists', () => {
    for (const ok of ['{}', '[]', ' {"a": [1, -2.5e3, true, null, "x\\n\\u00e4"], "b": {"c": {}}}\n']) assert.equal(check(ok), null);
});

test('check: the first mistake with line and column', () => {
    const cases = [
        ['{\n  "a": 1\n  "b": 2\n}', 'comma', 3, 3],
        ['{\n  "a": 1,\n}', 'trailing', 2, 9],
        ['[1, 2,\n]', 'trailing', 1, 6],
        ['{\n  a: 1\n}', 'key', 2, 3],
        ['{ "a" 1 }', 'colon', 1, 7],
        ['{ "a": }', 'value', 1, 8],
        ['{\n  "a": "x\n}', 'string', 2, 8],
        ['{ "a": "\\q" }', 'escape', 1, 8],
        ['{ "a": "\\u12" }', 'escape', 1, 8],
        ['{ "a": "x\ty" }', 'control', 1, 8],
        ['{ "a": 01 }', 'word', 1, 8],
        ["{ 'a': 1 }", 'key', 1, 3],
        ['{ "a": yes }', 'word', 1, 8],
        ['{ "a": [1, 2 }', 'bracket', 1, 14],
        ['{\n  "a": [1, 2]', 'unclosed-object', 2, 14],
        ['[1', 'unclosed-list', 1, 3],
        ['{} x', 'extra', 1, 4],
        ['', 'empty', 1, 1],
        ['  42', 'top', 1, 3],
        ['null', 'top', 1, 1],
    ];
    for (const [json, code, line, column] of cases) {
        const found = check(json);
        assert.deepEqual([found?.code, found?.line, found?.column], [code, line, column], JSON.stringify(json));
    }
});

test('check: everything JSON.parse refuses has a place, everything it takes passes', () => {
    const seed = '{"a": [1, true, "x"], "b": {"c": null}}';
    for (let i = 0; i < seed.length; i++) {
        for (const broken of [seed.slice(0, i) + seed.slice(i + 1), seed.slice(0, i) + ',' + seed.slice(i), seed.slice(0, i)]) {
            let valid = true;
            try { JSON.parse(broken); } catch { valid = false; }
            const found = check(broken);
            assert.equal(found === null, valid, broken);
            if (found) assert.notEqual(found.code, 'invalid', broken);
        }
    }
});

test('check: deep nesting and long strings do not run out of stack', () => {
    assert.equal(check('['.repeat(5000) + ']'.repeat(5000)), null);
    assert.equal(check('["' + '\\n'.repeat(400000) + 'x"').code, 'unclosed-list');
});

test('format: two spaces, short lists on one line, empty groups closed', () => {
    assert.equal(format('{"id":"x","pos":[1.0,-2,3],"list":[{"a":{}},[]]}'),
        '{\n  "id": "x",\n  "pos": [1.0, -2, 3],\n  "list": [\n    {\n      "a": {}\n    },\n    []\n  ]\n}');
    const long = JSON.stringify(Array.from({ length: 40 }, (_, i) => 'item' + i));
    assert.equal(format(long).split('\n').length, 42);
});

test('format: numbers, key order and repeated keys stay as written; formatting twice changes nothing', () => {
    const once = format('{"10":12345678901234567890,"2":1.50,"2":1e3,"s":"a, b: {c}"}');
    assert.equal(once, '{\n  "10": 12345678901234567890,\n  "2": 1.50,\n  "2": 1e3,\n  "s": "a, b: {c}"\n}');
    assert.equal(format(once), once);
});

test('Tab: spaces at the cursor, whole lines with a selection', () => {
    assert.deepEqual(plain(indent('ab', 1, 1, false)), { from: 1, to: 1, text: '  ', start: 3, end: 3 });
    const edit = indent('{\n"a": 1,\n\n"b": 2\n}', 3, 15, false);
    assert.equal(edit.text, '  "a": 1,\n\n  "b": 2');
    assert.deepEqual([edit.from, edit.start, edit.end], [2, 5, 19]);
});

test('Tab: a selection up to the start of a line leaves that line alone', () => {
    assert.equal(indent('a\nb\nc', 0, 4, false).text, '  a\n  b');
});

test('Shift+Tab: takes one level back, never past the line start', () => {
    const edit = indent('    "a"', 6, 6, true);
    assert.deepEqual([edit.from, edit.text, edit.start, edit.end], [0, '  "a"', 4, 4]);
    assert.equal(indent('\t"a"', 0, 0, true).text, '"a"');
    const none = indent('"a"', 1, 1, true);
    assert.deepEqual([none.text, none.start], ['"a"', 1]);
    assert.deepEqual([indent('  "a"', 1, 1, true).start], [0]);
});

test('Enter: keeps the indentation, one level more after an opening bracket', () => {
    assert.equal(lineBreak('  "a": 1,', 9), '\n  ');
    assert.equal(lineBreak('  "a": {', 8), '\n    ');
    assert.equal(lineBreak('', 0), '\n');
});

test('difference: only the changed middle', () => {
    assert.deepEqual(plain(difference('{"a":1}', '{"a": 1}')), { from: 5, to: 5, text: ' ' });
    assert.deepEqual(plain(difference('aa', 'aaa')), { from: 2, to: 2, text: 'a' });
    assert.deepEqual(plain(difference('x', 'x')), { from: 1, to: 1, text: '' });
});

test('every message of the check exists in both languages', () => {
    const js = fs.readFileSync(path.join(__dirname, '../../main/resources/static/js/json-editor.js'), 'utf8');
    const codes = ['value', 'key', 'colon', 'comma', 'extra', 'string', 'escape', 'control', 'bracket', 'trailing', 'word',
        'unclosed-object', 'unclosed-list', 'empty', 'invalid', 'top'];
    for (const file of ['config.properties', 'config_de.properties']) {
        const bundle = fs.readFileSync(path.join(__dirname, '../../main/resources/i18n', file), 'utf8');
        for (const key of codes.map(c => 'error.' + c).concat(['format', 'keys', 'plain', 'at'])) {
            assert.ok(bundle.includes('\njs.json.' + key + '='), file + ': js.json.' + key);
        }
    }
    assert.ok(codes.every(c => js.includes("'" + c + "'")));
});
