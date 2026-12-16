// Editor of one txAdmin config (/fivem/txadmin/configs/{id}, fivem/txadmin-config.html): Ctrl+S saves,
// Tab indents, diff against another server, revisions from the history, role filter. Everything that
// writes is a normal form (CSRF in the form, confirmation via data-te-confirm).

// Syntax highlighting for .cfg, exposed for src/test/js/txadmin-config-highlight.test.js. A small
// tokenizer of our own because the panel loads no libraries from a CDN. The file is foreign text:
// every token is escaped before it goes into innerHTML.
const TETxConfigHighlight = (function () {
    'use strict';

    // Regex instead of escapeHtml(): this runs for every token on each keystroke, without a DOM node.
    const ESC = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' };
    const esc = (t) => t.replace(/[&<>"]/g, c => ESC[c]);
    const span = (cls, t) => '<span class="hl-' + cls + '">' + esc(t) + '</span>';
    const SET_CMDS = /^(set|setr|sets|seta)$/i;
    const RES_CMDS = /^(ensure|start|stop|restart)$/i;
    const PRIN_CMDS = /^(add_ace|remove_ace|add_principal|remove_principal|add_unsafe_child_process_permission)$/i;
    const PUNCT = /^[\[\]{},:]+$/;
    const TOKEN = /("(?:[^"\\]|\\.)*"?)|(\s+(?:#|\/\/).*$)|(\s+)|([^\s"]+)/g;

    function principalWord(word) {
        if (/^allow$/i.test(word)) return 'allow';
        if (/^deny$/i.test(word)) return 'deny';
        return 'prin';
    }

    /** Highlight class of a bare word: the first word is the command, the rest depends on it. */
    function classifyWord(word, idx, cmd) {
        if (/^(true|false)$/i.test(word)) return 'bool';
        if (/^-?\d+(\.\d+)?$/.test(word)) return 'num';
        if (idx === 0) return PUNCT.test(word) ? 'punct' : 'cmd';
        if (cmd && SET_CMDS.test(cmd)) return idx === 1 ? 'var' : 'str';
        if (cmd && RES_CMDS.test(cmd)) return 'res';
        if (cmd && /^exec$/i.test(cmd)) return word.startsWith('@') ? 'res' : 'path';
        if (cmd && PRIN_CMDS.test(cmd)) return principalWord(word);
        if (/^\[.*\]$/.test(word) || word.startsWith('@')) return 'res';
        if (PUNCT.test(word)) return 'punct';
        return null;
    }

    // Numbers and true/false are coloured even inside "[150," of a JSON continuation line.
    function jsonWord(word) {
        return word.replace(/(-?\d+(?:\.\d+)?)|(true|false)|([\[\]{},:]+)|([^\[\]{},:]+)/gi,
            (t, n, b, p, rest) => n ? span('num', n) : b ? span('bool', b) : p ? span('punct', p) : esc(rest));
    }

    function trailingComment(text) {
        const ws = text.match(/^\s+/)[0];
        return esc(ws) + span('cmt', text.slice(ws.length));
    }

    function line(text) {
        const trimmed = text.trimStart();
        if (trimmed.startsWith('#') || trimmed.startsWith('//')) return span('cmt', text);
        // Continuation lines of multi-line JSON convars have no command in front.
        const json = /^["{}\[\]]/.test(trimmed);
        let out = '', idx = 0, cmd = null, m;
        TOKEN.lastIndex = 0;
        while ((m = TOKEN.exec(text)) !== null) {
            if (m[1] !== undefined) { out += span('str', m[1]); idx++; }
            else if (m[2] !== undefined) out += trailingComment(m[2]);
            else if (m[3] !== undefined) out += esc(m[3]);
            else {
                const w = m[4];
                if (idx === 0 && !json) cmd = w;
                if (json) out += jsonWord(w);
                else {
                    const cls = classifyWord(w, idx, cmd);
                    out += cls ? span(cls, w) : esc(w);
                }
                idx++;
            }
        }
        return out;
    }

    /** Highlighted HTML of a whole file. */
    function cfg(text) {
        // The trailing line keeps an empty last line: <pre> swallows it, the textarea does not.
        return text.split('\n').map(line).join('\n') + '\n ';
    }

    return { classifyWord, line, cfg };
})();
if (typeof window !== 'undefined') window.TETxConfigHighlight = TETxConfigHighlight;

(function () {
    'use strict';

    const root = document.getElementById('cfg-root');
    if (!root) return;
    const server = root.dataset.server;
    const fileId = root.dataset.fileId;
    const $ = (id) => document.getElementById(id);
    const base = '/fivem/txadmin/configs/' + encodeURIComponent(fileId);
    const highlightCfg = TETxConfigHighlight.cfg;

    function fetchJson(url) {
        return fetch(url).then(r => { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); });
    }

    // Unified diff, coloured per line through textContent (never innerHTML with file content).
    function renderDiff(pre, text) {
        pre.textContent = '';
        if (!text) { pre.textContent = TEI18n.t('js.txadmin.config.no-diff'); return; }
        text.split('\n').forEach(line => {
            const span = document.createElement('span');
            if (line.startsWith('+++') || line.startsWith('---')) span.className = 'd-meta';
            else if (line.startsWith('@@')) span.className = 'd-hunk';
            else if (line.startsWith('+')) span.className = 'd-add';
            else if (line.startsWith('-')) span.className = 'd-del';
            span.textContent = line + '\n';
            pre.appendChild(span);
        });
    }

    // --- Editor: transparent textarea over the highlighted <pre> ---

    const editor = $('cfgContent');
    const hl = $('cfgHighlight');
    let hlPending = false;

    function alignHighlight() {
        hl.scrollTop = editor.scrollTop;
        hl.scrollLeft = editor.scrollLeft;
    }

    function renderHighlight() {
        hlPending = false;
        hl.innerHTML = highlightCfg(editor.value);
        alignHighlight();
    }

    function scheduleHighlight() {
        if (hlPending) return;
        hlPending = true;
        requestAnimationFrame(renderHighlight);
    }

    if (editor && hl) {
        renderHighlight();
        editor.addEventListener('input', scheduleHighlight);
        editor.addEventListener('scroll', alignHighlight);
        if (window.ResizeObserver) new ResizeObserver(alignHighlight).observe(editor);
    }

    const form = $('cfgSaveForm');
    let dirty = false;

    function indentOnTab(e) {
        if (e.key !== 'Tab' || e.shiftKey || e.ctrlKey || e.metaKey || e.altKey) return;
        e.preventDefault();
        editor.setRangeText('    ', editor.selectionStart, editor.selectionEnd, 'end');
        dirty = true;
        scheduleHighlight();
    }

    function saveOnCtrlS(e) {
        if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
            e.preventDefault();
            if (form) form.requestSubmit();
        }
    }

    if (editor) {
        editor.addEventListener('input', () => { dirty = true; });
        editor.addEventListener('keydown', indentOnTab);
        document.addEventListener('keydown', saveOnCtrlS);
        if (form) form.addEventListener('submit', () => { dirty = false; });
        window.addEventListener('beforeunload', (e) => { if (dirty) { e.preventDefault(); e.returnValue = ''; } });
    }

    // --- Compare with another server ---

    function showComparison(d, other, otherName) {
        const msg = $('cfgCompareMsg'), pre = $('cfgCompareDiff'), copy = $('cfgCopyForm');
        pre.style.display = 'none';
        copy.style.display = 'none';
        if (!d.available || !d.otherExists) { msg.textContent = d.message || TEI18n.t('js.txadmin.config.no-compare'); return; }
        if (d.identical) { msg.textContent = TEI18n.t('js.txadmin.config.identical'); return; }
        msg.textContent = TEI18n.t('js.txadmin.config.diff-to', otherName);
        renderDiff(pre, d.diff);
        pre.style.display = 'block';
        $('cfgCopyOther').value = other;
        $('cfgCopyOtherName').textContent = otherName;
        copy.style.display = 'flex';
    }

    const cmpBtn = $('cfgCompareBtn');
    if (cmpBtn) {
        cmpBtn.addEventListener('click', () => {
            const msg = $('cfgCompareMsg');
            const other = $('cfgOther').value;
            const otherName = $('cfgOther').selectedOptions[0].textContent;
            cmpBtn.disabled = true;
            msg.style.display = 'block';
            msg.textContent = TEI18n.t('js.txadmin.loading');
            fetchJson(base + '/compare?server=' + encodeURIComponent(server) + '&other=' + encodeURIComponent(other))
                .then(d => showComparison(d, other, otherName))
                .catch(e => { msg.textContent = TEI18n.t('js.txadmin.config.compare-failed', e.message); })
                .finally(() => { cmpBtn.disabled = false; });
        });
    }

    // --- Revisions from the history ---

    const views = Array.from(document.querySelectorAll('[data-cfg-view]'));
    function showView(name) {
        views.forEach(v => v.classList.toggle('active', v.dataset.cfgView === name));
        $('cfgRevisionDiff').hidden = name !== 'diff';
        $('cfgRevisionContent').hidden = name !== 'content';
    }
    views.forEach(v => v.addEventListener('click', () => showView(v.dataset.cfgView)));

    function showRevision(d) {
        $('cfgRevisionTitle').textContent = TEI18n.t('js.txadmin.config.revision-title', String(d.id), d.action, d.at) + (d.by ? ' · ' + d.by : '');
        $('cfgRevisionComment').textContent = d.comment || '';
        renderDiff($('cfgRevisionDiff'), d.diff);
        $('cfgRevisionContent').innerHTML = highlightCfg(d.content);
        showView(d.diff ? 'diff' : 'content');
        if (typeof openModal === 'function') openModal('cfgRevisionModal');
        else $('cfgRevisionModal').classList.add('active');
    }

    document.addEventListener('click', (e) => {
        const btn = e.target.closest('[data-cfg-revision]');
        if (!btn) return;
        btn.disabled = true;
        fetchJson(base + '/revision/' + encodeURIComponent(btn.dataset.cfgRevision) + '?server=' + encodeURIComponent(server))
            .then(showRevision)
            .catch(err => { if (typeof teToast === 'function') teToast(TEI18n.t('js.txadmin.config.revision-failed', err.message), { level: 'error' }); })
            .finally(() => { btn.disabled = false; });
    });

    // --- Role filter ---

    const filter = $('cfgRoleFilter');
    if (filter) {
        filter.addEventListener('input', () => {
            const q = filter.value.trim().toLowerCase();
            document.querySelectorAll('.cfg-roles .permission-item').forEach(el => {
                el.style.display = !q || el.textContent.toLowerCase().includes(q) ? '' : 'none';
            });
        });
    }
})();
