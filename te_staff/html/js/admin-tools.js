/* Admin tools of other resources (te_bridge area admin) as items of the bottom bar. Pure helpers without DOM or Vue,
   shared by app.js and src/test/js/te-staff-admin-tools.test.js. The contract with an embedded page is written down
   in docs/bridge-api.md#admin-tools; the server sends only the tools this admin may use. */
(function (global) {
  'use strict';

  var FALLBACK_ICON = 'wrench';
  var PREFIX = 'tool:';
  /* Places of the menu a tool may name instead of an own bar item; same list as StaffAdminTools.PLACES on the server.
     Anything else ends in the bar, so a tool never disappears because of a place. */
  var PLACES = ['vehicles.tuning'];
  var RESOURCE = /^[A-Za-z0-9_.-]+$/;

  function label(value, lang) {
    if (typeof value === 'string') return value;
    if (!value || typeof value !== 'object') return '';
    return value[lang] || value.en || Object.keys(value).map(function (k) { return value[k]; })[0] || '';
  }

  /* A name of the TE UI icon set or a Font Awesome name it maps; anything else the neutral fallback. */
  function icon(name, icons) {
    if (!icons || typeof name !== 'string' || name === '') return FALLBACK_ICON;
    if (icons.has(name)) return name;
    return icons.resolve(name) || FALLBACK_ICON;
  }

  /* The only origin an embedded page of `resource` may have; null for a name that could not be one. */
  function originOf(resource) {
    return typeof resource === 'string' && RESOURCE.test(resource) ? 'https://cfx-nui-' + resource : null;
  }

  /* The page address, but only when it lies inside the tool's own resource: te_bridge builds it that way, a list
     from anywhere else must not make the menu load a foreign page. */
  function pageOf(tool) {
    var origin = originOf(tool && tool.resource);
    if (!origin || typeof tool.page !== 'string') return null;
    return tool.page.indexOf(origin + '/') === 0 && tool.page.indexOf('..') < 0 ? tool.page : null;
  }

  function tabs(tools, lang, icons) {
    var out = [];
    (Array.isArray(tools) ? tools : []).forEach(function (t) {
      if (!t || typeof t.key !== 'string' || t.key === '') return;
      out.push({
        id: PREFIX + t.key,
        key: t.key,
        resource: t.resource || '',
        title: label(t.label, lang) || t.key,
        description: label(t.description, lang),
        icon: icon(t.icon, icons),
        page: pageOf(t),
        origin: originOf(t.resource),
        placement: PLACES.indexOf(t.placement) > -1 ? t.placement : null
      });
    });
    return out;
  }

  function inBar(list) { return (list || []).filter(function (tab) { return !tab.placement; }); }
  function placed(list, place) { return (list || []).filter(function (tab) { return tab.placement === place; }); }

  function isToolPage(page) { return typeof page === 'string' && page.indexOf(PREFIX) === 0; }

  /* tool = the key "<resource>:<id>": one page may serve several tools of its resource (te_world: editor, population) */
  function frameUrl(page, lang, tool) {
    return page + (page.indexOf('?') < 0 ? '?' : '&') + 'embed=te_staff&lang=' + encodeURIComponent(lang || 'en')
      + (tool ? '&tool=' + encodeURIComponent(tool) : '');
  }

  /* A message counts only from the frame we created and from the origin of its resource. */
  function accept(event, frameWindow, origin) {
    if (!event || !frameWindow || !origin) return false;
    if (event.source !== frameWindow || event.origin !== origin) return false;
    var d = event.data;
    return !!d && typeof d === 'object' && typeof d.teAdmin === 'string';
  }

  /* Names of the TE UI variables the light colour scheme turns (panel.css), read from the style sheets so the list
     never falls behind the rule. `sheets` = document.styleSheets; a sheet that may not be read is skipped. */
  var SCHEME_RULE = ':root[data-theme="light"]';
  function schemeNames(sheets) {
    var out = [], i, j, k;
    for (i = 0; i < (sheets ? sheets.length : 0); i++) {
      var rules = null;
      try { rules = sheets[i].cssRules; } catch (e) { rules = null; }
      for (j = 0; j < (rules ? rules.length : 0); j++) {
        var rule = rules[j];
        if (!rule || rule.selectorText !== SCHEME_RULE || !rule.style) continue;
        for (k = 0; k < rule.style.length; k++) {
          var name = rule.style[k];
          if (name.indexOf('--te-') === 0 && out.indexOf(name) < 0) out.push(name);
        }
      }
    }
    return out;
  }

  /* How many tabs fit in `room` pixels, in order. All of them when they fit; else as many as fit next to the
     "More" button. widths = measured widths of every tab, gap = space between two. */
  function fit(widths, room, moreWidth, gap) {
    var n = widths.length, g = gap || 0, total = 0, i;
    for (i = 0; i < n; i++) total += widths[i] + (i > 0 ? g : 0);
    if (total <= room) return n;
    var used = moreWidth;
    for (i = 0; i < n; i++) {
      if (used + g + widths[i] > room) return i;
      used += g + widths[i];
    }
    return n;
  }

  var api = {
    FALLBACK_ICON: FALLBACK_ICON, PREFIX: PREFIX, label: label, icon: icon, originOf: originOf, pageOf: pageOf,
    PLACES: PLACES, schemeNames: schemeNames, tabs: tabs, inBar: inBar, placed: placed, isToolPage: isToolPage, frameUrl: frameUrl, accept: accept, fit: fit
  };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else global.TEStaffTools = api;
})(typeof window !== 'undefined' ? window : globalThis);
