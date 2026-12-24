// Admin UI of te_jobs (te_jobs/web/): texts in both languages, and the logic without the DOM (forms, what is sent,
// reordering grades with `from`). Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../../te_jobs');
const read = (f) => fs.readFileSync(path.join(ROOT, f), 'utf8');
const M = require(path.join(ROOT, 'web/model.js'));

/** The tables EN and DE of client/admin_texts.lua: one `key = 'text',` or `['key'] = 'text',` per line. */
function texts() {
    const lua = read('client/admin_texts.lua');
    const table = (name) => {
        const block = lua.match(new RegExp(`^local ${name} = \\{\\n([\\s\\S]*?)^\\}`, 'm'))[1];
        const out = {};
        for (const line of block.split('\n').filter((l) => l.trim())) {
            const m = line.match(/^\s+(?:\['([\w.]+)'\]|(\w+)) = '(.*)',$/);
            assert.ok(m, 'unreadable line: ' + line);
            const key = m[1] || m[2];
            assert.ok(!(key in out), 'twice: ' + key);
            out[key] = m[3];
        }
        return out;
    };
    return { en: table('EN'), de: table('DE') };
}
const placeholders = (s) => [...s.matchAll(/\{(\w+)\}/g)].map((m) => m[1]).sort().join();

test('texts: same keys and placeholders in English and German', () => {
    const { en, de } = texts();
    assert.deepEqual(Object.keys(de).sort(), Object.keys(en).sort());
    for (const key of Object.keys(en)) assert.equal(placeholders(de[key]), placeholders(en[key]), key);
});

test('texts: every key the UI uses exists, every refusal of the server has a text', () => {
    const { en } = texts();
    const app = read('web/app.js');
    const used = [...app.matchAll(/\bt\('([\w.]+)'/g)].map((m) => m[1]).filter((k) => !k.endsWith('.'));
    for (const m of app.matchAll(/\bt\(\w+ \? '([\w.]+)' : '([\w.]+)'/g)) used.push(m[1], m[2]);
    assert.ok(used.length > 80);
    assert.deepEqual([...new Set(used)].filter((k) => !(k in en)), []);
    for (const flag of M.FLAGS) assert.ok(en['services.' + flag], flag);

    const lua = ['server/jobs/exports.lua', 'server/jobs/grades.lua', 'server/points.lua', 'server/factionban.lua', 'server/rules.lua',
        'server/settings.lua', 'server/admin/api.lua', 'server/admin/access.lua'].map(read).join('\n');
    const codes = new Set([...lua.matchAll(/return nil, \(?'([a-z_]+)/g), ...lua.matchAll(/reason = '([a-z_]+)'/g)].map((m) => m[1]));
    // answers only a wrong caller gets, never this UI
    const internal = new Set(['bad_job', 'bad_kind', 'kind_immutable', 'job_immutable', 'unknown_setting', 'bad_value']);
    assert.deepEqual([...codes].filter((c) => !internal.has(c) && !(`reason.${c}` in en)), []);
});

test('refusal with a value', () => {
    const { en } = texts();
    assert.match(M.reasonText(en, 'grade_in_use:3'), /Grade 3 /);
    assert.equal(M.reasonText(en, 'something_new:1'), 'Refused: something_new:1');
});

const JOB = {
    name: 'police', label: 'Police', whitelisted: true, type: 'state', bossGrades: ['chief'],
    grades: [{ grade: 0, name: 'recruit', label: 'Recruit', salary: 100 }, { grade: 1, name: 'officer', label: 'Officer', salary: 200 }, { grade: 2, name: 'chief', label: 'Chief', salary: 300 }],
    membersByGrade: [0, 4, 1], points: []
};

test('grades: moving keeps from, members follow the old number', () => {
    const f = M.gradesForm(JOB);
    assert.equal(M.move(f.grades, 2, 0), true);
    f.grades.splice(2, 0, { from: null, name: ' new ', label: 'New', salary: '50', boss: false });
    const def = M.jobDef('police', f);
    assert.deepEqual(def.grades.map((g) => g.from), [2, 0, undefined, 1]);
    assert.ok(!('from' in def.grades[2]), 'a new grade has no from');
    assert.deepEqual(def.grades[2], { name: 'new', label: 'New', salary: 50 });
    assert.deepEqual(def.bossGrades, ['chief']);
    assert.deepEqual(f.grades.map((g) => M.membersOf(JOB, g)), [1, 0, 0, 4]);
    assert.equal(M.move(f.grades, 0, -1), false);
});

test('grades: an empty salary is refused instead of becoming 0', () => {
    const f = M.gradesForm(JOB);
    f.grades[0].salary = '';
    assert.equal(M.jobDef('police', f).grades[0].salary, -1);
});

test('empty Lua tables arrive as objects', () => {
    assert.deepEqual(M.gradesForm({ label: 'x', grades: {}, bossGrades: {} }).grades, []);
    assert.deepEqual(M.settingsForm({ services: { blips: {} } }).blips, []);
});

test('locations: new, moved, edited', () => {
    const fresh = M.newPoint({ slots: 80, maxWeight: 5000 });
    assert.deepEqual(M.pointInput('police', fresh), {
        point: { job: 'police', kind: 'stash', label: '', radius: 1.5, minGrade: 0, data: { slots: 80, maxWeight: 5000, shared: true, global: false, cooled: false } }, here: true
    });
    fresh.stashName = 'no good';
    assert.equal(M.pointInput('police', fresh).reason, 'bad_stash_name');

    const stored = { id: 3, job: 'police', kind: 'stash', label: 'A', x: 1.23456, y: -2, z: 30, heading: 90, radius: 2, minGrade: 1, data: { slots: 10, maxWeight: 2000, shared: false, stashName: 'police_3' } };
    const edited = M.pointForm(stored, null);
    const sent = M.pointInput('police', edited);
    assert.equal(sent.here, false);
    assert.equal(sent.point.id, 3);
    assert.deepEqual([sent.point.x, sent.point.y, sent.point.z, sent.point.heading], [1.23, -2, 30, 90]);
    assert.equal(sent.point.data.shared, false);
    assert.ok(!('stashName' in sent.point.data), 'the stash name of an existing stash is never sent');
    edited.x = '12,5';
    assert.equal(M.pointInput('police', edited).point.x, 12.5);
    edited.x = '';
    assert.equal(M.pointInput('police', edited).reason, 'bad_coords');
});

test('settings: default removes the own entry, own entry field by field', () => {
    const f = M.settingsForm(JOB);
    assert.equal(f.own, false);
    assert.deepEqual(M.settingsInput(f).data, { type: 'state', services: false });
    f.own = true; f.top = 'yes'; f.menu = 'no'; f.blips.push({ x: '428', y: '-981', title: ' HQ ' });
    assert.deepEqual(M.settingsInput(f).data.services, { show: true, call: true, message: true, place: '', blips: [{ x: 428, y: -981, title: 'HQ' }], top: true, menu: false });
    assert.deepEqual(M.settingsForm({ services: M.settingsInput(f).data.services }).menu, 'no');
    f.logo = 'http://example.com/a.png';
    assert.equal(M.settingsInput(f).reason, 'bad_logo');
    f.logo = ''; f.blips.push({ x: '', y: '1', title: '' });
    assert.equal(M.settingsInput(f).reason, 'bad_blip:2');
});

test('game rules: numbers as numbers, warning when a ban hits no job', () => {
    const r = M.rulesInput({ 'factionBan.maxDays': '30', 'factionBan.defaultDays': '5', 'stash.slots': '50', 'stash.maxWeight': '1000', defaultJob: 'a' });
    assert.equal(r['factionBan.maxDays'], 30);
    assert.equal(r.defaultJob, 'a');
    const rules = { 'factionBan.enabled': true, factionBanTypes: ['state'] };
    assert.equal(M.banHitsNoJob(rules, [{ type: 'legal' }]), true);
    assert.equal(M.banHitsNoJob(rules, [{ type: 'legal' }, { type: 'state' }]), false);
    assert.equal(M.banHitsNoJob({ 'factionBan.enabled': false, factionBanTypes: ['state'] }, [{ type: 'legal' }]), false);
});

test('names and search', () => {
    assert.equal(M.cleanName('Burger Shot-1!'), 'burgershot1');
    assert.equal(M.filterJobs([{ name: 'police', label: 'LSPD' }, { name: 'taxi', label: 'Taxi' }], 'lsp').length, 1);
});
