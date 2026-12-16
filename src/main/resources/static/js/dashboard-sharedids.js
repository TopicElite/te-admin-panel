/* Dashboard page "shared IDs" (dashboard/shared_ids.html): paged list of accounts sharing identifiers.
   Needs utils.js and paged-list.js. */

const SharedIds = {
    page: 0,
    totalPages: 0,
    totalElements: 0,
    abortController: null,

    async fetch() {
        await TEPagedList.load(this, {
            url: `/api/dashboard/sharedids?page=${this.page}`,
            tableId: 'dataTable',
            errorText: TEI18n.t('js.dashboard.ids.load-failed'),
            logLabel: 'Loading the shared IDs failed:',
        });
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
                <td data-label="${escapeHtml(TEI18n.t('js.dashboard.ids.col.action'))}"><a href="/user/${escapeHtml(user.discordId)}/view" class="btn-view">${escapeHtml(TEI18n.t('js.dashboard.ids.view'))}</a></td>
            `;
            tableBody.appendChild(row);
        });

        userCount.textContent = TEI18n.t('js.dashboard.ids.count', this.totalElements);
        TEPagedList.showPage(this, 'dataTable', TEI18n.t('js.dashboard.ids.page', this.page + 1, this.totalPages));
    },

    init() {
        TEPagedList.wirePager(this);
        this.fetch();
    }
};

document.addEventListener('DOMContentLoaded', () => SharedIds.init());
