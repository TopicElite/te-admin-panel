/*
 * Ticket configuration (admin/ticket-config.html): form fields of the ticket categories.
 *
 * - The type select shows/hides the matching inputs. Which input belongs to which type is
 *   stated as data-uses-* on the <option> elements (source: ModalFieldStyle.kt) — there is
 *   deliberately no second list here. Parts carry data-field-part="placeholder|options|range|fileTypes|required".
 * - openEditFieldModal(btn) fills the edit dialog from the button's data-*.
 *
 * Convenience only: TicketModalForm.validate checks limits and required values on the server.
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

    // The fields' edit buttons carry data-action="openEditFieldModal" (CSP: no inline handlers).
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
