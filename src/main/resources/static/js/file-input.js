/* =============================================
   Datei-Auswahl (fragments/file-input.html :: picker)

   Das echte <input type="file"> ist nur visuell versteckt; der Knopf ist sein
   <label>. Diese Datei zeigt den gewählten Dateinamen neben dem Knopf und nimmt
   Dateien per Drag-and-Drop auf dem ganzen Feld an. Nur delegierte Listener am
   document — kein Inline-Handler (CSP, docs/security.md).
   ============================================= */
(function () {
    function showName(input) {
        const box = input.closest('.te-file');
        const label = box ? box.querySelector('.te-file__name') : null;
        if (!label) return;
        const files = input.files ? Array.from(input.files) : [];
        label.textContent = files.length ? files.map(function (f) { return f.name; }).join(', ') : label.dataset.empty;
        box.classList.toggle('has-file', files.length > 0);
    }

    document.addEventListener('change', function (event) {
        if (event.target.matches && event.target.matches('.te-file__input')) showName(event.target);
    });

    // Formular zurückgesetzt: Anzeige mitziehen.
    document.addEventListener('reset', function (event) {
        setTimeout(function () {
            event.target.querySelectorAll('.te-file__input').forEach(showName);
        });
    });

    function dropZone(event) {
        return event.target.closest ? event.target.closest('[data-file-drop]') : null;
    }

    ['dragenter', 'dragover'].forEach(function (type) {
        document.addEventListener(type, function (event) {
            const zone = dropZone(event);
            if (!zone || !event.dataTransfer || Array.from(event.dataTransfer.types).indexOf('Files') < 0) return;
            event.preventDefault();
            event.dataTransfer.dropEffect = 'copy';
            zone.classList.add('is-dragover');
        });
    });

    document.addEventListener('dragleave', function (event) {
        const zone = dropZone(event);
        if (zone && !zone.contains(event.relatedTarget)) zone.classList.remove('is-dragover');
    });

    document.addEventListener('drop', function (event) {
        const zone = dropZone(event);
        if (!zone) return;
        event.preventDefault();
        zone.classList.remove('is-dragover');
        const input = zone.querySelector('.te-file__input');
        if (!input || !event.dataTransfer || !event.dataTransfer.files.length) return;
        const transfer = new DataTransfer();
        Array.from(event.dataTransfer.files).slice(0, input.multiple ? undefined : 1)
            .forEach(function (file) { transfer.items.add(file); });
        input.files = transfer.files;
        input.dispatchEvent(new Event('change', { bubbles: true }));
    });

    // Vorschau (fragments/file-input.html :: thumb): Bild fehlt → nur der Platzhalter bleibt.
    // typeof statt window.TEActions: actions.js legt TEActions mit `const` an, das hängt nicht an window.
    if (typeof TEActions !== 'undefined') {
        TEActions.register({
            teThumbMissing: function (img) { img.hidden = true; }
        });
    }
})();
