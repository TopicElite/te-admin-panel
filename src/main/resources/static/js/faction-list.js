/**
 * Fraktionsliste (`templates/faction/list.html`).
 *
 * Die Tabelle wird serverseitig gerendert (Fraktionen sind zweistellig, keine Pagination nötig) —
 * hier laufen nur Suche, Filter und Sortierung clientseitig über die vorhandenen `<tr>`.
 * Bewusst nicht über `users.js`: das arbeitet gegen `/api/users` mit Pagination.
 */
(function () {
    'use strict';

    // Filter-Auswahl überlebt den Seitenwechsel: von der Liste auf eine Fraktion und zurück ist
    // der Normalweg, und jedes Mal neu zu klicken war der Hauptärger am alten Filter.
    const STORAGE_KEY = 'bl.factionFilter';

    /**
     * Drei UNABHÄNGIGE Gruppen, verknüpft mit UND — innerhalb einer Gruppe gilt ODER:
     *   (Aktiv ODER Testphase ODER …) UND (Legal ODER Illegal ODER Neutral) UND mit aktiven Warns
     *
     * Eine LEERE Gruppe schränkt nicht ein. Vorher gab es nur einen einzigen `activeFilter`, der
     * mit `status === f || type === f` gegen beide Spalten gleichzeitig verglichen wurde — damit
     * liess sich "Aktiv" und "Illegal" grundsätzlich nicht kombinieren.
     */
    const state = { status: [], type: [], warns: false };

    function rows() {
        return Array.prototype.slice.call(document.querySelectorAll('#factionTableBody tr'));
    }

    function matchesFilter(row) {
        if (state.status.length && state.status.indexOf(row.dataset.status) === -1) return false;
        if (state.type.length && state.type.indexOf(row.dataset.type) === -1) return false;
        if (state.warns && parseInt(row.dataset.warns || '0', 10) <= 0) return false;
        return true;
    }

    function filterButtons() {
        return Array.prototype.slice.call(document.querySelectorAll('.filter-buttons .filter-btn'));
    }

    /** Buttons an den Zustand angleichen. „Alle" leuchtet genau dann, wenn nichts gewählt ist. */
    function syncButtons() {
        const nothing = !state.status.length && !state.type.length && !state.warns;
        filterButtons().forEach(function (btn) {
            const group = btn.dataset.group;
            let on;
            if (!group) on = nothing;
            else if (group === 'warns') on = state.warns;
            else on = state[group].indexOf(btn.dataset.filter) !== -1;
            btn.classList.toggle('active', on);
        });
    }

    function save() {
        try { localStorage.setItem(STORAGE_KEY, JSON.stringify(state)); } catch (_) {}
    }

    function restore() {
        let saved = null;
        try { saved = JSON.parse(localStorage.getItem(STORAGE_KEY) || 'null'); } catch (_) {}
        if (!saved) return;

        // Nur Werte übernehmen, zu denen es auch einen Button gibt: ein gespeicherter Wert ohne
        // Knopf würde Zeilen ausblenden, ohne dass man ihn wieder abwählen kann.
        ['status', 'type'].forEach(function (group) {
            const known = filterButtons()
                .filter(function (b) { return b.dataset.group === group; })
                .map(function (b) { return b.dataset.filter; });
            state[group] = (Array.isArray(saved[group]) ? saved[group] : [])
                .filter(function (v) { return known.indexOf(v) !== -1; });
        });
        state.warns = saved.warns === true;
    }

    function apply() {
        // Läuft seit der Filter-Persistenz auch beim Laden — also ohne das Suchfeld auskommen,
        // statt die Seite mit einem TypeError zu zerlegen, bevor ein Klick passiert ist.
        const searchEl = document.getElementById('factionSearch');
        const q = ((searchEl && searchEl.value) || '').trim().toLowerCase();
        let visible = 0;
        rows().forEach(function (row) {
            const hit = (!q || (row.dataset.search || '').indexOf(q) !== -1) && matchesFilter(row);
            row.style.display = hit ? '' : 'none';
            if (hit) visible++;
        });

        const count = document.getElementById('factionCount');
        const single = visible === 1;
        if (count) count.textContent = TEI18n.t(single ? 'js.faction.count.one' : 'js.faction.count.many', visible);

        const noResults = document.getElementById('noResults');
        if (noResults) noResults.style.display = (visible === 0 && rows().length > 0) ? '' : 'none';
    }

    // Sortierung über den sichtbaren Zellentext. Zahlenspalten (Mitglieder/Warns) werden
    // numerisch verglichen, sonst sortiert "10" vor "9".
    function sortBy(colIndex, asc) {
        const body = document.getElementById('factionTableBody');
        const sorted = rows().sort(function (a, b) {
            const av = a.cells[colIndex].textContent.trim();
            const bv = b.cells[colIndex].textContent.trim();
            const an = parseFloat(av), bn = parseFloat(bv);
            const bothNumeric = !isNaN(an) && !isNaN(bn);
            const cmp = bothNumeric ? an - bn : av.localeCompare(bv, TEI18n.lang);
            return asc ? cmp : -cmp;
        });
        sorted.forEach(function (r) { body.appendChild(r); });
    }

    document.addEventListener('DOMContentLoaded', function () {
        const search = document.getElementById('factionSearch');
        if (search) search.addEventListener('input', apply);

        filterButtons().forEach(function (btn) {
            btn.addEventListener('click', function () {
                const group = btn.dataset.group;
                if (!group) {                     // „Alle" = alles abwählen
                    state.status = [];
                    state.type = [];
                    state.warns = false;
                } else if (group === 'warns') {
                    state.warns = !state.warns;
                } else {
                    const i = state[group].indexOf(btn.dataset.filter);
                    if (i === -1) state[group].push(btn.dataset.filter);
                    else state[group].splice(i, 1);
                }
                syncButtons();
                save();
                apply();
            });
        });

        restore();
        syncButtons();
        apply();

        document.querySelectorAll('#factionTable th.sortable').forEach(function (th) {
            let asc = true;
            th.addEventListener('click', function () {
                sortBy(parseInt(th.dataset.sort, 10), asc);
                asc = !asc;
            });
        });
    });
})();
