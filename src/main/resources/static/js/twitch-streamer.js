/**
 * Twitch-Streamer-Detailseite (`templates/twitch/streamer.html`).
 *
 * Inline-Editoren (Stufe, Notiz, Discord-Verknüpfung, Creator Code) auf- und zuklappen — Muster wie `fkToggle` in
 * `faction-view.js`, nur mit eigenem `tw-`Präfix, damit sich die Klassen der beiden Seiten nicht
 * ins Gehege kommen. Dazu die Nutzersuche für die Discord-Verknüpfung.
 *
 * Bewusst kein Polling: die Wochenzahlen ändern sich im Messtakt des Schedulers (Minuten), ein
 * Auto-Refresh wie in der Übersicht brächte hier nichts. Kein Diagramm — als die Seite entstand,
 * gab es noch keine Chart-Library; heute gäbe es `te-chart.js` (Chart.js).
 */
(function () {
    'use strict';

    function twToggle(btn) {
        const form = document.getElementById(btn.dataset.target);
        if (!form) return;
        const willOpen = !form.classList.contains('open');

        // Immer erst alles schliessen — sonst stehen zwei Editoren gleichzeitig offen und man
        // speichert den falschen.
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

    // Stift- und Abbrechen-Knöpfe tragen data-action="twToggle" (CSP: keine Inline-Handler).
    TEActions.register({ twToggle: twToggle });

    // Discord-Verknüpfung ändern: Suche wie im Anlege-Dialog der Übersicht (/twitch/api/users).
    // Leeres Feld + Speichern löst die Verknüpfung; der Server lehnt das ab, solange ein Creator
    // Code daran hängt.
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

        // Ohne Auswahl aus der Liste, aber mit Text im Feld wäre ein Speichern ein versehentliches Lösen.
        input.form.addEventListener('submit', function (event) {
            if (!hidden.value && input.value.trim() !== '') {
                event.preventDefault();
                hint.textContent = TEI18n.t('js.twitch.pick-from-list');
            }
        });
    })();
})();
