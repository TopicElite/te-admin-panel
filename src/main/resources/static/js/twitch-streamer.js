/**
 * Twitch streamer detail page (`templates/twitch/streamer.html`).
 *
 * Opens and closes the inline editors (tier, note, Discord link, creator code) — same pattern as
 * `fkToggle` in `faction-view.js`, but with its own `tw-` prefix so the classes of the two pages
 * do not collide. Plus the user search for the Discord link.
 *
 * Deliberately no polling: the weekly figures change at the scheduler's sampling rate (minutes),
 * an auto refresh like on the overview would gain nothing here.
 */
(function () {
    'use strict';

    function twToggle(btn) {
        const form = document.getElementById(btn.dataset.target);
        if (!form) return;
        const willOpen = !form.classList.contains('open');

        // Always close everything first — otherwise two editors are open at once and the
        // wrong one gets saved.
        document.querySelectorAll('.tw-editor.open').forEach(function (open) {
            open.classList.remove('open');
            const item = open.closest('.detail-item');
            if (item) item.classList.remove('editing');
        });

        if (!willOpen) return;
        form.classList.add('open');
        const item = form.closest('.detail-item');
        if (item) item.classList.add('editing');

        const field = form.querySelector('input[name="value"]:not([type="hidden"]), input[type="text"]');
        if (field) field.focus();
    }

    // Pencil and cancel buttons carry data-action="twToggle" (CSP: no inline handlers).
    TEActions.register({ twToggle: twToggle });

    // Change the Discord link: search like the create dialog of the overview (/twitch/api/users).
    // Empty field + save removes the link; the server refuses that while a creator code
    // is attached.
    (function () {
        const input = document.getElementById('twUserSearch');
        if (!input) return;
        const results = document.getElementById('twUserResults');
        const hidden = document.getElementById('twUserId');
        const hint = document.getElementById('twUserHint');
        const defaultHint = hint.textContent;
        let timer = null;

        function select(option) {
            hidden.value = option.id;
            input.value = option.label;
            results.classList.remove('open');
            hint.textContent = TEI18n.t('js.twitch.will-link', option.label, option.discordId);
        }

        input.addEventListener('input', function () {
            hidden.value = '';
            hint.textContent = defaultHint;
            clearTimeout(timer);
            const q = input.value.trim();
            if (q.length < 2) { results.classList.remove('open'); return; }
            timer = setTimeout(async function () {
                try {
                    const options = await (await fetch('/twitch/api/users?q=' + encodeURIComponent(q))).json();
                    results.replaceChildren();
                    if (!options.length) { results.classList.remove('open'); return; }
                    options.forEach(function (option) {
                        const row = document.createElement('div');
                        row.textContent = option.label;
                        row.addEventListener('click', function () { select(option); });
                        results.appendChild(row);
                    });
                    results.classList.add('open');
                } catch (e) { results.classList.remove('open'); }
            }, 250);
        });

        // Text in the field without a pick from the list: saving would remove the link by accident.
        input.form.addEventListener('submit', function (event) {
            if (!hidden.value && input.value.trim() !== '') {
                event.preventDefault();
                hint.textContent = TEI18n.t('js.twitch.pick-from-list');
            }
        });
    })();
})();
