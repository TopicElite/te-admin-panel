/* =============================================
   Import (/import/batch/{id})

   While an import runs (data-import-running), the page reloads
   every 4 s and so shows progress and counters.
   ============================================= */
(function () {
    document.addEventListener('DOMContentLoaded', function () {
        if (document.querySelector('[data-import-running="true"]')) {
            setTimeout(function () { window.location.reload(); }, 4000);
        }
    });
})();
