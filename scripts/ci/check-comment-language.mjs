#!/usr/bin/env node
// Fails when a code comment is not in English: a comment with an umlaut or a sharp s, or with at least two German
// function words. Only comment tokens are read; strings are skipped by a light tokenizer per language, so a
// German UI text in a string is fine. Language files (German translations) are skipped entirely.
//
//   node scripts/ci/check-comment-language.mjs [<file>…]
//
// Without files it checks every tracked file of the current Git checkout. Paths listed in
// scripts/ci/check-comment-language.allow (one glob per line, # starts a comment) are skipped as well.
// Output: <file>:<line>: <reason>: <comment excerpt>. Exit 1 on findings, 0 without; with
// CHECK_COMMENTS_REPORT_ONLY=1 the findings are printed but the exit code stays 0.

import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync, realpathSync } from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const UMLAUT = /[äöüÄÖÜß]/;
const FUNCTION_WORDS = [
    'der', 'die', 'das', 'den', 'dem', 'des', 'und', 'nicht', 'wird', 'werden', 'für', 'mit', 'eines', 'einer',
    'beim', 'oder', 'auch', 'wenn', 'weil', 'sonst', 'nur', 'noch', 'schon', 'ist', 'sind', 'über', 'aus', 'bei',
];
// Lower case or capitalized (sentence start), never all caps: "MIT" (the license) is no German word.
const WORD_RE = new RegExp(
    `(?<![\\p{L}\\p{N}_])(?:${FUNCTION_WORDS.map(w => `${w}|${w[0].toUpperCase()}${w.slice(1)}`).join('|')})(?![\\p{L}\\p{N}_])`,
    'gu');
const MIN_WORDS = 2;

// Translations: the German texts are the point of these files.
const LANGUAGE_FILES = [
    /(^|\/)messages_de[^/]*\.properties$/,
    /_de\.properties$/,
    /(^|\/)locales?\/de[^/]*$/,
    /(^|\/)i18n\/[^/]*_de[^/]*$/,
    /(^|\/)i18n\/de(\.[^/]*)?$/,
    /\.de\.md$/,
];
// Third-party and generated code.
const SKIPPED = [/(^|\/)vendor\//, /(^|\/)node_modules\//, /(^|\/)dist\//, /\.min\.(js|css)$/, /(^|\/)package-lock\.json$/];

const SYNTAX = {
    c: { line: ['//'], block: [['/*', '*/']], strings: ['"', "'", '`'], regex: true },
    kotlin: { line: ['//'], block: [['/*', '*/']], strings: ['"""', '"', "'"], nested: true },
    css: { line: [], block: [['/*', '*/']], strings: ['"', "'"] },
    lua: { line: ['--'], block: [], strings: ['"', "'"], lua: true },
    sql: { line: ['--', '#'], block: [['/*', '*/']], strings: ["'", '"', '`'] },
    hash: { line: ['#'], block: [], strings: ['"', "'"], hashAtWordStart: true },
    ps1: { line: ['#'], block: [['<#', '#>']], strings: ['"', "'"], hashAtWordStart: true },
    properties: { properties: true },
    html: { html: true },
};

export function syntaxOf(file) {
    const base = path.basename(file);
    if (base === 'Dockerfile' || base.startsWith('Dockerfile.')) return SYNTAX.hash;
    const ext = path.extname(file).slice(1).toLowerCase();
    switch (ext) {
        case 'js': case 'mjs': case 'cjs': case 'jsx': case 'ts': case 'tsx': return SYNTAX.c;
        case 'kt': case 'kts': case 'java': return SYNTAX.kotlin;
        case 'css': return SYNTAX.css;
        case 'lua': return SYNTAX.lua;
        case 'sql': return SYNTAX.sql;
        case 'yml': case 'yaml': case 'sh': return SYNTAX.hash;
        case 'ps1': case 'psm1': return SYNTAX.ps1;
        case 'properties': return SYNTAX.properties;
        case 'html': case 'htm': case 'vue': return SYNTAX.html;
        default: return null;
    }
}

// Comments of a source text: [{ line, text }], line = 1-based start line. Consecutive line comments form one
// comment, so a German sentence spread over several lines counts as a whole.
export function comments(source, syntax) {
    if (syntax.properties) return propertiesComments(source);
    if (syntax.html) return htmlComments(source);
    const out = [];
    let i = 0;
    let line = 1;
    let lastLineComment = null;
    const n = source.length;
    const at = s => source.startsWith(s, i);
    const advance = to => {
        for (; i < to && i < n; i++) if (source[i] === '\n') line++;
    };
    while (i < n) {
        const ch = source[i];
        if (ch === '\n') { line++; i++; continue; }
        // Lua long brackets: --[[ ]] / --[==[ ]==] comments, [[ ]] strings
        if (syntax.lua) {
            const m = /^(--)?\[(=*)\[/.exec(source.slice(i, i + 64));
            if (m) {
                const close = `]${m[2]}]`;
                const end = source.indexOf(close, i + m[0].length);
                const stop = end < 0 ? n : end + close.length;
                if (m[1]) out.push({ line, text: source.slice(i + m[0].length, end < 0 ? n : end) });
                advance(stop);
                lastLineComment = null;
                continue;
            }
        }
        const block = syntax.block.find(([open]) => at(open));
        if (block) {
            const start = line;
            const [open, close] = block;
            let depth = 1;
            let j = i + open.length;
            while (j < n && depth > 0) {
                if (syntax.nested && source.startsWith(open, j)) { depth++; j += open.length; continue; }
                if (source.startsWith(close, j)) { depth--; j += close.length; continue; }
                j++;
            }
            out.push({ line: start, text: source.slice(i + open.length, depth > 0 ? n : j - close.length) });
            advance(j);
            lastLineComment = null;
            continue;
        }
        const lc = syntax.line.find(t => at(t));
        if (lc && (!syntax.hashAtWordStart || i === 0 || /\s/.test(source[i - 1]))) {
            const end = source.indexOf('\n', i);
            const text = source.slice(i + lc.length, end < 0 ? n : end);
            if (lastLineComment && lastLineComment.endLine === line - 1) {
                lastLineComment.text += '\n' + text;
                lastLineComment.endLine = line;
            } else {
                lastLineComment = { line, endLine: line, text };
                out.push(lastLineComment);
            }
            i = end < 0 ? n : end;
            continue;
        }
        // JS regex literal: a slash where an expression starts (not after a value), up to the closing slash
        if (syntax.regex && ch === '/' && !at('//') && !at('/*')) {
            const before = source.slice(Math.max(0, i - 16), i).replace(/\s+$/, '');
            if (before === '' || /[(,=:[!&|?{};+\-*%~^<>]$/.test(before) || /\b(return|typeof|case|in|of)$/.test(before)) {
                let j = i + 1;
                let inClass = false;
                while (j < n && source[j] !== '\n') {
                    if (source[j] === '\\') { j += 2; continue; }
                    if (source[j] === '[') inClass = true;
                    else if (source[j] === ']') inClass = false;
                    else if (source[j] === '/' && !inClass) break;
                    j++;
                }
                if (j < n && source[j] === '/') { i = j + 1; continue; }
            }
        }
        const quote = syntax.strings.find(q => at(q));
        if (quote) {
            let j = i + quote.length;
            // single-line strings end at the line end at the latest, so an unpaired quote (an apostrophe in a
            // shell word, a char literal) cannot swallow the rest of the file
            const multiline = quote.length === 3 || quote === '`';
            while (j < n && !source.startsWith(quote, j)) {
                // shell single quotes know no escapes
                if (source[j] === '\\' && !(quote === "'" && syntax.hashAtWordStart)) { j += 2; continue; }
                if (source[j] === '\n' && !multiline) break;
                j++;
            }
            advance(Math.min(n, j + quote.length));
            continue;
        }
        i++;
    }
    return out.map(({ line: l, text }) => ({ line: l, text }));
}

function propertiesComments(source) {
    const out = [];
    let last = null;
    source.split('\n').forEach((raw, idx) => {
        const m = /^\s*[#!](.*)$/.exec(raw);
        if (!m) { last = null; return; }
        if (last && last.endLine === idx) { last.text += '\n' + m[1]; last.endLine = idx + 1; return; }
        last = { line: idx + 1, endLine: idx + 1, text: m[1] };
        out.push(last);
    });
    return out.map(({ line, text }) => ({ line, text }));
}

function lineAt(source, index) {
    let l = 1;
    for (let k = 0; k < index; k++) if (source[k] === '\n') l++;
    return l;
}

function htmlComments(source) {
    const out = [];
    for (const m of source.matchAll(/<!--([\s\S]*?)-->/g)) out.push({ line: lineAt(source, m.index), text: m[1] });
    // JS and CSS inside <script> and <style>: their comments, shifted to the line of the block
    for (const m of source.matchAll(/<(script|style)\b[^>]*>([\s\S]*?)<\/\1>/gi)) {
        const offset = lineAt(source, m.index + m[0].indexOf('>') + 1) - 1;
        const syntax = m[1].toLowerCase() === 'script' ? SYNTAX.c : SYNTAX.css;
        for (const c of comments(m[2], syntax)) out.push({ line: c.line + offset, text: c.text });
    }
    return out.sort((a, b) => a.line - b.line);
}

// Why a comment counts as German, or null.
// Only code in backticks is left out. Quoted text counts: a German UI text quoted in a comment is still German,
// name it by its message key in backticks or describe it in English.
export function germanReason(comment) {
    const text = comment.replace(/`[^`\n]*`/g, '``');
    const lines = text.split('\n');
    const u = lines.findIndex(l => UMLAUT.test(l));
    if (u >= 0) return { reason: 'umlaut', offset: u };
    const words = text.match(WORD_RE) || [];
    if (words.length >= MIN_WORDS) {
        const first = lines.findIndex(l => new RegExp(WORD_RE.source, 'u').test(l));
        return { reason: `German words (${[...new Set(words.map(w => w.toLowerCase()))].join(', ')})`, offset: Math.max(0, first) };
    }
    return null;
}

export function isLanguageFile(file) {
    return LANGUAGE_FILES.some(re => re.test(file));
}

function globToRegExp(glob) {
    let re = '';
    for (let k = 0; k < glob.length; k++) {
        const c = glob[k];
        if (c === '*') {
            if (glob[k + 1] === '*') { re += '.*'; k++; if (glob[k + 1] === '/') k++; } else re += '[^/]*';
        } else if (c === '?') re += '[^/]';
        else re += c.replace(/[.+^${}()|[\]\\]/g, '\\$&');
    }
    return new RegExp(`^${re}(/.*)?$`);
}

export function loadAllowlist(root) {
    const file = path.join(root, 'scripts/ci/check-comment-language.allow');
    if (!existsSync(file)) return [];
    return readFileSync(file, 'utf8').split('\n')
        .map(l => l.replace(/#.*/, '').trim())
        .filter(Boolean)
        .map(globToRegExp);
}

export function checkSource(file, source) {
    const syntax = syntaxOf(file);
    if (!syntax) return [];
    const findings = [];
    for (const c of comments(source, syntax)) {
        const hit = germanReason(c.text);
        if (!hit) continue;
        const excerpt = c.text.split('\n')[hit.offset].trim().slice(0, 120);
        findings.push({ file, line: c.line + hit.offset, reason: hit.reason, excerpt });
    }
    return findings;
}

export function checkFiles(files, root, allow = loadAllowlist(root)) {
    const findings = [];
    for (const file of files) {
        if (!syntaxOf(file) || isLanguageFile(file) || SKIPPED.some(re => re.test(file))) continue;
        if (allow.some(re => re.test(file))) continue;
        const full = path.join(root, file);
        if (!existsSync(full)) continue;
        const data = readFileSync(full);
        if (data.includes(0)) continue;
        findings.push(...checkSource(file, data.toString('utf8').replace(/\r\n/g, '\n')));
    }
    return findings;
}

function main() {
    const root = process.cwd();
    let files = process.argv.slice(2);
    if (files.length === 0) {
        files = execFileSync('git', ['ls-files', '-z'], { cwd: root, encoding: 'utf8', maxBuffer: 1 << 28 })
            .split('\0').filter(Boolean);
    }
    const findings = checkFiles(files, root);
    for (const f of findings) console.log(`${f.file}:${f.line}: ${f.reason}: ${f.excerpt}`);
    const reportOnly = process.env.CHECK_COMMENTS_REPORT_ONLY === '1';
    if (findings.length > 0) {
        console.error(`${findings.length} comment(s) not in English. Comments are English only; translations belong in `
            + 'the language files. Test data with German content: scripts/ci/check-comment-language.allow.'
            + (reportOnly ? ' (CHECK_COMMENTS_REPORT_ONLY=1: reported only)' : ''));
        process.exit(reportOnly ? 0 : 1);
    }
}

// realpath: a symlinked temp folder (/var → /private/var on macOS) would otherwise hide the direct call
if (process.argv[1] && import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href) main();
