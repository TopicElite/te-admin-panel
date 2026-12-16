/* =============================================
   Massen-Entbannung (/bans/mass-unban)

   - Auswahl in der Vorschau (und bei den Nachzüglern): zählt die Panel-Banns der
     angehakten Zeilen (data-bans) und setzt daraus Knopftext und die Zahl, die im
     Bestätigungsdialog eingetippt werden muss (data-te-expect, te-dialog.js).
     Die verbindliche Prüfung macht der Server (BanMassRevokeService).
   - Detailseite: solange die Aktion läuft, alle 4 s neu laden (data-mr-running).
   ============================================= */
(function () {
    function initSelect(form) {
        const boxes = Array.from(form.querySelectorAll('input[type="checkbox"][data-bans]'));
        const all = form.querySelector('[data-mr-all]');
        const total = form.querySelector('[data-mr-total]');
        const submit = form.querySelector('[data-mr-submit]');
        const label = form.querySelector('[data-mr-label]');

        function update() {
            let sum = 0;
            boxes.forEach(function (box) {
                if (box.checked) sum += Number(box.dataset.bans || 0);
                const row = box.closest('tr');
                if (row) row.classList.toggle('is-off', !box.checked);
            });
            if (total) total.textContent = String(sum);
            if (label) label.textContent = TEI18n.t('js.mass-unban.submit', sum.toLocaleString(TEI18n.lang));
            if (submit) {
                submit.dataset.teExpect = String(sum);
                submit.disabled = sum === 0;
            }
            if (all) {
                const checked = boxes.filter(function (b) { return b.checked; }).length;
                all.checked = checked === boxes.length;
                all.indeterminate = checked > 0 && checked < boxes.length;
            }
        }

        boxes.forEach(function (box) { box.addEventListener('change', update); });
        if (all) {
            all.addEventListener('change', function () {
                boxes.forEach(function (box) { box.checked = all.checked; });
                update();
            });
        }
        update();
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('form[data-mr-select]').forEach(initSelect);

        const running = document.querySelector('[data-mr-running="true"]');
        if (running) {
            setTimeout(function () { window.location.reload(); }, 4000);
        }
    });
})();
