(function () {
    'use strict';

    function two(n) { return (n < 10 ? '0' : '') + n; }
    function fmt(sec, full) {
        var d = Math.floor(sec / 86400), h = Math.floor(sec % 86400 / 3600), m = Math.floor(sec % 3600 / 60), s = Math.floor(sec % 60);
        if (full) return (d ? TEI18n.t('js.coinshop.days', d) + ' ' : '') + two(h) + ':' + two(m) + ':' + two(s);
        if (d) return TEI18n.t('js.coinshop.in-days', d, h);
        if (h) return TEI18n.t('js.coinshop.in-hours', h, m);
        if (m) return TEI18n.t('js.coinshop.in-minutes', m, two(s));
        return TEI18n.t('js.coinshop.in-seconds', s);
    }
    var counters = Array.prototype.map.call(document.querySelectorAll('[data-coin-countdown]'), function (el) {
        return { el: el, end: Date.now() + parseInt(el.getAttribute('data-coin-countdown'), 10) * 1000, full: el.hasAttribute('data-coin-countdown-full') };
    });
    function tick() {
        counters.forEach(function (c) {
            var left = Math.round((c.end - Date.now()) / 1000);
            c.el.textContent = left > 0 ? fmt(left, c.full) : TEI18n.t('js.coinshop.published');
        });
    }
    if (counters.length) { tick(); setInterval(tick, 1000); }

    document.querySelectorAll('[data-coin-sortable]').forEach(function (body) {
        var form = document.querySelector('[data-coin-order-form]');
        if (!form) return;
        function ids() { return Array.prototype.map.call(body.querySelectorAll('.coin-row'), function (r) { return r.getAttribute('data-id'); }).join(','); }
        var initial = ids();
        var dragging = null;
        body.addEventListener('mousedown', function (e) {
            var h = e.target.closest('[data-coin-handle]');
            if (h) h.closest('.coin-row').draggable = true;
        });
        body.addEventListener('mouseup', function (e) {
            var row = e.target.closest('.coin-row');
            if (row && !dragging) row.draggable = false;
        });
        body.addEventListener('dragstart', function (e) {
            dragging = e.target.closest('.coin-row');
            if (!dragging) return;
            dragging.classList.add('is-dragging');
            e.dataTransfer.effectAllowed = 'move';
            e.dataTransfer.setData('text/plain', '');
        });
        body.addEventListener('dragover', function (e) {
            if (!dragging) return;
            e.preventDefault();
            var over = e.target.closest('.coin-row');
            if (!over || over === dragging) return;
            var r = over.getBoundingClientRect();
            body.insertBefore(dragging, (e.clientY - r.top) > r.height / 2 ? over.nextElementSibling : over);
        });
        body.addEventListener('drop', function (e) { if (dragging) e.preventDefault(); });
        body.addEventListener('dragend', function () {
            if (!dragging) return;
            dragging.classList.remove('is-dragging');
            dragging.draggable = false;
            dragging = null;
            var now = ids();
            form.querySelector('input[name="order"]').value = now;
            form.hidden = now === initial;
        });
    });

    function setField(form, name, value) {
        var el = form.querySelector('[name="' + name + '"]');
        if (!el) return;
        if (el.type === 'checkbox') el.checked = value === true || value === 'true';
        else el.value = value == null ? '' : value;
    }

    var itemForm = document.querySelector('[data-coin-item-form]');
    if (itemForm) {
        var title = document.querySelector('[data-coin-item-title]');
        var img = itemForm.querySelector('[data-coin-preview-img]');
        var empty = itemForm.querySelector('[data-coin-preview-empty]');
        var hint = itemForm.querySelector('[data-coin-preview-hint]');
        var imageInput = itemForm.querySelector('[name="image"]');
        var finalOut = itemForm.querySelector('[data-coin-final]');
        var HINT = hint.textContent;

        var problem = function (v) {
            if (!v) return '';
            if (v.length > 255) return TEI18n.t('js.coinshop.image.too-long');
            if (!/^https:\/\/[A-Za-z0-9.-]+(\/\S*)?$/.test(v)) return TEI18n.t('js.coinshop.image.https');
            return '';
        };
        var preview = function () {
            var v = imageInput.value.trim();
            var p = problem(v);
            imageInput.setCustomValidity(p);
            hint.textContent = p || HINT;
            if (v && !p) {
                if (img.getAttribute('src') !== v) img.src = v;
                img.hidden = false; empty.hidden = true;
            } else {
                img.removeAttribute('src'); img.hidden = true; empty.hidden = false; empty.textContent = TEI18n.t('js.coinshop.no-preview');
            }
        };
        img.addEventListener('error', function () {
            if (!img.getAttribute('src')) return;
            img.hidden = true; empty.hidden = false; empty.textContent = TEI18n.t('js.coinshop.image-failed');
        });
        var finalPrice = function () {
            var price = parseInt(itemForm.querySelector('[name="price"]').value, 10);
            var dis = parseInt(itemForm.querySelector('[name="discount"]').value, 10) || 0;
            if (isNaN(price)) { finalOut.textContent = '—'; return; }
            finalOut.textContent = TEI18n.t('js.coinshop.coins', (dis > 0 ? price - Math.floor(price * dis / 100) : price).toLocaleString(TEI18n.lang));
        };
        imageInput.addEventListener('input', preview);
        itemForm.addEventListener('input', function (e) { if (e.target.name === 'price' || e.target.name === 'discount') finalPrice(); });

        var openItem = function (data) {
            title.textContent = data.id ? TEI18n.t('js.coinshop.item.edit') : TEI18n.t('js.coinshop.item.create');
            ['id', 'model', 'label', 'price', 'discount', 'discountUntil', 'stock', 'image', 'storage', 'publishAt'].forEach(function (k) { setField(itemForm, k, data[k]); });
            if (data.category) setField(itemForm, 'categoryId', data.category);
            setField(itemForm, 'testdrive', data.testdrive);
            setField(itemForm, 'enabled', data.enabled);
            preview(); finalPrice();
            openModal('csItemModal');
            itemForm.querySelector('[name="model"]').focus();
        };
        document.querySelectorAll('[data-coin-item-new]').forEach(function (b) {
            b.addEventListener('click', function () {
                openItem({ id: '', category: b.dataset.category || '', model: '', label: '', price: '', discount: 0, discountUntil: '',
                    stock: -1, image: '', storage: 0, publishAt: '', testdrive: true, enabled: true });
            });
        });
        document.querySelectorAll('[data-coin-item-edit]').forEach(function (b) {
            b.addEventListener('click', function () {
                var d = b.dataset;
                openItem({ id: d.id, category: d.category, model: d.model, label: d.label, price: d.price, discount: d.discount,
                    discountUntil: d.discountUntil, stock: d.stock, image: d.image, storage: d.storage, publishAt: d.publish,
                    testdrive: d.testdrive, enabled: d.enabled });
            });
        });
    }

    var catForm = document.querySelector('[data-coin-cat-form]');
    if (catForm) {
        var catTitle = document.querySelector('[data-coin-cat-title]');
        var openCat = function (d) {
            catTitle.textContent = d.id ? TEI18n.t('js.coinshop.category.edit') : TEI18n.t('js.coinshop.category.create');
            setField(catForm, 'id', d.id); setField(catForm, 'label', d.label);
            setField(catForm, 'publishAt', d.publish); setField(catForm, 'enabled', d.enabled);
            openModal('csCatModal');
            catForm.querySelector('[name="label"]').focus();
        };
        document.querySelectorAll('[data-coin-cat-new]').forEach(function (b) {
            b.addEventListener('click', function () { openCat({ id: '', label: '', publish: '', enabled: true }); });
        });
        document.querySelectorAll('[data-coin-cat-edit]').forEach(function (b) {
            b.addEventListener('click', function () { openCat(b.dataset); });
        });
    }

    var filter = document.querySelector('[data-coin-drop-filter]');
    if (filter) {
        filter.addEventListener('input', function () {
            var q = filter.value.trim().toLowerCase();
            document.querySelectorAll('[data-coin-drop-text]').forEach(function (el) {
                el.hidden = q !== '' && el.getAttribute('data-coin-drop-text').indexOf(q) < 0;
            });
        });
    }
    var dropCount = document.querySelector('[data-coin-drop-count]');
    if (dropCount) {
        var dropForm = dropCount.closest('form');
        var picked = function () { return dropForm.querySelectorAll('input[name="itemId"]:checked, input[name="categoryId"]:checked').length; };
        dropForm.addEventListener('change', function () { dropCount.textContent = TEI18n.t('js.coinshop.selected', picked()); });
        dropForm.addEventListener('submit', function (e) {
            if (picked() === 0) { e.preventDefault(); dropCount.textContent = TEI18n.t('js.coinshop.select-something'); }
        });
    }

    function poll(id, onDone) {
        var tries = 0;
        function step() {
            tries++;
            fetch('/fivem/coinshop/action/' + encodeURIComponent(id), { headers: { 'Accept': 'application/json' }, credentials: 'same-origin' })
                .then(function (r) { return r.ok ? r.json() : null; })
                .then(function (a) {
                    if (a && a.status !== 'pending') { onDone(a); return; }
                    if (tries < 40) setTimeout(step, 1500);
                    else onDone({ id: id, status: 'pending', result: null, action: '' });
                })
                .catch(function () { if (tries < 40) setTimeout(step, 3000); });
        }
        step();
    }

    function badge(cell, a) {
        cell.textContent = '';
        var b = document.createElement('span');
        b.className = 'status-badge ' + (a.status === 'done' ? 'active' : 'danger');
        b.textContent = a.status === 'done' ? TEI18n.t('js.coinshop.status.done') : TEI18n.t('js.coinshop.status.error');
        cell.appendChild(b);
        cell.appendChild(document.createTextNode(' ' + (a.result || '')));
    }

    var watch = document.querySelector('[data-coin-watch]');
    var watchId = watch ? watch.getAttribute('data-coin-watch') : null;
    if (watch) {
        var text = watch.querySelector('[data-coin-watch-text]');
        poll(watchId, function (a) {
            if (a.status === 'done') {
                watch.className = 'success-banner';
                text.textContent = TEI18n.t('js.coinshop.order.done', a.id, a.action, a.result || 'ok');
                if (document.querySelector('[data-coin-refresh-on-done]')) setTimeout(function () { location.replace(location.pathname + location.search); }, 1200);
            } else if (a.status === 'error') {
                watch.className = 'error-banner';
                text.textContent = TEI18n.t('js.coinshop.order.failed', a.id, a.action, a.result || TEI18n.t('js.coinshop.unknown-error'));
            } else {
                text.textContent = TEI18n.t('js.coinshop.order.waiting', a.id);
            }
            document.querySelectorAll('[data-coin-pending="' + a.id + '"] [data-coin-result]').forEach(function (cell) { if (a.status !== 'pending') badge(cell, a); });
        });
    }

    var live = document.querySelector('[data-coin-live]');
    if (live) {
        var baseline = live.getAttribute('data-coin-live') || null;
        var dirty = false;
        var notice = null;
        document.addEventListener('input', function (e) { if (e.target.closest('form[method="post"]')) dirty = true; });
        document.addEventListener('change', function (e) { if (e.target.closest('form[method="post"]')) dirty = true; });
        var busy = function () {
            if (dirty) return true;
            if (document.querySelector('.modal-overlay.active, dialog[open]')) return true;
            var bar = document.querySelector('[data-coin-order-form]');
            if (bar && !bar.hidden) return true;
            var a = document.activeElement;
            return !!(a && a.matches && a.matches('input, select, textarea'));
        };
        var refresh = function () { location.replace(location.pathname + location.search); };
        var showNotice = function () {
            if (notice) return;
            notice = document.createElement('div');
            notice.className = 'info-box';
            notice.setAttribute('role', 'status');
            notice.style.cssText = 'display:flex;gap:12px;align-items:center;margin-bottom:14px;';
            var t = document.createElement('span');
            t.textContent = TEI18n.t('js.coinshop.changed');
            var b = document.createElement('button');
            b.type = 'button'; b.className = 'btn btn-primary btn-sm'; b.textContent = TEI18n.t('js.coinshop.reload');
            b.addEventListener('click', refresh);
            notice.appendChild(t); notice.appendChild(b);
            live.insertBefore(notice, live.firstChild);
        };
        var check = function () {
            if (document.hidden) return;
            fetch('/fivem/coinshop/snapshot', { headers: { 'Accept': 'application/json' }, credentials: 'same-origin' })
                .then(function (r) { return r.ok ? r.json() : null; })
                .then(function (s) {
                    if (!s) return;
                    if (baseline === null) { baseline = s.stamp; return; }
                    if (s.stamp === baseline) return;
                    if (busy()) showNotice(); else refresh();
                })
                .catch(function () { });
        };
        check();
        setInterval(check, 4000);
        document.addEventListener('visibilitychange', check);
    }

    document.querySelectorAll('[data-coin-pending]').forEach(function (row) {
        var id = row.getAttribute('data-coin-pending');
        if (id === watchId) return;
        poll(id, function (a) {
            if (a.status === 'pending') return;
            var cell = row.querySelector('[data-coin-result]');
            if (cell) badge(cell, a);
        });
    });
})();
