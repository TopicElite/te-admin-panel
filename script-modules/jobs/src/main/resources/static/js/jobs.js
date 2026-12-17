/*
 * Jobs (/fivem/jobs, /fivem/jobs/{name}): list, grades, location dialog. Texts: TEI18n, keys js.jobs.*.
 * Shared by both pages; each part checks whether its element exists.
 */
(function () {
    // ── List: sorting + search ────────────────────────────────────────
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

    // ── List: "Create job": name lowercased at once, only a–z/0–9/_, preview ──
    // Like NAME_PATTERN in te_jobs. Lua compares job names case-sensitively; the server rejects other names anyway.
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

    // ── Detail: grades table ──────────────────────────────────────────
    // Row order = grade number (first row = 0). The server renders existing rows,
    // new ones are appended here. On submit: one line per grade, name|label|salary|boss.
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

        // Texts go through innerHTML into attributes: escape quotes and angle brackets.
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
            // Reordering: the row carries data-from (previous number); te_jobs renumbers the
            // players from it on save. Focus stays on the pressed button.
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

        // Drag and drop. Only the handle makes a row draggable; otherwise every click into an
        // input would drag the whole row and text could no longer be selected.
        // ↑/↓ remain for the keyboard.
        var dragging = null;
        body.addEventListener('mousedown', function (e) {
            var h = e.target.closest('[data-grade-handle]');
            if (h) h.closest('tr').draggable = true;
        });
        // Handle clicked but not dragged: make the row normal again.
        body.addEventListener('mouseup', function (e) {
            var tr = e.target.closest('tr');
            if (tr && !dragging) tr.draggable = false;
        });
        body.addEventListener('dragstart', function (e) {
            dragging = e.target.closest('tr');
            if (!dragging) return;
            dragging.classList.add('is-dragging');
            e.dataTransfer.effectAllowed = 'move';
            e.dataTransfer.setData('text/plain', '');   // Firefox does not start a drag otherwise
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

    // ── Detail: location dialog ───────────────────────────────────────
    var kindSel = document.getElementById('pt-kind');

    function syncKind() {
        if (!kindSel) return;
        document.querySelectorAll('[data-kind-only]').forEach(function (el) {
            el.style.display = el.dataset.kindOnly === kindSel.value ? '' : 'none';
        });
    }
    if (kindSel) kindSel.addEventListener('change', syncKind);

    // Missing values arrive from Thymeleaf attributes as "null", not empty.
    function val(v, fallback) { return (v === undefined || v === null || v === '' || v === 'null') ? fallback : v; }

    function openPointModal(btn) {
        var d = btn ? btn.dataset : {};
        var editing = !!btn;
        document.getElementById('pointModalTitle').textContent = TEI18n.t(editing ? 'js.jobs.point.edit' : 'js.jobs.point.create');
        document.getElementById('pt-id').value = val(d.id, '');
        kindSel.value = val(d.kind, 'STASH');
        // The kind determines stash name and data shape, so it is fixed after creation (te_jobs refuses a change).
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

    // Only the detail page has the dialog; the job list loads the same file and registers nothing.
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

    // The browser's own message for the pattern does not say that only https is accepted.
    document.querySelectorAll('input[data-https-only]').forEach(function (input) {
        function check() {
            var v = input.value.trim();
            input.setCustomValidity(v !== '' && !/^https:\/\//.test(v) ? TEI18n.t('js.jobs.logo.https') : '');
        }
        input.addEventListener('input', check);
        input.addEventListener('invalid', check);
        check();
    });

    // A disabled <select> is not submitted, so enable it again before submitting.
    if (kindSel && kindSel.form) {
        kindSel.form.addEventListener('submit', function () { kindSel.disabled = false; });
    }
})();
