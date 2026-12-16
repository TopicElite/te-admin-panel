// static/js/item-editor.js: the "unsaved changes" texts exist in the page only while there is a draft.
// Testers read the page text and saw every item as unsaved, because the hidden dot carried its text.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');
const LABEL = 'Unsaved changes';

function element(tag, attrs) {
    const el = {
        tagName: tag.toUpperCase(), hidden: false, children: [], className: '', attrs: Object.assign({}, attrs),
        _text: '',
        get textContent() { return this._text + this.children.map((c) => c.textContent).join(''); },
        set textContent(v) { this._text = String(v); this.children = []; },
        getAttribute(name) { return Object.prototype.hasOwnProperty.call(this.attrs, name) ? this.attrs[name] : null; },
        removeAttribute(name) { delete this.attrs[name]; },
        appendChild(child) { this.children.push(child); return child; },
        set title(v) { this.attrs.title = v; },
        get title() { return this.attrs.title || ''; },
    };
    return el;
}

function page(draftIds, savedId) {
    const store = new Map();
    draftIds.forEach((id) => store.set('bl.itemDraft:' + id, JSON.stringify({ values: { label: 'x' }, base: {} })));
    const sessionStorage = {
        get length() { return store.size; },
        key: (i) => Array.from(store.keys())[i],
        getItem: (k) => (store.has(k) ? store.get(k) : null),
        setItem: (k, v) => store.set(k, v),
        removeItem: (k) => store.delete(k),
    };
    const items = [1, 2].map((id) => {
        const dot = element('span', { 'data-unsaved-label': LABEL });
        dot.hidden = true;
        return { dataset: { itemId: String(id) }, dot, querySelector: (s) => (s === '.item-draft-dot' ? dot : null) };
    });
    const pageCfg = { dataset: savedId ? { savedItemId: String(savedId) } : {} };
    const listeners = {};
    const document = {
        addEventListener(type, fn) { (listeners[type] = listeners[type] || []).push(fn); },
        getElementById: (id) => (id === 'itemsPageConfig' ? pageCfg : null),
        querySelectorAll: (s) => (s === '.fl-item[data-item-id]' ? items : []),
        querySelector(s) {
            const m = /^\.fl-item\[data-item-id="(\d+)"\]$/.exec(s);
            if (m) return items.find((i) => i.dataset.itemId === m[1]) || null;
            return null;
        },
        createElement: (tag) => element(tag),
    };
    const window = { sessionStorage };
    const context = vm.createContext({
        document, window, performance: { getEntriesByType: () => [{ type: 'navigate' }] },
        TEI18n: { t: (k) => k }, JSON,
    });
    vm.runInContext(fs.readFileSync(path.join(JS, 'item-editor.js'), 'utf8'), context);
    listeners.DOMContentLoaded.forEach((fn) => fn());
    return { items, store };
}

test('without a draft no item carries the text', () => {
    const { items } = page([]);
    for (const item of items) {
        assert.equal(item.dot.hidden, true);
        assert.equal(item.dot.textContent, '');
        assert.equal(item.dot.getAttribute('title'), null);
    }
});

test('an item with a draft shows the dot with its text, the other none', () => {
    const { items } = page([2]);
    assert.equal(items[1].dot.hidden, false);
    assert.equal(items[1].dot.textContent, LABEL);
    assert.equal(items[1].dot.getAttribute('title'), LABEL);
    assert.equal(items[0].dot.textContent, '');
});

test('after saving, the draft of the saved item is gone and so is its text', () => {
    const { items, store } = page([1], 1);
    assert.equal(store.has('bl.itemDraft:1'), false);
    assert.equal(items[0].dot.hidden, true);
    assert.equal(items[0].dot.textContent, '');
});
