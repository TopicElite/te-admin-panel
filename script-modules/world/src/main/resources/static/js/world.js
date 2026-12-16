/**
 * Welt (/fivem/world) — te_world: Blips, NPCs, Fahrstühle, Bevölkerung (zweiter Block unten).
 * - Dialoge zum Anlegen/Bearbeiten, Vorbelegung aus data-* der Knöpfe
 * - Positionen als X/Y/Z-Felder; ein vector3/vector4 im X-Feld (data-coord-paste) wird verteilt
 * - Blip: Symbol- und Farbauswahl (blip-sprites.js, wie jobs.js)
 * - NPC: Ped-Auswahl mit Bildern (ped-models.js = Liste aus te_staff), Modell bleibt frei tippbar
 * - Fahrstuhl: Etagen als Zeilen, sortierbar per Griff ⠿ (wie die Job-Ränge) oder ↑/↓;
 *   beim Absenden als JSON nach floorsJson
 * Voraussetzung: modal.js (openModal), blip-sprites.js, ped-models.js.
 */
(function () {
    'use strict';

    var Sprites = window.BlipSprites;
    var Peds = window.PedModels || [];
    var MODALS = { blips: 'blipModal', npcs: 'npcModal', elevators: 'elevatorModal' };
    var TITLES = {
        blips: [TEI18n.t('js.world.blip.new'), TEI18n.t('js.world.blip.edit')],
        npcs: [TEI18n.t('js.world.npc.new'), TEI18n.t('js.world.npc.edit')],
        elevators: [TEI18n.t('js.world.elevator.new'), TEI18n.t('js.world.elevator.edit')],
    };

    function esc(v) {
        return String(v == null ? '' : v).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }
    function round(v, d) { var n = Number(v); return isFinite(n) ? String(Math.round(n * Math.pow(10, d)) / Math.pow(10, d)) : ''; }

    function paintIcon(icon, id, hex) {
        if (!icon || !Sprites) return;
        icon.setAttribute('style', Sprites.vars(id) + ';--blip-color:' + (hex || '#ffffff'));
        icon.classList.toggle('is-unknown', !Sprites.has(id));
    }

    // Symbole in der Blip-Tabelle
    document.querySelectorAll('.world-sprite').forEach(function (el) {
        paintIcon(el.querySelector('.blip-icon'), el.dataset.sprite, el.dataset.hex);
        var name = Sprites && Sprites.name(el.dataset.sprite);
        if (name) el.title = TEI18n.t('js.world.sprite-title', name, el.dataset.sprite);
    });

    // ── vector3/vector4 einfügen → auf X/Y/Z(/Richtung) verteilen ──────
    // Greift an jedem Feld mit data-coord-paste (X-Feld der Dialoge, X-Feld je Etage). Die
    // Geschwister findet es über den Namen bzw. data-c im selben Formular/derselben Zeile.
    document.addEventListener('paste', function (e) {
        var x = e.target.closest && e.target.closest('[data-coord-paste]');
        if (!x) return;
        var text = (e.clipboardData || window.clipboardData).getData('text') || '';
        var nums = text.replace(/vec(tor)?[34]/gi, ' ').match(/-?\d+(?:\.\d+)?/g);
        if (!nums || nums.length < 3) return;
        e.preventDefault();
        var row = x.closest('.world-floor');
        var scope = row || x.closest('form');
        function put(sel, v) { var f = scope.querySelector(sel); if (f && v != null) f.value = round(v, 2); }
        if (row) {
            put('[data-c="x"]', nums[0]); put('[data-c="y"]', nums[1]); put('[data-c="z"]', nums[2]);
            if (nums[3] != null) { var h = scope.querySelector('[data-c="heading"]'); if (h) h.value = round(nums[3], 1); }
        } else {
            put('[name="x"]', nums[0]); put('[name="y"]', nums[1]); put('[name="z"]', nums[2]);
            if (nums[3] != null) { var hh = scope.querySelector('[name="heading"]'); if (hh) hh.value = round(nums[3], 1); }
        }
    });

    // ── Dialog füllen ─────────────────────────────────────────────────
    function field(form, name) { return form.querySelector('[name="' + name + '"]'); }
    function set(form, name, value) { var f = field(form, name); if (f) f.value = value == null ? '' : value; }
    function check(form, name, on) { var f = field(form, name); if (f) f.checked = !!on; }

    function open(kind, d) {
        var modal = document.getElementById(MODALS[kind]);
        if (!modal) return;
        var form = modal.querySelector('form');
        var edit = d && d.id;
        modal.querySelector('[data-world-title]').textContent = TITLES[kind][edit ? 1 : 0];
        form.reset();
        set(form, 'id', edit ? d.id : '');
        if (kind !== 'elevators') {
            set(form, 'x', edit ? round(d.x, 2) : '');
            set(form, 'y', edit ? round(d.y, 2) : '');
            set(form, 'z', edit ? round(d.z, 2) : '');
        }
        if (kind === 'blips') {
            set(form, 'title', edit ? d.title : '');
            set(form, 'sprite', edit ? d.sprite : 1);
            set(form, 'colour', edit ? d.colour : 0);
            set(form, 'scale', edit ? d.scale : 0.8);
            check(form, 'shortRange', edit ? d.shortRange === 'true' : true);
            check(form, 'enabled', edit ? d.enabled === 'true' : true);
            syncBlip();
            closeBlipPickers();
        } else if (kind === 'npcs') {
            set(form, 'label', edit ? d.label : '');
            set(form, 'model', edit ? d.model : '');
            set(form, 'heading', edit ? d.heading : 0);
            set(form, 'scenario', edit ? d.scenario : '');
            check(form, 'enabled', edit ? d.enabled === 'true' : true);
            syncPed();
            closePedPicker();
        } else {
            set(form, 'name', edit ? d.name : '');
            check(form, 'direct', edit ? d.direct === 'true' : false);
            check(form, 'enabled', edit ? d.enabled === 'true' : true);
            var floors = [];
            try { floors = edit ? JSON.parse(d.floors || '[]') : []; } catch (err) { floors = []; }
            renderFloors(floors.length ? floors : [{}, {}]);
        }
        openModal(MODALS[kind]);
        var first = form.querySelector('input:not([type=hidden]), textarea');
        if (first) setTimeout(function () { first.focus(); }, 50);
    }

    document.addEventListener('click', function (e) {
        var nb = e.target.closest('[data-world-new]');
        if (nb) { open(nb.getAttribute('data-world-new')); return; }
        var eb = e.target.closest('[data-world-edit]');
        if (eb) open(eb.dataset.worldEdit, eb.dataset);
    });

    // ── Blip-Dialog: Symbol + Farbe ───────────────────────────────────
    var blipForm = document.querySelector('#blipModal form');
    var spriteBtn, colourBtn, spriteBox, colourBox, spriteGrid, spriteSearch;
    if (blipForm) {
        spriteBtn = blipForm.querySelector('[data-world-sprite]');
        colourBtn = blipForm.querySelector('[data-world-colour]');
        spriteBox = blipForm.querySelector('[data-world-sprite-grid]');
        colourBox = blipForm.querySelector('[data-world-colour-grid]');
        spriteGrid = spriteBox.querySelector('.blip-sprite-grid');
        spriteSearch = spriteBox.querySelector('input[type=search]');
    }

    function colourHex() {
        var sw = colourBox.querySelector('[data-id="' + field(blipForm, 'colour').value + '"]');
        return sw ? sw.dataset.hex : '#ffffff';
    }
    function syncBlip() {
        if (!blipForm) return;
        var id = field(blipForm, 'sprite').value;
        paintIcon(spriteBtn.querySelector('.blip-icon'), id, colourHex());
        spriteBtn.querySelector('.blip-sprite-nr').textContent = id;
        var name = Sprites && Sprites.name(id);
        spriteBtn.title = name ? TEI18n.t('js.world.sprite-title', name, id) : TEI18n.t('js.world.sprite-number', id);
        var sw = colourBox.querySelector('[data-id="' + field(blipForm, 'colour').value + '"]');
        colourBtn.querySelector('.blip-swatch').style.background = sw ? sw.dataset.hex : '';
        colourBtn.querySelector('.blip-color-name').textContent = sw ? sw.dataset.name : TEI18n.t('js.world.colour-number', field(blipForm, 'colour').value);
    }
    function closeBlipPickers() {
        if (!blipForm) return;
        spriteBox.hidden = true; colourBox.hidden = true;
        spriteBtn.setAttribute('aria-expanded', 'false'); colourBtn.setAttribute('aria-expanded', 'false');
    }
    function filterSprites() {
        var q = spriteSearch.value.trim().toLowerCase();
        spriteGrid.querySelectorAll('.blip-sprite-opt').forEach(function (o) {
            o.hidden = !!q && o.dataset.id !== q && o.dataset.name.indexOf(q) < 0;
        });
    }

    if (blipForm) {
        spriteBtn.addEventListener('click', function () {
            var opening = spriteBox.hidden;
            closeBlipPickers();
            if (!opening || !Sprites) return;
            if (!spriteGrid.firstChild) {
                spriteGrid.innerHTML = Sprites.list.map(function (s) {
                    return '<button type="button" class="blip-sprite-opt" data-id="' + s[0] + '" data-name="' + s[1] + '"' +
                        ' title="' + esc(TEI18n.t('js.world.sprite-title', s[1], s[0])) + '" aria-label="' + s[1] + ' (' + s[0] + ')">' +
                        '<span class="blip-icon" aria-hidden="true" style="' + Sprites.vars(s[0]) + '"></span>' +
                        '<span class="te-num">' + s[0] + '</span></button>';
                }).join('');
            }
            spriteGrid.style.setProperty('--blip-color', colourHex());
            spriteGrid.querySelectorAll('[aria-pressed]').forEach(function (o) { o.removeAttribute('aria-pressed'); });
            var sel = spriteGrid.querySelector('[data-id="' + field(blipForm, 'sprite').value + '"]');
            if (sel) sel.setAttribute('aria-pressed', 'true');
            spriteSearch.value = '';
            filterSprites();
            spriteBox.hidden = false;
            spriteBtn.setAttribute('aria-expanded', 'true');
            if (sel) sel.scrollIntoView({ block: 'center' });
            spriteSearch.focus();
        });
        spriteSearch.addEventListener('input', filterSprites);
        spriteGrid.addEventListener('click', function (e) {
            var o = e.target.closest('.blip-sprite-opt');
            if (!o) return;
            field(blipForm, 'sprite').value = o.dataset.id;
            syncBlip(); closeBlipPickers(); spriteBtn.focus();
        });
        colourBtn.addEventListener('click', function () {
            var opening = colourBox.hidden;
            closeBlipPickers();
            if (!opening) return;
            colourBox.hidden = false;
            colourBtn.setAttribute('aria-expanded', 'true');
        });
        colourBox.addEventListener('click', function (e) {
            var sw = e.target.closest('.blip-palette-swatch');
            if (!sw) return;
            field(blipForm, 'colour').value = sw.dataset.id;
            syncBlip(); closeBlipPickers(); colourBtn.focus();
        });
    }

    // ── NPC-Dialog: Ped-Auswahl ───────────────────────────────────────
    var npcForm = document.querySelector('#npcModal form');
    var pedBtn, pedBox, pedGrid, pedSearch, pedImg;
    if (npcForm) {
        pedBtn = npcForm.querySelector('[data-world-ped]');
        pedBox = npcForm.querySelector('[data-world-ped-grid]');
        pedGrid = pedBox.querySelector('.world-ped-grid');
        pedSearch = pedBox.querySelector('input[type=search]');
        pedImg = npcForm.querySelector('[data-world-ped-img]');
    }
    function pedImgUrl(model) { return 'https://docs.fivem.net/peds/' + encodeURIComponent(model) + '.webp'; }
    function syncPed() {
        if (!npcForm) return;
        var m = field(npcForm, 'model').value.trim();
        if (!m) { pedImg.hidden = true; return; }
        pedImg.hidden = false;
        pedImg.style.visibility = 'visible';
        pedImg.src = pedImgUrl(m);
    }
    function closePedPicker() {
        if (!npcForm) return;
        pedBox.hidden = true;
        pedBtn.setAttribute('aria-expanded', 'false');
    }
    var PED_LIMIT = 120;   // Bilder kommen aus dem Netz: nicht 860 auf einmal laden
    function renderPeds() {
        var q = pedSearch.value.trim().toLowerCase();
        var cur = field(npcForm, 'model').value.trim();
        var list = Peds.filter(function (p) {
            return !q || p[0].toLowerCase().indexOf(q) >= 0 || p[1].toLowerCase().indexOf(q) >= 0;
        });
        var more = list.length - PED_LIMIT;
        pedGrid.innerHTML = list.slice(0, PED_LIMIT).map(function (p) {
            return '<button type="button" class="world-ped-opt" data-model="' + esc(p[0]) + '" title="' + esc(p[0]) + '"' +
                (p[0] === cur ? ' aria-pressed="true"' : '') + '>' +
                '<img loading="lazy" alt="" src="' + pedImgUrl(p[0]) + '">' +
                '<span class="world-ped-name">' + esc(p[1]) + '</span><span class="world-ped-model te-num">' + esc(p[0]) + '</span></button>';
        }).join('') + (more > 0 ? '<p class="text-hint world-ped-more">' + esc(TEI18n.t('js.world.peds.more', more)) + '</p>' : '') +
            (list.length === 0 ? '<p class="text-hint world-ped-more">' + esc(TEI18n.t('js.world.peds.none')) + '</p>' : '');
    }
    // Fehlende Ped-Bilder ausblenden: ein Listener in der Capture-Phase statt onerror= je Bild (CSP)
    if (pedGrid) {
        pedGrid.addEventListener('error', function (e) {
            if (e.target.tagName === 'IMG') e.target.style.visibility = 'hidden';
        }, true);
    }
    if (npcForm) {
        pedImg.addEventListener('error', function () { pedImg.style.visibility = 'hidden'; });
        field(npcForm, 'model').addEventListener('input', syncPed);
        pedBtn.addEventListener('click', function () {
            var opening = pedBox.hidden;
            closePedPicker();
            if (!opening) return;
            pedSearch.value = '';
            renderPeds();
            pedBox.hidden = false;
            pedBtn.setAttribute('aria-expanded', 'true');
            pedSearch.focus();
        });
        pedSearch.addEventListener('input', renderPeds);
        pedGrid.addEventListener('click', function (e) {
            var o = e.target.closest('.world-ped-opt');
            if (!o) return;
            field(npcForm, 'model').value = o.dataset.model;
            syncPed(); closePedPicker(); pedBtn.focus();
        });
    }

    // ── Fahrstuhl-Dialog: Etagen-Zeilen ───────────────────────────────
    // Je Etage eine Zeile (Griff, Bezeichnung, X/Y/Z, Knöpfe). Beschreibung, Jobsperre und
    // „Nur Ankunft" liegen hinter „Optionen" und klappen nur auf, wenn etwas gesetzt ist.
    var elevForm = document.querySelector('[data-world-elevator-form]');
    var floorBody = elevForm && elevForm.querySelector('[data-world-floors]');

    function optCount(row) {
        var n = 0;
        if (row.querySelector('[data-c="description"]').value.trim()) n++;
        if (row.querySelector('[data-c="jobs"]').value.trim()) n++;
        if (row.querySelector('[data-c="arrivalOnly"]').checked) n++;
        return n;
    }
    function syncOpts(row) {
        var n = optCount(row);
        row.querySelector('[data-floor-opts]').textContent = n ? TEI18n.t('js.world.floor.options-count', n) : TEI18n.t('js.world.floor.options');
    }

    function floorRow(f) {
        f = f || {};
        var row = document.createElement('div');
        row.className = 'world-floor';
        var num = function (c, v, d, extra) {
            return '<input class="form-input te-num" type="number" step="0.01" data-c="' + c + '"' + (extra || '') +
                ' aria-label="' + esc(TEI18n.t('js.world.floor.coord', c.toUpperCase())) + '" value="' + esc(v != null ? round(v, d) : '') + '">';
        };
        row.innerHTML =
            '<div class="world-floor-grid">' +
            '<span class="job-grade-handle" data-floor-handle title="' + esc(TEI18n.t('js.world.floor.drag')) + '" aria-hidden="true">⠿</span>' +
            '<input class="form-input" data-c="label" maxlength="60" placeholder="' + esc(TEI18n.t('js.world.floor.label.placeholder')) + '"' +
            ' aria-label="' + esc(TEI18n.t('js.world.floor.label')) + '" value="' + esc(f.label) + '">' +
            num('x', f.x, 2, ' data-coord-paste') + num('y', f.y, 2) + num('z', f.z, 2) +
            '<input type="hidden" data-c="heading" value="' + esc(f.heading != null ? round(f.heading, 1) : 0) + '">' +
            '<div class="world-floor-actions">' +
            '<button type="button" class="btn btn-sm world-floor-opts" data-floor-opts aria-expanded="false">' + esc(TEI18n.t('js.world.floor.options')) + '</button>' +
            '<button type="button" class="btn btn-sm" data-floor-move="-1" aria-label="' + esc(TEI18n.t('js.world.floor.up')) + '">↑</button>' +
            '<button type="button" class="btn btn-sm" data-floor-move="1" aria-label="' + esc(TEI18n.t('js.world.floor.down')) + '">↓</button>' +
            '<button type="button" class="btn btn-sm" data-floor-remove aria-label="' + esc(TEI18n.t('js.world.floor.remove')) + '">✕</button>' +
            '</div></div>' +
            '<div class="world-floor-extra" data-floor-extra hidden>' +
            '<label class="world-floor-field"><span class="t-meta t-muted">' + esc(TEI18n.t('js.world.floor.description')) + '</span>' +
            '<input class="form-input" data-c="description" maxlength="100" placeholder="' + esc(TEI18n.t('js.world.floor.description.placeholder')) + '" value="' + esc(f.description) + '"></label>' +
            '<label class="world-floor-field"><span class="t-meta t-muted">' + esc(TEI18n.t('js.world.floor.jobs')) + '</span>' +
            '<input class="form-input" data-c="jobs" maxlength="300" placeholder="' + esc(TEI18n.t('js.world.floor.jobs.placeholder')) + '" value="' + esc(f.jobs) + '"></label>' +
            '<label class="world-floor-check t-body"><input type="checkbox" data-c="arrivalOnly"' + (f.arrivalOnly ? ' checked' : '') + '> ' + esc(TEI18n.t('js.world.floor.arrival-only')) + '</label>' +
            '</div>';
        syncOpts(row);
        if (optCount(row)) toggleOpts(row, true);
        return row;
    }
    function toggleOpts(row, open) {
        var btn = row.querySelector('[data-floor-opts]');
        var extra = row.querySelector('[data-floor-extra]');
        if (open == null) open = extra.hidden;
        extra.hidden = !open;
        btn.setAttribute('aria-expanded', open ? 'true' : 'false');
    }
    function renderFloors(list) {
        floorBody.innerHTML = '';
        list.forEach(function (f) { floorBody.appendChild(floorRow(f)); });
    }

    if (elevForm) {
        elevForm.querySelector('[data-world-floor-add]').addEventListener('click', function () {
            var row = floorRow({});
            floorBody.appendChild(row);
            row.querySelector('[data-c="label"]').focus();
        });
        floorBody.addEventListener('click', function (e) {
            var opts = e.target.closest('[data-floor-opts]');
            if (opts) {
                var r = opts.closest('.world-floor');
                toggleOpts(r);
                if (!r.querySelector('[data-floor-extra]').hidden) r.querySelector('[data-c="description"]').focus();
                return;
            }
            var mv = e.target.closest('[data-floor-move]');
            if (mv) {
                var row = mv.closest('.world-floor');
                if (mv.dataset.floorMove === '-1' && row.previousElementSibling) floorBody.insertBefore(row, row.previousElementSibling);
                if (mv.dataset.floorMove === '1' && row.nextElementSibling) floorBody.insertBefore(row.nextElementSibling, row);
                mv.focus();
                return;
            }
            var rm = e.target.closest('[data-floor-remove]');
            if (rm) rm.closest('.world-floor').remove();
        });
        floorBody.addEventListener('input', function (e) {
            if (e.target.closest('[data-floor-extra]')) syncOpts(e.target.closest('.world-floor'));
        });
        floorBody.addEventListener('change', function (e) {
            if (e.target.closest('[data-floor-extra]')) syncOpts(e.target.closest('.world-floor'));
        });

        // Ziehen wie bei den Job-Rängen: nur der Griff macht die Zeile ziehbar,
        // sonst nähme jeder Klick ins Feld die ganze Zeile mit.
        var dragging = null;
        floorBody.addEventListener('mousedown', function (e) {
            var h = e.target.closest('[data-floor-handle]');
            if (h) h.closest('.world-floor').draggable = true;
        });
        floorBody.addEventListener('mouseup', function (e) {
            var row = e.target.closest('.world-floor');
            if (row && !dragging) row.draggable = false;
        });
        floorBody.addEventListener('dragstart', function (e) {
            dragging = e.target.closest('.world-floor');
            if (!dragging) return;
            dragging.classList.add('is-dragging');
            e.dataTransfer.effectAllowed = 'move';
            e.dataTransfer.setData('text/plain', '');
        });
        floorBody.addEventListener('dragover', function (e) {
            if (!dragging) return;
            e.preventDefault();
            var over = e.target.closest('.world-floor');
            if (!over || over === dragging) return;
            var r = over.getBoundingClientRect();
            floorBody.insertBefore(dragging, (e.clientY - r.top) > r.height / 2 ? over.nextElementSibling : over);
        });
        floorBody.addEventListener('drop', function (e) { if (dragging) e.preventDefault(); });
        floorBody.addEventListener('dragend', function () {
            if (!dragging) return;
            dragging.classList.remove('is-dragging');
            dragging.draggable = false;
            dragging = null;
        });

        // Absenden: Zeilen → JSON. Ganz leere Zeilen fallen weg; halbe meldet der Server mit Etagennummer.
        elevForm.addEventListener('submit', function () {
            var floors = [];
            floorBody.querySelectorAll('.world-floor').forEach(function (row) {
                function v(c) { var el = row.querySelector('[data-c="' + c + '"]'); return el ? el.value.trim() : ''; }
                if (!v('label') && !v('x') && !v('y') && !v('z')) return;
                floors.push({ label: v('label'), x: v('x'), y: v('y'), z: v('z'), heading: v('heading') || '0',
                    description: v('description'), jobs: v('jobs'),
                    arrivalOnly: row.querySelector('[data-c="arrivalOnly"]').checked });
            });
            field(elevForm, 'floorsJson').value = JSON.stringify(floors);
        });
    }
})();

/**
 * Bevölkerung (Reiter „Bevölkerung“): Regler und Zahlenfeld je Wert halten sich gegenseitig,
 * Stufen-Knöpfe setzen einen Wert, darunter steht in Worten, was er ungefähr bewirkt.
 * Die Texte sind Erfahrungswerte für die Stadt; auf dem Land ist bei gleichem Wert weniger los.
 */
(function () {
    'use strict';

    var form = document.querySelector('[data-world-population]');
    if (!form) return;

    var SAY = {
        peds: [
            [0, TEI18n.t('js.world.pop.peds.0')],
            [9, TEI18n.t('js.world.pop.peds.9')],
            [24, TEI18n.t('js.world.pop.peds.24')],
            [49, TEI18n.t('js.world.pop.peds.49')],
            [79, TEI18n.t('js.world.pop.peds.79')],
            [100, TEI18n.t('js.world.pop.peds.100')],
            [150, TEI18n.t('js.world.pop.peds.150')],
        ],
        traffic: [
            [0, TEI18n.t('js.world.pop.traffic.0')],
            [9, TEI18n.t('js.world.pop.traffic.9')],
            [24, TEI18n.t('js.world.pop.traffic.24')],
            [49, TEI18n.t('js.world.pop.traffic.49')],
            [79, TEI18n.t('js.world.pop.traffic.79')],
            [100, TEI18n.t('js.world.pop.traffic.100')],
            [150, TEI18n.t('js.world.pop.traffic.150')],
        ],
        parked: [
            [0, TEI18n.t('js.world.pop.parked.0')],
            [24, TEI18n.t('js.world.pop.parked.24')],
            [49, TEI18n.t('js.world.pop.parked.49')],
            [100, TEI18n.t('js.world.pop.parked.100')],
            [150, TEI18n.t('js.world.pop.parked.150')],
        ],
        scenario: [
            [0, TEI18n.t('js.world.pop.scenario.0')],
            [24, TEI18n.t('js.world.pop.scenario.24')],
            [49, TEI18n.t('js.world.pop.scenario.49')],
            [100, TEI18n.t('js.world.pop.scenario.100')],
            [150, TEI18n.t('js.world.pop.scenario.150')],
        ],
    };
    var DEFAULTS = { peds: 0, traffic: 0, parked: 0, scenario: 0 };
    var MAX = 150;

    function clamp(v) {
        v = Math.round(Number(v));
        if (!isFinite(v)) return 0;
        return Math.min(MAX, Math.max(0, v));
    }

    function say(key, v) {
        var list = SAY[key] || [];
        for (var i = 0; i < list.length; i++) if (v <= list[i][0]) return list[i][1];
        return '';
    }

    function value(key) {
        var n = form.querySelector('[data-pop-num="' + key + '"]');
        return n ? clamp(n.value) : 0;
    }

    function load() {
        var el = form.querySelector('[data-pop-load]');
        if (!el) return;
        var m = Math.max(value('peds'), value('traffic'));
        el.textContent = m <= 30 ? TEI18n.t('js.world.pop.load.low')
            : m <= 70 ? TEI18n.t('js.world.pop.load.medium')
            : m <= 100 ? TEI18n.t('js.world.pop.load.high')
            : TEI18n.t('js.world.pop.load.very-high');
    }

    function set(key, v, from) {
        v = clamp(v);
        var r = form.querySelector('[data-pop-range="' + key + '"]');
        var n = form.querySelector('[data-pop-num="' + key + '"]');
        if (r && from !== r) r.value = v;
        if (n && from !== n) n.value = v;
        var s = form.querySelector('[data-pop-say="' + key + '"]');
        if (s) s.textContent = '≈ ' + say(key, v);
        form.querySelectorAll('[data-pop-set="' + key + '"]').forEach(function (b) {
            b.setAttribute('aria-pressed', String(Number(b.getAttribute('data-value')) === v));
        });
        load();
    }

    Object.keys(SAY).forEach(function (key) {
        var r = form.querySelector('[data-pop-range="' + key + '"]');
        var n = form.querySelector('[data-pop-num="' + key + '"]');
        if (r) r.addEventListener('input', function () { set(key, r.value, r); });
        if (n) {
            n.addEventListener('input', function () { if (n.value !== '') set(key, n.value, n); });
            n.addEventListener('change', function () { set(key, n.value); });
        }
        set(key, value(key));
    });

    form.addEventListener('click', function (e) {
        var b = e.target.closest('[data-pop-set]');
        if (b) { set(b.getAttribute('data-pop-set'), b.getAttribute('data-value')); return; }
        if (e.target.closest('[data-pop-defaults]')) {
            Object.keys(DEFAULTS).forEach(function (k) { set(k, DEFAULTS[k]); });
            form.querySelectorAll('input[type="checkbox"]').forEach(function (c) { c.checked = false; });
        }
    });
})();
