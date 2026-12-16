/* User list (user/list.html) with server-side paging, filters and sorting, plus helpers of the user
   record and other pages that load this file: activity tabs, reason templates, temp-ban duration and
   its validation. Registers no page actions, because several pages load it.
   Needs utils.js, modal.js and paged-list.js. */

const SORT_KEY_USERS = 'bl.sort.users';
const SEARCH_DELAY_MS = 300;
const COPIED_FEEDBACK_MS = 1200;
const MIN_TEMPBAN_MINUTES = 10;

/**
 * A duration in minutes as "2 days, 3 hours, 5 minutes"; nothing left shows "0 minutes".
 * Shared by the play time of the record and the temp-ban duration.
 */
function formatDurationMinutes(totalMinutes) {
    const days    = Math.floor(totalMinutes / 1440);
    const hours   = Math.floor((totalMinutes % 1440) / 60);
    const minutes = totalMinutes % 60;
    const parts   = [];
    if (days    > 0) parts.push(TEI18n.t(days === 1 ? 'js.user.duration.day' : 'js.user.duration.days', days));
    if (hours   > 0) parts.push(TEI18n.t(hours === 1 ? 'js.user.duration.hour' : 'js.user.duration.hours', hours));
    if (minutes > 0 || parts.length === 0) parts.push(TEI18n.t(minutes === 1 ? 'js.user.duration.minute' : 'js.user.duration.minutes', minutes));
    return parts.join(', ');
}

/**
 * Count line of an empty user list. A FiveM search can find characters whose players the panel does not know
 * yet (they never joined Discord or the server, and were not imported): say so instead of a bare 0.
 */
function emptyUserCount(fivemFilter) {
    const count = TEI18n.t('js.user.list.count', 0);
    const found = fivemFilter && Array.isArray(fivemFilter.characters) && fivemFilter.characters.length > 0;
    return found ? count + ' — ' + TEI18n.t('js.user.list.fivem-filter.no-users') : count;
}

/** Play time of the list column: "3h 5m", "45m", or "—" when unknown or zero. */
function formatListPlayTime(minutes) {
    if (minutes == null || minutes <= 0) return '—';
    const h = Math.floor(minutes / 60);
    const m = minutes % 60;
    return h > 0 ? `${h}h ${m}m` : `${m}m`;
}

const UserList = {
    page: 0,
    totalPages: 0,
    totalElements: 0,
    sortBy: 'username',
    sortDir: 'asc',
    search: '',
    roleFilter: '',
    onlineFilter: null,
    observationFilter: null,
    observationAnalyseFilter: null,
    fivemFilter: null,   // { licenses: ['license:hash', ...], characters: [{name, job, gang}, ...] }
    canViewObservationAnalyse: false,
    searchTimeout: null,
    abortController: null,

    buildApiUrl() {
        const params = new URLSearchParams();
        params.append('page', this.page.toString());
        if (this.search)                          params.append('search', this.search);
        if (this.roleFilter)                      params.append('role', this.roleFilter);
        if (this.onlineFilter !== null)           params.append('online', this.onlineFilter.toString());
        if (this.observationFilter !== null)      params.append('observation', this.observationFilter.toString());
        if (this.observationAnalyseFilter !== null) params.append('observationAnalyse', this.observationAnalyseFilter.toString());
        if (this.fivemFilter)                     params.append('licenses', this.fivemFilter.licenses.join(','));
        params.append('sortBy', this.sortBy);
        params.append('sortDir', this.sortDir);
        return `/api/users?${params.toString()}`;
    },

    async fetch() {
        if (!document.getElementById('loadingIndicator') || !document.getElementById('userTable')) return;
        await TEPagedList.load(this, {
            url: this.buildApiUrl(),
            tableId: 'userTable',
            errorText: TEI18n.t('js.user.list.load-error'),
            logLabel: 'Loading the users failed:',
        });
    },

    render(users, data) {
        this.canViewObservationAnalyse = (data && data.canViewObservationAnalyse) || false;
        const userCount = document.getElementById('userCount');
        TEPagedList.hideLoading();

        if (users.length === 0 && this.totalElements === 0) {
            TEPagedList.showEmpty('userTable');
            userCount.textContent = emptyUserCount(this.fivemFilter);
            return;
        }

        const userTableBody = document.getElementById('userTableBody');
        userTableBody.innerHTML = '';
        users.forEach(user => {
            const row = document.createElement('tr');
            row.className = 'user-row';
            row.innerHTML = this.rowHtml(user);
            userTableBody.appendChild(row);
        });

        userCount.textContent = TEI18n.t('js.user.list.count', this.totalElements.toLocaleString(TEI18n.lang));
        TEPagedList.showPage(this, 'userTable', TEI18n.t('js.user.list.page-info', this.page + 1, this.totalPages));
    },

    // The "Whitelisted" role is implied by being listed and left out of the tags.
    tagsHtml(user) {
        let tags = user.roles
            .filter(role => role.name !== 'Whitelisted')
            .map(role =>
                `<span class="status-badge badge--state" style="--state-color:${escapeHtml(role.color)}">${escapeHtml(role.name)}</span>`
            ).join('');
        if (user.bot) {
            tags += `<span class="status-badge">${escapeHtml(TEI18n.t('js.user.list.bot'))}</span>`;
        }
        if (user.observation) {
            tags += `<span class="status-badge observation">${escapeHtml(TEI18n.t('js.user.list.observation'))}</span>`;
        }
        if (this.canViewObservationAnalyse && user.observationAnalyse) {
            tags += `<span class="status-badge observation-analyse">${escapeHtml(TEI18n.t('js.user.list.analysis'))}</span>`;
        }
        return tags;
    },

    onlineStatusHtml(user) {
        if (!user.online || !user.activeId) return '';
        const playerName = user.activeName ? escapeHtml(user.activeName) : 'N/A';
        return `<span class="fivem-online-indicator"><span class="fivem-online-dot"></span><span class="fivem-slot-id">${escapeHtml(user.activeId)}</span><span class="fivem-separator">·</span><span class="fivem-player-name">${playerName}</span></span>`;
    },

    joinDate(value) {
        if (!value) return '—';
        return TEI18n.date(value);
    },

    rowHtml(user) {
        const label = key => escapeHtml(TEI18n.t(key));
        return `
                <td class="cell-title" data-label="${label('js.user.list.col.user')}">${escapeHtml(user.username)}</td>
                <td data-label="Discord ID"><code class="copyable" data-copy="${escapeHtml(user.discordId)}" title="${label('js.user.copy.hint')}">${escapeHtml(user.discordId)}</code></td>
                <td data-label="Discord Tag">${escapeHtml(user.discordTag)}</td>
                <td data-label="Status">${this.onlineStatusHtml(user)}</td>
                <td class="cell-tags" data-label="Tags">${this.tagsHtml(user)}</td>
                <td data-label="${label('js.user.list.col.first-join')}">${this.joinDate(user.firstJoin)}</td>
                <td data-label="${label('js.user.list.col.last-join')}">${this.joinDate(user.lastJoin)}</td>
                <td data-label="${label('js.user.list.col.playtime')}">${formatListPlayTime(user.playTimeMinutes)}</td>
                <td class="cell-actions" data-label="${label('js.user.list.col.actions')}"><a href="/user/${escapeHtml(user.discordId)}/view" class="action-btn">${label('js.user.list.view')}</a></td>
            `;
    },

    updateSortIndicators() {
        document.querySelectorAll('th[data-sort]').forEach(th => {
            const icon = th.querySelector('.sort-icon');
            if (!icon) return;
            if (th.dataset.sort === this.sortBy) {
                icon.textContent = this.sortDir === 'asc' ? '↑' : '↓';
                th.classList.add('sort-active');
            } else {
                icon.textContent = '↕';
                th.classList.remove('sort-active');
            }
        });
    },

    reload() {
        this.page = 0;
        this.fetch();
    },

    wireSearch() {
        const searchInput = document.getElementById('searchInput');
        searchInput?.addEventListener('input', () => {
            clearTimeout(this.searchTimeout);
            this.searchTimeout = setTimeout(() => {
                this.search = searchInput.value;
                this.reload();
            }, SEARCH_DELAY_MS);
        });
    },

    // Role filters exclude each other; status filters toggle independently.
    wireFilters() {
        const roleFilterButtons = document.querySelectorAll('.filter-btn:not(.status-filter)');
        roleFilterButtons.forEach(btn => {
            btn.addEventListener('click', () => {
                roleFilterButtons.forEach(b => b.classList.remove('active'));
                btn.classList.add('active');
                this.roleFilter = btn.dataset.role || '';
                this.reload();
            });
        });

        document.querySelectorAll('.filter-btn.status-filter').forEach(btn => {
            btn.addEventListener('click', () => {
                const value = btn.classList.toggle('active') ? true : null;
                this.setStatusFilter(btn.dataset.filter, value);
                this.reload();
            });
        });
    },

    setStatusFilter(type, value) {
        if (type === 'online')                  this.onlineFilter = value;
        else if (type === 'observation')        this.observationFilter = value;
        else if (type === 'observationAnalyse') this.observationAnalyseFilter = value;
    },

    // Dashboard links open the list with ?online=true and the like.
    applyUrlFilters() {
        const urlParams = new URLSearchParams(window.location.search);
        ['online', 'observation', 'observationAnalyse'].forEach(type => {
            if (urlParams.get(type) !== 'true') return;
            this.setStatusFilter(type, true);
            document.querySelector(`.filter-btn.status-filter[data-filter="${type}"]`)?.classList.add('active');
        });
    },

    wireSorting() {
        document.querySelectorAll('th[data-sort]').forEach(th => {
            th.addEventListener('click', () => {
                const col = th.dataset.sort;
                if (this.sortBy === col) {
                    this.sortDir = this.sortDir === 'asc' ? 'desc' : 'asc';
                } else {
                    this.sortBy  = col;
                    this.sortDir = 'asc';
                }
                localStorage.setItem(SORT_KEY_USERS, JSON.stringify({ sortBy: this.sortBy, sortDir: this.sortDir }));
                this.page = 0;
                this.updateSortIndicators();
                this.fetch();
            });
        });
    },

    wireCopyDiscordId() {
        document.getElementById('userTableBody')?.addEventListener('click', (e) => {
            const el = e.target.closest('[data-copy]');
            if (!el) return;
            navigator.clipboard.writeText(el.dataset.copy).then(() => {
                const original = el.textContent;
                el.textContent = TEI18n.t('js.user.copied');
                setTimeout(() => { el.textContent = original; }, COPIED_FEEDBACK_MS);
            });
        });
    },

    loadSavedSort() {
        try {
            const saved = JSON.parse(localStorage.getItem(SORT_KEY_USERS));
            if (saved?.sortBy) this.sortBy  = saved.sortBy;
            if (saved?.sortDir) this.sortDir = saved.sortDir;
        } catch (e) {}
    },

    fivemSearchFields() {
        const value = id => document.getElementById(id).value.trim();
        return { firstName: value('fivem-firstName'), lastName: value('fivem-lastName'), job: value('fivem-job'), gang: value('fivem-gang') };
    },

    // The search by character name, job or gang resolves to licenses, which then filter the list.
    async runFivemSearch(submitButton) {
        const fields   = this.fivemSearchFields();
        const errorDiv = document.getElementById('fivemSearchError');
        const showError = key => {
            errorDiv.textContent = TEI18n.t(key);
            errorDiv.style.display = 'block';
        };

        if (!fields.firstName && !fields.lastName && !fields.job && !fields.gang) {
            showError('js.user.list.fivem-search.empty-form');
            return;
        }

        submitButton.disabled = true;
        submitButton.textContent = TEI18n.t('js.user.list.fivem-search.running');
        errorDiv.style.display = 'none';

        try {
            const params = new URLSearchParams();
            Object.entries(fields).forEach(([name, value]) => { if (value) params.append(name, value); });

            const res = await fetch(`/api/users/fivem-search?${params.toString()}`);
            if (!res.ok) throw new Error('HTTP ' + res.status);
            const data = await res.json();

            if (data.licenses.length === 0) {
                showError('js.user.list.fivem-search.none');
                return;
            }

            this.fivemFilter = { licenses: data.licenses, characters: data.characters };
            this.updateFivemFilterBanner();
            this.page = 0;
            closeModal('fivemSearchModal');
            this.fetch();
        } catch (e) {
            showError('js.user.list.fivem-search.error');
        } finally {
            submitButton.disabled = false;
            submitButton.textContent = TEI18n.t('js.user.list.fivem-search.submit');
        }
    },

    wireFivemSearch() {
        document.getElementById('fivemSearchBtn')?.addEventListener('click', () => {
            document.getElementById('fivemSearchError').style.display = 'none';
            openModal('fivemSearchModal');
        });

        const fivemSearchSubmit = document.getElementById('fivemSearchSubmit');
        fivemSearchSubmit?.addEventListener('click', () => this.runFivemSearch(fivemSearchSubmit));

        document.getElementById('fivemFilterClear')?.addEventListener('click', () => {
            this.fivemFilter = null;
            document.getElementById('fivemFilterBanner').style.display = 'none';
            document.getElementById('fivemSearchBtn').classList.remove('active');
            this.reload();
        });
    },

    init() {
        this.wireSearch();
        TEPagedList.wirePager(this);
        this.wireFilters();
        this.applyUrlFilters();
        this.wireSorting();
        this.wireCopyDiscordId();
        this.loadSavedSort();
        this.wireFivemSearch();
        this.updateSortIndicators();
        this.fetch();
    },

    updateFivemFilterBanner() {
        const banner     = document.getElementById('fivemFilterBanner');
        const summary    = document.getElementById('fivemFilterSummary');
        const characters = document.getElementById('fivemFilterCharacters');
        if (!banner || !this.fivemFilter) return;

        summary.textContent = ' — ' + TEI18n.t('js.user.list.fivem-filter.licenses', this.fivemFilter.licenses.length);

        characters.innerHTML = this.fivemFilter.characters.map(c => {
            const gang = c.gang ? ` | ${escapeHtml(TEI18n.t('js.user.list.fivem-filter.gang', c.gang))}` : '';
            return `<span class="fivem-filter-char">${escapeHtml(c.name)} (${escapeHtml(c.job)}${gang})</span>`;
        }).join('');

        banner.style.display = 'flex';
        document.getElementById('fivemSearchBtn').classList.add('active');
    }
};

/* ── Activity tabs (user/view.html, webuser/view.html) ── */

function switchTab(tabName) {
    document.querySelectorAll('.activity-tab').forEach(t => t.classList.remove('active'));
    document.querySelector(`[data-tab="${tabName}"]`)?.classList.add('active');
    document.querySelectorAll('.activity-list').forEach(c => c.classList.remove('active'));
    document.getElementById(`tab-${tabName}`)?.classList.add('active');
}

/* ── Reason templates and temp-ban duration (dialogs of user/view.html) ── */

function applyTemplate(selectElement, textareaId) {
    const textarea = document.getElementById(textareaId);
    if (textarea) textarea.value = selectElement.value || '';
}

/** Fills the reason and, when the template carries a duration in minutes, the end time of the temp ban. */
function applyTempBanTemplate(selectElement) {
    const textarea = document.getElementById('tempban-reason');
    if (textarea) textarea.value = selectElement.value || '';

    const duration = parseInt(selectElement.options[selectElement.selectedIndex]?.dataset?.duration);
    if (duration > 0) {
        const endTimeInput = document.getElementById('endTimeStamp');
        if (endTimeInput) {
            endTimeInput.value = formatDatetimeLocal(new Date(Date.now() + duration * 60 * 1000));
            updateTempBanDurationDisplay();
        }
    }
}

function updateTempBanDurationDisplay() {
    const input   = document.getElementById('endTimeStamp');
    const display = document.getElementById('tempban-duration-display');
    if (!input || !display) return;

    const diffMs = input.value ? new Date(input.value) - new Date() : 0;
    if (diffMs <= 0) { display.style.display = 'none'; return; }

    display.textContent   = TEI18n.t('js.user.duration.label', formatDurationMinutes(Math.ceil(diffMs / 60000)));
    display.style.display = 'block';
}

// A temp ban has to end at least MIN_TEMPBAN_MINUTES from now.
function guardTempBanForm() {
    const tempBanForm = document.querySelector('#tempBanModal form');
    if (!tempBanForm) return;

    tempBanForm.addEventListener('submit', function (event) {
        const endTimeInput = document.getElementById('endTimeStamp');
        const errorDiv     = document.getElementById('tempban-error');

        if (endTimeInput?.value) {
            const minTime = new Date(Date.now() + MIN_TEMPBAN_MINUTES * 60 * 1000);
            if (new Date(endTimeInput.value) < minTime) {
                event.preventDefault();
                if (errorDiv) {
                    errorDiv.style.display = 'block';
                    errorDiv.textContent   = TEI18n.t('js.user.tempban.too-short');
                }
                endTimeInput.style.borderColor = '#ef4444';
                return false;
            }
        }
        if (errorDiv)     errorDiv.style.display  = 'none';
        if (endTimeInput) endTimeInput.style.borderColor = '';
    });

    document.getElementById('endTimeStamp')?.addEventListener('change', function () {
        const errorDiv = document.getElementById('tempban-error');
        if (errorDiv) errorDiv.style.display = 'none';
        this.style.borderColor = '';
    });
}

// Reasons stored with a literal "\n" show as line breaks.
function restoreTimelineLineBreaks() {
    document.querySelectorAll('.timeline-card-body').forEach(el => {
        if (el.textContent.includes('\\n')) {
            el.textContent = el.textContent.replace(/\\n/g, '\n');
        }
    });
}

document.addEventListener('DOMContentLoaded', function () {
    guardTempBanForm();
    restoreTimelineLineBreaks();
    // Other pages have a #userTable too (templates list, web users); only the user list has the loader.
    if (document.getElementById('userTable') && document.getElementById('loadingIndicator')) {
        UserList.init();
    }
});
