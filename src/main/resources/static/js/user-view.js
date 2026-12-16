/* User record (user/view.html): revoke and note dialogs, FiveM character edits, CheaterStats checks,
   anti-cheat media. Registers every page action of the record, including those for users.js and the
   nonce block of the template. Needs utils.js, modal.js, te-dialog.js, users.js. */

// Taken from the URL rather than a template variable, so the script needs no inline Thymeleaf.
const urlParts      = window.location.pathname.split('/');
const discordIdLong = urlParts[2] || '0';

const MEDIA_POLL_INTERVAL_MS = 2000;
const MEDIA_POLL_ATTEMPTS    = 30;
const MEDIA_DONE_HIDE_MS     = 5000;
const DEFAULT_VIDEO_SECONDS  = 30;

/* ── Revoke dialog ── */

// Route segment and whether the "revoke dependent sanctions" switch applies, per sanction type.
const REVOKE_TYPES = {
    whitelist: {
        path: 'whitelist', withDependent: false,
        texts: () => [TEI18n.t('js.user.revoke.whitelist.title'), TEI18n.t('js.user.revoke.whitelist.description'), TEI18n.t('js.user.revoke.whitelist.submit')],
    },
    warn: {
        path: 'warn', withDependent: false,
        texts: () => [TEI18n.t('js.user.revoke.warn.title'), TEI18n.t('js.user.revoke.warn.description'), TEI18n.t('js.user.revoke.warn.submit')],
    },
    tempban: {
        path: 'tempban', withDependent: true,
        texts: () => [TEI18n.t('js.user.revoke.tempban.title'), TEI18n.t('js.user.revoke.tempban.description'), TEI18n.t('js.user.revoke.tempban.submit')],
    },
    ban: {
        path: 'ban', withDependent: true,
        texts: () => [TEI18n.t('js.user.revoke.ban.title'), TEI18n.t('js.user.revoke.ban.description'), TEI18n.t('js.user.revoke.ban.submit')],
    },
    discordtimeout: {
        path: 'discord/timeout', withDependent: false,
        texts: () => [TEI18n.t('js.user.revoke.discordtimeout.title'), TEI18n.t('js.user.revoke.discordtimeout.description'), TEI18n.t('js.user.revoke.discordtimeout.submit')],
    },
    discordban: {
        path: 'discord/ban', withDependent: false,
        texts: () => [TEI18n.t('js.user.revoke.discordban.title'), TEI18n.t('js.user.revoke.discordban.description'), TEI18n.t('js.user.revoke.discordban.submit')],
    },
};

/**
 * The "revoke linked bans" switch only makes sense for a ban with ban-evasion copies or that is one; the
 * template marks those buttons with data-linked="true".
 */
function offersLinkedRevoke(type, buttonElement) {
    const spec = REVOKE_TYPES[type];
    return !!(spec && spec.withDependent && buttonElement && buttonElement.getAttribute('data-linked') === 'true');
}

function revokeUrl(type, id) {
    const spec = REVOKE_TYPES[type];
    return spec ? '/user/' + discordIdLong + '/' + spec.path + '/' + id + '/revoke' : '';
}

/** Opens the revoke dialog for a sanction; a ban copied from another account names that account. */
function openRevokeModal(type, id, buttonElement) {
    const spec = REVOKE_TYPES[type];
    const [modalTitle, baseDescription, buttonText] = spec ? spec.texts() : ['', '', ''];
    const copiedFrom = buttonElement ? buttonElement.getAttribute('data-copied-from') : '';
    const isBan = type === 'ban' || type === 'tempban';
    const modalDescription = copiedFrom && isBan
        ? TEI18n.t('js.user.revoke.copied-ban', copiedFrom) + '\n\n' + baseDescription
        : baseDescription;

    document.getElementById('revokeDependentToggle').checked = false;
    document.getElementById('revokeDependent').value = 'false';
    document.getElementById('revokeDependentRow').style.display = offersLinkedRevoke(type, buttonElement) ? 'flex' : 'none';

    const description = document.getElementById('revokeModalDescription');
    document.getElementById('revokeForm').action = revokeUrl(type, id);
    document.getElementById('revokeModalTitle').textContent = modalTitle;
    description.textContent      = modalDescription;
    description.style.whiteSpace = 'pre-line';
    document.getElementById('revokeSubmitBtn').textContent = buttonText;
    document.getElementById('revokeReason').value = '';

    openModal('revokeModal');
}

function onDependentToggleChange(checkbox) {
    document.getElementById('revokeDependent').value = checkbox.checked ? 'true' : 'false';
}

/* ── Notes ── */

function openEditNoteModal(noteId, currentNote, isAnalyze) {
    const analyzeCheckbox = document.getElementById('edit-analyze-note');
    document.getElementById('editNoteForm').action = '/user/' + discordIdLong + '/note/' + noteId + '/edit';
    document.getElementById('edit-note-content').value = currentNote;
    if (analyzeCheckbox) analyzeCheckbox.checked = isAnalyze === true || isAnalyze === 'true';
    openModal('editNoteModal');
}

// No confirmation: deleting a note is a soft delete; the banner after the reload and the history offer the undo.
function deleteNote(noteId) {
    const form = document.getElementById('deleteNoteForm');
    form.action = '/user/' + discordIdLong + '/note/' + noteId + '/delete';
    teSubmitForm(form);
}

/* ── FiveM character dialogs ── */

function characterUrl(identifier, change) {
    return '/user/' + discordIdLong + '/fivem/character/' + encodeURIComponent(identifier) + '/change/' + change;
}

function openBirthdateModal(identifier, currentDate) {
    document.getElementById('birthdateForm').action = characterUrl(identifier, 'birthdate');
    document.getElementById('newBirthDate').value = currentDate;
    openModal('birthdateModal');
}

function openNameModal(identifier, firstName, lastName) {
    document.getElementById('nameForm').action = characterUrl(identifier, 'name');
    document.getElementById('firstName').value = firstName;
    document.getElementById('lastName').value  = lastName;
    openModal('nameModal');
}

function handleNewLicenseChange() {
    const select = document.getElementById('newLicenseSelect');
    const input  = document.getElementById('newLicenseInput');
    const custom = select.value === 'custom';
    input.style.display = custom ? 'block' : 'none';
    input.required      = custom;
    input.value         = custom ? '' : select.value;
}

function updateLicenseFormAction() {
    const oldLicense = document.getElementById('oldLicenseSelect').value;
    if (oldLicense) {
        document.getElementById('licenseForm').action =
            '/user/' + discordIdLong + '/fivem/character/change/' + encodeURIComponent(oldLicense) + 'licenses';
    }
}

/* ── Tabs ── */

function switchFivemTab(tabName, btn) {
    document.querySelectorAll('.fivem-tab-content').forEach(el => { el.style.display = 'none'; });
    document.querySelectorAll('.fivem-tabs .fivem-tab').forEach(el => { el.classList.remove('active'); });
    const tabEl = document.getElementById('fivem-tab-' + tabName);
    if (!tabEl) return;
    tabEl.style.display = 'block';
    btn.classList.add('active');
    try { localStorage.setItem('bl.fivemTab.' + discordIdLong, tabName); } catch (_) {}
}

/**
 * Sub-tabs of the CheaterStats card. They use their own classes (`cs-subtab*`): switchFivemTab hides
 * every `.fivem-tab-content`, nested panes with that class would vanish with it.
 */
function switchCsTab(paneName, btn) {
    document.querySelectorAll('.cs-subtab-content').forEach(el => { el.style.display = 'none'; });
    document.querySelectorAll('.cs-subtab').forEach(el => { el.classList.remove('active'); });
    const pane = document.getElementById('cs-pane-' + paneName);
    if (!pane) return;
    pane.style.display = 'block';
    btn.classList.add('active');
}

// The last tab is remembered per user; a tab that no longer exists falls back to the first one.
function restoreFivemTab() {
    const saved = localStorage.getItem('bl.fivemTab.' + discordIdLong);
    const tabsContainer = document.querySelector('.fivem-tabs');
    if (!tabsContainer) return;

    if (saved) {
        const tabEl = document.getElementById('fivem-tab-' + saved);
        const btn = tabsContainer.querySelector('.fivem-tab[data-fivem-tab="' + saved + '"]');
        if (tabEl && btn) { switchFivemTab(saved, btn); return; }
    }
    const firstBtn = tabsContainer.querySelector('.fivem-tab[data-fivem-tab]');
    if (firstBtn) switchFivemTab(firstBtn.dataset.fivemTab, firstBtn);
}

/* ── CheaterStats checks without a page change ──
 * Check forms (`data-cs-ajax`) post to their normal URL with the header `X-Cs-Ajax`; the controller then
 * answers with the re-rendered block for `data-cs-target` instead of a redirect, so the page keeps its
 * scroll position and tab. */

function csShowMsg(text, ok) {
    const box = document.getElementById('cs-ajax-msg');
    if (!box) return;
    box.className = ok ? 'success-banner' : 'error-banner';
    box.querySelector('[data-cs-msg-icon]').innerHTML = ok ? '&#10003;' : '&#9888;';
    box.querySelector('[data-cs-msg-text]').textContent = text;
    box.style.display = '';
}

function csHideMsg() {
    const box = document.getElementById('cs-ajax-msg');
    if (box) box.style.display = 'none';
}

// The hit count on the "server entries" tab is rendered with the page; a check has to update it.
function csUpdateServerBadge() {
    const pane = document.getElementById('cs-pane-server');
    const badge = document.querySelector('.cs-subtab .sec-cs');
    if (!pane || !badge) return;
    const count = pane.querySelectorAll('.timeline-item').length;
    badge.textContent = count;
    badge.style.display = count ? '' : 'none';
}

function csShowAnswer(target, html) {
    target.innerHTML = html;
    const msg = target.querySelector('[data-cs-msg]');
    if (msg) {
        csShowMsg(msg.textContent, msg.dataset.ok === 'true');
        msg.remove();
    }
    csUpdateServerBadge();
}

// Delegated, because every answer replaces the forms.
function csAjaxSubmit(e) {
    const form = e.target.closest('form[data-cs-ajax]');
    if (!form) return;
    // A declined cost confirmation (data-te-confirm) prevents the default; sending anyway would spend tokens.
    if (e.defaultPrevented) return;
    e.preventDefault();

    const target = document.getElementById(form.dataset.csTarget);
    if (!target) { form.submit(); return; }

    const btn = form.querySelector('button[type="submit"]');
    const btnText = btn ? btn.textContent : '';
    if (btn) { btn.disabled = true; btn.textContent = TEI18n.t('js.user.cs.checking'); }
    csHideMsg();

    fetch(form.action, {
        method: 'POST',
        headers: { 'X-Cs-Ajax': '1', 'Content-Type': 'application/x-www-form-urlencoded' },
        // the CSRF token travels as the hidden field of the form
        body: new URLSearchParams(new FormData(form)).toString(),
    })
        .then(r => { if (!r.ok) throw new Error('HTTP ' + r.status); return r.text(); })
        .then(html => csShowAnswer(target, html))
        .catch(err => csShowMsg(TEI18n.t('js.user.cs.check-failed', err.message), false))
        // finally, not only on error: after a successful check the button would otherwise stay disabled
        .finally(() => {
            if (btn) { btn.disabled = false; btn.textContent = btnText; }
        });
}

document.addEventListener('submit', csAjaxSubmit);

/* ── Anti-cheat media ── */

function showFgStatus(message, isError) {
    const el = document.getElementById('fgStatus');
    if (!el) return;
    el.style.display    = 'block';
    el.textContent      = message;
    el.style.background = isError ? '#3a1a1a' : '#1a2a3a';
    el.style.color      = isError ? '#ff7777'  : '#77bbff';
}

function hideFgStatus() {
    const el = document.getElementById('fgStatus');
    if (el) el.style.display = 'none';
}

// /api/anticheat has no CSRF exemption; the token comes from #deleteNoteForm, which is always rendered.
function anticheatCsrfHeaders() {
    const input = document.querySelector('#deleteNoteForm input[name="_csrf"]');
    return input ? { 'X-CSRF-TOKEN': input.value } : {};
}

function mediaUrl(discordId) {
    return '/api/anticheat/' + discordId + '/media';
}

// Asks the game server for a capture, then polls until the media count grows.
function requestCapture(discordId, type, url, button, requestingText, startedText) {
    if (button) button.disabled = true;
    showFgStatus(requestingText, false);

    fetch(url, { method: 'POST', headers: anticheatCsrfHeaders() })
        .then(r => r.json())
        .then(data => {
            if (data.success) {
                showFgStatus(startedText, false);
                pollMedia(discordId, type, data.data ? data.data.currentCount : 0);
            } else {
                showFgStatus(TEI18n.t('js.user.anticheat.error', data.message || TEI18n.t('js.user.unknown-error')), true);
                if (button) button.disabled = false;
            }
        })
        .catch(err => {
            showFgStatus(TEI18n.t('js.user.network-error', err.message), true);
            if (button) button.disabled = false;
        });
}

function triggerScreenshot(discordId) {
    requestCapture(discordId, 'screenshot', '/api/anticheat/' + discordId + '/screenshot',
        document.getElementById('fgScreenshotBtn'),
        TEI18n.t('js.user.anticheat.screenshot-requesting'), TEI18n.t('js.user.anticheat.screenshot-requested'));
}

function triggerVideo(discordId) {
    const durationInput = document.getElementById('fgVideoDuration');
    const duration = durationInput ? parseInt(durationInput.value) || DEFAULT_VIDEO_SECONDS : DEFAULT_VIDEO_SECONDS;
    requestCapture(discordId, 'video', '/api/anticheat/' + discordId + '/video?duration=' + duration,
        document.getElementById('fgVideoBtn'),
        TEI18n.t('js.user.anticheat.video-requesting', duration), TEI18n.t('js.user.anticheat.video-started', duration));
}

function pollMedia(discordId, type, baseCount) {
    let attempts = 0;
    let interval = null;
    const exhausted = () => attempts >= MEDIA_POLL_ATTEMPTS;
    const giveUp = (message) => {
        clearInterval(interval);
        showFgStatus(message, true);
        resetButtons();
    };
    const finish = (media) => {
        clearInterval(interval);
        showFgStatus(TEI18n.t(type === 'screenshot' ? 'js.user.anticheat.screenshot-done' : 'js.user.anticheat.video-done'), false);
        renderMedia(discordId, media);
        resetButtons();
        setTimeout(hideFgStatus, MEDIA_DONE_HIDE_MS);
    };

    interval = setInterval(function () {
        attempts++;
        fetch(mediaUrl(discordId))
            .then(r => r.json())
            .then(data => {
                if (!data.success || !data.data) {
                    if (exhausted()) giveUp(TEI18n.t('js.user.anticheat.timeout'));
                    return;
                }
                const currentCount = type === 'screenshot' ? data.data.screenshotCount : data.data.videoCount;
                if (currentCount > baseCount) finish(data.data);
                else if (exhausted()) giveUp(TEI18n.t('js.user.anticheat.timeout'));
            })
            .catch(function () {
                if (exhausted()) giveUp(TEI18n.t('js.user.anticheat.polling-failed'));
            });
    }, MEDIA_POLL_INTERVAL_MS);
}

function resetButtons() {
    const sBtn = document.getElementById('fgScreenshotBtn');
    const vBtn = document.getElementById('fgVideoBtn');
    if (sBtn) sBtn.disabled = false;
    if (vBtn) vBtn.disabled = false;
}

function renderMediaList(list, discordId, type, items, emptyText) {
    if (!list) return;
    list.innerHTML = '';
    if (items?.length > 0) {
        items.forEach(item => list.appendChild(createMediaItem(discordId, type, item.url, item.capturedAt)));
    } else {
        list.innerHTML = '<span class="anticheat-empty">' + escapeHtml(emptyText) + '</span>';
    }
}

function renderMedia(discordId, mediaData) {
    renderMediaList(document.getElementById('fgScreenshotList'), discordId, 'screenshot',
        mediaData.screenshots, TEI18n.t('js.user.anticheat.no-screenshots'));
    renderMediaList(document.getElementById('fgVideoList'), discordId, 'video',
        mediaData.videos, TEI18n.t('js.user.anticheat.no-videos'));
}

function createMediaItem(discordId, type, url, capturedAt) {
    const div = document.createElement('div');
    div.className = 'anticheat-media-entry';

    const label   = type === 'screenshot' ? 'Screenshot' : 'Video';
    const openBtn = document.createElement('button');
    openBtn.className   = 'btn-media-open';
    openBtn.textContent = label + ' (' + TEI18n.date(capturedAt, true) + ')';
    openBtn.onclick     = () => openMediaModal(url, type);

    const delBtn = document.createElement('button');
    delBtn.className = 'btn-delete-media';
    delBtn.title     = TEI18n.t('js.common.delete');
    delBtn.setAttribute('aria-label', TEI18n.t('js.common.delete'));
    delBtn.innerHTML = '&times;';
    delBtn.onclick   = () => deleteMedia(discordId, type, url);

    div.appendChild(openBtn);
    div.appendChild(delBtn);
    return div;
}

async function deleteMedia(discordId, type, url) {
    const label = type === 'screenshot' ? 'Screenshot' : 'Video';
    const ok = await teConfirm({
        title: TEI18n.t('js.user.anticheat.delete-title', label),
        body: TEI18n.t('js.user.anticheat.delete-body'),
        confirmLabel: TEI18n.t('js.common.delete'),
        level: 'destructive'
    });
    if (!ok) return;

    fetch('/api/anticheat/' + discordId + '/' + type + '?url=' + encodeURIComponent(url), { method: 'DELETE', headers: anticheatCsrfHeaders() })
        .then(r => r.json())
        .then(data => {
            if (data.success) {
                fetch(mediaUrl(discordId))
                    .then(r => r.json())
                    .then(mediaResp => {
                        if (mediaResp.success && mediaResp.data) renderMedia(discordId, mediaResp.data);
                    });
            } else {
                teToast(TEI18n.t('js.user.anticheat.delete-failed', data.message || TEI18n.t('js.user.unknown-error')), { level: 'error' });
            }
        })
        .catch(err => teToast(TEI18n.t('js.user.network-error', err.message), { level: 'error' }));
}

function openMediaModal(url, type) {
    const body = document.getElementById('mediaModalBody');
    body.innerHTML = '';
    const media = document.createElement(type === 'screenshot' ? 'img' : 'video');
    media.src = url;
    if (type !== 'screenshot') {
        media.controls = true;
        media.autoplay = true;
    }
    media.style.cssText = 'max-width:100%;max-height:80vh;border-radius:var(--radius-md);';
    body.appendChild(media);
    document.getElementById('mediaModal').classList.add('active');
}

function closeMediaModal() {
    document.getElementById('mediaModal').classList.remove('active');
    document.getElementById('mediaModalBody').innerHTML = '';
}

/* ── Note history ── */

// revisionType is an identifier from NoteRevisionModel; colour, icon and label are looked up by it.
const NOTE_REVISION_COLORS = { 'ERSTELLT': '#4ade80', 'BEARBEITET': '#3b82f6', 'GELÖSCHT': '#ef4444', 'ZU ANALYSE VERSCHOBEN': '#a855f7', 'VON ANALYSE REMOVED': '#f59e0b' };
const NOTE_REVISION_ICONS  = { 'ERSTELLT': '+', 'BEARBEITET': '\u270E', 'GELÖSCHT': '\uD83D\uDDD1', 'ZU ANALYSE VERSCHOBEN': '\uD83D\uDD0E', 'VON ANALYSE REMOVED': '\uD83D\uDCDD' };

function noteRevisionLabels() {
    return {
        'ERSTELLT': TEI18n.t('js.user.note-history.created'),
        'BEARBEITET': TEI18n.t('js.user.note-history.edited'),
        'GELÖSCHT': TEI18n.t('js.user.note-history.deleted'),
        'ZU ANALYSE VERSCHOBEN': TEI18n.t('js.user.note-history.to-analysis'),
        'VON ANALYSE REMOVED': TEI18n.t('js.user.note-history.from-analysis'),
    };
}

// Every value is escaped: modifiedBy is a Discord display name the user chooses.
function noteRevisionHtml(rev, labels) {
    const color    = NOTE_REVISION_COLORS[rev.revisionType] || '#94a3b8';
    const icon     = NOTE_REVISION_ICONS[rev.revisionType]  || '\u25CF';
    const ts       = escapeHtml(rev.timestamp ? rev.timestamp.replace('T', ' ').substring(0, 16) : '');
    const by       = escapeHtml(rev.modifiedBy || TEI18n.t('js.user.unknown'));
    const type     = escapeHtml(labels[rev.revisionType] || rev.revisionType || '');
    const noteText = escapeHtml(rev.note || '');
    return '<div style="display:flex;gap:12px;padding:12px 0;border-bottom:1px solid rgba(255,255,255,0.07);">'
        + '<div style="flex-shrink:0;width:32px;height:32px;border-radius:50%;background:' + color + '22;border:2px solid ' + color + ';display:flex;align-items:center;justify-content:center;font-size:0.85rem;color:' + color + ';">' + icon + '</div>'
        + '<div style="flex:1;min-width:0;">'
        + '<div style="display:flex;flex-wrap:wrap;align-items:center;gap:8px;margin-bottom:6px;">'
        + '<span style="font-weight:600;color:' + color + ';font-size:0.8rem;">' + type + '</span>'
        + '<span style="color:#94a3b8;font-size:0.8rem;">' + ts + '</span>'
        + '<span style="color:#cbd5e1;font-size:0.8rem;">' + escapeHtml(TEI18n.t('js.user.note-history.by')) + ' <strong>' + by + '</strong></span>'
        + '</div>'
        + '<div style="color:#e2e8f0;font-size:0.85rem;white-space:pre-wrap;word-break:break-word;">' + noteText + '</div>'
        + '</div>'
        + '</div>';
}

function openNoteHistoryModal(noteId) {
    const body = document.getElementById('noteHistoryBody');
    body.innerHTML = '<p class="text-muted" style="padding:8px 0;">' + escapeHtml(TEI18n.t('js.user.loading')) + '</p>';
    openModal('noteHistoryModal');

    fetch('/user/' + discordIdLong + '/note/' + noteId + '/history')
        .then(function (r) {
            if (!r.ok) throw new Error('HTTP ' + r.status);
            return r.json();
        })
        .then(function (revisions) {
            if (!revisions || revisions.length === 0) {
                body.innerHTML = '<p class="text-muted">' + escapeHtml(TEI18n.t('js.user.note-history.empty')) + '</p>';
                return;
            }
            const labels = noteRevisionLabels();
            body.innerHTML = '<div style="padding:0 4px;">' + revisions.map(rev => noteRevisionHtml(rev, labels)).join('') + '</div>';
        })
        .catch(function (err) {
            body.innerHTML = '<p style="color:#ef4444;">' + escapeHtml(TEI18n.t('js.user.note-history.error', err.message)) + '</p>';
        });
}

function closeNoteHistoryModal() {
    document.getElementById('noteHistoryBody').innerHTML = '';
    closeModal('noteHistoryModal');
}

/* ── Page setup ── */

function showPlaytimes() {
    document.querySelectorAll('.playtime-value').forEach(function (el) {
        const totalMinutes = parseInt(el.getAttribute('data-minutes'), 10);
        if (!isNaN(totalMinutes)) el.textContent = formatDurationMinutes(totalMinutes);
    });
}

function onEachClick(selector, handler) {
    document.querySelectorAll(selector).forEach(btn => btn.addEventListener('click', () => handler(btn)));
}

// A deleted note stays in the history; its "Restore" posts the shared hidden form (same right as deleting).
function restoreNote(noteId) {
    const form = document.getElementById('restoreNoteForm');
    form.action = '/user/' + discordIdLong + '/note/' + noteId + '/restore';
    teSubmitForm(form);
}

// The error sits at the field, where it is looked for when the value is missing.
function guardLicenseForm() {
    const licenseForm = document.getElementById('licenseForm');
    if (!licenseForm) return;
    licenseForm.addEventListener('submit', function (e) {
        const select = document.getElementById('newLicenseSelect');
        const input  = document.getElementById('newLicenseInput');
        if (select.value !== 'custom' && select.value !== '') input.value = select.value;
        if (!input.value) {
            e.preventDefault();
            input.setCustomValidity(TEI18n.t('js.user.license.required'));
            input.reportValidity();
            return;
        }
        input.setCustomValidity('');
    });
}

document.addEventListener('DOMContentLoaded', restoreFivemTab);

document.addEventListener('DOMContentLoaded', function () {
    showPlaytimes();
    onEachClick('.btn-edit-note', btn => openEditNoteModal(
        btn.getAttribute('data-note-id'), btn.getAttribute('data-note-content'), btn.getAttribute('data-note-analyze')));
    onEachClick('.btn-delete-note', btn => deleteNote(btn.getAttribute('data-note-id')));

    onEachClick('.btn-note-history', btn => openNoteHistoryModal(btn.getAttribute('data-note-id')));
    onEachClick('.btn-edit-birthdate', btn => openBirthdateModal(
        btn.getAttribute('data-identifier'), btn.getAttribute('data-birthdate')));
    onEachClick('.btn-edit-name', btn => openNameModal(
        btn.getAttribute('data-identifier'), btn.getAttribute('data-firstname'), btn.getAttribute('data-lastname')));
    guardLicenseForm();
});

/* The only registration of the record page: users.js is loaded by other pages too and registers nothing.
   confirmFivemDelete, switchPermissionsView, openCharGroupModal, openCharAceModal, applyUserAceTemplate and
   applyCharAceTemplate live in the nonce block of user/view.html; switchTab, applyTemplate,
   applyTempBanTemplate and updateTempBanDurationDisplay in users.js. */
TEActions.register({
    fivemTab(el)        { switchFivemTab(el.dataset.fivemTab, el); },
    csTab(el)           { switchCsTab(el.dataset.csTab, el); },
    csHideMsg()         { csHideMsg(); },
    activityTab(el)     { switchTab(el.dataset.tab); },
    permissionsView(el) { switchPermissionsView(el.dataset.charRights, el); },

    triggerScreenshot(el) { triggerScreenshot(el.dataset.discordId); },
    triggerVideo(el)      { triggerVideo(el.dataset.discordId); },
    openMedia(el)         { openMediaModal(el.dataset.url, el.dataset.type); },
    deleteMedia(el)       { deleteMedia(el.dataset.discordId, el.dataset.type, el.dataset.url); },
    closeMedia()          { closeMediaModal(); },
    // only a click on the backdrop itself closes, not one into the image or video
    mediaBackdrop(el, event) { if (event.target === el) closeMediaModal(); },

    fivemDelete(el)    { confirmFivemDelete(el.dataset.deleteTitle, el.dataset.name, el.dataset.formAction); },
    charGroupModal(el) { openCharGroupModal(el.dataset.charId, el.dataset.charIdentifier); },
    charAceModal(el)   { openCharAceModal(el.dataset.charId, el.dataset.charIdentifier); },
    userAceTemplate()  { applyUserAceTemplate(); },
    charAceTemplate()  { applyCharAceTemplate(); },

    openRevoke(el)      { openRevokeModal(el.dataset.revokeType, el.dataset.revokeId, el); },
    restoreNote(el)     { restoreNote(el.dataset.noteId); },
    revokeDependent(el) { onDependentToggleChange(el); },
    reasonTemplate(el)  { applyTemplate(el, el.dataset.templateTarget); },
    tempBanTemplate(el) { applyTempBanTemplate(el); },
    tempBanDuration()   { updateTempBanDurationDisplay(); },
    closeNoteHistory()  { closeNoteHistoryModal(); },

    oldLicense() { updateLicenseFormAction(); },
    newLicense() { handleNewLicenseChange(); },
});
