// scripts/ci/check-comment-language.mjs: code comments must be English; strings and language files are free.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const { pathToFileURL } = require('node:url');

const SCRIPT = path.join(__dirname, '../../../scripts/ci/check-comment-language.mjs');
const load = () => import(pathToFileURL(SCRIPT).href);

async function lines(file, source) {
    const { checkSource } = await load();
    return checkSource(file, source).map(f => f.line);
}

test('a German // comment is found', async () => {
    assert.deepEqual(await lines('a.js', 'const a = 1;\n// Lädt die Liste neu\nf();\n'), [2]);
    assert.deepEqual(await lines('a.kt', 'val a = 1 // wird nur beim Start gelesen\n'), [1]);
});

test('German function words: two are needed, one English "die" is fine', async () => {
    assert.deepEqual(await lines('a.js', '// Processes die after the timeout and the cache is cleared\n'), []);
    assert.deepEqual(await lines('a.js', '// MIT licensed, see LICENSE\n'), []);
    assert.deepEqual(await lines('a.js', '// Rueckfall, wenn der Server nicht antwortet\n'), [1]);
});

test('consecutive line comments count as one comment', async () => {
    assert.deepEqual(await lines('a.js', '// Rueckfall wenn\n// der Server schweigt\nx();\n'), [1]);
});

test('umlauts and German words in strings are fine', async () => {
    assert.deepEqual(await lines('a.js', "say('Der Link muss mit https:// beginnen'); // shows the hint\n"), []);
    assert.deepEqual(await lines('a.kt', 'val t = "Fahrzeug löschen // nicht"\nval u = """\n  // über die Grenze\n"""\n'), []);
    assert.deepEqual(await lines('a.lua', "local t = 'Prüfung -- läuft' -- checks the value\n"), []);
});

test('a JS regex literal with // is no comment', async () => {
    assert.deepEqual(await lines('a.js', "if (!/^https?:\\/\\//i.test(u)) { say('Der Link ist nicht gültig'); }\n"), []);
});

test('quoted German UI text in a comment is a finding, code in backticks is fine', async () => {
    assert.deepEqual(await lines('a.js', '// The button reads „Löschen“\n'), [1]);
    assert.deepEqual(await lines('a.kt', '// Shown as "Fahrzeug löschen" in the list\n'), [1]);
    assert.deepEqual(await lines('a.js', "// Matches 'nicht über die Grenze' in the log\n"), [1]);
    assert.deepEqual(await lines('a.yml', 'x: 1 # Text saved twice: `Ã¼` instead of `ü`\n'), []);
    assert.deepEqual(await lines('a.js', '// The button shows `vehicle.delete` (`Löschen` in German)\n'), []);
});

test('Lua -- and --[[ ]] comments', async () => {
    assert.deepEqual(await lines('a.lua', 'local x = 1 -- Prüft den Wert\n'), [1]);
    assert.deepEqual(await lines('a.lua', 'local x = 1\n--[[\n  Sonst wird der Wert nicht gesetzt\n]]\n'), [3]);
    assert.deepEqual(await lines('a.lua', 'local s = [[ -- über ]]\n'), []);
});

test('HTML <!-- --> and Thymeleaf comments, script blocks inside HTML', async () => {
    assert.deepEqual(await lines('a.html', '<div>\n<!-- Kopfzeile der Seite -->\n<p>Über uns</p>\n</div>\n'), []);
    assert.deepEqual(await lines('a.html', '<div>\n<!--/* Überschrift */-->\n</div>\n'), [2]);
    assert.deepEqual(await lines('a.html', '<p>Text</p>\n<script>\nlet a;\n// Lädt neu\n</script>\n'), [4]);
});

test('KDoc and block comments', async () => {
    assert.deepEqual(await lines('a.kt', '/**\n * Returns the list.\n * Gibt die Liste zurück.\n */\nfun f() = 1\n'), [3]);
    assert.deepEqual(await lines('a.kt', '/* outer /* nested */ still English */\nval a = "ä"\n'), []);
});

test('# comments: shell, YAML, properties; $# is no comment', async () => {
    assert.deepEqual(await lines('a.sh', 'echo "$#" # Anzahl der Argumente prüfen\n'), [1]);
    assert.deepEqual(await lines('a.sh', 'n=${#list[@]}\n'), []);
    assert.deepEqual(await lines('a.properties', '# Schlüssel für die Anzeige\nkey=Wert über alles\n'), [1]);
});

test('language files are skipped entirely', async () => {
    const { isLanguageFile } = await load();
    for (const f of ['src/main/resources/messages_de.properties', 'src/main/resources/i18n/cheaterstats_de.properties',
        'te_staff/locales/de.lua', 'te_example/html/js/i18n/de.js', 'docs/install.de.md']) {
        assert.equal(isLanguageFile(f), true, f);
    }
    assert.equal(isLanguageFile('src/main/resources/messages.properties'), false);
});

test('the script reports file:line and exits 1, the allowlist and report-only mode let it pass', () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'comment-lang-'));
    try {
        fs.mkdirSync(path.join(dir, 'scripts/ci'), { recursive: true });
        fs.mkdirSync(path.join(dir, 'locales'));
        fs.mkdirSync(path.join(dir, 'fixtures'));
        fs.writeFileSync(path.join(dir, 'a.js'), 'f(); // Prüft den Wert\n');
        fs.writeFileSync(path.join(dir, 'locales/de.lua'), '-- Übersetzungen\nreturn {}\n');
        fs.writeFileSync(path.join(dir, 'fixtures/data.sql'), '-- Testdaten über Fahrzeuge\n');
        const run = (env = {}) => spawnSync(process.execPath, [SCRIPT, 'a.js', 'locales/de.lua', 'fixtures/data.sql'],
            { cwd: dir, encoding: 'utf8', env: { ...process.env, CHECK_COMMENTS_REPORT_ONLY: '', ...env } });

        let r = run();
        assert.equal(r.status, 1, r.stderr);
        assert.match(r.stdout, /^a\.js:1: umlaut/m);
        assert.match(r.stdout, /^fixtures\/data\.sql:1:/m);
        assert.doesNotMatch(r.stdout, /locales/);

        fs.writeFileSync(path.join(dir, 'scripts/ci/check-comment-language.allow'), '# German test data\nfixtures/**\n');
        r = run();
        assert.doesNotMatch(r.stdout, /fixtures/);

        r = run({ CHECK_COMMENTS_REPORT_ONLY: '1' });
        assert.equal(r.status, 0);
        assert.match(r.stdout, /^a\.js:1:/m);
    } finally {
        fs.rmSync(dir, { recursive: true, force: true });
    }
});

async function historyLines(file, source) {
    const { historySource } = await load();
    return historySource(file, source).map(f => `${f.line} ${f.reason}`);
}

test('history in a comment is found: dates, versions, telltale words', async () => {
    assert.deepEqual(await historyLines('a.js', '// Until 15.12. this ran twice\nf();\n'), ['1 history (date)']);
    assert.deepEqual(await historyLines('a.kt', '/** Since 2026-12-08 the list is sorted. */\n'), ['1 history (date)']);
    assert.deepEqual(await historyLines('a.lua', '-- fixed in 1.81.2\n'), ['1 history (version number)']);
    assert.deepEqual(await historyLines('a.lua', '-- the order\n-- previously came from the client\n'), ['2 history ("previously")']);
    assert.deepEqual(await historyLines('a.css', '/* This used to scroll. */\n'), ['1 history ("used to")']);
    assert.deepEqual(await historyLines('a.js', '// we fixed the incident from run #4\n'), ['1 history ("we fixed")']);
});

test('history check: decimals, quoted examples, code, URLs and passive "used to" stay quiet', async () => {
    assert.deepEqual(await historyLines('a.lua', '-- scale 1.5 to 1.9. GTA knows 0.0 to 1.0.\n'), []);
    assert.deepEqual(await historyLines('a.lua', "-- shown as '20.09.2026 14:37'\n"), []);
    assert.deepEqual(await historyLines('a.js', '// see `v1.2.3` and https://example.org/2026-12-01/x\n'), []);
    assert.deepEqual(await historyLines('a.kt', '/**\n * so a log line cannot be\n * used to look a player up.\n */\n'), []);
    assert.deepEqual(await historyLines('a.js', "const s = '15.12.2026'; // the date string\n"), []);
});

test('history findings are warnings: stderr, exit code unchanged', () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'comment-history-'));
    try {
        fs.writeFileSync(path.join(dir, 'a.js'), 'f(); // previously in the controller\n');
        const run = (env = {}) => spawnSync(process.execPath, [SCRIPT, 'a.js'],
            { cwd: dir, encoding: 'utf8', env: { ...process.env, CHECK_COMMENTS_REPORT_ONLY: '', ...env } });
        let r = run();
        assert.equal(r.status, 0, r.stderr);
        assert.equal(r.stdout, '');
        assert.match(r.stderr, /^warning: a\.js:1: history \("previously"\)/m);
        r = run({ CHECK_COMMENTS_NO_HISTORY: '1' });
        assert.doesNotMatch(r.stderr, /warning/);
    } finally {
        fs.rmSync(dir, { recursive: true, force: true });
    }
});
