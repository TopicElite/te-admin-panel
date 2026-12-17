// Stash detail page (fivem/stash-detail.html). Builds on fivem-char-shared.js: slot grid,
// item images and the item search (`filterInv`, bound to #invGrid / #invMeta) come from there.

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
    // The name goes to the server too: if the slot holds something else by now, it is refused.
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
