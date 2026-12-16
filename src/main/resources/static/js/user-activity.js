/* Activity of a team member (activity/user.html): paged list of the sanctions they issued, filterable
   by type. Needs utils.js and paged-list.js. */

const SanctionList = {
    page: 0,
    totalPages: 0,
    totalElements: 0,
    typeFilter: '',
    abortController: null,

    async fetch() {
        const params = new URLSearchParams({ page: this.page });
        if (this.typeFilter) params.append('type', this.typeFilter);
        await TEPagedList.load(this, {
            url: '/api/sanctions?' + params,
            tableId: 'sanctionsTable',
            errorText: TEI18n.t('js.user.activity.load-error'),
            logLabel: 'Loading the sanctions failed:',
        });
    },

    badge(css, key) {
        return `<span class="status-badge ${css}">${escapeHtml(TEI18n.t(key))}</span>`;
    },

    getTypeLabel(type) {
        const badge = (css, key) => this.badge(css, key);
        const labels = {
            WARN:                () => badge('warn', 'js.user.activity.type.warn'),
            VERBAL_WARN:         () => badge('verbal', 'js.user.activity.type.verbal-warn'),
            TEMP_BAN:            () => badge('tempban', 'js.user.activity.type.temp-ban'),
            BAN:                 () => badge('ban', 'js.user.activity.type.ban'),
            USER_NOTE:           () => badge('note', 'js.user.activity.type.note'),
            USER_ANALYSE_NOTE:   () => badge('analyze-note', 'js.user.activity.type.analysis-note'),
            OBSERVATION:         () => badge('observation', 'js.user.activity.type.observation'),
            OBSERVATION_ANALYSE: () => badge('observation-analyse', 'js.user.activity.type.analysis-observation'),
            IMMIGRATION:         () => badge('created', 'js.user.activity.type.immigration'),
            DISCORD_TIMEOUT:     () => badge('tempban', 'js.user.activity.type.discord-timeout'),
            DISCORD_BAN:         () => badge('ban', 'js.user.activity.type.discord-ban'),
        };
        return labels[type] ? labels[type]() : `<span class="status-badge">${escapeHtml(type)}</span>`;
    },

    getActionBadge(action) {
        // codes from SanctionsApiController.actionCode
        const badge = (css, key) => this.badge(css, key);
        const map = {
            created:  () => badge('created', 'js.user.activity.action.created'),
            edited:   () => badge('edited', 'js.user.activity.action.edited'),
            revoked:  () => badge('revoked', 'js.user.activity.action.revoked'),
            lifted:   () => badge('revoked', 'js.user.activity.action.lifted'),
            deleted:  () => badge('deleted', 'js.user.activity.action.deleted'),
            started:  () => badge('started', 'js.user.activity.action.started'),
            ended:    () => badge('ended', 'js.user.activity.action.ended'),
            imported: () => badge('edited', 'js.user.activity.action.imported'),
            done:     () => badge('created', 'js.user.activity.action.done'),
        };
        return map[action] ? map[action]() : `<span class="status-badge">${escapeHtml(action)}</span>`;
    },

    formatDate(dateStr) {
        if (!dateStr) return '-';
        return TEI18n.date(dateStr, true);
    },

    render(sanctions) {
        TEPagedList.hideLoading();
        if (sanctions.length === 0) {
            TEPagedList.showEmpty('sanctionsTable');
            return;
        }

        const tableBody = document.getElementById('sanctionsTableBody');
        tableBody.innerHTML = '';
        sanctions.forEach(sanction => {
            const row = document.createElement('tr');
            row.className = 'user-row';
            const label = key => escapeHtml(TEI18n.t(key));
            row.innerHTML = `
                <td data-label="${label('js.user.activity.col.type')}">${this.getTypeLabel(sanction.type)}</td>
                <td data-label="${label('js.user.activity.col.action')}">${this.getActionBadge(sanction.action)}</td>
                <td data-label="${label('js.user.activity.col.affected')}">
                    <a href="/user/${escapeHtml(sanction.affectedUserDiscordId)}/view" class="user-link">
                        ${escapeHtml(sanction.affectedUserName)}
                    </a>
                </td>
                <td data-label="${label('js.user.activity.col.reason')}" class="reason-cell" title="${escapeHtml(sanction.reason)}">${escapeHtml(sanction.reason.substring(0, 50))}${sanction.reason.length > 50 ? '...' : ''}</td>
                <td data-label="${label('js.user.activity.col.from')}">${escapeHtml(sanction.fromUserName)}</td>
                <td data-label="${label('js.user.activity.col.date')}" class="t-nowrap">${this.formatDate(sanction.timeStamp)}</td>
            `;
            tableBody.appendChild(row);
        });

        TEPagedList.showPage(this, 'sanctionsTable', TEI18n.t('js.user.list.page-info', this.page + 1, this.totalPages));
    },

    init() {
        TEPagedList.wirePager(this);
        document.querySelectorAll('.filter-btn').forEach(btn => {
            btn.addEventListener('click', () => {
                document.querySelectorAll('.filter-btn').forEach(b => b.classList.remove('active'));
                btn.classList.add('active');
                this.typeFilter = btn.dataset.type || '';
                this.page = 0;
                this.fetch();
            });
        });
        this.fetch();
    }
};

document.addEventListener('DOMContentLoaded', () => SanctionList.init());
