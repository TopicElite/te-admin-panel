// static/js/user-view.js: revoke routes of the user record. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');

function load() {
    const context = vm.createContext({
        window: { location: { pathname: '/user/4711/view', search: '' } },
        document: { addEventListener() {} },
        TEActions: { register() {} },
        // "key:arg" makes the chosen key and its argument visible
        TEI18n: { t: (key, arg) => (arg === undefined ? key : key + ':' + arg) },
    });
    vm.runInContext(fs.readFileSync(path.join(JS, 'user-view.js'), 'utf8'), context);
    return context;
}

test('revokeUrl builds the route of each sanction type for the user in the URL', () => {
    const { revokeUrl } = load();
    assert.equal(revokeUrl('whitelist', 5), '/user/4711/whitelist/5/revoke');
    assert.equal(revokeUrl('ban', 7), '/user/4711/ban/7/revoke');
    assert.equal(revokeUrl('tempban', 7), '/user/4711/tempban/7/revoke');
    assert.equal(revokeUrl('warn', 1), '/user/4711/warn/1/revoke');
    assert.equal(revokeUrl('discordtimeout', 2), '/user/4711/discord/timeout/2/revoke');
    assert.equal(revokeUrl('discordban', 3), '/user/4711/discord/ban/3/revoke');
    assert.equal(revokeUrl('unknown', 3), '');
});

test('the switch "revoke linked bans" shows only for (temp) bans with ban-evasion copies', () => {
    const { offersLinkedRevoke } = load();
    const button = linked => ({ getAttribute: name => (name === 'data-linked' ? String(linked) : null) });
    assert.equal(offersLinkedRevoke('ban', button(true)), true);
    assert.equal(offersLinkedRevoke('tempban', button(true)), true);
    assert.equal(offersLinkedRevoke('ban', button(false)), false);
    assert.equal(offersLinkedRevoke('tempban', button(false)), false);
    // warnings and whitelist never have copies, even if the attribute were set
    assert.equal(offersLinkedRevoke('warn', button(true)), false);
    assert.equal(offersLinkedRevoke('ban', null), false);
});
