/* =============================================
   TE Admin Panel - Command palette (Ctrl/Cmd + K)
   No dependencies; builds its own <dialog> on start.
   ============================================= */

const TECommandPalette = {
    MIN_QUERY_LENGTH: 2,
    DEBOUNCE_MS: 250,
    SEARCH_URL: '/api/search',
    MAX_PAGE_HITS: 8,
    OPTION_ID_PREFIX: 'te-palette-opt-',
    /** Hit kinds whose label is a number (`.te-num` from `te-base.css`). */
    NUMERIC_KINDS: ['plate', 'phone'],

    dialog: null,
    input: null,
    list: null,
    status: null,
    /** Page targets, read once from the sidebar on start. */
    pages: [],
    /** Flat list of visible hits; index = keyboard position. */
    entries: [],
    activeIndex: -1,
    /** Query the list was last rendered for; decides whether the selection is kept. */
    renderedQuery: null,
    debounceTimer: null,
    searchAbort: null,

    init: function() {
        // No sidebar means no pages and no session (login page).
        if (!document.getElementById('sidebarNav')) return;

        this.pages = this.collectPages();
        this.buildDialog();
        this.bindGlobalShortcut();
        this.bindDialogEvents();
    },

    // ─── Pages ────────────────────────────────────────────────────────────────

    /**
     * Reads the targets from the rendered sidebar. The sidebar only shows what the user may
     * access, so the palette cannot offer anything else. There is deliberately no second list.
     */
    collectPages: function() {
        const nav = document.getElementById('sidebarNav');
        const seen = new Set();

        return Array.from(nav.querySelectorAll('a[href]'))
            // The logo links to the dashboard too and has no label.
            .filter(link => !link.closest('.sidebar-brand'))
            .map(link => ({ label: this.pageLabel(link), url: link.getAttribute('href') }))
            .filter(page => page.label && page.url && !page.url.startsWith('#'))
            .filter(page => {
                if (seen.has(page.url)) return false;
                seen.add(page.url);
                return true;
            });
    },

    /** Submenu items carry their parent's label, otherwise they lack context. */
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
            // Earlier match positions first: "Team" before "Support-Team".
            .sort((a, b) => a.position - b.position)
            .slice(0, this.MAX_PAGE_HITS)
            .map(hit => ({ kind: 'page', label: hit.page.label, hint: hit.page.url, url: hit.page.url }));
    },

    /** Lower is better; -1 = no match. */
    pagePosition: function(page, needle) {
        const inLabel = page.label.toLowerCase().indexOf(needle);
        if (inLabel >= 0) return inLabel;

        // Path matches always rank below any label match.
        const inUrl = page.url.toLowerCase().indexOf(needle);
        return inUrl >= 0 ? 1000 + inUrl : -1;
    },

    // ─── Setup ────────────────────────────────────────────────────────────────

    /**
     * Native <dialog> with showModal(): the browser provides focus trap, Escape, inert background
     * and focus return.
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

        // Screen readers only; the hit count is visible in the list anyway.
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

        // Separate wrapper for the card: the <dialog> fills the viewport so a click outside the
        // card hits the dialog itself, not its padding.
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

        // mousemove, not mouseover: mouseover also fires when the list scrolls under a resting
        // pointer and would steal the keyboard selection.
        this.list.addEventListener('mousemove', event => {
            const option = event.target.closest('[role="option"]');
            if (option) this.setActive(Number(option.dataset.index));
        });

        // Escape and backdrop click both end in close.
        this.dialog.addEventListener('close', () => this.cancelPendingSearch());
        this.dialog.addEventListener('click', event => {
            if (event.target === this.dialog) this.close();
        });
    },

    // ─── Open / close ─────────────────────────────────────────────────────────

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

    // ─── Search ───────────────────────────────────────────────────────────────

    onQueryChanged: function() {
        const query = this.input.value.trim();

        // Pages are in memory, so filter them without debounce.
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
                // Stale response for an older query.
                if (this.searchAbort !== abort) return;
                this.render([{ label: TEI18n.t('js.palette.pages'), items: this.matchingPages(query) }].concat(data.groups || []));
            })
            .catch(() => { /* Abort and server errors just show no remote hits. */ });
    },

    // ─── Rendering ────────────────────────────────────────────────────────────

    render: function(groups) {
        // The search response re-renders the same query; keep the selection by target, not by
        // position, which shifts when groups are added. A *changed* query starts at the top.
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
        label.className = this.NUMERIC_KINDS.includes(item.kind) ? 'te-palette__label te-num' : 'te-palette__label';
        // textContent, not innerHTML: names and plates are free player text.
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

    // ─── Keyboard ─────────────────────────────────────────────────────────────

    onInputKey: function(event) {
        // hasOwnProperty: `event.key` is user input and would otherwise hit Object.prototype
        // (`constructor`, `toString`).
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

    /** Wraps around at both ends. */
    move: function(step) {
        if (!this.entries.length) return;
        const next = (this.activeIndex + step + this.entries.length) % this.entries.length;
        this.setActive(next);
    },

    setActive: function(index) {
        this.list.querySelector('.te-palette__option.is-active')?.classList.remove('is-active');
        this.list.querySelector('[aria-selected="true"]')?.setAttribute('aria-selected', 'false');
        // No hits, no selection; otherwise `Home` would point into an empty list.
        this.activeIndex = this.entries.length ? index : -1;

        if (this.activeIndex < 0) {
            this.input.removeAttribute('aria-activedescendant');
            return;
        }

        const option = document.getElementById(this.OPTION_ID_PREFIX + this.activeIndex);
        if (!option) return;
        option.classList.add('is-active');
        option.setAttribute('aria-selected', 'true');
        // aria-activedescendant keeps focus in the input while screen readers announce the option.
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

    // Sidebar entry point, delegated because inline handlers are blocked by the CSP.
    document.addEventListener('click', function(event) {
        if (event.target.closest('[data-open-palette]')) TECommandPalette.open();
    });

    // The handler accepts both Ctrl and Cmd; only the label needs to match Apple devices.
    if (/Mac|iPhone|iPad/.test(navigator.platform || navigator.userAgent)) {
        document.querySelectorAll('[data-key-mod]').forEach(function(el) {
            el.textContent = '\u2318';
        });
    }
});
