document.addEventListener('DOMContentLoaded', () => {
    const invGrid = document.getElementById('invGrid');
    const itemCount = buildSlotGrid(invGrid, 'inv-slot', INV_MIN_SLOTS);
    const meta = document.getElementById('invMeta');
    if (meta) meta.textContent = TEI18n.t('js.user.char.items', itemCount);

    document.querySelectorAll('[id^="trunk-"]').forEach(el => buildSlotGrid(el, 'storage-item', STORAGE_MIN_SLOTS));
    document.querySelectorAll('[id^="glovebox-"]').forEach(el => buildSlotGrid(el, 'storage-item', STORAGE_MIN_SLOTS));
});
