/* =============================================
   Deploy form — Plane tickets and the "Internal only" switch
   Shared by deploy/create.html and deploy/edit.html, included after deploy-form.js.
   Expects window.DEPLOY_FORM_CONFIG = { csrfToken, csrfHeader, initialTickets, planeEnabled }.
   ============================================= */
(function () {
    const cfg = window.DEPLOY_FORM_CONFIG || {};
    const CSRF_TOKEN = cfg.csrfToken || '';
    const CSRF_HEADER = cfg.csrfHeader || 'X-CSRF-TOKEN';
    const MAX_TICKETS = 10;

    const hiddenInput = document.getElementById('planeTickets');
    const tagsEl = document.getElementById('planeTicketTags');
    const searchInput = document.getElementById('planeTicketSearch');
    const resultsEl = document.getElementById('planeTicketResults');
    const suggestEl = document.getElementById('planeTicketSuggest');
    const changelogInput = document.getElementById('changelogMessage');
    const filePathsInput = document.getElementById('filePaths');
    const internalBox = document.getElementById('changelogInternal');
    const changelogHint = document.getElementById('changelogHint');

    if (internalBox && changelogHint) {
        const applyInternal = () => {
            changelogHint.textContent = internalBox.checked
                ? TEI18n.t('js.deploy.plane.hint.internal')
                : TEI18n.t('js.deploy.plane.hint.public');
        };
        internalBox.addEventListener('change', applyInternal);
        applyInternal();
    }

    if (!hiddenInput || !tagsEl) return;

    const tickets = new Map();
    (Array.isArray(cfg.initialTickets) ? cfg.initialTickets : []).forEach(key => tickets.set(key, { key }));

    function syncHidden() {
        hiddenInput.value = Array.from(tickets.keys()).join(',');
    }

    function renderTickets() {
        tagsEl.textContent = '';
        tickets.forEach(t => {
            const tag = document.createElement('span');
            tag.className = 'dform-chip';
            const label = document.createElement(t.url ? 'a' : 'span');
            if (t.url) {
                label.href = t.url;
                label.target = '_blank';
                label.rel = 'noopener';
            }
            const keyEl = document.createElement('span');
            keyEl.className = 'dform-chip-key';
            keyEl.textContent = t.key;
            label.appendChild(keyEl);
            if (t.title) label.appendChild(document.createTextNode(' ' + t.title));
            tag.appendChild(label);
            if (t.state) {
                const st = document.createElement('span');
                st.className = 'dform-chip-state';
                st.textContent = '· ' + t.state;
                tag.appendChild(st);
            }
            const remove = document.createElement('button');
            remove.type = 'button';
            remove.textContent = '×';
            remove.setAttribute('aria-label', TEI18n.t('js.deploy.plane.remove', t.key));
            remove.className = 'dform-chip-remove';
            remove.addEventListener('click', () => {
                tickets.delete(t.key);
                renderTickets();
                scheduleSuggest();
            });
            tag.appendChild(remove);
            tagsEl.appendChild(tag);
        });
        syncHidden();
    }

    function playerTitle(title) {
        return (title || '').replace(/^\s*(\[[^\]]*\]\s*)+/, '').trim();
    }

    function addTicket(hit) {
        if (tickets.has(hit.key)) return;
        if (tickets.size >= MAX_TICKETS) {
            teToast(TEI18n.t('js.deploy.plane.max', MAX_TICKETS), { level: 'error' });
            return;
        }
        tickets.set(hit.key, hit);
        renderTickets();
        if (changelogInput && !changelogInput.value.trim() && hit.title) {
            changelogInput.value = playerTitle(hit.title).slice(0, 200);
            changelogInput.dispatchEvent(new Event('input'));
            teToast(TEI18n.t('js.deploy.plane.text-taken'), { level: 'info' });
        }
        scheduleSuggest();
    }

    renderTickets();

    if (!cfg.planeEnabled || !searchInput || !resultsEl) return;

    const cache = new Map();
    let searchTimer = null;
    let activeIndex = -1;
    let currentHits = [];

    async function fetchSearch(q) {
        if (cache.has(q)) return cache.get(q);
        const res = await fetch('/api/deploy/plane/search?q=' + encodeURIComponent(q), {
            headers: { [CSRF_HEADER]: CSRF_TOKEN }
        });
        if (!res.ok) throw new Error(String(res.status));
        const hits = await res.json();
        cache.set(q, hits);
        return hits;
    }

    function closeResults() {
        resultsEl.hidden = true;
        resultsEl.textContent = '';
        currentHits = [];
        activeIndex = -1;
    }

    function hitRow(hit, index) {
        const row = document.createElement('button');
        row.type = 'button';
        row.setAttribute('role', 'option');
        row.dataset.index = String(index);
        row.className = 'dform-result';
        const key = document.createElement('span');
        key.className = 'dform-result-key';
        key.textContent = hit.key;
        const title = document.createElement('span');
        title.className = 'dform-result-title';
        title.textContent = hit.title;
        const state = document.createElement('span');
        state.className = 'dform-result-state';
        state.textContent = hit.state + (hit.open ? '' : TEI18n.t('js.deploy.plane.closed'));
        row.append(key, title, state);
        if (tickets.has(hit.key)) row.classList.add('is-linked');
        row.addEventListener('mousedown', e => e.preventDefault());
        row.addEventListener('click', () => {
            addTicket(hit);
            searchInput.value = '';
            closeResults();
        });
        return row;
    }

    function highlight() {
        Array.from(resultsEl.children).forEach((el, i) => {
            el.classList.toggle('is-active', i === activeIndex);
            el.setAttribute('aria-selected', i === activeIndex ? 'true' : 'false');
        });
    }

    function showHits(hits) {
        resultsEl.textContent = '';
        currentHits = hits;
        activeIndex = hits.length ? 0 : -1;
        if (!hits.length) {
            const empty = document.createElement('div');
            empty.className = 'text-hint';
            empty.textContent = TEI18n.t('js.deploy.plane.none');
            resultsEl.appendChild(empty);
        } else {
            hits.forEach((hit, i) => resultsEl.appendChild(hitRow(hit, i)));
        }
        resultsEl.hidden = false;
        highlight();
    }

    searchInput.addEventListener('input', () => {
        clearTimeout(searchTimer);
        const q = searchInput.value.trim();
        if (q.length < 2) {
            closeResults();
            return;
        }
        searchTimer = setTimeout(async () => {
            try {
                const hits = await fetchSearch(q);
                if (searchInput.value.trim() === q) showHits(hits);
            } catch (e) {
                resultsEl.textContent = '';
                const err = document.createElement('div');
                err.className = 'text-hint is-error';
                err.textContent = TEI18n.t('js.deploy.plane.unreachable');
                resultsEl.appendChild(err);
                resultsEl.hidden = false;
            }
        }, 250);
    });

    searchInput.addEventListener('keydown', e => {
        if (e.key === 'Enter') {
            e.preventDefault();
            if (activeIndex >= 0 && currentHits[activeIndex]) {
                addTicket(currentHits[activeIndex]);
                searchInput.value = '';
                closeResults();
            }
        } else if (e.key === 'ArrowDown' && currentHits.length) {
            e.preventDefault();
            activeIndex = (activeIndex + 1) % currentHits.length;
            highlight();
        } else if (e.key === 'ArrowUp' && currentHits.length) {
            e.preventDefault();
            activeIndex = (activeIndex - 1 + currentHits.length) % currentHits.length;
            highlight();
        } else if (e.key === 'Escape') {
            closeResults();
        }
    });

    searchInput.addEventListener('blur', () => setTimeout(closeResults, 150));

    tickets.forEach(async (t) => {
        try {
            const hit = (await fetchSearch(t.key)).find(h => h.key === t.key);
            if (hit) {
                tickets.set(t.key, hit);
                renderTickets();
            }
        } catch (e) { /* the short key alone is enough */ }
    });

    let suggestTimer = null;

    function scheduleSuggest() {
        if (!suggestEl) return;
        clearTimeout(suggestTimer);
        suggestTimer = setTimeout(loadSuggest, 700);
    }

    async function loadSuggest() {
        const text = changelogInput ? changelogInput.value.trim() : '';
        const paths = (filePathsInput ? filePathsInput.value : '').split('\n').filter(p => p.trim());
        if (!text && !paths.length) {
            suggestEl.hidden = true;
            return;
        }
        try {
            const res = await fetch('/api/deploy/plane/suggest', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json', [CSRF_HEADER]: CSRF_TOKEN },
                body: JSON.stringify({ text, paths, exclude: Array.from(tickets.keys()) })
            });
            if (!res.ok) return;
            const hits = await res.json();
            suggestEl.textContent = '';
            if (!hits.length) {
                suggestEl.hidden = true;
                return;
            }
            const label = document.createElement('span');
            label.textContent = TEI18n.t('js.deploy.plane.suggest');
            suggestEl.appendChild(label);
            hits.forEach(hit => {
                const btn = document.createElement('button');
                btn.type = 'button';
                btn.className = 'btn btn-sm';
                btn.title = hit.state;
                btn.textContent = '+ ' + hit.key + ' ' + hit.title;
                btn.addEventListener('click', () => addTicket(hit));
                suggestEl.appendChild(btn);
            });
            suggestEl.hidden = false;
        } catch (e) {
            suggestEl.hidden = true;
        }
    }

    if (changelogInput) changelogInput.addEventListener('input', scheduleSuggest);
    if (filePathsInput) filePathsInput.addEventListener('change', scheduleSuggest);
    scheduleSuggest();
})();
