// Fills a missing data-label on every cell of a .user-table from the <th> of its column.
// Below 768 px the table stacks its cells (components.css) and shows data-label above each
// value; without it the stacked cells had no column names. Labels set in the template win.
// Rows rendered later by other scripts are picked up through a MutationObserver.
// Docs: docs/architecture.md#frontend.
(function () {
    'use strict';

    // Sort arrows of table-sort.js are part of the header text but not of the column name.
    function cleanLabel(text) {
        return String(text || '').replace(/[↕↑↓▲▼⇅]/g, '').replace(/\s+/g, ' ').trim();
    }

    // headers: [{ text, colspan }] of the header row → label per column index.
    function columnLabels(headers) {
        const labels = [];
        headers.forEach(function (h) {
            const span = Math.max(1, parseInt(h.colspan, 10) || 1);
            const text = cleanLabel(h.text);
            for (let i = 0; i < span; i++) labels.push(text);
        });
        return labels;
    }

    function headerText(th) {
        const aria = th.getAttribute('aria-label');
        if (aria) return aria;
        const copy = th.cloneNode(true);
        copy.querySelectorAll('.sort-icon').forEach(function (n) { n.remove(); });
        return copy.textContent;
    }

    function headerRow(table) {
        const rows = table.tHead ? table.tHead.rows : [];
        if (rows.length) return rows[rows.length - 1];
        const first = table.rows[0];
        return first && first.querySelector('th') && !first.querySelector('td') ? first : null;
    }

    function labelTable(table) {
        const head = headerRow(table);
        if (!head) return;
        const labels = columnLabels(Array.prototype.map.call(head.cells, function (th) {
            return { text: headerText(th), colspan: th.colSpan };
        }));
        Array.prototype.forEach.call(table.tBodies, function (body) {
            Array.prototype.forEach.call(body.rows, function (row) {
                let col = 0;
                Array.prototype.forEach.call(row.cells, function (cell) {
                    const span = cell.colSpan || 1;
                    // A cell spanning several columns (e.g. "No entries") has no single name.
                    if (cell.tagName === 'TD' && span === 1 && !cell.hasAttribute('data-label') && labels[col]) {
                        cell.setAttribute('data-label', labels[col]);
                    }
                    col += span;
                });
            });
        });
    }

    function fill(root) {
        (root || document).querySelectorAll('table.user-table').forEach(labelTable);
    }

    window.TETableLabels = { cleanLabel: cleanLabel, columnLabels: columnLabels, fill: fill };

    function start() {
        fill();
        if (typeof MutationObserver === 'undefined') return;
        let queued = false;
        new MutationObserver(function () {
            if (queued) return;
            queued = true;
            requestAnimationFrame(function () { queued = false; fill(); });
        }).observe(document.body, { childList: true, subtree: true });
    }

    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
    else start();
})();
