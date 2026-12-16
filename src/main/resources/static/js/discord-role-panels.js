/*
 * Rollenvergabe (admin/discord-role-panels.html): ein Dialog für „Button hinzufügen" und
 * „Button bearbeiten". Die Werte kommen aus th:data-* am Bearbeiten-Knopf, die Formular-Aktion
 * setzt dieses Skript (deshalb trägt das Formular ein eigenes CSRF-Feld).
 *
 *   [data-dc-button-new]   öffnet den leeren Dialog → POST …/buttons/add
 *   [data-dc-button-edit]  openEditFromBtn(btn)     → POST …/buttons/{buttonId}/save
 *
 * Ziel-URLs stehen als data-add-action / data-button-base am #dcButtonForm.
 */
(function () {
    'use strict';

    var MODAL_ID = 'dcButtonModal';
    var form = document.getElementById('dcButtonForm');
    if (!form) return;

    var title = document.getElementById('dcButtonModalTitle');
    var roleSelect = document.getElementById('dc-button-role');
    var labelInput = document.getElementById('dc-button-label');
    var emojiInput = document.getElementById('dc-button-emoji');
    var styleSelect = document.getElementById('dc-button-style');

    /** Eine gespeicherte, in Discord gelöschte Rolle muss wählbar bleiben, sonst ginge sie verloren. */
    function ensureRoleOption(roleId) {
        roleSelect.querySelectorAll('option[data-dc-temp]').forEach(function (opt) { opt.remove(); });
        if (!roleId) return;
        var exists = Array.prototype.some.call(roleSelect.options, function (opt) { return opt.value === roleId; });
        if (exists) return;
        var opt = document.createElement('option');
        opt.value = roleId;
        opt.textContent = TEI18n.t('js.discord-admin.unknown-role', roleId);
        opt.setAttribute('data-dc-temp', '');
        roleSelect.appendChild(opt);
    }

    function setStyle(style) {
        var known = Array.prototype.some.call(styleSelect.options, function (opt) { return opt.value === style; });
        styleSelect.value = known ? style : 'SECONDARY';
    }

    function show() {
        if (typeof openModal === 'function') openModal(MODAL_ID);
    }

    function openNew() {
        form.setAttribute('action', form.dataset.addAction || '');
        title.textContent = TEI18n.t('js.discord-admin.button.add');
        ensureRoleOption('');
        roleSelect.value = '';
        labelInput.value = '';
        emojiInput.value = '';
        setStyle('SECONDARY');
        show();
    }

    function openEditFromBtn(btn) {
        var d = btn.dataset;
        if (!/^\d+$/.test(d.buttonId || '')) return;
        form.setAttribute('action', (form.dataset.buttonBase || '') + d.buttonId + '/save');
        title.textContent = TEI18n.t('js.discord-admin.button.edit');
        var roleId = /^\d+$/.test(d.roleId || '') ? d.roleId : '';
        ensureRoleOption(roleId);
        roleSelect.value = roleId;
        labelInput.value = d.label || '';
        emojiInput.value = d.emoji || '';
        setStyle(d.style || 'SECONDARY');
        show();
    }

    document.addEventListener('click', function (event) {
        var newBtn = event.target.closest('[data-dc-button-new]');
        if (newBtn) {
            if (!newBtn.disabled) openNew();
            return;
        }
        var editBtn = event.target.closest('[data-dc-button-edit]');
        if (editBtn) openEditFromBtn(editBtn);
    });

    // Beschriftung ODER Emoji ist Pflicht — der Server prüft das ebenfalls.
    form.addEventListener('submit', function (event) {
        if (!labelInput.value.trim() && !emojiInput.value.trim()) {
            event.preventDefault();
            if (typeof teToast === 'function') teToast(TEI18n.t('js.discord-admin.button.text-or-emoji'), { level: 'error' });
            labelInput.focus();
        }
    });

    window.openEditFromBtn = openEditFromBtn;
})();
