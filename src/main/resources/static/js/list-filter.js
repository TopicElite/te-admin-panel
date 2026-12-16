/*
 * Such-/Sortier-/Filter-Leiste für lange Master-Detail-Listen (Items/Shops/Ankauf).
 * Markup:
 *   <div class="filterlist" data-key="items" data-filter="all">
 *     <input class="fl-search"> <select class="fl-sort"> <button class="fl-filter" data-filter="…">
 *     <span class="fl-count"></span>
 *     <div class="fl-list">
 *        <a class="fl-item side-list-item" data-name=".." data-label=".." data-state="published|draft" data-tags="consumable devcore">…</a>
 *     </div>
 *   </div>
 * Sort-Werte: name | name-desc | label | label-desc | state
 */
(function () {
    // Head/filter styles in admin.css, row look .side-list-item in components.css; both render-blocking, no FOUC.
    // The open entry carries .is-selected and is scrolled into view.
    function norm(s) { return (s || '').toString().toLowerCase(); }

    function apply(root) {
        var searchEl = root.querySelector('.fl-search');
        var q = norm(searchEl ? searchEl.value : '');
        var sortEl = root.querySelector('.fl-sort');
        var sort = sortEl ? sortEl.value : 'name';
        var flt = root.dataset.filter || 'all';
        var list = root.querySelector('.fl-list');
        var items = Array.prototype.slice.call(list.querySelectorAll('.fl-item'));
        var visible = 0;
        items.forEach(function (el) {
            var matchQ = !q || norm(el.dataset.name).indexOf(q) >= 0 || norm(el.dataset.label).indexOf(q) >= 0;
            var tags = ' ' + (el.dataset.tags || '') + ' ';
            var matchF = flt === 'all' || tags.indexOf(' ' + flt + ' ') >= 0;
            var show = matchQ && matchF;
            el.style.display = show ? '' : 'none';
            if (show) visible++;
        });
        var key = sort.replace('-desc', '');
        var desc = sort.indexOf('-desc') >= 0;
        items.sort(function (a, b) {
            var va = norm(a.dataset[key] || a.dataset.name), vb = norm(b.dataset[key] || b.dataset.name);
            return va < vb ? (desc ? 1 : -1) : va > vb ? (desc ? -1 : 1) : 0;
        });
        items.forEach(function (el) { list.appendChild(el); });
        var cnt = root.querySelector('.fl-count');
        if (cnt) cnt.textContent = visible + ' / ' + items.length;
    }

    function init(root) {
        var storeKey = 'fl:' + (root.dataset.key || location.pathname);
        var searchEl = root.querySelector('.fl-search');
        if (searchEl) {
            var saved = sessionStorage.getItem(storeKey + ':q');
            if (saved) searchEl.value = saved;
            searchEl.addEventListener('input', function () { sessionStorage.setItem(storeKey + ':q', searchEl.value); apply(root); });
        }
        var sortEl = root.querySelector('.fl-sort');
        if (sortEl) {
            var savedS = sessionStorage.getItem(storeKey + ':s');
            if (savedS) sortEl.value = savedS;
            sortEl.addEventListener('change', function () { sessionStorage.setItem(storeKey + ':s', sortEl.value); apply(root); });
        }
        var savedF = sessionStorage.getItem(storeKey + ':f');
        if (savedF) root.dataset.filter = savedF;
        root.querySelectorAll('.fl-filter').forEach(function (b) {
            if (b.dataset.filter === (root.dataset.filter || 'all')) b.classList.add('active'); else b.classList.remove('active');
            b.addEventListener('click', function () {
                root.dataset.filter = b.dataset.filter;
                sessionStorage.setItem(storeKey + ':f', b.dataset.filter);
                root.querySelectorAll('.fl-filter').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
                apply(root);
            });
        });
        apply(root);
        // Ausgewähltes Element in den sichtbaren Bereich scrollen
        var sel = root.querySelector('.fl-item.is-selected');
        if (sel) sel.scrollIntoView({ block: 'nearest' });
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('.filterlist').forEach(init);
    });
})();
