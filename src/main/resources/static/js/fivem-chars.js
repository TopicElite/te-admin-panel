function filterChars() {
    const q = document.getElementById('charSearch').value.toLowerCase();
    const rows = document.querySelectorAll('#charBody tr');
    let vis = 0;
    rows.forEach(r => {
        const match = !q
            || (r.dataset.name && r.dataset.name.includes(q))
            || (r.dataset.job  && r.dataset.job.includes(q))
            || (r.dataset.gang && r.dataset.gang.includes(q));
        r.style.display = match ? '' : 'none';
        if (match) vis++;
    });
    const countEl = document.getElementById('charCount');
    if (countEl) countEl.textContent = vis;
    const emptyEl = document.getElementById('emptyFilter');
    if (emptyEl) emptyEl.style.display = vis === 0 ? 'block' : 'none';
}

// Search field above the character list (data-action-input="filterChars", actions.js)
TEActions.register({
    filterChars() { filterChars(); },
});
