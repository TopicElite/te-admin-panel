// static/js/livemap.js: world <-> map percent, letterboxed image area, player list order.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const JS = path.join(__dirname, '../../main/resources/static/js');

function load() {
    const window = {};
    // Only the geometry part is used; the page part runs against inert stand-ins.
    const document = {
        getElementById() { return null; },
        querySelectorAll() { return []; },
        addEventListener() {},
    };
    window.addEventListener = () => {};
    const context = vm.createContext({
        window, document,
        fetch: () => ({ then() { return this; }, catch() { return this; } }),
        EventSource: function () { this.addEventListener = () => {}; this.close = () => {}; },
    });
    vm.runInContext(fs.readFileSync(path.join(JS, 'livemap.js'), 'utf8'), context);
    return window.TELivemapGeometry;
}

test('world corners map to the map corners and back', () => {
    const { worldToPercent, percentToWorld } = load();
    assert.deepEqual({ ...worldToPercent(-4140.5, 8400.4) }, { px: 0, py: 0 });
    const { px, py } = worldToPercent(4896.2, -5135.1);
    assert.equal(Math.round(px), 100);
    assert.equal(Math.round(py), 100);
    const back = percentToWorld(...Object.values(worldToPercent(123.4, -567.8)));
    assert.ok(Math.abs(back.worldX - 123.4) < 1e-9);
    assert.ok(Math.abs(back.worldY + 567.8) < 1e-9);
});

test('containRect letterboxes a wide box and pillarboxes a tall one', () => {
    const { containRect } = load();
    assert.deepEqual({ ...containRect(200, 100, 100, 100) }, { width: 100, height: 100, offsetX: 50, offsetY: 0 });
    assert.deepEqual({ ...containRect(100, 200, 100, 100) }, { width: 100, height: 100, offsetX: 0, offsetY: 50 });
    assert.deepEqual({ ...containRect(80, 60, 0, 0) }, { width: 80, height: 60, offsetX: 0, offsetY: 0 });
});

test('comparePlayers sorts by name, playtime and ping in both directions', () => {
    const { comparePlayers } = load();
    const players = [
        { playerName: 'bob', livePlayTimeMinutes: 30, ping: 50 },
        { playerName: 'Alice', livePlayTimeMinutes: 90 },
        { playerName: null, livePlayTimeMinutes: 0, ping: 10 },
    ];
    const names = (list) => list.map(p => p.playerName);
    assert.deepEqual(names([...players].sort(comparePlayers('name', 'asc'))), [null, 'Alice', 'bob']);
    assert.deepEqual(names([...players].sort(comparePlayers('playtime', 'desc'))), ['Alice', 'bob', null]);
    assert.deepEqual(names([...players].sort(comparePlayers('ping', 'asc'))), ['Alice', null, 'bob']);
});
