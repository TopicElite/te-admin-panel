/*
 * Ticket-Konfiguration (admin/ticket-config.html): Formularfelder der Ticket-Kategorien.
 *
 * - Typ-Auswahl blendet die passenden Eingaben ein/aus. Welche Eingabe zu welchem Typ gehört,
 *   steht als data-uses-* an den <option>-Elementen (Quelle: ModalFieldStyle.kt) — hier gibt es
 *   bewusst keine zweite Liste. Teile tragen data-field-part="placeholder|options|range|fileTypes|required".
 * - openEditFieldModal(btn) befüllt den Bearbeiten-Dialog aus den data-* des Knopfs.
 *
 * Reine Bequemlichkeit: Grenzen und Pflichtangaben prüft TicketModalForm.validate auf dem Server.
 */
(function () {
    'use strict';

    var PART_FLAGS = {
        placeholder: 'usesPlaceholder',
        options: 'usesOptions',
        range: 'usesRange',
        fileTypes: 'usesFileTypes',
        required: 'usesRequired'
    };

    function applyStyle(form) {
        var select = form.querySelector('[data-field-style]');
        if (!select) return;
        var option = select.options[select.selectedIndex];
        if (!option) return;
        var data = option.dataset;

        form.querySelectorAll('[data-field-part]').forEach(function (part) {
            var flag = PART_FLAGS[part.dataset.fieldPart];
            part.hidden = flag ? data[flag] !== 'true' : false;
        });

        var hint = form.querySelector('[data-field-hint]');
        if (hint) hint.textContent = data.hint || '';

        var descLabel = form.querySelector('[data-field-description-label]');
        if (descLabel && data.descriptionLabel) descLabel.textContent = data.descriptionLabel;
    }

    function initForm(form) {
        var select = form.querySelector('[data-field-style]');
        if (!select) return;
        select.addEventListener('change', function () { applyStyle(form); });
        applyStyle(form);
    }

    function openEditFieldModal(btn) {
        var d = btn.dataset;
        var form = document.getElementById('editFieldForm');
        form.action = '/admin/ticket-config/fields/' + encodeURIComponent(d.fieldId) + '/save';
        document.getElementById('editFieldLabel').value = d.label || '';
        document.getElementById('editFieldPlaceholder').value = d.placeholder || '';
        document.getElementById('editFieldRequired').checked = d.required === 'true';
        document.getElementById('editFieldStyle').value = d.style || 'SHORT';
        document.getElementById('editFieldSortOrder').value = d.sortOrder || '0';
        document.getElementById('editFieldDescription').value = d.description || '';
        document.getElementById('editFieldOptions').value = d.options || '';
        document.getElementById('editFieldMinValues').value = d.minValues || '1';
        document.getElementById('editFieldMaxValues').value = d.maxValues || '1';
        document.getElementById('editFieldFileTypes').value = d.fileTypes || '';
        document.getElementById('editFieldSelectedCatId').value = d.selectedCatId || '';
        applyStyle(form);
        openModal('editFieldModal');
    }

    // Bearbeiten-Knöpfe der Felder tragen data-action="openEditFieldModal" (CSP: keine Inline-Handler).
    TEActions.register({ openEditFieldModal: openEditFieldModal });

    function init() {
        document.querySelectorAll('form[data-ticket-field-form]').forEach(initForm);
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})();
