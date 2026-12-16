// Handy-Apps eines Charakters (fivem/phone.html). Füllt die Dialoge aus den data-Attributen des
// angeklickten Knopfs — ein delegierter Listener statt onclick, die Werte kommen nie per Inline-Thymeleaf.

(function () {
    function setVal(id, value) {
        const el = document.getElementById(id);
        if (el) el.value = value == null ? '' : value;
    }

    function setChecked(id, value) {
        const el = document.getElementById(id);
        if (el) el.checked = value === 'true';
    }

    // Beim Einblenden den Ausgangswert wiederherstellen: '' würde ein Inline-display:flex mit löschen.
    function show(id, visible) {
        const el = document.getElementById(id);
        if (el) el.style.display = visible ? (el.dataset.shownDisplay || '') : 'none';
    }

    function openContact(btn) {
        const isNew = btn.dataset.new === 'true';
        document.getElementById('phoneContactTitle').textContent = TEI18n.t(isNew ? 'js.fivem.phone.contact-new' : 'js.fivem.phone.contact-edit');
        setVal('phoneContactOriginal', isNew ? '' : btn.dataset.number);
        setVal('phoneContactNumber', isNew ? '' : btn.dataset.number);
        setVal('phoneContactFirst', isNew ? '' : btn.dataset.first);
        setVal('phoneContactLast', isNew ? '' : btn.dataset.last);
        setVal('phoneContactEmail', isNew ? '' : btn.dataset.email);
        setVal('phoneContactAddress', isNew ? '' : btn.dataset.address);
        setChecked('phoneContactFavourite', isNew ? 'false' : btn.dataset.favourite);
        openModal('phoneContactModal');
    }

    function openMessage(btn) {
        setVal('phoneMessageId', btn.dataset.id);
        setVal('phoneMessageContent', btn.dataset.content);
        openModal('phoneMessageModal');
    }

    function openAccount(btn) {
        document.getElementById('phoneAccountTitle').textContent = btn.dataset.label + ': ' + btn.dataset.username;
        setVal('phoneAccountApp', btn.dataset.app);
        setVal('phoneAccountUsername', btn.dataset.username);
        setVal('phoneAccountDisplay', btn.dataset.display);
        setVal('phoneAccountBio', btn.dataset.bio);
        setChecked('phoneAccountVerified', btn.dataset.verified);
        setChecked('phoneAccountPrivate', btn.dataset.private);
        // Nicht jede App kennt jedes Feld — ausgeblendete Felder schickt der Server ohnehin nicht weiter.
        const hasDisplay = btn.dataset.hasDisplay === 'true';
        show('phoneAccountDisplayGroup', hasDisplay);
        document.getElementById('phoneAccountDisplay').required = hasDisplay;
        show('phoneAccountBioGroup', btn.dataset.hasBio === 'true');
        show('phoneAccountVerifiedGroup', btn.dataset.hasVerified === 'true');
        show('phoneAccountPrivateGroup', btn.dataset.hasPrivate === 'true');
        openModal('phoneAccountModal');
    }

    function openPassword(btn) {
        document.getElementById('phonePasswordTitle').textContent = TEI18n.t('js.fivem.phone.password-title', btn.dataset.label, btn.dataset.username);
        setVal('phonePasswordApp', btn.dataset.app);
        setVal('phonePasswordUsername', btn.dataset.username);
        setVal('phonePasswordValue', '');
        openModal('phonePasswordModal');
    }

    document.addEventListener('click', function (event) {
        const btn = event.target.closest('[data-phone-contact],[data-phone-message],[data-phone-account],[data-phone-password]');
        if (!btn || btn.disabled) return;
        if (btn.hasAttribute('data-phone-contact')) openContact(btn);
        else if (btn.hasAttribute('data-phone-message')) openMessage(btn);
        else if (btn.hasAttribute('data-phone-account')) openAccount(btn);
        else if (btn.hasAttribute('data-phone-password')) openPassword(btn);
    });
})();
