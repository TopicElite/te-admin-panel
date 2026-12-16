/* =============================================
   TE Admin Panel - Modal Management
   Geladen auf allen Seiten via layout.html scripts-Fragment.
   Voraussetzung: utils.js

   Die 98 Bestandsdialoge sind handgebaute Overlays (<div class="modal-overlay">),
   kein natives <dialog>. Damit fehlt alles, was showModal() geschenkt bekommt:
   Anfangsfokus, Fokusfalle, Fokusrueckgabe und ein inerter Hintergrund. Diese
   Datei baut genau diese vier Dinge nach — ohne eine einzige Markup-Aenderung,
   damit sie fuer alle 98 auf einmal gelten.

   Warum nicht auf <dialog> umbauen: das waeren 98 Markup-Umbauten in 33
   Templates, jeder davon eine eigene Fehlerquelle. Neue Dialoge gehoeren
   trotzdem nach dem Muster von te-dialog.js gebaut — dort macht der Browser
   die Arbeit.
   ============================================= */

const TEModal = {
    /* Zuletzt geoeffnet steht hinten. Escape und die Fokusfalle betreffen immer
       nur den obersten Dialog — document.querySelector() liefert dagegen den
       ERSTEN im DOM, also bei zwei offenen Dialogen den falschen. */
    stack: [],

    /* Nur die Elemente, die WIR stillgelegt haben. Ein Element, das schon vorher
       inert war, darf beim Schliessen nicht aufgeweckt werden. */
    inerted: [],

    /* Fortlaufend statt Date.now(): zwei Dialoge koennen in derselben
       Millisekunde eine Titel-Id brauchen, und zwei gleiche ids brechen
       aria-labelledby. Muster wie in te-dialog.js. */
    sequence: 0,

    /* Safari fokussiert Knoepfe beim Klick nicht. Ohne diese Merkung haetten wir
       dort beim Schliessen kein Ziel fuer die Fokusrueckgabe. */
    lastPointerTarget: null,

    /* inert ist erst ab Chrome 102 / Safari 15.5 / Firefox 112 da. Wo es fehlt,
       bleibt aria-hidden: das nimmt den Hintergrund wenigstens aus der Vorlesung
       heraus — vor dem Tabben schuetzt dann allein die Fokusfalle unten. */
    INERT_ATTR: ('inert' in HTMLElement.prototype) ? 'inert' : 'aria-hidden',

    FOCUSABLE: 'a[href], area[href], button, input, select, textarea, summary, iframe, audio[controls], video[controls], [contenteditable], [tabindex]',

    /* Felder, auf denen der Fokus starten darf. Knoepfe stehen bewusst NICHT
       hier: der erste Knopf in einem Ban- oder Loeschdialog ist regelmaessig der,
       der sperrt. */
    FIRST_FIELD: 'input:not([type="hidden"]):not([type="button"]):not([type="submit"]):not([type="reset"]), select, textarea',

    /**
     * Oeffnet einen Dialog.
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
     * Schliesst einen Dialog. Einziger Schliessweg — Knopf, Kreuz, Escape und
     * Klick daneben laufen alle hier hinein, damit Fokusrueckgabe und
     * Hintergrund nicht an drei von vier Stellen vergessen werden.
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
            // Der darunterliegende Dialog ist jetzt der oberste und muss wieder
            // bedienbar werden.
            this.applyInert();
        }

        this.restoreFocus(entry, overlay);
    },

    /* ---------- Fokus ---------- */

    /**
     * Merkt sich, wohin der Fokus beim Schliessen zurueck soll. Das ist in aller
     * Regel der Knopf, der den Dialog geoeffnet hat.
     */
    triggerOf: function(overlay) {
        const active = document.activeElement;
        if (active && active !== document.body && !overlay.contains(active) && typeof active.focus === 'function') {
            return active;
        }
        // Safari fokussiert Knoepfe beim Klick nicht — dort ist activeElement
        // noch <body> und nur der Zeiger weiss, was gedrueckt wurde.
        return this.lastPointerTarget;
    },

    /**
     * Anfangsfokus. Reihenfolge: ausdrueckliches [autofocus], sonst das erste
     * Eingabe-/Auswahlfeld, sonst Abbrechen, sonst der Dialog selbst.
     * Niemals zuerst auf eine Aktion, die loescht oder sperrt: ein reflexhaftes
     * Enter darf nichts kosten.
     */
    focusFirst: function(overlay) {
        const dialog = this.dialogOf(overlay);
        const candidates = this.focusables(overlay);
        const target =
            candidates.find(el => el.hasAttribute('autofocus'))
            || candidates.find(el => el.matches(this.FIRST_FIELD))
            || candidates.find(el => el.matches('.btn-cancel, .modal-footer [data-close-modal]'))
            // Das Schliessen-Kreuz erst zum Schluss, aber vor dem Container: ein
            // echtes Bedienelement ist fuer die Tastatur mehr wert als ein
            // Behaelter, und Schliessen kann nichts kaputtmachen.
            || candidates.find(el => el.matches('.modal-close'))
            || dialog;

        // Der Overlay traegt visibility: hidden mit Uebergang; ein Element, das
        // der Browser in diesem Moment noch nicht als sichtbar rechnet, laesst
        // sich nicht fokussieren. Darum ein zweiter Versuch im naechsten Bild.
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

        // Der Ausloeser ist weg (Zeile geloescht, Tabelle neu gezeichnet) oder
        // nicht mehr fokussierbar. Der Fokus darf dann jedenfalls nicht im
        // unsichtbaren Dialog haengen bleiben — sonst tippt man ins Nichts.
        if (overlay.contains(document.activeElement)) {
            document.activeElement.blur();
        }
    },

    /**
     * Fokussierbare Elemente im Dialog — bei JEDEM Tab neu erfragt.
     * Eine beim Oeffnen gesammelte Liste geht schief, sobald ein Dialog Zeilen
     * nachlaedt (z.B. die Notiz-Historie, die erst nach dem fetch Inhalt hat)
     * oder Felder per JS sperrt.
     */
    focusables: function(root) {
        return Array.prototype.filter.call(root.querySelectorAll(this.FOCUSABLE), el => {
            if (el.disabled || el.hidden) return false;
            if (el.type === 'hidden') return false;
            if (el.getAttribute('tabindex') === '-1') return false;
            // Nullgroesse deckt display:none mit ab — und damit die Felder in
            // gerade nicht sichtbaren Reitern innerhalb eines Dialogs.
            return el.getClientRects().length > 0;
        });
    },

    /* ---------- Beschriftung fuer die Vorlesung ---------- */

    /**
     * role/aria-modal/aria-labelledby sitzen auf der Karte (.modal), nicht auf
     * der Abdunklung: die Abdunklung ist Hintergrund, der Dialog ist die Karte.
     */
    describe: function(overlay) {
        const dialog = this.dialogOf(overlay);
        dialog.setAttribute('role', 'dialog');
        dialog.setAttribute('aria-modal', 'true');
        if (!dialog.hasAttribute('tabindex')) {
            // Auffangziel fuer den Fokus, wenn im Dialog (noch) nichts
            // Bedienbares steht. te-base.css unterdrueckt den Ring an
            // [tabindex="-1"] bereits — der gehoert an das Bedienelement, nicht
            // an den Kasten. Nebenwirkung erwuenscht: der scrollbare .modal
            // laesst sich damit auch per Tastatur scrollen.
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

    /* ---------- Hintergrund stilllegen ---------- */

    /**
     * Legt alles ausser dem obersten Dialog still. Weil die Dialoge irgendwo
     * tief im Seitenbaum stehen (nicht als Kinder von <body>), reicht es nicht,
     * die Geschwister von <body> anzufassen: stillgelegt werden die Geschwister
     * JEDER Ebene auf dem Weg vom Dialog nach oben.
     *
     * Bei jeder Aenderung am Stapel komplett neu gerechnet. Sonst muesste ein
     * zweiter Dialog, der als Geschwister des ersten im Markup steht, sich
     * selbst aus dessen Stilllegung herausoperieren — und beim Schliessen
     * wieder hinein.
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
                // Natives <dialog> liegt in der Top-Layer ueber allem, und die
                // Toasts sind Rueckmeldungen zum laufenden Vorgang. Beides
                // stillzulegen wuerde es unbedienbar machen, ohne dass es je
                // hinter der Abdunklung laege.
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

    /* ---------- Tastatur ---------- */

    onKeydown: function(event) {
        if (this.stack.length === 0) return;
        // Liegt ein natives <dialog> darueber (teConfirm, Kommando-Palette),
        // gehoert die Tastatur ihm: der Browser hat dort seine eigene Fokusfalle
        // und schliesst auf Escape selbst. Wir wuerden sonst den Dialog
        // DARUNTER zumachen.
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
            // Ein Dialog ohne Bedienelement (Ladezustand) darf den Fokus
            // trotzdem nicht nach hinten entlassen.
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
 * Öffnet ein Modal anhand seiner ID.
 * Setzt body overflow auf hidden um Hintergrund-Scrollen zu verhindern.
 * @param {string} modalId
 */
function openModal(modalId) {
    TEModal.open(document.getElementById(modalId));
}

/**
 * Schließt ein Modal anhand seiner ID.
 * @param {string} modalId
 */
function closeModal(modalId) {
    TEModal.close(document.getElementById(modalId));
}

/* Fokusfalle und Escape. capture: true, damit ein Feature-Skript, das den
   Tastendruck unterwegs schluckt, die Falle nicht loechrig macht. */
document.addEventListener('keydown', function(event) {
    TEModal.onKeydown(event);
}, true);

/* Siehe triggerOf(): in Safari ist der Knopf beim Klick nicht fokussiert, also
   merken wir uns hier, worauf der Zeiger ging. */
document.addEventListener('pointerdown', function(event) {
    const el = event.target.closest ? event.target.closest(TEModal.FOCUSABLE) : null;
    TEModal.lastPointerTarget = el;
}, true);

/* =============================================
   Delegierte Bedienung — ersetzt 418 Inline-onclick

   Statt onclick="closeModal('x')" an jedem Knopf trägt das Element ein
   data-Attribut, und EIN Listener am document erledigt alle. Gründe:

   - Inline-Handler verhindern jede spätere Content-Security-Policy.
   - Ein Knopf mit onclick ist eine Insel: gemeinsame Zustände (laden,
     gesperrt, bereits geschlossen) lassen sich so nicht durchsetzen.
   - 418 Kopien derselben Zeile sind 418 Stellen, an denen ein Tippfehler
     unbemerkt bleibt.

   Die globalen Funktionen openModal/closeModal/closeBanner bleiben — anderes
   JS ruft sie programmatisch auf. Nur die Inline-Aufrufe im Markup entfallen.
   ============================================= */
document.addEventListener('click', function(event) {
    const opener = event.target.closest('[data-open-modal]');
    if (opener) {
        openModal(opener.dataset.openModal);
        return;
    }

    const closer = event.target.closest('[data-close-modal]');
    if (closer) {
        // Mit Wert: gezielt. Ohne Wert: das Modal, in dem der Knopf steckt —
        // so braucht ein Schließen-Kreuz seine eigene ID nicht zu kennen.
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

    // Klick NEBEN das Modal schliesst. `event.target === overlay` heisst: der
    // Klick ging direkt auf die Abdunklung, nicht auf etwas darin.
    //
    // Genau das ersetzt zwei Altlasten auf einmal:
    //   1. onclick="closeModal('x')" am Overlay selbst — das feuerte auch bei
    //      Klicks INNERHALB des Modals, weil der Klick dorthin hochblubbert.
    //   2. onclick="event.stopPropagation()" am .modal darin, das nur gebaut
    //      wurde, um (1) zu entschaerfen. Es schluckt aber jeden Klick auf dem
    //      Weg zum document und macht damit jedes data-Attribut im Modal tot.
    //
    // In faction/list.html und faction/view.html trugen alle elf .modal-Container
    // dieses stopPropagation, obwohl ihre Overlays gar keinen Backdrop-Handler
    // hatten: es schuetzte nichts und blockierte alles.
    if (event.target.classList.contains('modal-overlay')) {
        TEModal.close(event.target);
    }
});
