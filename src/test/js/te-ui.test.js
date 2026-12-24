// te_bridge/ui/te-ui.js: theme validation, accent tones, logo resolution, number format. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');

const TEUI = require(path.join(__dirname, '../../../te_bridge/ui/te-ui.js'));

const HEX = /^#[0-9a-f]{6}$/;
const FIELDS = ['accent', 'font', 'corners', 'motion', 'glow', 'surface', 'logo', 'scale', 'currency', 'numberLocale'];

// normalize() warns once per invalid value; keep the test output clean.
function quiet(fn) {
    const warn = console.warn;
    const seen = [];
    console.warn = (...args) => seen.push(args.join(' '));
    try { return { result: fn(), seen }; } finally { console.warn = warn; }
}

test('loads in Node without a DOM and exposes the API', () => {
    for (const k of ['theme', 'normalize', 'accentShades', 'contrast', 'resolveLogo', 'esc', 'listen', 'current']) {
        assert.equal(typeof TEUI[k], 'function', k);
    }
    for (const k of ['money', 'number', 'date']) assert.equal(typeof TEUI.fmt[k], 'function', k);
    for (const k of ['mount', 'unmount', 'refresh']) assert.equal(typeof TEUI.mesh[k], 'function', k);
    assert.ok(Object.isFrozen(TEUI.defaults));
});

test('defaults match the theme contract', () => {
    assert.deepEqual({ ...TEUI.defaults }, {
        accent: '#9fb0c6', font: 'fira', corners: 'sharp', motion: 'normal', glow: 'off',
        surface: 'opaque', logo: '', scale: 1, currency: 'USD', numberLocale: '',
    });
});

test('normalize fills every field and keeps valid values', () => {
    const t = TEUI.normalize({
        accent: '#56B530', font: 'dm-sans', corners: 'rounded', motion: 'off', glow: 'on',
        surface: 'translucent', logo: 'logo.png', scale: 1.25, currency: 'EUR', numberLocale: 'de-DE',
    });
    assert.deepEqual(Object.keys(t).sort(), [...FIELDS].sort());
    assert.equal(t.accent, '#56b530');
    assert.equal(t.font, 'dm-sans');
    assert.equal(t.corners, 'rounded');
    assert.equal(t.motion, 'off');
    assert.equal(t.glow, 'on');
    assert.equal(t.surface, 'translucent');
    assert.equal(t.logo, 'logo.png');
    assert.equal(t.scale, 1.25);
    assert.equal(t.currency, 'EUR');
    assert.equal(t.numberLocale, 'de-DE');
});

test('normalize replaces invalid values by their default, field by field', () => {
    const { result: t, seen } = quiet(() => TEUI.normalize({
        accent: 'green', font: 'comic', corners: 'round', motion: 'full', glow: true,
        surface: 'glass', logo: 'javascript:alert(1)', scale: 3, currency: 'eur', numberLocale: 'de_DE',
        unknown: 'x',
    }));
    assert.deepEqual(t, { ...TEUI.defaults });
    assert.equal(seen.length, 10, 'one warning per invalid field');
});

test('normalize handles missing input and partial themes', () => {
    assert.deepEqual(TEUI.normalize(undefined), { ...TEUI.defaults });
    assert.deepEqual(TEUI.normalize(null), { ...TEUI.defaults });
    assert.deepEqual(TEUI.normalize('x'), { ...TEUI.defaults });
    const t = TEUI.normalize({ corners: 'rounded' });
    assert.equal(t.corners, 'rounded');
    assert.equal(t.accent, '#9fb0c6');
});

test('scale bounds and number strings', () => {
    const q = v => quiet(() => TEUI.normalize({ scale: v })).result.scale;
    assert.equal(q(0.75), 0.75);
    assert.equal(q(1.5), 1.5);
    assert.equal(q('1.1'), 1.1);
    assert.equal(q(0.74), 1);
    assert.equal(q(1.51), 1);
    assert.equal(q(NaN), 1);
    assert.equal(q(''), 1);
});

test('numberLocale accepts "" and BCP 47 tags only', () => {
    const q = v => quiet(() => TEUI.normalize({ numberLocale: v })).result.numberLocale;
    assert.equal(q(''), '');
    assert.equal(q('en'), 'en');
    assert.equal(q('fil-PH'), 'fil-PH');
    assert.equal(q('en-us'), '');
    assert.equal(q('de-DE-x'), '');
});

test('accentShades returns all tones as valid colours', () => {
    for (const hex of ['#9fb0c6', '#56b530', '#000080', '#ffff00', '#ff2d2d', '#ffffff', '#0c0d0c']) {
        const a = TEUI.accentShades(hex);
        assert.equal(a.base, hex);
        for (const k of ['hi', 'lo', 'ink', 'solid', 'text']) assert.match(a[k], HEX, hex + ' ' + k);
        assert.match(a.wash, /^rgba\(\d+,\d+,\d+,\.13\)$/);
        assert.match(a.edge, /^rgba\(\d+,\d+,\d+,\.42\)$/);
        assert.match(a.rgb, /^\d+,\d+,\d+$/);
    }
});

test('accent contrast: ink on base, white on solid, text on the panel', () => {
    for (const hex of ['#9fb0c6', '#56b530', '#000080', '#ffff00', '#ff2d2d', '#3cc00c', '#f5a623', '#7f7f7f']) {
        const a = TEUI.accentShades(hex);
        assert.ok(TEUI.contrast(a.ink, a.base) >= 4.5, hex + ' ink ' + TEUI.contrast(a.ink, a.base));
        assert.ok(TEUI.contrast('#ffffff', a.solid) >= 5, hex + ' solid ' + TEUI.contrast('#ffffff', a.solid));
        assert.ok(TEUI.contrast(a.text, '#131412') >= 4.5, hex + ' text ' + TEUI.contrast(a.text, '#131412'));
    }
});

test('accentShades: default slate matches the static token values', () => {
    const a = TEUI.accentShades('#9fb0c6');
    assert.deepEqual(a, {
        base: '#9fb0c6', hi: '#b0bed0', lo: '#7f8d9e', ink: '#0c0d0c',
        wash: 'rgba(159,176,198,.13)', edge: 'rgba(159,176,198,.42)',
        solid: '#636d7b', text: '#c8d1db', rgb: '159,176,198',
    });
    assert.equal(TEUI.accentShades('nope').base, '#9fb0c6');
    assert.equal(TEUI.accentShades('#ABCDEF').base, '#abcdef');
});

test('resolveLogo', () => {
    assert.equal(TEUI.resolveLogo(''), '');
    assert.equal(TEUI.resolveLogo('https://cdn.example.org/logo.png'), 'https://cdn.example.org/logo.png');
    assert.equal(TEUI.resolveLogo('logo.png'), 'nui://te_bridge/ui/logo/logo.png');
    assert.equal(TEUI.resolveLogo('my-server_logo.v2.webp'), 'nui://te_bridge/ui/logo/my-server_logo.v2.webp');
    assert.equal(TEUI.resolveLogo('nui://te_bridge/ui/logo/logo.svg'), 'nui://te_bridge/ui/logo/logo.svg');
    for (const bad of ['http://example.org/a.png', 'javascript:alert(1)', '../secret.png', 'logo.gif', '.hidden.png',
        'https://example.org/a.png")', 'a b.png', 'nui://other/ui/logo/x.png', 'data:image/png;base64,AAAA', null, 42]) {
        assert.equal(TEUI.resolveLogo(bad), '', String(bad));
    }
});

test('theme() validates, remembers and returns the theme without a DOM', () => {
    const { result: t } = quiet(() => TEUI.theme({ accent: '#56b530', currency: 'EUR', numberLocale: 'de-DE', glow: 'maybe' }));
    assert.equal(t.accent, '#56b530');
    assert.equal(t.glow, 'off');
    assert.deepEqual(TEUI.current(), t);
    TEUI.theme({});
    assert.deepEqual(TEUI.current(), { ...TEUI.defaults });
});

test('fmt.money and fmt.number follow currency and number locale of the theme', () => {
    TEUI.theme({ currency: 'EUR', numberLocale: 'de-DE' });
    const nbsp = s => s.replace(/[  ]/g, ' ');
    assert.equal(nbsp(TEUI.fmt.money(1234.5)), '1.234,50 €');
    assert.equal(TEUI.fmt.number(12500), '12.500');
    assert.equal(TEUI.fmt.number(3.14159, { decimals: 2 }), '3,14');

    TEUI.theme({ currency: 'USD', numberLocale: 'en-US' });
    assert.equal(TEUI.fmt.money(1234.5), '$1,234.50');
    assert.equal(TEUI.fmt.money(1234.5, { decimals: 0 }), '$1,235');
    assert.equal(TEUI.fmt.money(-940), '-$940.00');
    assert.equal(TEUI.fmt.number(12500), '12,500');
    assert.equal(TEUI.fmt.money(10, { currency: 'JPY' }), '¥10');

    // "" follows the page language; without a DOM that is en-US
    TEUI.theme({ numberLocale: '' });
    assert.equal(TEUI.fmt.number(12500), '12,500');
    assert.equal(TEUI.fmt.number(1, { locale: 'de-DE', decimals: 1 }), '1,0');

    assert.equal(TEUI.fmt.money('abc'), '');
    assert.equal(TEUI.fmt.number(Infinity), '');
    TEUI.theme({});
});

test('fmt.date', () => {
    TEUI.theme({ numberLocale: 'de-DE' });
    assert.equal(TEUI.fmt.date(new Date(Date.UTC(2026, 11, 17, 12)), { timeZone: 'UTC', year: 'numeric', month: '2-digit', day: '2-digit' }), '17.12.2026');
    assert.equal(TEUI.fmt.date('not a date'), '');
    TEUI.theme({ numberLocale: 'en-US' });
    const evening = new Date(Date.UTC(2026, 11, 17, 17, 39));
    assert.equal(TEUI.fmt.date(evening, { timeZone: 'UTC', hour: '2-digit', minute: '2-digit' }), '17:39');
    assert.match(TEUI.fmt.date(evening, { timeZone: 'UTC', hour: 'numeric', minute: '2-digit', hour12: true }), /^5:39\sPM$/);
    assert.equal(TEUI.fmt.date(new Date(Date.UTC(2026, 11, 17)), { timeZone: 'UTC', hour: '2-digit', minute: '2-digit' }), '00:00');
    TEUI.theme({});
});

test('esc() returns an unsubscribe function even without a window', () => {
    const off = TEUI.esc(() => {});
    assert.equal(typeof off, 'function');
    off();
    assert.equal(typeof TEUI.esc('not a function'), 'function');
    assert.equal(typeof TEUI.listen(), 'function');
});
