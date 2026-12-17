/**
 * Discord logs (`admin/discord-logs.html`): helpers for the event table.
 *
 * - per category "All on" / "All off" and "Channel for all" (acts only on the visible rows,
 *   so during a search only on the matches)
 * - text search that hides rows and empty categories
 * - counter "x of y active" per category and in total
 * - hint about unsaved changes (once as a toast, permanently at the save button)
 *
 * Purely client side — nothing is stored before "Save events". Output only via textContent.
 */
(function () {
    'use strict';

    function setHidden(el, hidden) {
        el.hidden = hidden;
    }

    function rowsOf(group) {
        return Array.from(group.querySelectorAll('[data-log-row]'));
    }

    function visibleRows(group) {
        return rowsOf(group).filter(function (row) { return !row.hidden; });
    }

    function init() {
        const form = document.querySelector('[data-log-events-form]');
        if (!form) return;

        const groups = Array.from(form.querySelectorAll('[data-log-category]'));
        const filter = document.querySelector('[data-log-filter]');
        const filterEmpty = form.querySelector('[data-log-filter-empty]');
        const dirtyHint = form.querySelector('[data-log-dirty]');
        const total = document.querySelector('[data-log-total]');
        let dirtyToastShown = false;

        function updateCounts() {
            let active = 0;
            let all = 0;
            groups.forEach(function (group) {
                const boxes = group.querySelectorAll('[data-log-enabled]');
                const on = Array.from(boxes).filter(function (b) { return b.checked; }).length;
                active += on;
                all += boxes.length;
                const count = group.querySelector('[data-cat-count]');
                if (count) count.textContent = TEI18n.t('js.discord-admin.logs.category-count', on, boxes.length);
            });
            if (total) total.textContent = TEI18n.t('js.discord-admin.logs.total', active, all);
        }

        function markDirty() {
            if (dirtyHint) setHidden(dirtyHint, false);
            if (!dirtyToastShown && typeof teToast === 'function') {
                dirtyToastShown = true;
                teToast(TEI18n.t('js.discord-admin.logs.unsaved'));
            }
        }

        function applyFilter() {
            const query = filter ? filter.value.trim().toLowerCase() : '';
            let anyVisible = false;
            groups.forEach(function (group) {
                let groupVisible = false;
                rowsOf(group).forEach(function (row) {
                    const match = !query || (row.dataset.search || '').indexOf(query) !== -1;
                    setHidden(row, !match);
                    if (match) groupVisible = true;
                });
                setHidden(group, !groupVisible);
                if (groupVisible) anyVisible = true;
            });
            if (filterEmpty) setHidden(filterEmpty, anyVisible || groups.length === 0);
        }

        groups.forEach(function (group) {
            group.querySelectorAll('[data-cat-all]').forEach(function (btn) {
                btn.addEventListener('click', function () {
                    const on = btn.dataset.catAll === 'on';
                    visibleRows(group).forEach(function (row) {
                        const box = row.querySelector('[data-log-enabled]');
                        if (box && box.checked !== on) {
                            box.checked = on;
                        }
                    });
                    updateCounts();
                    markDirty();
                });
            });

            const channelAll = group.querySelector('[data-cat-channel]');
            if (channelAll) {
                channelAll.addEventListener('change', function () {
                    const value = channelAll.value;
                    if (value === '') return;
                    visibleRows(group).forEach(function (row) {
                        const select = row.querySelector('[data-log-channel]');
                        if (select && Array.from(select.options).some(function (o) { return o.value === value; })) {
                            select.value = value;
                        }
                    });
                    // The helper is not a form field — reset it to "Channel for all …".
                    channelAll.value = '';
                    markDirty();
                });
            }
        });

        form.addEventListener('change', function (event) {
            const target = event.target;
            if (target && target.matches && target.matches('[data-cat-channel]')) return;
            if (target && target.matches && target.matches('[data-log-enabled]')) updateCounts();
            markDirty();
        });

        form.addEventListener('submit', function () {
            if (dirtyHint) setHidden(dirtyHint, true);
        });

        if (filter) {
            filter.addEventListener('input', applyFilter);
            // Enter in the search field must not submit (the field sits outside the form anyway).
            filter.addEventListener('keydown', function (event) {
                if (event.key === 'Enter') event.preventDefault();
            });
        }

        updateCounts();
        applyFilter();
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})();
