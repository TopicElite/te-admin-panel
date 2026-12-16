// Item-Bilder: Adresse der in den Einstellungen gewählten Quelle (ItemImages, endet auf /), vom Template
// als window.ITEM_IMAGE_BASE gesetzt; ohne Vorspann die eigene Route des Panels (ItemImageController).
const ITEM_BASE_URL = window.ITEM_IMAGE_BASE || '/item-images/';
// `?v=` aus ItemImageVersionService: Bilder werden unter gleichem Namen ersetzt, eine neue
// Adresse umgeht die alte Browser-Kopie. Fehlt der Wert (Seite ohne Vorspann), bleibt es beim Namen.
const ITEM_IMAGE_QUERY = window.ITEM_IMAGE_VERSION ? '?v=' + window.ITEM_IMAGE_VERSION : '';
const STORAGE_MIN_SLOTS = 10;

/*
 * Wie in fivem-char-shared.js: der Bildserver ist case-sensitiv und kennt Waffen nur in
 * GROSSschreibung (`WEAPON_PISTOL.png`), normale Items nur klein. Der Name wird deshalb
 * unverändert angefragt, mit einmaligem Rückfall auf Kleinschreibung.
 */
function makeItemImage(name) {
    const img = document.createElement('img');
    img.src = ITEM_BASE_URL + encodeURIComponent(name) + '.png' + ITEM_IMAGE_QUERY;
    img.alt = name;
    img.onerror = function () {
        const klein = (name || '').toLowerCase();
        if (klein !== name && !this.dataset.retried) {
            this.dataset.retried = '1';
            this.src = ITEM_BASE_URL + encodeURIComponent(klein) + '.png' + ITEM_IMAGE_QUERY;
            return;
        }
        this.classList.add('img-error');
    };
    return img;
}

function makeOccupiedSlot(item) {
    const div = document.createElement('div');
    div.className = 'inv-slot';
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

function buildSlotGrid(gridEl, minSlots) {
    if (!gridEl) return;

    const rawItems = [];
    gridEl.querySelectorAll('[data-slot]').forEach(el => {
        rawItems.push({
            slot: parseInt(el.dataset.slot, 10) || 0,
            name: el.dataset.name || '',
            label: el.dataset.label || '',
            count: parseInt(el.dataset.count, 10) || 0,
        });
    });

    const hasValidSlots = rawItems.some(i => i.slot > 0);
    gridEl.innerHTML = '';

    if (!hasValidSlots) {
        rawItems.forEach(item => gridEl.appendChild(makeOccupiedSlot(item)));
        return;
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
            gridEl.appendChild(makeOccupiedSlot(item));
        } else {
            const div = document.createElement('div');
            div.className = 'inv-slot empty';
            div.dataset.slot = i;
            gridEl.appendChild(div);
        }
    }
}

function initVehicleItemRemove() {
    const cfg = document.getElementById('vehConfig');
    if (!cfg) return;
    const canRemove = cfg.dataset.canRemoveItem === 'true';
    const allowedState = cfg.dataset.stored === 'true' || cfg.dataset.towed === 'true';
    if (!canRemove || !allowedState) return;

    ['veh-glovebox', 'veh-trunk'].forEach(gridId => {
        const grid = document.getElementById(gridId);
        if (!grid) return;
        const type = gridId === 'veh-glovebox' ? 'glovebox' : 'trunk';
        grid.querySelectorAll('.inv-slot:not(.empty)').forEach(slot => {
            slot.style.cursor = 'pointer';
            slot.title = TEI18n.t('js.fivem.inv.click-to-remove');
            slot.addEventListener('click', () => openVehItemRemoveModal(
                parseInt(slot.dataset.slot, 10),
                slot.dataset.name,
                slot.dataset.label,
                parseInt(slot.dataset.count, 10),
                type
            ));
        });
    });
}

function openVehItemRemoveModal(slot, name, label, count, type) {
    document.getElementById('removeVehItemSlot').value = slot;
    document.getElementById('removeVehItemType').value = type;
    document.getElementById('removeVehItemCount').value = count;
    document.getElementById('removeVehItemCount').max = count;
    const typeLabel = TEI18n.t(type === 'glovebox' ? 'js.fivem.vehicle.glovebox' : 'js.fivem.vehicle.trunk');
    document.getElementById('removeVehItemLabel').textContent =
        TEI18n.t('js.fivem.vehicle.remove-label', label, name, typeLabel, String(slot), String(count));
    openModal('removeVehItemModal');
}

// ─── Kennzeichen ändern ──────────────────────────────────────────────────────
// Die Live-Prüfung ist Komfort: verbindlich prüft der Server beim Absenden noch einmal
// (Format, Vergabe, „Fahrzeug muss eingeparkt sein"). Ein deaktivierter Knopf hält niemanden
// auf, der direkt postet — die Sperre sitzt in FiveMVehiclePlateService.
const PLATE_CHECK_DEBOUNCE_MS = 250;

let plateCheckTimer = null;
let plateScanLoaded = false;

function plateBaseUrl() {
    const cfg = document.getElementById('vehConfig');
    if (!cfg) return null;
    return '/fivem/vehicle/' + encodeURIComponent(cfg.dataset.plate) + '/plate';
}

function openPlateModal() {
    const input = document.getElementById('newPlateInput');
    if (input) {
        input.value = '';
        setPlateCheckState(null, TEI18n.t('js.fivem.plate.hint'));
    }
    if (!plateScanLoaded) loadPlateScan();
    openModal('plateModal');
    if (input) input.focus();
}

/** `ok = null` = neutraler Hinweis, sonst grün/rot; der Submit-Knopf folgt dem Zustand. */
function setPlateCheckState(ok, message) {
    const msg = document.getElementById('plateCheckMsg');
    const submit = document.getElementById('plateSubmit');
    if (msg) {
        msg.textContent = message;
        msg.style.color = ok === null ? '' : (ok ? 'var(--accent-green)' : 'var(--danger)');
    }
    if (submit) submit.disabled = ok !== true;
}

function initPlateCheck() {
    const input = document.getElementById('newPlateInput');
    if (!input) return;
    input.addEventListener('input', function () {
        const value = input.value.trim();
        setPlateCheckState(null, TEI18n.t(value === '' ? 'js.fivem.plate.enter' : 'js.fivem.plate.checking'));
        clearTimeout(plateCheckTimer);
        if (value === '') return;
        plateCheckTimer = setTimeout(function () {
            const base = plateBaseUrl();
            if (!base) return;
            fetch(base + '/check?candidate=' + encodeURIComponent(value), { headers: { 'Accept': 'application/json' } })
                .then(r => r.ok ? r.json() : Promise.reject(r.status))
                .then(data => {
                    // Antwort verwerfen, wenn inzwischen weitergetippt wurde
                    if (input.value.trim() !== value) return;
                    setPlateCheckState(data.ok === true, data.message || '');
                })
                .catch(() => setPlateCheckState(false, TEI18n.t('js.fivem.plate.check-failed')));
        }, PLATE_CHECK_DEBOUNCE_MS);
    });
}

/** Fundstellen des aktuellen Kennzeichens — einmal je Seitenaufruf, beim ersten Öffnen. */
function loadPlateScan() {
    const box = document.getElementById('plateScanBox');
    const base = plateBaseUrl();
    if (!box || !base) return;
    plateScanLoaded = true;
    fetch(base + '/scan', { headers: { 'Accept': 'application/json' } })
        .then(r => r.ok ? r.json() : Promise.reject(r.status))
        .then(data => {
            box.textContent = '';
            if (!data.reachable) {
                box.textContent = data.error || TEI18n.t('js.fivem.db-unreachable');
                box.style.color = 'var(--danger)';
                plateScanLoaded = false; // beim nächsten Öffnen erneut versuchen
                return;
            }
            const head = document.createElement('div');
            head.textContent = TEI18n.t('js.fivem.plate.scan-summary', data.occurrences.length, data.totalRows, data.scannedColumns);
            head.style.marginBottom = '4px';
            box.appendChild(head);

            const list = document.createElement('ul');
            list.style.margin = '0';
            list.style.paddingLeft = '18px';
            data.occurrences.forEach(function (o) {
                const li = document.createElement('li');
                li.textContent = o.label + ' — ' + TEI18n.t(o.rows === 1 ? 'js.fivem.plate.row' : 'js.fivem.plate.rows', o.rows) +
                    (o.embedded ? ' ' + TEI18n.t('js.fivem.plate.embedded') : '') +
                    (o.rewritten === false ? ' ' + TEI18n.t('js.fivem.plate.kept') : '');
                list.appendChild(li);
            });
            box.appendChild(list);
        })
        .catch(() => {
            box.textContent = TEI18n.t('js.fivem.plate.scan-failed');
            box.style.color = 'var(--danger)';
            plateScanLoaded = false;
        });
}

// ─── Fahrzeug löschen ────────────────────────────────────────────────────────
// Die Vorschau zeigt jede Fundstelle des Kennzeichens; abwählbare (eigene Kennzeichen-Spalte in
// einer anderen Tabelle) tragen eine Checkbox. Abgewählt ⇒ hidden `keep`-Feld, die Zeile bleibt
// stehen. Verbindlich scannt und teilt der Server beim Absenden erneut ein
// (FiveMVehicleDeleteService) — ein `keep` für eine Pflicht-Fundstelle ignoriert er.
let deleteScanLoaded = false;

function openDeleteModal() {
    if (!deleteScanLoaded) loadDeleteScan();
    openModal('deleteVehModal');
}

function syncDeleteKeep() {
    const form = document.getElementById('deleteVehForm');
    if (!form) return;
    form.querySelectorAll('input[type="hidden"][name="keep"]').forEach(el => el.remove());
    form.querySelectorAll('input[data-delete-label]').forEach(function (cb) {
        if (cb.checked) return;
        const keep = document.createElement('input');
        keep.type = 'hidden';
        keep.name = 'keep';
        keep.value = cb.dataset.deleteLabel;
        form.appendChild(keep);
    });
}

function loadDeleteScan() {
    const box = document.getElementById('deleteScanBox');
    const submit = document.getElementById('deleteVehSubmit');
    const cfg = document.getElementById('vehConfig');
    if (!box || !cfg) return;
    deleteScanLoaded = true;
    fetch('/fivem/vehicle/' + encodeURIComponent(cfg.dataset.plate) + '/delete/scan', { headers: { 'Accept': 'application/json' } })
        .then(r => r.ok ? r.json() : Promise.reject(r.status))
        .then(data => {
            box.textContent = '';
            box.style.color = '';
            if (!data.reachable) {
                box.textContent = data.error || TEI18n.t('js.fivem.db-unreachable');
                box.style.color = 'var(--danger)';
                deleteScanLoaded = false; // beim nächsten Öffnen erneut versuchen
                return;
            }
            const groups = [
                ['FORCED', TEI18n.t('js.fivem.vehicle.delete.forced')],
                ['OPTIONAL', TEI18n.t('js.fivem.vehicle.delete.optional')],
                ['UNTOUCHED', TEI18n.t('js.fivem.vehicle.delete.untouched')],
            ];
            groups.forEach(function ([mode, title]) {
                const items = data.targets.filter(t => t.mode === mode);
                if (items.length === 0) return;
                const head = document.createElement('div');
                head.textContent = title;
                head.style.margin = '8px 0 4px';
                head.style.fontWeight = '600';
                box.appendChild(head);
                items.forEach(function (t) {
                    const rows = TEI18n.t(t.rows === 1 ? 'js.fivem.plate.row' : 'js.fivem.plate.rows', t.rows);
                    const line = document.createElement(mode === 'OPTIONAL' ? 'label' : 'div');
                    line.style.display = 'flex';
                    line.style.gap = '8px';
                    line.style.alignItems = 'center';
                    if (mode === 'OPTIONAL') {
                        const cb = document.createElement('input');
                        cb.type = 'checkbox';
                        // What the server keeps on a plate change starts unticked here.
                        cb.checked = !t.keptByDefault;
                        cb.dataset.deleteLabel = t.label;
                        cb.addEventListener('change', syncDeleteKeep);
                        line.appendChild(cb);
                    }
                    const text = document.createElement('span');
                    text.textContent = t.label + ' — ' + rows;
                    line.appendChild(text);
                    box.appendChild(line);
                });
            });
            syncDeleteKeep();
            if (submit) submit.disabled = false;
        })
        .catch(() => {
            box.textContent = TEI18n.t('js.fivem.plate.scan-failed');
            box.style.color = 'var(--danger)';
            deleteScanLoaded = false;
        });
}

// Knöpfe „Ändern" (Kennzeichen) und „Fahrzeug löschen" (data-action, actions.js)
TEActions.register({
    openPlateModal() { openPlateModal(); },
    openDeleteModal() { openDeleteModal(); },
});

document.addEventListener('DOMContentLoaded', function () {
    buildSlotGrid(document.getElementById('veh-glovebox'), STORAGE_MIN_SLOTS);
    buildSlotGrid(document.getElementById('veh-trunk'), STORAGE_MIN_SLOTS);
    initVehicleItemRemove();
    initPlateCheck();
});
