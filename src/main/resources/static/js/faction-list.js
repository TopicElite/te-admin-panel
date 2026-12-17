/**
 * Faction list (`templates/faction/list.html`).
 *
 * The table is rendered on the server (factions number in the tens, no pagination needed) —
 * only search, filters and sorting run client side over the existing `<tr>`.
 * Deliberately not via `users.js`: that works against `/api/users` with pagination.
 */
(function () {
    'use strict';

    // The filter selection survives navigation: list → faction → back is the normal path,
    // and re-clicking every time would be a nuisance.
    const STORAGE_KEY = 'bl.factionFilter';

    /**
     * Three INDEPENDENT groups combined with AND — within a group OR applies:
     *   (Active OR Trial OR …) AND (Legal OR Illegal OR Neutral) AND with active warns
     *
     * An EMPTY group does not restrict.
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

    /** Sync the buttons with the state. "All" is lit exactly when nothing is selected. */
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

        // Only take values that have a button: a stored value without a button would hide
        // rows without a way to deselect it.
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
        // Also runs on load (restored filters), so it must cope without the search field
        // instead of breaking the page with a TypeError before any click.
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

    // Sort by the visible cell text. Number columns (members/warns) compare
    // numerically, otherwise "10" sorts before "9".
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
                if (!group) {                     // "All" = deselect everything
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
