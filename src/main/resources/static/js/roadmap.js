/* Roadmap-Seite (roadmap/list.html): Filter, Bearbeiten-Dialog, Selbst-Aktualisieren. */
(function () {
    const areaSel = document.getElementById('rmArea');
    const search = document.getElementById('rmSearch');
    let pubFilter = 'all';

    function applyFilters() {
        const area = areaSel ? areaSel.value : '';
        const q = (search ? search.value : '').trim().toLowerCase();
        document.querySelectorAll('.rm-table tbody tr').forEach(tr => {
            const ok = (!area || tr.dataset.area === area)
                && (pubFilter === 'all' || tr.dataset.pub === pubFilter)
                && (!q || (tr.dataset.search || '').includes(q));
            tr.hidden = !ok;
        });
        document.querySelectorAll('.rm-section').forEach(sec => {
            const rows = sec.querySelectorAll('tbody tr');
            const visible = Array.from(rows).some(r => !r.hidden);
            const table = sec.querySelector('.user-table-container');
            if (table) table.hidden = rows.length > 0 && !visible;
        });
    }

    if (areaSel) areaSel.addEventListener('change', applyFilters);
    if (search) search.addEventListener('input', applyFilters);
    document.querySelectorAll('[data-rm-pub]').forEach(btn => {
        btn.addEventListener('click', () => {
            pubFilter = btn.dataset.rmPub;
            document.querySelectorAll('[data-rm-pub]').forEach(b => b.classList.toggle('active', b === btn));
            applyFilters();
        });
    });

    // Delegiert, weil das Selbst-Aktualisieren die Tabellen austauscht
    document.addEventListener('click', ev => {
        const btn = ev.target.closest('.rm-edit');
        if (!btn) return;
        {
            const d = btn.dataset;
            const base = '/roadmap/' + d.id;
            document.getElementById('rmEditForm').action = base + '/edit';
            document.getElementById('rmReleasedForm').action = base + '/released';
            document.getElementById('rmDeleteForm').action = base + '/delete';
            document.getElementById('rmEditTitle').value = d.title || '';
            document.getElementById('rmEditText').value = d.text || '';
            document.getElementById('rmEditArea').value = d.area || '';
            const hasTicket = !!d.ticket;
            document.getElementById('rmEditPlane').textContent = hasTicket
                ? d.ticket + (d.plane ? ' · ' + d.plane : '')
                : TEI18n.t('js.deploy.roadmap.no-ticket');
            document.getElementById('rmEditSectionGroup').hidden = hasTicket;
            document.getElementById('rmEditTicketGroup').hidden = hasTicket;
            document.getElementById('rmEditTicket').value = '';
            if (!hasTicket && d.section) document.getElementById('rmEditSection').value = d.section;
            const released = d.released === 'true';
            document.getElementById('rmReleasedValue').value = released ? 'false' : 'true';
            document.getElementById('rmReleasedBtn').textContent = released ? TEI18n.t('js.deploy.roadmap.unrelease') : TEI18n.t('js.deploy.roadmap.release');
            document.getElementById('rmDeleteForm').hidden = d.deletable !== 'true';
            openModal('rmEditModal');
        }
    });

    /*
     * Selbst-Aktualisieren: alle 5 s den Fingerabdruck holen (`/roadmap/snapshot`). Ändert er sich
     * (Plane-Webhook, Abgleich, jemand anderes hat etwas freigeschaltet), die Seite im Hintergrund
     * laden und nur die Bereiche mit `data-rm-live` austauschen. Filter, Suche und Scrollstand
     * bleiben. Ist gerade ein Dialog offen, wird bis zum Schließen gewartet.
     */
    let baseline = null;
    let pending = false;
    const busy = () => !!document.querySelector('.modal-overlay.active');

    async function swap() {
        const res = await fetch(location.pathname, { credentials: 'same-origin', headers: { 'Accept': 'text/html' } });
        if (!res.ok || res.redirected) return false;
        const doc = new DOMParser().parseFromString(await res.text(), 'text/html');
        document.querySelectorAll('[data-rm-live]').forEach(el => {
            const fresh = doc.querySelector('[data-rm-live="' + el.dataset.rmLive + '"]');
            if (fresh) el.replaceWith(document.importNode(fresh, true));
        });
        applyFilters();
        return true;
    }

    async function check() {
        if (document.hidden) return;
        try {
            const r = await fetch('/roadmap/snapshot', { credentials: 'same-origin', headers: { 'Accept': 'application/json' } });
            if (!r.ok) return;
            const s = await r.json();
            if (baseline === null) { baseline = s.stamp; return; }
            if (s.stamp === baseline && !pending) return;
            if (busy()) { pending = true; return; }
            if (await swap()) { baseline = s.stamp; pending = false; }
        } catch (e) { /* Netz kurz weg: nächster Durchlauf */ }
    }
    if (document.querySelector('[data-rm-live]')) {
        check();
        setInterval(check, 5000);
        document.addEventListener('visibilitychange', check);
    }

    const publishBtn = document.getElementById('rmPublishBtn');
    if (publishBtn) publishBtn.addEventListener('click', async () => {
        const diff = document.getElementById('rmPubDiff');
        const warn = document.getElementById('rmPubWarn');
        const textEl = document.getElementById('rmPubText');
        const confirmBtn = document.getElementById('rmPubConfirm');
        diff.textContent = TEI18n.t('js.deploy.roadmap.loading');
        textEl.textContent = '';
        warn.hidden = true;
        openModal('rmPublishModal');
        const res = await fetch('/roadmap/publish-preview');
        if (!res.ok) {
            diff.textContent = TEI18n.t('js.deploy.roadmap.preview-failed', res.status);
            return;
        }
        const d = await res.json();
        document.getElementById('rmPubBaseline').textContent = TEI18n.t('js.deploy.roadmap.baseline', d.baseline);
        diff.textContent = '';
        const block = (title, items, fmt) => {
            const wrap = document.createElement('div');
            wrap.className = 'rm-diff-block';
            const h = document.createElement('h3');
            h.textContent = title + ' (' + items.length + ')';
            wrap.appendChild(h);
            if (!items.length) {
                const p = document.createElement('p');
                p.className = 'text-hint';
                p.textContent = TEI18n.t('js.deploy.roadmap.none');
                wrap.appendChild(p);
            } else {
                const ul = document.createElement('ul');
                items.forEach(i => {
                    const li = document.createElement('li');
                    li.textContent = fmt(i);
                    ul.appendChild(li);
                });
                wrap.appendChild(ul);
            }
            diff.appendChild(wrap);
        };
        block(TEI18n.t('js.deploy.roadmap.added'), d.added, i => i.title + ' → ' + i.section);
        block(TEI18n.t('js.deploy.roadmap.moved'), d.moved, i => i.title + ': ' + i.from + ' → ' + i.to);
        block(TEI18n.t('js.deploy.roadmap.removed'), d.removed, i => TEI18n.t('js.deploy.roadmap.was', i.title, i.section));
        const same = document.createElement('p');
        same.className = 't-meta t-muted';
        same.textContent = TEI18n.t('js.deploy.roadmap.unchanged', d.unchanged);
        diff.appendChild(same);
        renderDiscord(textEl, d.text);
        const problems = [];
        if (!d.postAvailable) problems.push(TEI18n.t('js.deploy.roadmap.no-post'));
        if (!d.changed) problems.push(TEI18n.t('js.deploy.roadmap.unchanged-all'));
        warn.textContent = problems.join(' ');
        warn.hidden = problems.length === 0;
        confirmBtn.disabled = !d.postAvailable;
    });

    function renderDiscord(target, text) {
        target.textContent = '';
        text.split('\n').forEach(line => {
            const el = document.createElement('div');
            if (line.startsWith('# ')) {
                el.className = 'rm-dc-h1';
                el.textContent = line.slice(2);
            } else if (line.startsWith('- ')) {
                el.className = 'rm-dc-li';
                el.textContent = '• ' + line.slice(2);
            } else if (/^\*\*.*\*\*$/.test(line)) {
                el.className = 'rm-dc-bold';
                el.textContent = line.slice(2, -2);
            } else {
                el.textContent = line || '\u00a0';
            }
            target.appendChild(el);
        });
    }
})();
