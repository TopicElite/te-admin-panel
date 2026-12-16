// txAdmin page (/fivem/txadmin): live status, server control, resources, console, logs, configs.
// Live data arrives as SSE from /fivem/txadmin/live (events conn, status, console-reset, console,
// log-reset, log). Tabs switch without reloading so console and log are not rebuilt each time.
// The maintenance tab brings its own script (fragments/maintenance.html).
// Needs: utils.js (tePost), modal.js (openModal), te-dialog.js (teConfirm, teToast, teNormalizeConfirm).

// Pure ANSI helpers, exposed for src/test/js/txadmin-ansi.test.js.
const TETxAdminAnsi = (function () {
    'use strict';

    // SGR sequences (ESC[…m) plus txAdmin's time marker `{§6ae3763c}` (Unix seconds as 8 hex digits).
    const SEQUENCE = /\x1b\[([0-9;?]*)([A-Za-z])|\{§([0-9a-f]{8})\}/g;

    function emptyStyle() {
        return { fg: null, bg: null, bold: false, fgStyle: null };
    }

    /** Colour of an xterm 256 palette entry; null for 0–15, which the ansi-* classes cover. */
    function xterm256(n) {
        if (n < 16) return null;
        if (n >= 232) { const v = 8 + (n - 232) * 10; return `rgb(${v},${v},${v})`; }
        const i = n - 16, r = Math.floor(i / 36), g = Math.floor(i / 6) % 6, b = i % 6;
        const ch = x => (x ? 55 + x * 40 : 0);
        return `rgb(${ch(r)},${ch(g)},${ch(b)})`;
    }

    /** Applies the parameters of one SGR sequence ("1;31", "" = reset) to the style in place. */
    function applySgr(style, params) {
        const p = params === '' ? [0] : params.split(';').map(n => parseInt(n, 10) || 0);
        for (let i = 0; i < p.length; i++) {
            const c = p[i];
            if (c === 0) Object.assign(style, emptyStyle());
            else if (c === 1) style.bold = true;
            else if (c === 22) style.bold = false;
            else if ((c >= 30 && c <= 37) || (c >= 90 && c <= 97)) { style.fg = c; style.fgStyle = null; }
            else if (c === 39) { style.fg = null; style.fgStyle = null; }
            else if ((c >= 40 && c <= 47) || (c >= 100 && c <= 107)) style.bg = c;
            else if (c === 49) style.bg = null;
            else if (c === 38 && p[i + 1] === 2) { style.fgStyle = `rgb(${p[i + 2] | 0},${p[i + 3] | 0},${p[i + 4] | 0})`; style.fg = null; i += 4; }
            else if (c === 38 && p[i + 1] === 5) { style.fgStyle = xterm256(p[i + 2] | 0); style.fg = null; i += 2; }
            else if ((c === 48) && (p[i + 1] === 2 || p[i + 1] === 5)) { i += p[i + 1] === 2 ? 4 : 2; }
        }
        return style;
    }

    /**
     * Splits off an escape sequence cut at the end of a chunk: txAdmin sends the console in pieces that
     * may end inside one. Only a real start (ESC or ESC[ + digits) is held back, otherwise a stray ESC
     * would wait forever. Returns [text to render now, rest for the next chunk].
     */
    function splitPending(text) {
        const cut = text.lastIndexOf('\x1b');
        if (cut >= 0 && /^\x1b(\[[0-9;?]*)?$/.test(text.slice(cut))) return [text.slice(0, cut), text.slice(cut)];
        return [text, ''];
    }

    return { SEQUENCE, emptyStyle, xterm256, applySgr, splitPending };
})();
if (typeof window !== 'undefined') window.TETxAdminAnsi = TETxAdminAnsi;

(function () {
    'use strict';

    const root = document.getElementById('txadmin-root');
    if (!root) return;

    const cfg = {
        server: root.dataset.server,
        serverName: root.dataset.serverName,
        canControl: root.dataset.canControl === 'true',
        canSchedule: root.dataset.canSchedule === 'true',
        canResources: root.dataset.canResources === 'true',
        canManageResources: root.dataset.canManageResources === 'true',
        canConsole: root.dataset.canConsole === 'true',
        canUseConsole: root.dataset.canUseConsole === 'true',
        canLogs: root.dataset.canLogs === 'true',
    };
    const CONSOLE_MAX = 400000;
    const SYSTEM_LOG_MAX = 2000000;
    const SERVER_LOG_MAX_ENTRIES = 5000;
    const REFRESH_MS = 30000;
    // txAdmin only confirms that a resource command was sent; the new state shows in a later list.
    const RESOURCE_RELOAD_DELAY_MS = 1500;
    const TIME_WITH_SECONDS = { hour: '2-digit', minute: '2-digit', second: '2-digit' };
    const $ = (id) => document.getElementById(id);
    const qs = (params) => new URLSearchParams(Object.assign({ server: cfg.server }, params)).toString();

    let lastStatus = null;

    // --- Tabs ---

    const tabs = Array.from(document.querySelectorAll('[data-tx-tab]'));
    const panels = Array.from(document.querySelectorAll('[data-tx-panel]'));
    const loadedOnce = new Set();

    function markSelected(buttons, attr, name) {
        buttons.forEach(t => {
            const on = t.dataset[attr] === name;
            t.classList.toggle('active', on);
            t.setAttribute('aria-selected', on ? 'true' : 'false');
        });
    }

    function rememberTabInUrl(name) {
        const url = new URL(window.location.href);
        url.searchParams.set('server', cfg.server);
        url.searchParams.set('tab', name);
        history.replaceState(null, '', url);
    }

    function once(key, load) {
        if (loadedOnce.has(key)) return;
        loadedOnce.add(key);
        load();
    }

    function showTab(name) {
        if (!tabs.some(t => t.dataset.txTab === name) && tabs.length) name = tabs[0].dataset.txTab;
        markSelected(tabs, 'txTab', name);
        panels.forEach(p => { p.hidden = p.dataset.txPanel !== name; });
        rememberTabInUrl(name);
        if (name === 'resources') once('resources', loadResources);
        if (name === 'control') loadOnline();
        if (name === 'console') scrollConsole(true);
        if (name === 'logs') once('logs', () => showLog('server'));
        if (name === 'configs') once('configs', loadConfigs);
    }

    // --- Configs ---

    // The list is a server-rendered fragment; the server reads the data folder for it (partly over
    // SSH), so it is only loaded when the tab opens.
    function loadConfigs() {
        const box = $('txConfigs');
        if (!box) return;
        fetch(box.dataset.url, { headers: { 'Accept': 'text/html' } })
            .then(r => { if (!r.ok) throw new Error('HTTP ' + r.status); return r.text(); })
            .then(html => { box.innerHTML = html; })
            .catch(e => {
                box.innerHTML = '';
                const p = document.createElement('p');
                p.className = 't-body t-muted';
                p.textContent = TEI18n.t('js.txadmin.configs-failed', e.message);
                box.appendChild(p);
            });
    }
    tabs.forEach(t => t.addEventListener('click', () => showTab(t.dataset.txTab)));

    // --- Status ---

    function setBadge(el, text, cls) {
        el.textContent = text;
        el.className = 'status-badge' + (cls ? ' ' + cls : '');
    }

    function mkBadge(text, cls) {
        const b = document.createElement('span');
        b.className = 'status-badge ' + cls;
        b.textContent = text;
        return b;
    }

    function fmtDuration(ms) {
        if (!ms || ms < 0) return '—';
        const min = Math.floor(ms / 60000);
        const d = Math.floor(min / 1440), h = Math.floor((min % 1440) / 60), m = min % 60;
        if (d) return TEI18n.t('js.txadmin.duration.days', d, h);
        if (h) return TEI18n.t('js.txadmin.duration.hours', h, m);
        return TEI18n.t('js.txadmin.duration.minutes', m);
    }

    /** Time (and date) in the system time zone of the panel. */
    function fmtZoned(epochMs, withDate) {
        const opts = { hour: '2-digit', minute: '2-digit' };
        if (withDate) Object.assign(opts, { day: '2-digit', month: '2-digit' });
        return TEI18n.dateTime(epochMs, opts);
    }

    /** Reason of a failed live connection in the page language (errorKey + errorDetail of the hub). */
    function connErrorText(c) {
        const detail = c.errorDetail || '';
        switch (c.errorKey) {
            case 'unreachable': return TEI18n.t('js.txadmin.conn.unreachable', detail);
            case 'session-expired': return TEI18n.t('js.txadmin.conn.session-expired');
            case 'shutting-down': return TEI18n.t('js.txadmin.conn.shutting-down');
            case 'closed': return TEI18n.t('js.txadmin.conn.closed', detail);
            case 'panel': return TEI18n.t('js.txadmin.conn.panel-lost');
            default: return c.error || '';
        }
    }

    function renderConn(c) {
        const el = $('txConn');
        const failed = !c.connected && (c.errorKey || c.error);
        if (c.connected) setBadge(el, TEI18n.t('js.txadmin.conn.live'), 'active');
        else if (failed) setBadge(el, TEI18n.t('js.txadmin.conn.disconnected'), 'inactive');
        else setBadge(el, TEI18n.t('js.txadmin.conn.connecting'), 'warning');
        const err = $('txConnError');
        err.textContent = failed ? connErrorText(c) : '';
        err.style.display = failed ? 'block' : 'none';
    }

    function renderHealth(s, health) {
        if (s.health === 'ONLINE') setBadge(health, TEI18n.t('js.txadmin.health.online'), 'active');
        else if (s.health === 'PARTIAL') setBadge(health, TEI18n.t('js.txadmin.health.partial'), 'warning');
        else if (s.running) setBadge(health, TEI18n.t('js.txadmin.health.starting'), 'warning');
        else setBadge(health, TEI18n.t('js.txadmin.health.stopped'), 'inactive');
        health.title = s.healthReason || '';
    }

    function renderNextRestart(s) {
        const next = $('txNext');
        const badge = $('txNextBadge');
        badge.innerHTML = '';
        if (!s.nextRestartAt) {
            next.textContent = TEI18n.t('js.txadmin.next.none');
            return;
        }
        const inMin = Math.max(0, Math.round((s.nextRestartAt - Date.now()) / 60000));
        const sameDay = fmtZoned(s.nextRestartAt, true).slice(0, 6) === fmtZoned(Date.now(), true).slice(0, 6);
        next.textContent = TEI18n.t('js.txadmin.next.at', fmtZoned(s.nextRestartAt, !sameDay), fmtDuration(inMin * 60000));
        if (s.nextSkip) badge.appendChild(mkBadge(TEI18n.t('js.txadmin.next.skipped'), 'warning'));
        if (s.nextIsTemp) badge.appendChild(mkBadge(TEI18n.t('js.txadmin.next.once'), 'count'));
    }

    // The skip button undoes a skip, cancels a one-off restart or skips the next scheduled one.
    function skipMode(s) {
        if (s.nextSkip) {
            return {
                action: 'unskip',
                button: TEI18n.t('js.txadmin.unskip.button'),
                confirm: TEI18n.t('js.txadmin.unskip.confirm'),
                title: TEI18n.t('js.txadmin.unskip.title'),
                label: TEI18n.t('js.txadmin.unskip.label'),
            };
        }
        if (s.nextIsTemp) {
            return {
                action: 'skip',
                button: TEI18n.t('js.txadmin.cancel-once.button'),
                confirm: TEI18n.t('js.txadmin.cancel-once.confirm'),
                title: TEI18n.t('js.txadmin.cancel-once.title'),
                label: TEI18n.t('js.txadmin.cancel-once.label'),
            };
        }
        return {
            action: 'skip',
            button: TEI18n.t('js.txadmin.skip.button'),
            confirm: TEI18n.t('js.txadmin.skip.confirm'),
            title: TEI18n.t('js.txadmin.skip.title'),
            label: TEI18n.t('js.txadmin.skip.label'),
        };
    }

    function renderSkipButton(s) {
        const skipBtn = $('txSkipBtn');
        if (!skipBtn) return;
        const form = $('txSkipForm');
        const mode = skipMode(s);
        skipBtn.disabled = !s.nextRestartAt;
        $('txSkipAction').value = mode.action;
        skipBtn.textContent = mode.button;
        form.dataset.teConfirm = mode.confirm;
        form.dataset.teConfirmTitle = mode.title;
        form.dataset.teConfirmLabel = mode.label;
    }

    function renderStatus(s) {
        lastStatus = s;
        const health = $('txHealth');
        if (!s.hasStatus) { setBadge(health, '—', ''); return; }
        renderHealth(s, health);
        $('txUptime').textContent = s.running ? fmtDuration(s.uptimeMs) : '—';
        renderNextRestart(s);
        const start = $('txStartBtn');
        if (start) start.disabled = !!s.running;
        renderSkipButton(s);
    }

    // Keeps the relative time ("in 12 min") current without a new status packet.
    setInterval(() => { if (lastStatus) renderStatus(lastStatus); }, REFRESH_MS);

    // --- Server control (stop/restart dialog with typed server name) ---

    document.querySelectorAll('[data-tx-server-action]').forEach(btn => {
        btn.addEventListener('click', () => openServerModal(btn.dataset.txServerAction));
    });

    function openServerModal(action) {
        $('txServerAction').value = action;
        $('txConfirmName').value = '';
        $('txServerConfirm').disabled = true;
        if (action === 'stop') {
            $('txServerModalTitle').textContent = TEI18n.t('js.txadmin.server.stop.title', cfg.serverName);
            $('txServerModalText').textContent = TEI18n.t('js.txadmin.server.stop.text');
            $('txServerConfirm').textContent = TEI18n.t('js.txadmin.server.stop.button');
        } else {
            $('txServerModalTitle').textContent = TEI18n.t('js.txadmin.server.restart.title', cfg.serverName);
            $('txServerModalText').textContent = TEI18n.t('js.txadmin.server.restart.text');
            $('txServerConfirm').textContent = TEI18n.t('js.txadmin.server.restart.button');
        }
        loadPlayers();
        openModal('txServerModal');
        setTimeout(() => $('txConfirmName').focus(), 50);
    }

    const confirmInput = $('txConfirmName');
    if (confirmInput) {
        confirmInput.addEventListener('input', () => {
            $('txServerConfirm').disabled = teNormalizeConfirm(confirmInput.value) !== teNormalizeConfirm(cfg.serverName);
        });
    }

    function renderPlayerNames(list, players) {
        list.innerHTML = '';
        players.forEach(p => {
            const row = document.createElement('div');
            row.style.padding = '3px 0';
            row.textContent = `#${p.id}  ${p.name}`;
            list.appendChild(row);
        });
    }

    async function loadPlayers() {
        const list = $('txPlayerList');
        const hint = $('txPlayersHint');
        list.textContent = TEI18n.t('js.txadmin.loading');
        hint.style.display = 'none';
        try {
            const data = await (await fetch('/fivem/txadmin/players?' + qs({}))).json();
            if (!data.count) { list.textContent = TEI18n.t('js.txadmin.players.nobody'); return; }
            $('txPlayersHead').textContent = TEI18n.t('js.txadmin.players.head', data.count);
            hint.style.display = 'block';
            if (data.namesHidden) {
                list.textContent = TEI18n.t('js.txadmin.players.names-hidden', data.count);
                return;
            }
            renderPlayerNames(list, data.players);
        } catch (e) {
            // The action must not fail just because the list cannot be loaded.
            list.textContent = TEI18n.t('js.txadmin.players.unavailable-ask');
            hint.style.display = 'block';
        }
    }

    // --- Players online (overview) ---

    let online = null;

    function showOtherServerNote(count) {
        $('txOnlineTableWrap').style.display = 'none';
        $('txOnlineSearch').style.display = 'none';
        const note = $('txOnlineNote');
        note.style.display = 'block';
        note.textContent = TEI18n.t('js.txadmin.online.other-server', count);
        $('txOnlineCount').style.display = 'none';
    }

    // Names and characters exist only for the server of this panel; others report just a count.
    async function loadOnline() {
        const body = $('txOnlineBody');
        if (!body) return;
        try {
            const data = await (await fetch('/fivem/txadmin/online?' + qs({}))).json();
            if (!data.available) {
                online = null;
                showOtherServerNote(data.count);
                return;
            }
            online = data;
            renderOnline();
        } catch (e) {
            body.innerHTML = '';
            body.appendChild(msgRow(TEI18n.t('js.txadmin.online.unavailable')));
        }
    }

    function link(href, text, allowed) {
        if (!allowed || !href) {
            const span = document.createElement('span');
            span.textContent = text;
            return span;
        }
        const a = document.createElement('a');
        a.href = href;
        a.textContent = text;
        return a;
    }

    function cell(text, className) {
        const td = document.createElement('td');
        if (className) td.className = className;
        if (text != null) td.textContent = text;
        return td;
    }

    function matchesOnline(p, q) {
        return !q || [String(p.id), p.playerName, p.username, p.charName || '', p.charIdentifier || '']
            .some(v => v.toLowerCase().includes(q));
    }

    function onlineRow(p) {
        const tr = document.createElement('tr');
        const discord = cell();
        discord.appendChild(link('/user/' + p.discordId + '/view', p.username || p.discordId, online.canViewUser));
        const charTd = cell();
        if (p.charIdentifier) {
            charTd.appendChild(link(p.charPath, p.charName || p.charIdentifier, online.canViewChar));
        } else {
            charTd.className = 't-muted';
            charTd.textContent = TEI18n.t('js.txadmin.online.no-character');
        }
        tr.append(cell('#' + p.id), cell(p.playerName || '—'), discord, charTd);
        return tr;
    }

    function renderOnline() {
        if (!online) return;
        const body = $('txOnlineBody');
        const q = ($('txOnlineSearch').value || '').trim().toLowerCase();
        const rows = online.players.filter(p => matchesOnline(p, q));
        const count = $('txOnlineCount');
        count.style.display = 'inline-flex';
        count.textContent = q ? TEI18n.t('js.txadmin.count', rows.length, online.players.length) : String(online.players.length);
        body.innerHTML = '';
        if (!rows.length) {
            body.appendChild(msgRow(online.players.length ? TEI18n.t('js.txadmin.online.no-match') : TEI18n.t('js.txadmin.players.nobody')));
            return;
        }
        const frag = document.createDocumentFragment();
        rows.forEach(p => frag.appendChild(onlineRow(p)));
        body.appendChild(frag);
    }

    if ($('txOnlineBody')) {
        $('txOnlineSearch').addEventListener('input', renderOnline);
        $('txOnlineReload').addEventListener('click', loadOnline);
        // Refresh while the overview is open and the browser tab is visible.
        setInterval(() => {
            const panel = document.querySelector('[data-tx-panel="control"]');
            if (panel && !panel.hidden && !document.hidden) loadOnline();
        }, REFRESH_MS);
    }

    // --- Resources ---

    let resources = [];

    function showResourceMessage(text) {
        const body = $('txResBody');
        body.innerHTML = '';
        body.appendChild(msgRow(text));
    }

    async function loadResources() {
        showResourceMessage(TEI18n.t('js.txadmin.loading'));
        try {
            const data = await (await fetch('/fivem/txadmin/resources?' + qs({}))).json();
            if (data.error) { showResourceMessage(data.error); return; }
            resources = data.resources || [];
            renderResources();
        } catch (e) {
            showResourceMessage(TEI18n.t('js.txadmin.resources.unavailable'));
        }
    }

    function msgRow(text) {
        const tr = document.createElement('tr');
        const td = cell(text, 't-muted');
        td.colSpan = 5;
        tr.appendChild(td);
        return tr;
    }

    function statusBadge(status) {
        const map = {
            started: [TEI18n.t('js.txadmin.resources.started'), 'active'],
            stopped: [TEI18n.t('js.txadmin.resources.stopped'), 'inactive'],
            starting: [TEI18n.t('js.txadmin.resources.starting'), 'warning'],
            stopping: [TEI18n.t('js.txadmin.resources.stopping'), 'warning'],
        };
        const [text, cls] = map[status] || [status || '?', 'warning'];
        return mkBadge(text, cls);
    }

    function matchesResource(r, q, filter) {
        const textMatches = !q || r.name.toLowerCase().includes(q) || r.group.toLowerCase().includes(q);
        const statusMatches = !filter || (filter === 'started' ? r.status === 'started' : r.status !== 'started');
        return textMatches && statusMatches;
    }

    function resourceActionsCell(r) {
        const actions = document.createElement('td');
        const wrap = document.createElement('div');
        wrap.className = 'tx-res-actions';
        if (r.status === 'started') {
            wrap.append(resBtn(TEI18n.t('js.txadmin.resources.restart'), 'restart', r.name), resBtn(TEI18n.t('js.txadmin.resources.stop'), 'stop', r.name));
        } else {
            wrap.append(resBtn(TEI18n.t('js.txadmin.resources.start'), 'start', r.name), resBtn(TEI18n.t('js.txadmin.resources.ensure'), 'ensure', r.name));
        }
        actions.appendChild(wrap);
        return actions;
    }

    function resourceRow(r) {
        const tr = document.createElement('tr');
        const name = cell();
        const code = document.createElement('code');
        code.textContent = r.name;
        name.appendChild(code);
        if (r.description) name.title = r.description;
        const status = cell();
        status.appendChild(statusBadge(r.status));
        tr.append(name, cell(r.group, 't-muted'), status, cell(r.version || '', 't-muted'));
        if (cfg.canManageResources) tr.appendChild(resourceActionsCell(r));
        return tr;
    }

    function renderResources() {
        const q = ($('txResSearch').value || '').trim().toLowerCase();
        const rows = resources.filter(r => matchesResource(r, q, $('txResFilter').value));
        const body = $('txResBody');
        body.innerHTML = '';
        const count = $('txResCount');
        count.style.display = 'inline-flex';
        count.textContent = TEI18n.t('js.txadmin.count', rows.length, resources.length);
        if (!rows.length) { body.appendChild(msgRow(TEI18n.t('js.txadmin.resources.none'))); return; }
        const frag = document.createDocumentFragment();
        rows.forEach(r => frag.appendChild(resourceRow(r)));
        body.appendChild(frag);
    }

    function resBtn(label, action, name) {
        const b = document.createElement('button');
        b.type = 'button';
        b.className = 'btn btn-sm' + (action === 'stop' ? ' btn-danger' : '');
        b.textContent = label;
        b.setAttribute('aria-label', `${label}: ${name}`);
        b.addEventListener('click', () => resourceAction(action, name));
        return b;
    }

    function resText(action) {
        switch (action) {
            case 'start': return [TEI18n.t('js.txadmin.resources.start.title'), TEI18n.t('js.txadmin.resources.start')];
            case 'stop': return [TEI18n.t('js.txadmin.resources.stop.title'), TEI18n.t('js.txadmin.resources.stop')];
            case 'ensure': return [TEI18n.t('js.txadmin.resources.ensure.title'), TEI18n.t('js.txadmin.resources.run')];
            case 'restart': return [TEI18n.t('js.txadmin.resources.restart.title'), TEI18n.t('js.txadmin.resources.restart')];
            default: return [TEI18n.t('js.txadmin.resources.refresh.title'), 'refresh'];
        }
    }

    function confirmResourceAction(action, name) {
        const [title, label] = resText(action);
        return teConfirm({
            title,
            body: action === 'refresh'
                ? TEI18n.t('js.txadmin.resources.refresh.body', cfg.serverName)
                : TEI18n.t('js.txadmin.resources.action.body', label, name, cfg.serverName),
            confirmLabel: label,
            level: action === 'stop' ? 'destructive' : 'normal',
        });
    }

    async function resourceAction(action, name) {
        if (!await confirmResourceAction(action, name)) return;
        try {
            const res = await tePost('/fivem/txadmin/resources', { server: cfg.server, action, resource: name || '' });
            const data = await res.json();
            teToast(data.message || (data.success ? TEI18n.t('js.txadmin.sent') : TEI18n.t('js.txadmin.failed')), { level: data.success ? 'normal' : 'destructive' });
            setTimeout(loadResources, RESOURCE_RELOAD_DELAY_MS);
        } catch (e) {
            teToast(TEI18n.t('js.txadmin.action-failed'), { level: 'destructive' });
        }
    }

    if ($('txResBody')) {
        $('txResSearch').addEventListener('input', renderResources);
        $('txResFilter').addEventListener('change', renderResources);
        $('txResReload').addEventListener('click', loadResources);
        const refresh = $('txResRefresh');
        if (refresh) refresh.addEventListener('click', () => resourceAction('refresh', ''));
    }

    // --- Console ---

    const consoleEl = $('txConsole');

    function nearBottom(el) {
        return el.scrollHeight - el.scrollTop - el.clientHeight < 40;
    }

    function scrollConsole(force) {
        if (!consoleEl) return;
        if (force || $('txAutoscroll').checked) consoleEl.scrollTop = consoleEl.scrollHeight;
    }

    function tsLabel(hex) {
        return TEI18n.dateTime(parseInt(hex, 16) * 1000, TIME_WITH_SECONDS);
    }

    // Turns the SGR colours of FXServer/txAdmin output into <span class="ansi-…">. The current colour
    // and a sequence cut at the end of a chunk carry over to the next chunk. txAdmin's time marker
    // becomes a grey time at the start of a line (as in txAdmin's own UI) and is dropped mid-line.
    function ansiRenderer(el, maxChars) {
        const ansi = TETxAdminAnsi;
        let style = ansi.emptyStyle();
        let pending = '';
        let chars = 0;
        let atLineStart = true;

        function node(text) {
            if (!style.fg && !style.bg && !style.bold && !style.fgStyle) return document.createTextNode(text);
            const span = document.createElement('span');
            const cls = [];
            if (style.fg) cls.push('ansi-' + style.fg);
            if (style.bg) cls.push('ansi-bg-' + style.bg);
            if (style.bold) cls.push('ansi-bold');
            if (cls.length) span.className = cls.join(' ');
            if (style.fgStyle) span.style.color = style.fgStyle;
            span.textContent = text;
            return span;
        }

        function timeNode(hex) {
            const ts = document.createElement('span');
            ts.className = 'ansi-ts';
            ts.textContent = tsLabel(hex) + ' ';
            return ts;
        }

        // Keeps the DOM small: from twice the limit on, whole nodes are dropped from the front.
        function trim() {
            if (chars <= maxChars * 2) return;
            while (el.firstChild && chars > maxChars) {
                chars -= el.firstChild.textContent.length;
                el.removeChild(el.firstChild);
            }
        }

        function render(text) {
            const frag = document.createDocumentFragment();
            const add = n => { frag.appendChild(n); chars += n.textContent.length; };
            const emit = t => { add(node(t)); atLineStart = t.endsWith('\n'); };
            const re = ansi.SEQUENCE;
            let last = 0, m;
            re.lastIndex = 0;
            while ((m = re.exec(text)) !== null) {
                if (m.index > last) emit(text.slice(last, m.index));
                if (m[3]) {
                    if (atLineStart) add(timeNode(m[3]));
                } else if (m[2] === 'm') {
                    ansi.applySgr(style, m[1]);
                }
                last = re.lastIndex;
            }
            if (last < text.length) emit(text.slice(last));
            return frag;
        }

        return {
            append(text) {
                const [now, rest] = ansi.splitPending(pending + text);
                pending = rest;
                el.appendChild(render(now));
                trim();
            },
            reset() {
                el.textContent = '';
                style = ansi.emptyStyle(); pending = ''; chars = 0; atLineStart = true;
            },
        };
    }

    const consoleAnsi = consoleEl ? ansiRenderer(consoleEl, CONSOLE_MAX) : null;

    function consoleSet(text) {
        if (!consoleEl) return;
        consoleAnsi.reset();
        consoleAnsi.append(text.length > CONSOLE_MAX ? text.slice(-CONSOLE_MAX) : text);
        scrollConsole(true);
    }

    function consoleAppend(text) {
        if (!consoleEl || !text) return;
        const stick = $('txAutoscroll').checked && nearBottom(consoleEl);
        consoleAnsi.append(text);
        if (stick) scrollConsole(true);
    }

    if (consoleEl) {
        $('txConsoleClear').addEventListener('click', () => consoleAnsi.reset());
    }

    function initConsoleCommands(form) {
        const input = $('txConsoleCmd');
        const sent = [];
        let histPos = 0;
        form.addEventListener('submit', async (ev) => {
            ev.preventDefault();
            const command = input.value.trim();
            if (!command) return;
            input.disabled = true;
            try {
                const data = await (await tePost('/fivem/txadmin/console', { server: cfg.server, command })).json();
                if (data.success) {
                    sent.push(command);
                    histPos = sent.length;
                    input.value = '';
                } else {
                    teToast(data.message || TEI18n.t('js.txadmin.console.not-sent'), { level: 'destructive' });
                }
            } catch (e) {
                teToast(TEI18n.t('js.txadmin.console.not-sent'), { level: 'destructive' });
            } finally {
                input.disabled = false;
                input.focus();
            }
        });
        input.addEventListener('keydown', (ev) => {
            if (ev.key === 'ArrowUp' && histPos > 0) { histPos--; input.value = sent[histPos]; ev.preventDefault(); }
            else if (ev.key === 'ArrowDown' && histPos < sent.length) { histPos++; input.value = sent[histPos] || ''; ev.preventDefault(); }
        });
    }

    const cmdForm = $('txConsoleForm');
    if (cmdForm) initConsoleCommands(cmdForm);

    // --- Logs ---

    const serverLog = [];
    const serverLogEl = $('txServerLog');
    let olderExhausted = false;

    function logLine(e) {
        const t = TEI18n.dateTime(e.ts, TIME_WITH_SECONDS);
        const src = e.srcId ? `[${e.srcId}] ${e.srcName}` : e.srcName;
        return `[${t}] ${src}: ${e.msg}`;
    }

    function renderServerLog() {
        if (!serverLogEl) return;
        const q = ($('txLogSearch').value || '').trim().toLowerCase();
        const stick = nearBottom(serverLogEl);
        const lines = serverLog.map(logLine).filter(l => !q || l.toLowerCase().includes(q));
        serverLogEl.textContent = lines.join('\n');
        if (stick) serverLogEl.scrollTop = serverLogEl.scrollHeight;
    }

    function logAppend(entries) {
        serverLog.push(...entries);
        if (serverLog.length > SERVER_LOG_MAX_ENTRIES) serverLog.splice(0, serverLog.length - SERVER_LOG_MAX_ENTRIES);
        renderServerLog();
    }

    // Prepends older entries and keeps the visible part of the log where it was.
    async function loadOlderServerLog() {
        if (olderExhausted || !serverLog.length) return;
        const btn = $('txLogOlder');
        btn.disabled = true;
        try {
            const data = await (await fetch('/fivem/txadmin/logs/server-older?' + qs({ ref: serverLog[0].ts }))).json();
            if (data.error) { teToast(data.error, { level: 'destructive' }); return; }
            serverLog.unshift(...(data.log || []));
            olderExhausted = !!data.boundary;
            const keep = serverLogEl.scrollHeight - serverLogEl.scrollTop;
            renderServerLog();
            serverLogEl.scrollTop = serverLogEl.scrollHeight - keep;
            if (olderExhausted) btn.textContent = TEI18n.t('js.txadmin.logs.start-reached');
        } catch (e) {
            teToast(TEI18n.t('js.txadmin.logs.older-failed'), { level: 'destructive' });
        } finally {
            btn.disabled = olderExhausted;
        }
    }

    if (serverLogEl) {
        $('txLogSearch').addEventListener('input', renderServerLog);
        $('txLogOlder').addEventListener('click', loadOlderServerLog);
    }

    const logTabs = Array.from(document.querySelectorAll('[data-tx-log]'));
    const logPanels = Array.from(document.querySelectorAll('[data-tx-log-panel]'));
    const logLoaded = new Set();

    function showLog(name) {
        markSelected(logTabs, 'txLog', name);
        logPanels.forEach(p => { p.hidden = p.dataset.txLogPanel !== name; });
        if ((name === 'action' || name === 'console') && !logLoaded.has(name)) {
            logLoaded.add(name);
            loadSystemLog(name);
        }
        if (name === 'server' && serverLogEl) serverLogEl.scrollTop = serverLogEl.scrollHeight;
    }
    logTabs.forEach(t => t.addEventListener('click', () => showLog(t.dataset.txLog)));
    document.querySelectorAll('[data-tx-log-reload]').forEach(b =>
        b.addEventListener('click', () => loadSystemLog(b.dataset.txLogReload)));

    // The system log is ANSI-coloured like the console.
    async function loadSystemLog(scope) {
        const el = scope === 'action' ? $('txLogAction') : $('txLogConsole');
        el.textContent = TEI18n.t('js.txadmin.loading');
        try {
            const data = await (await fetch('/fivem/txadmin/logs/system?' + qs({ scope }))).json();
            if (data.error) { el.textContent = data.error; return; }
            const r = ansiRenderer(el, SYSTEM_LOG_MAX);
            r.reset();
            r.append(data.data || TEI18n.t('js.txadmin.logs.empty'));
            el.scrollTop = el.scrollHeight;
        } catch (e) {
            el.textContent = TEI18n.t('js.txadmin.logs.unavailable');
        }
    }

    // --- Live (SSE) ---

    function parse(ev) {
        try { return JSON.parse(ev.data); } catch (e) { return null; }
    }

    function resetServerLog(entries) {
        serverLog.length = 0;
        olderExhausted = false;
        logAppend(entries);
    }

    function connect() {
        const es = new EventSource('/fivem/txadmin/live?' + qs({}));
        const on = (name, handle) => es.addEventListener(name, ev => { const d = parse(ev); if (d) handle(d); });
        on('conn', renderConn);
        on('status', renderStatus);
        on('console-reset', d => consoleSet(d.text || ''));
        on('console', d => consoleAppend(d.text || ''));
        on('log-reset', resetServerLog);
        on('log', logAppend);
        // EventSource reconnects by itself; until then show honestly that nothing arrives.
        es.onerror = () => renderConn({ connected: false, errorKey: 'panel' });
    }

    showTab(root.dataset.tab);
    // Without txAdmin access for this server only the maintenance tab exists, so no live stream.
    if (root.dataset.live === 'true') connect();
})();
