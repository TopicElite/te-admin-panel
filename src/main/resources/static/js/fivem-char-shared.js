/* Shared by the character pages (fivem/character-detail.html, user/fivem-char-detail.html) and the stash
   page (fivem/stash-detail.html): item images, slot grids, tabs, vehicle rows, inventory search.
   The template sets window.ITEM_IMAGE_BASE and window.ITEM_IMAGE_VERSION before this file. */

// Address of the image source chosen in the settings (ends with "/"); without it the panel's own route.
const ITEM_BASE_URL = window.ITEM_IMAGE_BASE || '/item-images/';
// Images are replaced under the same name; the version in the URL bypasses the browser's old copy.
const ITEM_IMAGE_QUERY = window.ITEM_IMAGE_VERSION ? '?v=' + window.ITEM_IMAGE_VERSION : '';
const INV_MIN_SLOTS = 50;
const STORAGE_MIN_SLOTS = 10;

/** URL of an item image, with the name exactly as given. */
function itemImageUrl(name) {
    return ITEM_BASE_URL + encodeURIComponent(name) + '.png' + ITEM_IMAGE_QUERY;
}

/**
 * The image server is case-sensitive and mirrors the ox_inventory names: items lower case, weapons
 * upper case (`WEAPON_PISTOL.png`). So the name is requested as stored; a failed image retries once in
 * lower case for old entries with stray capitals. Returns false when there is nothing left to try.
 */
function retryItemImageLowercase(img, name) {
    const lower = (name || '').toLowerCase();
    if (lower === name || img.dataset.retried) return false;
    img.dataset.retried = '1';
    img.src = itemImageUrl(lower);
    return true;
}

function makeItemImage(name) {
    const img = document.createElement('img');
    img.src = itemImageUrl(name);
    img.alt = name;
    img.onerror = function () {
        if (!retryItemImageLowercase(this, name)) this.classList.add('img-error');
    };
    return img;
}

function makeOccupiedSlot(cssClass, item) {
    const div = document.createElement('div');
    div.className = cssClass;
    div.dataset.name = item.name;
    div.dataset.label = item.label;
    div.dataset.count = item.count;
    div.dataset.slot = item.slot;

    const badge = document.createElement('span');
    badge.className = 'slot-count';
    badge.textContent = item.count;
    div.appendChild(badge);

    div.appendChild(makeItemImage(item.name));

    const labelEl = document.createElement('span');
    labelEl.className = 'slot-label';
    labelEl.textContent = item.label || item.name;
    div.appendChild(labelEl);

    return div;
}

function readSlotItems(gridEl) {
    return Array.from(gridEl.querySelectorAll('[data-slot]'), el => ({
        slot: parseInt(el.dataset.slot, 10) || 0,
        name: el.dataset.name || '',
        label: el.dataset.label || '',
        count: parseInt(el.dataset.count, 10) || 0,
    }));
}

/**
 * Rebuilds the server-rendered items of `gridEl` as a slot grid with at least `minSlots` slots, empty
 * slots in between. Items without slot numbers are listed as they come. Returns the number of items.
 */
function buildSlotGrid(gridEl, cssClass, minSlots) {
    if (!gridEl) return 0;

    const rawItems = readSlotItems(gridEl);
    gridEl.innerHTML = '';

    if (!rawItems.some(i => i.slot > 0)) {
        rawItems.forEach(item => gridEl.appendChild(makeOccupiedSlot(cssClass, item)));
        return rawItems.length;
    }

    const slotMap = {};
    let maxSlot = minSlots;
    rawItems.forEach(item => {
        if (item.slot > 0) {
            slotMap[item.slot] = item;
            if (item.slot > maxSlot) maxSlot = item.slot;
        }
    });

    for (let i = 1; i <= maxSlot; i++) {
        const item = slotMap[i];
        if (item) {
            gridEl.appendChild(makeOccupiedSlot(cssClass, item));
        } else {
            const div = document.createElement('div');
            div.className = cssClass + ' empty';
            div.dataset.slot = i;
            gridEl.appendChild(div);
        }
    }
    return rawItems.length;
}

function switchTab(name, btn) {
    document.querySelectorAll('.tab-panel').forEach(p => p.classList.remove('active'));
    document.querySelectorAll('.tab-btn').forEach(b => b.classList.remove('active'));
    const panel = document.getElementById('tab-' + name);
    if (panel) panel.classList.add('active');
    if (btn) btn.classList.add('active');
}

/** Opens one vehicle detail row and closes all others; a second click closes it again. */
function toggleVeh(idx) {
    const row = document.getElementById('veh-' + idx);
    const arr = document.getElementById('a-' + idx);
    if (!row) return;
    const isOpen = row.classList.contains('open');
    document.querySelectorAll('.veh-expand-row').forEach(r => r.classList.remove('open'));
    document.querySelectorAll('.expand-arrow').forEach(a => a.classList.remove('open'));
    if (!isOpen) {
        row.classList.add('open');
        if (arr) arr.classList.add('open');
    }
}

// toggleVeh closes the other rows, so every button's state is announced again.
function syncVehicleToggles() {
    document.querySelectorAll('[data-veh-toggle]').forEach(b => {
        const panel = document.getElementById('veh-' + b.dataset.vehToggle);
        b.setAttribute('aria-expanded', panel && panel.classList.contains('open') ? 'true' : 'false');
    });
}

/* One listener for the button in the first cell and the row: with one each, a click on the button
   would toggle twice. Links, buttons and forms inside the row (plate link, park button) do not toggle. */
document.addEventListener('click', function (e) {
    const btn = e.target.closest('[data-veh-toggle]');
    const row = btn ? null : e.target.closest('[data-veh-row]');
    const control = row ? e.target.closest('a, button, form') : null;
    if (control && row.contains(control)) return;
    if (!btn && !row) return;
    toggleVeh(btn ? btn.dataset.vehToggle : row.dataset.vehRow);
    syncVehicleToggles();
});

/** Filters the inventory grid by item name or label and updates the item count. */
function filterInv(inp) {
    const q = inp.value.toLowerCase().trim();
    let cnt = 0;
    document.querySelectorAll('#invGrid .inv-slot').forEach(s => {
        const isEmpty = s.classList.contains('empty');
        if (!q) {
            s.classList.remove('hidden');
            if (!isEmpty) cnt++;
        } else if (isEmpty) {
            s.classList.add('hidden');
        } else {
            // data-name keeps the stored spelling (weapons upper case), so compare in lower case here
            const match = (s.dataset.name && s.dataset.name.toLowerCase().includes(q))
                       || (s.dataset.label && s.dataset.label.toLowerCase().includes(q));
            s.classList.toggle('hidden', !match);
            if (match) cnt++;
        }
    });
    const meta = document.getElementById('invMeta');
    if (meta) meta.textContent = TEI18n.t('js.fivem.inv.items', cnt);
}

// Registered here although the file is shared: all three pages have the search field and none
// registers the name itself.
TEActions.register({
    filterInv(el) { filterInv(el); },
});
