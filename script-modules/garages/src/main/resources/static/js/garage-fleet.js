/*
 * Job fleet (`inventory/fleet.html` and the fleet tab in `fivem/job-detail.html`, both via
 * `fragments/fleet.html`). Only these two pages load the file, so it may register the actions of the
 * table buttons.
 *
 * All forms carry `th:action`; no action is set from JS, so CSRF is added automatically. The file only
 * prefills modals and narrows selection lists.
 *
 * ⚠️ Every restriction here is convenience only. The binding check runs in `FiveMFleetService`
 * (vehicle type, job access, `stored = 1`); a direct POST bypasses this script.
 */
(function () {
    'use strict';

    /** Job names of an <option> (data-jobs is comma-separated, may be empty). */
    function jobsOf(option) {
        var raw = (option && option.dataset.jobs) || '';
        return raw.split(',').map(function (s) { return s.trim(); }).filter(Boolean);
    }

    // ── Add: job selection follows the chosen garage ─────────────────
    // A vehicle for a job not assigned to the garage would sit in a garage nobody may open. The
    // server refuses that, so the option is not offered here at all.
    function syncAddJobs() {
        var garageSel = document.getElementById('addGarage');
        var jobSel = document.getElementById('addJob');
        if (!garageSel || !jobSel) return;

        var previous = jobSel.value;
        var jobs = jobsOf(garageSel.options[garageSel.selectedIndex]);
        jobSel.innerHTML = '';
        jobs.forEach(function (job) {
            var opt = document.createElement('option');
            opt.value = job;
            opt.textContent = job;
            jobSel.appendChild(opt);
        });
        // Job page (fleet tab): data-prefer preselects the page's job.
        var prefer = jobSel.dataset.prefer;
        if (jobs.indexOf(previous) >= 0) jobSel.value = previous;
        else if (prefer && jobs.indexOf(prefer) >= 0) jobSel.value = prefer;
        if (jobs.length === 0) {
            var none = document.createElement('option');
            none.value = '';
            none.textContent = TEI18n.t('js.garages.no-job');
            jobSel.appendChild(none);
        }
    }

    // ── Edit ─────────────────────────────────────────────────────────
    function openEditFleet(btn) {
        var plate = btn.dataset.plate || '';
        document.getElementById('editPlate').value = plate;
        document.getElementById('editPlateLabel').textContent = plate;
        document.getElementById('editGrade').value = btn.dataset.grade || '0';
        // A missing value arrives as the string "null" from the Thymeleaf attribute, not empty.
        var nickname = btn.dataset.nickname;
        document.getElementById('editNickname').value = (!nickname || nickname === 'null') ? '' : nickname;
        openModal('editModal');
    }

    // ── Move ─────────────────────────────────────────────────────────
    function openMoveFleet(btn) {
        var plate = btn.dataset.plate || '';
        var type = btn.dataset.type || '';
        var job = btn.dataset.job || '';
        document.getElementById('movePlate').value = plate;
        document.getElementById('movePlateLabel').textContent = plate;

        var target = document.getElementById('moveTarget');
        if (target) {
            var firstAllowed = null;
            Array.prototype.forEach.call(target.options, function (opt) {
                // ESX stores purchased vehicles as 'vehicle'; it counts as car (Garage.TypeCondition),
                // otherwise most vehicles could not be moved.
                var typeOk = opt.dataset.type === type || (opt.dataset.type === 'car' && type === 'vehicle');
                var jobOk = jobsOf(opt).indexOf(job) >= 0;
                var allowed = typeOk && jobOk;
                opt.disabled = !allowed;
                opt.hidden = !allowed;
                if (allowed && firstAllowed === null) firstAllowed = opt.value;
            });
            target.value = firstAllowed || '';
        }
        openModal('moveModal');
    }

    // Edit/move buttons in fragments/fleet.html (data-action, see actions.js)
    TEActions.register({ openEditFleet: openEditFleet, openMoveFleet: openMoveFleet });

    // Delete confirmation: th:data-te-confirm on the form in fleet.html, handled by te-dialog.js.
    // Not `th:onsubmit` with string concatenation: Thymeleaf allows only numbers and booleans in event
    // handler attributes and otherwise aborts rendering mid-page, leaving a truncated table.

    document.addEventListener('DOMContentLoaded', function () {
        var garageSel = document.getElementById('addGarage');
        if (garageSel) {
            garageSel.addEventListener('change', syncAddJobs);
            syncAddJobs();
        }
        // Sortable column headers (shared utility, must load before this file).
        if (window.tableSortInit) tableSortInit('fleetTable');
    });
})();
