/* Page of one resource update (fivem/update-run.html): while the update works in the background, follow its state
   and log; once a step ends, reload so the page shows the plan or the buttons of the new state. */
(function () {
    'use strict';
    const box = document.getElementById('update-run');
    if (!box || box.dataset.working !== 'true') return;
    const url = box.dataset.statusUrl;
    const status = document.getElementById('update-status');
    const log = document.getElementById('update-log');

    async function poll() {
        try {
            const response = await fetch(url, { headers: { Accept: 'application/json' }, credentials: 'same-origin' });
            if (!response.ok) return setTimeout(poll, 5000);
            const data = await response.json();
            if (status) status.textContent = data.label;
            if (log) log.textContent = data.log;
            if (!data.working) return window.location.reload();
        } catch (e) {
            // a dropped connection is retried, the update itself goes on without the page
        }
        setTimeout(poll, 2000);
    }
    setTimeout(poll, 1500);
})();
