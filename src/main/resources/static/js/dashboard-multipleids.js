/* Dashboard page "multiple IDs" (dashboard/multiple_ids.html): paged list of accounts with several
   identifiers of one kind, filterable by kind. Needs utils.js and paged-list.js. */

const MultipleIds = {
    page: 0,
    totalPages: 0,
    totalElements: 0,
    filter: 'all',
    abortController: null,

    async fetch() {
        const params = new URLSearchParams({ page: this.page });
        if (this.filter !== 'all') params.append('filter', this.filter);
        await TEPagedList.load(this, {
            url: `/api/dashboard/multipleids?${params}`,
            tableId: 'dataTable',
            errorText: TEI18n.t('js.dashboard.ids.load-failed'),
            logLabel: 'Loading the multiple IDs failed:',
        });
    },

    idBadges(user) {
        return [
            user.license1Count > 1 ? `<span class="id-badge license1">L1: ${user.license1Count}</span>` : '',
            user.license2Count > 1 ? `<span class="id-badge license2">L2: ${user.license2Count}</span>` : '',
            user.steamCount    > 1 ? `<span class="id-badge steam">Steam: ${user.steamCount}</span>`    : '',
            user.liveCount     > 1 ? `<span class="id-badge live">Live: ${user.liveCount}</span>`       : '',
            user.xblCount      > 1 ? `<span class="id-badge xbl">XBL: ${user.xblCount}</span>`         : '',
            user.fivemCount    > 1 ? `<span class="id-badge fivem">FiveM: ${user.fivemCount}</span>`   : '',
        ].join('');
    },

    render(users) {
        const userCount = document.getElementById('userCount');
        TEPagedList.hideLoading();

        if (users.length === 0 && this.totalElements === 0) {
            TEPagedList.showEmpty('dataTable');
            userCount.textContent = TEI18n.t('js.dashboard.ids.count', 0);
            return;
        }

        const tableBody = document.getElementById('tableBody');
        tableBody.innerHTML = '';
        users.forEach(user => {
            const row = document.createElement('tr');
            row.innerHTML = `
                <td data-label="${escapeHtml(TEI18n.t('js.dashboard.ids.col.user'))}">${escapeHtml(user.username)}</td>
                <td data-label="${escapeHtml(TEI18n.t('js.dashboard.ids.col.discord-id'))}" class="discord-id">${escapeHtml(user.discordId)}</td>
                <td data-label="${escapeHtml(TEI18n.t('js.dashboard.ids.col.multiple'))}"><div class="id-badges">${this.idBadges(user)}</div></td>
                <td data-label="${escapeHtml(TEI18n.t('js.dashboard.ids.col.action'))}"><a href="/user/${escapeHtml(user.discordId)}/view" class="btn-view">${escapeHtml(TEI18n.t('js.dashboard.ids.view'))}</a></td>
            `;
            tableBody.appendChild(row);
        });

        userCount.textContent = TEI18n.t('js.dashboard.ids.count', this.totalElements);
        TEPagedList.showPage(this, 'dataTable', TEI18n.t('js.dashboard.ids.page', this.page + 1, this.totalPages));
    },

    setFilter(filter) {
        if (this.filter === filter) return;
        this.filter = filter;
        this.page   = 0;
        document.querySelectorAll('.filter-btn').forEach(btn => {
            btn.classList.toggle('active', btn.dataset.filter === filter);
        });
        this.fetch();
    },

    init() {
        TEPagedList.wirePager(this);
        document.querySelectorAll('.filter-btn').forEach(btn => {
            btn.addEventListener('click', () => this.setFilter(btn.dataset.filter));
        });
        this.fetch();
    }
};

document.addEventListener('DOMContentLoaded', () => MultipleIds.init());
