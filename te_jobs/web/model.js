/* Logic of the admin UI without the DOM: texts, forms and what is sent. Loaded in the browser as TEJobsModel and in
   Node by src/test/js/te-jobs-admin.test.js. The server checks everything again; the checks here only answer sooner. */
(function (root, factory) {
  'use strict';
  var api = factory();
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.TEJobsModel = api;
})(typeof window !== 'undefined' ? window : this, function () {
  'use strict';

  var FLAGS = ['top', 'shop', 'menu', 'autoDuty'];
  var MAX_BLIPS = 10;
  var MAX_COORD = 10000;

  function fill(text, values) {
    return String(text).replace(/\{(\w+)\}/g, function (all, key) {
      return values && values[key] !== undefined && values[key] !== null ? String(values[key]) : all;
    });
  }

  /* Refusals of the server are 'code' or 'code:value'. */
  function reasonText(texts, reason) {
    var raw = String(reason || 'bad_data');
    var at = raw.indexOf(':');
    var code = at === -1 ? raw : raw.slice(0, at);
    var value = at === -1 ? '' : raw.slice(at + 1);
    var text = texts['reason.' + code];
    if (!text) return fill(texts['reason.unknown'] || '{value}', { value: raw });
    return fill(text, { value: value });
  }

  /* What a job name may contain is typed as such: capitals would make a different job for Lua. */
  function cleanName(value) {
    return String(value || '').toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 50);
  }

  function filterJobs(jobs, query) {
    var q = String(query || '').trim().toLowerCase();
    if (!q) return jobs;
    return jobs.filter(function (j) { return (j.name + ' ' + j.label).toLowerCase().indexOf(q) !== -1; });
  }

  // grades

  /* `from` is the number a grade has now. The server moves the members along by it, so it never changes here. */
  function gradesForm(job) {
    var bosses = asList(job.bossGrades);
    return {
      label: job.label,
      whitelisted: !!job.whitelisted,
      grades: asList(job.grades).map(function (g) {
        return { from: g.grade, name: g.name, label: g.label, salary: g.salary, boss: bosses.indexOf(g.name) !== -1 };
      })
    };
  }

  function move(list, from, to) {
    if (from === to || from < 0 || to < 0 || from >= list.length || to >= list.length) return false;
    list.splice(to, 0, list.splice(from, 1)[0]);
    return true;
  }

  /* Members of a grade of the form: they follow its old number, not its row. */
  function membersOf(job, grade) {
    if (grade.from === null || grade.from === undefined) return 0;
    var grades = asList(job.grades), counts = asList(job.membersByGrade);
    for (var i = 0; i < grades.length; i++) if (grades[i].grade === grade.from) return Number(counts[i]) || 0;
    return 0;
  }

  function jobDef(name, form) {
    return {
      name: name,
      label: String(form.label).trim(),
      whitelisted: !!form.whitelisted,
      grades: form.grades.map(function (g) {
        var out = { name: String(g.name).trim(), label: String(g.label).trim(), salary: g.salary === '' ? -1 : Number(g.salary) };
        if (g.from !== null && g.from !== undefined) out.from = g.from;
        return out;
      }),
      bossGrades: form.grades.filter(function (g) { return g.boss; }).map(function (g) { return String(g.name).trim(); })
    };
  }

  // locations

  function newPoint(stash) {
    return {
      id: null, kind: 'stash', label: '', radius: 1.5, minGrade: 0, place: 'here', x: '', y: '', z: '', heading: '',
      slots: (stash && stash.slots) || 50, maxWeight: (stash && stash.maxWeight) || 100000,
      personal: false, global: false, cooled: false, stashName: ''
    };
  }

  function round(n) { return Math.round(Number(n) * 100) / 100; }

  function pointForm(p, stash) {
    var form = newPoint(stash), d = p.data || {};
    form.id = p.id; form.kind = p.kind; form.label = p.label || ''; form.radius = p.radius; form.minGrade = p.minGrade || 0;
    form.place = 'coords';
    form.x = round(p.x); form.y = round(p.y); form.z = round(p.z); form.heading = round(p.heading || 0);
    if (d.slots) form.slots = d.slots;
    if (d.maxWeight) form.maxWeight = d.maxWeight;
    form.personal = d.shared === false; form.global = d.global === true; form.cooled = d.cooled === true;
    form.stashName = d.stashName || '';
    return form;
  }

  function number(value) {
    if (value === '' || value === null || value === undefined) return NaN;
    return Number(String(value).replace(',', '.'));
  }

  /* → { point, here } or { reason } */
  function pointInput(job, form) {
    var point = { job: job, kind: form.kind, label: String(form.label).trim(), radius: number(form.radius) || 1.5, minGrade: Number(form.minGrade) || 0, data: {} };
    if (form.id !== null) point.id = form.id;
    if (form.kind === 'stash') {
      var name = String(form.stashName || '').trim();
      if (form.id === null && name && !/^[A-Za-z0-9_-]{1,64}$/.test(name)) return { reason: 'bad_stash_name' };
      point.data = {
        slots: number(form.slots) || undefined, maxWeight: number(form.maxWeight) || undefined,
        shared: !form.personal, global: !!form.global, cooled: !!form.cooled
      };
      if (form.id === null && name) point.data.stashName = name;
    }
    if (form.place === 'here') return { point: point, here: true };
    ['x', 'y', 'z'].forEach(function (k) { point[k] = number(form[k]); });
    if (isNaN(point.x) || isNaN(point.y) || isNaN(point.z)) return { reason: 'bad_coords' };
    point.heading = number(form.heading) || 0;
    return { point: point, here: false };
  }

  // settings: type and the entry of the services app

  function settingsForm(job) {
    var s = job.services || null, own = !!s;
    s = s || {};
    var form = {
      type: job.type || 'legal', own: own, show: s.show !== false, call: s.call !== false, message: s.message !== false,
      place: s.place || '', label: s.label || '', logo: s.logo || '',
      blips: asList(s.blips).map(function (b) { return { x: b.x, y: b.y, title: b.title || '' }; })
    };
    FLAGS.forEach(function (k) { form[k] = typeof s[k] === 'boolean' ? (s[k] ? 'yes' : 'no') : 'default'; });
    return form;
  }

  /* → { data } or { reason }; services: false = back to config.lua. */
  function settingsInput(form) {
    if (!form.own) return { data: { type: form.type, services: false } };
    var logo = String(form.logo).trim();
    if (logo && !/^https:\/\/[\w.-]+\/\S*$/.test(logo)) return { reason: 'bad_logo' };
    if (form.blips.length > MAX_BLIPS) return { reason: 'too_many_blips' };
    var services = { show: !!form.show, call: !!form.call, message: !!form.message, place: String(form.place).trim(), blips: [] };
    for (var i = 0; i < form.blips.length; i++) {
      var b = form.blips[i], x = number(b.x), y = number(b.y);
      if (isNaN(x) || isNaN(y) || Math.abs(x) > MAX_COORD || Math.abs(y) > MAX_COORD) return { reason: 'bad_blip:' + (i + 1) };
      services.blips.push({ x: x, y: y, title: String(b.title).trim() });
    }
    var label = String(form.label).trim();
    if (label) services.label = label;
    if (logo) services.logo = logo;
    FLAGS.forEach(function (k) { if (form[k] !== 'default') services[k] = form[k] === 'yes'; });
    return { data: { type: form.type, services: services } };
  }

  // game rules

  function rulesInput(form) {
    var out = {};
    Object.keys(form).forEach(function (k) { out[k] = form[k]; });
    ['factionBan.maxDays', 'factionBan.defaultDays', 'stash.slots', 'stash.maxWeight'].forEach(function (k) { out[k] = number(form[k]); });
    return out;
  }

  /* A ban that is on for types no job has keeps nobody out. */
  function banHitsNoJob(rules, jobs) {
    if (!rules['factionBan.enabled']) return false;
    var types = asList(rules.factionBanTypes);
    if (!types.length || !jobs.length) return false;
    return !jobs.some(function (j) { return types.indexOf(j.type) !== -1; });
  }

  /* An empty Lua table arrives as {} or []. */
  function asList(v) { return Array.isArray(v) ? v : []; }

  function same(a, b) { return JSON.stringify(a) === JSON.stringify(b); }
  function clone(v) { return JSON.parse(JSON.stringify(v)); }

  return {
    FLAGS: FLAGS, MAX_BLIPS: MAX_BLIPS, fill: fill, reasonText: reasonText, cleanName: cleanName, filterJobs: filterJobs,
    gradesForm: gradesForm, move: move, membersOf: membersOf, jobDef: jobDef, newPoint: newPoint, pointForm: pointForm,
    pointInput: pointInput, settingsForm: settingsForm, settingsInput: settingsInput, rulesInput: rulesInput,
    banHitsNoJob: banHitsNoJob, asList: asList, same: same, clone: clone, round: round
  };
});
