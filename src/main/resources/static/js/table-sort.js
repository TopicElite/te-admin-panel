/*
 * Click sorting for server-rendered tables.
 *
 *   tableSortInit('fleetTable')
 *
 * Markup:
 *   <table id="fleetTable" class="user-table">
 *     <thead><tr>
 *       <th class="sortable" data-sort="0">Plate <span class="sort-icon">↕</span></th>
 *       <th class="sortable" data-sort="5" data-sort-type="num">Min. grade <span class="sort-icon">↕</span></th>
 *       <th>Actions</th>                         <!-- without .sortable = not sortable -->
 *     </tr></thead>
 *     <tbody> … </tbody>
 *   </table>
 *
 * Sorts by the **visible cell text**, so the markup is the only source and columns made of
 * several spans work without extra attributes.
 *
 * Styles (`.sortable`, `.sort-icon`, `.sort-active`) live in `components.css`.
 *
 * On init the header content moves into a real `<button>` and the `<th>` gets `aria-sort`.
 *
 * `faction-list.js` and `support-activity.js` hold older copies of this logic; move them here
 * instead of adding another variant.
 */
(function () {
    'use strict';

    /**
     * Empty cells always sort **last**, in both directions.
     */
    function isEmpty(v) {
        return v === '' || v === '—' || v === '-';
    }

    /*
     * The button must look like its header cell, so the browser defaults for `<button>` (font,
     * border, background, centering) are reset. `font:inherit` keeps the `<th>` type level,
     * `width:100%` keeps the full click area.
     * No `outline:none`: the focus ring from `te-base.css` must stay visible.
     */
    var BTN_CSS = 'display:inline-flex;align-items:center;width:100%;padding:0;border:0;' +
                  'background:none;color:inherit;font:inherit;text-align:left;cursor:pointer;';

    /**
     * Makes the header cells keyboard-operable.
     *
     * A real `<button>` instead of `role="button"` on the `<th>`: the button brings focus, Enter
     * **and** Space (without scrolling the page) for free, and `role="button"` would override the
     * cell role, losing which column the sort belongs to.
     *
     * Created in JS, not in the markup, because without JS nothing sorts.
     *
     * The click handler stays on the `<th>`: the button's click bubbles there and the cell padding
     * stays clickable.
     */
    function wrapInButton(th) {
        if (th.querySelector('button.sort-btn')) return; // survive double init
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'sort-btn';
        btn.style.cssText = BTN_CSS;
        while (th.firstChild) btn.appendChild(th.firstChild);
        th.appendChild(btn);
        th.setAttribute('aria-sort', 'none');
    }

    function compare(av, bv, numeric) {
        if (numeric) {
            var an = parseFloat(av), bn = parseFloat(bv);
            if (!isNaN(an) && !isNaN(bn)) return an - bn;
        }
        // numeric:true sorts "Garage 2" before "Garage 10".
        return av.localeCompare(bv, 'de', { numeric: true, sensitivity: 'base' });
    }

    window.tableSortInit = function (tableId) {
        var table = document.getElementById(tableId);
        if (!table) return;
        var body = table.tBodies[0];
        if (!body) return;

        var headers = table.querySelectorAll('thead th.sortable');
        var activeCol = null;
        var asc = true;

        function sortBy(col, numeric) {
            // Data rows only: the "no entries" row has a colspan and would otherwise be sorted in.
            var rows = Array.prototype.filter.call(body.rows, function (r) {
                return r.cells.length > col && !r.cells[0].hasAttribute('colspan');
            });
            rows.sort(function (a, b) {
                var av = a.cells[col].textContent.trim();
                var bv = b.cells[col].textContent.trim();
                // Deliberately NOT negated for descending, so empty values stay last.
                var ae = isEmpty(av), be = isEmpty(bv);
                if (ae || be) return (ae && be) ? 0 : (ae ? 1 : -1);
                var cmp = compare(av, bv, numeric);
                return asc ? cmp : -cmp;
            });
            rows.forEach(function (r) { body.appendChild(r); });
        }

        Array.prototype.forEach.call(headers, function (th) {
            wrapInButton(th);

            th.addEventListener('click', function () {
                var col = parseInt(th.dataset.sort, 10);
                if (isNaN(col)) return;
                var numeric = th.dataset.sortType === 'num';

                // Same column again flips the direction, another column starts ascending.
                asc = (activeCol === col) ? !asc : true;
                activeCol = col;

                Array.prototype.forEach.call(headers, function (other) {
                    var icon = other.querySelector('.sort-icon');
                    var active = other === th;
                    other.classList.toggle('sort-active', active);
                    if (icon) icon.textContent = active ? (asc ? '↑' : '↓') : '↕';
                    // `aria-sort` announces what colour and arrow show; exactly one column is sorted.
                    other.setAttribute('aria-sort', !active ? 'none' : (asc ? 'ascending' : 'descending'));
                });

                sortBy(col, numeric);
            });
        });
    };
})();
