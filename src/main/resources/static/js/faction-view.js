/**
 * Faction detail page (`templates/faction/view.html`) — everything about one faction on one page.
 *
 * Tab switching follows `user-view.js` (`switchFivemTab`), but with its own panel prefix
 * `faction-tab-` and its own localStorage key per faction, so a POST lands on the same tab.
 */
(function () {
    'use strict';

    const cfg = document.getElementById('factionConfig');
    const factionId = cfg ? cfg.dataset.factionId : '0';
    const STORAGE_KEY = 'bl.factionTab.' + factionId;

    function today() {
        return new Date().toISOString().slice(0, 10);
    }

    // ─── Tabs ────────────────────────────────────────────────────────────────

    function switchFactionTab(tabName, btn) {
        document.querySelectorAll('.fivem-tab-content').forEach(function (el) { el.style.display = 'none'; });
        document.querySelectorAll('.fivem-tabs .fivem-tab').forEach(function (el) { el.classList.remove('active'); });
        const tabEl = document.getElementById('faction-tab-' + tabName);
        if (!tabEl) return;
        tabEl.style.display = 'block';
        if (btn) btn.classList.add('active');
        try { localStorage.setItem(STORAGE_KEY, tabName); } catch (_) {}
    }

    // ─── Warns ───────────────────────────────────────────────────────────────

    function setWarnDuration(days) {
        const field = document.getElementById('warnDuration');
        if (field) field.value = days;
    }

    function openRevokeWarn(btn) {
        const form = document.getElementById('revokeWarnForm');
        form.action = '/factions/' + factionId + '/warns/' + btn.dataset.warnId + '/revoke';
        form.reset();
        openModal('revokeWarnModal');
    }

    // ─── Alliances ───────────────────────────────────────────────────────────

    function openApprove(btn) {
        const form = document.getElementById('approveForm');
        form.action = '/factions/' + factionId + '/alliances/' + btn.dataset.id + '/approve';
        document.getElementById('approvedAt').value = today();
        openModal('approveModal');
    }

    function openEndAlliance(btn) {
        const form = document.getElementById('endAllianceForm');
        form.action = '/factions/' + factionId + '/alliances/' + btn.dataset.id + '/end';
        document.getElementById('endedAt').value = today();
        openModal('endAllianceModal');
    }

    // ─── Documentation ───────────────────────────────────────────────────────

    function openDocCreate() {
        document.getElementById('docModalTitle').textContent = TEI18n.t('js.faction.doc.new');
        const form = document.getElementById('docForm');
        form.action = '/factions/' + factionId + '/documentation';
        document.getElementById('docTitle').value = '';
        document.getElementById('docBody').value = '';
        document.getElementById('docEntryDate').value = today();
        // New entries belong to this faction by default — the most common case.
        selectFactions([factionId]);
        openModal('docModal');
    }

    function openDocEdit(btn) {
        document.getElementById('docModalTitle').textContent = TEI18n.t('js.faction.doc.edit');
        const form = document.getElementById('docForm');
        form.action = '/factions/' + factionId + '/documentation/' + btn.dataset.id + '/edit';
        document.getElementById('docTitle').value = btn.dataset.title;
        document.getElementById('docBody').value = btn.dataset.body;
        document.getElementById('docEntryDate').value = btn.dataset.entrydate || '';
        selectFactions((btn.dataset.factions || '').split(',').filter(Boolean));
        openModal('docModal');
    }

    function selectFactions(ids) {
        const select = document.getElementById('docFactions');
        if (!select) return;
        Array.prototype.forEach.call(select.options, function (opt) {
            opt.selected = ids.indexOf(opt.value) !== -1;
        });
    }

    // ─── Announcements ───────────────────────────────────────────────────────

    function openAnnouncementBlank() {
        setValue('annKind', 'OTHER');
        setValue('annTitle', '');
        setValue('annBody', '');
        setValue('annSourceWarnId', '');
        setValue('annSourceAllianceId', '');
        openModal('announcementModal');
    }

    /**
     * Prefill from an internal event (warn / dissolution / trial / alliance).
     * The text comes from the server so the UI and a later Discord post use the same wording.
     */
    function openAnnouncementDraft(btn) {
        const url = '/factions/api/draft?source=' + encodeURIComponent(btn.dataset.source) +
                    '&id=' + encodeURIComponent(btn.dataset.id);
        fetch(url, { headers: { 'Accept': 'application/json' } })
            .then(function (r) {
                // Without this throw the chain resolved to null on !r.ok, the next
                // step returned silently and the click had no visible effect at all.
                if (!r.ok) { throw new Error('HTTP ' + r.status); }
                return r.json();
            })
            .then(function (draft) {
                if (!draft) { throw new Error(TEI18n.t('js.faction.draft.empty')); }
                setValue('annKind', draft.kind);
                setValue('annTitle', draft.title);
                setValue('annBody', draft.body);
                setValue('annSourceWarnId', draft.sourceWarnId);
                setValue('annSourceAllianceId', draft.sourceAllianceId);
                openModal('announcementModal');
            })
            .catch(function (err) {
                teToast(TEI18n.t('js.faction.draft.failed', err.message), { level: 'error' });
            });
    }

    function openWithdraw(btn) {
        const form = document.getElementById('withdrawForm');
        form.action = '/factions/' + factionId + '/announcements/' + btn.dataset.id + '/withdraw';
        form.reset();
        openModal('withdrawModal');
    }

    function setValue(id, value) {
        const el = document.getElementById(id);
        if (el) el.value = (value === null || value === undefined) ? '' : value;
    }

    // ─── Inline editing ──────────────────────────────────────────────────────

    /**
     * Opens or closes the editor of a field (the pencil and "Cancel" both call this).
     *
     * Only one editor is open at a time — otherwise there are several half-filled forms and it is
     * unclear which one is being saved. The value next to it is hidden while editing
     * (`.editing` on the surrounding `.detail-item`).
     */
    function fkToggle(btn) {
        const form = document.getElementById(btn.dataset.target);
        if (!form) return;
        const willOpen = !form.classList.contains('open');

        document.querySelectorAll('.fk-editor.open').forEach(function (open) {
            open.classList.remove('open');
            const item = open.closest('.detail-item');
            if (item) item.classList.remove('editing');
        });

        if (!willOpen) return;
        form.classList.add('open');
        const item = form.closest('.detail-item');
        if (item) item.classList.add('editing');

        const field = form.querySelector('input[name="value"], textarea[name="value"], select[name="value"], select[name="status"]');
        if (field) field.focus();
    }

    // ─── Character autocomplete ──────────────────────────────────────────────

    function initMemberSearch() {
        const search = document.getElementById('memberSearch');
        const suggest = document.getElementById('memberSuggest');
        const identifier = document.getElementById('memberIdentifier');
        if (!search || !suggest || !identifier) return;

        let timer = null;
        search.addEventListener('input', function () {
            clearTimeout(timer);
            const q = search.value.trim();
            if (q.length < 2) { suggest.innerHTML = ''; return; }
            timer = setTimeout(function () {
                fetch('/factions/api/characters?q=' + encodeURIComponent(q), {
                    headers: { 'Accept': 'application/json' }
                })
                    .then(function (r) { return r.ok ? r.json() : []; })
                    .then(function (rows) { renderSuggestions(rows, suggest, identifier, search); });
            }, 250);
        });
    }

    function renderSuggestions(rows, suggest, identifier, search) {
        suggest.innerHTML = '';
        if (!rows.length) {
            const empty = document.createElement('div');
            empty.className = 'text-hint';
            empty.style.padding = '6px 0';
            empty.textContent = TEI18n.t('js.faction.member.no-match');
            suggest.appendChild(empty);
            return;
        }
        rows.forEach(function (row) {
            // textContent instead of innerHTML — character names are free player text.
            const item = document.createElement('button');
            item.type = 'button';
            item.className = 'btn btn-sm';
            item.style.cssText = 'display:block;width:100%;text-align:left;margin-bottom:4px;';
            item.textContent = row.label;
            item.addEventListener('click', function () {
                identifier.value = row.identifier;
                search.value = row.label;
                suggest.innerHTML = '';
            });
            suggest.appendChild(item);
        });
    }

    // ─── Initialization ──────────────────────────────────────────────────────

    document.addEventListener('DOMContentLoaded', function () {
        initMemberSearch();

        const trialStart = document.getElementById('trialStartAt');
        if (trialStart && !trialStart.value) trialStart.value = today();
        const allianceSubmitted = document.getElementById('allianceSubmittedAt');
        if (allianceSubmitted && !allianceSubmitted.value) allianceSubmitted.value = today();

        const tabs = document.querySelector('.fivem-tabs');
        if (!tabs) return;

        // ?tab= beats the remembered tab — POST redirects use it to return to a specific tab.
        const wanted = new URLSearchParams(window.location.search).get('tab');
        let saved = null;
        try { saved = localStorage.getItem(STORAGE_KEY); } catch (_) {}

        const tabButtons = Array.prototype.slice.call(tabs.querySelectorAll('.fivem-tab[data-tab]'));
        for (const name of [wanted, saved]) {
            if (!name) continue;
            const btn = tabButtons.find(function (b) { return b.dataset.tab === name; });
            if (document.getElementById('faction-tab-' + name) && btn) {
                switchFactionTab(name, btn);
                return;
            }
        }

        if (tabButtons.length) switchFactionTab(tabButtons[0].dataset.tab, tabButtons[0]);
    });

    // ─── Actions (data-action in the markup, actions.js) ────────────────────

    TEActions.register({
        switchFactionTab(btn) { switchFactionTab(btn.dataset.tab, btn); },
        setWarnDuration(btn) { setWarnDuration(Number(btn.dataset.days)); },
        openRevokeWarn: openRevokeWarn,
        openApprove: openApprove,
        openEndAlliance: openEndAlliance,
        openDocCreate() { openDocCreate(); },
        openDocEdit: openDocEdit,
        openAnnouncementBlank() { openAnnouncementBlank(); },
        openAnnouncementDraft: openAnnouncementDraft,
        openWithdraw: openWithdraw,
        fkToggle: fkToggle,
    });
})();
