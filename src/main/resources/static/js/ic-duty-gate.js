/**
 * Duty gate for the IC rights forms (`/admin/ic-groups`, web user → IC menu rights).
 *
 * Without the "Duty" right nobody can go on duty — and everything that requires duty is dead in
 * the game. So when the box is unticked these rights are locked and cleared (on save they arrive
 * as `false`, because `disabled` fields are not sent).
 *
 * The exception list mirrors `HasPermission()` in `te_staff/server/access/sessions.lua`, which allows
 * exactly these rights without duty. If the Lua side changes, DUTY_FREE has to follow.
 *
 * Active only in forms with `data-duty-gate` that contain a `canDuty` checkbox.
 */
(function () {
    'use strict';

    var DUTY_FREE = [
        'canDuty',          // the right itself
        'dutyExempt',       // duty exemption — matters all the more without duty
        'canSendpm',
        'canHighTeamChat',
        'canTeamChat',
        'canGuideChat'
    ];

    function initForm(form) {
        var dutyBox = form.querySelector('input[type="checkbox"][name="canDuty"]');
        if (!dutyBox) return;

        var boxes = Array.prototype.filter.call(
            form.querySelectorAll('input[type="checkbox"]'),
            function (cb) { return DUTY_FREE.indexOf(cb.name) === -1; }
        );
        // Remember checkboxes that were locked originally (group right, missing edit rights) —
        // re-enabling must NOT unlock them.
        boxes.forEach(function (cb) {
            cb.dataset.preLocked = cb.disabled ? '1' : '0';
        });

        var hint = form.querySelector('[data-duty-hint]');

        function apply() {
            var locked = !dutyBox.checked;
            boxes.forEach(function (cb) {
                var item = cb.closest('.permission-item');
                if (locked) {
                    cb.checked = false;
                    cb.disabled = true;
                    if (item) item.classList.add('disabled', 'duty-locked');
                } else if (cb.dataset.preLocked !== '1') {
                    cb.disabled = false;
                    if (item) item.classList.remove('disabled', 'duty-locked');
                } else if (item) {
                    item.classList.remove('duty-locked');
                }
            });
            if (hint) hint.style.display = locked ? '' : 'none';
        }

        dutyBox.addEventListener('change', apply);
        apply();
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('form[data-duty-gate]').forEach(initForm);
    });
})();
