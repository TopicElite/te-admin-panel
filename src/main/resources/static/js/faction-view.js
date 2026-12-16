/**
 * Fraktions-Detailseite (`templates/faction/view.html`) — alles zu einer Fraktion auf einer Seite.
 *
 * Tab-Umschaltung nach dem Muster von `user-view.js` (`switchFivemTab`), aber mit eigenem
 * Panel-Präfix `faction-tab-` und eigenem localStorage-Schlüssel je Fraktion, damit man nach
 * einem POST auf demselben Reiter landet.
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

    // ─── Bündnisse ───────────────────────────────────────────────────────────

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

    // ─── Dokumentation ───────────────────────────────────────────────────────

    function openDocCreate() {
        document.getElementById('docModalTitle').textContent = TEI18n.t('js.faction.doc.new');
        const form = document.getElementById('docForm');
        form.action = '/factions/' + factionId + '/documentation';
        document.getElementById('docTitle').value = '';
        document.getElementById('docBody').value = '';
        document.getElementById('docEntryDate').value = today();
        // Neue Einträge sind standardmäßig dieser Fraktion zugeordnet — der häufigste Fall.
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

    // ─── Bekanntmachungen ────────────────────────────────────────────────────

    function openAnnouncementBlank() {
        setValue('annKind', 'OTHER');
        setValue('annTitle', '');
        setValue('annBody', '');
        setValue('annSourceWarnId', '');
        setValue('annSourceAllianceId', '');
        openModal('announcementModal');
    }

    /**
     * Vorbelegung aus einem internen Vorgang (Warn / Auflösung / Testphase / Bündnis).
     * Der Textbaustein kommt vom Server, damit die UI und ein späterer Discord-Post denselben
     * Wortlaut verwenden.
     */
    function openAnnouncementDraft(btn) {
        const url = '/factions/api/draft?source=' + encodeURIComponent(btn.dataset.source) +
                    '&id=' + encodeURIComponent(btn.dataset.id);
        fetch(url, { headers: { 'Accept': 'application/json' } })
            .then(function (r) {
                // Ohne diesen Wurf loeste die Kette bei !r.ok auf null auf, der
                // naechste Schritt kehrte still zurueck und der Klick hatte gar
                // keine sichtbare Wirkung — kein Modal, keine Meldung, nichts.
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

    // ─── Inline-Bearbeitung ──────────────────────────────────────────────────

    /**
     * Klappt den Editor eines Feldes auf bzw. wieder zu (Stift und „Abbrechen" rufen beides auf).
     *
     * Es ist immer nur ein Editor offen — sonst hat man mehrere halb ausgefüllte Formulare
     * gleichzeitig und weiß nicht mehr, welches man gerade speichert. Der Wert daneben wird
     * ausgeblendet, solange bearbeitet wird (`.editing` am umgebenden `.detail-item`).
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

    // ─── Charakter-Autocomplete ──────────────────────────────────────────────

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
            // textContent statt innerHTML — Charakternamen sind freier Spielertext.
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

    // ─── Initialisierung ─────────────────────────────────────────────────────

    document.addEventListener('DOMContentLoaded', function () {
        initMemberSearch();

        const trialStart = document.getElementById('trialStartAt');
        if (trialStart && !trialStart.value) trialStart.value = today();
        const allianceSubmitted = document.getElementById('allianceSubmittedAt');
        if (allianceSubmitted && !allianceSubmitted.value) allianceSubmitted.value = today();

        const tabs = document.querySelector('.fivem-tabs');
        if (!tabs) return;

        // ?tab= schlägt den gemerkten Reiter — POST-Redirects nutzen das, um gezielt zurückzuführen.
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

    // ─── Aktionen (data-action im Markup, actions.js) ───────────────────────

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
