// Every ui_page of a te_* resource lies over the whole game for as long as the resource runs, even while it shows
// nothing. An opaque background on html, body or :root therefore turns the world black. This reads the page and every
// local stylesheet it links (the TE UI copy included) and fails on a rule for the page root with a visible background.
// Rules scoped to the browser preview (is-browser, is-preview) or to standalone pages (te-page) are allowed.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');

function uiPages() {
    const pages = [];
    for (const dir of fs.readdirSync(ROOT)) {
        if (!dir.startsWith('te_')) continue;
        const manifest = path.join(ROOT, dir, 'fxmanifest.lua');
        if (!fs.existsSync(manifest)) continue;
        const src = fs.readFileSync(manifest, 'utf8').replace(/--.*$/gm, '');
        const m = src.match(/^\s*ui_page\s*\(?\s*['"]([^'"]+)['"]/m);
        if (m) pages.push({ resource: dir, file: path.join(ROOT, dir, m[1]) });
    }
    return pages;
}

// Root selector: html, body or :root, optionally with classes, ids or attributes, nothing below it.
const ROOT_SELECTOR = /^(html|body|:root)([.#[:][^\s>+~]*)?$/;
const ALLOWED_SCOPE = /is-browser|is-preview|te-page/;

function isTransparent(value) {
    const v = value.trim().toLowerCase().replace(/\s*!important$/, '');
    if (/^(transparent|none|inherit|initial|unset|revert)$/.test(v)) return true;
    // rgba(r,g,b,0) / rgb(r g b / 0) / #rrggbb00
    if (/^rgba?\([^)]*[,/]\s*0(\.0+)?\s*\)$/.test(v)) return true;
    if (/^#[0-9a-f]{6}00$|^#[0-9a-f]{3}0$/.test(v)) return true;
    return false;
}

// [{ selector, value }] of opaque backgrounds on the page root in one stylesheet text.
function opaqueRootBackgrounds(css) {
    const found = [];
    const text = css.replace(/\/\*[\s\S]*?\*\//g, '');
    const rule = /([^{}@]+)\{([^{}]*)\}/g;
    let m;
    while ((m = rule.exec(text))) {
        const selectors = m[1].split(',').map((s) => s.trim()).filter(Boolean);
        const roots = selectors.filter((s) => ROOT_SELECTOR.test(s) && !ALLOWED_SCOPE.test(s));
        if (!roots.length) continue;
        for (const decl of m[2].split(';')) {
            const d = decl.match(/^\s*(background(?:-color)?)\s*:\s*(.+)$/i);
            if (!d) continue;
            // a gradient or image is visible too; only the colour part decides for plain colours
            const value = d[2].trim();
            if (!isTransparent(value)) found.push({ selector: roots.join(', '), value });
        }
    }
    return found;
}

function stylesheets(htmlFile) {
    const html = fs.readFileSync(htmlFile, 'utf8');
    const sheets = [];
    const inline = /<style[^>]*>([\s\S]*?)<\/style>/gi;
    let m;
    while ((m = inline.exec(html))) sheets.push({ name: path.basename(htmlFile) + ' <style>', css: m[1] });
    const link = /<link\b[^>]*rel=["']?stylesheet["']?[^>]*>/gi;
    while ((m = link.exec(html))) {
        const href = (m[0].match(/href=["']([^"']+)["']/) || [])[1];
        if (!href || /^(https?:)?\/\//.test(href) || href.startsWith('nui://')) continue;
        const clean = href.split(/[?#]/)[0];
        const file = clean.startsWith('/')
            ? path.join(path.dirname(htmlFile), clean)
            : path.resolve(path.dirname(htmlFile), clean);
        if (fs.existsSync(file)) sheets.push({ name: path.relative(ROOT, file), css: fs.readFileSync(file, 'utf8') });
    }
    return sheets;
}

test('the shared TE UI leaves body.te transparent', () => {
    const css = fs.readFileSync(path.join(ROOT, 'te_bridge/ui/te-ui.css'), 'utf8');
    assert.deepEqual(opaqueRootBackgrounds(css), []);
});

test('the checker sees an opaque root and lets scoped rules pass', () => {
    assert.equal(opaqueRootBackgrounds('body.te{ background:var(--te-bg); }').length, 1);
    assert.equal(opaqueRootBackgrounds('html, body { margin:0; background:#09090b }').length, 1);
    assert.equal(opaqueRootBackgrounds(':root{background-color:rgb(9 10 11)}').length, 1);
    assert.equal(opaqueRootBackgrounds('html,body.te,#root{background:transparent}').length, 0);
    assert.equal(opaqueRootBackgrounds('html.is-browser body.te{background:var(--te-scene)}').length, 0);
    assert.equal(opaqueRootBackgrounds('body.te.te-page{background:var(--te-bg)}').length, 0);
    assert.equal(opaqueRootBackgrounds('body .card{background:#000}').length, 0);
    assert.equal(opaqueRootBackgrounds('body{background:rgba(0,0,0,0)}').length, 0);
});

for (const page of uiPages()) {
    test(`${page.resource}: ui_page has no opaque background on html/body`, () => {
        if (!fs.existsSync(page.file)) return; // fxmanifest-files.test.js reports a missing page
        const hits = [];
        for (const sheet of stylesheets(page.file)) {
            for (const hit of opaqueRootBackgrounds(sheet.css)) hits.push(`${sheet.name}: ${hit.selector} { background: ${hit.value} }`);
        }
        assert.deepEqual(hits, [], 'a NUI page lies over the game; keep html/body transparent');
    });
}
