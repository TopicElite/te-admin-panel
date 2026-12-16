/* =============================================
   TE Admin Panel - Dialoge und Rueckmeldungen
   Geladen auf allen Seiten via layout.html scripts-Fragment.

   Ersetzt window.alert / window.confirm. Grund: die Browser-Dialoge blockieren
   den gesamten Tab, lassen sich nicht gestalten und zeigen die Herkunfts-URL —
   in einem Panel, das Loeschungen ausloest, ist das die falsche Buehne.

   Warum natives <dialog> mit showModal() statt eigener Overlay-Bau:
   Fokusfalle, Escape, Inertisierung des Hintergrunds und die Rueckgabe des
   Fokus an den ausloesenden Knopf kommen damit vom Browser. Jede handgebaute
   Fassung dieser vier Dinge ist eine Fehlerquelle mehr.
   ============================================= */

const TEDialog = {
    get LABEL_CANCEL() { return TEI18n.t('js.common.cancel'); },
    get LABEL_CONFIRM() { return TEI18n.t('js.common.confirm'); },
    get LABEL_UNDO() { return TEI18n.t('js.common.undo'); },

    // Ohne Rueckgaengig-Knopf ist der Toast reine Quittung und darf kurz sein.
    // Mit Knopf ist er eine Handlungsmoeglichkeit und braucht Zeit zum Greifen.
    TOAST_MS: 2600,
    TOAST_MS_UNDO: 5000,

    LEVELS: ['normal', 'destructive'],

    /**
     * Rueckfrage vor einer nicht umkehrbaren Aktion.
     * @param {{title:string, body?:string|string[], confirmLabel?:string, level?:'normal'|'destructive'}} options
     * @returns {Promise<boolean>}
     */
    confirm: function(options) {
        return this.open(options, null);
    },

    /**
     * Rueckfrage, die den exakten Namen verlangt. Die Sperre hier ist
     * Bequemlichkeit — die Sicherung sitzt serverseitig.
     *
     * onConfirmValue bekommt den TATSAECHLICH getippten Text. Er wandert
     * ungefiltert zum Server, damit die Pruefung dort eine echte bleibt und
     * nicht den erwarteten Namen prueft, den die Seite selbst eingesetzt hat.
     * @param {{title:string, body?:string|string[], expect:string, confirmLabel?:string, onConfirmValue?:Function}} options
     * @returns {Promise<boolean>}
     */
    prompt: function(options) {
        if (!options || !options.expect) {
            throw new Error('tePrompt braucht einen erwarteten Text (expect).');
        }
        // Wer den Namen eintippen muss, loescht etwas Unwiederbringliches.
        return this.open({ level: 'destructive', ...options }, String(options.expect));
    },

    /**
     * Kurze Rueckmeldung am Bildschirmrand.
     * @param {string} message
     * @param {{undo?:Function, level?:'info'|'ok'|'error'}} [options]
     */
    toast: function(message, options) {
        const config = options || {};
        const host = this.toastHost();
        const node = document.createElement('div');
        node.className = 'te-toast';
        node.dataset.level = config.level || 'info';
        node.setAttribute('role', config.level === 'error' ? 'alert' : 'status');

        const text = document.createElement('span');
        text.className = 'te-toast__text';
        text.textContent = message;
        node.appendChild(text);

        let timer = null;
        const dismiss = () => {
            clearTimeout(timer);
            node.classList.add('is-leaving');
            node.addEventListener('transitionend', () => node.remove(), { once: true });
            // Falls die Bewegung unterdrueckt ist, feuert kein transitionend.
            setTimeout(() => node.remove(), 400);
        };

        if (typeof config.undo === 'function') {
            const undoButton = document.createElement('button');
            undoButton.type = 'button';
            undoButton.className = 'te-toast__undo';
            undoButton.textContent = this.LABEL_UNDO;
            undoButton.addEventListener('click', () => {
                dismiss();
                config.undo();
            });
            node.appendChild(undoButton);
        }

        const close = document.createElement('button');
        close.type = 'button';
        close.className = 'te-toast__close';
        close.setAttribute('aria-label', TEI18n.t('js.dialog.close-message'));
        close.innerHTML = '&times;';
        close.addEventListener('click', dismiss);
        node.appendChild(close);

        host.appendChild(node);
        requestAnimationFrame(() => node.classList.add('is-in'));
        timer = setTimeout(dismiss, config.undo ? this.TOAST_MS_UNDO : this.TOAST_MS);
        return node;
    },

    toastHost: function() {
        let host = document.querySelector('.te-toasts');
        if (host) return host;

        host = document.createElement('div');
        host.className = 'te-toasts';
        host.setAttribute('aria-live', 'polite');
        document.body.appendChild(host);
        return host;
    },

    /**
     * Baut den Dialog, oeffnet ihn und loest auf, sobald er geschlossen wird.
     * Ein frisches Element pro Aufruf: so kann kein Zustand einer frueheren
     * Rueckfrage in die naechste durchsickern.
     * @param {Object} options
     * @param {?string} expect erwarteter Text, oder null fuer eine reine Rueckfrage
     * @returns {Promise<boolean>}
     */
    open: function(options, expect) {
        const config = options || {};

        // Aeltere Umgebungen ohne <dialog> sollen nicht stumm scheitern.
        //
        // Bei einer Rueckfrage MIT Tippbestaetigung reicht confirm() nicht: ohne Eingabefeld
        // bekommt onConfirmValue nie einen Wert, das Formular traegt kein `confirmName` ein und
        // der Server lehnt ab — mit einer Meldung ueber einen Namen, den niemand tippen konnte.
        // Loeschen waere in so einer Umgebung schlicht unmoeglich.
        if (typeof HTMLDialogElement === 'undefined') {
            if (!expect) {
                return Promise.resolve(window.confirm(this.plainText(config, expect)));
            }
            const typed = window.prompt(this.plainText(config, expect), '');
            if (typed === null) { return Promise.resolve(false); }
            if (typeof config.onConfirmValue === 'function') { config.onConfirmValue(typed); }
            return Promise.resolve(teNormalizeConfirm(typed) === teNormalizeConfirm(expect));
        }

        const level = this.LEVELS.includes(config.level) ? config.level : 'normal';
        const dialog = document.createElement('dialog');
        dialog.className = 'te-dialog';
        dialog.dataset.level = level;

        const panel = document.createElement('div');
        panel.className = 'te-dialog__panel';
        dialog.appendChild(panel);

        // Fortlaufend statt Date.now(): zwei Dialoge koennen in derselben Millisekunde entstehen,
        // und zwei gleiche ids brechen aria-labelledby.
        this.sequence = (this.sequence || 0) + 1;
        const titleId = 'te-dialog-title-' + this.sequence;
        const title = document.createElement('h2');
        title.className = 'te-dialog__title';
        title.id = titleId;
        title.textContent = config.title || TEI18n.t('js.dialog.are-you-sure');
        panel.appendChild(title);
        dialog.setAttribute('aria-labelledby', titleId);

        this.paragraphs(config.body).forEach(line => {
            const paragraph = document.createElement('p');
            paragraph.className = 'te-dialog__body';
            paragraph.textContent = line;
            panel.appendChild(paragraph);
        });

        const confirmButton = document.createElement('button');
        confirmButton.type = 'button';
        confirmButton.className = 'te-dialog__btn te-dialog__btn--confirm';
        confirmButton.textContent = config.confirmLabel || this.LABEL_CONFIRM;

        const input = expect ? this.expectField(panel, expect, confirmButton) : null;

        const actions = document.createElement('div');
        actions.className = 'te-dialog__actions';
        const cancelButton = document.createElement('button');
        cancelButton.type = 'button';
        cancelButton.className = 'te-dialog__btn te-dialog__btn--cancel';
        cancelButton.textContent = config.cancelLabel || this.LABEL_CANCEL;
        actions.appendChild(cancelButton);
        actions.appendChild(confirmButton);
        panel.appendChild(actions);

        document.body.appendChild(dialog);

        return new Promise(resolve => {
            let answer = false;
            const finish = value => {
                answer = value;
                if (value && input && typeof config.onConfirmValue === 'function') {
                    config.onConfirmValue(input.value);
                }
                dialog.close();
            };

            cancelButton.addEventListener('click', () => finish(false));
            confirmButton.addEventListener('click', () => {
                if (confirmButton.disabled) return;
                finish(true);
            });

            // Klick auf den Hintergrund gilt als Abbruch. Das <dialog> selbst
            // ist die Flaeche hinter dem Panel — Treffer darauf heisst daneben.
            dialog.addEventListener('click', event => {
                if (event.target === dialog) finish(false);
            });

            if (input) {
                input.addEventListener('keydown', event => {
                    if (event.key !== 'Enter') return;
                    event.preventDefault();
                    if (!confirmButton.disabled) finish(true);
                });
            }

            dialog.addEventListener('close', () => {
                dialog.remove();
                resolve(answer);
            });

            dialog.showModal();
            // Der Fokus startet nie auf der zerstoerenden Aktion: ein
            // reflexhaftes Enter darf nichts loeschen.
            cancelButton.focus();
        });
    },

    /**
     * Feld fuer die Tipp-Bestaetigung. Der erwartete Text steht STEHEND ueber
     * dem Feld, nicht als Platzhalter — ein Platzhalter verschwindet beim
     * ersten Zeichen, also genau dann, wenn man abgleichen will, was man tippt.
     */
    expectField: function(panel, expect, confirmButton) {
        const wrap = document.createElement('div');
        wrap.className = 'te-dialog__expect';

        const hint = document.createElement('span');
        hint.className = 'te-dialog__expect-hint';
        hint.textContent = TEI18n.t('js.dialog.type-exactly');
        wrap.appendChild(hint);

        const value = document.createElement('code');
        value.className = 'te-dialog__expect-value';
        value.textContent = expect;
        wrap.appendChild(value);
        panel.appendChild(wrap);

        const input = document.createElement('input');
        input.type = 'text';
        input.className = 'te-dialog__input';
        input.autocomplete = 'off';
        input.spellcheck = false;
        input.setAttribute('aria-label', TEI18n.t('js.dialog.confirmation', expect));
        panel.appendChild(input);

        const target = teNormalizeConfirm(expect);
        const sync = () => {
            const matches = teNormalizeConfirm(input.value) === target;
            confirmButton.disabled = !matches;
            input.classList.toggle('is-valid', matches);
        };
        input.addEventListener('input', sync);
        sync();
        return input;
    },

    paragraphs: function(body) {
        if (!body) return [];
        if (Array.isArray(body)) return body.filter(Boolean);
        return String(body).split('\n\n').filter(Boolean);
    },

    plainText: function(config, expect) {
        const parts = [config.title || ''].concat(this.paragraphs(config.body));
        if (expect) parts.push(TEI18n.t('js.dialog.type-to-confirm', expect));
        return parts.filter(Boolean).join('\n\n');
    }
};

/**
 * Vergleichsform fuer Tipp-Bestaetigungen: Gross-/Kleinschreibung egal, Leerzeichen am Rand weg,
 * MEHRERE Leerzeichen im Inneren zaehlen als eins. Letzteres ist kein Komfort: ein Name wie
 * "Olaf " + " " + "Krombacher" (Leerzeichen am Ende des Vornamens in der DB) wird im Browser mit
 * EINEM Leerzeichen angezeigt — HTML fasst Leerzeichen zusammen. Ohne das hier war der Knopf fuer
 * genau diesen Charakter nie freizuschalten. Gegenstueck auf dem Server: utils/ConfirmName.kt.
 */
function teNormalizeConfirm(value) {
    return String(value == null ? '' : value).replace(/\s+/g, ' ').trim().toLowerCase();
}

/* Kurze Namen fuer den Aufruf aus Templates und Feature-Skripten. */
function teConfirm(options) { return TEDialog.confirm(options); }
function tePrompt(options)  { return TEDialog.prompt(options); }
function teToast(message, options) { return TEDialog.toast(message, options); }

/**
 * Schickt ein Formular nach erteilter Zusage ab. Die Marke teConfirmed sorgt
 * dafuer, dass die Rueckfrage nicht ein zweites Mal aufgeht.
 *
 * requestSubmit statt submit(): nur so bleibt der ausloesende Knopf der
 * Submitter, sein name/value also im Datensatz — form.submit() wirft ihn weg.
 * @param {HTMLFormElement} form
 * @param {HTMLElement} [submitter]
 */
function teSubmitForm(form, submitter) {
    if (!form) return;
    form.dataset.teConfirmed = 'true';

    const isSubmitter = submitter && submitter.form === form && submitter.type === 'submit';
    if (typeof form.requestSubmit === 'function') {
        form.requestSubmit(isSubmitter ? submitter : undefined);
        return;
    }
    HTMLFormElement.prototype.submit.call(form);
}

/* =============================================
   Deklarative Verdrahtung

   Statt 53 Einzelfaelle im Template: ein Knopf oder Formular traegt
   data-te-confirm (Fliesstext) und optional data-te-expect (Tipp-Bestaetigung),
   den Rest macht dieser Handler. Ohne data-te-confirm passiert nichts.
   ============================================= */
const TEConfirmGuard = {
    init: function() {
        document.addEventListener('submit', this.onSubmit.bind(this), true);
        document.addEventListener('click', this.onClick.bind(this), true);
    },

    onSubmit: function(event) {
        const form = event.target;
        if (!(form instanceof HTMLFormElement)) return;
        if (form.dataset.teConfirmed === 'true') return;
        if (!form.dataset.teConfirm) return;

        // Eine Zusage kommt erst spaeter — das Formular muss hier anhalten und
        // wird nach der Antwort erneut vorgelegt.
        event.preventDefault();
        event.stopPropagation();
        this.ask(form, form).then(ok => {
            if (ok) teSubmitForm(form);
        });
    },

    onClick: function(event) {
        const trigger = event.target.closest?.('[data-te-confirm][data-te-form], button[data-te-confirm][type="submit"]');
        if (!trigger) return;

        const form = trigger.dataset.teForm
            ? document.getElementById(trigger.dataset.teForm)
            : trigger.closest('form');
        if (!form) return;
        if (form.dataset.teConfirmed === 'true') return;

        event.preventDefault();
        event.stopPropagation();
        this.ask(trigger, form).then(ok => {
            if (ok) teSubmitForm(form, trigger);
        });
    },

    ask: function(element, form) {
        const data = element.dataset;
        const options = {
            title: data.teConfirmTitle || TEI18n.t('js.dialog.are-you-sure'),
            body: data.teConfirm,
            confirmLabel: data.teConfirmLabel || this.defaultLabel(data),
            level: data.teConfirmLevel || 'destructive'
        };
        if (!data.teExpect) return TEDialog.confirm(options);

        const field = data.teExpectField || 'confirmName';
        return TEDialog.prompt({
            ...options,
            expect: data.teExpect,
            onConfirmValue: value => this.writeField(form, field, value)
        });
    },

    // Without a label of its own the button stays neutral; only an explicitly destructive
    // confirmation says "Delete", so switching a module off never reads like deleting it.
    defaultLabel: function(data) {
        return data.teConfirmLevel === 'destructive'
            ? TEI18n.t('js.common.delete')
            : TEI18n.t('js.common.confirm');
    },

    // Der getippte Text muss im Formular landen, sonst kann der Server ihn
    // nicht pruefen — und Stufe 3 waere eine Attrappe.
    writeField: function(form, name, value) {
        let field = form.querySelector('input[type="hidden"][name="' + name + '"]');
        if (!field) {
            field = document.createElement('input');
            field.type = 'hidden';
            field.name = name;
            form.appendChild(field);
        }
        field.value = value;
    }
};

document.addEventListener('DOMContentLoaded', function() {
    TEConfirmGuard.init();
});
