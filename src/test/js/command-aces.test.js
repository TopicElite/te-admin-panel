// Commands and the ACEs that guard them in the te_ resources. FXServer grants command.<name> to every player for every
// command registered without restriction, so an ACE command.<x> protects nothing while <x> is such a command on the
// server. Commands go through TE.command (te_bridge/imports/lib.lua), which registers the English name of a restricted
// command restricted; RegisterCommand anywhere else would skip that. Run: node --test src/test/js/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.join(__dirname, '../../..');
const LIB = 'te_bridge/imports/lib.lua';

// The operator names the command of each team chat (Config.TeamChats[].command); its handler checks the right.
const DYNAMIC_NAMES = new Set(['te_staff/server/features/teamchat.lua']);
// Raw ACE natives: lib.lua answers for everyone (TE.aceAllowed, TE.allowedCommands). Nothing else.
const RAW_ACE = new Set([LIB]);
// Unrestricted server commands named like an admin command whose check lives elsewhere: teadmin only opens the hub,
// which asks every tool.
const ADMIN_OPEN = new Set(['teadmin']);

function luaFiles(dir, out = []) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        if (entry.name === 'node_modules' || entry.name.startsWith('.')) continue;
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) luaFiles(full, out);
        else if (entry.name.endsWith('.lua')) out.push(full);
    }
    return out;
}

function resourceFiles() {
    const files = [];
    for (const entry of fs.readdirSync(ROOT, { withFileTypes: true })) {
        if (entry.isDirectory() && entry.name.startsWith('te_')) luaFiles(path.join(ROOT, entry.name), files);
    }
    return files.map(f => ({ file: path.relative(ROOT, f).split(path.sep).join('/'), text: fs.readFileSync(f, 'utf8') }));
}

/** Lua without comments, line numbers kept. */
function code(text) {
    return text.replace(/--\[(=*)\[[\s\S]*?\]\1\]/g, m => m.replace(/[^\n]/g, ' '))
        .replace(/--[^\n]*/g, '');
}

/** Client files never register a server command; shared files run on the server as well. */
function onServer(file) {
    return !/\/client\//.test(file) && !/\/(web|html|ui)\//.test(file);
}

const lineOf = (text, index) => text.slice(0, index).split('\n').length;

const CALL = /\b(?:TE\.command|Locale\.command|Command)\(\s*(['"])([\w.-]+)\1\s*(,\s*(\{[\s\S]*?\})?)?/g;

/** Strings of a Lua table body: `aliases = { 'a', "b" }` → ['a', 'b']. */
function listIn(def, field) {
    const m = def.match(new RegExp(`\\b${field}\\s*=\\s*\\{([^}]*)\\}`));
    return m ? [...m[1].matchAll(/(['"])([\w.-]+)\1/g)].map(x => x[2].toLowerCase()) : [];
}

/**
 * Server commands with a literal name: { name, restricted, where, spellings }. restricted counts for any value but
 * false/nil, like TE.command. spellings = the further names registered without restriction (aliases, a literal
 * localized name).
 */
function commands(files) {
    const found = [];
    for (const { file, text } of files) {
        if (!onServer(file)) continue;
        const lua = code(text);
        for (const m of lua.matchAll(CALL)) {
            const def = m[4] || '';
            const restriction = def.match(/\brestricted\s*=\s*([^,\n}]+)/);
            const localized = def.match(/\blocalized\s*=\s*(['"])([\w.-]+)\1/);
            found.push({
                name: m[2].toLowerCase(),
                restricted: !!restriction && !/^\s*(false|nil)\s*$/.test(restriction[1]),
                spellings: [...listIn(def, 'aliases'), ...(localized ? [localized[2].toLowerCase()] : [])],
                where: `${file}:${lineOf(lua, m.index)}`,
                after: lua.slice(m.index, m.index + 700),
            });
        }
    }
    return found;
}

/** Names of the languages: "command.<x>": "<spelling>" in the locales of every resource, flat or nested. */
function localeSpellings() {
    const found = new Map();
    for (const entry of fs.readdirSync(ROOT, { withFileTypes: true })) {
        const dir = path.join(ROOT, entry.name, 'locales');
        if (!entry.isDirectory() || !entry.name.startsWith('te_') || !fs.existsSync(dir)) continue;
        for (const f of fs.readdirSync(dir).filter(n => n.endsWith('.json'))) {
            const data = JSON.parse(fs.readFileSync(path.join(dir, f), 'utf8'));
            // the English spelling of a restricted command is the restricted registration itself
            const add = (key, value) => {
                if (typeof value !== 'string' || !/^[\w.-]+$/.test(value)) return;
                if (value.toLowerCase() === key.slice('command.'.length).toLowerCase()) return;
                found.set(value.toLowerCase(), `${entry.name}/locales/${f} ${key}`);
            };
            for (const [key, value] of Object.entries(data)) {
                if (key.startsWith('command.')) add(key, value);
            }
            if (data.command && typeof data.command === 'object') {
                for (const [key, value] of Object.entries(data.command)) add(`command.${key}`, value);
            }
        }
    }
    return found;
}

/** ACEs command.<x> a server file checks; texts of the language (keys of locale tables, L(…), key = …) are none. */
function checkedAces(files) {
    const found = [];
    const literal = /(['"])command\.([\w.-]+)\1/g;
    for (const { file, text } of files) {
        if (!onServer(file) || /\/locales?\//.test(file)) continue;
        const lua = code(text);
        for (const m of lua.matchAll(literal)) {
            const before = lua.slice(Math.max(0, m.index - 24), m.index);
            if (/\[\s*$/.test(before) || /\bkey\s*=\s*$/.test(before) || /\b(?:L|T|locale|TE\.locale)\(\s*$/.test(before)) continue;
            found.push({ name: m[2].toLowerCase(), where: `${file}:${lineOf(lua, m.index)}` });
        }
    }
    return found;
}

/** ACE command.<x> is open when <x> (or a parent, ACEs inherit) is a spelling registered without restriction. */
function openAces(files, spellings = new Map()) {
    const unrestricted = new Map(spellings);
    for (const c of commands(files)) {
        if (!c.restricted) unrestricted.set(c.name, c.where);
        for (const s of c.spellings) unrestricted.set(s, c.where);
    }
    const open = name => {
        const parts = name.split('.');
        for (let i = parts.length; i > 0; i--) {
            const prefix = parts.slice(0, i).join('.');
            if (unrestricted.has(prefix)) return prefix;
        }
        return null;
    };
    return checkedAces(files).filter(a => open(a.name))
        .map(a => `${a.where} checks command.${a.name}, registered without restriction at ${unrestricted.get(open(a.name))}`);
}

const escape = text => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/** A parameter of a function in the file (a wrapper such as Command(name, def, handler)). */
function isParameter(lua, name) {
    return new RegExp(`function\\s*[\\w.:]*\\s*\\(([^)]*,\\s*)?${escape(name)}\\s*[,)]`).test(lua);
}

/** A loop variable over literal names, or over a list the wrapper gets as a parameter. */
function isLoopOverNames(lua, name) {
    const literal = new RegExp(`for\\s+_\\s*,\\s*${escape(name)}\\s+in\\s+ipairs\\(\\s*\\{(\\s*(['"])[\\w.-]+\\2\\s*,?)+\\s*\\}\\s*\\)`);
    if (literal.test(lua)) return true;
    const list = lua.match(new RegExp(`for\\s+_\\s*,\\s*${escape(name)}\\s+in\\s+ipairs\\(\\s*(\\w+)\\s*\\)`));
    return !!list && isParameter(lua, list[1]);
}

/**
 * Calls that name a command by a variable: allowed in a wrapper (the name is its parameter, or a loop over literal names
 * or over its parameter), where its literal call sites are what counts. A command ACE built from a variable is only
 * allowed as the locale key of such a wrapper (key = 'command.' .. name).
 */
function dynamicNames(files) {
    const out = [];
    for (const { file, text } of files) {
        if (!onServer(file) || file === LIB || DYNAMIC_NAMES.has(file)) continue;
        const lua = code(text);
        for (const m of lua.matchAll(/\b(?:TE\.command|Locale\.command|Command)\(\s*(?!['"])([\w.]+)/g)) {
            const name = m[1];
            if (!name.includes('.') && (isParameter(lua, name) || isLoopOverNames(lua, name))) continue;
            out.push(`${file}:${lineOf(lua, m.index)} names a command by ${name}`);
        }
        for (const m of lua.matchAll(/(['"])command\.\1\s*\.\.\s*(\w+)/g)) {
            const before = lua.slice(Math.max(0, m.index - 40), m.index);
            const variable = m[2];
            if (/\bkey\s*=\s*(\w+\.key\s+or\s+)?\(?\s*$/.test(before)
                && (isParameter(lua, variable) || isLoopOverNames(lua, variable))) continue;
            out.push(`${file}:${lineOf(lua, m.index)} builds a command ACE from a variable`);
        }
    }
    return out;
}

/** Unrestricted server commands with admin in the name and no check of a right right behind them. */
function uncheckedAdmin(files) {
    return commands(files).filter(c => !c.restricted && /admin/.test(c.name) && !ADMIN_OPEN.has(c.name)
        && !/allowed|Allowed|isAdmin|IsAdmin|ermission|hasAce|canUse|mayAdmin/.test(c.after))
        .map(c => `${c.where} admin command ${c.name} without restriction or a check`);
}

/** Raw ACE natives outside lib.lua: IsPlayerAceAllowed may answer 0 and knows nothing of builtin.everyone. */
function rawAce(files) {
    const out = [];
    for (const { file, text } of files) {
        if (RAW_ACE.has(file)) continue;
        const lua = code(text);
        for (const m of lua.matchAll(/\b(IsPlayerAceAllowed|IsPrincipalAceAllowed|IsAceAllowed)\b/g)) {
            out.push(`${file}:${lineOf(lua, m.index)} uses ${m[1]}`);
        }
    }
    return out;
}

test('no te_ resource checks an ACE command.<x> while <x> is a server command without restriction', () => {
    assert.deepEqual(openAces(resourceFiles(), localeSpellings()), []);
});

test('RegisterCommand only in TE.command and TE.keybind of te_bridge/imports/lib.lua, not even as a value', () => {
    const outside = [];
    for (const { file, text } of resourceFiles()) {
        if (file === LIB) continue;
        const lua = code(text);
        for (const m of lua.matchAll(/\bRegisterCommand\b/g)) outside.push(`${file}:${lineOf(lua, m.index)}`);
    }
    assert.deepEqual(outside, []);
});

test('server commands have literal names, outside the known wrappers', () => {
    assert.deepEqual(dynamicNames(resourceFiles()), []);
});

test('no raw ACE native outside te_bridge/imports/lib.lua', () => {
    assert.deepEqual(rawAce(resourceFiles()), []);
});

test('every admin command is restricted or checks a right', () => {
    assert.deepEqual(uncheckedAdmin(resourceFiles()), []);
});

test('the guard finds an open ACE and leaves restricted commands and texts alone', () => {
    const files = [
        { file: 'te_x/server/admin.lua', text: "TE.command('xadmin', { key = 'command.xadmin' }, function(src) end)\n" },
        { file: 'te_x/server/access.lua', text: "local ACE = 'command.xadmin'\nlocal OK = 'command.xsafe'\n" },
        { file: 'te_x/server/safe.lua', text: "TE.command('xsafe', {\n    restricted = true,\n}, function() end)\n" },
        { file: 'te_x/client/menu.lua', text: "TE.command('xclient', function() end)\nlocal a = 'command.xclient'\n" },
        { file: 'te_x/shared/locale.lua', text: "T = { ['command.xadmin'] = 'xverwaltung' }\n" },
        { file: 'te_x/server/text.lua', text: "-- 'command.xadmin' in a comment\nprint(L('command.xadmin'))\n" },
    ];
    assert.deepEqual(openAces(files),
        ['te_x/server/access.lua:1 checks command.xadmin, registered without restriction at te_x/server/admin.lua:1']);
});

test('the guard sees aliases, language names, child ACEs, truthy restricted and dynamic names', () => {
    const files = [
        { file: 'te_x/server/a.lua', text: "TE.command('xa', { restricted = 1, aliases = { 'xalias' } }, function() end)\n" },
        { file: 'te_x/server/b.lua', text: "local a = 'command.xalias'\nlocal b = 'command.xa'\nlocal c = 'command.xlang.sub'\n" },
        { file: 'te_x/shared/locale.lua', text: "if IsPlayerAceAllowed(src, 'command.xa.child') then end\n" },
        { file: 'te_x/server/c.lua', text: "local reg = RegisterCommand\nTE.command(NAME, function() end)\nlocal k = 'command.' .. n\n" },
        { file: 'te_x/server/w.lua', text: "local function cmd(name, fn)\n    local key = 'command.' .. name\n    TE.command(name, { key = key }, fn)\nend\nfor _, kind in ipairs({ 'me', 'do' }) do TE.command(kind, function() end) end\n" },
        { file: 'te_x/server/d.lua', text: "TE.command('xadmin2', function(src) giveAll(src) end)\n" },
    ];
    assert.deepEqual(openAces(files, new Map([['xlang', 'te_x/locales/de.json command.xa']])), [
        'te_x/server/b.lua:1 checks command.xalias, registered without restriction at te_x/server/a.lua:1',
        'te_x/server/b.lua:3 checks command.xlang.sub, registered without restriction at te_x/locales/de.json command.xa',
    ]);
    assert.deepEqual(dynamicNames(files), ['te_x/server/c.lua:2 names a command by NAME',
        'te_x/server/c.lua:3 builds a command ACE from a variable']);
    assert.deepEqual(rawAce(files), ['te_x/shared/locale.lua:1 uses IsPlayerAceAllowed']);
    assert.deepEqual(uncheckedAdmin(files), ['te_x/server/d.lua:1 admin command xadmin2 without restriction or a check']);
});

test('the guard sees commands of te_mechanic and te_staff wrappers', () => {
    const names = commands(resourceFiles()).map(c => c.name);
    // The export of one repository ships only some of the resources.
    const expected = { te_mechanic: 'admintuning', te_staff: 'resetqueue', te_jobs: 'jobadmin', te_economy: 'economy', te_world: 'world' };
    for (const [resource, name] of Object.entries(expected)) {
        if (fs.existsSync(path.join(ROOT, resource, 'fxmanifest.lua'))) assert.ok(names.includes(name), name);
    }
});
