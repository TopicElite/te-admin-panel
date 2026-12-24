// Editor of te_world in the game (te_world/web): forms, what goes to the server, texts, and the data files it shares
// with the panel. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '../../..');
const WEB = path.join(ROOT, 'te_world/web');
const M = require(path.join(WEB, 'model.js'));
const read = (...p) => fs.readFileSync(path.join(...p), 'utf8');
const locale = (lang) => JSON.parse(read(ROOT, 'te_world/locales', lang + '.json'));
const global = (file, name) => {
    const window = {};
    vm.runInContext(read(WEB, file), vm.createContext({ window }));
    return window[name];
};

test('an elevator survives the form: record → form → what is sent', () => {
    const record = {
        id: 7, name: 'FIB', direct: false, enabled: true, floors: [
            { label: 'Lobby', description: 'Desk', x: 1.234, y: -2, z: 3, heading: 90, jobs: { police: 2, ambulance: 0 } },
            { label: 'Roof', x: 1, y: 2, z: 30, heading: 0, arrivalOnly: true },
        ],
    };
    const form = M.toForm('elevator', record);
    assert.equal(form.floors[0].jobs, 'ambulance:0, police:2');
    assert.equal(form.floors[0].open, true);
    const sent = M.payload('elevator', form);
    assert.equal(sent.id, 7);
    assert.deepEqual(sent.floors[0], { x: 1.23, y: -2, z: 3, heading: 90, label: 'Lobby', description: 'Desk', jobs: 'ambulance:0, police:2', arrivalOnly: false });
    assert.equal(sent.floors[1].arrivalOnly, true);
    form.floors[0].open = false;
    assert.ok(M.same(M.payload('elevator', form), sent), 'folding the options is no change');
});

test('a new record has no id and no position until one is set', () => {
    const blip = M.toForm('blip', null);
    assert.equal(M.problem('blip', blip), 'bad_coords');
    assert.ok(!('id' in M.payload('blip', blip)));
    M.place(blip, 'blip', { x: 10.129, y: 20, z: 30, heading: 90 });
    assert.equal(M.problem('blip', blip), null);
    assert.equal(blip.x, '10.13');
    assert.equal(blip.heading, '0', 'a blip takes no heading');
    const npc = M.place(M.toForm('npc', null), 'npc', { x: 1, y: 2, z: 3, heading: 271.24 });
    assert.equal(npc.heading, '271.24');
    assert.equal(M.problem('npc', npc), 'bad_model');
});

test('problems of an elevator in the order the server names them', () => {
    const f = M.toForm('elevator', null);
    assert.equal(M.problem('elevator', f), 'bad_name');
    f.name = 'A';
    assert.equal(M.problem('elevator', f), 'need_two_floors');
    const at = () => M.floorForm({ x: 1, y: 2, z: 3 });
    f.floors = [at(), at(), at()];
    f.direct = true;
    assert.equal(M.problem('elevator', f), 'direct_two_floors');
    f.direct = false;
    assert.equal(M.problem('elevator', f), null);
    f.floors.forEach((x) => { x.arrivalOnly = true; });
    assert.equal(M.problem('elevator', f), 'no_stop');
    f.floors[1].z = '';
    assert.equal(M.problem('elevator', f), 'bad_coords');
    f.floors = Array.from({ length: 21 }, at);
    assert.equal(M.problem('elevator', f), 'too_many_floors');
});

test('pasted vectors and numbers', () => {
    assert.deepEqual(M.parseSpot('vector4(1.5, -2.0, 3, 90.25)'), { x: 1.5, y: -2, z: 3, heading: 90.25 });
    assert.deepEqual(M.parseSpot('vec3(1, 2, 3)'), { x: 1, y: 2, z: 3 });
    assert.deepEqual(M.parseSpot('x = 1, y = 2, z = 3'), { x: 1, y: 2, z: 3 });
    assert.equal(M.parseSpot('12.5'), null);
    assert.equal(M.number('1,5'), 1.5);
    assert.equal(M.number(''), null);
    assert.equal(M.number('abc'), null);
});

test('search by name, model and number, sorted by name', () => {
    const list = [{ id: 2, label: 'Zed', model: 'a_m_m' }, { id: 1, label: '', model: 'b_f_y' }, { id: 12, label: 'Ann', model: 'c' }];
    assert.deepEqual(M.filter(list, '').map((r) => r.id), [12, 1, 2]);
    assert.deepEqual(M.filter(list, 'A_M').map((r) => r.id), [2]);
    assert.deepEqual(M.filter(list, '12').map((r) => r.id), [12]);
});

test('population: bounds, presets, sentences and load', () => {
    assert.equal(M.percent('151'), 150);
    assert.equal(M.percent('-3'), 0);
    assert.equal(M.percent('x'), 0);
    const form = M.populationForm({ peds: 21, traffic: 80, boats: true, enabled: true });
    assert.deepEqual(Object.keys(form).sort(), [...M.DENSITIES, ...M.SWITCHES].sort());
    assert.equal(M.preset(form, 100).boats, true);
    assert.equal(M.preset(form, 0).boats, false);
    assert.equal(M.say('peds', 21), 'ui.pop.say.peds.24');
    assert.equal(M.say('parked', 150), 'ui.pop.say.parked.150');
    assert.equal(M.load(form), 'ui.pop.say.load.high');
    assert.equal(M.load({ peds: 150, traffic: 0 }), 'ui.pop.say.load.very_high');
});

test('the densities and switches are those of the server', () => {
    const lua = read(ROOT, 'te_world/server/validate.lua');
    const percents = [...lua.match(/PERCENTS = \{([^}]*)\}/)[1].matchAll(/'(\w+)'/g)].map((m) => m[1]);
    const switches = [...lua.match(/SWITCHES = \{([^}]*)\}/)[1].matchAll(/(\w+) = '/g)].map((m) => m[1]);
    assert.deepEqual(M.DENSITIES, percents);
    assert.deepEqual([...M.SWITCHES].sort(), switches.sort());
});

test('German and English carry the same keys and placeholders, and every key the editor uses exists', () => {
    const en = locale('en');
    const de = locale('de');
    assert.deepEqual(Object.keys(de).sort(), Object.keys(en).sort());
    const holes = (s) => (s.match(/%[sd]/g) || []).join();
    for (const key of Object.keys(en)) assert.equal(holes(de[key]), holes(en[key]), key);
    const page = read(WEB, 'index.html') + read(WEB, 'app.js');
    const used = [...page.matchAll(/\bt\('([\w.]+)'/g), ...page.matchAll(/data-t(?:-\w+)?="([\w.]+)"/g)].map((m) => m[1]).filter((k) => !k.endsWith('.'));
    for (const d of M.DENSITIES) {
        used.push('ui.pop.' + d, 'ui.pop.' + d + '_hint', ...M.SAY[d].map((n) => `ui.pop.say.${d}.${n}`));
    }
    for (const s of M.SWITCHES) used.push('ui.pop.' + s, 'ui.pop.' + s + '_hint');
    for (const k of M.KINDS) used.push('ui.tab.' + k, 'ui.new.' + k);
    for (const c of global('blip-colours.js', 'BlipColours')) used.push('ui.colour.' + c[1]);
    // the codes the server answers
    const lua = ['validate', 'exports', 'admin', 'settings'].map((f) => read(ROOT, 'te_world/server', f + '.lua')).join('\n');
    for (const m of lua.matchAll(/(?:return (?:nil|false), |refuse\()'(\w+)'/g)) used.push('error.' + m[1]);
    const missing = [...new Set(used)].filter((k) => !(k in en));
    assert.deepEqual(missing, []);
});

test('blip colours, blip symbols and ped models match the panel', () => {
    const kotlin = read(ROOT, 'src/main/kotlin/de/topicelite/admin_panel/models/fiveMDatabase/BlipColors.kt');
    const panel = [...kotlin.matchAll(/BlipColor\((\d+), "[^"]*", "(#\w{6})"/g)].map((m) => [Number(m[1]), m[2]]);
    assert.ok(panel.length > 80);
    assert.deepEqual(JSON.parse(JSON.stringify(global('blip-colours.js', 'BlipColours'))).map((c) => [c[0], c[2]]), panel);
    const list = (source) => source.match(/var LIST = .*/)[0];
    assert.equal(list(read(WEB, 'blip-sprites.js')), list(read(ROOT, 'src/main/resources/static/js/blip-sprites.js')));
    assert.ok(fs.readFileSync(path.join(WEB, 'blip-sprites.png')).equals(fs.readFileSync(path.join(ROOT, 'src/main/resources/static/pictures/blip-sprites.png'))));
    assert.equal(read(WEB, 'ped-models.js'), read(ROOT, 'script-modules/world/src/main/resources/static/js/ped-models.js'));
});
