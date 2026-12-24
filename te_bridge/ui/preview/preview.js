/* TE UI 5 preview page only (preview.html): switches, texts (en/de), the small
   interactions of the sample components. Every theme switch goes through
   TEUI.theme(), like a NUI page in the game. Plain script, runs from file://. */
(function () {
  'use strict';

  var root = document.documentElement;
  var ACCENTS = { slate: '#9fb0c6', green: '#56b530' };
  var SAMPLE_LOGO = 'preview/sample-logo.svg';
  var EMBED = /[?&]embed=1/.test(location.search);
  if (EMBED) root.classList.add('pv-embed');

  var state = {
    accentPreset: 'slate', accentFree: '#d4844a', font: 'fira', corners: 'sharp', motion: 'normal',
    glow: 'off', surface: 'opaque', scale: '1', logoPreset: 'none', currency: 'USD', numberLocale: '',
    scene: 'night', lang: 'en'
  };

  function $(id) { return document.getElementById(id); }
  function each(sel, fn, ctx) { Array.prototype.forEach.call((ctx || document).querySelectorAll(sel), fn); }

  /* ------------------------------------------------------------ theme */
  function accentHex() { return state.accentPreset === 'free' ? state.accentFree : ACCENTS[state.accentPreset] || ACCENTS.slate; }
  function themeObject() {
    return {
      accent: accentHex(), font: state.font, corners: state.corners, motion: state.motion, glow: state.glow,
      surface: state.surface, scale: Number(state.scale),
      /* a file name, like an operator would configure it; resolved to nui://… */
      logo: state.logoPreset === 'sample' ? 'sample-logo.svg' : '',
      currency: state.currency, numberLocale: state.numberLocale
    };
  }

  function apply() {
    root.lang = state.lang;
    root.setAttribute('data-scene', state.scene);
    var t = TEUI.theme(themeObject());
    /* PREVIEW ONLY: nui:// does not load in a browser; point the logo at the
       local sample instead. In the game TEUI.theme alone is enough. */
    if (t.logo) {
      root.style.setProperty('--te-logo', 'url("' + SAMPLE_LOGO + '")');
      each('img[data-te-logo]', function (img) { img.src = SAMPLE_LOGO; img.hidden = false; });
    }
    texts();
    formats();
    swatches();
    contrast();
    pressed();
    syncInputs();
    pushFrames(t);
    writeUrl();
  }

  /* ------------------------------------------------------------ texts */
  function texts() {
    var de = state.lang === 'de';
    document.title = 'TE UI 5 – ' + (de ? 'Vorschau' : 'Preview');
    each('[data-de]', function (el) {
      if (!el.hasAttribute('data-en')) el.setAttribute('data-en', el.textContent);
      el.textContent = de ? el.getAttribute('data-de') : el.getAttribute('data-en');
    });
    each('[data-de-attr]', function (el) {
      el.getAttribute('data-de-attr').split(';').forEach(function (pair) {
        var i = pair.indexOf(':'), name = pair.slice(0, i), val = pair.slice(i + 1);
        var keep = 'data-en-' + name;
        if (!el.hasAttribute(keep)) el.setAttribute(keep, el.getAttribute(name) || '');
        el.setAttribute(name, de ? val : el.getAttribute(keep));
      });
    });
  }

  /* ------------------------------------------------------------ numbers */
  function formats() {
    each('[data-money]', function (el) { el.textContent = TEUI.fmt.money(+el.getAttribute('data-money')); });
    each('[data-num]', function (el) { el.textContent = TEUI.fmt.number(+el.getAttribute('data-num')); });
    each('[data-date]', function (el) { el.textContent = TEUI.fmt.date(el.getAttribute('data-date') + 'T12:00:00Z', { timeZone: 'UTC', year: 'numeric', month: '2-digit', day: '2-digit' }); });
    var out = $('pv-fmt');
    if (out) {
      out.innerHTML = '';
      [TEUI.fmt.money(1234567.891), TEUI.fmt.number(12500.5), TEUI.fmt.date(new Date())].forEach(function (s, i) {
        if (i) out.appendChild(document.createTextNode(' · '));
        var b = document.createElement('b'); b.textContent = s; out.appendChild(b);
      });
    }
  }

  /* ------------------------------------------------------------ colours */
  function chip(bg, fg, label, name) {
    var d = document.createElement('div'); d.className = 'pv-swatch';
    var c = document.createElement('div'); c.className = 'pv-swatch__chip';
    c.style.background = bg; c.style.color = fg || 'var(--te-fg)'; c.textContent = label || '';
    var n = document.createElement('div'); n.className = 'pv-swatch__name'; n.textContent = name;
    d.appendChild(c); d.appendChild(n); return d;
  }
  function swatches() {
    var a = $('pv-accent-swatches'), s = $('pv-signal-swatches'), f = $('pv-surface-swatches');
    if (!a) return;
    var sh = TEUI.accentShades(accentHex());
    a.innerHTML = '';
    a.appendChild(chip('var(--te-accent)', 'var(--te-accent-ink)', 'Aa ink', 'accent ' + sh.base));
    a.appendChild(chip('var(--te-accent-hi)', 'var(--te-accent-ink)', '', 'accent-hi ' + sh.hi));
    a.appendChild(chip('var(--te-accent-lo)', 'var(--te-accent-ink)', '', 'accent-lo ' + sh.lo));
    a.appendChild(chip('var(--te-accent-solid)', '#ffffff', 'Aa white', 'accent-solid ' + sh.solid));
    a.appendChild(chip('var(--te-panel)', 'var(--te-accent-text)', 'Aa text', 'accent-text ' + sh.text));
    a.appendChild(chip('var(--te-accent-wash)', 'var(--te-accent-text)', 'wash', 'accent-wash'));
    var edge = chip('transparent', 'var(--te-fg-2)', 'edge', 'accent-edge');
    edge.firstChild.style.boxShadow = 'inset 0 0 0 2px var(--te-accent-edge)';
    a.appendChild(edge);
    s.innerHTML = '';
    ['ok', 'warn', 'bad', 'info'].forEach(function (k) {
      s.appendChild(chip('var(--te-' + k + ')', 'var(--te-bg)', k, '--te-' + k));
      s.appendChild(chip('var(--te-' + k + '-solid)', '#ffffff', 'Aa white', '--te-' + k + '-solid'));
      s.appendChild(chip('var(--te-panel)', 'var(--te-' + k + '-text)', 'Aa text', '--te-' + k + '-text'));
    });
    f.innerHTML = '';
    ['bg', 'panel', 'pop', 'raised', 'sunk'].forEach(function (k) { f.appendChild(chip('var(--te-' + k + ')', 'var(--te-fg)', '', '--te-' + k)); });
    ['fg', 'fg-2', 'fg-3', 'fg-4', 'fg-5'].forEach(function (k) { f.appendChild(chip('var(--te-panel)', 'var(--te-' + k + ')', 'Aa', '--te-' + k)); });
  }
  function contrast() {
    var out = $('pv-contrast');
    if (!out) return;
    var sh = TEUI.accentShades(accentHex());
    var rows = [['ink/accent', TEUI.contrast(sh.ink, sh.base)], ['text/panel', TEUI.contrast(sh.text, '#131412')],
      ['white/solid', TEUI.contrast('#ffffff', sh.solid)], ['accent/panel', TEUI.contrast(sh.base, '#131412')]];
    out.innerHTML = '';
    rows.forEach(function (r, i) {
      if (i) out.appendChild(document.createTextNode(' · '));
      out.appendChild(document.createTextNode(r[0] + ' '));
      var b = document.createElement('b');
      var min = r[0] === 'accent/panel' ? 3 : 4.5;
      b.className = r[1] < min ? 'is-bad' : '';
      b.textContent = r[1].toFixed(1) + ':1';
      out.appendChild(b);
    });
  }

  /* ------------------------------------------------------------ switches */
  function pressed() {
    each('[data-set]', function (b) {
      b.setAttribute('aria-pressed', String(state[b.getAttribute('data-set')] === b.getAttribute('data-val')));
    });
  }
  function syncInputs() {
    if ($('pv-scale')) $('pv-scale').value = String(Number(state.scale));
    if ($('pv-currency')) $('pv-currency').value = state.currency;
    if ($('pv-locale')) $('pv-locale').value = state.numberLocale;
    if ($('pv-accent-free')) $('pv-accent-free').value = state.accentFree;
  }
  function set(key, val) { state[key] = val; apply(); }

  each('[data-set]', function (b) {
    b.addEventListener('click', function () {
      var key = b.getAttribute('data-set');
      var old = state.motion;
      set(key, b.getAttribute('data-val'));
      if (key === 'font' || key === 'corners' || (key === 'motion' && old !== state.motion)) TEUI.mesh.refresh();
    });
  });
  if ($('pv-accent-free')) $('pv-accent-free').addEventListener('input', function (e) { state.accentFree = e.target.value; set('accentPreset', 'free'); });
  if ($('pv-scale')) $('pv-scale').addEventListener('change', function (e) { set('scale', e.target.value); TEUI.mesh.refresh(); frames(); });
  if ($('pv-currency')) $('pv-currency').addEventListener('change', function (e) { set('currency', e.target.value); });
  if ($('pv-locale')) $('pv-locale').addEventListener('change', function (e) { set('numberLocale', e.target.value); });

  /* ------------------------------------------------------------ URL */
  function readUrl() {
    var q = new URLSearchParams(location.search);
    var acc = q.get('accent');
    if (acc) {
      if (ACCENTS[acc]) state.accentPreset = acc;
      else if (/^#?[0-9a-fA-F]{6}$/.test(acc)) { state.accentPreset = 'free'; state.accentFree = '#' + acc.replace('#', '').toLowerCase(); }
    }
    ['font', 'corners', 'motion', 'glow', 'surface', 'scale', 'currency', 'numberLocale', 'scene', 'lang'].forEach(function (k) {
      if (q.get(k) !== null) state[k] = q.get(k);
    });
    if (q.get('logo')) state.logoPreset = q.get('logo') === 'sample' ? 'sample' : 'none';
  }
  function urlParams() {
    var p = new URLSearchParams();
    p.set('accent', state.accentPreset === 'free' ? state.accentFree.replace('#', '') : state.accentPreset);
    ['font', 'corners', 'motion', 'glow', 'surface', 'scale', 'currency', 'numberLocale', 'scene', 'lang'].forEach(function (k) { p.set(k, state[k]); });
    p.set('logo', state.logoPreset);
    return p;
  }
  function writeUrl() {
    if (EMBED) return;
    try { history.replaceState(null, '', '?' + urlParams().toString() + location.hash); } catch (e) { /* file:// may refuse */ }
  }

  /* ------------------------------------------------------------ interactions */
  each('[data-tabs]', function (list) {
    var tabs = Array.prototype.slice.call(list.querySelectorAll('[role="tab"]'));
    function select(tab) {
      tabs.forEach(function (x) {
        var on = x === tab;
        x.setAttribute('aria-selected', String(on)); x.tabIndex = on ? 0 : -1;
        var p = x.getAttribute('aria-controls'); if (p && $(p)) $(p).hidden = !on;
      });
    }
    tabs.forEach(function (tab, i) {
      tab.addEventListener('click', function () { select(tab); });
      tab.addEventListener('keydown', function (e) {
        var d = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
        if (!d) return;
        var n = tabs[(i + d + tabs.length) % tabs.length]; select(n); n.focus(); e.preventDefault();
      });
    });
  });

  each('[data-select-list]', function (list) {
    var items = Array.prototype.slice.call(list.querySelectorAll('.te-item:not(.is-disabled)'));
    function select(it) {
      items.forEach(function (x) { var on = x === it; x.classList.toggle('is-selected', on); x.setAttribute('aria-selected', String(on)); x.tabIndex = on ? 0 : -1; });
    }
    items.forEach(function (it, i) {
      it.addEventListener('click', function (e) { if (e.target.closest('.te-star')) return; select(it); });
      it.addEventListener('keydown', function (e) {
        var d = e.key === 'ArrowDown' ? 1 : e.key === 'ArrowUp' ? -1 : 0;
        if (!d) return;
        var n = items[(i + d + items.length) % items.length]; select(n); n.focus(); e.preventDefault();
      });
    });
  });
  each('.te-star', function (s) {
    s.setAttribute('aria-pressed', String(s.classList.contains('is-active')));
    s.addEventListener('click', function () { var on = !s.classList.contains('is-active'); s.classList.toggle('is-active', on); s.setAttribute('aria-pressed', String(on)); });
  });
  each('[data-select-tiles]', function (grid) {
    var tiles = Array.prototype.slice.call(grid.querySelectorAll('.te-tile:not(.is-locked), .pv-coinshop__card'));
    function select(tl) { tiles.forEach(function (x) { var on = x === tl; x.classList.toggle('is-selected', on); x.setAttribute('aria-pressed', String(on)); }); }
    tiles.forEach(function (tl) {
      tl.addEventListener('click', function () { select(tl); });
      tl.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { select(tl); e.preventDefault(); } });
    });
  });
  each('[data-seg]', function (b) {
    b.addEventListener('click', function () {
      each('[data-seg]', function (x) { var on = x === b; x.classList.toggle('is-active', on); x.setAttribute('aria-pressed', String(on)); }, b.parentNode);
    });
  });
  if ($('sl-vol')) $('sl-vol').addEventListener('input', function (e) { $('sl-vol-out').textContent = e.target.value + ' %'; });
  each('[data-step]', function (b) {
    b.addEventListener('click', function () {
      var out = $('st-val');
      out.textContent = Math.max(0, Math.min(99, +out.textContent + +b.getAttribute('data-step')));
    });
  });

  // Dropdown, Escape closes it before anything behind it (TEUI.esc stack)
  each('[data-dropdown]', function (dd) {
    var btn = dd.querySelector('button'), menu = dd.querySelector('.te-dropdown__menu');
    var opts = Array.prototype.slice.call(menu.querySelectorAll('[role="option"]'));
    var offEsc = null;
    function open(on) {
      if (on === !menu.hidden) return;
      menu.hidden = !on; btn.setAttribute('aria-expanded', String(on));
      if (on) {
        menu.classList.add('te-enter');
        requestAnimationFrame(function () { menu.classList.add('te-enter--in'); });
        (menu.querySelector('.is-selected') || opts[0]).focus();
        offEsc = TEUI.esc(function () { open(false); btn.focus(); });
      } else {
        menu.classList.remove('te-enter', 'te-enter--in');
        if (offEsc) { offEsc(); offEsc = null; }
      }
    }
    function choose(o) {
      opts.forEach(function (x) { var on = x === o; x.classList.toggle('is-selected', on); x.setAttribute('aria-selected', String(on)); });
      var src = o.querySelector('[data-de]'), val = $('dd-value');
      val.setAttribute('data-de', src.getAttribute('data-de'));
      val.setAttribute('data-en', src.getAttribute('data-en') || src.textContent);
      val.textContent = src.textContent;
      open(false); btn.focus();
    }
    btn.addEventListener('click', function () { open(menu.hidden); });
    opts.forEach(function (o, i) {
      o.addEventListener('click', function () { choose(o); });
      o.addEventListener('keydown', function (e) {
        if (e.key === 'ArrowDown') { opts[(i + 1) % opts.length].focus(); e.preventDefault(); }
        else if (e.key === 'ArrowUp') { opts[(i - 1 + opts.length) % opts.length].focus(); e.preventDefault(); }
        else if (e.key === 'Enter' || e.key === ' ') { choose(o); e.preventDefault(); }
      });
    });
    document.addEventListener('click', function (e) { if (!dd.contains(e.target)) open(false); });
  });

  each('[role="menu"]', function (m) {
    var items = Array.prototype.slice.call(m.querySelectorAll('[role="menuitem"]'));
    items.forEach(function (it, i) {
      it.addEventListener('keydown', function (e) {
        var d = e.key === 'ArrowDown' ? 1 : e.key === 'ArrowUp' ? -1 : 0;
        if (!d) return;
        items.forEach(function (x) { x.tabIndex = -1; });
        var n = items[(i + d + items.length) % items.length]; n.tabIndex = 0; n.focus(); e.preventDefault();
      });
    });
  });

  // Modal with focus trap; Escape via TEUI.esc
  var scrim = $('pv-scrim'), modal = scrim && scrim.querySelector('.te-modal'), opener = null, offModalEsc = null;
  function openModal() {
    opener = document.activeElement;
    scrim.hidden = false;
    scrim.classList.add('te-enter'); modal.classList.add('te-enter');
    requestAnimationFrame(function () { scrim.classList.add('te-enter--in'); modal.classList.add('te-enter--in'); });
    modal.querySelector('[data-close]').focus();
    offModalEsc = TEUI.esc(closeModal);
  }
  function closeModal() {
    if (offModalEsc) { offModalEsc(); offModalEsc = null; }
    modal.classList.add('is-leaving');
    scrim.classList.remove('te-enter--in'); modal.classList.remove('te-enter--in');
    setTimeout(function () {
      scrim.hidden = true; scrim.classList.remove('te-enter'); modal.classList.remove('te-enter', 'is-leaving');
      if (opener) opener.focus();
    }, 140);
  }
  if (scrim) {
    $('open-modal').addEventListener('click', openModal);
    each('[data-close]', function (b) { b.addEventListener('click', closeModal); }, scrim);
    scrim.addEventListener('click', function (e) { if (e.target === scrim) closeModal(); });
    scrim.addEventListener('keydown', function (e) {
      if (e.key !== 'Tab') return;
      var f = modal.querySelectorAll('button, input'), first = f[0], last = f[f.length - 1];
      if (e.shiftKey && document.activeElement === first) { last.focus(); e.preventDefault(); }
      else if (!e.shiftKey && document.activeElement === last) { first.focus(); e.preventDefault(); }
    });
  }

  // Toasts
  var kinds = [['info', 'info', 'Notice', 'Hinweis'], ['ok', 'success', 'Saved', 'Gespeichert'],
    ['warn', 'alert', 'Low fuel', 'Wenig Treibstoff'], ['error', 'close', 'Failed', 'Fehlgeschlagen']], next = 0;
  if ($('fire-toast')) $('fire-toast').addEventListener('click', function () {
    var k = kinds[next++ % kinds.length], box = $('pv-toasts');
    var el = document.createElement('div');
    el.className = 'te-toast te-toast--' + k[0] + ' te-enter';
    el.innerHTML = '<span class="te-toast__icon" data-icon="' + k[1] + '"></span><div><div class="te-toast__title"></div><div class="te-toast__text"></div></div>';
    el.querySelector('.te-toast__title').textContent = state.lang === 'de' ? k[3] : k[2];
    el.querySelector('.te-toast__text').textContent = TEUI.fmt.date(new Date(), { hour: '2-digit', minute: '2-digit', second: '2-digit' });
    box.appendChild(el); TEIcons.mount(el);
    requestAnimationFrame(function () { requestAnimationFrame(function () { el.classList.add('te-enter--in'); }); });
    setTimeout(function () { el.classList.add('is-leaving'); el.classList.remove('te-enter--in'); setTimeout(function () { el.remove(); }, 220); }, 3200);
  });

  /* ------------------------------------------------------------ states */
  function stateRow(label, cells) {
    var row = document.createElement('div'); row.className = 'pv-wrap';
    var l = document.createElement('span'); l.className = 'te-label'; l.style.minWidth = '110px'; l.textContent = label;
    row.appendChild(l);
    cells.forEach(function (c) {
      var w = document.createElement('div'); w.className = 'te-col'; w.style.gap = '4px';
      var tag = document.createElement('span'); tag.className = 'pv-state'; tag.textContent = c[0];
      w.appendChild(tag); w.insertAdjacentHTML('beforeend', c[1]); row.appendChild(w);
    });
    return row;
  }
  function buildStates() {
    var box = $('pv-states');
    if (!box) return;
    ['primary', 'secondary', 'ghost', 'danger'].forEach(function (v) {
      var b = function (cls, extra) { return '<button type="button" class="te-btn te-btn--' + v + ' ' + cls + '"' + (extra || '') + '>' + v + '</button>'; };
      box.appendChild(stateRow('te-btn--' + v, [['rest', b('')], ['hover', b('pv-hover')], ['focus', b('pv-focus')], ['disabled', b('', ' disabled')]]));
    });
    var f = function (cls, val, extra) { return '<div class="te-field ' + cls + '" style="width:180px"><input type="text" value="' + val + '" aria-label="field"' + (extra || '') + '></div>'; };
    box.appendChild(stateRow('te-field', [['rest', f('', 'TE 1042')], ['focus', f('pv-focus', 'TE 1042')], ['disabled', f('is-disabled', 'TE 1042', ' disabled')], ['invalid', f('te-field--invalid', 'TE 1', ' aria-invalid="true"')]]));
    var t = function (cls, sel) { return '<div class="te-tabs" style="padding:0"><button type="button" class="te-tab ' + cls + '" aria-selected="' + sel + '">Tab</button></div>'; };
    box.appendChild(stateRow('te-tab', [['rest', t('', false)], ['hover', t('pv-hover', false)], ['focus', t('pv-focus', false)], ['selected', t('', true)]]));
    var it = function (cls) { return '<div class="te-item ' + cls + '" style="width:200px"><span class="te-item__icon" data-icon="car"></span><div class="te-item__main"><div class="te-item__title">Sultan RS</div></div></div>'; };
    box.appendChild(stateRow('te-item', [['rest', it('')], ['hover', it('pv-hover')], ['focus', it('pv-focus')], ['selected', it('is-selected')], ['disabled', it('is-disabled')]]));
    var ch = function (cls, extra) { return '<label class="te-check ' + cls + '"><input type="checkbox"' + (extra || '') + '><span class="te-check__box"><span data-icon="check"></span></span>Check</label>'; };
    box.appendChild(stateRow('te-check', [['off', ch('')], ['on', ch('', ' checked')], ['focus', ch('pv-focus')], ['disabled', ch('is-disabled', ' disabled')], ['invalid', ch('te-check--invalid')]]));
    var sw = function (cls, extra) { return '<label class="te-switch ' + cls + '"><input type="checkbox" role="switch"' + (extra || '') + '><span class="te-switch__track"></span>Switch</label>'; };
    box.appendChild(stateRow('te-switch', [['off', sw('')], ['on', sw('', ' checked')], ['focus', sw('pv-focus', ' checked')], ['disabled', sw('is-disabled', ' disabled')]]));
  }

  /* ------------------------------------------------------------ icons */
  function buildIcons() {
    var box = $('pv-icons');
    if (!box) return;
    TEIcons.names().forEach(function (n) {
      var d = document.createElement('div'); d.className = 'pv-icon';
      var i = document.createElement('span'); i.setAttribute('data-icon', n);
      var c = document.createElement('code'); c.textContent = n;
      d.appendChild(i); d.appendChild(c); box.appendChild(d);
    });
  }

  /* ------------------------------------------------------------ resolution frames */
  var WIDTHS = [1920, 2560, 3840];
  function frames() {
    var box = $('pv-frames');
    if (!box || EMBED) return;
    if (!box.children.length) {
      WIDTHS.forEach(function (w) {
        var f = document.createElement('div'); f.className = 'pv-frame';
        var l = document.createElement('span'); l.className = 'pv-screen__label'; l.textContent = w + ' × ' + Math.round(w * 9 / 16);
        var b = document.createElement('div'); b.className = 'pv-frame__box';
        var ifr = document.createElement('iframe');
        ifr.title = 'Frame ' + w; ifr.loading = 'lazy'; ifr.setAttribute('data-w', w);
        ifr.src = 'preview.html?embed=1&' + urlParams().toString();
        ifr.addEventListener('load', function () { pushFrames(TEUI.current()); });
        b.appendChild(ifr); f.appendChild(l); f.appendChild(b); box.appendChild(f);
      });
    }
    each('iframe[data-w]', function (ifr) {
      var w = +ifr.getAttribute('data-w'), h = Math.round(w * 9 / 16), avail = ifr.parentNode.clientWidth || 800;
      var k = avail / w;
      ifr.style.width = w + 'px'; ifr.style.height = h + 'px'; ifr.style.transform = 'scale(' + k + ')';
      ifr.parentNode.style.height = Math.round(h * k) + 'px';
    }, box);
  }
  /* The frames get the theme the way a resource would: as a NUI message. */
  function pushFrames(theme) {
    if (EMBED) return;
    each('iframe[data-w]', function (ifr) {
      try { ifr.contentWindow.postMessage({ action: 'te:theme', theme: theme, previewScene: state.scene, previewLang: state.lang }, '*'); } catch (e) { /* not loaded yet */ }
    });
  }
  if (EMBED) {
    TEUI.listen();
    window.addEventListener('message', function (ev) {
      var d = ev.data;
      if (!d || d.action !== 'te:theme' || !d.theme) return;
      var t = TEUI.normalize(d.theme);
      state.font = t.font; state.corners = t.corners; state.motion = t.motion; state.glow = t.glow;
      state.surface = t.surface; state.scale = String(t.scale); state.currency = t.currency; state.numberLocale = t.numberLocale;
      state.logoPreset = t.logo ? 'sample' : 'none';
      state.accentPreset = 'free'; state.accentFree = t.accent;
      if (d.previewScene) state.scene = d.previewScene;
      if (d.previewLang) state.lang = d.previewLang;
      apply();
      TEUI.mesh.refresh();
    });
  }
  window.addEventListener('resize', function () { frames(); barHeight(); });

  /* ------------------------------------------------------------ start */
  function barHeight() {
    var bar = $('pv-bar');
    if (bar) root.style.setProperty('--pv-bar-h', (bar.offsetHeight + 8) + 'px');
  }
  readUrl();
  buildStates();
  buildIcons();
  TEIcons.mount();
  apply();
  TEUI.mesh.mount();
  frames();
  barHeight();
})();
