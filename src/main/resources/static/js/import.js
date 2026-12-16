/* =============================================
   Import (/import/batch/{id})

   Solange ein Import läuft (data-import-running), lädt die
   Seite alle 4 s neu und zeigt so Fortschritt und Zähler.
   ============================================= */
(function () {
    document.addEventListener('DOMContentLoaded', function () {
        if (document.querySelector('[data-import-running="true"]')) {
            setTimeout(function () { window.location.reload(); }, 4000);
        }
    });
})();
