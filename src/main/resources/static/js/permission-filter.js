/*
 * Rechte-Ansicht: Suche, Filter, Bereichsleiste, einklappbare Bloecke, Aenderungszaehler.
 *
 * Arbeitet auf dem Markup der Rechte-Seiten — ein Container mit data-perm-root, darin je Seite
 * des Panels eine .permission-section (h3 + .permission-body). Im Body liegen Untergruppen
 * (.permission-group mit h4 + .permission-grid) oder direkt ein .permission-grid. An den
 * Feldnamen und am Speichern aendert sich nichts; ohne dieses Skript bleibt eine lesbare Liste.
 *
 * Der Zaehler im Fuss zaehlt auch die uebrigen Felder des Formulars (Name, Farbe der Tool-Gruppe),
 * die derselbe Knopf speichert.
 *
 * Eingebunden in admin/tool-groups.html und webuser/view.html. Der Speichern-Knopf im Fuss ist
 * der Absende-Knopf des umgebenden Formulars; er erscheint nur, wenn mindestens ein Feld
 * bearbeitbar ist. Beschriftung ueber data-perm-save-label am Container.
 * Stile: users.css, Abschnitt "Rechte-Ansicht".
 */
(function () {
    'use strict';

    function el(tag, cls, text) {
        var node = document.createElement(tag);
        if (cls) node.className = cls;
        if (text != null) node.textContent = text;
        return node;
    }

    // Value of a form field as the counter compares it: checkboxes by state, everything else by text.
    function fieldValue(field) {
        return field.type === 'checkbox' || field.type === 'radio' ? field.checked : field.value;
    }

    /**
     * Fields of the surrounding form outside the rights (name, colour of a tool group): saved with the same
     * button, so a change there counts in the footer too. Hidden, read-only and disabled fields cannot change.
     */
    function extraFields(form, root) {
        if (!form) return [];
        return Array.prototype.filter.call(form.elements, function (field) {
            return field.name && !root.contains(field) && !field.disabled && !field.readOnly
                && !/^(hidden|submit|button|reset)$/.test(field.type);
        }).map(function (field) { return { input: field, initial: fieldValue(field) }; });
    }

    function changedExtras(extras) {
        return extras.filter(function (extra) { return fieldValue(extra.input) !== extra.initial; }).length;
    }

    // For the tests: the counting works without the page.
    // Counter above the rights. Owners and admins hold every right whatever the boxes say (data-perm-all), so they
    // get "all N" instead of "0 of N".
    function totalText(all, on, total) {
        if (all === 'owner') return TEI18n.t('js.team.perm.total-owner', total);
        if (all === 'admin') return TEI18n.t('js.team.perm.total-admin', total);
        return TEI18n.t('js.team.perm.total', on, total);
    }

    window.TEPermissionFilter = { fieldValue: fieldValue, extraFields: extraFields, changedExtras: changedExtras, totalText: totalText };

    function enhance(root, index) {
        var sections = Array.prototype.slice.call(root.querySelectorAll('.permission-section'));
        if (!sections.length) return;

        var state = { query: '', mode: 'all' };
        var form = root.closest('form');
        var extras = extraFields(form, root);
        var model = sections.map(function (section, i) {
            var heading = section.querySelector('h3');
            var title = heading.textContent.trim();
            var items = Array.prototype.slice.call(section.querySelectorAll('.permission-item')).map(function (item) {
                var input = item.querySelector('input[type="checkbox"]');
                var label = item.querySelector('.permission-label');
                var group = item.closest('.permission-group');
                var groupTitle = group ? group.querySelector('.permission-group__title') : null;
                return {
                    node: item,
                    input: input,
                    initial: input.checked,
                    // Gesucht wird im sichtbaren Text, im Blocknamen und im technischen Feldnamen.
                    group: group,
                    haystack: ((label ? label.textContent : '') + ' ' + title + ' ' +
                        (groupTitle ? groupTitle.textContent : '') + ' ' + (input.name || '')).toLowerCase()
                };
            });
            section.id = section.id || 'perm-' + index + '-' + i;
            return {
                node: section, heading: heading, title: title, items: items,
                body: section.querySelector('.permission-body') || section.querySelector('.permission-grid'),
                groups: Array.prototype.slice.call(section.querySelectorAll('.permission-group'))
            };
        });

        // ── Werkzeugleiste ──────────────────────────────────────────────────
        var bar = el('div', 'perm-bar');
        var searchId = 'perm-search-' + index;
        var searchLabel = el('label', 'sr-only', TEI18n.t('js.team.perm.search'));
        searchLabel.htmlFor = searchId;
        var search = el('input', 'search-input');
        search.type = 'search';
        search.id = searchId;
        search.placeholder = TEI18n.t('js.team.perm.search-placeholder');
        search.autocomplete = 'off';

        var pills = el('div', 'perm-bar__pills');
        pills.setAttribute('role', 'group');
        pills.setAttribute('aria-label', TEI18n.t('js.team.perm.filter'));
        var modes = [['all', TEI18n.t('js.team.perm.mode.all')], ['on', TEI18n.t('js.team.perm.mode.on')], ['changed', TEI18n.t('js.team.perm.mode.changed')]];
        var pillButtons = modes.map(function (mode) {
            var button = el('button', 'filter-btn', mode[1]);
            button.type = 'button';
            button.dataset.mode = mode[0];
            pills.appendChild(button);
            return button;
        });

        var foldAll = el('button', 'btn btn-sm', TEI18n.t('js.team.perm.collapse-all'));
        foldAll.type = 'button';
        var sum = el('span', 'perm-bar__sum');
        sum.setAttribute('aria-live', 'polite');
        bar.appendChild(searchLabel);
        bar.appendChild(search);
        bar.appendChild(pills);
        bar.appendChild(foldAll);
        bar.appendChild(sum);

        // ── Bereichsleiste + Blockkoepfe ────────────────────────────────────
        var nav = el('nav', 'perm-nav');
        nav.setAttribute('aria-label', TEI18n.t('js.team.perm.sections'));
        var main = el('div', 'perm-main');
        var empty = el('p', 'perm-empty is-off', TEI18n.t('js.team.perm.no-match'));

        model.forEach(function (entry) {
            var gridId = entry.node.id + '-body';
            entry.body.id = gridId;
            entry.body.classList.add('perm-body');

            var toggle = el('button', 'perm-head__toggle');
            toggle.type = 'button';
            toggle.setAttribute('aria-controls', gridId);
            toggle.appendChild(el('span', 'perm-head__chev'));
            toggle.appendChild(el('span', null, entry.title));
            entry.count = el('span', 'perm-count');
            toggle.appendChild(entry.count);

            var tools = el('span', 'perm-head__tools');
            var allOn = el('button', null, TEI18n.t('js.team.perm.all-on'));
            var allOff = el('button', null, TEI18n.t('js.team.perm.all-off'));
            allOn.type = allOff.type = 'button';
            tools.appendChild(allOn);
            tools.appendChild(allOff);

            entry.heading.textContent = '';
            entry.heading.appendChild(toggle);
            entry.heading.appendChild(tools);
            entry.toggle = toggle;

            entry.link = el('button', 'perm-nav__link');
            entry.link.type = 'button';
            entry.link.appendChild(el('span', null, entry.title));
            entry.navCount = el('span', 'perm-count');
            entry.link.appendChild(entry.navCount);
            nav.appendChild(entry.link);

            toggle.addEventListener('click', function () { setCollapsed(entry, !entry.collapsed); });
            entry.link.addEventListener('click', function () {
                setCollapsed(entry, false);
                entry.node.scrollIntoView({ block: 'start', behavior: reducedMotion() ? 'auto' : 'smooth' });
                toggle.focus({ preventScroll: true });
            });
            function setAll(value) {
                entry.items.forEach(function (item) {
                    // Gesperrte Felder (kein Bearbeitungsrecht, Recht kommt aus der Gruppe) bleiben unberuehrt.
                    if (!item.input.disabled && !item.node.classList.contains('is-off')) item.input.checked = value;
                });
                refresh();
            }
            allOn.addEventListener('click', function () { setAll(true); });
            allOff.addEventListener('click', function () { setAll(false); });

            main.appendChild(entry.node);
        });
        main.appendChild(empty);

        // ── Fuss ────────────────────────────────────────────────────────────
        var foot = el('div', 'perm-foot');
        var footCount = el('span', 'perm-foot__count');
        footCount.setAttribute('role', 'status');
        var reset = el('button', 'btn', TEI18n.t('js.team.perm.discard'));
        reset.type = 'button';
        var save = el('button', 'btn btn-primary', root.dataset.permSaveLabel || TEI18n.t('js.team.perm.save'));
        save.type = 'submit';
        foot.appendChild(footCount);
        foot.appendChild(reset);
        // Nur wo das Formular beschreibbar ist, gibt es etwas zu speichern.
        var writable = model.some(function (entry) { return entry.items.some(function (item) { return !item.input.disabled; }); });
        if (writable) foot.appendChild(save); else reset.classList.add('is-off');

        root.appendChild(bar);
        root.appendChild(nav);
        root.appendChild(main);
        root.appendChild(foot);
        root.classList.add('perm-root', 'is-ready');

        // ── Verhalten ───────────────────────────────────────────────────────
        function reducedMotion() {
            return window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
        }

        function setCollapsed(entry, collapsed) {
            entry.collapsed = collapsed;
            applyCollapsed(entry);
            syncFoldAll();
        }

        // Solange gesucht oder gefiltert wird, sind Treffer immer offen — der gemerkte Zustand
        // gilt wieder, sobald die Suche leer ist.
        function applyCollapsed(entry) {
            var filtering = state.query !== '' || state.mode !== 'all';
            var shut = entry.collapsed && !filtering;
            entry.node.classList.toggle('is-collapsed', shut);
            entry.toggle.setAttribute('aria-expanded', String(!shut));
        }

        function syncFoldAll() {
            var anyOpen = model.some(function (entry) { return !entry.collapsed; });
            foldAll.textContent = anyOpen ? TEI18n.t('js.team.perm.collapse-all') : TEI18n.t('js.team.perm.expand-all');
        }

        function refresh() {
            var words = state.query.split(/\s+/).filter(Boolean);
            var totalOn = 0, total = 0, changed = 0, visibleSections = 0;

            model.forEach(function (entry) {
                var on = 0, visible = 0;
                entry.items.forEach(function (item) {
                    var isOn = item.input.checked;
                    var isChanged = isOn !== item.initial;
                    if (isOn) on++;
                    if (isChanged) changed++;
                    item.node.classList.toggle('is-changed', isChanged);

                    var match = words.every(function (word) { return item.haystack.indexOf(word) !== -1; });
                    if (state.mode === 'on') match = match && isOn;
                    if (state.mode === 'changed') match = match && isChanged;
                    item.node.classList.toggle('is-off', !match);
                    if (match) visible++;
                });
                // Eine Untergruppe ohne Treffer verschwindet samt ihrer Zwischenueberschrift.
                entry.groups.forEach(function (group) {
                    group.classList.toggle('is-off', !group.querySelector('.permission-item:not(.is-off)'));
                });
                total += entry.items.length;
                totalOn += on;

                var text = on + '/' + entry.items.length;
                entry.count.textContent = text;
                entry.navCount.textContent = text;
                entry.count.classList.toggle('has-on', on > 0);
                entry.navCount.classList.toggle('has-on', on > 0);
                entry.link.classList.toggle('is-empty', on === 0);
                var label = TEI18n.t('js.team.perm.section-count', entry.title, on, entry.items.length);
                entry.toggle.setAttribute('aria-label', label);

                entry.node.classList.toggle('is-off', visible === 0);
                entry.link.classList.toggle('is-off', visible === 0);
                if (visible > 0) visibleSections++;
                applyCollapsed(entry);
            });

            changed += changedExtras(extras);
            empty.classList.toggle('is-off', visibleSections > 0);
            sum.textContent = totalText(root.dataset.permAll, totalOn, total);
            footCount.textContent = changed === 0 ? TEI18n.t('js.team.perm.no-changes')
                : changed === 1 ? TEI18n.t('js.team.perm.one-change') : TEI18n.t('js.team.perm.changes', changed);
            footCount.classList.toggle('has-changes', changed > 0);
            reset.disabled = changed === 0;
            pillButtons.forEach(function (button) {
                var active = button.dataset.mode === state.mode;
                button.classList.toggle('active', active);
                button.setAttribute('aria-pressed', String(active));
            });
        }

        search.addEventListener('input', function () {
            state.query = search.value.trim().toLowerCase();
            refresh();
        });
        pills.addEventListener('click', function (event) {
            var button = event.target.closest('button[data-mode]');
            if (!button) return;
            state.mode = button.dataset.mode;
            refresh();
        });
        foldAll.addEventListener('click', function () {
            var anyOpen = model.some(function (entry) { return !entry.collapsed; });
            model.forEach(function (entry) { entry.collapsed = anyOpen; });
            syncFoldAll();
            refresh();
        });
        reset.addEventListener('click', function () {
            model.forEach(function (entry) {
                entry.items.forEach(function (item) { item.input.checked = item.initial; });
            });
            extras.forEach(function (extra) {
                if (extra.input.type === 'checkbox' || extra.input.type === 'radio') extra.input.checked = extra.initial;
                else extra.input.value = extra.initial;
            });
            refresh();
        });
        root.addEventListener('change', function (event) {
            if (event.target.matches('.permission-item input[type="checkbox"]')) refresh();
        });
        extras.forEach(function (extra) {
            extra.input.addEventListener('input', refresh);
            extra.input.addEventListener('change', refresh);
        });
        // "/" springt in die Suche, Escape leert sie — wie in der Kommando-Palette.
        document.addEventListener('keydown', function (event) {
            var typing = /^(INPUT|TEXTAREA|SELECT)$/.test(document.activeElement.tagName);
            if (event.key === '/' && !typing && root.offsetParent !== null) {
                event.preventDefault();
                search.focus();
            } else if (event.key === 'Escape' && document.activeElement === search && search.value) {
                search.value = '';
                state.query = '';
                refresh();
            }
        });

        // Welcher Block steht gerade oben? Markiert den Punkt in der Bereichsleiste.
        if ('IntersectionObserver' in window) {
            var observer = new IntersectionObserver(function (entries) {
                entries.forEach(function (observed) {
                    if (!observed.isIntersecting) return;
                    model.forEach(function (entry) {
                        entry.link.classList.toggle('is-current', entry.node === observed.target);
                    });
                });
            }, { rootMargin: '-15% 0px -70% 0px' });
            model.forEach(function (entry) { observer.observe(entry.node); });
        }

        // Die Leisten kleben unter- bzw. uebereinander: ihre Hoehe als Variable bereitstellen.
        function measure() {
            root.style.setProperty('--perm-bar-h', bar.offsetHeight + 'px');
            root.style.setProperty('--perm-foot-h', foot.offsetHeight + 'px');
        }
        window.addEventListener('resize', measure);
        // Beim WebUser liegt die Ansicht in einem Reiter, der beim Laden noch ausgeblendet ist —
        // dann misst measure() null. Der ResizeObserver meldet sich, sobald der Reiter sichtbar wird.
        if ('ResizeObserver' in window) {
            var sizeObserver = new ResizeObserver(measure);
            sizeObserver.observe(bar);
            sizeObserver.observe(foot);
        }

        // Start: Bloecke ohne gesetztes Recht sind zu — so passt die Uebersicht auf einen Bildschirm.
        // Ist gar nichts gesetzt (neue Gruppe), bleibt alles offen.
        var anySet = model.some(function (entry) { return entry.items.some(function (item) { return item.input.checked; }); });
        model.forEach(function (entry) {
            entry.collapsed = anySet && !entry.items.some(function (item) { return item.input.checked; });
        });
        syncFoldAll();
        refresh();
        measure();
    }

    Array.prototype.forEach.call(document.querySelectorAll('[data-perm-root]'), enhance);
})();
