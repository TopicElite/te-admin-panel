/* =============================================
   Server page: asks before the main server changes.

   The "main server" checkbox carries data-primary-confirm while another server is the main server. Ticking it
   puts that text on the form as data-te-confirm, so te-dialog.js asks on saving; unticking takes it away again,
   and every other save of the server goes through without a question.
   ============================================= */
document.addEventListener('DOMContentLoaded', function () {
    const box = document.querySelector('input[type="checkbox"][data-primary-confirm]');
    if (!box || !box.form) return;
    const form = box.form;

    function sync() {
        if (box.checked) {
            form.dataset.teConfirm = box.dataset.primaryConfirm;
            form.dataset.teConfirmTitle = box.dataset.primaryConfirmTitle || '';
            form.dataset.teConfirmLabel = box.dataset.primaryConfirmLabel || '';
            form.dataset.teConfirmLevel = 'normal';
        } else {
            delete form.dataset.teConfirm;
            delete form.dataset.teConfirmTitle;
            delete form.dataset.teConfirmLabel;
            delete form.dataset.teConfirmLevel;
        }
    }

    box.addEventListener('change', sync);
    sync();
});
