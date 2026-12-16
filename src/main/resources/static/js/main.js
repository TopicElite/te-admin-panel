/* =============================================
   TE Admin Panel - Main JavaScript
   ============================================= */

const TE = {
    SIDEBAR_KEY: 'te-sidebar-collapsed',
    TOGGLE_BUTTONS: '.filter-btn, .livemap-filter-btn, .fl-filter',

    init: function() {
        this.initNavbarActiveState();
        this.initTogglePressedState();
        this.initSidebarDropdowns();
        this.initMobileNav();
        this.initSidebarCollapse();
        this.initCollapsedFlyout();
    },

    // Filter-Schalter tragen ihren An/Aus-Zustand als Klasse 'active'. aria-pressed wird hier an
    // einer einzigen Stelle nachgezogen, damit es nicht in jedem Feature-Skript wiederholt wird.
    initTogglePressedState: function() {
        const selector = this.TOGGLE_BUTTONS;
        const sync = btn => btn.setAttribute('aria-pressed', btn.classList.contains('active') ? 'true' : 'false');

        document.querySelectorAll(selector).forEach(sync);
        new MutationObserver(changes => {
            changes.forEach(change => {
                if (change.target.matches?.(selector)) sync(change.target);
            });
        }).observe(document.body, { attributes: true, attributeFilter: ['class'], subtree: true });
    },

    initNavbarActiveState: function() {
        const currentPath = window.location.pathname;
        const navLinks = document.querySelectorAll('.navbar-menu .nav-link[data-path]');

        navLinks.forEach(link => {
            const linkPath = link.getAttribute('data-path');
            const paths = linkPath.split(',').map(p => p.trim());
            const isActive = paths.some(p => {
                if (p === '/dashboard') {
                    return currentPath === '/dashboard' || currentPath === '/';
                }
                // "/pfad$" = exakter Vergleich (z. B. /embed neben /embed/sent)
                if (p.endsWith('$')) return currentPath === p.slice(0, -1);
                return currentPath.startsWith(p);
            });
            if (isActive) {
                link.classList.add('active');
                // Die aktive Seite auch fuer Screenreader auszeichnen; Dropdown-Schalter sind
                // keine Links, dort waere aria-current="page" falsch.
                if (link.tagName === 'A') link.setAttribute('aria-current', 'page');
                // Auto-open parent dropdown if this toggle is inside one
                const parentDropdown = link.closest('.nav-dropdown');
                if (parentDropdown) parentDropdown.classList.add('open');
            }
        });
    },

    // Sidebar dropdown click handler (works at all screen sizes)
    initSidebarDropdowns: function() {
        const nav = document.getElementById('sidebarNav');
        if (!nav) return;

        nav.querySelectorAll('.nav-dropdown-toggle').forEach(btn => {
            btn.addEventListener('click', (e) => {
                e.preventDefault();
                btn.closest('.nav-dropdown').classList.toggle('open');
            });
        });
    },

    initMobileNav: function() {
        const toggle  = document.getElementById('mobileNavToggle');
        const overlay = document.getElementById('mobileOverlay');
        const nav     = document.getElementById('sidebarNav');
        if (!toggle || !overlay || !nav) return;

        const openNav = () => {
            nav.classList.add('open');
            toggle.classList.add('open');
            toggle.setAttribute('aria-label', TEI18n.t('js.nav.close'));
            overlay.classList.add('active');
            document.body.classList.add('nav-open');
        };

        const closeNav = () => {
            nav.classList.remove('open');
            toggle.classList.remove('open');
            toggle.setAttribute('aria-label', TEI18n.t('js.nav.open'));
            overlay.classList.remove('active');
            document.body.classList.remove('nav-open');
        };

        toggle.addEventListener('click', () => {
            nav.classList.contains('open') ? closeNav() : openNav();
        });

        overlay.addEventListener('click', closeNav);

        // Sidebar auf Mobile schließen wenn direkter Nav-Link geklickt wird
        nav.querySelectorAll('.nav-link:not(.nav-dropdown-toggle), .nav-dropdown-item').forEach(link => {
            link.addEventListener('click', () => {
                if (window.innerWidth <= 768) closeNav();
            });
        });
    },

    initSidebarCollapse: function() {
        const nav    = document.getElementById('sidebarNav');
        const toggle = document.getElementById('sidebarToggle');
        if (!nav || !toggle) return;

        const apply = (collapsed, save) => {
            nav.classList.toggle('collapsed', collapsed);
            document.body.classList.toggle('sidebar-collapsed', collapsed);
            toggle.innerHTML = collapsed ? '&#8250;' : '&#8249;';
            toggle.setAttribute('title', TEI18n.t(collapsed ? 'js.nav.sidebar-expand' : 'js.nav.sidebar-collapse'));
            if (save) localStorage.setItem(this.SIDEBAR_KEY, collapsed ? '1' : '0');
        };

        // Gespeicherten Zustand laden + Pfeil-Icon initialisieren
        const stored = localStorage.getItem(this.SIDEBAR_KEY) === '1';
        apply(stored, false);
        document.documentElement.classList.remove('sidebar-pre-collapsed');

        toggle.addEventListener('click', (e) => {
            e.stopPropagation();
            apply(!nav.classList.contains('collapsed'), true);
        });
    },

    initCollapsedFlyout: function() {
        const nav = document.getElementById('sidebarNav');
        if (!nav) return;

        const flyout = document.createElement('div');
        flyout.className = 'sidebar-flyout';
        document.body.appendChild(flyout);

        let hideTimer = null;

        const show = (toggle) => {
            if (!nav.classList.contains('collapsed')) return;
            clearTimeout(hideTimer);

            const items = toggle.closest('.nav-dropdown').querySelectorAll('.nav-dropdown-item');
            const rect = toggle.getBoundingClientRect();
            const sidebarW = parseFloat(getComputedStyle(document.documentElement)
                .getPropertyValue('--sidebar-collapsed')) || 52;

            flyout.innerHTML = '';
            items.forEach(item => {
                const clone = item.cloneNode(true);
                if (clone.tagName === 'BUTTON' && clone.type === 'submit') {
                    clone.addEventListener('click', () => item.closest('form')?.submit());
                }
                flyout.appendChild(clone);
            });

            flyout.style.top  = rect.top + 'px';
            flyout.style.left = (sidebarW + 4) + 'px';
            flyout.classList.add('visible');
        };

        const hide = () => {
            hideTimer = setTimeout(() => flyout.classList.remove('visible'), 150);
        };

        nav.querySelectorAll('.nav-dropdown-toggle').forEach(btn => {
            btn.addEventListener('mouseenter', () => show(btn));
            btn.addEventListener('mouseleave', hide);
            btn.addEventListener('click', () => {
                if (nav.classList.contains('collapsed')) {
                    flyout.classList.contains('visible') ? flyout.classList.remove('visible') : show(btn);
                }
            });
        });

        flyout.addEventListener('mouseenter', () => clearTimeout(hideTimer));
        flyout.addEventListener('mouseleave', hide);

        const sidebarToggle = document.getElementById('sidebarToggle');
        if (sidebarToggle) {
            sidebarToggle.addEventListener('click', () => flyout.classList.remove('visible'));
        }
    },

    // Legacy no-op
    initMobileMenu: function() {}
};

document.addEventListener('DOMContentLoaded', function() {
    TE.init();
});
