/* =============================================
   TE Admin Panel - Dialogs and toasts

   Replaces window.alert / window.confirm: browser dialogs block the whole
   tab, cannot be styled and show the origin URL.

   Native <dialog> with showModal() so the browser provides focus trap,
   Escape, inert background and focus return.
   ============================================= */

const TEDialog = {
    get LABEL_CANCEL() { return TEI18n.t('js.common.cancel'); },
    get LABEL_CONFIRM() { return TEI18n.t('js.common.confirm'); },
    get LABEL_UNDO() { return TEI18n.t('js.common.undo'); },

    // A plain receipt can be short; a toast with Undo needs time to be clicked.
    TOAST_MS: 2600,
    TOAST_MS_UNDO: 5000,

    LEVELS: ['normal', 'destructive'],

    /**
     * Confirmation before an irreversible action.
     * @param {{title:string, body?:string|string[], confirmLabel?:string, level?:'normal'|'destructive'}} options
     * @returns {Promise<boolean>}
     */
    confirm: function(options) {
        return this.open(options, null);
    },

    /**
     * Confirmation that requires typing the exact name. The lock here is a
     * convenience; the real check is on the server.
     *
     * onConfirmValue receives the ACTUALLY typed text. It goes to the server
     * unfiltered so the server checks real input, not the expected name the
     * page inserted itself.
     * @param {{title:string, body?:string|string[], expect:string, confirmLabel?:string, onConfirmValue?:Function}} options
     * @returns {Promise<boolean>}
     */
    prompt: function(options) {
        if (!options || !options.expect) {
            throw new Error('tePrompt braucht einen erwarteten Text (expect).');
        }
        return this.open({ level: 'destructive', ...options }, String(options.expect));
    },

    /**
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
            // With reduced motion no transitionend fires.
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
     * Builds the dialog, opens it and resolves when it closes. A fresh element
     * per call so no state leaks from an earlier confirmation.
     * @param {Object} options
     * @param {?string} expect expected text, or null for a plain confirmation
     * @returns {Promise<boolean>}
     */
    open: function(options, expect) {
        const config = options || {};

        // Fallback without <dialog>. A typed confirmation needs prompt(), not confirm():
        // otherwise onConfirmValue never gets a value, `confirmName` stays empty and the
        // server rejects the action.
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

        // A counter instead of Date.now(): two dialogs can be created in the same millisecond,
        // and duplicate ids break aria-labelledby.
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

            // A click on the <dialog> itself (the area behind the panel) cancels.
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
            // Focus never starts on the destructive action: a reflexive Enter
            // must not delete anything.
            cancelButton.focus();
        });
    },

    /**
     * The expected text stays visible above the field, not as a placeholder:
     * a placeholder disappears with the first character, exactly when it is
     * needed for comparison.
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
 * Comparison form for typed confirmations: case-insensitive, trimmed, inner whitespace runs count
 * as one. The latter is required: a name with a trailing space in the DB is rendered with ONE
 * space because HTML collapses whitespace, so it could never be matched otherwise.
 * Server counterpart: utils/ConfirmName.kt.
 */
function teNormalizeConfirm(value) {
    return String(value == null ? '' : value).replace(/\s+/g, ' ').trim().toLowerCase();
}

function teConfirm(options) { return TEDialog.confirm(options); }
function tePrompt(options)  { return TEDialog.prompt(options); }
function teToast(message, options) { return TEDialog.toast(message, options); }

/**
 * Submits a form after confirmation. The teConfirmed flag keeps the
 * confirmation from opening again.
 *
 * requestSubmit, not submit(): only then the clicked button stays the
 * submitter and its name/value is sent.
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
   Declarative wiring: a button or form carries data-te-confirm (text) and
   optionally data-te-expect (typed confirmation); this handler does the rest.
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

        // The answer comes later: stop here and resubmit afterwards.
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

    // The typed text must reach the form, otherwise the server cannot check it.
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
