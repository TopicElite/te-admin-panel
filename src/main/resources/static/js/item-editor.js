/*
 * Items page (inventory/items.html): consume field defaults, smoking section
 * (devcore_smoke: show/hide, labels, defaults) and per-item drafts in the tab.
 *
 * Must load AFTER lua-editor.js: both start on DOMContentLoaded, and the CodeMirror instances
 * (textarea._cm) must exist before values are read or written here.
 * toggleConsume()/toggleDevcore() come from the page's inline script.
 *
 * Markup contract:
 *   #consumeDefaults        data-food-status|prop|anim, data-drink-status|prop|anim (ConsumeDefaults.kt)
 *   [data-status-percent]   percent field without name, value = id of the hidden raw field (with name);
 *                           [data-status-raw-hint="<id>"] shows "equals <raw>"
 *   #smokeDefaults          data-presets = JSON per type/category (SmokeDefaults.kt)
 *   #smoke-category/-type   selects; [data-smoke-show="TOKEN …"] shows when the category OR
 *                           (for smoking items) the type matches a token; [data-smoke-label-TOKEN]
 *                           swaps the text, [data-smoke-field] gets default + placeholder
 *   textarea._invRows       row editor (inventory-rows.js), rebuilt on restore
 *   #itemsPageConfig        data-saved-item-id (set only right after a successful save)
 *   form[data-item-draft]   data-item-id; the editor. Image upload and create modal are deliberately excluded
 *   [data-draft-hint]       hint with [data-draft-text] and [data-draft-discard]; texts from
 *                           data-restored-label/data-discard-label, set only while visible
 *   .fl-item[data-item-id]  containing .item-draft-dot (data-unsaved-label: text, set only with a draft)
 */
(function () {
    'use strict';

    var PREFIX = 'te.itemDraft:';

    // ── sessionStorage: every access can throw (private mode, quota, policy) ──
    function storage() {
        try { return window.sessionStorage; } catch (e) { return null; }
    }
    function sGet(k) {
        var s = storage();
        if (!s) return null;
        try { return s.getItem(k); } catch (e) { return null; }
    }
    function sSet(k, v) {
        var s = storage();
        if (!s) return;
        try { s.setItem(k, v); } catch (e) { /* full/blocked: the draft is lost, the page keeps working */ }
    }
    function sDel(k) {
        var s = storage();
        if (!s) return;
        try { s.removeItem(k); } catch (e) { /* ignore */ }
    }
    function draftKeys() {
        var s = storage(), out = [];
        if (!s) return out;
        try {
            for (var i = 0; i < s.length; i++) {
                var k = s.key(i);
                if (k && k.indexOf(PREFIX) === 0) out.push(k);
            }
        } catch (e) { /* ignore */ }
        return out;
    }
    function readDraft(key) {
        var raw = sGet(key);
        if (!raw) return null;
        try {
            var d = JSON.parse(raw);
            return d && d.values ? d : null;
        } catch (e) { return null; }
    }

    function isReload() {
        try {
            var nav = performance.getEntriesByType('navigation')[0];
            return !!nav && nav.type === 'reload';
        } catch (e) { return false; }
    }

    function fieldsOf(form) {
        return Array.prototype.filter.call(form.elements, function (el) {
            return el.name && el.type !== 'hidden' && el.type !== 'submit'
                && el.type !== 'button' && el.type !== 'file';
        });
    }
    function readField(el) {
        if (el.type === 'checkbox') return el.checked;
        if (el._cm) return el._cm.getValue();
        return el.value;
    }
    function writeField(el, v) {
        if (el.type === 'checkbox') { el.checked = !!v; return; }
        var s = v == null ? '' : String(v);
        if (el._cm) { if (el._cm.getValue() !== s) el._cm.setValue(s); return; }
        if (el._invRows) { el._invRows.set(s); return; }
        el.value = s;
    }
    function snapshot(form) {
        var o = {};
        fieldsOf(form).forEach(function (el) { o[el.name] = readField(el); });
        return o;
    }
    function sameValues(a, b) {
        var k;
        for (k in a) if (Object.prototype.hasOwnProperty.call(a, k) && a[k] !== b[k]) return false;
        for (k in b) if (Object.prototype.hasOwnProperty.call(b, k) && a[k] !== b[k]) return false;
        return true;
    }
    function refreshSections() {
        if (typeof window.toggleConsume === 'function') window.toggleConsume();
        if (typeof window.toggleDevcore === 'function') window.toggleDevcore();
        if (typeof window.toggleSmoke === 'function') window.toggleSmoke();
    }

    // The text comes only with a draft: a hidden dot that carried it anyway was read as "Unsaved
    // changes" on every item by anything that reads the page text (screen reader tools, tests).
    function setDot(id, on) {
        var item = document.querySelector('.fl-item[data-item-id="' + id + '"]');
        var dot = item && item.querySelector('.item-draft-dot');
        if (!dot) return;
        dot.hidden = !on;
        var label = on ? (dot.getAttribute('data-unsaved-label') || '') : '';
        dot.textContent = '';
        if (label) {
            var text = document.createElement('span');
            text.className = 'sr-only';
            text.textContent = label;
            dot.appendChild(text);
            dot.title = label;
        } else {
            dot.removeAttribute('title');
        }
    }

    // ── Drafts ──
    function initDrafts() {
        // F5 means "server state, please": drop all drafts of the tab before restoring anything.
        if (isReload()) draftKeys().forEach(sDel);

        // A successful save finishes the draft. On an error flash the attribute is missing, so the
        // draft stays and the input comes back.
        var pageCfg = document.getElementById('itemsPageConfig');
        var savedId = pageCfg && pageCfg.dataset.savedItemId;
        if (savedId) sDel(PREFIX + savedId);

        // Drop drafts of deleted items.
        var items = document.querySelectorAll('.fl-item[data-item-id]');
        var known = {};
        Array.prototype.forEach.call(items, function (a) { known[a.dataset.itemId] = true; });
        draftKeys().forEach(function (k) {
            var id = k.substring(PREFIX.length);
            if (items.length && !known[id]) { sDel(k); return; }
            setDot(id, true);
        });

        var form = document.querySelector('form[data-item-draft]');
        if (!form || !form.dataset.itemId) return null;

        var id = form.dataset.itemId;
        var key = PREFIX + id;
        var hint = document.querySelector('[data-draft-hint]');
        function showHint(on) {
            if (!hint) return;
            hint.hidden = !on;
            var text = hint.querySelector('[data-draft-text]');
            var button = hint.querySelector('[data-draft-discard]');
            if (text) text.textContent = on ? (hint.getAttribute('data-restored-label') || '') : '';
            if (button) button.textContent = on ? (hint.getAttribute('data-discard-label') || '') : '';
        }
        var baseline = snapshot(form);   // server state of this page load
        var applying = false;

        function capture() {
            if (applying) return;
            var now = snapshot(form);
            if (sameValues(now, baseline)) {
                sDel(key);
                setDot(id, false);
                showHint(false);
            } else {
                // base = server state when the draft started: restoring only writes back the
                // fields the user changed.
                sSet(key, JSON.stringify({ base: baseline, values: now, savedAt: Date.now() }));
                setDot(id, true);
            }
        }

        var draft = readDraft(key);
        if (draft) {
            applying = true;
            fieldsOf(form).forEach(function (el) {
                if (!Object.prototype.hasOwnProperty.call(draft.values, el.name)) return;
                var changedByUser = !draft.base || draft.base[el.name] !== draft.values[el.name];
                if (changedByUser) writeField(el, draft.values[el.name]);
            });
            applying = false;
            refreshSections();
            if (sameValues(snapshot(form), baseline)) {
                sDel(key);
                setDot(id, false);
            } else {
                capture();   // rebase the draft onto the current server state
                showHint(true);
            }
        }

        form.addEventListener('input', capture);
        form.addEventListener('change', capture);
        fieldsOf(form).forEach(function (el) {
            if (el._cm) el._cm.on('change', capture);
        });

        var api = { capture: capture, onDiscard: null };

        var discard = hint && hint.querySelector('[data-draft-discard]');
        if (discard) {
            discard.addEventListener('click', function () {
                // Deliberately NO reload: Chromium reports loading the same URL as navigation type
                // "reload", which would drop the drafts of ALL items above.
                applying = true;
                fieldsOf(form).forEach(function (el) {
                    if (Object.prototype.hasOwnProperty.call(baseline, el.name)) writeField(el, baseline[el.name]);
                });
                applying = false;
                refreshSections();
                sDel(key);
                setDot(id, false);
                showHint(false);
                if (api.onDiscard) api.onDiscard();
            });
        }
        return api;
    }

    // ── Hunger/thirst shown in percent; the raw value is stored (esx_status Config.StatusMax) ──
    var STATUS_MAX = 1000000;

    function initStatusPercent(drafts) {
        var syncs = [];
        Array.prototype.forEach.call(document.querySelectorAll('[data-status-percent]'), function (pct) {
            var raw = document.getElementById(pct.dataset.statusPercent);
            if (!raw) return;
            var hint = document.querySelector('[data-status-raw-hint="' + raw.id + '"]');

            function showHint() {
                if (!hint) return;
                var v = raw.value.trim();
                hint.textContent = v === '' ? '' : TEI18n.t('js.inventory.status.equals', v);
                hint.hidden = v === '';
            }
            function fromRaw() {
                var v = raw.value.trim();
                var n = Number(v);
                pct.value = v === '' || !isFinite(n) ? '' : String(Math.round(n / STATUS_MAX * 1000) / 10);
                showHint();
            }
            pct.addEventListener('input', function () {
                var v = pct.value.trim();
                var n = Number(v);
                raw.value = v === '' || !isFinite(n) ? '' : String(Math.round(n * STATUS_MAX / 100));
                showHint();
            });
            fromRaw();
            syncs.push(fromRaw);
        });

        function syncAll() { syncs.forEach(function (f) { f(); }); }
        if (drafts) {
            var prev = drafts.onDiscard;
            drafts.onDiscard = function () { if (prev) prev(); syncAll(); };
        }
        return syncAll;
    }

    // ── Food/drink defaults ──
    function initConsumeDefaults(drafts, syncStatus) {
        var cfg = document.getElementById('consumeDefaults');
        var toggle = document.getElementById('consumableToggle');
        var typeSel = document.getElementById('consume-type');
        var status = document.getElementById('consume-status');
        var prop = document.getElementById('consume-prop');
        var anim = document.getElementById('consume-anim-override');
        var form = toggle && toggle.form;
        var remove = form && form.querySelector('input[name="consumeRemove"]');
        // The anim override only exists with esx_basicneeds (CONSUME_ANIM); without it there is nothing to fill.
        if (!cfg || !toggle || !typeSel || !status || !prop) return;

        var presets = {
            FOOD: { status: cfg.dataset.foodStatus || '', prop: cfg.dataset.foodProp || '', anim: cfg.dataset.foodAnim || '' },
            DRINK: { status: cfg.dataset.drinkStatus || '', prop: cfg.dataset.drinkProp || '', anim: cfg.dataset.drinkAnim || '' },
        };

        function norm(s) { return (s == null ? '' : String(s)).replace(/\r\n?/g, '\n').trim(); }
        function animValue() { return !anim ? '' : anim._cm ? anim._cm.getValue() : anim.value; }
        function setAnim(v) { if (!anim) return; if (anim._cm) anim._cm.setValue(v); else anim.value = v; }

        // Only empty fields, or fields still holding exactly the other type's default.
        function fill(type, previousType) {
            var p = presets[type];
            if (!p) return;
            var old = previousType && previousType !== type ? presets[previousType] : null;
            function replaceable(cur, oldVal) {
                var c = norm(cur);
                return c === '' || (old !== null && c === norm(oldVal));
            }
            if (replaceable(status.value, old && old.status)) {
                status.value = p.status;
                if (syncStatus) syncStatus();
            }
            if (replaceable(prop.value, old && old.prop)) prop.value = p.prop;
            if (replaceable(animValue(), old && old.anim)) setAnim(p.anim);
        }

        var lastType = typeSel.value;

        toggle.addEventListener('change', function () {
            if (!toggle.checked) return;
            // Never configured: "remove after use" is part of the default. A checkbox has no "empty",
            // so only in this case; otherwise a deliberate choice stays.
            var untouched = norm(status.value) === '' && norm(prop.value) === '' && norm(animValue()) === '';
            fill(typeSel.value, null);
            if (untouched && remove) remove.checked = true;
            lastType = typeSel.value;
            if (drafts) drafts.capture();
        });

        typeSel.addEventListener('change', function () {
            if (toggle.checked) fill(typeSel.value, lastType);
            lastType = typeSel.value;
            if (drafts) drafts.capture();
        });

        if (drafts) {
            var prev = drafts.onDiscard;
            drafts.onDiscard = function () { if (prev) prev(); lastType = typeSel.value; };
        }
    }

    // ── Smoking (devcore_smoke) ──
    var smokePresets = null;
    function presetsSmoke() {
        if (smokePresets) return smokePresets;
        var cfg = document.getElementById('smokeDefaults');
        try { smokePresets = JSON.parse((cfg && cfg.dataset.presets) || '{}'); } catch (e) { smokePresets = {}; }
        return smokePresets;
    }
    /** Preset key: the type for smoking items, otherwise the category. */
    function smokeKey() {
        var cat = document.getElementById('smoke-category');
        var type = document.getElementById('smoke-type');
        if (!cat || !cat.value) return '';
        return cat.value === 'SMOKING_ITEM' ? ((type && type.value) || 'NEED_LIGHTER') : cat.value;
    }
    /** Preset name in the page language; without a translation the label from SmokeDefaults.kt. */
    function presetName(key, preset) {
        var k = 'js.inventory.smoke.preset.' + String(key || '').toLowerCase().replace(/_/g, '-');
        var name = TEI18n.t(k);
        return name === k ? preset.label : name;
    }

    // Global: refreshSections() and draft restore call it.
    window.toggleSmoke = function () {
        var section = document.getElementById('smokeSection');
        var cat = document.getElementById('smoke-category');
        if (!section || !cat) return;
        var category = cat.value;
        var key = smokeKey();
        section.hidden = !category;
        var typeBox = document.querySelector('[data-smoke-show="SMOKING_ITEM"]');
        if (typeBox && !section.contains(typeBox)) typeBox.hidden = category !== 'SMOKING_ITEM';
        if (!category) return;

        section.querySelectorAll('[data-smoke-show]').forEach(function (el) {
            var tokens = el.getAttribute('data-smoke-show').split(/\s+/);
            el.hidden = tokens.indexOf(category) < 0 && tokens.indexOf(key) < 0;
        });
        // getAttribute, not dataset: HTML lowercases attribute names, VAPE-PUFF would break in dataset
        section.querySelectorAll('[data-smoke-label-default]').forEach(function (el) {
            el.textContent = el.getAttribute('data-smoke-label-' + key)
                || el.getAttribute('data-smoke-label-' + category)
                || el.getAttribute('data-smoke-label-default');
        });

        var p = presetsSmoke()[key] || {};
        section.querySelectorAll('[data-smoke-field]').forEach(function (el) {
            var v = p[el.dataset.smokeField];
            if (el.tagName === 'TEXTAREA') return;
            el.placeholder = (v === null || v === undefined || v === '') ? '' : TEI18n.t('js.inventory.smoke.default', v);
        });
        var hint = section.querySelector('[data-smoke-preset-hint]');
        if (hint) hint.textContent = p.source
            ? TEI18n.t('js.inventory.smoke.preset-hint', presetName(key, p), p.source)
            : '';
        section.querySelectorAll('.CodeMirror').forEach(function (el) { if (el.CodeMirror) el.CodeMirror.refresh(); });
    };

    function initSmoke(drafts) {
        var cat = document.getElementById('smoke-category');
        var type = document.getElementById('smoke-type');
        var section = document.getElementById('smokeSection');
        if (!cat || !type || !section) return;

        function norm(s) { return (s == null ? '' : String(s)).replace(/\r\n?/g, '\n').trim(); }
        function get(el) { return el._cm ? el._cm.getValue() : el.value; }
        function set(el, v) { if (el._cm) el._cm.setValue(v); else el.value = v; }

        // As for food/drink: only empty fields, or fields still holding exactly the previous
        // selection's preset (never a deliberate input then).
        function fill(key, previousKey) {
            var all = presetsSmoke();
            var p = all[key];
            if (!p) return;
            var old = previousKey && previousKey !== key ? all[previousKey] : null;
            section.querySelectorAll('[data-smoke-field]').forEach(function (el) {
                var f = el.dataset.smokeField;
                var v = p[f];
                var cur = norm(get(el));
                var replaceable = cur === '' || (old && old[f] != null && cur === norm(old[f]));
                if (!replaceable) return;
                set(el, v === null || v === undefined ? '' : String(v));
            });
        }

        var lastKey = smokeKey();
        function onChange() {
            var key = smokeKey();
            if (key) fill(key, lastKey);
            lastKey = key;
            window.toggleSmoke();
            if (drafts) drafts.capture();
        }
        cat.addEventListener('change', onChange);
        type.addEventListener('change', onChange);

        var insert = section.querySelector('[data-smoke-insert-preset]');
        var lua = document.getElementById('smoke-lua');
        if (insert && lua) insert.addEventListener('click', function () {
            var p = presetsSmoke()[smokeKey()];
            if (!p) return;
            function apply() {
                set(lua, p.lua);
                if (drafts) drafts.capture();
            }
            if (norm(get(lua)) === '' || norm(get(lua)) === norm(p.lua)) { apply(); return; }
            teConfirm({
                title: TEI18n.t('js.inventory.smoke.insert.title'),
                body: TEI18n.t('js.inventory.smoke.insert.body', presetName(smokeKey(), p)),
                confirmLabel: TEI18n.t('js.inventory.smoke.insert.confirm'),
            }).then(function (ok) { if (ok) apply(); });
        });

        if (drafts) {
            var prev = drafts.onDiscard;
            drafts.onDiscard = function () { if (prev) prev(); lastKey = smokeKey(); };
        }
    }

    document.addEventListener('DOMContentLoaded', function () {
        window.toggleSmoke();
        var drafts = initDrafts();          // first: may restore the type
        var syncStatus = initStatusPercent(drafts);
        initConsumeDefaults(drafts, syncStatus);        // then remembers the (restored) type
        initSmoke(drafts);                  // same for category/type
    });
})();
