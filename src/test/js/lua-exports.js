// Reads the Lua files of a resource just far enough to follow what an export returns: no Lua parser is a dependency of
// this repository. Used by export-returns.test.js.

const fs = require('node:fs');
const path = require('node:path');

/** Tokens without comments: { t: 'name' | 'string' | 'number' | 'op', v, line }. */
function tokenize(source) {
    const tokens = [];
    let i = 0;
    let line = 1;
    const count = (text) => { for (const c of text) if (c === '\n') line++; };
    while (i < source.length) {
        const rest = source.slice(i, i + 400);
        let m;
        if ((m = /^\s+/.exec(rest))) { count(m[0]); i += m[0].length; continue; }
        if ((m = /^(--)?\[(=*)\[/.exec(rest))) {
            const end = source.indexOf(`]${m[2]}]`, i);
            const text = source.slice(i, end < 0 ? source.length : end + m[2].length + 2);
            if (!m[1]) tokens.push({ t: 'string', v: text, line });
            count(text);
            i += text.length;
            continue;
        }
        if (rest.startsWith('--')) {
            const end = source.indexOf('\n', i);
            i = end < 0 ? source.length : end;
            continue;
        }
        if (rest[0] === '"' || rest[0] === "'" || rest[0] === '`') {
            let j = i + 1;
            while (j < source.length && source[j] !== rest[0]) j += source[j] === '\\' ? 2 : 1;
            tokens.push({ t: 'string', v: source.slice(i, j + 1), line });
            count(source.slice(i, j + 1));
            i = j + 1;
            continue;
        }
        if ((m = /^[A-Za-z_]\w*/.exec(rest))) { tokens.push({ t: 'name', v: m[0], line }); i += m[0].length; continue; }
        if ((m = /^(0[xX][\da-fA-F]+|\d+(\.\d+)?([eE][+-]?\d+)?)/.exec(rest))) {
            tokens.push({ t: 'number', v: m[0], line }); i += m[0].length; continue;
        }
        m = /^(\.\.\.|\.\.|==|~=|<=|>=|\/\/|::|<<|>>|.)/s.exec(rest);
        tokens.push({ t: 'op', v: m[0], line });
        i += m[0].length;
    }
    return tokens;
}

const OPEN = new Set(['function', 'if', 'do', 'repeat']);
const CLOSE = new Set(['end', 'until']);
const isWord = (token, set) => token.t === 'name' && set.has(token.v);

/** Index behind the `end` of the function whose keyword stands at `at`. */
function functionEnd(tokens, at) {
    let depth = 0;
    for (let i = at; i < tokens.length; i++) {
        if (isWord(tokens[i], OPEN)) depth++;
        else if (isWord(tokens[i], CLOSE) && --depth === 0) return i + 1;
    }
    return tokens.length;
}

/** `a.b.c` / `a:b` that starts at i → { name, next }. */
function dotted(tokens, i) {
    if (!tokens[i] || tokens[i].t !== 'name') return null;
    let name = tokens[i].v;
    let next = i + 1;
    while (tokens[next] && (tokens[next].v === '.' || tokens[next].v === ':') && tokens[next].t === 'op'
        && tokens[next + 1] && tokens[next + 1].t === 'name') {
        name += '.' + tokens[next + 1].v;
        next += 2;
    }
    return { name, next };
}

/** The values of each `return` that belongs to the function itself, as lists of token lists. */
function returnsOf(tokens, start, end) {
    const list = [];
    for (let i = start + 1; i < end - 1; i++) {
        if (tokens[i].t !== 'name') continue;
        if (tokens[i].v === 'function') { i = functionEnd(tokens, i) - 1; continue; }
        if (tokens[i].v !== 'return') continue;
        const values = [[]];
        const line = tokens[i].line;
        let depth = 0;
        let j = i + 1;
        for (; j < end; j++) {
            const token = tokens[j];
            if (token.t === 'name' && token.v === 'function') {
                const stop = functionEnd(tokens, j);
                values[values.length - 1].push(...tokens.slice(j, stop));
                j = stop - 1;
                continue;
            }
            if (token.t === 'op' && '([{'.includes(token.v)) depth++;
            if (token.t === 'op' && ')]}'.includes(token.v)) depth--;
            if (depth === 0 && token.t === 'name' && ['end', 'else', 'elseif', 'until'].includes(token.v)) break;
            if (depth === 0 && token.t === 'op' && token.v === ';') break;
            if (depth === 0 && token.t === 'op' && token.v === ',') { values.push([]); continue; }
            values[values.length - 1].push(token);
        }
        list.push({ line, values: values.filter((v) => v.length > 0) });
        i = j - 1;
    }
    return list;
}

/** Every function and every export of a resource. */
function readResource(root, folder) {
    const functions = new Map();   // "file:name" for locals, "name" for globals
    const exported = [];
    const files = fs.readdirSync(path.join(root, folder), { recursive: true })
        .map((f) => String(f).replaceAll('\\', '/'))
        .filter((f) => f.endsWith('.lua') && !/(^|\/)(node_modules|install|stubs|generated|custom)\//.test(f));
    for (const file of files) {
        const tokens = tokenize(fs.readFileSync(path.join(root, folder, file), 'utf8'));
        const add = (name, at) => {
            const end = functionEnd(tokens, at);
            const body = tokens.slice(at, end).map((t) => t.v).join(' ');
            const entry = { file, name, returns: returnsOf(tokens, at, end), passesOn: /return (?!function )\w+ \( \.\.\. \)/.test(body) };
            functions.set(`${file}:${name}`, entry);
            if (!functions.has(name)) functions.set(name, entry);
        };
        for (let i = 0; i < tokens.length; i++) {
            if (tokens[i].t !== 'name') continue;
            if (tokens[i].v === 'function') {
                const target = dotted(tokens, i + 1);
                if (target && tokens[target.next] && tokens[target.next].v === '(') add(target.name, i);
                continue;
            }
            const target = dotted(tokens, i);
            if (target && tokens[target.next] && tokens[target.next].v === '=' && tokens[target.next + 1]
                && tokens[target.next + 1].v === 'function') add(target.name, target.next + 1);
            if (tokens[i].v !== 'exports' || !tokens[i + 1] || tokens[i + 1].v !== '(' || !tokens[i + 2]) continue;
            if (tokens[i + 2].t !== 'string' || !tokens[i + 3] || tokens[i + 3].v !== ',') continue;
            const name = tokens[i + 2].v.slice(1, -1);
            const at = i + 4;
            const entry = { file, name, line: tokens[i].line, returns: [], targets: [] };
            if (tokens[at].v === 'function') {
                entry.returns = returnsOf(tokens, at, functionEnd(tokens, at));
            } else {
                const value = dotted(tokens, at);
                if (value) entry.targets.push(value.name);
                if (value && tokens[value.next].v === '(') {
                    entry.wrapper = value.name;
                    const inner = value.next + 1;
                    if (tokens[inner].v === 'function') entry.wrapped = returnsOf(tokens, inner, functionEnd(tokens, inner));
                    else entry.wrappedTarget = (dotted(tokens, inner) || {}).name;
                }
            }
            exported.push(entry);
        }
    }
    return { folder, functions, exported };
}

const text = (value) => value.map((t) => t.v).join(' ');

/** Can this value be nil? Only what is sure not to be counts as safe. */
function mayBeNil(value) {
    const first = value[0];
    if (value.length === 1) return first.v === 'nil' || (first.t === 'name' && first.v !== 'true' && first.v !== 'false');
    if (first.v === 'not' || first.v === '{') return false;
    const all = text(value);
    if (/ (or) (true|false|\d+(\.\d+)?|["'][^"']*["']|\{ \})$/.test(all)) return false;
    if (/ or nil$/.test(all)) return true;
    let depth = 0;
    for (const token of value) {
        if (token.t === 'op' && '([{'.includes(token.v)) depth++;
        if (token.t === 'op' && ')]}'.includes(token.v)) depth--;
        // a comparison, a calculation or a joined text is never nil, unless `and`/`or` picks something else
        if (depth === 0 && token.t === 'op' && ['==', '~=', '<', '>', '<=', '>=', '..', '+', '*', '/'].includes(token.v)
            && !/ (and|or) /.test(all)) return false;
    }
    return true;
}

/** Returns that lose a value on the way out of the resource: [{ name, file, line, text }]. */
function holesIn(resource) {
    const holes = [];
    const find = (file, name) => resource.functions.get(`${file}:${name}`) || resource.functions.get(name);
    for (const entry of resource.exported) {
        const todo = [{ file: entry.file, returns: entry.returns }];
        for (const target of entry.targets) todo.push(find(entry.file, target));
        const wrapper = entry.wrapper && find(entry.file, entry.wrapper);
        if (wrapper && wrapper.passesOn) {
            if (entry.wrapped) todo.push({ file: entry.file, returns: entry.wrapped });
            if (entry.wrappedTarget) todo.push(find(entry.file, entry.wrappedTarget));
        }
        const seen = new Set();
        while (todo.length > 0) {
            const fn = todo.pop();
            if (!fn || seen.has(fn)) continue;
            seen.add(fn);
            for (const { line, values } of fn.returns) {
                if (values.length === 0) continue;
                if (values.slice(0, -1).some(mayBeNil)) {
                    holes.push({ name: entry.name, file: fn.file, line, text: values.map(text).join(', ') });
                }
                const last = values[values.length - 1];
                if (values.length > 1) continue;
                if (last[0].v === 'function') {   // a wrapper builds the exported function
                    todo.push({ file: fn.file, returns: returnsOf(last, 0, last.length) });
                    continue;
                }
                const call = dotted(last, 0);
                if (call && last[call.next] && last[call.next].v === '(' && last[last.length - 1].v === ')') {
                    todo.push(find(fn.file, call.name));
                }
            }
        }
    }
    return holes;
}

module.exports = { tokenize, readResource, holesIn };
