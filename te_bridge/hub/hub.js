/* Admin hub: shows the tools the server listed and sends a click back; the server checks the right and opens the
   tool's own UI. */
(function () {
  'use strict';
  var $ = function (id) { return document.getElementById(id); };
  var unEsc = null;

  function post(name, data) {
    return fetch('https://' + GetParentResourceName() + '/' + name, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(data || {})
    }).catch(function () { return null; });
  }

  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text) e.textContent = text;
    return e;
  }

  function icon(name) { return TEHub.icon(name, window.TEIcons); }

  function render(tools, lang) {
    var t = TEHub.texts(lang);
    document.documentElement.lang = lang;
    $('hub-title').textContent = t.title;
    $('hub-sub').textContent = t.sub;
    $('hub-close').setAttribute('aria-label', t.close);
    $('hub-empty-text').textContent = t.empty;
    var list = $('hub-list');
    list.innerHTML = '';
    var groups = TEHub.groups(tools, lang);
    groups.forEach(function (g) {
      var box = el('div', 'hub-group');
      box.appendChild(el('div', 'te-label te-label--caps', g.group));
      g.tools.forEach(function (tool) {
        var item = el('button', 'te-item hub-item');
        item.type = 'button';
        var ic = el('span', 'te-item__icon');
        ic.setAttribute('data-icon', icon(tool.icon));
        item.appendChild(ic);
        var main = el('div', 'te-item__main');
        main.appendChild(el('div', 'te-item__title', tool.title));
        if (tool.description) main.appendChild(el('div', 'te-item__sub', tool.description));
        item.appendChild(main);
        var chev = el('span', 'te-item__chevron');
        chev.setAttribute('data-icon', 'right');
        item.appendChild(chev);
        item.addEventListener('click', function () { post('hub:open', { key: tool.key }); });
        box.appendChild(item);
      });
      list.appendChild(box);
    });
    $('hub-empty').classList.toggle('te-hidden', groups.length > 0);
    if (window.TEIcons) TEIcons.mount(document.body);
  }

  function close() { post('hub:close'); }

  window.addEventListener('message', function (ev) {
    var d = ev.data || {};
    if (d.action === 'hub:open') {
      render(d.tools, d.lang === 'de' ? 'de' : 'en');
      $('stage').classList.remove('te-hidden');
      if (!unEsc && window.TEUI) unEsc = TEUI.esc(close);
    } else if (d.action === 'hub:close') {
      $('stage').classList.add('te-hidden');
      if (unEsc) { unEsc(); unEsc = null; }
    }
  });
  if (window.TEUI) TEUI.listen();
  $('hub-close').addEventListener('click', close);
  if (window.TEUI) TEUI.ready();
})();
