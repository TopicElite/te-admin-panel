/* =============================================
   WebUser List — Tabs + Lazy Load
   ============================================= */

let inactiveLoaded = false;

function switchWebUserTab(tab) {
    document.querySelectorAll('.tab-btn').forEach(b => b.classList.remove('active'));
    document.querySelectorAll('.tab-panel').forEach(p => p.classList.remove('active'));
    document.getElementById('tab-' + tab).classList.add('active');
    document.getElementById('panel-' + tab).classList.add('active');

    if (tab === 'inactive' && !inactiveLoaded) {
        loadInactiveUsers();
    }
}

async function loadInactiveUsers() {
    const loading = document.getElementById('inactive-loading');
    loading.style.display = 'block';

    try {
        const response = await fetch('/webusers/inactive-data');
        if (!response.ok) throw new Error('HTTP ' + response.status);
        const users = await response.json();
        inactiveLoaded = true;
        loading.style.display = 'none';
        renderInactiveUsers(users);
    } catch (_) {
        loading.textContent = TEI18n.t('js.team.list.load-failed');
    }
}

function renderInactiveUsers(users) {
    const content = document.getElementById('inactive-content');

    if (users.length === 0) {
        content.innerHTML = '<div class="no-results"><p>' + escapeHtml(TEI18n.t('js.team.list.no-inactive')) + '</p></div>';
        return;
    }

    const col = {
        name: escapeHtml(TEI18n.t('js.team.col.name')),
        discord: escapeHtml(TEI18n.t('js.team.discord-id')),
        roles: escapeHtml(TEI18n.t('js.team.col.roles')),
        status: escapeHtml(TEI18n.t('js.team.col.status')),
        action: escapeHtml(TEI18n.t('js.team.col.action')),
    };
    const rows = users.map(wu => {
        const avatar = safeUrl(wu.discordAvatarUrl)
            ? `<img src="${escapeHtml(safeUrl(wu.discordAvatarUrl))}" alt="${escapeHtml(TEI18n.t('js.team.avatar'))}" style="width:100%;height:100%;object-fit:cover;border-radius:50%;">`
            : `<span>${escapeHtml(wu.username.charAt(0).toUpperCase())}</span>`;

        const statusBadges = [
            wu.icOnly ? `<span class="status-badge" style="background:var(--accent-blue)20;color:var(--accent-blue)">IC-Only</span>` : '',
            wu.blocked ? `<span class="status-badge inactive">${escapeHtml(TEI18n.t('js.team.state.blocked'))}</span>` : '',
            !wu.blocked && !wu.webUserActive && !wu.icOnly ? `<span class="status-badge inactive">${escapeHtml(TEI18n.t('js.team.state.inactive'))}</span>` : '',
        ].join('');

        const adminBadge = (wu.panelOwner ? `<span class="status-badge owner">Owner</span>` : '')
            + (wu.administrator && !wu.panelOwner ? `<span class="status-badge admin">Admin</span>` : '');
        const roleBadges = wu.discordRoles.map(r =>
            `<span class="role-badge" style="background:${escapeHtml(r.color)}20;color:${escapeHtml(r.color)}">${escapeHtml(r.displayName)}</span>`
        ).join('');

        return `<tr class="user-row">
            <td data-label="${col.name}">
                <div style="display:flex;align-items:center;gap:12px;">
                    <div class="from-avatar" style="width:32px;height:32px;font-size:0.9rem;">${avatar}</div>
                    <span>${escapeHtml(wu.username)}</span>
                </div>
            </td>
            <td data-label="${col.discord}"><code>${escapeHtml(wu.discordIdLong ?? '')}</code></td>
            <td data-label="${col.roles}">
                <div style="display:flex;flex-wrap:wrap;gap:6px;">${adminBadge}${roleBadges}</div>
            </td>
            <td data-label="${col.status}">${statusBadges}</td>
            <td data-label="${col.action}">
                <a href="/webuser/${escapeHtml(wu.id)}/view" class="action-btn">${escapeHtml(TEI18n.t('js.team.view'))}</a>
            </td>
        </tr>`;
    }).join('');

    content.innerHTML = `
        <div class="search-container">
            <input type="text" id="searchInputInactive" class="search-input"
                   placeholder="${escapeHtml(TEI18n.t('js.team.list.search'))}" aria-label="${escapeHtml(TEI18n.t('js.team.list.search-label'))}">
        </div>
        <div class="user-table-container">
            <table class="user-table" id="inactiveTable">
                <thead>
                    <tr><th scope="col">${col.name}</th><th scope="col">${col.discord}</th><th scope="col">${col.roles}</th><th scope="col">${col.status}</th><th scope="col">${col.action}</th></tr>
                </thead>
                <tbody>${rows}</tbody>
            </table>
            <div id="noResultsInactive" class="no-results" style="display:none;">
                <p>${escapeHtml(TEI18n.t('js.team.list.no-results'))}</p>
            </div>
        </div>`;
    // Listener instead of oninput= (CSP, docs/security.md)
    document.getElementById('searchInputInactive').addEventListener('input', filterInactiveTable);
}

function filterTable() {
    const filter = document.getElementById('searchInput').value.toLowerCase();
    const rows = document.querySelectorAll('#userTable tbody tr');
    let visibleCount = 0;
    rows.forEach(row => {
        const matches = row.textContent.toLowerCase().includes(filter);
        row.style.display = matches ? '' : 'none';
        if (matches) visibleCount++;
    });
    const noResults = document.getElementById('noResults');
    if (noResults) noResults.style.display = visibleCount === 0 ? 'block' : 'none';
}

function filterInactiveTable() {
    const filter = document.getElementById('searchInputInactive').value.toLowerCase();
    const rows = document.querySelectorAll('#inactiveTable tbody tr');
    let visibleCount = 0;
    rows.forEach(row => {
        const matches = row.textContent.toLowerCase().includes(filter);
        row.style.display = matches ? '' : 'none';
        if (matches) visibleCount++;
    });
    const noResults = document.getElementById('noResultsInactive');
    if (noResults) noResults.style.display = visibleCount === 0 ? 'block' : 'none';
}

// Page actions — data-action instead of onclick= (CSP, docs/security.md)
TEActions.register({
    switchWebUserTab: function (el) { switchWebUserTab(el.dataset.tab); },
    filterTable: function () { filterTable(); },
});
