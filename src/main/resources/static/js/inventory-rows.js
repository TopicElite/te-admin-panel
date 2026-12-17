/*
 * Generic row editor for lists (items, locations, targets, groups, …).
 * Every row has N columns (text/number, optionally with a search datalist).
 * Serializes into a hidden textarea: one line per record, columns separated
 * by '|' (`col1|col2|…`). Empty rows (first column empty) are dropped.
 *
 * invRowsInit({ container, hidden, addBtn, columns:[{ph,width,list?,type?}, …] })
 */
(function () {
    const COORD_PH = { X: 'x', Y: 'y', Z: 'z' };

    function round(v, d) {
        const n = Number(v);
        return isFinite(n) ? String(Math.round(n * Math.pow(10, d)) / Math.pow(10, d)) : '';
    }

    document.addEventListener('paste', function (e) {
        const x = e.target.closest && e.target.closest('[data-coord="x"]');
        if (!x) return;
        const text = (e.clipboardData || window.clipboardData).getData('text') || '';
        const nums = text.replace(/vec(tor)?[234]/gi, ' ').match(/-?\d+(?:\.\d+)?/g);
        if (!nums || nums.length < 3) return;
        const group = x.closest('[data-coord-group]') || x.closest('.inv-row');
        if (!group) return;
        e.preventDefault();
        function put(key, v, d) {
            const f = key === 'x' ? x : group.querySelector('[data-coord="' + key + '"]');
            if (!f || v == null) return;
            f.value = round(v, d);
            f.dispatchEvent(new Event('input', { bubbles: true }));
        }
        put('x', nums[0], 2); put('y', nums[1], 2); put('z', nums[2], 2);
        if (nums.length >= 4) put('h', nums[3], 1);
    });

    function makeInput(col, value) {
        const inp = document.createElement('input');
        inp.className = 'form-input inv-cell';
        inp.placeholder = col.ph || '';
        inp.autocomplete = 'off';
        if (col.type) inp.type = col.type;
        // Number fields allow decimals by default (coordinates!) — step:'1' for integers
        if (col.type === 'number') inp.step = col.step || 'any';
        if (col.list) inp.setAttribute('list', col.list);
        const coord = COORD_PH[col.ph] || (/heading/i.test(col.ph || '') ? 'h' : null);
        if (coord) inp.dataset.coord = coord;
        inp.style.width = col.width || '120px';
        if (col.flex) inp.style.flex = '1';
        inp.value = (value === undefined || value === null) ? '' : value;
        return inp;
    }

    function makeRow(columns, values, extra) {
        const row = document.createElement('div');
        // .inv-row (components.css) wraps: rows with many columns (target zones: 9 fields) ran out of the card
        row.className = 'inv-row';
        if (extra) row.dataset.extra = extra;
        columns.forEach(function (col, i) { row.appendChild(makeInput(col, values ? values[i] : '')); });
        if (extra) {
            const b = document.createElement('span');
            b.textContent = '+lua'; b.title = TEI18n.t('js.inventory.rows.extra-lua', extra);
            b.className = 'inv-row__extra';
            row.appendChild(b);
        }
        const del = document.createElement('button');
        del.type = 'button'; del.textContent = '✕'; del.title = TEI18n.t('js.inventory.rows.remove');
        del.setAttribute('aria-label', del.title);
        del.className = 'btn btn-sm btn-danger';
        del.addEventListener('click', function () { row.remove(); });
        row.appendChild(del);
        return row;
    }

    window.invRowsInit = function (opts) {
        const container = document.getElementById(opts.container);
        const hidden = document.getElementById(opts.hidden);
        const addBtn = document.getElementById(opts.addBtn);
        if (!container || !hidden) return;
        const cols = opts.columns;
        const nCol = cols.length;

        function build(text) {
            container.innerHTML = '';
            const initial = (text || '').split('\n')
                .map(function (l) { return l.trim(); })
                .filter(function (l) { return l && l[0] !== '#'; });
            initial.forEach(function (line) {
                const p = line.split('|');
                const values = p.slice(0, nCol);
                const extra = p.slice(nCol).join('|').trim();  // surplus parts = preserved extra Lua
                container.appendChild(makeRow(cols, values, extra));
            });
            if (initial.length === 0) container.appendChild(makeRow(cols, null, ''));
        }

        function serialize() {
            const lines = [];
            container.querySelectorAll('.inv-row').forEach(function (r) {
                // '|' is the column separator — inside a value it would shift the following columns.
                // It is valid input in no field (item, number, job, prop, metadata), so drop it.
                const cells = [].slice.call(r.querySelectorAll('.inv-cell')).map(function (c) { return c.value.trim().replace(/\|/g, ''); });
                if (!cells[0]) return;
                let line = cells.join('|');
                if (r.dataset.extra) line += '|' + r.dataset.extra;
                lines.push(line);
            });
            return lines.join('\n');
        }

        // The hidden textarea follows every input, not just submit — so pages watching the form
        // see it (drafts in item-editor.js). Adding/removing a row dispatches an input event that
        // nothing else would fire.
        function sync(notify) {
            hidden.value = serialize();
            if (notify) hidden.dispatchEvent(new Event('input', { bubbles: true }));
        }

        build(hidden.value);
        sync(false);
        container.addEventListener('input', function () { sync(false); });
        container.addEventListener('click', function (e) {
            if (e.target.closest('button')) setTimeout(function () { sync(true); }, 0);
        });

        if (addBtn) addBtn.addEventListener('click', function () {
            container.appendChild(makeRow(cols, null, ''));
        });

        // Refill from outside (restore/discard a draft).
        hidden._invRows = { set: function (text) { build(text); sync(false); } };

        const form = container.closest('form');
        if (form) form.addEventListener('submit', function () { sync(false); });
    };
})();
