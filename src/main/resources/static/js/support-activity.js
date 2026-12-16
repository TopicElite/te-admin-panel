/* =============================================
   Support Activity Overview — Filter, Sortierung
   Voraussetzung: utils.js, modal.js
   ============================================= */

const FILTER_KEY = 'bl.supportActivityFilter';

function getHiddenIds() {
    try {
        return JSON.parse(localStorage.getItem(FILTER_KEY) || '[]');
    } catch (e) {
        return [];
    }
}

function saveHiddenIds(ids) {
    localStorage.setItem(FILTER_KEY, JSON.stringify(ids));
}

function applyFilter() {
    const hiddenIds = getHiddenIds();

    document.querySelectorAll('#activityTable tbody tr[data-user-id]').forEach(row => {
        row.style.display = hiddenIds.includes(row.getAttribute('data-user-id')) ? 'none' : '';
    });

    document.querySelectorAll('#filterPanel input[type="checkbox"][data-user-id]').forEach(cb => {
        cb.checked = !hiddenIds.includes(cb.dataset.userId);
    });
}

function toggleUser(userId, visible) {
    const hiddenIds = getHiddenIds();
    if (visible) {
        const idx = hiddenIds.indexOf(userId);
        if (idx !== -1) hiddenIds.splice(idx, 1);
    } else {
        if (!hiddenIds.includes(userId)) hiddenIds.push(userId);
    }
    saveHiddenIds(hiddenIds);
    applyFilter();
}

function toggleFilterPanel() {
    const panel = document.getElementById('filterPanel');
    panel.style.display = panel.style.display === 'none' ? 'block' : 'none';
}

const SORT_KEY_SUPPORT = 'bl.sort.supportActivity';

// Spalten-Index (0-basiert, entspricht der <td>-Position) — aus dem Tabellenkopf gelesen statt
// fest verdrahtet: "Ø Sterne" gibt es nur mit dem Bewertungs-Recht, "Abwesend (Tage)" nur im
// Monatsmodus. Eine feste Tabelle laege fuer einen Teil der Betrachter um eins daneben.
function sortColIndex(col) {
    const th = document.querySelector('#activityTable thead th[data-sort-col="' + col + '"]');
    return th ? Array.from(th.parentElement.children).indexOf(th) : -1;
}
const NUMERIC_COLS = new Set([
    'icHours', 'voiceSupport', 'ratingAvg', 'ticketMsgs',
    'immigrationDuty', 'immigrationDutyCount', 'immigrationCount', 'staffDuty', 'staffDutyCount', 'absenceDays'
]);

let sortState = { col: null, dir: 'asc' };

function sortTable(col) {
    sortState.dir = sortState.col === col
        ? (sortState.dir === 'asc' ? 'desc' : 'asc')
        : 'asc';
    sortState.col = col;

    const colIdx = sortColIndex(col);
    if (colIdx < 0) return;
    const tbody  = document.querySelector('#activityTable tbody');
    const rows   = Array.from(tbody.querySelectorAll('tr[data-user-id]'));

    rows.sort((a, b) => {
        const aVal = a.querySelectorAll('td')[colIdx]?.getAttribute('data-sort-value') ?? '';
        const bVal = b.querySelectorAll('td')[colIdx]?.getAttribute('data-sort-value') ?? '';

        if (aVal === '' && bVal === '') return 0;
        if (aVal === '') return 1;
        if (bVal === '') return -1;

        const cmp = NUMERIC_COLS.has(col)
            ? parseFloat(aVal) - parseFloat(bVal)
            : aVal.localeCompare(bVal);

        return sortState.dir === 'asc' ? cmp : -cmp;
    });

    rows.forEach(row => tbody.appendChild(row));

    document.querySelectorAll('.sort-arrow').forEach(el => el.innerHTML = '&#8693;');
    document.querySelectorAll('.sortable-col').forEach(el => el.classList.remove('sort-active'));
    const arrow = document.getElementById('sort-arrow-' + col);
    if (arrow) arrow.innerHTML = sortState.dir === 'asc' ? '&#8593;' : '&#8595;';
    document.querySelector('[data-sort-col="' + col + '"]')?.classList.add('sort-active');

    localStorage.setItem(SORT_KEY_SUPPORT, JSON.stringify({ col: sortState.col, dir: sortState.dir }));
}

function openRemarkModal(username, remark) {
    document.getElementById('remarkModalTitle').textContent = TEI18n.t('js.activity.remark-title', username);
    document.getElementById('remarkModalText').textContent  = remark;
    openModal('remarkModal');
}

// Filter-Knopf, Mitglieder-Haken und Bemerkung tragen data-action-* (CSP: keine Inline-Handler).
TEActions.register({
    toggleFilterPanel,
    toggleActivityUser(cb) { toggleUser(cb.dataset.userId, cb.checked); },
    openRemarkModal(btn) { openRemarkModal(btn.dataset.username, btn.dataset.remark); },
});

document.addEventListener('DOMContentLoaded', function() {
    applyFilter();

    // Gespeicherte Sortierung aus localStorage wiederherstellen
    try {
        const saved = JSON.parse(localStorage.getItem(SORT_KEY_SUPPORT));
        if (saved?.col && sortColIndex(saved.col) >= 0) {
            // sortState auf invertierte Richtung setzen, damit sortTable() korrekt togglet
            sortState = { col: saved.col, dir: saved.dir === 'asc' ? 'desc' : 'asc' };
            sortTable(saved.col);
        }
    } catch (e) {}
});
