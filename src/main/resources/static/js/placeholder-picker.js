/*
 * Placeholder picker for template fields (settings/discord-template.html).
 *
 * Typing `{` in a form text field opens the list of placeholders this message kind knows at the
 * caret. Typing filters, arrow keys select, Enter/Tab inserts `{name}`, Esc closes, click works too.
 * If the caret is already inside a `{…}`, that part is replaced. An "insert placeholder" button per
 * field opens the same list (mouse, touch); so does Ctrl+Space. Unknown placeholders are flagged
 * below the field while typing (the check on save remains, TemplateRenderer.problems).
 *
 * Wired via data attributes on the form, no inline script:
 *   [data-placeholders]          JSON list [{name, description, sample}] from TemplateKind.placeholders
 *                                (DiscordTemplateController), the same source as the server check
 *   data-ph-insert               button label
 *   data-ph-list                 list name for screen readers
 *   data-ph-sample               word before the sample value
 *   data-ph-empty                text when no placeholder matches
 *   data-ph-unknown              sentence before the unknown placeholders
 *   data-ph-count                hit count announcement, `#` = number
 * Fields: every input[type=text|url|search] and every textarea with [data-preview-field].
 *
 * Accessibility: input gets role="combobox" (aria-expanded, aria-controls, aria-activedescendant);
 * HTML-ARIA forbids another role on textarea, so it keeps "textbox" with
 * aria-autocomplete/aria-activedescendant; a live region announces the hit count.
 *
 * The pure logic (tokenAt, filter, unknownIn, apply) is testable without DOM:
 * src/test/js/placeholder-picker.test.js (node --test).
 */
(function (root) {
    'use strict';

    // Same as TOKEN in TemplateRenderer.kt.
    var TOKEN = /\{([a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)*)\}/g;
    var NAME_CHAR = /[A-Za-z0-9_.]/;

    /**
     * The placeholder containing the caret: `{` before the caret with only name characters between.
     * Returns {start, end, query}; end includes the rest of the name and a following `}`.
     */
    function tokenAt(text, caret) {
        var i = caret;
        while (i > 0 && NAME_CHAR.test(text.charAt(i - 1))) i--;
        if (i === 0 || text.charAt(i - 1) !== '{') return null;
        var start = i - 1;
        var end = caret;
        while (end < text.length && NAME_CHAR.test(text.charAt(end))) end++;
        if (text.charAt(end) === '}') end++;
        return { start: start, end: end, query: text.slice(i, caret) };
    }

    /** Matches for [query]: name prefix first, then name substring, then description. */
    function filter(list, query) {
        var q = (query || '').toLowerCase();
        if (!q) return list.slice();
        var starts = [], contains = [], described = [];
        list.forEach(function (p) {
            var name = p.name.toLowerCase();
            if (name.indexOf(q) === 0) starts.push(p);
            else if (name.indexOf(q) >= 0) contains.push(p);
            else if ((p.description || '').toLowerCase().indexOf(q) >= 0) described.push(p);
        });
        return starts.concat(contains, described);
    }

    /** Placeholders in [text] not in [allowed], once each, in order of appearance. */
    function unknownIn(text, allowed) {
        var seen = Object.create(null);
        var out = [];
        var m;
        TOKEN.lastIndex = 0;
        while ((m = TOKEN.exec(text)) !== null) {
            var name = m[1];
            if (allowed.indexOf(name) < 0 && !seen[name]) {
                seen[name] = true;
                out.push(name);
            }
        }
        return out;
    }

    /** Puts `{name}` at [range] (start/end) in [text]; returns the new text and the caret after it. */
    function apply(text, range, name) {
        var token = '{' + name + '}';
        return { text: text.slice(0, range.start) + token + text.slice(range.end), caret: range.start + token.length };
    }

    var logic = { tokenAt: tokenAt, filter: filter, unknownIn: unknownIn, apply: apply };
    if (typeof module === 'object' && module.exports) module.exports = logic;
    if (typeof document === 'undefined') return;

    // ── UI ──────────────────────────────────────────────────────────────────────────────────

    var uid = 0;

    /** Caret pixel position, measured with a hidden mirror element of the same metrics. */
    var MIRROR_PROPS = ['boxSizing', 'width', 'height', 'overflowX', 'overflowY', 'borderTopWidth', 'borderRightWidth',
        'borderBottomWidth', 'borderLeftWidth', 'paddingTop', 'paddingRight', 'paddingBottom', 'paddingLeft',
        'fontStyle', 'fontVariant', 'fontWeight', 'fontStretch', 'fontSize', 'lineHeight', 'fontFamily',
        'textAlign', 'textTransform', 'textIndent', 'letterSpacing', 'wordSpacing', 'tabSize'];

    function caretOffset(field, position) {
        var isInput = field.nodeName === 'INPUT';
        var mirror = document.createElement('div');
        var style = mirror.style;
        var computed = window.getComputedStyle(field);
        MIRROR_PROPS.forEach(function (prop) { style[prop] = computed[prop]; });
        style.position = 'absolute';
        style.visibility = 'hidden';
        style.top = '0';
        style.left = '-9999px';
        style.whiteSpace = isInput ? 'pre' : 'pre-wrap';
        style.wordWrap = isInput ? 'normal' : 'break-word';
        if (isInput) style.height = 'auto';
        mirror.textContent = field.value.slice(0, position);
        var mark = document.createElement('span');
        mark.textContent = field.value.slice(position) || '.';
        mirror.appendChild(mark);
        document.body.appendChild(mirror);
        var offset = {
            left: mark.offsetLeft + parseInt(computed.borderLeftWidth, 10) - field.scrollLeft,
            top: mark.offsetTop + parseInt(computed.borderTopWidth, 10) - field.scrollTop,
            height: parseInt(computed.lineHeight, 10) || parseInt(computed.fontSize, 10) * 1.3,
        };
        document.body.removeChild(mirror);
        return offset;
    }

    function initForm(form) {
        var list;
        try {
            list = JSON.parse(form.dataset.placeholders || '[]');
        } catch (e) {
            return;
        }
        if (!list.length) return;
        var names = list.map(function (p) { return p.name; });
        var texts = {
            insert: form.dataset.phInsert || 'Platzhalter einfügen',
            list: form.dataset.phList || 'Platzhalter',
            sample: form.dataset.phSample || 'Beispiel',
            empty: form.dataset.phEmpty || 'Kein passender Platzhalter',
            unknown: form.dataset.phUnknown || 'Unbekannte Platzhalter:',
            count: form.dataset.phCount || '# Platzhalter',
        };

        var popup = document.createElement('div');
        popup.className = 'ph-popup';
        popup.hidden = true;
        var listbox = document.createElement('ul');
        listbox.className = 'ph-list';
        listbox.id = 'ph-list-' + (++uid);
        listbox.setAttribute('role', 'listbox');
        listbox.setAttribute('aria-label', texts.list);
        var empty = document.createElement('p');
        empty.className = 'ph-empty t-meta t-muted';
        empty.textContent = texts.empty;
        empty.hidden = true;
        popup.appendChild(listbox);
        popup.appendChild(empty);
        document.body.appendChild(popup);

        var status = document.createElement('div');
        status.className = 'sr-only';
        status.setAttribute('role', 'status');
        status.setAttribute('aria-live', 'polite');
        form.appendChild(status);

        var state = { field: null, range: null, matches: [], active: -1 };

        function isOpen() { return !popup.hidden; }

        function optionId(index) { return listbox.id + '-' + index; }

        function setExpanded(field, open) {
            if (field.getAttribute('role') === 'combobox') field.setAttribute('aria-expanded', open ? 'true' : 'false');
            var button = field.__phButton;
            if (button) button.setAttribute('aria-expanded', open ? 'true' : 'false');
        }

        function close() {
            if (!state.field) return;
            popup.hidden = true;
            setExpanded(state.field, false);
            state.field.removeAttribute('aria-activedescendant');
            state.field = null;
            state.range = null;
            state.active = -1;
        }

        function renderList() {
            listbox.textContent = '';
            state.matches.forEach(function (p, index) {
                var li = document.createElement('li');
                li.id = optionId(index);
                li.className = 'ph-option';
                li.setAttribute('role', 'option');
                li.setAttribute('aria-selected', index === state.active ? 'true' : 'false');
                li.dataset.index = String(index);
                var token = document.createElement('code');
                token.className = 'ph-token';
                token.textContent = '{' + p.name + '}';
                var desc = document.createElement('span');
                desc.className = 'ph-desc';
                desc.textContent = p.description || '';
                li.appendChild(token);
                li.appendChild(desc);
                if (p.sample) {
                    var sample = document.createElement('span');
                    sample.className = 'ph-sample';
                    sample.textContent = texts.sample + ': ' + p.sample;
                    li.appendChild(sample);
                }
                listbox.appendChild(li);
            });
            empty.hidden = state.matches.length > 0;
            listbox.hidden = state.matches.length === 0;
            status.textContent = texts.count.replace('#', String(state.matches.length));
            highlight();
        }

        function highlight() {
            Array.prototype.forEach.call(listbox.children, function (li, index) {
                var on = index === state.active;
                li.classList.toggle('is-active', on);
                li.setAttribute('aria-selected', on ? 'true' : 'false');
                if (on) li.scrollIntoView({ block: 'nearest' });
            });
            if (!state.field) return;
            if (state.active >= 0) state.field.setAttribute('aria-activedescendant', optionId(state.active));
            else state.field.removeAttribute('aria-activedescendant');
        }

        function position(field, at) {
            var rect = field.getBoundingClientRect();
            var narrow = window.innerWidth < 600;
            var width = Math.min(narrow ? rect.width : 420, window.innerWidth - 16);
            var left, top;
            if (narrow) {
                left = rect.left;
                top = rect.bottom + 4;
            } else {
                var caret = caretOffset(field, at);
                left = rect.left + caret.left;
                top = rect.top + caret.top + caret.height + 2;
                if (top > rect.bottom + 2 || top < rect.top) top = rect.bottom + 4;
            }
            left = Math.max(8, Math.min(left, window.innerWidth - width - 8));
            popup.style.width = width + 'px';
            popup.style.left = (left + window.scrollX) + 'px';
            popup.style.top = (top + window.scrollY) + 'px';
            popup.classList.remove('ph-popup--above');
            // No room below: open above the field.
            var height = popup.offsetHeight;
            if (top + height > window.innerHeight - 8 && rect.top - height - 4 > 8) {
                popup.style.top = (rect.top - height - 4 + window.scrollY) + 'px';
                popup.classList.add('ph-popup--above');
            }
        }

        /** Opens or updates the list for [field]; [range] is replaced on choice, [query] filters. */
        function show(field, range, query) {
            if (state.field && state.field !== field) close();
            state.field = field;
            state.range = range;
            state.matches = filter(list, query);
            state.active = state.matches.length ? 0 : -1;
            renderList();
            popup.hidden = false;
            setExpanded(field, true);
            position(field, range.start);
        }

        /** After input: update the list while the caret is inside a `{…}`. */
        function follow(field, opening) {
            var token = tokenAt(field.value, field.selectionStart);
            if (!token || field.selectionStart !== field.selectionEnd) {
                if (state.field === field) close();
                return;
            }
            if (opening || state.field === field) show(field, token, token.query);
        }

        function openFromButton(field) {
            field.focus();
            var start = field.selectionStart, end = field.selectionEnd;
            var token = start === end ? tokenAt(field.value, start) : null;
            show(field, token || { start: start, end: end }, token ? token.query : '');
        }

        function choose(index) {
            var field = state.field;
            var p = state.matches[index];
            if (!field || !p) return;
            var result = apply(field.value, state.range, p.name);
            close();
            field.value = result.text;
            field.focus();
            field.setSelectionRange(result.caret, result.caret);
            // The preview (discord-preview.js) and the hint listen to `input`.
            field.dispatchEvent(new Event('input', { bubbles: true }));
        }

        function checkUnknown(field) {
            var hint = field.__phHint;
            var unknown = unknownIn(field.value, names);
            if (!unknown.length) {
                hint.hidden = true;
                hint.textContent = '';
                field.removeAttribute('aria-invalid');
                return;
            }
            hint.textContent = texts.unknown + ' ' + unknown.map(function (n) { return '{' + n + '}'; }).join(', ');
            hint.hidden = false;
            field.setAttribute('aria-invalid', 'true');
        }

        var fields = form.querySelectorAll('textarea[data-preview-field], input[data-preview-field]');
        Array.prototype.forEach.call(fields, function (field) {
            if (field.nodeName === 'INPUT' && ['text', 'url', 'search'].indexOf(field.type) < 0) return;
            var group = field.closest('.form-group') || field.parentNode;

            if (field.nodeName === 'INPUT') {
                field.setAttribute('role', 'combobox');
                field.setAttribute('aria-expanded', 'false');
            }
            field.setAttribute('aria-autocomplete', 'list');
            field.setAttribute('aria-controls', listbox.id);
            field.setAttribute('autocomplete', 'off');

            var hint = document.createElement('p');
            hint.className = 't-meta dc-hint ph-unknown';
            hint.id = 'ph-unknown-' + (++uid);
            hint.hidden = true;
            field.__phHint = hint;
            var described = field.getAttribute('aria-describedby');
            field.setAttribute('aria-describedby', (described ? described + ' ' : '') + hint.id);

            var button = document.createElement('button');
            button.type = 'button';
            button.className = 'btn btn-sm ph-insert';
            button.textContent = texts.insert;
            button.setAttribute('aria-haspopup', 'listbox');
            button.setAttribute('aria-expanded', 'false');
            button.setAttribute('aria-controls', listbox.id);
            var label = field.id ? form.querySelector('label[for="' + field.id + '"]') : null;
            if (label) {
                if (!label.id) label.id = 'ph-label-' + (++uid);
                button.id = 'ph-btn-' + (++uid);
                button.setAttribute('aria-labelledby', button.id + ' ' + label.id);
            }
            button.addEventListener('mousedown', function (event) { event.preventDefault(); });
            button.addEventListener('click', function () {
                if (state.field === field) close(); else openFromButton(field);
            });
            field.__phButton = button;

            var bar = document.createElement('div');
            bar.className = 'ph-bar';
            bar.appendChild(button);
            field.insertAdjacentElement('afterend', bar);
            bar.insertAdjacentElement('afterend', hint);

            field.addEventListener('input', function (event) {
                checkUnknown(field);
                follow(field, event.inputType === 'insertText' && event.data === '{');
            });
            field.addEventListener('keydown', function (event) {
                if (event.key === ' ' && event.ctrlKey) {
                    event.preventDefault();
                    openFromButton(field);
                    return;
                }
                if (state.field !== field || !isOpen()) return;
                var count = state.matches.length;
                switch (event.key) {
                    case 'ArrowDown':
                        event.preventDefault();
                        if (count) { state.active = (state.active + 1) % count; highlight(); }
                        break;
                    case 'ArrowUp':
                        event.preventDefault();
                        if (count) { state.active = (state.active - 1 + count) % count; highlight(); }
                        break;
                    case 'Enter':
                    case 'Tab':
                        if (state.active >= 0) {
                            event.preventDefault();
                            choose(state.active);
                        } else {
                            close();
                        }
                        break;
                    case 'Escape':
                        event.preventDefault();
                        event.stopPropagation();
                        close();
                        break;
                    default:
                }
            });
            // Arrow keys or a click move the caret without an `input` event.
            field.addEventListener('keyup', function (event) {
                if (state.field === field && (event.key === 'ArrowLeft' || event.key === 'ArrowRight' || event.key === 'Home' || event.key === 'End')) follow(field, false);
            });
            field.addEventListener('click', function () { if (state.field === field) follow(field, false); });
            field.addEventListener('blur', function () { if (state.field === field) close(); });
            checkUnknown(field);
        });

        // Focus stays in the field (mousedown); selection happens on click (also touch).
        popup.addEventListener('mousedown', function (event) { event.preventDefault(); });
        listbox.addEventListener('click', function (event) {
            var li = event.target.closest('.ph-option');
            if (li) choose(parseInt(li.dataset.index, 10));
        });
        document.addEventListener('mousedown', function (event) {
            if (!isOpen() || popup.contains(event.target) || event.target === state.field) return;
            if (state.field && event.target === state.field.__phButton) return;
            close();
        });
        window.addEventListener('resize', function () { if (state.field) position(state.field, state.range.start); });
        window.addEventListener('scroll', function () { if (state.field) position(state.field, state.range.start); }, true);
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('form[data-placeholders]').forEach(initForm);
    });

    root.PlaceholderPicker = logic;
})(typeof window !== 'undefined' ? window : globalThis);
