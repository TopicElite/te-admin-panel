/* =============================================
   Deploy-Formular — Datei-Browser + Pfad-Tags
   Geteilt von deploy/create.html und deploy/edit.html (war dort 1:1 dupliziert).

   Erwartet VOR dem Include ein kleines Config-Skript im Template:
     window.DEPLOY_FORM_CONFIG = { csrfToken, csrfHeader, initialPaths }
   initialPaths: vorbelegte Pfade (edit) oder [] (create).
   ============================================= */
(function () {
    const cfg = window.DEPLOY_FORM_CONFIG || {};
    const CSRF_TOKEN = cfg.csrfToken || '';
    const CSRF_HEADER = cfg.csrfHeader || 'X-CSRF-TOKEN';

    let selectedPaths = Array.isArray(cfg.initialPaths) ? cfg.initialPaths.slice() : [];
    const pathsLocked = !!cfg.pathsLocked;
    const sourceSelect = document.getElementById('sourceServer');
    const targetSelect = document.getElementById('targetServer');
    const sourceField = document.getElementById('sourceServerField');

    const toggleBtn = document.getElementById('toggleBrowserBtn');
    const browserPanel = document.getElementById('browserPanel');
    const breadcrumbEl = document.getElementById('breadcrumb');
    const entriesEl = document.getElementById('browserEntries');
    const tagsContainer = document.getElementById('fileTagsContainer');
    const tagsEmpty = document.getElementById('fileTagsEmpty');
    const filePathsInput = document.getElementById('filePaths');
    const pathsLabel = document.getElementById('pathsLabel');
    const modeWarning = document.getElementById('modeWarning');

    const MODE_TEXT = {
        COPY: { label: TEI18n.t('js.deploy.form.mode.copy'), warning: null },
        DELETE_AND_REUPLOAD: {
            label: TEI18n.t('js.deploy.form.mode.reupload'),
            warning: TEI18n.t('js.deploy.form.mode.reupload.warning'),
        },
        DELETE_ONLY: {
            label: TEI18n.t('js.deploy.form.mode.delete-only'),
            warning: TEI18n.t('js.deploy.form.mode.delete-only.warning'),
        },
    };

    function currentMode() {
        return document.querySelector('input[name="transferMode"]:checked').value;
    }

    function applyModeUi() {
        const mode = currentMode();
        const text = MODE_TEXT[mode];
        pathsLabel.querySelector('.dform-label-note').textContent = text.label;
        if (text.warning) {
            modeWarning.textContent = text.warning;
            modeWarning.style.display = 'block';
        } else {
            modeWarning.style.display = 'none';
        }
        if (sourceField) sourceField.hidden = mode === 'DELETE_ONLY';
    }

    // Im Modus "nur löschen" zeigt der Baum das Ziel, sonst die Quelle
    function browseServer() {
        const select = currentMode() === 'DELETE_ONLY' ? targetSelect : sourceSelect;
        return select ? select.value : '';
    }

    function resetSelection() {
        selectedPaths = [];
        renderTags();
        breadcrumbEl.innerHTML = '';
        entriesEl.innerHTML = '';
        if (browserPanel.style.display !== 'none') loadBrowser('');
    }

    if (!pathsLocked) document.querySelectorAll('input[name="transferMode"]').forEach(radio => {
        radio.addEventListener('change', () => {
            applyModeUi();
            // Pfade aus dem Baum der Quelle und dem des Ziels sind nicht austauschbar
            resetSelection();
        });
    });

    if (!pathsLocked) [sourceSelect, targetSelect].forEach(select => {
        if (select) select.addEventListener('change', () => {
            if ((select === sourceSelect) === (currentMode() !== 'DELETE_ONLY')) resetSelection();
        });
    });

    if (toggleBtn) toggleBtn.addEventListener('click', () => {
        const isOpen = browserPanel.style.display !== 'none';
        browserPanel.style.display = isOpen ? 'none' : 'block';
        toggleBtn.textContent = isOpen ? TEI18n.t('js.deploy.form.browser.open') : TEI18n.t('js.deploy.form.browser.close');
        if (!isOpen && entriesEl.children.length === 0) loadBrowser('');
    });

    async function loadBrowser(path) {
        entriesEl.innerHTML = '<p class="text-hint">' + escapeHtml(TEI18n.t('js.deploy.form.loading')) + '</p>';
        renderBreadcrumb(path);
        try {
            const res = await fetch('/api/deploy/browse?server=' + encodeURIComponent(browseServer()) + '&path=' + encodeURIComponent(path), {
                headers: { [CSRF_HEADER]: CSRF_TOKEN }
            });
            if (res.status === 503) {
                entriesEl.innerHTML = '<p class="text-hint" style="color: var(--danger);">' + escapeHtml(TEI18n.t('js.deploy.form.no-access')) + '</p>';
                return;
            }
            if (res.status === 400) {
                // No server chosen: the server names the reason
                const body = await res.json().catch(() => ({}));
                entriesEl.innerHTML = '<p class="text-hint" style="color: var(--danger);">' + escapeHtml(body.error || TEI18n.t('js.deploy.form.load-failed', res.status)) + '</p>';
                return;
            }
            if (!res.ok) {
                entriesEl.innerHTML = '<p class="text-hint" style="color: var(--danger);">' + escapeHtml(TEI18n.t('js.deploy.form.load-failed', res.status)) + '</p>';
                return;
            }
            const data = await res.json();
            renderEntries(data.entries);
        } catch (e) {
            entriesEl.innerHTML = '<p class="text-hint" style="color: var(--danger);">' + escapeHtml(TEI18n.t('js.deploy.form.connection-failed')) + '</p>';
        }
    }

    function renderBreadcrumb(path) {
        breadcrumbEl.textContent = '';
        // Ordnernamen kommen vom Dateisystem — nur als Text einsetzen, nie als HTML
        const addCrumb = (label, crumbPath) => {
            const el = document.createElement('span');
            el.className = 'crumb';
            el.dataset.path = crumbPath;
            el.textContent = label;
            el.addEventListener('click', () => loadBrowser(crumbPath));
            breadcrumbEl.appendChild(el);
        };
        addCrumb('resources', '');
        let acc = '';
        path.split('/').filter(p => p.length > 0).forEach(part => {
            acc = acc ? acc + '/' + part : part;
            breadcrumbEl.appendChild(document.createTextNode(' / '));
            addCrumb(part, acc);
        });
    }

    function renderEntries(entries) {
        if (!entries || entries.length === 0) {
            entriesEl.innerHTML = '<p class="text-hint">' + escapeHtml(TEI18n.t('js.deploy.form.empty')) + '</p>';
            return;
        }
        entriesEl.innerHTML = '';
        entries.forEach(entry => {
            const row = document.createElement('div');
            row.className = 'dform-entry';

            const icon = entry.directory ? '📁' : '📄';
            const label = document.createElement('span');
            label.textContent = icon + ' ' + entry.name;
            label.className = 'dform-entry-name' + (entry.directory ? ' is-dir' : '');
            if (entry.directory) {
                label.addEventListener('click', () => loadBrowser(entry.path));
            }

            const addBtn = document.createElement('button');
            addBtn.type = 'button';
            addBtn.className = 'btn btn-sm';
            addBtn.textContent = '+';
            addBtn.title = TEI18n.t('js.deploy.form.add-path');
            addBtn.addEventListener('click', () => addPath(entry.path));

            row.appendChild(label);
            row.appendChild(addBtn);
            entriesEl.appendChild(row);
        });
    }

    function addPath(path) {
        if (selectedPaths.includes(path)) return;
        selectedPaths.push(path);
        renderTags();
    }

    function removePath(path) {
        selectedPaths = selectedPaths.filter(p => p !== path);
        renderTags();
    }

    function renderTags() {
        tagsContainer.innerHTML = '';
        if (selectedPaths.length === 0) {
            tagsContainer.appendChild(tagsEmpty);
        } else {
            selectedPaths.forEach(path => {
                const tag = document.createElement('span');
                tag.className = 'dform-chip dform-chip--mono';
                tag.textContent = path;
                if (pathsLocked) {
                    tag.style.paddingRight = '10px';
                } else {
                    const removeBtn = document.createElement('button');
                    removeBtn.type = 'button';
                    removeBtn.className = 'dform-chip-remove';
                    removeBtn.textContent = '×';
                    removeBtn.setAttribute('aria-label', TEI18n.t('js.deploy.form.remove-path', path));
                    removeBtn.addEventListener('click', () => removePath(path));
                    tag.appendChild(removeBtn);
                }
                tagsContainer.appendChild(tag);
            });
        }
        filePathsInput.value = selectedPaths.join('\n');
        filePathsInput.dispatchEvent(new Event('change'));
    }

    // Der Fehler gehoert an das Feld, das ihn ausloest. filePaths ist ein type="hidden"
    // und damit von der Constraint-Validierung ausgenommen — reportValidity() wuerde dort
    // nichts anzeigen. Der Hinweis steht deshalb sichtbar unter der Pfadliste.
    const pathsError = document.createElement('div');
    pathsError.className = 'field-error';
    pathsError.hidden = true;
    pathsError.textContent = TEI18n.t('js.deploy.form.paths-missing');
    filePathsInput.insertAdjacentElement('afterend', pathsError);

    document.querySelector('form').addEventListener('submit', (e) => {
        if (!pathsLocked && sourceSelect && targetSelect && currentMode() !== 'DELETE_ONLY' && sourceSelect.value === targetSelect.value) {
            e.preventDefault();
            teToast(TEI18n.t('js.deploy.form.same-server'), { level: 'error' });
            return;
        }
        if (selectedPaths.length > 0) {
            pathsError.hidden = true;
            return;
        }
        e.preventDefault();
        pathsError.hidden = false;
        document.getElementById('toggleBrowserBtn')?.focus();
        teToast(TEI18n.t('js.deploy.form.paths-missing'), { level: 'error' });
    });

    applyModeUi();
    renderTags();
})();
