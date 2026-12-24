/* Editor of te_world in the game: blips, NPCs, elevators and the population. Shows what the server sent and sends back
   what the admin set; rights and values are checked on the server. The form stays in this page while it is closed, so
   an admin can walk to a spot and come back to it. */
(function () {
  'use strict';
  var M = window.WorldModel;
  var MODELS_SHOWN = 60;
  var PED_IMAGE = 'https://docs.fivem.net/peds/';
  var TOAST_MS = 4000;
  var $ = function (id) { return document.getElementById(id); };

  var state = {
    texts: {}, data: null, tab: 'blip', search: '', form: null, base: null, picker: null, pickerSearch: '',
    placeTarget: null, population: null, populationBase: null, busy: false, error: null
  };

  function t(key) {
    var text = state.texts[key] || key;
    for (var i = 1; i < arguments.length; i++) text = text.replace('%s', String(arguments[i]));
    return text;
  }
  // Inside te_staff's menu (docs/bridge-api.md#admin-tools-page) the page has no window of its own: theme and language
  // come from the host, Esc and closing go to it. Only the address tells: every NUI page runs in a frame.
  var EMBED = /[?&]embed=te_staff(&|$)/.test(location.search);
  var EMBED_TOOL = (location.search.match(/[?&]tool=([^&]*)/) || [])[1];
  var hostOrigin = '*';
  function toHost(kind) { if (EMBED) window.parent.postMessage({ teAdmin: kind }, hostOrigin); }
  // in a frame of another resource GetParentResourceName is not to be relied on; the address names this one
  var RESOURCE = EMBED ? location.hostname.replace(/^cfx-nui-/, '') : null;

  function post(name, data) {
    return fetch('https://' + (RESOURCE || GetParentResourceName()) + '/' + name, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(data || {})
    }).then(function (r) { return r.json(); }).catch(function () { return { ok: false, code: 'generic' }; });
  }

  // ---- elements ----

  /** props: class, text, on (events), key (keeps the focus over a render), data, everything else as attribute. */
  function el(tag, props, children) {
    var e = document.createElement(tag);
    Object.keys(props || {}).forEach(function (k) {
      var v = props[k];
      if (v === undefined || v === null || v === false) return;
      if (k === 'class') e.className = v;
      else if (k === 'text') e.textContent = v;
      else if (k === 'on') Object.keys(v).forEach(function (name) { e.addEventListener(name, v[name]); });
      else if (k === 'key') e.setAttribute('data-k', v);
      else if (k === 'value') e.value = v;
      else if (k === 'checked' || k === 'disabled') e[k] = !!v;
      else e.setAttribute(k, v === true ? '' : v);
    });
    (children || []).forEach(function (c) { if (c) e.appendChild(c); });
    return e;
  }
  function icon(name) { return el('span', { 'data-icon': name }); }
  function button(text, props, name) {
    var p = Object.assign({ type: 'button' }, props);
    p.class = 'te-btn ' + (props.class || 'te-btn--secondary te-btn--sm');
    return el('button', p, [name ? icon(name) : null, el('span', { text: text })]);
  }
  function labelled(label, control, extra) {
    return el('label', { class: 'tw-field' + (extra ? ' ' + extra : '') }, [el('span', { class: 'te-label', text: label }), control]);
  }
  /** Text input bound to target[name]; num = monospaced figures. */
  function input(target, name, o) {
    o = o || {};
    var field = el('input', {
      type: 'text', value: target[name], key: o.key || name, maxlength: o.max, placeholder: o.hint,
      inputmode: o.num ? 'decimal' : null, 'aria-label': o.label, autocomplete: 'off', spellcheck: 'false',
      on: { input: function () { target[name] = field.value; touched(); } }
    });
    if (o.paste) field.addEventListener('paste', o.paste);
    return el('span', { class: 'te-field' + (o.num ? ' te-field--num' : '') }, [field]);
  }
  function toggle(label, target, name, changed) {
    var box = el('input', { type: 'checkbox', role: 'switch', checked: target[name], key: 'switch-' + (changed && changed.key || name) });
    box.addEventListener('change', function () { target[name] = box.checked; (changed && changed.run || touched)(); });
    return el('label', { class: 'te-switch' }, [box, el('span', { class: 'te-switch__track' }), el('span', { text: label })]);
  }

  /** Replaces the children of box; the focus stays on the control with the same key. */
  function fill(box, children) {
    var focused = document.activeElement && box.contains(document.activeElement) && document.activeElement.getAttribute('data-k');
    var top = box.scrollTop;
    box.textContent = '';
    children.forEach(function (c) { if (c) box.appendChild(c); });
    if (window.TEIcons) TEIcons.mount(box);
    box.scrollTop = top;
    if (!focused) return;
    var again = box.querySelector('[data-k="' + focused + '"]');
    if (again) again.focus();
  }

  // ---- messages and dialog ----

  function toast(text, kind) {
    var card = el('div', { class: 'te-toast te-toast--' + (kind || 'ok') }, [
      el('span', { class: 'te-toast__icon' }, [icon(kind === 'error' ? 'alert' : 'check')]),
      el('div', { class: 'te-toast__title', text: text })
    ]);
    $('tw-toasts').appendChild(card);
    if (window.TEIcons) TEIcons.mount(card);
    setTimeout(function () { card.remove(); }, TOAST_MS);
  }

  var closeDialog = null;
  function dialog(title, text, keep, act, name, run) {
    var box = $('tw-dialog');
    var back = document.activeElement;
    function done() {
      unEsc();
      closeDialog = null;
      box.classList.add('te-hidden');
      box.textContent = '';
      if (back && document.contains(back)) back.focus();
    }
    var unEsc = TEUI.esc(done);
    var first = button(keep, { class: 'te-btn--secondary', on: { click: done } });
    fill(box, [el('div', { class: 'te-modal', role: 'alertdialog', 'aria-modal': 'true', 'aria-labelledby': 'tw-d-title', 'aria-describedby': 'tw-d-text' }, [
      el('div', { class: 'te-modal__head' }, [
        el('div', { class: 'te-h3', id: 'tw-d-title', text: title }),
        el('div', { class: 'te-modal__desc', id: 'tw-d-text', text: text })
      ]),
      el('div', { class: 'te-modal__body' }),
      el('div', { class: 'te-modal__foot' }, [first, button(act, { class: 'te-btn--danger', on: { click: function () { done(); run(); } } }, name)])
    ])]);
    box.classList.remove('te-hidden');
    closeDialog = done;
    first.focus();
  }

  // ---- state ----

  function rights() { return (state.data && state.data.rights) || {}; }
  function editing() { return state.tab !== 'population'; }
  function dirty() {
    return !!state.form && !M.same(M.payload(state.tab, state.form), M.payload(state.tab, state.base));
  }
  function populationDirty() { return !!state.population && !M.same(state.population, state.populationBase); }
  function record(id) {
    var list = (state.data.lists && state.data.lists[state.tab]) || [];
    return list.filter(function (r) { return r.id === id; })[0] || null;
  }

  function openForm(rec) {
    state.form = M.toForm(state.tab, rec);
    state.base = M.toForm(state.tab, rec);
    state.picker = null;
    state.error = null;
  }
  function closeForm() { state.form = null; state.base = null; state.picker = null; state.error = null; }

  /** Runs `next`, after asking when the form has changes that would be lost. */
  function leaveForm(next) {
    if (!dirty()) return next();
    dialog(t('ui.switch_title'), t('ui.switch_text', M.title(state.form) || t('ui.new.' + state.tab)), t('ui.keep'), t('ui.cancel'), null, next);
  }

  /** New data from the server; a form without changes follows it, one with changes stays. */
  function take(data) {
    var populationStays = populationDirty();
    state.data = data;
    if (data.population) {
      state.populationBase = M.populationForm(data.population);
      if (!populationStays || !state.population) state.population = M.populationForm(data.population);
    }
    if (!data.lists) closeForm();
    if (state.form && state.form.id !== null && !dirty()) {
      var fresh = record(state.form.id);
      if (fresh) openForm(fresh); else closeForm();
    }
  }

  // ---- list ----

  function blipIcon(sprite, colour) {
    var known = window.BlipSprites.has(sprite);
    return el('span', {
      class: 'tw-blip' + (known ? '' : ' is-unknown'), 'aria-hidden': 'true',
      style: window.BlipSprites.vars(sprite) + ';--blip-colour:' + colourOf(colour)[2]
    });
  }
  function colourOf(id) {
    return window.BlipColours.filter(function (c) { return c[0] === Number(id); })[0] || window.BlipColours[0];
  }
  function subline(r) {
    var text = state.tab === 'blip' ? t('ui.blip.sprite_nr', r.sprite) + ', ' + t('ui.colour.' + colourOf(r.colour)[1])
      : state.tab === 'npc' ? r.model
        : r.direct ? t('ui.elevator.passage') : t('ui.elevator.count', (r.floors || []).length);
    return text;
  }

  function renderList() {
    var items = M.filter(state.data.lists && state.data.lists[state.tab], state.search);
    fill($('tw-list'), items.length ? items.map(function (r) {
      var active = !!state.form && state.form.id === r.id;
      return el('button', {
        type: 'button', class: 'te-item tw-item' + (active ? ' is-selected' : ''), 'aria-pressed': active ? 'true' : 'false', key: 'item-' + r.id,
        on: { click: function () { if (!active) leaveForm(function () { openForm(r); render(); }); } }
      }, [
        state.tab === 'blip' ? blipIcon(r.sprite, r.colour) : null,
        el('span', { class: 'te-item__main' }, [
          el('span', { class: 'te-item__title tw-block', text: M.title(r) }),
          el('span', { class: 'te-item__sub' }, [el('span', { class: 'te-item__sub-text', text: subline(r) })])
        ]),
        r.enabled ? null : el('span', { class: 'te-badge', text: t('ui.off') })
      ]);
    }) : [el('div', { class: 'te-empty' }, [el('div', { class: 'te-empty__text', text: t('ui.empty') })])]);
  }

  // ---- form ----

  /** Marks the form as changed without rendering it again (the cursor stays in the field). */
  function touched() {
    state.error = null;
    var error = $('tw-error');
    if (error) error.textContent = '';
    var mark = $('tw-unsaved');
    if (mark) mark.classList.toggle('te-hidden', !dirty());
  }
  function changed() { touched(); renderForm(); }

  function labelOfTarget(floor) {
    if (floor) return floor.label || t('ui.tab.elevator');
    return M.title(state.form) || t('ui.new.' + state.tab);
  }

  function here(target) {
    post('position').then(function (p) {
      if (!p || typeof p.x !== 'number') return toast(t('error.generic'), 'error');
      M.place(target, state.tab, p);
      changed();
    });
  }
  /** target: null = the record itself, a floor index, or 'new' = a floor at the end. */
  function walk(target, label) {
    state.placeTarget = target;
    if (!EMBED) return post('walk', { label: label });
    // te_staff steps aside while the admin walks; the answer comes when the spot is taken or the walk was left
    toHost('hide');
    post('walk', { label: label }).then(function (a) {
      takePlace(a && a.ok ? a.place : false);
      render();
      toHost('show');
    });
  }
  function takePlace(position) {
    var target = state.placeTarget;
    state.placeTarget = null;
    if (!position || !state.form) return;
    if (target === 'new') addFloor(position);
    else M.place(target === null ? state.form : state.form.floors[target], state.tab, position);
  }
  function addFloor(position) {
    var floor = M.floorForm(null);
    // the server names a floor without a label ("Floor 3") in the language of te_world
    state.form.floors.push(M.place(floor, 'elevator', position));
  }
  function teleport(target) {
    post('teleport', { x: M.number(target.x), y: M.number(target.y), z: M.number(target.z) }).then(function (a) {
      if (!a || !a.ok) toast(t('error.' + ((a && a.code) || 'generic')), 'error');
    });
  }

  /** X, Y, Z (and heading) with "set here", "walk there" and "teleport". A pasted vector fills all fields. */
  function positionFields(target, walkTarget, floor, heading) {
    var id = floor ? 'f' + walkTarget + '-' : '';
    function paste(ev) {
      var spot = M.parseSpot((ev.clipboardData || window.clipboardData).getData('text'));
      if (!spot) return;
      ev.preventDefault();
      if (spot.heading === undefined) spot.heading = M.number(target.heading) || 0;
      M.place(target, heading ? 'npc' : 'blip', spot);
      changed();
    }
    function coordinate(name, label) {
      return el('span', { class: 'tw-coord' }, [el('span', { class: 'te-meta', text: label, 'aria-hidden': 'true' }),
        input(target, name, { num: true, key: id + name, label: label, paste: paste, max: 60 })]);
    }
    return el('div', { class: 'tw-position' }, [
      el('div', { class: 'tw-coords' + (heading ? ' tw-coords--4' : '') }, [
        coordinate('x', 'X'), coordinate('y', 'Y'), coordinate('z', 'Z'), heading ? coordinate('heading', t('ui.heading')) : null
      ]),
      el('div', { class: 'tw-actions' }, [
        button(t('ui.here'), { title: t('ui.here_title'), key: id + 'here', on: { click: function () { here(target); } } }, 'pin'),
        button(t('ui.walk'), { title: t('ui.walk_title'), key: id + 'walk', on: { click: function () { walk(walkTarget, labelOfTarget(floor)); } } }, 'person'),
        M.hasSpot(target) ? button(t('ui.go'), { class: 'te-btn--ghost te-btn--sm', title: t('ui.go_title'), key: id + 'go', on: { click: function () { teleport(target); } } }) : null
      ])
    ]);
  }

  function openPicker(name) {
    state.picker = state.picker === name ? null : name;
    state.pickerSearch = '';
    renderForm();
    var search = $('tw-form').querySelector('[data-k="picker-search"]');
    if (search) search.focus();
  }
  function choose(name, value) {
    state.form[name] = value;
    state.picker = null;
    changed();
    var trigger = $('tw-form').querySelector('[data-k="pick-' + name + '"]');
    if (trigger) trigger.focus();
  }
  function trigger(name, children) {
    return el('button', {
      type: 'button', class: 'te-field te-field--select', key: 'pick-' + name, 'aria-expanded': state.picker === name ? 'true' : 'false',
      on: { click: function () { openPicker(name); } }
    }, children);
  }
  function pickerSearch(hint, renderResults) {
    var field = el('input', { type: 'text', value: state.pickerSearch, key: 'picker-search', placeholder: hint, 'aria-label': hint, autocomplete: 'off', spellcheck: 'false' });
    field.addEventListener('input', function () { state.pickerSearch = field.value; renderResults(); });
    return el('span', { class: 'te-field' }, [icon('search'), field]);
  }

  function colourPicker() {
    return el('div', { class: 'tw-picker tw-palette', role: 'group', 'aria-label': t('ui.blip.colour') }, window.BlipColours.map(function (c) {
      var name = t('ui.number', t('ui.colour.' + c[1]), c[0]);
      return el('button', {
        type: 'button', class: 'tw-colour', style: 'background:' + c[2], title: name, 'aria-label': name,
        'aria-pressed': state.form.colour === c[0] ? 'true' : 'false', on: { click: function () { choose('colour', c[0]); } }
      });
    }));
  }
  function spritePicker() {
    var grid = el('div', { class: 'tw-sprites' });
    function results() {
      var q = state.pickerSearch.trim().toLowerCase();
      fill(grid, window.BlipSprites.list.filter(function (s) { return !q || String(s[0]) === q || s[1].indexOf(q) !== -1; }).map(function (s) {
        var name = t('ui.number', s[1], s[0]);
        return el('button', {
          type: 'button', class: 'tw-sprite', title: name, 'aria-label': name, 'aria-pressed': state.form.sprite === s[0] ? 'true' : 'false',
          on: { click: function () { choose('sprite', s[0]); } }
        }, [blipIcon(s[0], state.form.colour), el('span', { text: s[0] })]);
      }));
    }
    results();
    return el('div', { class: 'tw-picker' }, [pickerSearch(t('ui.blip.sprite_search'), results), grid]);
  }
  function modelPicker() {
    var grid = el('div', { class: 'tw-peds' });
    var more = el('div', { class: 'te-meta' });
    function results() {
      var q = state.pickerSearch.trim().toLowerCase();
      var found = window.PedModels.filter(function (p) { return !q || p[0].indexOf(q) !== -1 || p[1].toLowerCase().indexOf(q) !== -1; });
      fill(grid, found.slice(0, MODELS_SHOWN).map(function (p) {
        // without the internet or for an unknown model only the name stays
        var image = el('img', { src: PED_IMAGE + p[0] + '.webp', alt: '', loading: 'lazy', on: { error: function () { image.remove(); } } });
        return el('button', {
          type: 'button', class: 'tw-ped', title: p[0], 'aria-pressed': state.form.model === p[0] ? 'true' : 'false',
          on: { click: function () { choose('model', p[0]); } }
        }, [el('span', { class: 'tw-ped__image' }, [image]), el('span', { class: 'te-truncate', text: p[1] })]);
      }));
      more.textContent = found.length > MODELS_SHOWN ? t('ui.npc.models_more', found.length - MODELS_SHOWN) : t('ui.npc.models_hint');
    }
    results();
    return el('div', { class: 'tw-picker' }, [pickerSearch(t('ui.npc.model_search'), results), grid, more]);
  }

  function blipFields(f) {
    return [
      labelled(t('ui.blip.title'), input(f, 'title', { max: 100 })),
      el('div', { class: 'tw-grid tw-grid--3' }, [
        labelled(t('ui.blip.sprite'), trigger('sprite', [el('span', { class: 'tw-inline' }, [blipIcon(f.sprite, f.colour), el('span', { class: 'te-field__value te-truncate', text: f.sprite })]), icon('chevron')])),
        labelled(t('ui.blip.colour'), trigger('colour', [el('span', { class: 'tw-inline' }, [el('span', { class: 'tw-swatch', style: 'background:' + colourOf(f.colour)[2] }), el('span', { class: 'te-field__value te-truncate', text: t('ui.colour.' + colourOf(f.colour)[1]) })]), icon('chevron')])),
        labelled(t('ui.blip.scale'), input(f, 'scale', { num: true, max: 5 }))
      ]),
      state.picker === 'sprite' ? spritePicker() : state.picker === 'colour' ? colourPicker() : null,
      el('div', { class: 'tw-switches' }, [toggle(t('ui.enabled'), f, 'enabled'), toggle(t('ui.blip.short_range'), f, 'shortRange')]),
      el('div', { class: 'te-label', text: t('ui.position') }),
      positionFields(f, null, null, false)
    ];
  }
  function npcFields(f) {
    return [
      labelled(t('ui.npc.label'), input(f, 'label', { max: 100, hint: t('ui.npc.label_hint') })),
      el('div', { class: 'tw-with-button' }, [
        labelled(t('ui.npc.model'), input(f, 'model', { max: 64, num: true, hint: t('ui.npc.model_hint') })),
        button(t('ui.npc.models'), { class: 'te-btn--secondary', key: 'pick-model', 'aria-expanded': state.picker === 'model' ? 'true' : 'false', on: { click: function () { openPicker('model'); } } })
      ]),
      state.picker === 'model' ? modelPicker() : null,
      labelled(t('ui.npc.scenario'), input(f, 'scenario', { max: 64, num: true, hint: t('ui.npc.scenario_hint') })),
      el('div', { class: 'tw-switches' }, [toggle(t('ui.enabled'), f, 'enabled')]),
      el('div', { class: 'te-label', text: t('ui.position') }),
      positionFields(f, null, null, true),
      f.id !== null ? el('div', { class: 'te-meta', text: t('ui.npc.note') }) : null
    ];
  }

  function floorCard(floor, i, count) {
    var nr = i + 1;
    var options = M.floorOptions(floor);
    function tool(name, label, props) {
      return el('button', Object.assign({ type: 'button', class: 'te-btn te-btn--ghost te-btn--icon te-btn--sm', title: label, 'aria-label': label }, props), [icon(name)]);
    }
    function reorder(to) { return { click: function () { M.move(state.form.floors, i, to); changed(); } }; }
    return el('div', { class: 'tw-floor' }, [
      el('div', { class: 'tw-floor__head' }, [
        el('span', { class: 'te-num te-muted', text: nr }),
        input(floor, 'label', { max: 60, key: 'f' + i + '-label', label: t('ui.floor.label', nr), hint: t('ui.floor.label', nr) }),
        tool('up', t('ui.floor.up', nr), { key: 'f' + i + '-up', disabled: i === 0, on: reorder(i - 1) }),
        tool('down', t('ui.floor.down', nr), { key: 'f' + i + '-down', disabled: i === count - 1, on: reorder(i + 1) }),
        tool('close', t('ui.floor.remove', nr), { key: 'f' + i + '-remove', on: { click: function () { state.form.floors.splice(i, 1); changed(); } } })
      ]),
      positionFields(floor, i, floor, true),
      button(options ? t('ui.floor.options_count', options) : t('ui.floor.options'), {
        class: 'te-btn--ghost te-btn--sm tw-options', key: 'f' + i + '-options', 'aria-expanded': floor.open ? 'true' : 'false',
        on: { click: function () { floor.open = !floor.open; renderForm(); } }
      }, floor.open ? 'up' : 'down'),
      floor.open ? el('div', { class: 'tw-grid' }, [
        labelled(t('ui.floor.description'), input(floor, 'description', { max: 100, key: 'f' + i + '-description', hint: t('ui.floor.description_hint') })),
        labelled(t('ui.floor.jobs'), input(floor, 'jobs', { max: 300, num: true, key: 'f' + i + '-jobs', hint: t('ui.floor.jobs_hint') })),
        toggle(t('ui.floor.arrival_only'), floor, 'arrivalOnly', { key: 'arrival-' + i, run: touched })
      ]) : null
    ]);
  }
  function elevatorFields(f) {
    return [
      labelled(t('ui.elevator.name'), input(f, 'name', { max: 100, hint: t('ui.elevator.name_hint') })),
      el('div', { class: 'tw-switches' }, [toggle(t('ui.enabled'), f, 'enabled'), toggle(t('ui.elevator.direct'), f, 'direct')]),
      el('div', {}, [
        el('div', { class: 'te-label', text: t('ui.elevator.floors') + ' (' + f.floors.length + ')' }),
        el('div', { class: 'te-meta', text: t('ui.elevator.floors_hint') })
      ])
    ].concat(f.floors.map(function (floor, i) { return floorCard(floor, i, f.floors.length); }), [
      el('div', { class: 'tw-actions' }, [
        button(t('ui.elevator.add_here'), { key: 'floor-here', title: t('ui.here_title'), on: { click: function () {
          post('position').then(function (p) {
            if (!p || typeof p.x !== 'number') return toast(t('error.generic'), 'error');
            addFloor(p);
            changed();
          });
        } } }, 'plus'),
        button(t('ui.elevator.add_walk'), { key: 'floor-walk', title: t('ui.walk_title'), on: { click: function () {
          walk('new', t('ui.floor.label', f.floors.length + 1));
        } } }, 'person')
      ])
    ]);
  }

  function renderForm() {
    var f = state.form;
    if (!f) {
      return fill($('tw-form'), [el('div', { class: 'te-empty tw-pick' }, [icon('pin'), el('div', { class: 'te-empty__text', text: t('ui.pick') })])]);
    }
    var name = f.id === null ? t('ui.new.' + state.tab) : M.title(state.base) || '#' + f.id;
    var fields = state.tab === 'blip' ? blipFields(f) : state.tab === 'npc' ? npcFields(f) : elevatorFields(f);
    var old = $('tw-fields');
    var top = old ? old.scrollTop : 0;
    fill($('tw-form'), [
      el('div', { class: 'tw-form-head' }, [
        el('div', { class: 'te-h3 te-truncate', text: name }),
        f.id === null ? null : el('span', { class: 'te-meta te-num', text: '#' + f.id }),
        el('span', { class: 'te-badge te-badge--warn' + (dirty() ? '' : ' te-hidden'), id: 'tw-unsaved', text: t('ui.unsaved') })
      ]),
      el('div', { class: 'tw-fields', id: 'tw-fields' }, fields),
      el('div', { class: 'tw-foot' }, [
        el('div', { class: 'tw-error', id: 'tw-error', role: 'alert', text: state.error || '' }),
        f.id === null ? null : button(t('ui.delete'), {
          class: 'te-btn--danger', key: 'delete', disabled: state.busy || !rights().delete,
          title: rights().delete ? null : t('ui.delete_ace', state.data.deleteAce), on: { click: remove }
        }),
        el('span', { class: 'te-spacer' }),
        button(t('ui.cancel'), { class: 'te-btn--ghost', key: 'cancel', disabled: state.busy, on: { click: function () { leaveForm(function () { closeForm(); render(); }); } } }),
        button(t('ui.save'), { class: 'te-btn--primary', key: 'save', disabled: state.busy, on: { click: save } }, 'check')
      ])
    ]);
    $('tw-fields').scrollTop = top;
  }

  /** Sends a change; done(answer) runs before the page shows the new state. */
  function send(name, body, done, text) {
    if (state.busy) return;
    state.busy = true;
    state.error = null;
    render();
    post(name, body).then(function (answer) {
      state.busy = false;
      if (answer && answer.ok) {
        done(answer);
        take(answer.data);
        toast(text);
      } else {
        state.error = t('error.' + ((answer && answer.code) || 'generic'));
      }
      render();
    });
  }
  function save() {
    var code = M.problem(state.tab, state.form);
    if (code) { state.error = t('error.' + code); return renderForm(); }
    send('save', { kind: state.tab, data: M.payload(state.tab, state.form) }, function (answer) {
      state.form.id = answer.id;
      state.base = JSON.parse(JSON.stringify(state.form));
    }, t('ui.saved'));
  }
  function remove() {
    dialog(t('ui.delete_title', M.title(state.base) || '#' + state.form.id), t('ui.delete_text'), t('ui.keep'), t('ui.delete'), null, function () {
      send('delete', { kind: state.tab, id: state.form.id }, closeForm, t('ui.deleted'));
    });
  }

  // ---- population ----

  function density(key) {
    var form = state.population;
    var number = el('input', { type: 'text', inputmode: 'numeric', value: form[key], maxlength: 3, key: 'n-' + key, 'aria-label': t('ui.pop.percent', t('ui.pop.' + key)) });
    var range = el('input', { type: 'range', min: 0, max: M.MAX_PERCENT, value: form[key], key: 'r-' + key, 'aria-label': t('ui.pop.' + key) });
    var words = el('div', { class: 'te-meta tw-say', text: t(M.say(key, form[key])) });
    function set(v, from) {
      form[key] = M.percent(v);
      if (from !== number) number.value = form[key];
      if (from !== range) range.value = form[key];
      words.textContent = t(M.say(key, form[key]));
      populationTouched();
    }
    range.addEventListener('input', function () { set(range.value, range); });
    number.addEventListener('input', function () { set(number.value, number); });
    number.addEventListener('blur', function () { number.value = form[key]; });
    return el('div', { class: 'te-slider tw-density' }, [
      el('div', { class: 'te-slider__head' }, [
        el('div', {}, [el('div', { class: 'te-label', text: t('ui.pop.' + key) }), el('div', { class: 'te-meta', text: t('ui.pop.' + key + '_hint') })]),
        el('span', { class: 'te-field te-field--num tw-percent' }, [number, el('span', { class: 'te-meta', text: '%' })])
      ]),
      range, words
    ]);
  }
  function populationTouched() {
    state.error = null;
    $('tw-error').textContent = '';
    $('tw-pop-unsaved').classList.toggle('te-hidden', !populationDirty());
    $('tw-load').textContent = t(M.load(state.population));
  }
  function notice(kind, title, text) {
    return el('div', { class: 'tw-notice tw-notice--' + kind, role: 'note' }, [icon(kind === 'warn' ? 'warn' : 'info'),
      el('div', {}, [title ? el('div', { class: 'te-label', text: title }) : null, el('div', { class: 'te-meta', text: text })])]);
  }

  function renderPopulation() {
    var live = state.data.population;
    if (!live) return;
    var control = { enabled: live.enabled === true };
    function preset(value) {
      return { click: function () { state.population = M.preset(state.population, value); renderPopulation(); } };
    }
    fill($('tw-population'), [el('div', { class: 'tw-pop' }, [
      el('div', { class: 'tw-fields', id: 'tw-fields-pop' }, [
        live.oneSync ? null : notice('warn', t('ui.pop.onesync.title'), t('ui.pop.onesync.text')),
        el('div', { class: 'tw-card' }, [
          toggle(t('ui.pop.control'), control, 'enabled', { key: 'control', run: function () {
            send('populationControl', { enabled: control.enabled }, function () {}, t('ui.saved'));
          } }),
          el('div', { class: 'te-meta', text: control.enabled ? t('ui.pop.control_hint') : t('ui.pop.control_hint') + ' ' + t('ui.pop.control_off') })
        ]),
        el('div', { class: 'tw-pop-head' }, [
          el('div', {}, [el('div', { class: 'te-h3', text: t('ui.pop.density') }), el('div', { class: 'te-meta', text: t('ui.pop.density_hint') })]),
          el('div', { class: 'tw-actions' }, [
            button(t('ui.pop.all_off'), { key: 'preset-0', on: preset(0) }),
            button(t('ui.pop.story'), { key: 'preset-100', on: preset(100) })
          ])
        ]),
        el('div', { class: 'tw-densities' }, M.DENSITIES.map(density)),
        el('div', { class: 'te-meta tw-load', id: 'tw-load', text: t(M.load(state.population)) }),
        el('div', {}, [el('div', { class: 'te-h3', text: t('ui.pop.ai') }), el('div', { class: 'te-meta', text: t('ui.pop.ai_hint') })]),
        el('div', { class: 'tw-services' }, M.SWITCHES.map(function (key) {
          return el('div', { class: 'tw-service' }, [
            toggle(t('ui.pop.' + key), state.population, key, { key: key, run: populationTouched }),
            el('div', { class: 'te-meta', text: t('ui.pop.' + key + '_hint') })
          ]);
        }))
      ]),
      el('div', { class: 'tw-foot' }, [
        el('span', { class: 'te-badge te-badge--warn' + (populationDirty() ? '' : ' te-hidden'), id: 'tw-pop-unsaved', text: t('ui.unsaved') }),
        el('div', { class: 'tw-error', id: 'tw-error', role: 'alert', text: state.error || '' }),
        el('span', { class: 'te-spacer' }),
        button(t('ui.cancel'), { class: 'te-btn--ghost', key: 'cancel', disabled: state.busy, on: { click: function () {
          state.population = Object.assign({}, state.populationBase);
          state.error = null;
          renderPopulation();
        } } }),
        button(t('ui.save'), { class: 'te-btn--primary', key: 'save', disabled: state.busy, on: { click: function () {
          send('population', { values: state.population }, function () { state.populationBase = state.population; }, t('ui.saved'));
        } } }, 'check')
      ])
    ])]);
  }

  // ---- page ----

  function tabs() { return (rights().edit ? M.KINDS : []).concat(rights().population ? ['population'] : []); }
  function setTab(tab) {
    if (tab === state.tab) return;
    leaveForm(function () {
      state.tab = tab;
      state.search = '';
      closeForm();
      render();
    });
  }
  function renderTabs() {
    var list = tabs();
    fill($('tw-tabs'), list.map(function (tab, i) {
      var active = tab === state.tab;
      return el('button', {
        type: 'button', class: 'te-tab', role: 'tab', 'aria-selected': active ? 'true' : 'false', tabindex: active ? 0 : -1, key: 'tab-' + tab,
        on: {
          click: function () { setTab(tab); },
          keydown: function (ev) {
            var step = ev.key === 'ArrowRight' ? 1 : ev.key === 'ArrowLeft' ? -1 : 0;
            if (!step) return;
            var next = list[(i + step + list.length) % list.length];
            setTab(next);
            var target = $('tw-tabs').querySelector('[data-k="tab-' + state.tab + '"]');
            if (target) target.focus();
          }
        }
      }, [el('span', { text: t('ui.tab.' + tab) }),
        tab !== 'population' ? el('span', { class: 'te-tab__count', text: state.data.lists[tab].length }) : null]);
    }));
  }

  function render() {
    renderTabs();
    $('tw-records').classList.toggle('te-hidden', !editing());
    $('tw-population').classList.toggle('te-hidden', editing());
    if (editing()) {
      // one id tw-error at a time: the hidden half is emptied
      $('tw-population').textContent = '';
      $('tw-new-text').textContent = t('ui.new.' + state.tab);
      if ($('tw-search').value !== state.search) $('tw-search').value = state.search;
      renderList();
      renderForm();
    } else {
      $('tw-form').textContent = '';
      renderPopulation();
    }
  }

  function applyTexts() {
    document.querySelectorAll('[data-t]').forEach(function (e) { e.textContent = t(e.getAttribute('data-t')); });
    document.querySelectorAll('[data-t-placeholder]').forEach(function (e) { e.placeholder = t(e.getAttribute('data-t-placeholder')); });
    document.querySelectorAll('[data-t-label]').forEach(function (e) { e.setAttribute('aria-label', t(e.getAttribute('data-t-label'))); });
  }

  var unEsc = null;
  function close() {
    if (EMBED) { post('embedClose'); toHost('close'); } else post('close');
  }

  function open(message) {
    state.texts = message.texts || {};
    document.documentElement.lang = message.locale || 'en';
    applyTexts();
    state.busy = false;
    state.error = null;
    take(message.data);
    if (message.place !== undefined) takePlace(message.place);
    var available = tabs();
    var wanted = message.tab === 'population' ? 'population' : editing() ? state.tab : 'blip';
    if (available.indexOf(wanted) === -1) wanted = available[0];
    // the command for the other half: an open form with changes keeps its tab
    if (wanted !== state.tab && !dirty()) { state.tab = wanted; closeForm(); }
    if (available.indexOf(state.tab) === -1) { closeForm(); state.tab = available[0]; }
    render();
    $('stage').classList.remove('te-hidden');
    if (window.TEIcons) TEIcons.mount(document.body);
    TEUI.mesh.refresh();
    if (!unEsc) unEsc = TEUI.esc(close);
  }
  function hide() {
    if (closeDialog) closeDialog();
    $('stage').classList.add('te-hidden');
    if (unEsc) { unEsc(); unEsc = null; }
  }

  window.addEventListener('message', function (ev) {
    var d = ev.data || {};
    if (d.action === 'open') open(d);
    else if (d.action === 'close') hide();
  });
  function embedOpen(lang) {
    post('embedOpen', { lang: lang, tool: EMBED_TOOL ? decodeURIComponent(EMBED_TOOL) : '' }).then(function (a) {
      if (a && a.ok) open(a);
      else toast(t('error.' + ((a && a.code) || 'generic')), 'error');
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
  if (EMBED) {
    document.body.classList.add('is-embedded');
    document.documentElement.classList.add('te-embedded');
    var embedLang = 'en', embedded = false;
    window.addEventListener('message', function (ev) {
      var d = ev.data;
      if (ev.source !== window.parent || !d || typeof d.teAdmin !== 'string') return;
      if (d.teAdmin === 'init') {
        hostOrigin = ev.origin;
        if (d.theme) TEUI.theme(d.theme);
        hostTokens(d.tokens);
        embedLang = d.lang || embedLang;
        embedded = true;
        embedOpen(embedLang);
      } else if (d.teAdmin === 'theme' && d.theme) {
        TEUI.theme(d.theme);
        hostTokens(d.tokens);
      } else if (d.teAdmin === 'locale' && embedded) {
        embedLang = d.lang || embedLang;
        embedOpen(embedLang);
      } else if (d.teAdmin === 'refresh' && embedded) {
        post('refresh').then(function (a) { if (a && a.ok) { take(a.data); render(); } });
      }
    });
    toHost('ready');
  }
  TEUI.listen();

  $('tw-close').addEventListener('click', close);
  $('tw-refresh').addEventListener('click', function () {
    post('refresh').then(function (a) {
      if (a && a.ok) { take(a.data); render(); } else toast(t('error.' + ((a && a.code) || 'generic')), 'error');
    });
  });
  $('tw-new').addEventListener('click', function () {
    leaveForm(function () {
      openForm(null);
      render();
      var first = $('tw-fields').querySelector('input[type="text"]');
      if (first) first.focus();
    });
  });
  $('tw-search').addEventListener('input', function (ev) { state.search = ev.target.value; renderList(); });
  // embedded, te_staff holds the window; the ready signal belongs to this resource's own ui_page only
  if (!EMBED) TEUI.ready();
})();
