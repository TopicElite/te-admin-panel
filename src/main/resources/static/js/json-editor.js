/* =============================================
   JSON editor for a plain textarea[data-json-editor] (/fivem/config).

   The textarea stays the form field and keeps cursor, selection, clipboard and undo; without this script it is
   simply a textarea. Its text is made transparent and a layer below draws the same text coloured. JSON has no token
   that spans lines, so only the visible lines are ever coloured: typing costs the same with 1 MB as with 1 KB.
   The check only helps to find a mistake, the server decides (GenericConfigBlock.problem).
   ============================================= */
(function () {
    'use strict';

    const INDENT = '  ';
    // A coloured line costs by its length; above this the text shows plain, "Format" breaks such a line up.
    const MAX_LINE = 4000;
    // Lists of plain values (coordinates, item names) stay on one line up to this length.
    const INLINE_LIST = 80;
    const CHECK_DELAY = 400;

    const NUMBER = /^-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?$/;
    // Unrolled on purpose: (?:[^"\\]|\\.)* runs out of stack on a very long string.
    const STRING = '"[^"\\\\\\n]*(?:\\\\.[^"\\\\\\n]*)*"?';
    const TOKEN = new RegExp(STRING + '|[{}\\[\\],:]|[^\\s{}\\[\\],:"]+', 'g');

    function escape(text) {
        return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    }

    function classOf(token, text, end) {
        if (token[0] === '"') return /^\s*:/.test(text.slice(end)) ? 'key' : 'str';
        if ('{}[],:'.includes(token)) return 'punct';
        if (token === 'true' || token === 'false' || token === 'null') return 'lit';
        return NUMBER.test(token) ? 'num' : 'bad';
    }

    /** One line as escaped HTML with jsx-* spans. */
    function lineHtml(text) {
        let html = '', last = 0;
        for (const match of text.matchAll(TOKEN)) {
            const end = match.index + match[0].length;
            html += escape(text.slice(last, match.index)) +
                '<span class="jsx-' + classOf(match[0], text, end) + '">' + escape(match[0]) + '</span>';
            last = end;
        }
        return html + escape(text.slice(last));
    }

    function position(text, offset) {
        const before = text.slice(0, offset);
        const line = before.split('\n').length;
        return { line, column: offset - before.lastIndexOf('\n'), offset };
    }

    function stringProblem(token) {
        if (token.length < 2 || !/^"[^"\\]*(?:\\.[^"\\]*)*"$/.test(token)) return 'string';
        if (/\\(?!["\\/bfnrtu])|\\u(?![0-9a-fA-F]{4})/.test(token.replace(/\\\\/g, ''))) return 'escape';
        // eslint-disable-next-line no-control-regex
        return /[\u0000-\u001f]/.test(token) ? 'control' : null;
    }

    /** The first mistake as { code, offset }; walks the tokens without recursion. */
    function scan(text) {
        const open = [];            // '{' or '['
        let expect = 'value';       // value | first (value or ]) | key | firstKey (key or }) | colon | comma | end
        const fail = (code, offset) => ({ code, offset });
        const afterValue = () => { expect = open.length ? 'comma' : 'end'; };
        let end = 0, comma = 0;
        for (const match of text.matchAll(TOKEN)) {
            const token = match[0], at = match.index;
            if (expect === 'end') return fail('extra', at);
            if (token[0] === '"') {
                const problem = expect === 'comma' || expect === 'colon' ? expect : stringProblem(token);
                if (problem) return fail(problem, at);
                if (expect === 'key' || expect === 'firstKey') expect = 'colon'; else afterValue();
            } else if (token === '{' || token === '[') {
                if (expect !== 'value' && expect !== 'first') return fail(expect === 'firstKey' ? 'key' : expect, at);
                open.push(token);
                expect = token === '{' ? 'firstKey' : 'first';
            } else if (token === '}' || token === ']') {
                const pair = token === '}' ? '{' : '[';
                if (open[open.length - 1] !== pair) return fail('bracket', at);
                if (text[comma] === ',' && (expect === 'key' || (expect === 'value' && token === ']'))) return fail('trailing', comma);
                if (expect !== 'comma' && expect !== 'first' && expect !== 'firstKey') return fail(expect, at);
                open.pop();
                afterValue();
            } else if (token === ',') {
                if (expect !== 'comma') return fail(expect === 'first' ? 'value' : expect === 'firstKey' ? 'key' : expect, at);
                comma = at;
                expect = open[open.length - 1] === '{' ? 'key' : 'value';
            } else if (token === ':') {
                if (expect !== 'colon') return fail(expect === 'first' ? 'value' : expect === 'firstKey' ? 'key' : expect, at);
                expect = 'value';
            } else {
                if (expect === 'firstKey' || expect === 'key') return fail('key', at);
                if (expect === 'comma' || expect === 'colon') return fail(expect, at);
                if (!['true', 'false', 'null'].includes(token) && !NUMBER.test(token)) return fail('word', at);
                afterValue();
            }
            end = at + token.length;
        }
        if (expect === 'end') return null;
        return fail(open.length ? (open[open.length - 1] === '{' ? 'unclosed-object' : 'unclosed-list') : 'empty', end);
    }

    /**
     * null = a JSON object or list, else { code, line, column, offset }. JSON.parse decides whether it is valid (as
     * strict as the server), the own walk only finds the place: the browsers word their messages differently.
     */
    function check(text) {
        let value;
        try {
            value = JSON.parse(text);
        } catch (e) {
            const found = scan(text) || { code: 'invalid', offset: 0 };
            return { code: found.code, ...position(text, found.offset) };
        }
        return value !== null && typeof value === 'object' ? null : { code: 'top', ...position(text, text.search(/\S/)) };
    }

    /**
     * Valid JSON with two spaces per level. Works on the tokens, not on JSON.parse + stringify: that would round large
     * numbers, sort numeric keys and drop a repeated key.
     */
    function format(text) {
        const tokens = text.match(TOKEN) || [];
        const out = [];
        let level = 0;
        const line = () => '\n' + INDENT.repeat(level);
        for (let i = 0; i < tokens.length; i++) {
            const token = tokens[i];
            if (token === '{' || token === '[') {
                const inline = shortGroup(tokens, i);
                if (inline) {
                    out.push(inline.text);
                    i = inline.last;
                } else {
                    level++;
                    out.push(token, line());
                }
            } else if (token === '}' || token === ']') {
                level--;
                out.push(line(), token);
            } else if (token === ',') out.push(',', line());
            else if (token === ':') out.push(': ');
            else out.push(token);
        }
        return out.join('');
    }

    /** `{}`, `[]` or a short list of plain values starting at [i], on one line; null = it goes over several lines. */
    function shortGroup(tokens, i) {
        if (tokens[i] === '{') return tokens[i + 1] === '}' ? { text: '{}', last: i + 1 } : null;
        let text = '[';
        for (let k = i + 1; k < tokens.length && text.length < INLINE_LIST; k++) {
            if (tokens[k] === ']') return { text: text + ']', last: k };
            if (tokens[k] === '{' || tokens[k] === '[') return null;
            text += tokens[k] === ',' ? ', ' : tokens[k];
        }
        return null;
    }

    /** Tab / Shift+Tab: what to replace ([from, to) by text) and the selection afterwards. */
    function indent(value, start, end, back) {
        if (!back && !value.slice(start, end).includes('\n')) {
            return { from: start, to: end, text: INDENT, start: start + INDENT.length, end: start + INDENT.length };
        }
        const from = value.lastIndexOf('\n', start - 1) + 1;
        // A selection that ends at the start of a line does not mean that line.
        const until = end > start && value[end - 1] === '\n' ? end - 1 : end;
        const next = value.indexOf('\n', until);
        const to = next < 0 ? value.length : next;
        const lines = value.slice(from, to).split('\n');
        const changed = lines.map(l => back ? l.replace(/^(?: {1,2}|\t)/, '') : (l ? INDENT + l : l));
        const text = changed.join('\n');
        const first = changed[0].length - lines[0].length;
        return {
            from, to, text,
            start: start === end || back ? Math.max(from, start + first) : start + first,
            end: Math.max(from, end + text.length - (to - from)),
        };
    }

    /** Enter: the line break with the indentation of the line, one level more after an opening bracket. */
    function lineBreak(value, start) {
        const line = value.slice(value.lastIndexOf('\n', start - 1) + 1, start);
        return '\n' + line.match(/^[ \t]*/)[0] + (/[{[]\s*$/.test(line) ? INDENT : '');
    }

    /** The part of [before] that differs from [after]: a small edit keeps undo fast. */
    function difference(before, after) {
        const max = Math.min(before.length, after.length);
        let head = 0, tail = 0;
        while (head < max && before[head] === after[head]) head++;
        while (tail < max - head && before[before.length - 1 - tail] === after[after.length - 1 - tail]) tail++;
        return { from: head, to: before.length - tail, text: after.slice(head, after.length - tail) };
    }

    window.TEJson = { lineHtml, check, format, indent, lineBreak, difference };

    // ---- the editor on the page ----

    function el(tag, className, text) {
        const node = document.createElement(tag);
        node.className = className;
        if (text) node.textContent = text;
        return node;
    }

    // The editing command keeps the browser's undo history, but Chrome needs seconds for some hundred lines (it grows
    // with the square). A larger edit goes in directly and is remembered here instead.
    const MAX_COMMAND_LINES = 60;

    function lineBreaks(text) {
        return text.split('\n', MAX_COMMAND_LINES + 1).length - 1;
    }

    /** Edits of [area] with an undo of their own for the large ones, see MAX_COMMAND_LINES. */
    function history(area) {
        let undo = [], redo = [];

        function set(value, start, end) {
            area.value = value;
            area.setSelectionRange(start, end);
            area.dispatchEvent(new Event('input', { bubbles: true }));
        }

        function replace(edit) {
            const before = area.value;
            const old = before.slice(edit.from, edit.to);
            const start = edit.start ?? edit.from + edit.text.length, end = edit.end ?? start;
            area.focus();
            if (lineBreaks(edit.text) + lineBreaks(old) < MAX_COMMAND_LINES) {
                area.setSelectionRange(edit.from, edit.to);
                const done = edit.text === '' ? document.execCommand('delete') : document.execCommand('insertText', false, edit.text);
                if (done) return area.setSelectionRange(start, end);
            }
            const after = before.slice(0, edit.from) + edit.text + before.slice(edit.to);
            undo.push({ before, after, from: edit.from, to: edit.to, start, end });
            redo = [];
            if (undo.length > 20) undo.shift();
            set(after, start, end);
        }

        /** true = the last step was one of ours and is taken back (or done again); false = leave it to the browser. */
        function step(again) {
            const from = again ? redo : undo;
            const last = from[from.length - 1];
            if (!last || area.value !== (again ? last.before : last.after)) return false;
            (again ? undo : redo).push(from.pop());
            if (again) set(last.after, last.start, last.end); else set(last.before, last.from, last.to);
            return true;
        }

        return { replace, step };
    }

    const editors = new Map();

    function enhance(area) {
        const root = el('div', 'json-editor');
        const box = el('div', 'json-editor__box');
        const gutter = el('div', 'json-editor__gutter');
        const field = el('div', 'json-editor__field');
        const layer = el('pre', 'json-editor__layer');
        const bar = el('div', 'json-editor__bar');
        const button = el('button', 'btn btn-sm', TEI18n.t('js.json.format'));
        const hint = el('span', 'text-hint', TEI18n.t('js.json.keys'));
        const status = el('p', 'json-editor__status');
        const jump = el('button', 'json-editor__jump');
        const plainHint = el('p', 'text-hint json-editor__plain', TEI18n.t('js.json.plain'));

        button.type = jump.type = 'button';
        gutter.setAttribute('aria-hidden', 'true');
        layer.setAttribute('aria-hidden', 'true');
        status.setAttribute('role', 'status');
        hint.id = area.id + '-keys';
        status.id = area.id + '-status';
        plainHint.hidden = true;
        jump.hidden = true;
        area.setAttribute('aria-describedby', hint.id + ' ' + status.id);
        area.wrap = 'off';
        area.setAttribute('autocapitalize', 'off');
        area.setAttribute('autocomplete', 'off');

        area.before(root);
        field.append(layer, area);
        box.append(gutter, field);
        status.append(jump);
        bar.append(button, hint);
        root.append(bar, box, status, plainHint);

        const edits = history(area);
        let lines = [], problem = null, plain = false, leave = false, timer = 0, frame = 0;

        function paint() {
            frame = 0;
            const style = getComputedStyle(area);
            const height = parseFloat(style.lineHeight);
            if (!area.clientHeight || !height) return;      // inside a closed <details>
            const top = area.scrollTop - parseFloat(style.paddingTop);
            const first = Math.max(0, Math.floor(top / height));
            const last = Math.min(lines.length, first + Math.ceil(area.clientHeight / height) + 1);
            let numbers = '', html = '';
            for (let i = first; i < last; i++) {
                const bad = problem && problem.line === i + 1 ? ' is-bad' : '';
                numbers += '<div class="json-editor__no' + bad + '">' + (i + 1) + '</div>';
                html += '<div class="json-editor__line' + bad + '">' + (plain ? '' : lineHtml(lines[i])) + '</div>';
            }
            gutter.style.width = String(lines.length).length + 2 + 'ch';
            gutter.innerHTML = '<div class="json-editor__shift">' + numbers + '</div>';
            gutter.firstChild.style.transform = 'translateY(' + (first * height - top) + 'px)';
            layer.innerHTML = '<div class="json-editor__shift">' + html + '</div>';
            layer.firstChild.style.transform = 'translate(' + -area.scrollLeft + 'px,' + (first * height - top) + 'px)';
        }

        function repaint() {
            if (!frame) frame = requestAnimationFrame(paint);
        }

        function verify() {
            clearTimeout(timer);
            timer = 0;
            problem = check(area.value);
            const reason = problem && 'js.json.error.' + problem.code;
            const text = problem ? TEI18n.t('js.json.at', problem.line, problem.column, TEI18n.t(reason)) : '';
            // Also keeps the browser from sending it: the page would come back without what was typed.
            area.setCustomValidity(text);
            area.setAttribute('aria-invalid', problem ? 'true' : 'false');
            root.classList.toggle('is-bad', !!problem);
            if (jump.textContent !== text) jump.textContent = text;
            jump.hidden = !problem;
            repaint();
        }

        function changed() {
            lines = area.value.split('\n');
            plain = lines.some(l => l.length > MAX_LINE);
            root.classList.toggle('is-plain', plain);
            plainHint.hidden = !plain;
            clearTimeout(timer);
            timer = setTimeout(verify, CHECK_DELAY);
            // Now, not in the next frame: the typed character is transparent until it is painted here.
            paint();
        }

        function go() {
            if (!problem) return;
            area.closest('details')?.setAttribute('open', '');
            area.focus();
            area.setSelectionRange(problem.offset, problem.offset);
            const height = parseFloat(getComputedStyle(area).lineHeight);
            area.scrollTop = Math.max(0, (problem.line - 4) * height);
            area.scrollIntoView({ block: 'nearest' });
        }

        area.addEventListener('input', changed);
        area.addEventListener('scroll', repaint, { passive: true });
        area.addEventListener('blur', () => { leave = false; if (timer) verify(); });
        area.addEventListener('keydown', event => {
            if (event.isComposing || event.altKey) return;
            if (event.ctrlKey || event.metaKey) {
                const key = event.key.toLowerCase();
                if ((key === 'z' || key === 'y') && edits.step(key === 'y' || event.shiftKey)) event.preventDefault();
                return;
            }
            if (event.key === 'Escape') { leave = true; return; }
            if (event.key === 'Tab') {
                if (leave) return;
                event.preventDefault();
                const edit = indent(area.value, area.selectionStart, area.selectionEnd, event.shiftKey);
                if (edit.text !== area.value.slice(edit.from, edit.to)) edits.replace(edit);
            } else if (event.key === 'Enter' && !event.shiftKey) {
                event.preventDefault();
                edits.replace({ from: area.selectionStart, to: area.selectionEnd, text: lineBreak(area.value, area.selectionStart) });
                // execCommand does not scroll to the cursor everywhere
                area.blur();
                area.focus();
            }
            if (event.key !== 'Shift') leave = false;
        });
        jump.addEventListener('click', go);
        button.addEventListener('click', () => {
            verify();
            if (problem) return go();
            const edit = difference(area.value, format(area.value));
            if (edit.from === edit.to && !edit.text) return;
            edits.replace(edit);
            area.setSelectionRange(0, 0);
            area.scrollTop = area.scrollLeft = 0;
        });
        new ResizeObserver(repaint).observe(area);
        editors.set(area, { invalid: () => { if (timer) verify(); return !!problem; }, go });
        changed();
        verify();
    }

    // Before the confirm dialog (te-dialog.js listens on document): "Publish to X?" makes no sense for a text the
    // server refuses anyway.
    function onClick(event) {
        const form = event.target.closest?.('button[type="submit"]')?.form;
        if (!form) return;
        for (const [area, editor] of editors) {
            if (area.form !== form || !editor.invalid()) continue;
            event.preventDefault();
            event.stopImmediatePropagation();
            editor.go();
            return;
        }
    }

    const areas = document.querySelectorAll('textarea[data-json-editor]');
    if (areas.length) {
        areas.forEach(enhance);
        window.addEventListener('click', onClick, true);
    }
})();
