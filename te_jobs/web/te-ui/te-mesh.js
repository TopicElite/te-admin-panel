/* generated from te_bridge/ui by scripts/sync-te-ui.sh — do not edit here, edit te_bridge/ui */
/* ============================================================================
   TE UI 5 - MESH SURFACE (te-mesh.js)
   Source of TE UI 5 lives in te_bridge/ui. Copies in other resources are made
   by scripts/sync-te-ui.sh - edit the source, never a copy.

   Draws a node mesh as the surface of individual UI areas, not as a page
   background. Activation in the markup:

       <div class="te-panel" data-te-mesh>...</div>
       <div class="te-figure" data-te-mesh data-mesh-density="0.85">...</div>
       <div class="te-figure" data-te-mesh data-mesh-static>...</div>

   The area needs overflow:hidden (te-ui.css sets it for [data-te-mesh]),
   otherwise the canvas draws beyond the rounded corners. Children sit on
   z-index 1 automatically.

   Colours come from the tokens --te-mesh-line and --te-mesh-line-hot (the
   latter follows the accent). Read once per theme, not per frame:
   getComputedStyle forces a layout.

   Motion follows <html data-motion> (set by TEUI.theme):
     normal   drifting nodes that move away from the cursor
     reduced  slow drift, no parallax, no push away from the cursor
     off      one static drawing, no loop
   The OS setting prefers-reduced-motion also draws statically.

   Performance:
     - a single requestAnimationFrame loop for all instances
     - node count computed from the area and capped at MAX_NODES
     - IntersectionObserver stops areas outside the viewport (and under
       display:none, see .te-hidden)
     - ResizeObserver rebuilds the mesh when the size changes

   API (global TEMesh; TEUI.mesh delegates to it):
     TEMesh.mount(root)    mount all [data-te-mesh] below root, root included;
                           call again after inserting markup, mounted areas
                           are skipped
     TEMesh.unmount(root)  tear areas down (framework unmount)
     TEMesh.refresh()      measure again (after showing a hidden NUI)
     TEMesh.retheme()      read colours and motion setting again
   ============================================================================ */
(function (global) {
  'use strict';

  var MAX_NODES = 54;    // hard upper limit per area
  var LINK_DIST = 118;   // nodes are connected up to this distance
  var CURSOR_R  = 150;   // radius within which lines are drawn to the cursor
  var PUSH_R    = 110;   // radius within which nodes move away
  var PARALLAX  = 6;     // max. offset of the area against the cursor position
  var SLOW      = 0.35;  // drift speed factor for data-motion="reduced"

  /* Fallbacks in case the stylesheet is not there yet when the first area
     is built; the tokens replace them. */
  var COLOR_LINE = '#aeb2a6';
  var COLOR_HOT  = '#b0bed0';
  var colorsRead = false;

  var mql = global.matchMedia ? global.matchMedia('(prefers-reduced-motion: reduce)') : null;
  var mode = 'normal';   // 'normal' | 'reduced' | 'off'

  function readMode() {
    var attr = document.documentElement.getAttribute('data-motion');
    if (attr === 'off' || (mql && mql.matches)) mode = 'off';
    else if (attr === 'reduced') mode = 'reduced';
    else mode = 'normal';
  }

  function readColors() {
    if (colorsRead) return;
    colorsRead = true;
    var css = getComputedStyle(document.documentElement);
    var line = css.getPropertyValue('--te-mesh-line').trim();
    var hot  = css.getPropertyValue('--te-mesh-line-hot').trim();
    if (line) COLOR_LINE = line;
    if (hot)  COLOR_HOT  = hot;
  }

  var instances = [];
  var running   = false;
  var io, ro;

  function isStatic(inst) { return inst.fixed || mode === 'off'; }

  function build(inst) {
    var n = Math.round((inst.w * inst.h) / 16000 * inst.density);
    n = Math.max(10, Math.min(MAX_NODES, n));
    inst.nodes = [];
    for (var i = 0; i < n; i++) {
      inst.nodes.push({
        x: Math.random() * inst.w,
        y: Math.random() * inst.h,
        vx: (Math.random() - 0.5) * 0.12,
        vy: (Math.random() - 0.5) * 0.12
      });
    }
  }

  function resize(inst) {
    var r = inst.el.getBoundingClientRect();
    if (!r.width || !r.height) return;
    var dpr = Math.min(global.devicePixelRatio || 1, 2);
    inst.w = r.width;
    inst.h = r.height;
    inst.cv.width  = Math.round(r.width  * dpr);
    inst.cv.height = Math.round(r.height * dpr);
    inst.ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    build(inst);
    /* Draw right away, not in the next frame: setting cv.width/height above
       CLEARS the area. Waiting for the loop would show a briefly empty area
       after every fade-in of the panel. */
    draw(inst);
  }

  function draw(inst) {
    if (!inst.w || !inst.h) return;
    var ctx = inst.ctx, w = inst.w, h = inst.h, nodes = inst.nodes;
    var px = inst.mx, py = inst.my;
    var hasCursor = px > -500 && !isStatic(inst);
    var shift = hasCursor && mode === 'normal';
    var ox = shift ? (px / w - 0.5) * -PARALLAX : 0;
    var oy = shift ? (py / h - 0.5) * -PARALLAX : 0;
    var i, j, a, b, dx, dy, d2, d;

    ctx.clearRect(0, 0, w, h);
    ctx.lineWidth = 1;

    // connections between nodes
    ctx.strokeStyle = COLOR_LINE;
    for (i = 0; i < nodes.length; i++) {
      a = nodes[i];
      for (j = i + 1; j < nodes.length; j++) {
        b = nodes[j];
        dx = a.x - b.x; dy = a.y - b.y;
        d2 = dx * dx + dy * dy;
        if (d2 > LINK_DIST * LINK_DIST) continue;
        d = Math.sqrt(d2);
        ctx.globalAlpha = (1 - d / LINK_DIST) * 0.14;
        ctx.beginPath();
        ctx.moveTo(a.x + ox, a.y + oy);
        ctx.lineTo(b.x + ox, b.y + oy);
        ctx.stroke();
      }
    }

    // connections to the cursor
    if (hasCursor) {
      ctx.strokeStyle = COLOR_HOT;
      for (i = 0; i < nodes.length; i++) {
        a = nodes[i];
        d = Math.sqrt((a.x - px) * (a.x - px) + (a.y - py) * (a.y - py));
        if (d > CURSOR_R) continue;
        ctx.globalAlpha = (1 - d / CURSOR_R) * 0.3;
        ctx.beginPath();
        ctx.moveTo(a.x + ox, a.y + oy);
        ctx.lineTo(px, py);
        ctx.stroke();
      }
    }

    // nodes
    for (i = 0; i < nodes.length; i++) {
      a = nodes[i];
      var near = hasCursor &&
        Math.sqrt((a.x - px) * (a.x - px) + (a.y - py) * (a.y - py)) < CURSOR_R;
      ctx.globalAlpha = near ? 0.5 : 0.32;
      ctx.fillStyle = near ? COLOR_HOT : COLOR_LINE;
      ctx.beginPath();
      ctx.arc(a.x + ox, a.y + oy, 1.25, 0, 6.283185);
      ctx.fill();
    }
    ctx.globalAlpha = 1;
  }

  function step(inst) {
    var nodes = inst.nodes, w = inst.w, h = inst.h;
    var px = inst.mx, py = inst.my;
    var slow = mode === 'reduced';
    var k = slow ? SLOW : 1;
    var push = px > -500 && !slow;
    for (var i = 0; i < nodes.length; i++) {
      var p = nodes[i];
      p.x += p.vx * k; p.y += p.vy * k;
      if (p.x < 0 || p.x > w) p.vx *= -1;
      if (p.y < 0 || p.y > h) p.vy *= -1;
      if (push) {
        var dx = p.x - px, dy = p.y - py;
        var d = Math.sqrt(dx * dx + dy * dy);
        if (d < PUSH_R && d > 0.01) {
          var f = (PUSH_R - d) / PUSH_R * 0.45;
          p.x += dx / d * f;
          p.y += dy / d * f;
        }
      }
    }
    draw(inst);
  }

  /* Clean up areas that vanished from the DOM without unmount(). The
     IntersectionObserver cannot be relied on: Chrome no longer delivers an
     entry for a removed element. */
  function prune() {
    for (var i = instances.length - 1; i >= 0; i--) {
      if (!instances[i].el.isConnected) destroy(instances[i]);
    }
  }

  function loop() {
    prune();
    var any = false;
    for (var i = 0; i < instances.length; i++) {
      var inst = instances[i];
      if (inst.visible && !isStatic(inst)) { step(inst); any = true; }
    }
    running = any;
    if (any) requestAnimationFrame(loop);
  }

  function kick() {
    if (!running) { running = true; requestAnimationFrame(loop); }
  }

  function find(el) {
    for (var i = 0; i < instances.length; i++) {
      if (instances[i].el === el) return instances[i];
    }
    return null;
  }

  function ensureObservers() {
    if (io) return;
    io = new IntersectionObserver(function (entries) {
      for (var i = 0; i < entries.length; i++) {
        var inst = find(entries[i].target);
        if (!inst) continue;
        /* Removed from the DOM without unmount() (framework renders again,
           block collapses): tear it down, otherwise canvas and observers
           stay in memory until the NUI reloads. */
        if (!inst.el.isConnected) { destroy(inst); continue; }
        inst.visible = entries[i].isIntersecting;
        if (inst.visible && !isStatic(inst)) kick();
      }
    }, { threshold: 0 });

    ro = new ResizeObserver(function (entries) {
      for (var i = 0; i < entries.length; i++) {
        var inst = find(entries[i].target);
        if (inst) resize(inst);
      }
    });
  }

  function mountOne(el) {
    if (el.__teMesh) return;
    el.__teMesh = true;
    readColors();

    var cv = document.createElement('canvas');
    cv.className = 'te-mesh-layer';
    cv.setAttribute('aria-hidden', 'true');
    el.insertBefore(cv, el.firstChild);

    var inst = {
      el: el, cv: cv, ctx: cv.getContext('2d'),
      w: 0, h: 0, nodes: [], mx: -999, my: -999, visible: false,
      density: parseFloat(el.getAttribute('data-mesh-density') || '1') || 1,
      fixed: el.hasAttribute('data-mesh-static')
    };
    instances.push(inst);
    resize(inst);
    ensureObservers();
    io.observe(el);
    ro.observe(el);

    if (!inst.fixed) {
      var track = function (ev) {
        if (isStatic(inst)) return;
        var r = el.getBoundingClientRect();
        inst.mx = ev.clientX - r.left;
        inst.my = ev.clientY - r.top;
        kick();
      };
      var clear = function () { inst.mx = -999; inst.my = -999; };
      el.addEventListener('pointermove', track);
      el.addEventListener('pointerleave', clear);
      inst.track = track;
      inst.clear = clear;
    }
  }

  /* Counterpart to mountOne: disconnect observers, remove listeners, take
     the canvas out, remove the instance from the shared loop. */
  function destroy(inst) {
    var idx = instances.indexOf(inst);
    if (idx === -1) return;
    instances.splice(idx, 1);
    if (io) io.unobserve(inst.el);
    if (ro) ro.unobserve(inst.el);
    if (inst.track) {
      inst.el.removeEventListener('pointermove', inst.track);
      inst.el.removeEventListener('pointerleave', inst.clear);
    }
    if (inst.cv.parentNode) inst.cv.parentNode.removeChild(inst.cv);
    inst.el.__teMesh = false;
  }

  function retheme() {
    colorsRead = false;
    readColors();
    readMode();
    for (var i = 0; i < instances.length; i++) {
      if (isStatic(instances[i])) { instances[i].mx = -999; instances[i].my = -999; }
      draw(instances[i]);
    }
    kick();
  }

  readMode();
  if (mql) {
    var onChange = function () { retheme(); };
    if (mql.addEventListener) mql.addEventListener('change', onChange);
    else if (mql.addListener) mql.addListener(onChange);
  }

  global.TEMesh = {
    mount: function (root) {
      prune();
      readMode();
      /* The root itself, too: querySelectorAll only searches descendants,
         and a framework hook usually holds exactly the area. */
      if (root && root.nodeType === 1 && root.hasAttribute('data-te-mesh')) mountOne(root);
      var list = (root || document).querySelectorAll('[data-te-mesh]');
      for (var i = 0; i < list.length; i++) mountOne(list[i]);
      kick();
    },
    refresh: function () {
      for (var i = 0; i < instances.length; i++) resize(instances[i]);
      kick();
    },
    retheme: retheme,
    unmount: function (root) {
      for (var i = instances.length - 1; i >= 0; i--) {
        var inst = instances[i];
        if (!root || root === inst.el || root.contains(inst.el)) destroy(inst);
      }
    }
  };
})(window);
