/* =============================================
   Delegated page actions — replace inline handlers (onclick= and friends)

   The Content Security Policy allows scripts only from files and from
   <script> blocks carrying the request nonce; an onclick="…" in the markup
   does not run (docs/security.md). Instead of a handler the element carries
   the NAME of an action, and the page registers the action once:

     <button data-action="openCreate">            → click
     <select data-action-change="applyTemplate">  → change
     <input  data-action-input="filter">          → input
     <input  data-action-keyup="filter">          → keyup
     <form   data-action-submit="save">           → submit
     <img    data-action-error="hideImage">       → error (image fails to load)

     TEActions.register({
         openCreate() { … },
         filter(el) { filterTable(el.value); },
     });

   A handler receives (element, event): `element` is the element with the
   data attribute (not the clicked child), values live in its data
   attributes. Register in the page's own file or its nonce script block,
   never in a shared file loaded by two pages — register() logs duplicate
   names to the console.

   Built in: `submitForm` (submits the element's form, like
   onchange="this.form.submit()") and `hideImage` (hides an image that
   fails to load). Modals still open/close via data-open-modal /
   data-close-modal (modal.js), confirmations via data-te-confirm
   (te-dialog.js).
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

    // `error` does not bubble: the capture phase on document reaches every image. If the action is
    // not registered yet (page script loads later), the pass on `load` takes over.
    document.addEventListener('error', function (event) {
        const el = event.target;
        const name = el && el.dataset ? el.dataset.actionError : null;
        if (name && handlers[name]) run(name, el, event);
    }, true);

    // Images that failed before this script ran have missed their `error`.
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
