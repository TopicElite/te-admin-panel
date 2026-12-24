/* Pure helpers of the admin hub (no DOM), shared by hub.js and src/test/js/te-admin-hub.test.js. */
(function (global) {
  'use strict';

  var TEXTS = {
    en: { title: 'Admin tools', sub: 'Tools of the resources on this server', empty: 'No admin tool is available to you.', close: 'Close' },
    de: { title: 'Admin-Werkzeuge', sub: 'Werkzeuge der Resources auf diesem Server', empty: 'Dir steht kein Admin-Werkzeug zur Verfügung.', close: 'Schließen' }
  };

  /* A label from the server is { en, de, … }; a plain string also works. */
  function label(value, lang) {
    if (typeof value === 'string') return value;
    if (!value || typeof value !== 'object') return '';
    return value[lang] || value.en || Object.keys(value).map(function (k) { return value[k]; })[0] || '';
  }

  function texts(lang) { return TEXTS[lang] || TEXTS.en; }

  /* The icon name to draw: a name of the TE UI icon set, or a Font Awesome name it maps; anything else gets the
     neutral FALLBACK, so one unknown name never borrows the look of another tool. */
  var FALLBACK = 'wrench';
  function icon(name, icons) {
    if (!icons || typeof name !== 'string' || name === '') return FALLBACK;
    if (icons.has(name)) return name;
    return icons.resolve(name) || FALLBACK;
  }

  /* Tools grouped in the order the server sent them (it sorts by group, order, registration). */
  function groups(tools, lang) {
    var out = [], index = {};
    (Array.isArray(tools) ? tools : []).forEach(function (t) {
      if (!t || typeof t.key !== 'string') return;
      var name = t.group || t.resource || '';
      if (!(name in index)) { index[name] = out.length; out.push({ group: name, tools: [] }); }
      out[index[name]].tools.push({
        key: t.key,
        title: label(t.label, lang) || t.key,
        description: label(t.description, lang),
        icon: t.icon || '',
        resource: t.resource || ''
      });
    });
    return out;
  }

  var api = { label: label, texts: texts, groups: groups, icon: icon, FALLBACK_ICON: FALLBACK };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else global.TEHub = api;
})(typeof window !== 'undefined' ? window : globalThis);
