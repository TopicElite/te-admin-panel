// static/js/discord-preview.js: Discord markdown subset and template filling of the live preview.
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
    const document = { addEventListener() {}, documentElement: { lang: 'en' } };
    const TEI18n = { t: (key) => key, lang: 'en' };
    // Same output as utils.js escapeHtml (which needs a DOM).
    const escapeHtml = (s) => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    window.TEI18n = TEI18n;
    vm.runInContext(fs.readFileSync(path.join(JS, 'discord-preview.js'), 'utf8'),
        vm.createContext({ window, document, TEI18n, escapeHtml }));
    return window.DiscordPreview;
}

const CTX = { user: 'Max', name: 'max', avatar: '', server: 'Srv', memberCount: '7', guildOnly: false, today: 'today', created: 'then' };

test('markdown: headings, subtext and inline styles, everything else escaped', () => {
    const { renderMarkdown } = load();
    assert.equal(renderMarkdown('## Hi **you**\n-# small\n<b>x</b> *y*', CTX),
        '<span class="dc-h2">Hi <strong>you</strong></span><span class="dc-subtext">small</span>&lt;b&gt;x&lt;/b&gt; <em>y</em>');
});

test('markdown: placeholders, code and links are held back and escaped', () => {
    const { renderMarkdown } = load();
    assert.equal(renderMarkdown('Hi {user} on {server}, `<code>` {unknown}', CTX),
        'Hi <span class="dc-mention">@Max</span> on Srv, <code class="dc-code">&lt;code&gt;</code> {unknown}');
    assert.equal(renderMarkdown('[**go**](https://example.com/a?b=1)', CTX),
        '<a class="dc-link" href="https://example.com/a?b=1" target="_blank" rel="noopener noreferrer"><strong>go</strong></a>');
    assert.equal(renderMarkdown('[x](javascript:alert(1))', CTX), '[x](javascript:alert(1))');
});

test('markdown: guild-only previews keep user placeholders as typed', () => {
    const { renderMarkdown } = load();
    assert.equal(renderMarkdown('{user} {member_count}', Object.assign({}, CTX, { guildOnly: true })), '{user} 7');
});

test('markdown: private-use marker characters in the input cannot inject held HTML', () => {
    const { renderMarkdown } = load();
    assert.equal(renderMarkdown('0 `a`', CTX), '0 <code class="dc-code">a</code>');
});

test('fillTemplate replaces values and drops lines with an empty placeholder', () => {
    const { fillTemplate } = load();
    assert.equal(fillTemplate('Hi {player.name}\nReason: {reason}\nend', { 'player.name': 'Max', reason: ' ' }), 'Hi Max\nend');
    assert.equal(fillTemplate('no values {x}', null), 'no values {x}');
    assert.equal(fillTemplate(null, {}), '');
});
