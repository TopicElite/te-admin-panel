/*
 * Jobs (/fivem/jobs, /fivem/jobs/{name}) — Liste, Ränge, Standort-Dialog. Texte: TEI18n, Schlüssel js.jobs.*.
 * Gemeinsame Datei für beide Seiten; jeder Teil prüft, ob sein Element da ist.
 */
(function () {
    // ── Liste: Sortierung + Suche ─────────────────────────────────────
    if (document.getElementById('jobTable')) {
        if (window.tableSortInit) tableSortInit('jobTable');
        var search = document.getElementById('jobSearch');
        if (search) {
            search.addEventListener('input', function () {
                var q = search.value.trim().toLowerCase();
                document.querySelectorAll('#jobTable tbody tr[data-search]').forEach(function (tr) {
                    tr.style.display = !q || tr.dataset.search.toLowerCase().indexOf(q) !== -1 ? '' : 'none';
                });
            });
        }
    }

    // ── Liste: „Job anlegen" — Name sofort klein, nur a–z/0–9/_, Vorschau ──
    // Wie NAME_PATTERN in te_jobs. Lua vergleicht Jobnamen mit Groß/klein; der Server lehnt andere Namen ohnehin ab.
    (function () {
        var input = document.getElementById('create-name');
        var preview = document.getElementById('create-name-preview');
        if (!input || !preview) return;
        function show() {
            var v = input.value;
            preview.hidden = v === '';
            preview.querySelector('[data-preview="stash"]').textContent = v + '_<' + TEI18n.t('js.jobs.stash-nr') + '>';
        }
        input.addEventListener('input', function () {
            var clean = input.value.toLowerCase().replace(/[^a-z0-9_]/g, '');
            if (clean !== input.value) input.value = clean;
            show();
        });
    })();

    // ── Detail: Ränge-Tabelle ─────────────────────────────────────────
    // Zeilenreihenfolge = Rangnummer (erste Zeile = 0). Bestehende Zeilen rendert der Server,
    // neue werden hier angehängt. Beim Absenden: eine Zeile je Rang, name|label|gehalt|boss.
    (function () {
        var body = document.getElementById('gradeBody');
        var form = document.getElementById('gradesForm');
        if (!body || !form) return;

        function renumber() {
            body.querySelectorAll('tr').forEach(function (tr, i) {
                var nr = tr.querySelector('.job-grade-nr');
                if (nr) nr.textContent = i;
            });
        }

        function cell(html) { var td = document.createElement('td'); td.innerHTML = html; return td; }

        // Texte gehen über innerHTML in Attribute: Anführungszeichen und spitze Klammern maskieren.
        function attr(key) {
            return TEI18n.t(key).replace(/&/g, '&amp;').replace(/"/g, '&quot;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
        }

        var add = document.getElementById('gradeAdd');
        if (add) add.addEventListener('click', function () {
            var tr = document.createElement('tr');
            tr.className = 'job-grade-row is-new';
            var nr = document.createElement('td'); nr.className = 'te-num job-grade-nr'; tr.appendChild(nr);
            tr.appendChild(cell('<span class="job-grade-handle" data-grade-handle title="' + attr('js.jobs.grade.drag') + '" aria-hidden="true">⠿</span> ' +
                '<button type="button" class="btn btn-sm" data-grade-up aria-label="' + attr('js.jobs.grade.new.up') + '">↑</button> ' +
                '<button type="button" class="btn btn-sm" data-grade-down aria-label="' + attr('js.jobs.grade.new.down') + '">↓</button>'));
            tr.appendChild(cell('<input type="text" class="form-input te-num" data-col="name" maxlength="50" pattern="[a-z0-9_]+" required aria-label="' + attr('js.jobs.grade.new.name') + '">'));
            tr.appendChild(cell('<input type="text" class="form-input" data-col="label" maxlength="50" required aria-label="' + attr('js.jobs.grade.new.label') + '">'));
            tr.appendChild(cell('<input type="number" class="form-input te-num" data-col="salary" min="0" max="1000000" value="0" required aria-label="' + attr('js.jobs.grade.new.salary') + '">'));
            tr.appendChild(cell('<span class="t-muted">—</span>'));
            tr.appendChild(cell('<input type="checkbox" data-col="boss" aria-label="' + attr('js.jobs.grade.new.boss') + '">'));
            tr.appendChild(cell('<button type="button" class="btn btn-sm" data-grade-remove aria-label="' + attr('js.jobs.grade.remove') + '">✕</button>'));
            body.appendChild(tr);
            renumber();
            tr.querySelector('input').focus();
        });

        body.addEventListener('click', function (e) {
            // Umsortieren: die Zeile trägt data-from (bisherige Nummer), te_jobs nummeriert die
            // Spieler beim Speichern danach um. Der Fokus bleibt auf dem gedrückten Knopf.
            var up = e.target.closest('[data-grade-up]'), down = e.target.closest('[data-grade-down]');
            if (up || down) {
                var tr = (up || down).closest('tr');
                if (up && tr.previousElementSibling) body.insertBefore(tr, tr.previousElementSibling);
                if (down && tr.nextElementSibling) body.insertBefore(tr.nextElementSibling, tr);
                renumber();
                (up || down).focus();
                return;
            }
            var btn = e.target.closest('[data-grade-remove]');
            if (!btn || btn.disabled) return;
            btn.closest('tr').remove();
            renumber();
        });

        // Ziehen und Ablegen. Nur der Griff macht eine Zeile ziehbar — sonst nähme jeder Klick
        // in ein Eingabefeld die ganze Zeile mit und Text ließe sich nicht mehr markieren.
        // ↑/↓ bleiben für die Tastatur.
        var dragging = null;
        body.addEventListener('mousedown', function (e) {
            var h = e.target.closest('[data-grade-handle]');
            if (h) h.closest('tr').draggable = true;
        });
        // Griff nur angeklickt, nicht gezogen: Zeile wieder normal machen.
        body.addEventListener('mouseup', function (e) {
            var tr = e.target.closest('tr');
            if (tr && !dragging) tr.draggable = false;
        });
        body.addEventListener('dragstart', function (e) {
            dragging = e.target.closest('tr');
            if (!dragging) return;
            dragging.classList.add('is-dragging');
            e.dataTransfer.effectAllowed = 'move';
            e.dataTransfer.setData('text/plain', '');   // Firefox startet sonst kein Ziehen
        });
        body.addEventListener('dragover', function (e) {
            if (!dragging) return;
            e.preventDefault();
            var over = e.target.closest('tr');
            if (!over || over === dragging) return;
            var r = over.getBoundingClientRect();
            body.insertBefore(dragging, (e.clientY - r.top) > r.height / 2 ? over.nextElementSibling : over);
        });
        body.addEventListener('drop', function (e) { if (dragging) e.preventDefault(); });
        body.addEventListener('dragend', function () {
            if (!dragging) return;
            dragging.classList.remove('is-dragging');
            dragging.draggable = false;
            dragging = null;
            renumber();
        });

        form.addEventListener('submit', function () {
            var lines = [];
            body.querySelectorAll('tr').forEach(function (tr) {
                function v(col) { var el = tr.querySelector('[data-col="' + col + '"]'); return el ? el.value.trim().replace(/\|/g, '') : ''; }
                var boss = tr.querySelector('[data-col="boss"]');
                lines.push([v('name'), v('label'), v('salary'), boss && boss.checked ? '1' : '0', tr.dataset.from || ''].join('|'));
            });
            document.getElementById('gradeText').value = lines.join('\n');
        });
    })();

    // ── Detail: Standort-Dialog ───────────────────────────────────────
    var kindSel = document.getElementById('pt-kind');

    function syncKind() {
        if (!kindSel) return;
        document.querySelectorAll('[data-kind-only]').forEach(function (el) {
            el.style.display = el.dataset.kindOnly === kindSel.value ? '' : 'none';
        });
    }
    if (kindSel) kindSel.addEventListener('change', syncKind);

    // Fehlende Werte kommen aus Thymeleaf-Attributen als "null", nicht als leer.
    function val(v, fallback) { return (v === undefined || v === null || v === '' || v === 'null') ? fallback : v; }

    function openPointModal(btn) {
        var d = btn ? btn.dataset : {};
        var editing = !!btn;
        document.getElementById('pointModalTitle').textContent = TEI18n.t(editing ? 'js.jobs.point.edit' : 'js.jobs.point.create');
        document.getElementById('pt-id').value = val(d.id, '');
        kindSel.value = val(d.kind, 'STASH');
        // Die Art bestimmt Lager-Name und Datenform — nach dem Anlegen fest (te_jobs lehnt ab).
        kindSel.disabled = editing;
        document.getElementById('pt-label').value = val(d.label, '');
        document.getElementById('pt-coords').value = val(d.coords, '');
        document.getElementById('pt-radius').value = val(d.radius, '1.5');
        document.getElementById('pt-grade').value = val(d.minGrade, '0');
        // A new stash starts with the size from the te_jobs settings (data-default on the field).
        var slots = document.getElementById('pt-slots'), weight = document.getElementById('pt-weight');
        slots.value = val(d.slots, slots.dataset.default || '50');
        weight.value = val(d.maxWeight, weight.dataset.default || '100000');
        document.getElementById('pt-private').checked = d.private === 'true';
        document.getElementById('pt-global').checked = d.global === 'true';
        document.getElementById('pt-cooled').checked = d.cooled === 'true';
        syncKind();
        openModal('pointModal');
    }

    // Nur die Detailseite hat den Dialog — die Jobliste lädt dieselbe Datei und registriert nichts.
    if (kindSel) {
        TEActions.register({
            openNewPoint() { openPointModal(null); },
            openEditPoint(el) { openPointModal(el); },
        });
    }

    // ── Detail: card "services app" — the fields count only with "own" data ──
    (function () {
        var mode = document.querySelector('[data-services-mode]');
        var fields = document.getElementById('s-services-fields');
        if (!mode || !fields) return;
        mode.addEventListener('change', function () { fields.disabled = mode.value !== 'own'; });
    })();

    // Ein gesperrtes <select> wird nicht mitgeschickt — vor dem Absenden wieder freigeben.
    if (kindSel && kindSel.form) {
        kindSel.form.addEventListener('submit', function () { kindSel.disabled = false; });
    }
})();
