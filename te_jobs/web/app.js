/* Job editor in the game. Shows what the server sent and sends back what the admin typed; server/admin/api.lua checks
   right and content of every call and answers with the new state. Input stays while the window is closed, because
   placing a location means closing it, walking there and coming back. */
(function () {
  'use strict';
  var M = window.TEJobsModel;
  var $ = function (id) { return document.getElementById(id); };
  var TOAST_MS = 5000;

  var state = {
    texts: {}, level: null, tab: 'jobs', busy: false,
    jobs: [], types: [], settings: {}, stashes: true,
    query: '', name: null, job: null, jobError: null, subTab: 'grades', creating: null,
    grades: null, gradesClean: null, options: null, optionsClean: null, point: null, pointClean: null, markers: true,
    rules: null, rulesClean: null, rulesChanged: {}, bans: null, players: [], ban: null
  };

  // small helpers

  function t(key, values) { return M.fill(state.texts[key] || key, values); }

  // Inside te_staff's menu (docs/bridge-api.md#admin-tools-page) the page has no window of its own: theme and language
  // come from the host, Esc and closing go to it. Only the address tells: every NUI page runs in a frame.
  var EMBED = /[?&]embed=te_staff(&|$)/.test(location.search);
  var hostOrigin = '*';
  function toHost(kind) { if (EMBED) window.parent.postMessage({ teAdmin: kind }, hostOrigin); }
  // in a frame of another resource GetParentResourceName is not to be relied on; the address names this one
  var RESOURCE = EMBED ? location.hostname.replace(/^cfx-nui-/, '') : null;

  function post(name, data) {
    return fetch('https://' + (RESOURCE || GetParentResourceName()) + '/' + name, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(data || {})
    }).then(function (r) { return r.json(); }).catch(function () { return { ok: false, reason: 'no_answer' }; });
  }

  /* h('div', { class, text, on: { click }, … }, children…); null children are left out */
  function h(tag, props) {
    var e = document.createElement(tag);
    Object.keys(props || {}).forEach(function (k) {
      var v = props[k];
      if (v === undefined || v === null) return;
      if (k === 'text') e.textContent = v;
      else if (k === 'on') Object.keys(v).forEach(function (n) { e.addEventListener(n, v[n]); });
      else if (k === 'class') e.className = v;
      else if (v === true) e.setAttribute(k, '');
      else if (v !== false) e.setAttribute(k, v);
    });
    for (var i = 2; i < arguments.length; i++) {
      [].concat(arguments[i]).forEach(function (c) { if (c) e.appendChild(c); });
    }
    return e;
  }
  function icon(name) { return h('span', { 'data-icon': name }); }
  function mount(root) { if (window.TEIcons) TEIcons.mount(root); }
  function show(root) {
    root.innerHTML = '';
    for (var i = 1; i < arguments.length; i++) [].concat(arguments[i]).forEach(function (c) { if (c) root.appendChild(c); });
    mount(root);
  }

  function button(text, kind, onClick, more) {
    more = more || {};
    return h('button', {
      type: 'button', class: 'te-btn te-btn--' + kind + (more.small ? ' te-btn--sm' : '') + (more.icon && !text ? ' te-btn--icon' : ''),
      disabled: more.disabled || (!more.always && state.busy), 'aria-label': more.label, title: more.label, on: { click: onClick }
    }, more.icon ? icon(more.icon) : null, text ? h('span', { text: text }) : null);
  }

  /* An input writes straight into `target[key]`; only the parts that depend on it are drawn again (onChange). */
  function input(target, key, more) {
    more = more || {};
    var e = h('input', {
      type: more.type || 'text', maxlength: more.max, min: more.min, step: more.step, placeholder: more.placeholder,
      disabled: more.disabled, 'aria-label': more.label, autocomplete: 'off', spellcheck: 'false'
    });
    e.value = target[key] === null || target[key] === undefined ? '' : target[key];
    e.addEventListener('input', function () {
      if (more.clean) { var c = more.clean(e.value); if (c !== e.value) e.value = c; }
      target[key] = e.value;
      if (more.onChange) more.onChange();
    });
    return h('div', { class: 'te-field' + (more.type === 'number' ? ' te-field--num' : '') }, more.icon ? icon(more.icon) : null, e);
  }
  function field(label, control, hint) {
    return h('label', { class: 'jo-field' }, h('span', { class: 'te-label', text: label }), control,
      hint ? h('span', { class: 'jo-hint', text: hint }) : null);
  }
  function group(label, control, hint) {
    return h('div', { class: 'jo-field', role: 'group', 'aria-label': label }, h('span', { class: 'te-label', text: label }), control,
      hint ? h('span', { class: 'jo-hint', text: hint }) : null);
  }
  function select(target, key, options, onChange) {
    var e = h('select', {}, options.map(function (o) { return h('option', { value: o.value, text: o.label }); }));
    e.value = String(target[key]);
    e.addEventListener('change', function () { target[key] = e.value; if (onChange) onChange(); });
    return h('div', { class: 'te-field' }, e);
  }
  function toggle(kind, label, target, key, onChange) {
    var box = h('input', { type: 'checkbox', role: kind === 'switch' ? 'switch' : null });
    box.checked = !!target[key];
    box.addEventListener('change', function () { target[key] = box.checked; if (onChange) onChange(); });
    return kind === 'switch'
      ? h('label', { class: 'te-switch' }, box, h('span', { class: 'te-switch__track' }), h('span', { text: label }))
      : h('label', { class: 'te-check' }, box, h('span', { class: 'te-check__box' }, icon('check')), label ? h('span', { text: label }) : null);
  }
  function segment(options, current, onPick, label) {
    return h('div', { class: 'te-segment', role: 'group', 'aria-label': label }, options.map(function (o) {
      return h('button', {
        type: 'button', class: o.value === current ? 'is-active' : '', disabled: o.disabled,
        'aria-pressed': o.value === current ? 'true' : 'false', text: o.label, on: { click: function () { onPick(o.value); } }
      });
    }));
  }
  function tab(label, active, onClick, dirty) {
    return h('button', { type: 'button', class: 'te-tab', role: 'tab', 'aria-selected': active ? 'true' : 'false', on: { click: onClick } },
      h('span', { text: label }), dirty ? h('span', { class: 'jo-dirty', title: t('unsaved') }) : null);
  }
  function stat(label, value, text) {
    return h('div', { class: 'te-stat' }, h('div', { class: 'te-stat__key te-label', text: label }),
      h('div', { class: 'te-stat__value' + (text ? ' jo-stat-text' : ''), text: value }));
  }

  function toast(kind, title, text) {
    var e = h('div', { class: 'te-toast te-toast--' + kind }, h('span', { class: 'te-toast__icon', 'data-icon': kind === 'ok' ? 'success' : 'alert' }),
      h('div', {}, h('div', { class: 'te-toast__title', text: title }), text ? h('div', { class: 'te-toast__text', text: text }) : null));
    mount(e);
    var box = $('jo-toasts');
    while (box.children.length > 2) box.removeChild(box.firstChild);
    box.appendChild(e);
    setTimeout(function () { e.remove(); }, TOAST_MS);
  }
  function refused(reason) { toast('error', t('fail.title'), M.reasonText(state.texts, reason)); }

  /* → Promise<boolean>. `typed`: the word that has to be typed first. */
  var unModal = null;
  function confirmBox(o) {
    return new Promise(function (resolve) {
      var box = $('jo-modal'), value = { typed: '' };
      function done(ok) {
        if (unModal) { unModal(); unModal = null; }
        box.innerHTML = '';
        resolve(ok);
      }
      var submit = button(o.submit, o.danger ? 'danger' : 'primary', function () { done(true); }, { disabled: !!o.typed, always: true });
      var body = o.typed ? h('div', { class: 'te-modal__body' }, field(t('delete.type_name', { name: o.typed }), input(value, 'typed', {
        onChange: function () { submit.disabled = value.typed !== o.typed; }
      }))) : null;
      show(box, h('div', { class: 'te-scrim' }, h('div', { class: 'te-modal', role: 'alertdialog', 'aria-modal': 'true', 'aria-label': o.title },
        h('div', { class: 'te-modal__head' }, h('div', { class: 'te-h3', text: o.title }), h('div', { class: 'te-modal__desc', text: o.text })),
        body, h('div', { class: 'te-modal__foot' }, button(t('cancel'), 'ghost', function () { done(false); }, { always: true }), submit))));
      unModal = TEUI.esc(function () { done(false); });
      (box.querySelector('input') || box.querySelector('.te-btn--ghost')).focus();
    });
  }

  // server

  function takeOverview(a) {
    if (a.level) state.level = a.level;
    if (a.jobs) state.jobs = M.asList(a.jobs);
    if (a.types) state.types = M.asList(a.types);
    if (a.settings) state.settings = a.settings;
    if (a.stashes !== undefined) state.stashes = a.stashes === true;
  }
  /* One call at a time. → Promise<answer | null> (null = refused, already shown) */
  function call(name, args) {
    if (state.busy) return Promise.resolve(null);
    state.busy = true;
    render();
    return post('call', { name: name, args: args || [] }).then(function (a) {
      state.busy = false;
      if (!a || !a.ok) { render(); refused(a && a.reason); return null; }
      takeOverview(a);
      return a;
    });
  }

  // jobs: state

  function dirtyGrades() { return !!state.grades && !M.same(state.grades, state.gradesClean); }
  function dirtyOptions() { return !!state.options && !M.same(state.options, state.optionsClean); }
  function dirtyPoint() { return !!state.point && !M.same(state.point, state.pointClean); }
  function dirtyJob() { return !!state.job && (dirtyGrades() || dirtyOptions() || dirtyPoint()); }

  function fillGrades() { state.grades = M.gradesForm(state.job); state.gradesClean = M.clone(state.grades); }
  function fillOptions() { state.options = M.settingsForm(state.job); state.optionsClean = M.clone(state.options); }
  function fillPoint(p) {
    var stash = state.settings.stash;
    state.point = p ? M.pointForm(p, stash) : M.newPoint(stash);
    if (!p && !state.stashes) state.point.kind = 'cloakroom';
    state.pointClean = M.clone(state.point);
  }

  /* The job as the server has it now. Forms with unsaved input stay, except the one that was just saved. */
  function takeJob(job, saved) {
    var keepGrades = saved !== 'grades' && dirtyGrades() && state.name === job.name;
    var keepOptions = saved !== 'options' && dirtyOptions() && state.name === job.name;
    var keepPoint = saved !== 'point' && state.point && state.name === job.name;
    state.job = job; state.name = job.name; state.jobError = null;
    if (!keepGrades) fillGrades();
    if (!keepOptions) fillOptions();
    if (!keepPoint) fillPoint(null);
    sendMarkers();
  }
  function sendMarkers() {
    var points = state.markers && state.job ? M.asList(state.job.points).map(function (p) {
      return { x: p.x, y: p.y, z: p.z, kind: p.kind, label: t('points.kind.' + p.kind) + (p.label ? ' · ' + p.label : '') };
    }) : [];
    post('markers', { points: points });
  }
  function mayLeave() {
    if (!dirtyJob()) return Promise.resolve(true);
    return confirmBox({ title: t('discard.title'), text: t('discard.text', { label: state.job.label }), submit: t('discard.submit') });
  }
  function openJob(name) {
    if (state.busy) return;
    if (name === state.name && state.job) { state.creating = null; render(); return; }
    mayLeave().then(function (ok) {
      if (!ok) return;
      state.creating = null; state.name = name; state.job = null; state.jobError = null;
      state.grades = state.options = state.point = null;
      loadJob(name);
    });
  }
  function loadJob(name) {
    render();
    post('call', { name: 'job', args: [name] }).then(function (a) {
      if (state.name !== name) return;
      if (a && a.ok) takeJob(a.job);
      else if (!state.job) state.jobError = (a && a.reason) || 'no_answer';
      render();
    });
  }

  // jobs: list

  function jobList() {
    var rows = h('div', { class: 'te-list', id: 'jo-rows' });
    function fillRows() {
      var list = M.filterJobs(state.jobs, state.query);
      show(rows, list.map(function (j) {
        return h('button', { type: 'button', class: 'te-item' + (j.name === state.name && !state.creating ? ' is-selected' : ''), 'aria-pressed': j.name === state.name ? 'true' : 'false', on: { click: function () { openJob(j.name); } } },
          h('div', { class: 'te-item__main' }, h('div', { class: 'te-item__title', text: j.label }),
            h('div', { class: 'te-item__sub' }, h('span', { class: 'te-item__sub-text', text: t('list.sub', { name: j.name, grades: j.grades, points: j.points }) }))));
      }), list.length ? null : h('div', { class: 'te-empty' }, h('div', { class: 'te-empty__text', text: t('list.empty') })));
    }
    fillRows();
    return h('aside', { class: 'jo-list' }, h('div', { class: 'jo-list__head' },
      button(t('list.new'), 'secondary', function () {
        mayLeave().then(function (ok) {
          if (!ok) return;
          state.name = state.job = state.grades = state.options = state.point = null;
          state.creating = { name: '', label: '', whitelisted: false };
          sendMarkers(); render();
        });
      }, { icon: 'plus' }),
      input(state, 'query', { icon: 'search', placeholder: t('list.search'), label: t('list.search'), onChange: fillRows })), rows);
  }

  // jobs: create

  function createForm() {
    var f = state.creating;
    var preview = h('span', { class: 'jo-hint' });
    function update() { preview.textContent = t('create.stash_hint', { name: f.name || '…' }); }
    update();
    return h('div', { class: 'jo-main' }, h('div', { class: 'jo-scroll' }, h('div', { class: 'jo-card' },
      h('div', { class: 'te-h3', text: t('create.title') }),
      field(t('create.name'), input(f, 'name', { max: 50, clean: M.cleanName, onChange: update }), t('create.name_hint')), preview,
      field(t('create.label'), input(f, 'label', { max: 50 })),
      toggle('switch', t('whitelisted'), f, 'whitelisted'))),
    h('div', { class: 'jo-foot' }, h('div', { class: 'te-spacer' }),
      button(t('cancel'), 'ghost', function () { state.creating = null; render(); }),
      button(t('create.submit'), 'primary', function () {
        if (f.name.length < 2) return refused('short_name');
        if (!f.label.trim()) return refused('bad_label');
        call('createJob', [{ name: f.name, label: f.label.trim(), whitelisted: f.whitelisted }]).then(function (a) {
          if (!a) return;
          state.creating = null; state.subTab = 'grades';
          takeJob(a.job); render();
          toast('ok', t('done.created', { name: a.job.name }));
        });
      }, { icon: 'check' })));
  }

  // jobs: grades

  var drag = { grade: null, row: null };

  function gradeRow(g, i, redraw, touched) {
    var members = M.membersOf(state.job, g);
    var row = h('div', {
      class: 'jo-grade',
      on: {
        dragstart: function (e) {
          drag.grade = g; drag.row = row; row.classList.add('is-dragging');
          e.dataTransfer.effectAllowed = 'move'; e.dataTransfer.setData('text/plain', '');
        },
        // The browser ends a drag whose element leaves the page: rows move here and are only drawn again at the end.
        dragover: function (e) {
          e.preventDefault();
          if (!drag.row) return;
          var list = state.grades.grades, from = list.indexOf(drag.grade), to = list.indexOf(g);
          if (M.move(list, from, to)) row.parentNode.insertBefore(drag.row, from < to ? row.nextSibling : row);
        },
        drop: function (e) { e.preventDefault(); },
        dragend: function () { drag.grade = drag.row = null; redraw(); }
      }
    });
    function shift(by) { M.move(state.grades.grades, i, i + by); redraw(); }
    [
      h('span', { class: 'jo-grade__handle', 'aria-hidden': 'true', title: t('grades.drag'), text: '⠿', on: {
        mousedown: function () { row.setAttribute('draggable', 'true'); }, mouseup: function () { row.removeAttribute('draggable'); }
      } }),
      h('span', { class: 'jo-grade__nr', text: i }),
      input(g, 'name', { max: 50, label: t('grades.name') + ' ' + i, onChange: touched }),
      input(g, 'label', { max: 50, label: t('grades.label') + ' ' + i, onChange: touched }),
      input(g, 'salary', { type: 'number', min: 0, label: t('grades.salary') + ' ' + i, onChange: touched }),
      h('span', { class: 'jo-grade__members', text: members }),
      h('span', { class: 'jo-grade__boss' }, toggle('check', '', g, 'boss', touched)),
      h('span', { class: 'jo-grade__actions' },
        button('', 'ghost', function () { shift(-1); }, { small: true, icon: 'up', label: t('grades.up', { nr: i }), disabled: i === 0 }),
        button('', 'ghost', function () { shift(1); }, { small: true, icon: 'down', label: t('grades.down', { nr: i }), disabled: i === state.grades.grades.length - 1 }),
        button('', 'ghost', function () { state.grades.grades.splice(i, 1); redraw(); }, { small: true, icon: 'close', label: t('grades.remove', { nr: i }), disabled: members > 0 }))
    ].forEach(function (c) { row.appendChild(c); });
    row.querySelector('.jo-grade__boss input').setAttribute('aria-label', t('grades.boss') + ' ' + i);
    return row;
  }

  function gradesPane() {
    var f = state.grades, rows = h('div', { class: 'jo-grades' });
    function redraw() {
      show(rows, h('div', { class: 'jo-grade jo-grade--head' }, h('span', {}), h('span', { text: t('grades.nr') }), h('span', { text: t('grades.name') }),
        h('span', { text: t('grades.label') }), h('span', { text: t('grades.salary') }), h('span', { class: 'jo-grade__members', text: t('grades.members') }),
        h('span', { text: t('grades.boss') }), h('span', {})),
      f.grades.map(function (g, i) { return gradeRow(g, i, redraw, touched); }));
      touched();
    }
    redraw();
    var body = h('div', { class: 'jo-scroll' },
      h('div', { class: 'jo-card' }, h('div', { class: 'te-h3', text: t('grades.base') }),
        field(t('create.label'), input(f, 'label', { max: 50, onChange: touched })), toggle('switch', t('whitelisted'), f, 'whitelisted', touched)),
      h('div', { class: 'jo-card' }, h('div', { class: 'te-h3', text: t('job.grades') }), h('div', { class: 'jo-hint', text: t('grades.hint') }), rows,
        h('div', {}, button(t('grades.add'), 'secondary', function () {
          f.grades.push({ from: null, name: '', label: '', salary: 0, boss: false });
          redraw();
          rows.lastChild.querySelector('input').focus();
        }, { small: true, icon: 'plus' }))));
    return [body, h('div', { class: 'jo-foot' }, h('div', { class: 'te-spacer' }),
      button(t('grades.reset'), 'ghost', function () { fillGrades(); render(); }),
      button(t('grades.save'), 'primary', function () {
        call('saveJob', [M.jobDef(state.job.name, f)]).then(function (a) {
          if (!a) return;
          takeJob(a.job, 'grades'); render(); toast('ok', t('done.grades'));
        });
      }, { icon: 'check' }))];
  }

  // jobs: locations

  function gradeLabel(nr) {
    var g = M.asList(state.job.grades).filter(function (x) { return x.grade === Number(nr); })[0];
    return g ? g.label : String(nr);
  }
  /* `form` is the form on the right or, for "Move here", a row; a row leaves unsaved input in the form alone. */
  function savePoint(form) {
    var send = M.pointInput(state.job.name, form);
    if (send.reason) return refused(send.reason);
    call('savePoint', [send.point, send.here]).then(function (a) {
      if (!a) return;
      takeJob(a.job, form === state.point || (state.point && state.point.id === form.id) ? 'point' : null);
      render(); toast('ok', t('done.point'));
    });
  }
  function deletePoint(p) {
    confirmBox({
      title: t('points.delete_title'), submit: t('delete'), danger: true,
      text: p.kind === 'stash' ? t('points.delete_stash', { stash: p.data && p.data.stashName }) : t('points.delete_cloakroom')
    }).then(function (ok) {
      if (!ok) return;
      call('deletePoint', [p.id]).then(function (a) {
        if (!a) return;
        takeJob(a.job, state.point && state.point.id === p.id ? 'point' : null); render(); toast('ok', t('done.point_deleted'));
      });
    });
  }
  function pointRow(p) {
    var d = p.data || {}, facts = [];
    if (p.minGrade) facts.push(t('points.from_grade', { grade: gradeLabel(p.minGrade) }));
    if (d.cooled) facts.push(t('points.cooled'));
    if (d.stashName) facts.push(d.stashName);
    facts.push([p.x, p.y, p.z].map(M.round).join(', '));
    return h('div', { class: 'jo-row' + (state.point.id === p.id ? ' is-active' : '') },
      h('span', { class: 'te-badge', text: t('points.kind.' + p.kind) }),
      h('div', { class: 'jo-row__main' }, h('div', { class: 'te-item__title', text: p.label || t('points.no_label') }), h('div', { class: 'te-meta te-truncate', text: facts.join(' · ') })),
      h('div', { class: 'jo-row__actions' },
        button(t('points.goto'), 'ghost', function () {
          post('gotoPoint', { id: p.id }).then(function (a) { if (!a.ok) refused(a.reason); else toHost('close'); });
        }, { small: true }),
        button(t('points.here'), 'ghost', function () { var f = M.pointForm(p, state.settings.stash); f.place = 'here'; savePoint(f); }, { small: true }),
        button(t('edit'), 'secondary', function () { fillPoint(p); render(); }, { small: true }),
        button('', 'danger', function () { deletePoint(p); }, { small: true, icon: 'close', label: t('delete') })));
  }
  function pointForm() {
    var f = state.point, editing = f.id !== null, stash = f.kind === 'stash';
    var place = f.place === 'here' ? h('span', { class: 'jo-hint', text: t('points.place.here_hint') }) : h('div', { class: 'jo-stack' },
      h('div', { class: 'jo-coords' }, ['x', 'y', 'z'].map(function (k) { return field(k.toUpperCase(), input(f, k, { onChange: touched })); }),
        field(t('points.heading'), input(f, 'heading', { onChange: touched }))),
      button(t('points.use_position'), 'secondary', function () {
        post('position').then(function (a) {
          if (!a.ok) return refused(a.reason);
          ['x', 'y', 'z', 'heading'].forEach(function (k) { f[k] = M.round(a[k]); });
          render();
        });
      }, { small: true, icon: 'pin' }));
    return h('div', { class: 'jo-card' + (editing ? ' is-editing' : '') },
      h('div', { class: 'te-h3', text: t(editing ? 'points.edit' : 'points.new') }),
      editing ? null : segment(['stash', 'cloakroom'].map(function (k) { return { value: k, label: t('points.kind.' + k), disabled: k === 'stash' && !state.stashes }; }),
        f.kind, function (k) { f.kind = k; render(); }),
      state.stashes ? null : h('div', { class: 'jo-hint', text: t('points.unavailable') }),
      field(t('points.label'), input(f, 'label', { max: 100, onChange: touched })),
      h('div', { class: 'jo-pair' },
        field(t('points.min_grade'), select(f, 'minGrade', M.asList(state.job.grades).map(function (g) { return { value: g.grade, label: g.label + ' (' + g.grade + ')' }; }), touched)),
        field(t('points.radius'), input(f, 'radius', { type: 'number', min: 0.5, step: 0.1, onChange: touched }))),
      stash ? h('div', { class: 'jo-pair' },
        field(t('points.slots'), input(f, 'slots', { type: 'number', min: 1, onChange: touched })),
        field(t('points.weight'), input(f, 'maxWeight', { type: 'number', min: 1000, step: 1000, onChange: touched }))) : null,
      stash ? h('div', { class: 'jo-stack' }, toggle('check', t('points.personal'), f, 'personal', touched), toggle('check', t('points.global'), f, 'global', touched),
        toggle('check', t('points.cooled_long'), f, 'cooled', touched)) : null,
      stash && !editing ? field(t('points.stash_name'), input(f, 'stashName', { max: 64, onChange: touched }), t('points.stash_name_hint', { name: state.job.name })) : null,
      group(t('points.place'), segment(['here', 'coords'].map(function (k) { return { value: k, label: t('points.place.' + k) }; }), f.place, function (k) { f.place = k; render(); })),
      place,
      h('div', { class: 'jo-head__row' }, h('div', { class: 'te-spacer' }),
        editing ? button(t('cancel'), 'ghost', function () { fillPoint(null); render(); }) : null,
        button(t(editing ? 'points.save' : 'points.create'), 'primary', function () { savePoint(f); }, { icon: 'check' })));
  }
  function pointsPane() {
    var points = M.asList(state.job.points);
    return [h('div', { class: 'jo-scroll' }, h('div', { class: 'jo-columns' },
      h('div', { class: 'jo-card' }, h('div', { class: 'jo-head__row' }, h('div', { class: 'te-h3', text: t('job.points') }), h('div', { class: 'te-spacer' }),
        toggle('switch', t('points.markers'), state, 'markers', sendMarkers)),
      points.length ? points.map(pointRow) : h('div', { class: 'jo-hint', text: t('points.none') })),
      pointForm()))];
  }

  // jobs: settings

  function servicesFields(f) {
    var flags = ['default', 'yes', 'no'].map(function (v) { return { value: v, label: t('services.flag.' + v) }; });
    return [
      h('div', { class: 'jo-stack' }, ['show', 'call', 'message'].map(function (k) { return toggle('switch', t('services.' + k), f, k, touched); })),
      h('div', { class: 'jo-pair' }, field(t('services.place'), input(f, 'place', { max: 60, onChange: touched }), t('services.place_hint')),
        field(t('services.label'), input(f, 'label', { max: 50, onChange: touched }), t('services.label_hint'))),
      field(t('services.logo'), input(f, 'logo', { max: 500, onChange: touched }), t('services.logo_hint')),
      h('div', { class: 'jo-pair' }, M.FLAGS.map(function (k) { return field(t('services.' + k), select(f, k, flags, touched)); })),
      group(t('services.blips'), h('div', { class: 'jo-stack' },
        f.blips.length ? f.blips.map(function (b, i) {
          return h('div', { class: 'jo-blip' }, input(b, 'x', { label: 'X ' + (i + 1), placeholder: 'X', onChange: touched }), input(b, 'y', { label: 'Y ' + (i + 1), placeholder: 'Y', onChange: touched }),
            input(b, 'title', { max: 60, label: t('services.blip_title') + ' ' + (i + 1), placeholder: t('services.blip_title'), onChange: touched }),
            button('', 'ghost', function () { f.blips.splice(i, 1); render(); }, { small: true, icon: 'close', label: t('services.blip_remove', { nr: i + 1 }) }));
        }) : h('span', { class: 'jo-hint', text: t('services.blips_none') }),
        button(t('services.blip_add'), 'secondary', function () {
          post('position').then(function (a) {
            if (!a.ok) return refused(a.reason);
            f.blips.push({ x: M.round(a.x), y: M.round(a.y), title: '' });
            render();
          });
        }, { small: true, icon: 'pin', disabled: f.blips.length >= M.MAX_BLIPS })))
    ];
  }
  function typeOptions() { return state.types.map(function (x) { return { value: x.name, label: x.label }; }); }
  function settingsPane() {
    var f = state.options, ban = state.settings.factionBan || {};
    return [h('div', { class: 'jo-scroll' },
      h('div', { class: 'jo-card' }, h('div', { class: 'te-h3', text: t('job.type') }),
        segment(typeOptions(), f.type, function (v) { f.type = v; render(); }, t('job.type')),
        h('span', { class: 'jo-hint', text: t('settings.type_hint') }),
        ban.enabled && ban.hint ? h('span', { class: 'jo-hint', text: t('settings.ban_hint', { hint: ban.hint }) }) : null),
      h('div', { class: 'jo-card' }, h('div', { class: 'te-h3', text: t('services.title') }), h('span', { class: 'jo-hint', text: t('services.hint') }),
        segment([{ value: false, label: t('services.default') }, { value: true, label: t('services.own') }], f.own, function (v) { f.own = v; render(); }, t('services.title')),
        f.own ? servicesFields(f) : null)),
    h('div', { class: 'jo-foot' }, h('div', { class: 'te-spacer' }), button(t('settings.save'), 'primary', function () {
      var send = M.settingsInput(f);
      if (send.reason) return refused(send.reason);
      call('saveSettings', [state.job.name, send.data]).then(function (a) {
        if (!a) return;
        takeJob(a.job, 'options'); render(); toast('ok', t('done.settings'));
      });
    }, { icon: 'check' }))];
  }

  function deleteJob() {
    var job = state.job;
    confirmBox({ title: t('delete.title', { label: job.label }), text: t('delete.text'), submit: t('job.delete'), danger: true, typed: job.name }).then(function (ok) {
      if (!ok) return;
      call('deleteJob', [job.name, job.name]).then(function (a) {
        if (!a) return;
        state.name = state.job = state.grades = state.options = state.point = null;
        sendMarkers(); render(); toast('ok', t('done.deleted', { name: job.name }));
      });
    });
  }

  function subTabs() {
    var dirty = { grades: dirtyGrades(), points: dirtyPoint(), settings: dirtyOptions() };
    return ['grades', 'points', 'settings'].map(function (k) {
      return tab(t('job.tab.' + k), state.subTab === k, function () { state.subTab = k; render(); }, dirty[k]);
    });
  }
  /* Typing must not redraw the form it happens in, only the mark on the tab. */
  function touched() { var bar = $('jo-subtabs'); if (bar) show(bar, subTabs()); }

  function typeLabel(name) {
    var type = state.types.filter(function (x) { return x.name === name; })[0];
    return type ? type.label : name;
  }
  function jobPane() {
    var job = state.job;
    var members = M.asList(job.membersByGrade).reduce(function (sum, n) { return sum + (Number(n) || 0); }, 0);
    var pane = state.subTab === 'points' ? pointsPane() : state.subTab === 'settings' ? settingsPane() : gradesPane();
    return h('div', { class: 'jo-main' }, h('div', { class: 'jo-head' },
      h('div', { class: 'jo-head__row' }, h('div', { class: 'te-h2', text: job.label }), h('span', { class: 'te-meta jo-mono', text: job.name }),
        h('span', { class: 'te-badge' + (job.managed ? ' te-badge--ok' : ''), title: job.managed ? null : t('job.mirror_hint'), text: t(job.managed ? 'job.managed' : 'job.mirror') }),
        h('div', { class: 'te-spacer' }), state.level === 'full' ? button(t('job.delete'), 'danger', deleteJob, { small: true }) : null),
      job.validName === false ? h('div', { class: 'jo-note', role: 'alert', text: t('job.bad_name') }) : null,
      h('div', { class: 'te-stats' }, stat(t('job.members'), members), stat(t('job.grades'), M.asList(job.grades).length), stat(t('job.bosses'), M.asList(job.bossGrades).length),
        stat(t('job.points'), M.asList(job.points).length), stat(t('job.type'), typeLabel(job.type), true)),
      h('div', { class: 'te-tabs', role: 'tablist', id: 'jo-subtabs' }, subTabs())), pane);
  }
  function jobsView() {
    var main;
    if (state.creating) main = createForm();
    else if (state.job) main = jobPane();
    else {
      var text = state.jobError ? M.reasonText(state.texts, state.jobError) : t(state.name ? 'loading' : 'list.pick');
      main = h('div', { class: 'jo-main' }, h('div', { class: 'te-empty' }, icon('brief'), h('div', { class: 'te-empty__text', text: text }),
        state.jobError ? h('p', {}, button(t('retry'), 'secondary', function () { state.jobError = null; loadJob(state.name); }, { small: true })) : null));
    }
    return [jobList(), main];
  }

  // game rules

  function takeRules(a) {
    state.rules = M.clone(a.rules.values);
    state.rules.factionBanTypes = M.asList(state.rules.factionBanTypes);
    state.rulesClean = M.clone(state.rules);
    state.rulesChanged = a.rules.changed || {};
  }
  function loadTab(name, take) {
    post('call', { name: name }).then(function (a) {
      if (a && a.ok) { takeOverview(a); take(a); } else refused(a && a.reason);
      render();
    });
  }
  function rulesView() {
    var r = state.rules;
    if (!r) return h('div', { class: 'te-empty jo-main' }, h('div', { class: 'te-empty__text', text: t('loading') }));
    function label(text, key) { return text + (state.rulesChanged[key] ? ' · ' + t('rules.changed') : ''); }
    var jobs = state.jobs.map(function (j) { return { value: j.name, label: j.label + ' (' + j.name + ')' }; });
    if (!state.jobs.some(function (j) { return j.name === r.defaultJob; })) jobs.unshift({ value: r.defaultJob, label: r.defaultJob });
    var types = {};
    r.factionBanTypes.forEach(function (x) { types[x] = true; });
    function setTypes() { r.factionBanTypes = state.types.map(function (x) { return x.name; }).filter(function (n) { return types[n]; }); render(); }
    return h('div', { class: 'jo-main' }, h('div', { class: 'jo-scroll' }, h('div', { class: 'jo-hint', text: t('rules.hint') }), h('div', { class: 'jo-halves' },
      h('div', { class: 'jo-card' }, h('div', { class: 'te-h3', text: t('rules.bans') }),
        toggle('switch', label(t('rules.enabled'), 'factionBan.enabled'), r, 'factionBan.enabled', render), h('span', { class: 'jo-hint', text: t('rules.enabled_hint') }),
        group(label(t('rules.types'), 'factionBanTypes'), h('div', { class: 'jo-stack' }, state.types.map(function (x) { return toggle('check', x.label, types, x.name, setTypes); }))),
        M.banHitsNoJob(r, state.jobs) ? h('div', { class: 'jo-note', text: t('rules.no_faction_job') }) : null,
        h('div', { class: 'jo-pair' }, field(label(t('rules.max_days'), 'factionBan.maxDays'), input(r, 'factionBan.maxDays', { type: 'number', min: 1 })),
          field(label(t('rules.default_days'), 'factionBan.defaultDays'), input(r, 'factionBan.defaultDays', { type: 'number', min: 1 }))),
        toggle('switch', label(t('rules.dismiss'), 'factionBan.dismissOnSet'), r, 'factionBan.dismissOnSet'), h('span', { class: 'jo-hint', text: t('rules.dismiss_hint') })),
      h('div', { class: 'jo-scroll', style: 'padding:0' },
        h('div', { class: 'jo-card' }, field(label(t('rules.default_job'), 'defaultJob'), select(r, 'defaultJob', jobs), t('rules.default_job_hint'))),
        h('div', { class: 'jo-card' }, h('div', { class: 'te-h3', text: t('rules.stash') }), h('div', { class: 'jo-pair' },
          field(label(t('points.slots'), 'stash.slots'), input(r, 'stash.slots', { type: 'number', min: 1 })),
          field(label(t('points.weight'), 'stash.maxWeight'), input(r, 'stash.maxWeight', { type: 'number', min: 1000, step: 1000 }))),
        h('span', { class: 'jo-hint', text: t('rules.stash_hint') }))))),
    h('div', { class: 'jo-foot' }, h('div', { class: 'te-spacer' }),
      button(t('rules.reset'), 'ghost', function () {
        confirmBox({ title: t('rules.reset_title'), text: t('rules.reset_text'), submit: t('rules.reset') }).then(function (ok) {
          if (!ok) return;
          call('resetRules').then(function (a) { if (!a) return; takeRules(a); render(); toast('ok', t('done.rules_reset')); });
        });
      }, { disabled: !Object.keys(state.rulesChanged).length }),
      button(t('rules.save'), 'primary', function () {
        call('saveRules', [M.rulesInput(r)]).then(function (a) { if (!a) return; takeRules(a); render(); toast('ok', t('done.rules')); });
      }, { icon: 'check' })));
  }

  // faction bans

  var OFFLINE = '-';
  function takeBans(a) { state.bans = M.asList(a.bans); state.players = M.asList(a.players); }
  function bansView() {
    if (!state.bans) return h('div', { class: 'te-empty jo-main' }, h('div', { class: 'te-empty__text', text: t('loading') }));
    var ban = state.settings.factionBan || {};
    if (!state.ban) state.ban = { pick: '', id: '', days: ban.defaultDays || 5, reason: '' };
    var f = state.ban;
    var players = [{ value: '', label: t('bans.pick') }].concat(state.players.map(function (p) { return { value: p.characterId, label: p.name + ' (' + p.src + ')' }; }), [{ value: OFFLINE, label: t('bans.offline') }]);
    if (!players.some(function (p) { return p.value === f.pick; })) f.pick = '';
    return h('div', { class: 'jo-main' }, h('div', { class: 'jo-scroll' }, ban.enabled ? null : h('div', { class: 'jo-note', text: t('bans.off') }), h('div', { class: 'jo-columns' },
      h('div', { class: 'jo-card' }, h('div', { class: 'te-h3', text: t('bans.active') }),
        state.bans.length ? state.bans.map(function (b) {
          return h('div', { class: 'jo-row' }, h('div', { class: 'jo-row__main' }, h('div', { class: 'te-item__title', text: b.name || b.characterId }),
            h('div', { class: 'te-meta', text: [t('bans.until', { time: b.until }), b.name ? b.characterId : null, b.reason].filter(Boolean).join(' · ') })),
          button(t('bans.lift'), 'secondary', function () {
            call('removeBan', [b.characterId]).then(function (a) { if (!a) return; takeBans(a); render(); toast('ok', t('done.ban_lifted')); });
          }, { small: true }));
        }) : h('div', { class: 'jo-hint', text: t('bans.none') })),
      ban.enabled ? h('div', { class: 'jo-card' }, h('div', { class: 'te-h3', text: t('bans.new') }),
        field(t('bans.player'), select(f, 'pick', players, render)),
        f.pick === OFFLINE ? field(t('bans.character'), input(f, 'id', { max: 64 }), t('bans.character_hint')) : null,
        field(t('bans.days', { max: ban.maxDays }), input(f, 'days', { type: 'number', min: 1 })),
        field(t('bans.reason'), input(f, 'reason', { max: 255 })),
        h('div', { class: 'jo-head__row' }, h('div', { class: 'te-spacer' }), button(t('bans.submit'), 'primary', function () {
          var id = f.pick === OFFLINE ? f.id.trim() : f.pick;
          if (!id) return refused('bad_character');
          call('setBan', [id, Number(f.days), f.reason]).then(function (a) {
            if (!a) return;
            takeBans(a); state.ban = null; render(); toast('ok', t('done.ban'));
          });
        }, { icon: 'check' }))) : null)));
  }

  // frame

  function setTab(name) {
    state.tab = name;
    if (name === 'rules' && !(state.rules && !M.same(state.rules, state.rulesClean))) loadTab('rules', takeRules);
    if (name === 'bans') loadTab('bans', takeBans);
    render();
  }
  /* A redraw keeps the scroll position of the pane; after a click the focus would otherwise jump to the top. */
  function render() {
    var body = $('jo-body'), before = body.querySelectorAll('.jo-main .jo-scroll')[0], rows = $('jo-rows');
    var top = before ? before.scrollTop : 0, listTop = rows ? rows.scrollTop : 0, key = [state.tab, state.name, state.subTab].join();
    $('jo-title').textContent = t('title');
    $('jo-sub').textContent = t('subtitle', { jobs: state.jobs.length });
    $('jo-close').setAttribute('aria-label', t('close'));
    var full = state.level === 'full';
    if (!full) state.tab = 'jobs';
    $('jo-tabs').classList.toggle('te-hidden', !full);
    show($('jo-tabs'), ['jobs', 'rules', 'bans'].map(function (k) { return tab(t('tab.' + k), state.tab === k, function () { setTab(k); }); }));
    show(body, state.tab === 'rules' ? rulesView() : state.tab === 'bans' ? bansView() : jobsView());
    if (render.last === key) {
      var after = body.querySelectorAll('.jo-main .jo-scroll')[0];
      if (after) after.scrollTop = top;
    }
    if ($('jo-rows')) $('jo-rows').scrollTop = listTop;
    render.last = key;
  }

  function close() {
    if (state.busy) return;
    if (EMBED) { post('embedClose'); toHost('close'); } else post('close');
  }
  var unEsc = null;
  function open(d) {
    state.texts = d.texts || {};
    document.documentElement.lang = d.locale || 'en';
    state.busy = false; state.bans = null;
    takeOverview(d.data);
    $('stage').classList.remove('te-hidden');
    if (!unEsc) unEsc = TEUI.esc(close);
    mount(document.body);
    setTab(state.tab);
    // somebody else may have changed the job in the meantime; unsaved input stays
    if (state.name && !state.creating) loadJob(state.name);
  }
  function embedOpen(lang) {
    post('embedOpen', { lang: lang }).then(function (a) {
      if (a && a.ok) open(a);
      else refused((a && a.reason) || 'no_answer');
    });
  }
  /* The colours of the menu around this page (te_staff's colour scheme of the team member), laid over the theme:
     TE UI variables with plain values only. */
  function hostTokens(tokens) {
    if (!tokens || typeof tokens !== 'object') return;
    var style = document.documentElement.style;
    Object.keys(tokens).forEach(function (name) {
      var value = tokens[name];
      if (!/^--te-[a-z0-9-]+$/.test(name) || typeof value !== 'string' || value.length > 120) return;
      if (/url\(|[;{}<>]/i.test(value)) return;
      style.setProperty(name, value);
    });
    if (window.TEMesh && typeof TEMesh.retheme === 'function') TEMesh.retheme();
  }
  var embedLang = 'en';
  if (EMBED) {
    document.body.classList.add('is-embedded');
    document.documentElement.classList.add('te-embedded');
    window.addEventListener('message', function (ev) {
      var d = ev.data;
      if (ev.source !== window.parent || !d || typeof d.teAdmin !== 'string') return;
      if (d.teAdmin === 'init') {
        hostOrigin = ev.origin;
        if (d.theme) TEUI.theme(d.theme);
        hostTokens(d.tokens);
        embedLang = d.lang || embedLang;
        embedOpen(embedLang);
      } else if (d.teAdmin === 'theme' && d.theme) {
        TEUI.theme(d.theme);
        hostTokens(d.tokens);
      } else if (d.teAdmin === 'locale' || d.teAdmin === 'refresh') {
        embedLang = d.lang || embedLang;
        embedOpen(embedLang);
      }
    });
    toHost('ready');
  }
  window.addEventListener('message', function (ev) {
    var d = ev.data || {};
    if (d.action === 'open') {
      open(d);
    } else if (d.action === 'close') {
      $('stage').classList.add('te-hidden');
      if (unModal) { unModal(); unModal = null; $('jo-modal').innerHTML = ''; }
      if (unEsc) { unEsc(); unEsc = null; }
    }
  });
  TEUI.listen();
  $('jo-close').addEventListener('click', close);
  // embedded, te_staff holds the window; the ready signal belongs to this resource's own ui_page only
  if (!EMBED) TEUI.ready();
})();
