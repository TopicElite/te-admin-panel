// Lager-Detailseite (fivem/stash-detail.html). Baut auf fivem-char-shared.js auf: Slot-Raster,
// Item-Bilder und die Item-Suche (`filterInv`, hängt an #invGrid / #invMeta) kommen von dort.

function initStashItemRemove() {
    const cfg = document.getElementById('stashConfig');
    if (!cfg || cfg.dataset.canRemoveItem !== 'true') return;

    document.querySelectorAll('#invGrid .inv-slot:not(.empty)').forEach(slot => {
        slot.style.cursor = 'pointer';
        slot.title = TEI18n.t('js.fivem.inv.click-to-remove');
        slot.classList.add('can-remove');
        const minus = document.createElement('span');
        minus.className = 'remove-indicator';
        minus.textContent = '−';
        slot.appendChild(minus);
        slot.addEventListener('click', () => openStashItemRemoveModal(
            parseInt(slot.dataset.slot, 10),
            slot.dataset.name,
            slot.dataset.label,
            parseInt(slot.dataset.count, 10)
        ));
    });
}

function openStashItemRemoveModal(slot, name, label, count) {
    document.getElementById('removeStashItemSlot').value = slot;
    // Der Name geht mit an den Server: liegt im Slot inzwischen etwas anderes, wird abgelehnt.
    document.getElementById('removeStashItemName').value = name;
    document.getElementById('removeStashItemCount').value = count;
    document.getElementById('removeStashItemCount').max = count;
    document.getElementById('removeStashItemLabel').textContent =
        TEI18n.t('js.fivem.inv.remove-label', label, name, String(slot), String(count));
    openModal('removeStashItemModal');
}

document.addEventListener('DOMContentLoaded', function () {
    buildSlotGrid(document.getElementById('invGrid'), 'inv-slot', STORAGE_MIN_SLOTS);
    initStashItemRemove();
});
