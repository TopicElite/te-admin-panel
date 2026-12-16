// static/js/paged-list.js: request, states and pager of the server-paged tables. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');

function element() {
    const listeners = {};
    return {
        style: {}, textContent: '', disabled: false,
        p: { textContent: '' },
        querySelector() { return this.p; },
        addEventListener(type, fn) { listeners[type] = fn; },
        click() { listeners.click(); },
    };
}

function load(fetchImpl) {
    const elements = {};
    const errors = [];
    const context = vm.createContext({
        document: { getElementById: id => (elements[id] ||= element()) },
        fetch: fetchImpl,
        AbortController,
        console: { error: (...args) => errors.push(args) },
    });
    // a top-level const is no property of the context; hand it out explicitly
    vm.runInContext(fs.readFileSync(path.join(JS, 'paged-list.js'), 'utf8') + '\nthis.TEPagedList = TEPagedList;', context);
    return { TEPagedList: context.TEPagedList, elements, errors };
}

const OPTIONS = { url: '/api/x', tableId: 'table', errorText: 'failed', logLabel: 'Loading failed:' };

test('load stores the paging numbers and hands the rows to render', async () => {
    const answer = { totalPages: 3, totalElements: 25, currentPage: 1, content: ['a', 'b'] };
    const { TEPagedList, elements } = load(async () => ({ ok: true, json: async () => answer }));
    const rendered = [];
    const list = { page: 0, render(rows, data) { rendered.push([rows, data]); } };

    await TEPagedList.load(list, OPTIONS);

    assert.equal(list.page, 1);
    assert.equal(list.totalPages, 3);
    assert.equal(list.totalElements, 25);
    assert.equal(rendered.length, 1);
    assert.equal(rendered[0][0], answer.content);
    assert.equal(rendered[0][1], answer);
    assert.equal(elements.loadingIndicator.style.display, 'flex');
    assert.equal(elements.table.style.display, 'none');
});

test('load shows the error text for a failed answer', async () => {
    const { TEPagedList, elements, errors } = load(async () => ({ ok: false, status: 500 }));
    await TEPagedList.load({ render() { assert.fail('no render'); } }, OPTIONS);

    assert.equal(elements.loadingIndicator.style.display, 'none');
    assert.equal(elements.noResults.style.display, 'block');
    assert.equal(elements.noResults.p.textContent, 'failed');
    assert.equal(errors.length, 1);
});

test('load stays silent when a newer request aborted it', async () => {
    const aborted = Object.assign(new Error('aborted'), { name: 'AbortError' });
    const { TEPagedList, elements, errors } = load(async () => { throw aborted; });
    await TEPagedList.load({ render() {} }, OPTIONS);

    assert.equal(elements.noResults.style.display, 'none');
    assert.equal(errors.length, 0);
});

test('load aborts the request that is still running', () => {
    const { TEPagedList } = load(() => new Promise(() => {}));
    const list = { render() {} };
    TEPagedList.load(list, OPTIONS);
    const first = list.abortController;
    TEPagedList.load(list, OPTIONS);
    assert.equal(first.signal.aborted, true);
    assert.notEqual(list.abortController, first);
});

test('showPage disables the pager at the ends and hides it for a single page', () => {
    const { TEPagedList, elements } = load();
    TEPagedList.showPage({ page: 0, totalPages: 1 }, 'table', 'Page 1 of 1');
    assert.equal(elements.prevPage.disabled, true);
    assert.equal(elements.nextPage.disabled, true);
    assert.equal(elements.pagination.style.display, 'none');
    assert.equal(elements.table.style.display, 'table');
    assert.equal(elements.pageInfo.textContent, 'Page 1 of 1');

    TEPagedList.showPage({ page: 1, totalPages: 3 }, 'table', 'Page 2 of 3');
    assert.equal(elements.prevPage.disabled, false);
    assert.equal(elements.nextPage.disabled, false);
    assert.equal(elements.pagination.style.display, 'flex');
});

test('wirePager turns pages within the bounds only', () => {
    const { TEPagedList, elements } = load();
    let fetched = 0;
    const list = { page: 0, totalPages: 2, fetch() { fetched++; } };
    TEPagedList.wirePager(list);

    elements.prevPage.click();
    assert.equal(list.page, 0);
    elements.nextPage.click();
    elements.nextPage.click();
    assert.equal(list.page, 1);
    assert.equal(fetched, 1);
});
