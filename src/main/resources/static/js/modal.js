/* =============================================
   TE Admin Panel - Modal Management
   Requires utils.js.

   The existing dialogs are hand-built overlays (<div class="modal-overlay">),
   not native <dialog>, so they lack what showModal() provides: initial focus,
   focus trap, focus return and an inert background. This file adds those four
   without any markup change. New dialogs should follow te-dialog.js instead,
   where the browser does the work.
   ============================================= */

const TEModal = {
    /* Most recently opened last. Escape and the focus trap only apply to the
       topmost dialog; document.querySelector() would return the FIRST one in
       the DOM, which is wrong with two dialogs open. */
    stack: [],

    /* Only elements WE made inert. An element that was inert before must not be
       woken up on close. */
    inerted: [],

    /* A counter instead of Date.now(): two dialogs can need a title id in the
       same millisecond, and duplicate ids break aria-labelledby. */
    sequence: 0,

    /* Safari does not focus buttons on click; without this there is no target
       to return focus to on close. */
    lastPointerTarget: null,

    /* inert needs Chrome 102 / Safari 15.5 / Firefox 112. Without it,
       aria-hidden at least hides the background from screen readers; the focus
       trap below then alone guards against tabbing out. */
    INERT_ATTR: ('inert' in HTMLElement.prototype) ? 'inert' : 'aria-hidden',

    FOCUSABLE: 'a[href], area[href], button, input, select, textarea, summary, iframe, audio[controls], video[controls], [contenteditable], [tabindex]',

    /* Fields focus may start on. Buttons are deliberately NOT here: the first
       button in a ban or delete dialog is often the one that bans. */
    FIRST_FIELD: 'input:not([type="hidden"]):not([type="button"]):not([type="submit"]):not([type="reset"]), select, textarea',

    /**
     * @param {HTMLElement} overlay
     */
    open: function(overlay) {
        if (!overlay || overlay.classList.contains('active')) return;

        this.stack.push({ overlay: overlay, trigger: this.triggerOf(overlay) });
        overlay.classList.add('active');
        document.body.style.overflow = 'hidden';

        this.describe(overlay);
        this.applyInert();
        this.focusFirst(overlay);
    },

    /**
     * The only way to close a dialog: button, cross, Escape and backdrop click
     * all end here, so focus return and background are never forgotten.
     * @param {HTMLElement} overlay
     */
    close: function(overlay) {
        if (!overlay) return;

        const index = this.stack.findIndex(entry => entry.overlay === overlay);
        const entry = index === -1 ? null : this.stack.splice(index, 1)[0];

        overlay.classList.remove('active');
        const dialog = this.dialogOf(overlay);
        dialog.removeAttribute('aria-modal');

        if (this.stack.length === 0) {
            document.body.style.overflow = '';
            this.clearInert();
        } else {
            // The dialog below is now topmost and must become usable again.
            this.applyInert();
        }

        this.restoreFocus(entry, overlay);
    },

    /* ---------- Focus ---------- */

    /**
     * Where focus returns on close, usually the button that opened the dialog.
     */
    triggerOf: function(overlay) {
        const active = document.activeElement;
        if (active && active !== document.body && !overlay.contains(active) && typeof active.focus === 'function') {
            return active;
        }
        // Safari does not focus buttons on click: activeElement is still <body>
        // and only the pointer knows what was pressed.
        return this.lastPointerTarget;
    },

    /**
     * Initial focus: explicit [autofocus], else the first input/select field,
     * else Cancel, else the dialog itself. Never a delete or ban action first:
     * a reflexive Enter must not cost anything.
     */
    focusFirst: function(overlay) {
        const dialog = this.dialogOf(overlay);
        const candidates = this.focusables(overlay);
        const target =
            candidates.find(el => el.hasAttribute('autofocus'))
            || candidates.find(el => el.matches(this.FIRST_FIELD))
            || candidates.find(el => el.matches('.btn-cancel, .modal-footer [data-close-modal]'))
            // The close cross comes last but before the container: a real
            // control is worth more to the keyboard, and closing breaks nothing.
            || candidates.find(el => el.matches('.modal-close'))
            || dialog;

        // The overlay transitions from visibility: hidden; an element the
        // browser does not yet consider visible cannot take focus, so retry on
        // the next frame.
        target.focus();
        if (document.activeElement !== target) {
            requestAnimationFrame(() => {
                if (overlay.classList.contains('active')) target.focus();
            });
        }
    },

    restoreFocus: function(entry, overlay) {
        const target = entry && entry.trigger;
        if (target && target.isConnected && typeof target.focus === 'function') {
            target.focus();
            if (document.activeElement === target) return;
        }

        // The trigger is gone (row deleted, table redrawn) or not focusable.
        // Focus must not stay in the hidden dialog, or typing goes nowhere.
        if (overlay.contains(document.activeElement)) {
            document.activeElement.blur();
        }
    },

    /**
     * Focusable elements in the dialog, queried on EVERY Tab. A list collected
     * on open goes stale once a dialog loads rows later or disables fields.
     */
    focusables: function(root) {
        return Array.prototype.filter.call(root.querySelectorAll(this.FOCUSABLE), el => {
            if (el.disabled || el.hidden) return false;
            if (el.type === 'hidden') return false;
            if (el.getAttribute('tabindex') === '-1') return false;
            // Zero size also covers display:none, i.e. fields in hidden tabs.
            return el.getClientRects().length > 0;
        });
    },

    /* ---------- Screen reader labelling ---------- */

    /**
     * role/aria-modal/aria-labelledby go on the card (.modal), not the
     * backdrop: the card is the dialog.
     */
    describe: function(overlay) {
        const dialog = this.dialogOf(overlay);
        dialog.setAttribute('role', 'dialog');
        dialog.setAttribute('aria-modal', 'true');
        if (!dialog.hasAttribute('tabindex')) {
            // Fallback focus target when the dialog has no control (yet).
            // te-base.css hides the ring on [tabindex="-1"]. Wanted side
            // effect: the scrollable .modal becomes keyboard-scrollable.
            dialog.setAttribute('tabindex', '-1');
        }

        if (dialog.hasAttribute('aria-labelledby') || dialog.hasAttribute('aria-label')) return;

        const title = dialog.querySelector('.modal-title, .modal-header h1, .modal-header h2, .modal-header h3');
        if (!title) return;
        if (!title.id) {
            this.sequence += 1;
            title.id = 'te-modal-title-' + this.sequence;
        }
        dialog.setAttribute('aria-labelledby', title.id);
    },

    dialogOf: function(overlay) {
        return overlay.querySelector('.modal') || overlay;
    },

    /* ---------- Inert background ---------- */

    /**
     * Makes everything but the topmost dialog inert. Dialogs sit deep in the
     * tree, not as children of <body>, so the siblings of EVERY level on the
     * way up are made inert.
     *
     * Recomputed fully on every stack change; otherwise a second dialog that
     * is a sibling of the first would have to carve itself out of the first
     * one's inert set and back in on close.
     */
    applyInert: function() {
        this.clearInert();
        const top = this.stack[this.stack.length - 1];
        if (!top) return;

        let node = top.overlay;
        while (node && node !== document.body && node.parentElement) {
            const parent = node.parentElement;
            Array.prototype.forEach.call(parent.children, child => {
                if (child === node) return;
                if (child.matches('script, style, link, template')) return;
                // Native <dialog> lives in the top layer and toasts report on
                // the current action; neither is ever behind the backdrop, so
                // making them inert would only make them unusable.
                if (child.matches('dialog, .te-toasts')) return;
                if (child.hasAttribute(this.INERT_ATTR)) return;

                child.setAttribute(this.INERT_ATTR, 'true');
                this.inerted.push(child);
            });
            node = parent;
        }
    },

    clearInert: function() {
        this.inerted.forEach(el => el.removeAttribute(this.INERT_ATTR));
        this.inerted = [];
    },

    /* ---------- Keyboard ---------- */

    onKeydown: function(event) {
        if (this.stack.length === 0) return;
        // A native <dialog> on top (teConfirm, command palette) owns the
        // keyboard: the browser traps focus and handles Escape there. We would
        // otherwise close the dialog BELOW it.
        if (document.querySelector('dialog[open]')) return;

        const overlay = this.stack[this.stack.length - 1].overlay;

        if (event.key === 'Escape') {
            event.preventDefault();
            this.close(overlay);
            return;
        }
        if (event.key !== 'Tab') return;

        const items = this.focusables(overlay);
        if (items.length === 0) {
            // A dialog without controls (loading) must still keep focus.
            event.preventDefault();
            this.dialogOf(overlay).focus();
            return;
        }

        const first = items[0];
        const last = items[items.length - 1];
        const current = document.activeElement;

        if (!overlay.contains(current)) {
            event.preventDefault();
            (event.shiftKey ? last : first).focus();
            return;
        }
        if (event.shiftKey && current === first) {
            event.preventDefault();
            last.focus();
            return;
        }
        if (!event.shiftKey && current === last) {
            event.preventDefault();
            first.focus();
        }
    }
};

/**
 * @param {string} modalId
 */
function openModal(modalId) {
    TEModal.open(document.getElementById(modalId));
}

/**
 * @param {string} modalId
 */
function closeModal(modalId) {
    TEModal.close(document.getElementById(modalId));
}

/* capture: true so a feature script that swallows the key cannot break the
   focus trap. */
document.addEventListener('keydown', function(event) {
    TEModal.onKeydown(event);
}, true);

/* See triggerOf(): Safari does not focus the button on click. */
document.addEventListener('pointerdown', function(event) {
    const el = event.target.closest ? event.target.closest(TEModal.FOCUSABLE) : null;
    TEModal.lastPointerTarget = el;
}, true);

/* =============================================
   Delegated controls: elements carry data-open-modal / data-close-modal /
   data-close-banner and ONE document listener handles them, because inline
   handlers are blocked by the Content-Security-Policy.
   openModal/closeModal/closeBanner stay global for programmatic calls.
   ============================================= */
document.addEventListener('click', function(event) {
    const opener = event.target.closest('[data-open-modal]');
    if (opener) {
        openModal(opener.dataset.openModal);
        return;
    }

    const closer = event.target.closest('[data-close-modal]');
    if (closer) {
        // Without a value: the enclosing modal, so a close cross need not know
        // its id.
        const id = closer.dataset.closeModal;
        if (id) {
            closeModal(id);
        } else {
            TEModal.close(closer.closest('.modal-overlay'));
        }
        return;
    }

    const bannerCloser = event.target.closest('[data-close-banner]');
    if (bannerCloser) {
        closeBanner(bannerCloser);
        return;
    }

    // A click on the backdrop itself (target is the overlay, not something
    // inside) closes. Never stopPropagation() on .modal: it would swallow
    // every click on its way to this document listener.
    if (event.target.classList.contains('modal-overlay')) {
        TEModal.close(event.target);
    }
});
