// Item lists of the te_* resources (install/items/): ox_inventory.lua is always there, esx.sql and qbcore.lua (where
// present) name exactly the same items, and the README of the resource (te_staff: docs/te-staff.md) points to the folder.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');

const PARSERS = {
    'ox_inventory.lua': (src) => [...src.matchAll(/^\s*\['([\w-]+)'\]\s*=\s*\{/gm)].map((m) => m[1]),
    'qbcore.lua': (src) => [...src.matchAll(/^\s*([\w-]+)\s*=\s*\{\s*name\s*=\s*'([\w-]+)'/gm)].map((m) => {
        assert.equal(m[1], m[2], `qbcore.lua: key ${m[1]} and name ${m[2]} differ`);
        return m[2];
    }),
    'esx.sql': (src) => [...src.matchAll(/^\s*\('([\w-]+)',/gm)].map((m) => m[1]),
};

const resources = fs.readdirSync(ROOT).filter((name) => name.startsWith('te_')
    && fs.existsSync(path.join(ROOT, name, 'install', 'items')));

test('the parsers read all three formats', () => {
    assert.deepEqual(PARSERS['ox_inventory.lua']("return {\n    ['a_b'] = {\n        label = 'A',\n    },\n}"), ['a_b']);
    assert.deepEqual(PARSERS['qbcore.lua']("return {\n    a_b = { name = 'a_b', label = 'A' },\n}"), ['a_b']);
    assert.deepEqual(PARSERS['esx.sql']("INSERT IGNORE INTO `items` VALUES\n    ('a_b', 'A', 1, 0, 1),\n    ('c', 'C', 1, 0, 1);"), ['a_b', 'c']);
});

// qb-inventory stacks an item that is not unique by its name and drops the metadata of the new piece.
const WITH_METADATA = ['bank_card', 'car_wax', 'hl_keycard', 'hunting_license', 'markedbills', 'paint_sealant', 'phone', 'tuning_module'];

test('QBCore: items told apart by their metadata are unique', () => {
    const seen = new Set();
    for (const name of resources) {
        const file = path.join(ROOT, name, 'install/items/qbcore.lua');
        if (!fs.existsSync(file)) continue;
        for (const [, item, rest] of fs.readFileSync(file, 'utf8').matchAll(/^\s*([\w-]+)\s*=\s*\{(.*)$/gm)) {
            if (!WITH_METADATA.includes(item)) continue;
            seen.add(item);
            assert.match(rest, /unique = true/, `${name}: ${item}`);
        }
    }
    // the export of te-scripts has all of them, the one of the panel none
    for (const item of seen.size ? WITH_METADATA : []) assert.ok(seen.has(item), `${item} is in no list`);
});

test('there are item lists', () => {
    assert.ok(resources.length > 0);
});

for (const name of resources) {
    test(`${name}: item lists agree and the README points to them`, () => {
        const dir = path.join(ROOT, name, 'install', 'items');
        const files = fs.readdirSync(dir);
        assert.ok(files.includes('ox_inventory.lua'), 'ox_inventory.lua is missing');
        const ox = PARSERS['ox_inventory.lua'](fs.readFileSync(path.join(dir, 'ox_inventory.lua'), 'utf8'));
        assert.ok(ox.length > 0, 'ox_inventory.lua names no item');
        assert.equal(new Set(ox).size, ox.length, 'ox_inventory.lua names an item twice');
        for (const file of files) {
            const parse = PARSERS[file];
            assert.ok(parse, `unknown file ${file}`);
            assert.deepEqual(parse(fs.readFileSync(path.join(dir, file), 'utf8')), ox, `${file} differs from ox_inventory.lua`);
        }
        // te_staff has no README of its own, its public page is docs/te-staff.md.
        const readmePath = fs.existsSync(path.join(ROOT, name, 'README.md'))
            ? path.join(ROOT, name, 'README.md') : path.join(ROOT, 'docs', name.replace('_', '-') + '.md');
        assert.ok(fs.readFileSync(readmePath, 'utf8').includes('install/items/'), `${readmePath} does not mention install/items/`);
    });
}
