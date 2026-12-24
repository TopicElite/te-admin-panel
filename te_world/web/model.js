/* Logic of the editor without the DOM: forms, what is sent, sorting, the words under the sliders. The server checks
   everything again (server/validate.lua). Loads in the page (global WorldModel) and in Node (tests). */
(function (root) {
  'use strict';

  var KINDS = ['blip', 'npc', 'elevator'];
  var DENSITIES = ['peds', 'traffic', 'parked', 'scenario'];
  var SWITCHES = ['boats', 'garbage', 'randomCops', 'dispatchPolice', 'dispatchAmbulance', 'dispatchFire'];
  var MAX_PERCENT = 150;
  var MAX_FLOORS = 20;

  // Upper bounds of the texts ui.pop.say.<density>.<bound>, the same steps as on the panel page.
  var SAY = {
    peds: [0, 9, 24, 49, 79, 100, 150],
    traffic: [0, 9, 24, 49, 79, 100, 150],
    parked: [0, 24, 49, 100, 150],
    scenario: [0, 24, 49, 100, 150]
  };

  function text(v) { return v === null || v === undefined ? '' : String(v); }
  function round(v) { return Math.round(Number(v) * 100) / 100; }

  /** A coordinate as the form shows it; '' without one. */
  function shown(v) { return v === null || v === undefined || v === '' ? '' : String(round(v)); }

  /** The number behind an input ('' and nonsense = null). German decimal commas are taken as well. */
  function number(v) {
    if (typeof v === 'number') return isFinite(v) ? v : null;
    var s = text(v).trim().replace(',', '.');
    if (s === '' || !isFinite(Number(s))) return null;
    return Number(s);
  }

  /** { police: 2, ambulance: 0 } → "ambulance:0, police:2"; te_world takes the text back. */
  function jobsText(jobs) {
    if (!jobs || typeof jobs !== 'object') return text(jobs);
    return Object.keys(jobs).sort().map(function (k) { return k + ':' + jobs[k]; }).join(', ');
  }

  function spot(source) {
    source = source || {};
    return { x: shown(source.x), y: shown(source.y), z: shown(source.z), heading: shown(source.heading) || '0' };
  }

  function floorForm(f) {
    f = f || {};
    var out = spot(f);
    out.label = text(f.label);
    out.description = text(f.description);
    out.jobs = jobsText(f.jobs);
    out.arrivalOnly = f.arrivalOnly === true;
    out.open = floorOptions(out) > 0;
    return out;
  }

  /** The form of a record, or of a new one (record null). */
  function toForm(kind, record) {
    var r = record || {};
    var form = { id: r.id === undefined ? null : r.id, enabled: r.enabled !== false };
    if (kind === 'elevator') {
      form.name = text(r.name);
      form.direct = r.direct === true;
      form.floors = (Array.isArray(r.floors) ? r.floors : []).map(floorForm);
      return form;
    }
    Object.assign(form, spot(r));
    if (kind === 'blip') {
      form.title = text(r.title);
      form.sprite = r.sprite === undefined ? 1 : Number(r.sprite);
      form.colour = r.colour === undefined ? 0 : Number(r.colour);
      form.scale = shown(r.scale) || '0.8';
      form.shortRange = r.shortRange !== false;
    } else {
      form.label = text(r.label);
      form.model = text(r.model);
      form.scenario = text(r.scenario);
    }
    return form;
  }

  function sentSpot(form, heading) {
    var out = { x: number(form.x), y: number(form.y), z: number(form.z) };
    if (heading) out.heading = number(form.heading) || 0;
    return out;
  }

  /** What goes to the server. */
  function payload(kind, form) {
    var out = kind === 'elevator' ? {} : sentSpot(form, kind === 'npc');
    if (form.id !== null) out.id = form.id;
    out.enabled = form.enabled;
    if (kind === 'blip') {
      out.title = form.title;
      out.sprite = form.sprite;
      out.colour = form.colour;
      out.scale = number(form.scale) || 0.8;
      out.shortRange = form.shortRange;
    } else if (kind === 'npc') {
      out.label = form.label;
      out.model = form.model.trim();
      out.scenario = form.scenario.trim();
    } else {
      out.name = form.name;
      out.direct = form.direct;
      out.floors = form.floors.map(function (f) {
        var floor = sentSpot(f, true);
        floor.label = f.label;
        floor.description = f.description;
        floor.jobs = f.jobs;
        floor.arrivalOnly = f.arrivalOnly;
        return floor;
      });
    }
    return out;
  }

  function hasSpot(form) {
    return number(form.x) !== null && number(form.y) !== null && number(form.z) !== null;
  }

  /** The code (text error.<code>) of the first thing the server would refuse anyway, or null. */
  function problem(kind, form) {
    if (kind !== 'elevator') {
      if (kind === 'npc' && !/^[A-Za-z0-9_-]+$/.test(form.model.trim())) return 'bad_model';
      return hasSpot(form) ? null : 'bad_coords';
    }
    if (!form.name.trim()) return 'bad_name';
    if (form.floors.length < 2) return 'need_two_floors';
    if (form.floors.length > MAX_FLOORS) return 'too_many_floors';
    if (form.direct && form.floors.length !== 2) return 'direct_two_floors';
    if (!form.floors.every(hasSpot)) return 'bad_coords';
    if (form.floors.every(function (f) { return f.arrivalOnly; })) return 'no_stop';
    return null;
  }

  /** Puts a position of the player into a form or floor; blips have no heading. */
  function place(target, kind, position) {
    target.x = shown(position.x);
    target.y = shown(position.y);
    target.z = shown(position.z);
    if (kind !== 'blip') target.heading = shown(position.heading) || '0';
    return target;
  }

  /** "vector4(1.0, 2.0, 3.0, 90.0)", "1, 2, 3" or "x = 1, y = 2, z = 3" → position, or null. */
  function parseSpot(raw) {
    var clean = text(raw).replace(/vec(tor)?\d/gi, '');
    var found = clean.match(/-?\d+(?:\.\d+)?/g);
    if (!found || found.length < 3 || found.length > 4) return null;
    var out = { x: Number(found[0]), y: Number(found[1]), z: Number(found[2]) };
    if (found.length === 4) out.heading = Number(found[3]);
    return out;
  }

  function move(list, from, to) {
    if (to < 0 || to >= list.length) return;
    list.splice(to, 0, list.splice(from, 1)[0]);
  }

  function floorOptions(f) {
    return (f.description.trim() ? 1 : 0) + (f.jobs.trim() ? 1 : 0) + (f.arrivalOnly ? 1 : 0);
  }

  function title(record) {
    return record.title || record.label || record.name || record.model || (record.id ? '#' + record.id : '');
  }

  /** The records that match the search (part of the name, or the number), by name. */
  function filter(list, query) {
    var q = text(query).trim().toLowerCase();
    return (list || []).filter(function (r) {
      return !q || title(r).toLowerCase().indexOf(q) !== -1 || String(r.id) === q ||
        text(r.model).toLowerCase().indexOf(q) !== -1;
    }).sort(function (a, b) { return title(a).localeCompare(title(b)) || a.id - b.id; });
  }

  function percent(v) {
    var n = Math.round(Number(v));
    if (!isFinite(n)) return 0;
    return Math.min(MAX_PERCENT, Math.max(0, n));
  }

  /** Key of the sentence that says what a density roughly means. */
  function say(density, value) {
    var v = percent(value);
    for (var i = 0; i < SAY[density].length; i++) {
      if (v <= SAY[density][i]) return 'ui.pop.say.' + density + '.' + SAY[density][i];
    }
    return '';
  }

  /** Key of the load estimate: pedestrians and traffic decide, both are synchronised. */
  function load(values) {
    var m = Math.max(percent(values.peds), percent(values.traffic));
    return 'ui.pop.say.load.' + (m <= 30 ? 'low' : m <= 70 ? 'medium' : m <= 100 ? 'high' : 'very_high');
  }

  function populationForm(values) {
    var out = {};
    DENSITIES.forEach(function (k) { out[k] = percent(values && values[k]); });
    SWITCHES.forEach(function (k) { out[k] = !!values && values[k] === true; });
    return out;
  }

  /** All densities at one value; everything off also switches the AI services off. */
  function preset(form, value) {
    var out = Object.assign({}, form);
    DENSITIES.forEach(function (k) { out[k] = value; });
    if (value === 0) SWITCHES.forEach(function (k) { out[k] = false; });
    return out;
  }

  function same(a, b) { return JSON.stringify(a) === JSON.stringify(b); }

  var api = {
    KINDS: KINDS, DENSITIES: DENSITIES, SWITCHES: SWITCHES, MAX_PERCENT: MAX_PERCENT, SAY: SAY,
    toForm: toForm, floorForm: floorForm, payload: payload, problem: problem, place: place, hasSpot: hasSpot,
    parseSpot: parseSpot, move: move, floorOptions: floorOptions, title: title, filter: filter, percent: percent,
    say: say, load: load, populationForm: populationForm, preset: preset, same: same, number: number
  };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.WorldModel = api;
})(typeof window !== 'undefined' ? window : globalThis);
