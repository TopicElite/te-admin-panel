/* =============================================
   TE Admin Panel - Kommando-Palette (Ctrl/Cmd + K)
   Geladen auf allen Seiten via layout.html scripts-Fragment.
   Voraussetzung: keine. Baut ihr eigenes <dialog> beim Start.
   ============================================= */

const TECommandPalette = {
    MIN_QUERY_LENGTH: 2,
    DEBOUNCE_MS: 250,
    SEARCH_URL: '/api/search',
    MAX_PAGE_HITS: 8,
    OPTION_ID_PREFIX: 'te-palette-opt-',
    /** Treffer-Arten, deren Bezeichnung eine Zahl ist (`.te-num` aus `te-base.css`). */
    NUMERIC_KINDS: ['plate', 'phone'],

    dialog: null,
    input: null,
    list: null,
    status: null,
    /** Seitensprünge, einmal beim Start aus der Sidebar gelesen. */
    pages: [],
    /** Flache Liste der aktuell sichtbaren Treffer — Index = Tastaturposition. */
    entries: [],
    activeIndex: -1,
    /** Eingabe, zu der die Liste zuletzt gezeichnet wurde — entscheidet, ob die Auswahl bleibt. */
    renderedQuery: null,
    debounceTimer: null,
    searchAbort: null,

    init: function() {
        // Ohne Sidebar gibt es weder Seitensprünge noch eine angemeldete Sitzung (Login-Seite).
        if (!document.getElementById('sidebarNav')) return;

        this.pages = this.collectPages();
        this.buildDialog();
        this.bindGlobalShortcut();
        this.bindDialogEvents();
    },

    // ─── Seitensprünge ────────────────────────────────────────────────────────

    /**
     * Liest die Navigationsziele aus der gerenderten Sidebar.
     * Die Sidebar zeigt nur, wofür der Nutzer Rechte hat — damit kann die Palette gar nichts
     * anbieten, was er nicht darf. Eine zweite, gepflegte Seitenliste gibt es bewusst nicht.
     */
    collectPages: function() {
        const nav = document.getElementById('sidebarNav');
        const seen = new Set();

        return Array.from(nav.querySelectorAll('a[href]'))
            // Das Logo zeigt auf dieselbe Seite wie der Dashboard-Punkt und trägt keinen Namen.
            .filter(link => !link.closest('.sidebar-brand'))
            .map(link => ({ label: this.pageLabel(link), url: link.getAttribute('href') }))
            .filter(page => page.label && page.url && !page.url.startsWith('#'))
            .filter(page => {
                if (seen.has(page.url)) return false;
                seen.add(page.url);
                return true;
            });
    },

    /** Untermenüpunkte tragen ihren Oberpunkt mit, sonst steht „Fahrzeuge" ohne Kontext da. */
    pageLabel: function(link) {
        const own = (link.querySelector('.nav-label') || link).textContent.trim();
        if (!link.classList.contains('nav-dropdown-item')) return own;

        const parent = link.closest('.nav-dropdown')?.querySelector('.nav-dropdown-toggle .nav-label');
        return parent ? parent.textContent.trim() + ' · ' + own : own;
    },

    matchingPages: function(query) {
        if (!query) return this.pages.slice(0, this.MAX_PAGE_HITS);

        const needle = query.toLowerCase();
        return this.pages
            .map(page => ({ page: page, position: this.pagePosition(page, needle) }))
            .filter(hit => hit.position >= 0)
            // Treffer am Wortanfang zuerst — „Team" soll vor „Support-Team" stehen.
            .sort((a, b) => a.position - b.position)
            .slice(0, this.MAX_PAGE_HITS)
            .map(hit => ({ kind: 'page', label: hit.page.label, hint: hit.page.url, url: hit.page.url }));
    },

    /** Je kleiner, desto besser. -1 = kein Treffer. */
    pagePosition: function(page, needle) {
        const inLabel = page.label.toLowerCase().indexOf(needle);
        if (inLabel >= 0) return inLabel;

        // Der Pfad zählt auch, aber immer schlechter als jeder Namenstreffer: wer „/fivem" tippt,
        // meint den Bereich, wer „Fahrzeuge" tippt, meint die Seite.
        const inUrl = page.url.toLowerCase().indexOf(needle);
        return inUrl >= 0 ? 1000 + inUrl : -1;
    },

    // ─── Aufbau ───────────────────────────────────────────────────────────────

    /**
     * Natives <dialog> mit showModal(): Fokusfalle, Escape, Inertisierung des Hintergrunds und die
     * Fokusrückgabe an den auslösenden Knopf kommen damit vom Browser statt aus eigenem Code.
     */
    buildDialog: function() {
        this.dialog = document.createElement('dialog');
        this.dialog.className = 'te-palette';
        this.dialog.setAttribute('aria-label', TEI18n.t('js.palette.label'));

        this.input = document.createElement('input');
        this.input.className = 'te-palette__input';
        this.input.type = 'text';
        this.input.autocomplete = 'off';
        this.input.spellcheck = false;
        this.input.setAttribute('autofocus', '');
        this.input.placeholder = TEI18n.t('js.palette.placeholder');
        this.input.setAttribute('role', 'combobox');
        this.input.setAttribute('aria-expanded', 'true');
        this.input.setAttribute('aria-autocomplete', 'list');
        this.input.setAttribute('aria-controls', 'te-palette-list');

        this.list = document.createElement('ul');
        this.list.className = 'te-palette__list';
        this.list.id = 'te-palette-list';
        this.list.setAttribute('role', 'listbox');
        this.list.setAttribute('aria-label', TEI18n.t('js.palette.results'));

        // Nur für Vorleseprogramme: die Trefferzahl steht ohnehin sichtbar in der Liste.
        this.status = document.createElement('div');
        this.status.className = 'sr-only';
        this.status.setAttribute('role', 'status');
        this.status.setAttribute('aria-live', 'polite');

        const header = document.createElement('div');
        header.className = 'te-palette__header';
        header.appendChild(this.input);

        const footer = document.createElement('div');
        footer.className = 'te-palette__footer';
        footer.textContent = TEI18n.t('js.palette.keys');

        // Eigene Hülle für die sichtbare Karte: das <dialog> füllt den Viewport, damit ein Klick
        // daneben eindeutig „daneben" ist und nicht auf dessen Innenabstand landet.
        const panel = document.createElement('div');
        panel.className = 'te-palette__panel';
        panel.append(header, this.list, this.status, footer);

        this.dialog.appendChild(panel);
        document.body.appendChild(this.dialog);
    },

    bindGlobalShortcut: function() {
        document.addEventListener('keydown', event => {
            if (!this.isShortcut(event)) return;
            event.preventDefault();
            this.dialog.open ? this.close() : this.open();
        });
    },

    isShortcut: function(event) {
        if (!event.ctrlKey && !event.metaKey) return false;
        if (event.altKey) return false;
        return (event.key || '').toLowerCase() === 'k';
    },

    bindDialogEvents: function() {
        this.input.addEventListener('input', () => this.onQueryChanged());
        this.input.addEventListener('keydown', event => this.onInputKey(event));

        this.list.addEventListener('click', event => {
            const option = event.target.closest('[role="option"]');
            if (option) this.go(Number(option.dataset.index));
        });

        // Mausbewegung hebt hervor — nicht mouseover: das feuert auch, wenn nur die Liste unter
        // einem ruhenden Zeiger weggescrollt wird, und reißt die Tastaturauswahl dann fort.
        this.list.addEventListener('mousemove', event => {
            const option = event.target.closest('[role="option"]');
            if (option) this.setActive(Number(option.dataset.index));
        });

        // Escape und Backdrop-Klick laufen beide über close — hier wird nur aufgeräumt.
        this.dialog.addEventListener('close', () => this.cancelPendingSearch());
        this.dialog.addEventListener('click', event => {
            if (event.target === this.dialog) this.close();
        });
    },

    // ─── Öffnen / Schließen ───────────────────────────────────────────────────

    open: function() {
        this.input.value = '';
        this.renderedQuery = null;
        this.render([{ label: TEI18n.t('js.palette.pages'), items: this.matchingPages('') }]);
        this.dialog.showModal();
        this.input.focus();
    },

    close: function() {
        this.dialog.close();
    },

    cancelPendingSearch: function() {
        clearTimeout(this.debounceTimer);
        this.searchAbort?.abort();
        this.searchAbort = null;
    },

    // ─── Suche ────────────────────────────────────────────────────────────────

    onQueryChanged: function() {
        const query = this.input.value.trim();

        // Seiten filtern sofort — sie liegen im Speicher, alles andere wäre künstlich träge.
        this.render([{ label: TEI18n.t('js.palette.pages'), items: this.matchingPages(query) }]);

        this.cancelPendingSearch();
        if (query.length < this.MIN_QUERY_LENGTH) return;
        this.debounceTimer = setTimeout(() => this.runSearch(query), this.DEBOUNCE_MS);
    },

    runSearch: function(query) {
        const abort = new AbortController();
        this.searchAbort = abort;

        fetch(this.SEARCH_URL + '?q=' + encodeURIComponent(query), {
            headers: { 'Accept': 'application/json' },
            credentials: 'same-origin',
            signal: abort.signal,
        })
            .then(response => response.ok ? response.json() : Promise.reject(response.status))
            .then(data => {
                // Der Nutzer hat weitergetippt: die Antwort gehört zu einer alten Anfrage.
                if (this.searchAbort !== abort) return;
                this.render([{ label: TEI18n.t('js.palette.pages'), items: this.matchingPages(query) }].concat(data.groups || []));
            })
            .catch(() => { /* Abbruch und Serverfehler bleiben ohne Treffer — nicht ohne Palette. */ });
    },

    // ─── Darstellung ──────────────────────────────────────────────────────────

    render: function(groups) {
        // Die Suchantwort trifft 250 ms nach dem Tippen ein und zeichnet dieselbe Eingabe erneut.
        // Wer in der Zwischenzeit heruntergepfeilt hat, soll dort bleiben — gemerkt wird das Ziel,
        // nicht die Position: die verschiebt sich, sobald Gruppen dazukommen. Bei *geänderter*
        // Eingabe beginnt die Auswahl dagegen wieder oben.
        const query = this.input.value.trim();
        const previousUrl = query === this.renderedQuery ? this.entries[this.activeIndex]?.url : null;
        this.renderedQuery = query;

        this.list.textContent = '';
        this.entries = [];

        groups
            .filter(group => group.items && group.items.length)
            .forEach(group => {
                this.list.appendChild(this.groupHeading(group.label));
                group.items.forEach(item => this.list.appendChild(this.option(item)));
            });

        if (!this.entries.length) {
            this.list.appendChild(this.emptyRow());
            this.status.textContent = TEI18n.t('js.palette.no-results');
            this.setActive(-1);
            return;
        }

        this.status.textContent = TEI18n.t('js.palette.count', this.entries.length);
        const restored = this.entries.findIndex(entry => entry.url === previousUrl);
        this.setActive(restored >= 0 ? restored : 0);
    },

    groupHeading: function(label) {
        const heading = document.createElement('li');
        heading.className = 'te-palette__group';
        heading.setAttribute('role', 'presentation');
        heading.textContent = label;
        return heading;
    },

    option: function(item) {
        const index = this.entries.length;
        this.entries.push(item);

        const option = document.createElement('li');
        option.className = 'te-palette__option';
        option.id = this.OPTION_ID_PREFIX + index;
        option.dataset.index = String(index);
        option.dataset.kind = item.kind;
        option.setAttribute('role', 'option');
        option.setAttribute('aria-selected', 'false');

        const label = document.createElement('span');
        // Kennzeichen und Telefonnummern gehören laut te-base.css in die Ziffernschrift.
        label.className = this.NUMERIC_KINDS.includes(item.kind) ? 'te-palette__label te-num' : 'te-palette__label';
        // textContent, nicht innerHTML: Charakternamen und Kennzeichen sind freier Spielertext.
        label.textContent = item.label;
        option.appendChild(label);

        if (item.hint) {
            const hint = document.createElement('span');
            hint.className = 'te-palette__hint';
            hint.textContent = item.hint;
            option.appendChild(hint);
        }
        return option;
    },

    emptyRow: function() {
        const row = document.createElement('li');
        row.className = 'te-palette__empty';
        row.setAttribute('role', 'presentation');
        row.textContent = TEI18n.t('js.palette.no-results');
        return row;
    },

    // ─── Tastatur ─────────────────────────────────────────────────────────────

    onInputKey: function(event) {
        // hasOwnProperty, nicht direkter Zugriff: `event.key` ist Nutzereingabe und träfe sonst
        // auch Object.prototype (`constructor`, `toString`).
        if (!Object.prototype.hasOwnProperty.call(this.KEY_HANDLERS, event.key)) return;
        event.preventDefault();
        this.KEY_HANDLERS[event.key].call(this);
    },

    KEY_HANDLERS: {
        ArrowDown: function() { this.move(1); },
        ArrowUp:   function() { this.move(-1); },
        Home:      function() { this.setActive(0); },
        End:       function() { this.setActive(this.entries.length - 1); },
        Enter:     function() { this.go(this.activeIndex); },
    },

    /** Läuft rundherum — am Listenende weiterzudrücken soll nicht ins Leere greifen. */
    move: function(step) {
        if (!this.entries.length) return;
        const next = (this.activeIndex + step + this.entries.length) % this.entries.length;
        this.setActive(next);
    },

    setActive: function(index) {
        this.list.querySelector('.te-palette__option.is-active')?.classList.remove('is-active');
        this.list.querySelector('[aria-selected="true"]')?.setAttribute('aria-selected', 'false');
        // Ohne Treffer gibt es keine Auswahl — sonst zeigte `Home` auf eine leere Liste.
        this.activeIndex = this.entries.length ? index : -1;

        if (this.activeIndex < 0) {
            this.input.removeAttribute('aria-activedescendant');
            return;
        }

        const option = document.getElementById(this.OPTION_ID_PREFIX + this.activeIndex);
        if (!option) return;
        option.classList.add('is-active');
        option.setAttribute('aria-selected', 'true');
        // aria-activedescendant statt echtem Fokus: der Fokus bleibt im Eingabefeld, die Vorlesung
        // sagt die Auswahl trotzdem an.
        this.input.setAttribute('aria-activedescendant', option.id);
        option.scrollIntoView({ block: 'nearest' });
    },

    go: function(index) {
        const entry = this.entries[index];
        if (!entry) return;
        this.close();
        window.location.href = entry.url;
    },
};

document.addEventListener('DOMContentLoaded', function() {
    TECommandPalette.init();

    // Sichtbarer Einstieg in der Sidebar. Delegiert statt inline, damit hier
    // nicht wieder ein onclick entsteht, nachdem 418 davon abgeloest wurden.
    document.addEventListener('click', function(event) {
        if (event.target.closest('[data-open-palette]')) TECommandPalette.open();
    });

    // Auf Apple-Geraeten heisst die Taste Cmd, nicht Strg. Der Handler oben
    // akzeptiert ohnehin beide (ctrlKey || metaKey) — nur die Beschriftung
    // muss stimmen, sonst sucht jemand auf dem Mac vergeblich nach Strg.
    if (/Mac|iPhone|iPad/.test(navigator.platform || navigator.userAgent)) {
        document.querySelectorAll('[data-key-mod]').forEach(function(el) {
            el.textContent = '\u2318';
        });
    }
});
