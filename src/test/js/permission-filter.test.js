// static/js/permission-filter.js: the footer counter also counts the other fields of the form. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');

function load() {
    const window = {};
    const context = vm.createContext({
        window,
        document: { querySelectorAll: () => [] },
        TEI18n: { t: key => key },
    });
    vm.runInContext(fs.readFileSync(path.join(JS, 'permission-filter.js'), 'utf8'), context);
    return window.TEPermissionFilter;
}

function field(props) {
    return { name: 'x', type: 'text', value: '', checked: false, disabled: false, readOnly: false, ...props };
}

// A form whose rights live in `root`; root.contains says which fields belong to the rights.
function form(fields, rightsFields) {
    return {
        form: { elements: fields },
        root: { contains: f => rightsFields.includes(f) },
    };
}

test('the name and the colour of a group count as changes, the rights and fixed fields do not', () => {
    const { extraFields, changedExtras } = load();
    const name = field({ name: 'name', value: 'Support' });
    const color = field({ name: 'color', type: 'color', value: '#ff0000' });
    const right = field({ name: 'canBan', type: 'checkbox' });
    const csrf = field({ name: '_csrf', type: 'hidden', value: 't' });
    const locked = field({ name: 'locked', readOnly: true });
    const { form: f, root } = form([name, color, right, csrf, locked], [right]);

    const extras = extraFields(f, root);
    assert.equal(extras.map(e => e.input.name).join(','), 'name,color');
    assert.equal(changedExtras(extras), 0);

    name.value = 'Support Lead';
    assert.equal(changedExtras(extras), 1);
    color.value = '#00ff00';
    assert.equal(changedExtras(extras), 2);
    name.value = 'Support';
    assert.equal(changedExtras(extras), 1);
});

test('without a form there is nothing else to count', () => {
    const { extraFields } = load();
    assert.equal(extraFields(null, { contains: () => false }).length, 0);
});

test('checkboxes outside the rights compare their state', () => {
    const { fieldValue } = load();
    assert.equal(fieldValue(field({ type: 'checkbox', checked: true, value: 'true' })), true);
    assert.equal(fieldValue(field({ value: 'abc' })), 'abc');
});

test('owners and admins hold all rights, the counter says so', () => {
    const window = {};
    const context = vm.createContext({
        window,
        document: { querySelectorAll: () => [] },
        TEI18n: { t: (key, ...args) => key + ':' + args.join('/') },
    });
    vm.runInContext(fs.readFileSync(path.join(JS, 'permission-filter.js'), 'utf8'), context);
    const { totalText } = window.TEPermissionFilter;
    assert.equal(totalText('owner', 0, 93), 'js.team.perm.total-owner:93');
    assert.equal(totalText('admin', 2, 93), 'js.team.perm.total-admin:93');
    assert.equal(totalText(undefined, 5, 93), 'js.team.perm.total:5/93');
});
