/* generated from te_bridge/ui by scripts/sync-te-ui.sh — do not edit here, edit te_bridge/ui */
/* ============================================================================
   TE UI 5 - HELPER (te-ui.js)
   Source of TE UI 5 lives in te_bridge/ui. Copies in other resources are made
   by scripts/sync-te-ui.sh - edit the source, never a copy.

   Framework-free helper for every NUI page. Global object TEUI:

     TEUI.theme(t)          apply a theme (see TEUI.defaults for the fields);
                            returns the validated theme
     TEUI.normalize(t)      validate a theme without touching the DOM
     TEUI.defaults          the default theme (frozen)
     TEUI.current()         the theme applied last
     TEUI.accentShades(hex) all accent tones for one colour (pure function)
     TEUI.contrast(a, b)    WCAG contrast ratio of two #rrggbb colours
     TEUI.resolveLogo(v)    "" | https URL | nui://te_bridge/ui/logo/<file>
     TEUI.fmt.money(n, o)   currency via Intl (theme currency + number locale)
     TEUI.fmt.number(n, o)  number via Intl
     TEUI.fmt.date(d, o)    date via Intl
     TEUI.esc(handler)      Escape key handler (stack: the newest wins),
                            returns an unsubscribe function
     TEUI.mesh.mount(root) / unmount(root) / refresh()
                            delegates to te-mesh.js (TEMesh) when it is loaded
     TEUI.listen()          applies NUI messages { action: 'te:theme', theme }
                            returns an unsubscribe function
     TEUI.ready()           tells the client script (TE.nui) that this page takes
                            messages now. Call it once, after the message
                            listeners are registered and the texts are there

   Written for CEF 103: CSS has no colour mixing function there, so the accent tones are
   computed here and set as CSS variables. Loads in Node without a DOM (tests).
   ============================================================================ */
(function (global) {
  'use strict';

  var DEFAULTS = {
    accent: '#9fb0c6',
    font: 'fira',
    corners: 'sharp',
    motion: 'normal',
    glow: 'off',
    surface: 'opaque',
    logo: '',
    scale: 1,
    currency: 'USD',
    numberLocale: ''
  };
  if (Object.freeze) Object.freeze(DEFAULTS);

  var ENUMS = {
    font: ['fira', 'dm-sans'],
    corners: ['sharp', 'rounded'],
    motion: ['normal', 'reduced', 'off'],
    glow: ['off', 'on'],
    surface: ['opaque', 'translucent']
  };

  var RE_HEX = /^#[0-9a-fA-F]{6}$/;
  var RE_CURRENCY = /^[A-Z]{3}$/;
  var RE_LOCALE = /^[a-z]{2,3}(-[A-Z]{2})?$/;
  var RE_LOGO_FILE = /^[A-Za-z0-9][A-Za-z0-9._-]{0,63}\.(png|jpg|jpeg|webp|svg)$/;
  var LOGO_BASE = 'nui://te_bridge/ui/logo/';
  var SCALE_MIN = 0.75;
  var SCALE_MAX = 1.5;

  /* Surface and text values the accent tones are measured against. They are
     the opaque panel surface and the main text colour of te-tokens.css. */
  var PANEL = [19, 20, 18];      /* --te-panel  #131412 */
  var FG = [240, 241, 239];      /* --te-fg     #f0f1ef */
  var INK_DARK = [12, 13, 12];   /* --te-bg     #0c0d0c */
  var WHITE = [255, 255, 255];
  var BLACK = [0, 0, 0];

  var current = copy(DEFAULTS);

  /* ------------------------------------------------------------ helpers */
  function copy(o) {
    var r = {};
    for (var k in o) if (Object.prototype.hasOwnProperty.call(o, k)) r[k] = o[k];
    return r;
  }
  function hasDom() {
    return typeof document !== 'undefined' && !!document.documentElement;
  }
  function warn(msg) {
    if (typeof console !== 'undefined' && console.warn) console.warn('[TEUI] ' + msg);
  }

  /* ------------------------------------------------------------ colour */
  function hexToRgb(hex) {
    var h = String(hex).replace('#', '');
    return [parseInt(h.substr(0, 2), 16), parseInt(h.substr(2, 2), 16), parseInt(h.substr(4, 2), 16)];
  }
  function rgbToHex(c) {
    var s = '#';
    for (var i = 0; i < 3; i++) {
      var v = Math.max(0, Math.min(255, Math.round(c[i])));
      s += (v < 16 ? '0' : '') + v.toString(16);
    }
    return s;
  }
  function mix(a, b, w) {
    return [a[0] + (b[0] - a[0]) * w, a[1] + (b[1] - a[1]) * w, a[2] + (b[2] - a[2]) * w];
  }
  function luminance(c) {
    var s = [];
    for (var i = 0; i < 3; i++) {
      var v = Math.max(0, Math.min(255, Math.round(c[i]))) / 255;
      s.push(v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
    }
    return 0.2126 * s[0] + 0.7152 * s[1] + 0.0722 * s[2];
  }
  function ratio(a, b) {
    var x = luminance(a), y = luminance(b);
    return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
  }
  /* Smallest step from `from` towards `to` that reaches `target` contrast
     against `against`. Steps of 2 % keep it cheap and deterministic. */
  function reach(from, to, against, target) {
    for (var w = 0; w <= 1.0001; w += 0.02) {
      var c = mix(from, to, w);
      if (ratio(c, against) >= target) return c;
    }
    return to;
  }

  /* All tones of one accent, computed in JS (CEF 103 cannot mix colours in CSS):
       base   the marker (edge, focus, active dot, filled primary button)
       hi     hover of the primary button, cursor-near mesh lines
       lo     pressed primary button
       ink    text ON the base colour: dark or light, whichever reads better
       wash   faint tint surface (rgba, 13 %)
       edge   tinted border (rgba, 42 %)
       solid  surface for WHITE text, brought to at least 5:1 against white
       text   readable accent as text on the panel, at least 4.5:1
       rgb    "r,g,b" for rgba(var(--te-accent-rgb), a) in CSS
     Invalid input falls back to the default accent. */
  function accentShades(hex) {
    var h = RE_HEX.test(String(hex)) ? String(hex).toLowerCase() : DEFAULTS.accent;
    var base = hexToRgb(h);
    var hi = mix(base, WHITE, 0.18);
    var lo = mix(base, BLACK, 0.2);
    var ink = ratio(base, INK_DARK) >= ratio(base, FG) ? INK_DARK : FG;
    var solid = ratio(base, WHITE) >= 5 ? base : reach(base, BLACK, WHITE, 5);
    var text = reach(mix(base, FG, 0.5), FG, PANEL, 4.5);
    var rgb = base.join(',');
    return {
      base: h,
      hi: rgbToHex(hi),
      lo: rgbToHex(lo),
      ink: rgbToHex(ink),
      wash: 'rgba(' + rgb + ',.13)',
      edge: 'rgba(' + rgb + ',.42)',
      solid: rgbToHex(solid),
      text: rgbToHex(text),
      rgb: rgb
    };
  }

  function contrast(a, b) {
    if (!RE_HEX.test(String(a)) || !RE_HEX.test(String(b))) return 0;
    return ratio(hexToRgb(a), hexToRgb(b));
  }

  /* ------------------------------------------------------------ validation */
  /* "" stays "", an https URL stays as it is, a plain file name becomes a
     file in te_bridge/ui/logo/. Anything else is dropped. Characters that
     could break out of a CSS url("…") are refused. */
  function resolveLogo(v) {
    if (typeof v !== 'string' || v === '') return '';
    if (/[\s"'()\\<>]/.test(v)) return '';
    if (/^https:\/\/[^\/]+/i.test(v) && v.length <= 2048) return v;
    if (v.indexOf(LOGO_BASE) === 0 && RE_LOGO_FILE.test(v.substr(LOGO_BASE.length))) return v;
    if (RE_LOGO_FILE.test(v)) return LOGO_BASE + v;
    return '';
  }

  function validField(key, v) {
    switch (key) {
      case 'accent': return typeof v === 'string' && RE_HEX.test(v) ? v.toLowerCase() : undefined;
      case 'font': case 'corners': case 'motion': case 'glow': case 'surface':
        return ENUMS[key].indexOf(v) !== -1 ? v : undefined;
      case 'logo':
        if (v === '') return '';
        return resolveLogo(v) !== '' ? v : undefined;
      case 'scale': {
        var n = typeof v === 'number' ? v : (typeof v === 'string' && v.trim() !== '' ? Number(v) : NaN);
        return isFinite(n) && n >= SCALE_MIN && n <= SCALE_MAX ? n : undefined;
      }
      case 'currency': return typeof v === 'string' && RE_CURRENCY.test(v) ? v : undefined;
      case 'numberLocale':
        return v === '' || (typeof v === 'string' && RE_LOCALE.test(v)) ? v : undefined;
    }
    return undefined;
  }

  /* Full theme object: every field present, every invalid or missing field
     replaced by its default. Unknown fields are ignored. */
  function normalize(t) {
    var out = copy(DEFAULTS);
    if (!t || typeof t !== 'object') return out;
    for (var key in DEFAULTS) {
      if (!Object.prototype.hasOwnProperty.call(t, key) || t[key] === undefined || t[key] === null) continue;
      var v = validField(key, t[key]);
      if (v === undefined) warn('ignoring invalid theme value ' + key + '=' + String(t[key]));
      else out[key] = v;
    }
    return out;
  }

  /* ------------------------------------------------------------ apply */
  function applyDom(n) {
    var root = document.documentElement;
    root.setAttribute('data-font', n.font);
    root.setAttribute('data-corners', n.corners);
    root.setAttribute('data-motion', n.motion);
    root.setAttribute('data-glow', n.glow);
    root.setAttribute('data-surface', n.surface);

    var a = accentShades(n.accent);
    var s = root.style;
    s.setProperty('--te-accent-base', a.base);
    s.setProperty('--te-accent', a.base);
    s.setProperty('--te-accent-hi', a.hi);
    s.setProperty('--te-accent-lo', a.lo);
    s.setProperty('--te-accent-ink', a.ink);
    s.setProperty('--te-accent-wash', a.wash);
    s.setProperty('--te-accent-edge', a.edge);
    s.setProperty('--te-accent-solid', a.solid);
    s.setProperty('--te-accent-text', a.text);
    s.setProperty('--te-accent-rgb', a.rgb);
    s.setProperty('--te-ui-scale', String(n.scale));

    var logo = resolveLogo(n.logo);
    s.setProperty('--te-logo', logo ? 'url("' + logo + '")' : 'none');
    var imgs = document.querySelectorAll('img[data-te-logo]');
    for (var i = 0; i < imgs.length; i++) {
      if (logo) { imgs[i].setAttribute('src', logo); imgs[i].hidden = false; }
      else { imgs[i].removeAttribute('src'); imgs[i].hidden = true; }
    }

    /* The mesh reads its colours and the motion setting once; tell it. */
    if (global.TEMesh && typeof global.TEMesh.retheme === 'function') global.TEMesh.retheme();
  }

  function theme(t) {
    var n = normalize(t);
    current = n;
    if (hasDom()) applyDom(n);
    return copy(n);
  }

  /* ------------------------------------------------------------ format */
  function pickLocale(opts) {
    var l = (opts && opts.locale) || current.numberLocale;
    if (!l && hasDom()) l = document.documentElement.lang || '';
    if (!l) l = 'en-US';
    try {
      if (typeof Intl !== 'undefined' && Intl.NumberFormat.supportedLocalesOf([l]).length) return l;
    } catch (e) { /* invalid tag, fall through */ }
    return 'en-US';
  }
  function toNumber(n) {
    var v = typeof n === 'number' ? n : Number(n);
    return isFinite(v) ? v : null;
  }
  function digits(o, opts) {
    if (opts && typeof opts.decimals === 'number' && opts.decimals >= 0 && opts.decimals <= 20) {
      o.minimumFractionDigits = opts.decimals;
      o.maximumFractionDigits = opts.decimals;
    }
    return o;
  }

  var fmt = {
    /* money(1234.5) -> "$1,234.50" (theme currency); opts: { currency,
       locale, decimals, display: 'symbol'|'code'|'narrowSymbol' } */
    money: function (n, opts) {
      var v = toNumber(n);
      if (v === null) return '';
      var cur = opts && RE_CURRENCY.test(String(opts.currency || '')) ? opts.currency : current.currency;
      var o = digits({ style: 'currency', currency: cur, currencyDisplay: (opts && opts.display) || 'symbol' }, opts);
      try { return new Intl.NumberFormat(pickLocale(opts), o).format(v); } catch (e) {
        return cur + ' ' + new Intl.NumberFormat('en-US', digits({}, opts)).format(v);
      }
    },
    /* number(12500) -> "12,500" / "12.500"; opts: { locale, decimals } */
    number: function (n, opts) {
      var v = toNumber(n);
      if (v === null) return '';
      return new Intl.NumberFormat(pickLocale(opts), digits({}, opts)).format(v);
    },
    /* date(new Date()) -> locale short date; d may be a Date, a timestamp in
       ms or an ISO string. opts: Intl.DateTimeFormat options plus locale.
       Times are 24 hours like TE.date and the HUD unless opts name hour12 or hourCycle. */
    date: function (d, opts) {
      var date = d instanceof Date ? d : new Date(d);
      if (isNaN(date.getTime())) return '';
      var o = {};
      var any = false;
      if (opts) for (var k in opts) if (k !== 'locale' && Object.prototype.hasOwnProperty.call(opts, k)) { o[k] = opts[k]; any = true; }
      if (!any) { o.year = 'numeric'; o.month = '2-digit'; o.day = '2-digit'; }
      if (o.hour12 === undefined && o.hourCycle === undefined) o.hourCycle = 'h23';
      return new Intl.DateTimeFormat(pickLocale(opts), o).format(date);
    }
  };

  /* ------------------------------------------------------------ escape */
  /* One window listener, a stack of handlers: the newest registered handler
     gets the key (an open modal closes before the panel behind it). */
  var escStack = [];
  var escBound = false;
  function onEscKey(ev) {
    if (ev.key !== 'Escape' && ev.key !== 'Esc') return;
    var h = escStack[escStack.length - 1];
    if (h) h(ev);
  }
  function esc(handler) {
    if (typeof handler !== 'function') return function () {};
    escStack.push(handler);
    if (!escBound && typeof global.addEventListener === 'function') {
      global.addEventListener('keydown', onEscKey);
      escBound = true;
    }
    return function () {
      var i = escStack.lastIndexOf(handler);
      if (i !== -1) escStack.splice(i, 1);
    };
  }

  /* ------------------------------------------------------------ mesh */
  var mesh = {
    mount: function (root) { if (global.TEMesh) global.TEMesh.mount(root); },
    unmount: function (root) { if (global.TEMesh) global.TEMesh.unmount(root); },
    refresh: function () { if (global.TEMesh) global.TEMesh.refresh(); }
  };

  /* ------------------------------------------------------------ messages */
  function listen() {
    if (typeof global.addEventListener !== 'function') return function () {};
    var fn = function (ev) {
      var d = ev && ev.data;
      if (d && d.action === 'te:theme') theme(d.theme);
    };
    global.addEventListener('message', fn);
    return function () { global.removeEventListener('message', fn); };
  }

  /* While connecting, the page can be up before the client script has registered its callback; the report would go
     nowhere. So it is repeated until it is answered (about a minute; an older te_bridge never answers). */
  var READY_TRIES = 60;
  var READY_HANG_MS = 3000;
  var readyCalled = false;

  function reportReady(tries) {
    var over = false;
    function again() {
      if (over) return;
      over = true;
      if (tries < READY_TRIES) setTimeout(function () { reportReady(tries + 1); }, tries <= 10 ? 250 : 1000);
    }
    setTimeout(again, READY_HANG_MS);
    global.fetch('https://' + global.GetParentResourceName() + '/te:ready', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json; charset=UTF-8' },
      body: '{}'
    }).then(function (r) { return r.json(); }).then(function (answer) {
      if (answer && answer.ok === true) over = true; else again();
    }).catch(again);
  }

  function ready() {
    if (readyCalled || typeof global.GetParentResourceName !== 'function' || typeof global.fetch !== 'function') return;
    readyCalled = true;
    /* Scripts further down the page may still add listeners. */
    if (hasDom() && document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', function () { reportReady(1); });
    } else reportReady(1);
  }

  var TEUI = {
    version: '5.0.0',
    defaults: DEFAULTS,
    theme: theme,
    normalize: normalize,
    current: function () { return copy(current); },
    accentShades: accentShades,
    contrast: contrast,
    resolveLogo: resolveLogo,
    fmt: fmt,
    esc: esc,
    mesh: mesh,
    listen: listen,
    ready: ready
  };

  global.TEUI = TEUI;
  if (typeof module !== 'undefined' && module.exports) module.exports = TEUI;
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : this));
