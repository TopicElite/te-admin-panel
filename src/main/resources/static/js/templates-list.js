/* =============================================
   Templates list — filters, duration conversion, forms
   Requires: utils.js, modal.js
   ============================================= */

function filterTable() {
    const filter = document.getElementById('searchInput').value.toLowerCase();
    const rows = document.querySelectorAll('#userTable tbody tr');
    let visibleCount = 0;
    rows.forEach(row => {
        const matches = row.textContent.toLowerCase().includes(filter);
        row.style.display = matches ? '' : 'none';
        if (matches) visibleCount++;
    });
    const noResults = document.getElementById('noResults');
    if (noResults) noResults.style.display = visibleCount === 0 ? 'block' : 'none';
}

function minutesToDHM(totalMinutes) {
    return {
        days:  Math.floor(totalMinutes / 1440),
        hours: Math.floor((totalMinutes % 1440) / 60),
        mins:  totalMinutes % 60
    };
}

function dhmToMinutes(days, hours, mins) {
    return (parseInt(days) || 0) * 1440 + (parseInt(hours) || 0) * 60 + (parseInt(mins) || 0);
}

function onTypeChange(selectEl, durationGroupId) {
    const group = document.getElementById(durationGroupId);
    if (group) {
        const show = selectEl.value === 'TEMPBAN' || selectEl.value === 'EVERYWHERE';
        group.style.display = show ? 'block' : 'none';
    }
}

// Search field and type select carry data-action-* (CSP: no inline handlers).
TEActions.register({
    filterTemplates() { filterTable(); },
    templateTypeChange(select) { onTypeChange(select, select.dataset.groupId); },
});

document.addEventListener('DOMContentLoaded', function() {
    const createTypeSelect = document.getElementById('create-type');
    if (createTypeSelect) onTypeChange(createTypeSelect, 'create-duration-group');

    // Edit forms: split minutes into days/hours/minutes
    document.querySelectorAll('.edit-tempban-hidden').forEach(function(hiddenInput) {
        const totalMins = parseInt(hiddenInput.value) || 0;
        if (totalMins > 0) {
            const dhm    = minutesToDHM(totalMins);
            const prefix = hiddenInput.dataset.prefix;
            document.getElementById(prefix + '-days').value  = dhm.days;
            document.getElementById(prefix + '-hours').value = dhm.hours;
            document.getElementById(prefix + '-mins').value  = dhm.mins;
        }
    });

    // Create form: sum up minutes before submit
    const createForm = document.querySelector('#createTemplateModal form');
    if (createForm) {
        createForm.addEventListener('submit', function() {
            const d = document.getElementById('create-days').value;
            const h = document.getElementById('create-hours').value;
            const m = document.getElementById('create-mins').value;
            document.getElementById('create-tempBanDuration').value = dhmToMinutes(d, h, m) || '';
        });
    }

    // Edit forms: sum up minutes before submit
    document.querySelectorAll('.edit-tempban-form').forEach(function(form) {
        form.addEventListener('submit', function() {
            const prefix = form.dataset.prefix;
            const d = document.getElementById(prefix + '-days').value;
            const h = document.getElementById(prefix + '-hours').value;
            const m = document.getElementById(prefix + '-mins').value;
            form.querySelector('.edit-tempban-hidden').value = dhmToMinutes(d, h, m) || '';
        });
    });
});
