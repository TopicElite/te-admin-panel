/* Crafting UI: tabs + accordion + lazy init of the row/coordinate editors. */
(function () {
    function initIngrows(el) {
        if (el._init) return; el._init = 1;
        invRowsInit({ container: el.id, hidden: el.dataset.hidden, addBtn: el.dataset.add,
            columns: [{ ph: TEI18n.t('js.inventory.ph.search-item'), list: 'invItemNames', flex: true }, { ph: TEI18n.t('js.inventory.ph.amount'), type: 'number', width: '110px' }] });
    }
    function initCatRows(el) {
        if (el._init) return; el._init = 1;
        invRowsInit({ container: el.id, hidden: el.dataset.hidden, addBtn: el.dataset.add,
            columns: [{ ph: TEI18n.t('js.inventory.ph.category-key'), list: 'craftCatKeys', flex: true }] });
    }
    function initJobRows(el) {
        if (el._init) return; el._init = 1;
        invRowsInit({ container: el.id, hidden: el.dataset.hidden, addBtn: el.dataset.add,
            columns: [{ ph: TEI18n.t('js.inventory.ph.job-name'), list: 'jobNames', flex: true }] });
    }
    function initCoords(el) {
        if (el._init) return; el._init = 1;
        var h = document.getElementById(el.dataset.hidden);
        var cx = el.querySelector('.cx'), cy = el.querySelector('.cy'), cz = el.querySelector('.cz');
        var p = (h.value || '').split('|'); cx.value = p[0] || ''; cy.value = p[1] || ''; cz.value = p[2] || '';
        h.closest('form').addEventListener('submit', function () {
            h.value = (cx.value.trim() || cy.value.trim() || cz.value.trim())
                ? (cx.value.trim() + '|' + cy.value.trim() + '|' + cz.value.trim()) : '';
        });
    }
    function initWithin(root) {
        root.querySelectorAll('[data-ingrows]').forEach(initIngrows);
        root.querySelectorAll('[data-catrows]').forEach(initCatRows);
        root.querySelectorAll('[data-jobrows]').forEach(initJobRows);
        root.querySelectorAll('[data-coords]').forEach(initCoords);
    }

    // Toggle the accordion; opening initializes the editors inside lazily.
    window.ctToggle = function (head) {
        var body = head.nextElementSibling;
        var open = body.style.display !== 'none';
        body.style.display = open ? 'none' : '';
        head.classList.toggle('open', !open);
        if (!open) initWithin(body);
    };

    // "+ Recipe" in a category: preselect the category in the modal.
    // Button: data-action="openNewRecipe" th:data-category="…" (actions.js).
    TEActions.register({
        openNewRecipe(btn) {
            var f = document.getElementById('nrCategory');
            if (f) f.value = btn.dataset.category || '';
            openModal('newRecipeModal');
        },
    });

    function initTabs() {
        document.querySelectorAll('.ct-tab').forEach(function (btn) {
            btn.addEventListener('click', function () {
                document.querySelectorAll('.ct-tab').forEach(function (b) { b.classList.remove('active'); });
                btn.classList.add('active');
                document.querySelectorAll('.ct-panel').forEach(function (p) { p.style.display = 'none'; });
                document.getElementById(btn.dataset.tab).style.display = '';
            });
        });
    }

    document.addEventListener('DOMContentLoaded', function () {
        initTabs();
        // Modals are display:none but in the DOM → initialize their editors now.
        document.querySelectorAll('.modal-overlay').forEach(initWithin);
    });
})();
