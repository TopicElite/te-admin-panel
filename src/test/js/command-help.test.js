// Every typed command of a te_ resource (TE.command and its wrappers) shows a description and its parameters in the
// chat, in English and German: texts "command.<name>.help" and "command.<name>.param1" … ("name: what is expected"), or
// def.help / def.params in the code. The parameters are held against the handler: a command that reads arguments names
// them all, one that reads none names none. Commands only for a key (TE.keybind) are never typed and need nothing.
// Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');
const LIB = 'te_bridge/imports/lib.lua';
const LANGUAGES = ['en', 'de'];

// Handlers that hand the arguments on: how many the command takes there.
const PASSED_ON = {
    economy: 4,                 // Console(args, rest): action, key, value, comment
    deletehouse: 1, evicthouse: 1,   // askRemoval
    creatorcode_add: 4,         // CreatorCodes.parseAdd
    coinshop_release: 2,        // table.concat(args, ' ', 2): the reason
    mechanic_grip: 4,           // triple(args, 2): x, y, z
    coinshop_give: 2, givecoins: 2, coinshop_remove: 2, removecoins: 2, coinshop_set: 2,   // amountCommand
    te_phone_pin: 1, te_phone_reset: 1,   // console: a second argument is refused, only te_phone_number has one
};
// The wrappers other files call: TE.command itself and a function of the resource's own locale file.
const isWrapperFile = file => file === LIB || file.endsWith('/shared/locale.lua');

const strings = text => [...text.matchAll(/(['"])([\w.-]+)\1/g)].map(m => m[2]);

/**
 * The names behind a variable: a constant of the file, or the parameter of a local function around the call (directly
 * or as the list of a loop), whose call sites in the file name the commands. Empty when nobody can tell.
 */
function namesBehind(lua, index, variable) {
    const constant = lua.match(new RegExp(`^local ${variable}\\s*=\\s*(['"])([\\w.-]+)\\1`, 'm'));
    if (constant) return [constant[2]];
    const before = lua.slice(0, index);
    const loop = [...before.matchAll(new RegExp(`for\\s+_\\s*,\\s*${variable}\\s+in\\s+ipairs\\(\\s*(\\w+)\\s*\\)`, 'g'))].pop();
    const parameter = loop ? loop[1] : variable;
    const wrapper = [...before.matchAll(/^local function (\w+)\(([^)]*)\)/gm)].pop();
    if (!wrapper || wrapper[2].split(',')[0].trim() !== parameter) return [];
    const calls = lua.matchAll(new RegExp(`(?<!function |[.\\w])${wrapper[1]}\\(\\s*(\\{[^}]*\\}|(['"])[\\w-]+\\2)`, 'g'));
    return [...calls].flatMap(m => strings(m[1]));
}

function luaFiles(dir, out = []) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        if (['node_modules', 'locales'].includes(entry.name) || entry.name.startsWith('.')) continue;
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) luaFiles(full, out);
        else if (entry.name.endsWith('.lua')) out.push(full);
    }
    return out;
}

function resources() {
    return fs.readdirSync(ROOT, { withFileTypes: true })
        .filter(e => e.isDirectory() && e.name.startsWith('te_') && fs.existsSync(path.join(ROOT, e.name, 'fxmanifest.lua')))
        .map(e => e.name);
}

const code = text => text.replace(/--\[(=*)\[[\s\S]*?\]\1\]/g, m => m.replace(/[^\n]/g, ' ')).replace(/--[^\n]*/g, '');
const lineOf = (text, index) => text.slice(0, index).split('\n').length;

/** The text of the call from its opening bracket to the matching closing one. */
function callText(lua, open) {
    let depth = 0;
    let quote = null;
    for (let i = open; i < lua.length; i++) {
        const c = lua[i];
        if (quote) {
            if (c === '\\') i++;
            else if (c === quote) quote = null;
        } else if (c === '"' || c === "'") quote = c;
        else if ('({['.includes(c)) depth++;
        else if (')}]'.includes(c) && --depth === 0) return lua.slice(open, i + 1);
    }
    return lua.slice(open);
}

/** Highest argument the handler reads itself: args[2] → 2, "rest" → 1. */
function argumentsRead(call) {
    let count = 0;
    for (const m of call.matchAll(/\bargs\[(\d+)\]/g)) count = Math.max(count, Number(m[1]));
    const handler = call.match(/function\s*\(([^)]*)\)/);
    if (!count && handler && /\brest\b/.test(handler[1])) count = 1;
    return count;
}

/** Commands of one file: { name, where, call }; unknown = the variable nobody could resolve. */
function commandsIn(file, text) {
    if (isWrapperFile(file)) return [];
    const lua = code(text);
    const found = [];
    for (const m of lua.matchAll(/(?<!function )\b(?:TE\.command|Locale\.command|(?<![.\w])Command)(\()\s*(?:(['"])([\w.-]+)\2|([\w.]+))/g)) {
        const call = callText(lua, m.index + m[0].indexOf('('));
        const where = `${file}:${lineOf(lua, m.index)}`;
        const names = m[3] ? [m[3]] : namesBehind(lua, m.index, m[4]);
        for (const name of names) found.push({ name, where, call });
        if (!names.length) found.push({ unknown: m[4], where, call });
    }
    return found;
}

/** Texts of a resource in one language: locales/<lang>.json, locales/<lang>.lua or the tables of shared/locale.lua. */
function textsOf(resource, lang) {
    const dir = path.join(ROOT, resource);
    const texts = new Map();
    const json = path.join(dir, 'locales', `${lang}.json`);
    if (fs.existsSync(json)) {
        const data = JSON.parse(fs.readFileSync(json, 'utf8'));
        for (const [key, value] of Object.entries(data)) texts.set(key, value);
        // te_bridge nests its texts
        if (data.command && typeof data.command === 'object') {
            for (const [key, value] of Object.entries(data.command)) texts.set(`command.${key}`, value);
        }
    }
    const read = lua => {
        for (const m of lua.matchAll(/\['(command\.[\w.]+)'\]\s*=\s*'((?:\\.|[^'\\])*)'/g)) texts.set(m[1], m[2]);
    };
    const own = path.join(dir, 'locales', `${lang}.lua`);
    if (fs.existsSync(own)) read(fs.readFileSync(own, 'utf8'));
    const shared = path.join(dir, 'shared/locale.lua');
    if (fs.existsSync(shared) && !fs.existsSync(path.join(dir, 'locales'))) {
        const lua = fs.readFileSync(shared, 'utf8');
        const start = lua.search(new RegExp(`^    ${lang} = \\{`, 'm'));
        if (start >= 0) read(lua.slice(start, lua.indexOf('\n    },', start)));
    }
    return texts;
}

function problemsOf(command, texts) {
    const { name, where, call } = command;
    // the def comes before the handler; a "help =" inside the handler is something else
    const def = call.split(/\bfunction\s*\(/)[0];
    const ownHelp = /\bhelp\s*=/.test(def);
    const ownParams = /\bparams\s*=/.test(def);
    // a name the operator chooses, or a wrapper for other files: no text can know it, the code has to bring both
    if (!name) return ownHelp && ownParams ? [] : [`${where}: nobody can tell the command behind ${command.unknown}, so def.help and def.params are needed`];
    const read = name in PASSED_ON ? PASSED_ON[name] : argumentsRead(call);
    const out = [];
    for (const lang of LANGUAGES) {
        const get = key => texts[lang].get(`command.${name}.${key}`);
        if (!ownHelp && !(get('help') || '').trim()) out.push(`${where} ${name}: no command.${name}.help in ${lang}`);
        if (ownParams) continue;
        let count = 0;
        while (get(`param${count + 1}`) !== undefined) {
            count++;
            if (!/^[^:]+: \S/.test(get(`param${count}`))) out.push(`${where} ${name}: ${lang} param${count} is not "name: what is expected"`);
        }
        if (count !== read) out.push(`${where} ${name}: the handler reads ${read} argument(s), ${lang} describes ${count}`);
    }
    return out;
}

test('every typed command has a description and its parameters in English and German', () => {
    const problems = [];
    let checked = 0;
    for (const resource of resources()) {
        const texts = Object.fromEntries(LANGUAGES.map(lang => [lang, textsOf(resource, lang)]));
        for (const full of luaFiles(path.join(ROOT, resource))) {
            const file = path.relative(ROOT, full).split(path.sep).join('/');
            for (const command of commandsIn(file, fs.readFileSync(full, 'utf8'))) {
                checked++;
                problems.push(...problemsOf(command, texts));
            }
        }
    }
    assert.deepEqual(problems, []);
    // the export of the panel holds only four of the resources
    assert.ok(checked >= 8, `only ${checked} commands found`);
});

test('no text describes a command that does not exist', () => {
    const orphans = [];
    for (const resource of resources()) {
        const names = new Set();
        for (const full of luaFiles(path.join(ROOT, resource))) {
            const file = path.relative(ROOT, full).split(path.sep).join('/');
            for (const c of commandsIn(file, fs.readFileSync(full, 'utf8'))) names.add(c.name);
        }
        for (const lang of LANGUAGES) {
            for (const key of textsOf(resource, lang).keys()) {
                const m = key.match(/^command\.(.+)\.(?:help|param\d+)$/);
                if (m && !names.has(m[1])) orphans.push(`${resource} ${lang} ${key}`);
            }
        }
    }
    assert.deepEqual(orphans, []);
});

test('the guard finds missing help, missing and invented parameters, and unknown names', () => {
    const texts = { en: new Map([['command.b.help', 'x'], ['command.c.help', 'x'], ['command.c.param1', 'id: player id']]), de: new Map() };
    texts.de = texts.en;
    const problems = lua => commandsIn('te_x/server/a.lua', lua).flatMap(c => problemsOf(c, texts));
    assert.equal(problems("TE.command('a', function(src) end)").length, 2);
    assert.equal(problems("TE.command('b', function(src, args) go(args[1]) end)").length, 2);
    assert.equal(problems("TE.command('c', function(src) end)").length, 2);
    assert.equal(problems("TE.command('b', function(src, _, _, rest) go(rest) end)").length, 2);
    assert.deepEqual(problems("TE.command('c', { restricted = true }, function(src, args) go(args[1]) end)"), []);
    assert.match(problems('TE.command(NAME, function() end)')[0], /behind NAME/);
    assert.deepEqual(commandsIn('te_x/a.lua', "local X = 'one'\nTE.command(X, f)\nlocal function add(name)\n TE.command(name, f)\nend\nadd('two')")
        .map(c => c.name), ['one', 'two']);
    assert.deepEqual(problems("TE.keybind('k', { press = function() end })"), []);
});
