/* =============================================
   Delegierte Seiten-Aktionen — ersetzt Inline-Handler (onclick= & Co.)

   Die Content-Security-Policy erlaubt Skripte nur aus Dateien und aus
   <script>-Blöcken mit der Nonce der Anfrage; ein onclick="…" im Markup
   läuft dann nicht mehr (docs/security.md). Statt eines Handlers trägt das
   Element den NAMEN einer Aktion, die Seite registriert die Aktion einmal:

     <button data-action="openCreate">            → click
     <select data-action-change="applyTemplate">  → change
     <input  data-action-input="filter">          → input
     <input  data-action-keyup="filter">          → keyup
     <form   data-action-submit="save">           → submit
     <img    data-action-error="hideImage">       → error (Bild lädt nicht)

     TEActions.register({
         openCreate() { … },
         filter(el) { filterTable(el.value); },
     });

   Ein Handler bekommt (element, event): `element` ist das Element mit dem
   data-Attribut (nicht das angeklickte Kind), Werte stehen in seinen
   data-Attributen. Registriert wird in der Datei der Seite bzw. in ihrem
   Nonce-Skriptblock, nie in einer geteilten Datei, die zwei Seiten laden —
   doppelte Namen meldet register() in der Konsole.

   Mitgeliefert: `submitForm` (schickt das Formular des Elements ab, wie
   früher onchange="this.form.submit()") und `hideImage` (blendet ein Bild
   aus, das nicht lädt). Modals öffnen/schließen weiter über
   data-open-modal / data-close-modal (modal.js), Rückfragen über
   data-te-confirm (te-dialog.js).
   ============================================= */
const TEActions = (function () {
    const handlers = Object.create(null);
    const EVENTS = { click: 'action', change: 'actionChange', input: 'actionInput', keyup: 'actionKeyup', submit: 'actionSubmit' };
    const ATTRS = { click: 'data-action', change: 'data-action-change', input: 'data-action-input', keyup: 'data-action-keyup', submit: 'data-action-submit' };

    function register(map) {
        Object.keys(map).forEach(function (name) {
            if (handlers[name]) console.warn('TEActions: Aktion "' + name + '" ist doppelt registriert');
            handlers[name] = map[name];
        });
    }

    function run(name, el, event) {
        const handler = handlers[name];
        if (!handler) {
            console.warn('TEActions: keine Aktion "' + name + '" registriert');
            return;
        }
        handler.call(el, el, event);
    }

    Object.keys(EVENTS).forEach(function (type) {
        document.addEventListener(type, function (event) {
            const el = event.target.closest ? event.target.closest('[' + ATTRS[type] + ']') : null;
            if (!el || el.disabled) return;
            run(el.dataset[EVENTS[type]], el, event);
        });
    });

    // `error` blubbert nicht: Capture-Phase am document erreicht jedes Bild. Ist die Aktion noch
    // nicht registriert (Seitenskript lädt später), übernimmt der Nachlauf bei `load`.
    document.addEventListener('error', function (event) {
        const el = event.target;
        const name = el && el.dataset ? el.dataset.actionError : null;
        if (name && handlers[name]) run(name, el, event);
    }, true);

    // Bilder, die schon vor diesem Skript gescheitert sind, haben ihr `error` verpasst.
    window.addEventListener('load', function () {
        document.querySelectorAll('img[data-action-error]').forEach(function (img) {
            if (img.complete && img.naturalWidth === 0 && img.getAttribute('src')) run(img.dataset.actionError, img, null);
        });
    });

    register({
        submitForm(el) { el.form.submit(); },
        hideImage(el) { el.style.display = 'none'; },
    });

    return { register: register };
})();
