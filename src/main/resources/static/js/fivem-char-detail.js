/* Character page (fivem/character-detail.html): inventory and vehicle storage grids, item removal,
   delete dialog, phone number dialogs, jobs and the bundle refund. Needs fivem-char-shared.js,
   modal.js and te-dialog.js. */

document.addEventListener('DOMContentLoaded', () => {
    const invGrid = document.getElementById('invGrid');
    const itemCount = buildSlotGrid(invGrid, 'inv-slot', INV_MIN_SLOTS);
    const meta = document.getElementById('invMeta');
    if (meta) meta.textContent = TEI18n.t('js.fivem.inv.items', itemCount);

    document.querySelectorAll('[id^="trunk-"]').forEach(el => buildSlotGrid(el, 'storage-item', STORAGE_MIN_SLOTS));
    document.querySelectorAll('[id^="glovebox-"]').forEach(el => buildSlotGrid(el, 'storage-item', STORAGE_MIN_SLOTS));

    initCharItemRemove();

    const deleteConfirmInput = document.getElementById('deleteCharConfirmName');
    if (deleteConfirmInput) deleteConfirmInput.addEventListener('input', updateDeleteCharSubmit);
});

/* ── Delete character ── */

/**
 * Plates preselected as "keep vehicle": those matching the whole pattern of the setting
 * characters.delete.keep-plate-pattern. Empty or invalid in JavaScript = nothing preselected.
 */
function keepPlateRegex() {
    const pattern = (document.getElementById('charConfig')?.dataset.keepPlatePattern || '').trim();
    if (!pattern) return null;
    try { return new RegExp('^(?:' + pattern + ')$'); } catch (_) { return null; }
}

function openDeleteCharModal() {
    const keep = keepPlateRegex();
    document.querySelectorAll('.keep-plate-cb').forEach(cb => {
        cb.checked = keep !== null && keep.test((cb.dataset.plate || '').trim());
    });
    const input = document.getElementById('deleteCharConfirmName');
    if (input) input.value = '';
    updateDeleteCharSubmit();
    openModal('deleteCharModal');
}

function updateDeleteCharSubmit() {
    const cfg = document.getElementById('charConfig');
    const submit = document.getElementById('deleteCharSubmit');
    const input = document.getElementById('deleteCharConfirmName');
    if (!cfg || !submit || !input) return;
    // repeated spaces count as one, otherwise a first name with a trailing space could never be confirmed
    const expected = teNormalizeConfirm(cfg.dataset.fullname);
    const typed = teNormalizeConfirm(input.value);
    // convenience only, the server checks the name again
    submit.disabled = (typed === '' || typed !== expected);
}

/* ── Phone: change number, remove phone (plain forms; the script fills the display and unlocks the typed
   confirmation) ── */

/** Pencil at the phone field: shows the current number and clears the input. */
function openPhoneModal(btn) {
    const current = (btn.dataset.phone || '').trim();
    const label = document.getElementById('phoneCurrentNumber');
    if (label) label.textContent = current || '—';
    const input = document.getElementById('phoneNewNumber');
    if (input) input.value = '';
    openModal('phoneModal');
}

/** Red cross at the phone field: remove the phone, typed confirmation reset. */
function openPhoneRemoveModal(btn) {
    const input = document.getElementById('phoneRemoveConfirm');
    if (input) {
        input.value = '';
        input.placeholder = (btn.dataset.phone || '').trim();
        input.dataset.expected = (btn.dataset.phone || '').trim();
    }
    updatePhoneRemoveSubmit();
    openModal('phoneRemoveModal');
}

function updatePhoneRemoveSubmit() {
    const submit = document.getElementById('phoneRemoveSubmit');
    const input = document.getElementById('phoneRemoveConfirm');
    if (!submit || !input) return;
    const expected = (input.dataset.expected || '').trim();
    // convenience only, the server checks the number again
    submit.disabled = (expected === '' || input.value.trim() !== expected);
}

/* ── Jobs (plain forms; the script only fills the selects) ── */

/** Empties the select and shows `text` as its only, empty option (loading, error, "choose a job first"). */
function setOnlyOption(select, text) {
    select.innerHTML = '';
    const opt = document.createElement('option');
    opt.value = '';
    opt.textContent = '— ' + text + ' —';
    select.appendChild(opt);
}

/** "+ Add job": empty form, job list loaded fresh. */
async function openJobAddModal() {
    const jobSelect = document.getElementById('jobSelect');
    if (!jobSelect) return;

    setOnlyOption(jobSelect, TEI18n.t('js.fivem.jobs.loading'));
    setOnlyOption(document.getElementById('gradeSelect'), TEI18n.t('js.fivem.jobs.choose-job-first'));

    try {
        const resp = await fetch('/fivem/api/jobs');
        const jobs = await resp.json();
        setOnlyOption(jobSelect, TEI18n.t('js.fivem.jobs.choose-job'));
        jobs.forEach(j => {
            const opt = document.createElement('option');
            opt.value = j.name;
            opt.textContent = j.label + ' (' + j.name + ')';
            jobSelect.appendChild(opt);
        });
    } catch (e) {
        setOnlyOption(jobSelect, TEI18n.t('js.fivem.jobs.load-error'));
    }

    openModal('jobModal');
}

/** "Grade" in a row of the job list: the job is fixed, only the grade is chosen. */
async function openJobGradeModal(btn) {
    const jobName = btn.dataset.job || '';
    const currentGrade = parseInt(btn.dataset.grade, 10);
    if (!jobName) return;

    document.getElementById('jobGradeJobName').value = jobName;
    document.getElementById('jobGradeJobLabel').value = jobName;

    await loadJobGrades(jobName, currentGrade, 'jobGradeSelect');
    openModal('jobGradeModal');
}

async function onJobSelectChange(jobName) {
    await loadJobGrades(jobName, -1);
}

/** Fills a grade select (default #gradeSelect) from /fivem/api/jobs/{name}/grades. */
async function loadJobGrades(jobName, selectedGrade, targetId) {
    const gradeSelect = document.getElementById(targetId || 'gradeSelect');
    if (!gradeSelect) return;
    setOnlyOption(gradeSelect, TEI18n.t('js.fivem.jobs.loading'));
    if (!jobName) { setOnlyOption(gradeSelect, TEI18n.t('js.fivem.jobs.choose-job-first')); return; }
    try {
        const resp = await fetch('/fivem/api/jobs/' + encodeURIComponent(jobName) + '/grades');
        const grades = await resp.json();
        gradeSelect.innerHTML = '';
        grades.forEach(g => {
            const opt = document.createElement('option');
            opt.value = g.grade;
            opt.textContent = TEI18n.t('js.fivem.jobs.grade-option', g.grade, g.label);
            if (g.grade === selectedGrade) opt.selected = true;
            gradeSelect.appendChild(opt);
        });
        // A grade missing in job_grades happens; offer the current value instead of silently jumping to 0.
        if (!gradeSelect.value && Number.isInteger(selectedGrade) && selectedGrade >= 0) {
            const opt = document.createElement('option');
            opt.value = selectedGrade;
            opt.textContent = TEI18n.t('js.fivem.jobs.grade-missing', selectedGrade);
            opt.selected = true;
            gradeSelect.appendChild(opt);
        }
        if (!gradeSelect.value && grades.length > 0) gradeSelect.value = grades[0].grade;
    } catch (e) {
        setOnlyOption(gradeSelect, TEI18n.t('js.fivem.jobs.load-error'));
    }
}

TEActions.register({
    openDeleteCharModal() { openDeleteCharModal(); },
    openPhoneModal(el) { openPhoneModal(el); },
    openPhoneRemoveModal(el) { openPhoneRemoveModal(el); },
    updatePhoneRemoveSubmit() { updatePhoneRemoveSubmit(); },
    openJobAddModal() { openJobAddModal(); },
    openJobGradeModal(el) { openJobGradeModal(el); },
    onJobSelectChange(el) { onJobSelectChange(el.value); },
});

/* ── Remove an item (only while the character is offline) ── */

function addRemoveIndicator(slot, onClick) {
    slot.style.cursor = 'pointer';
    slot.title = TEI18n.t('js.fivem.inv.click-to-remove');
    slot.classList.add('can-remove');
    const minus = document.createElement('span');
    minus.className = 'remove-indicator';
    minus.textContent = '−';
    slot.appendChild(minus);
    slot.addEventListener('click', onClick);
}

function initCharItemRemove() {
    const cfg = document.getElementById('charConfig');
    if (!cfg) return;
    const canRemove = cfg.dataset.canRemoveItem === 'true' && cfg.dataset.online !== 'true';
    if (!canRemove) return;

    document.querySelectorAll('#invGrid .inv-slot:not(.empty)').forEach(slot => {
        addRemoveIndicator(slot, () => openItemRemoveModal(
            parseInt(slot.dataset.slot, 10),
            slot.dataset.name,
            slot.dataset.label,
            parseInt(slot.dataset.count, 10)
        ));
    });
}

function openItemRemoveModal(slot, name, label, count) {
    document.getElementById('removeItemSlot').value = slot;
    document.getElementById('removeItemCount').value = count;
    document.getElementById('removeItemCount').max = count;
    document.getElementById('removeItemLabel').textContent = TEI18n.t('js.fivem.inv.remove-label', label, name, String(slot), String(count));
    openModal('removeItemModal');
}

/* ── Grant a bundle (refund) ──
   #bundleForm is a plain form. The script keeps the selection, writes it as JSON into the hidden field
   `items` and sets `data-te-confirm`, which te-dialog.js reads on submit; the server checks the limits
   again. Inside an IIFE so the page gets no further globals. */
(function () {
    const PICKER_LIMIT = 60;
    const CONFIRM_MAX_CHARS = 400;
    const selection = new Map();   // name -> { name, label, weight, count }
    let catalog = null;            // [{ name, label, weight }] from /fivem/api/bundle-items
    let loading = false;

    const byId = id => document.getElementById(id);
    const toInt = (value, fallback) => {
        const n = parseInt(value, 10);
        return Number.isFinite(n) ? n : fallback;
    };
    function limits() {
        const f = byId('bundleForm');
        return {
            maxItems: toInt(f && f.dataset.maxItems, 20),
            maxCount: toInt(f && f.dataset.maxCount, 10000),
            reasonMin: toInt(f && f.dataset.reasonMin, 10),
        };
    }

    // Item image with a placeholder instead of a gap when it does not load.
    function itemImage(name) {
        const frag = document.createDocumentFragment();
        const img = document.createElement('img');
        img.src = itemImageUrl(name);
        img.alt = '';
        img.loading = 'lazy';
        const fallback = document.createElement('span');
        fallback.className = 'bundle-img-fallback';
        fallback.textContent = '?';
        fallback.hidden = true;
        fallback.setAttribute('aria-hidden', 'true');
        img.addEventListener('error', () => {
            if (retryItemImageLowercase(img, name)) return;
            img.hidden = true;
            fallback.hidden = false;
        });
        frag.append(img, fallback);
        return frag;
    }

    function setPickerState(text, withRetry) {
        const el = byId('bundlePickerState');
        if (!el) return;
        el.textContent = text || '';
        if (withRetry) {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'btn btn-sm';
            btn.style.marginLeft = '8px';
            btn.dataset.bundleRetry = '';
            btn.textContent = TEI18n.t('js.fivem.bundle.retry');
            el.appendChild(btn);
        }
    }

    async function loadCatalog() {
        if (loading) return;
        loading = true;
        setPickerState(TEI18n.t('js.fivem.bundle.loading'));
        try {
            const resp = await fetch('/fivem/api/bundle-items', { headers: { Accept: 'application/json' } });
            if (!resp.ok) throw new Error('HTTP ' + resp.status);
            const data = await resp.json();
            if (!Array.isArray(data)) throw new Error('unreadable answer');
            catalog = data;
            renderPicker();
        } catch (e) {
            catalog = null;
            setPickerState(TEI18n.t('js.fivem.bundle.load-error'), true);
        } finally {
            loading = false;
        }
    }

    function renderPicker() {
        const grid = byId('bundlePicker');
        if (!grid || !catalog) return;
        const q = ((byId('bundleSearch') || {}).value || '').trim().toLowerCase();
        const hits = q
            ? catalog.filter(i => i.name.toLowerCase().includes(q) || (i.label || '').toLowerCase().includes(q))
            : catalog;
        grid.textContent = '';
        hits.slice(0, PICKER_LIMIT).forEach(item => {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'bundle-tile';
            btn.dataset.bundlePick = item.name;
            btn.setAttribute('aria-pressed', selection.has(item.name) ? 'true' : 'false');
            btn.title = (item.label || item.name) + ' (' + item.name + ')';
            btn.appendChild(itemImage(item.name));
            const label = document.createElement('span');
            label.className = 'bundle-tile-label';
            label.textContent = item.label || item.name;
            const name = document.createElement('span');
            name.className = 'bundle-tile-name';
            name.textContent = item.name;
            btn.append(label, name);
            grid.appendChild(btn);
        });
        if (hits.length === 0) setPickerState(TEI18n.t('js.fivem.bundle.no-hits'));
        else if (hits.length > PICKER_LIMIT) setPickerState(TEI18n.t('js.fivem.bundle.hits-limited', hits.length, PICKER_LIMIT));
        else setPickerState(TEI18n.t('js.fivem.bundle.hits', hits.length));
    }

    // Updates the visible tiles without re-rendering, which would lose the focus.
    function syncTiles() {
        document.querySelectorAll('#bundlePicker [data-bundle-pick]').forEach(tile => {
            tile.setAttribute('aria-pressed', selection.has(tile.dataset.bundlePick) ? 'true' : 'false');
        });
    }

    function toggle(name) {
        if (selection.has(name)) {
            selection.delete(name);
        } else {
            const item = catalog && catalog.find(i => i.name === name);
            if (!item) return;
            const { maxItems } = limits();
            if (selection.size >= maxItems) {
                setPickerState(TEI18n.t('js.fivem.bundle.too-many', maxItems));
                return;
            }
            selection.set(name, { name: item.name, label: item.label || item.name, weight: item.weight || 0, count: 1 });
        }
        syncTiles();
        renderSelection();
        update();
    }

    function renderSelection() {
        const list = byId('bundleSelection');
        if (!list) return;
        const { maxCount } = limits();
        list.textContent = '';
        if (selection.size === 0) {
            const empty = document.createElement('p');
            empty.className = 't-meta t-muted';
            empty.textContent = TEI18n.t('js.fivem.bundle.empty');
            list.appendChild(empty);
            return;
        }
        selection.forEach(entry => {
            const row = document.createElement('div');
            row.className = 'bundle-row';
            row.appendChild(itemImage(entry.name));

            const text = document.createElement('div');
            text.className = 'bundle-row-text';
            const label = document.createElement('div');
            label.textContent = entry.label;
            const name = document.createElement('div');
            name.className = 't-meta t-muted';
            name.textContent = entry.name;
            text.append(label, name);

            const input = document.createElement('input');
            input.type = 'number';
            input.className = 'form-input';
            input.min = '1';
            input.max = String(maxCount);
            input.step = '1';
            input.value = String(entry.count);
            input.dataset.bundleCount = entry.name;
            input.setAttribute('aria-label', TEI18n.t('js.fivem.bundle.amount-for', entry.label));

            const remove = document.createElement('button');
            remove.type = 'button';
            remove.className = 'btn btn-sm';
            remove.dataset.bundleRemove = entry.name;
            remove.textContent = TEI18n.t('js.fivem.bundle.remove');
            remove.setAttribute('aria-label', TEI18n.t('js.fivem.bundle.remove-label', entry.label));

            row.append(text, input, remove);
            list.appendChild(row);
        });
    }

    // Hidden field, counter, summary, confirmation text and submit button follow the selection.
    function update() {
        const form = byId('bundleForm');
        if (!form) return;
        const { maxItems, maxCount, reasonMin } = limits();

        let valid = selection.size > 0 && selection.size <= maxItems;
        let weight = 0;
        const parts = [];
        selection.forEach(entry => {
            const ok = Number.isInteger(entry.count) && entry.count >= 1 && entry.count <= maxCount;
            if (!ok) valid = false;
            else weight += (entry.weight || 0) * entry.count;
            parts.push((ok ? entry.count : '?') + 'x ' + entry.label);
        });
        const reason = ((byId('bundleReason') || {}).value || '').trim();
        const reasonOk = Array.from(reason).length >= reasonMin;

        byId('bundleItemsField').value = JSON.stringify(
            Array.from(selection.values(), entry => ({ name: entry.name, count: entry.count })));
        byId('bundleCount').textContent = TEI18n.t('js.fivem.bundle.count', selection.size, maxItems);

        const summary = byId('bundleSummary');
        if (summary) {
            if (selection.size === 0) {
                summary.textContent = '';
            } else {
                const kg = (weight / 1000).toLocaleString(TEI18n.lang, { maximumFractionDigits: 1 });
                let text = TEI18n.t('js.fivem.bundle.summary', parts.join(', '), kg);
                if (!valid) text += ' ' + TEI18n.t('js.fivem.bundle.summary.counts', maxCount);
                if (!reasonOk) text += ' ' + TEI18n.t('js.fivem.bundle.summary.reason', reasonMin);
                summary.textContent = text;
            }
        }

        byId('bundleSubmit').disabled = !(valid && reasonOk);

        let confirmText = TEI18n.t('js.fivem.bundle.confirm', form.dataset.charName || TEI18n.t('js.fivem.bundle.the-character'), parts.join(', '));
        if (confirmText.length > CONFIRM_MAX_CHARS) confirmText = confirmText.slice(0, CONFIRM_MAX_CHARS - 1) + '…';
        form.dataset.teConfirm = [
            confirmText,
            TEI18n.t('js.fivem.bundle.confirm.hint'),
        ].join('\n\n');
    }

    function openBundleModal() {
        if (!byId('bundleForm')) return;
        renderSelection();
        update();
        openModal('bundleModal');
        if (catalog) renderPicker(); else loadCatalog();
    }

    document.addEventListener('click', e => {
        if (e.target.closest('[data-open-bundle]')) { openBundleModal(); return; }
        const tile = e.target.closest('[data-bundle-pick]');
        if (tile) { toggle(tile.dataset.bundlePick); return; }
        const remove = e.target.closest('[data-bundle-remove]');
        if (remove) {
            selection.delete(remove.dataset.bundleRemove);
            syncTiles();
            renderSelection();
            update();
            return;
        }
        if (e.target.closest('[data-bundle-retry]')) loadCatalog();
    });

    document.addEventListener('input', e => {
        const t = e.target;
        if (!(t instanceof HTMLElement)) return;
        if (t.id === 'bundleSearch') { renderPicker(); return; }
        if (t.id === 'bundleReason') { update(); return; }
        if (t.dataset.bundleCount !== undefined) {
            const entry = selection.get(t.dataset.bundleCount);
            if (entry) { entry.count = Number(t.value); update(); }
        }
    });
})();
