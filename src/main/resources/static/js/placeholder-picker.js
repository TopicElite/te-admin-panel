/*
 * Platzhalter-Auswahl für Vorlagenfelder (settings/discord-template.html).
 *
 * Tippt man `{` in ein Textfeld des Formulars, öffnet sich an der Schreibmarke die Liste der
 * Platzhalter, die diese Nachrichtenart kennt. Weitertippen filtert, Pfeiltasten wählen, Enter/Tab
 * fügt `{name}` ein, Esc schließt, Klick geht auch. Steht die Marke schon in einem `{…}`, wird dieser
 * Teil ersetzt. Ein Knopf „Platzhalter einfügen“ je Feld öffnet dieselbe Liste (Maus, Touch);
 * Strg+Leertaste ebenso. Unbekannte Platzhalter zeigt ein Hinweis unter dem Feld schon beim Tippen
 * (die Prüfung beim Speichern bleibt, TemplateRenderer.problems).
 *
 * Verdrahtung über Data-Attribute am Formular, kein Inline-Skript:
 *   [data-placeholders]          JSON-Liste [{name, description, sample}] aus TemplateKind.placeholders
 *                                (DiscordTemplateController) — dieselbe Quelle wie die Prüfung
 *   data-ph-insert               Beschriftung des Knopfs
 *   data-ph-list                 Name der Liste für Screenreader
 *   data-ph-sample               Wort vor dem Beispielwert
 *   data-ph-empty                Text, wenn kein Platzhalter passt
 *   data-ph-unknown              Satz vor den unbekannten Platzhaltern
 *   data-ph-count                Ansage der Trefferzahl, `#` = Zahl
 * Felder: jedes input[type=text|url|search] ohne type und jede textarea mit [data-preview-field].
 *
 * Barrierefreiheit: input bekommt role="combobox" (aria-expanded, aria-controls,
 * aria-activedescendant); textarea darf laut HTML-ARIA keine andere Rolle tragen und behält
 * „textbox“ mit aria-autocomplete/aria-activedescendant; die Trefferzahl sagt eine Live-Region an.
 *
 * Die reine Logik (tokenAt, filter, unknownIn, apply) ist ohne DOM testbar:
 * src/test/js/placeholder-picker.test.js (node --test, läuft in der CI).
 */
(function (root) {
    'use strict';

    // Wie TOKEN in TemplateRenderer.kt.
    var TOKEN = /\{([a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)*)\}/g;
    var NAME_CHAR = /[A-Za-z0-9_.]/;

    /**
     * Der Platzhalter, in dem die Marke steht: `{` vor der Marke, dazwischen nur Namenszeichen.
     * Liefert {start, end, query}; end schließt den Rest des Namens und ein `}` dahinter ein.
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

    /** Treffer für [query]: erst Namen, die so beginnen, dann Namen, die es enthalten, dann Beschreibungen. */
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

    /** Platzhalter in [text], die nicht in [allowed] stehen, je einmal in der Reihenfolge des Auftretens. */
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

    /** Setzt `{name}` an [range] (start/end) in [text]; liefert neuen Text und die Marke dahinter. */
    function apply(text, range, name) {
        var token = '{' + name + '}';
        return { text: text.slice(0, range.start) + token + text.slice(range.end), caret: range.start + token.length };
    }

    var logic = { tokenAt: tokenAt, filter: filter, unknownIn: unknownIn, apply: apply };
    if (typeof module === 'object' && module.exports) module.exports = logic;
    if (typeof document === 'undefined') return;

    // ── Oberfläche ──────────────────────────────────────────────────────────────────────────

    var uid = 0;

    /** Pixel-Lage der Marke im Feld über ein unsichtbares Spiegel-Element mit denselben Maßen. */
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
            // Kein Platz nach unten: über dem Feld öffnen.
            var height = popup.offsetHeight;
            if (top + height > window.innerHeight - 8 && rect.top - height - 4 > 8) {
                popup.style.top = (rect.top - height - 4 + window.scrollY) + 'px';
                popup.classList.add('ph-popup--above');
            }
        }

        /** Öffnet bzw. aktualisiert die Liste für [field]; [range] ersetzt den Text, [query] filtert. */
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

        /** Nach einer Eingabe: Liste anpassen, solange die Marke in einem `{…}` steht. */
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
            // Vorschau (discord-preview.js) und Hinweis hören auf `input`.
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
            // Pfeil links/rechts oder Klick verschieben die Marke ohne `input`.
            field.addEventListener('keyup', function (event) {
                if (state.field === field && (event.key === 'ArrowLeft' || event.key === 'ArrowRight' || event.key === 'Home' || event.key === 'End')) follow(field, false);
            });
            field.addEventListener('click', function () { if (state.field === field) follow(field, false); });
            field.addEventListener('blur', function () { if (state.field === field) close(); });
            checkUnknown(field);
        });

        // Klick in die Liste: Fokus bleibt im Feld (mousedown), Auswahl beim click (auch Touch).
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
