/**
 * Duty-Gate für die IC-Rechte-Formulare (`/admin/ic-groups`, WebUser → IC-Menü Rechte).
 *
 * Ohne das Recht „Duty" kann niemand in den Dienst gehen — und alles, was der Duty-Pflicht
 * unterliegt, ist damit im Spiel tot. Fehlt der Haken, werden diese Rechte deshalb gesperrt und
 * geleert (beim Speichern kommen sie als `false` an, weil `disabled` nicht mit gesendet wird).
 *
 * Die Ausnahmeliste ist der Spiegel von `HasPermission()` in `te_staff/server/access/sessions.lua` — dort sind
 * genau diese Rechte ohne Dienst erlaubt. Ändert sich die Lua-Seite, muss DUTY_FREE mitwandern.
 *
 * Aktiv nur in Formularen mit `data-duty-gate`, die eine `canDuty`-Checkbox enthalten.
 */
(function () {
    'use strict';

    var DUTY_FREE = [
        'canDuty',          // das Recht selbst
        'dutyExempt',       // Duty-Ausnahme — ohne Duty erst recht relevant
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
        // Ursprünglich gesperrte Checkboxen (Gruppen-Recht, fehlende Bearbeitungsrechte) merken —
        // die dürfen beim Wieder-Aktivieren NICHT freigeschaltet werden.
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
