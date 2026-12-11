/*
 * AR Mob Battle — Three.js mobs fighting over the rear camera feed (CameraX PreviewView sits
 * under this transparent page). Reticle lock-on, TARGET HP 1000, four signature attacks, floating
 * 3D crit numbers, WASTED finisher, MAGIN-X commentary and Snap & Roast (overlay PNG → Kotlin
 * composites it with the camera frame and posts it to the chat for +50 Aura).
 */
(function () {
  'use strict';
  var T3 = window.THREE, VK = window.VoxKit, P = VK.pose, E = VK.ease, cl = VK.clamp01, L = VK.lerp, H = VK.hash;
  var PI = Math.PI;
  var Bridge = window.ArBridge || null;
  function call(fn) { try { if (Bridge && Bridge[fn]) return Bridge[fn].apply(Bridge, [].slice.call(arguments, 1)); } catch (e) {} return null; }
  function log(m) { call('log', String(m)); }
  function $(id) { return document.getElementById(id); }

  var W = window.innerWidth || 360, Hh = window.innerHeight || 760, DPR = Math.min(window.devicePixelRatio || 1, 2);
  var glc = $('gl'), renderer = null;
  try {
    renderer = new T3.WebGLRenderer({ canvas: glc, alpha: true, antialias: true, premultipliedAlpha: false, preserveDrawingBuffer: true, powerPreference: 'high-performance' });
    renderer.setClearColor(0x000000, 0);
    renderer.setPixelRatio(DPR);
    renderer.setSize(W, Hh, false);
    renderer.debug.onShaderError = function () { log('shader error → rim off'); VK.disableRim(); };
  } catch (e) { renderer = null; log('webgl unavailable: ' + e); }
  var scene = new T3.Scene();
  var camera = new T3.PerspectiveCamera(60, W / Hh, 0.05, 200);
  scene.add(new T3.HemisphereLight(0xEAF4FF, 0x5a4a6a, 1.25));
  var key = new T3.DirectionalLight(0xFFFFFF, 1.9); key.position.set(2, 5, 4); scene.add(key);
  var pl = new T3.PointLight(0xA03CFF, 0, 20, 1.5); scene.add(pl);
  VK.rim.value.set(0x2EF2E2).multiplyScalar(0.45);

  var AU = VK.Audio();
  var fx = VK.Fx(scene, 600);
  fx.gravity = -6;

  // ------------------------------------------------------------------ squad
  var M = { warden: VK.warden(0.5), skel: VK.skeleton(0.62), creeper: VK.creeper(0.5), dragon: VK.dragon(0.42) };
  Object.keys(M).forEach(function (k) { scene.add(M[k].root); M[k].home = new T3.Vector3(); M[k].yaw = 0; });
  // TNT block
  var tntTex = VK.canvasTex(16, 16, function (g) {
    g.fillStyle = '#D8352A'; g.fillRect(0, 0, 16, 16);
    g.fillStyle = '#9E1F18'; for (var i = 0; i < 16; i += 4) g.fillRect(i, 0, 1, 16);
    g.fillStyle = '#F2F2F2'; g.fillRect(0, 5, 16, 6);
    g.fillStyle = '#111'; g.font = 'bold 6px monospace'; g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillText('TNT', 8, 8.4);
  });
  var tntMat = VK.mat(0xffffff, { map: tntTex, emissive: 0x000000, unique: true });
  var tnt = VK.box(0.42, 0.42, 0.42, tntMat, 0, 0, 0); tnt.visible = false; scene.add(tnt);
  // sonic rings / beam / arrows
  var ringGeo = new T3.TorusGeometry(1, 0.11, 6, 28), ringMat = VK.mat(0x5FFFF5, { glow: true, add: true, opacity: 0.9 });
  var rings = []; for (var i = 0; i < 6; i++) { var r = new T3.Mesh(ringGeo, ringMat); r.visible = false; scene.add(r); rings.push(r); }
  var cyl = new T3.CylinderGeometry(1, 1, 1, 16, 1, true);
  var beamCore = new T3.Mesh(cyl, VK.mat(0xF6D8FF, { glow: true })), beamGlow = new T3.Mesh(cyl, VK.mat(0xA03CFF, { glow: true, add: true, opacity: 0.55 }));
  var beamOuter = new T3.Mesh(cyl, VK.mat(0x6A1AB0, { glow: true, add: true, opacity: 0.25 }));
  [beamCore, beamGlow, beamOuter].forEach(function (m) { m.visible = false; m.frustumCulled = false; scene.add(m); });
  var arrowGeo = new T3.BoxGeometry(0.035, 0.035, 0.62), arrowMat = VK.mat(0xFFF1C8, { glow: true }), fletch = VK.mat(0xEDEDED);
  var trailMat = VK.mat(0x9FF6FF, { glow: true, add: true, opacity: 0.55 });
  function mkArrow() {
    var a = new T3.Mesh(arrowGeo, arrowMat);
    a.add(VK.box(0.07, 0.07, 0.08, VK.mat(0x8a8a8a), 0, 0, 0.32, true));
    a.add(VK.box(0.1, 0.012, 0.12, fletch, 0, 0, -0.27, true));
    a.add(VK.box(0.012, 0.1, 0.12, fletch, 0, 0, -0.27, true));
    var tr = new T3.Mesh(VK.boxGeo(0.02, 0.02, 0.9), trailMat); tr.position.z = -0.7; a.add(tr); a.trail = tr;
    a.visible = false; scene.add(a); return a;
  }
  var arrowPool = []; for (i = 0; i < 16; i++) arrowPool.push(mkArrow());
  var flashBall = new T3.Mesh(new T3.SphereGeometry(1, 16, 12), VK.mat(0xFFF2C0, { glow: true, add: true, opacity: 0.9, unique: true }));
  flashBall.visible = false; scene.add(flashBall);

  // ------------------------------------------------------------------ layout + targeting
  var TD = 7;                                  // target depth (world units in front of the lens)
  var target = new T3.Vector3(0, 0, -TD);
  var ret = { x: W / 2, y: Hh * 0.44, locked: false };
  var ndc = new T3.Vector3();
  function screenToWorld(x, y, depth, out) {
    ndc.set(x / W * 2 - 1, -(y / Hh) * 2 + 1, 0.5).unproject(camera);
    ndc.sub(camera.position).normalize();
    var t = depth / -ndc.z;
    return out.copy(camera.position).addScaledVector(ndc, t);
  }
  function updateTarget() { screenToWorld(ret.x, ret.y, TD, target); }
  function bottomFrac() { var b = $('bottom'); var h = b && b.getBoundingClientRect ? b.getBoundingClientRect().height : 200; return Math.min(0.4, Math.max(0.18, (h || 200) / Hh)); }
  function layout() {
    camera.aspect = W / Hh; camera.updateProjectionMatrix();
    var f = bottomFrac(), ndcY = -1 + 2 * f + 0.05;
    function at(d, xf, out) { var hh = d * Math.tan(30 * PI / 180), hw = hh * camera.aspect; return out.set(xf * hw, ndcY * hh, -d); }
    at(5.4, -0.6, M.warden.home);
    at(5.4, 0.62, M.skel.home);
    at(4.3, 0.02, M.creeper.home);
    var hh8 = 8 * Math.tan(30 * PI / 180);
    M.dragon.home.set(0, hh8 * 0.5, -8.5);
    updateTarget();
  }
  layout();

  // ------------------------------------------------------------------ HUD
  var ui = { ret: $('ret'), retl: $('retl'), hpt: $('hpt'), hpf: $('hpf'), hpd: $('hpd'), say: $('say'), sayt: $('sayt'), toast: $('toast'), flash: $('flash'),
    stage: $('stage'), hint: $('hint'), voice: $('voice'), wsub: $('wsub') };
  function cls(el, c, on) { if (el && el.classList) { if (on) el.classList.add(c); else el.classList.remove(c); } }
  function sty(el, k, v) { if (el && el.style && el.style[k] !== v) el.style[k] = v; }
  var MAXHP = 1000, hp = MAXHP, dead = false, battle = 1, voiceOn = true, snapping = false;
  function hpUi() {
    if (ui.hpt) ui.hpt.textContent = Math.max(0, Math.round(hp)) + ' / ' + MAXHP;
    var p = (Math.max(0, hp) / MAXHP * 100).toFixed(1) + '%';
    sty(ui.hpf, 'width', p); sty(ui.hpd, 'width', p);
  }
  var toastT = 0;
  function toast(t, dur) { if (!ui.toast) return; ui.toast.textContent = t; cls(ui.toast, 'on', true); toastT = dur || 2.4; }
  var LINES = {
    start: ['AR online. Point at a victim. I mean… target.', 'Squad deployed. Somebody\u2019s about to get flamed in 4K.', 'Lock on and let my mobs cook.'],
    lock: ['Target locked. Say goodbye to your aura.', 'Locked. My Warden can smell the fear.', 'Crosshair says: it\u2019s personal now.'],
    sonic: ['SONIC BOOM! That one rattled your ancestors.', 'Warden said shhh… then screamed.', 'Bass so deep it unfollowed you.'],
    arrow: ['Five arrows. Zero mercy. Skeleton never misses — today.', 'Pincushion mode: activated.', 'Bone-dry aim, juicy damage.'],
    dragon: ['DRAGON BEAM! Purple is your new skin tone.', 'The Ender Dragon RSVP\u2019d to your downfall.', 'That\u2019s not a laser, that\u2019s a lifestyle.'],
    tnt: ['TNT delivery! Signature required: your soul.', 'Creeper with shades doesn\u2019t look at explosions.', 'Kaboom. Sssso satisfying.'],
    crit: ['CRIT! Clip that!', 'Critical hit — critically embarrassing.', 'Oof. That HP bar is crying.'],
    wasted: ['WASTED. Respawn and reflect.', 'Eliminated. Posting the evidence.', 'GG. You got roasted by a Minecraft cast.'],
    snap: ['Snapped. Roast incoming.', 'Evidence captured. Court is in session.']
  };
  var ROASTS = ['got Sonic Boomed into next week', 'got pinned like a tier list', 'got beamed by a dragon with a grudge', 'met a Creeper in sunglasses — and lost',
    'has the defence stat of wet paper', 'just lost 1000 HP and their dignity', 'was out-played by a pixelated squad', 'should\u2019ve stayed AFK'];
  var lastSay = -9, sayT = 0, nowT = 0;
  function pick(arr) { return arr[Math.floor(Math.random() * arr.length)]; }
  function say(kind, force) {
    if (!force && nowT - lastSay < 1.6) return;
    var t = pick(LINES[kind] || LINES.start);
    lastSay = nowT; sayT = 3;
    if (ui.sayt) ui.sayt.textContent = t;
    cls(ui.say, 'on', true);
    if (voiceOn) call('say', t);
    return t;
  }
  var shakeAmp = 0, flashA = 0, ts = 1, slowT = 0;
  function shake(a) { shakeAmp = Math.max(shakeAmp, a); }
  function haptic(kind, pattern) {
    if (Bridge && Bridge.haptic) call('haptic', kind);
    else { try { navigator.vibrate && navigator.vibrate(pattern || [30]); } catch (e) {} }
  }

  // ------------------------------------------------------------------ crit numbers
  var pops = [];
  function popNumber(text, color, big, at) {
    var s = VK.textSprite(text, color, big ? 70 : 58);
    s.position.copy(at); s.position.x += (Math.random() - 0.5) * 0.5; s.position.y += 0.2;
    var base = big ? 2.6 : 1.5;
    s.userData = { t: 0, base: base, vx: (Math.random() - 0.5) * 0.4 };
    scene.add(s); pops.push(s);
  }
  function updatePops(dt) {
    for (var i = pops.length - 1; i >= 0; i--) {
      var s = pops[i], u = s.userData; u.t += dt;
      var k = u.t / 1.2, pop = k < 0.15 ? E.back(k / 0.15) : 1;
      s.scale.set(u.base * pop, u.base * 0.25 * pop, 1);
      s.position.y += dt * (1.1 - k * 0.6); s.position.x += u.vx * dt;
      s.material.opacity = k > 0.7 ? Math.max(0, 1 - (k - 0.7) / 0.3) : 1;
      if (k >= 1) { scene.remove(s); s.material.map && s.material.map.dispose(); s.material.dispose(); pops.splice(i, 1); }
    }
  }

  // ------------------------------------------------------------------ damage
  function critChance() { return 0.22 + (ret.locked ? 0.13 : 0); }
  function hit(base, spread, at, small) {
    if (dead) return 0;
    var crit = Math.random() < critChance();
    var dmg = Math.round((base + (Math.random() - 0.5) * spread) * (crit ? 1.6 : 1));
    var kill = hp - dmg <= 0;
    hp = Math.max(0, hp - dmg);
    hpUi();
    if (kill) popNumber('-999 WASTED!', '#FF2E4A', true, at);
    else if (crit) { popNumber('-' + dmg + ' CRIT!', '#FFE14A', true, at); AU.ding(undefined, 0.8); say('crit'); }
    else popNumber('-' + dmg, small ? '#FFFFFF' : '#9FFFF8', false, at);
    if (kill) wasted();
    return dmg;
  }
  var deadT = 0;
  function wasted() {
    dead = true; deadT = 0; slowT = 1.8;
    cls(document.body, 'dead', true);
    AU.boom(undefined, 1.2);
    AU.tone({ f: 330, f2: 82, dur: 1.6, vol: 0.25, type: 'sawtooth', lp: 900 });
    haptic('boom', [80, 40, 120, 40, 220]);
    say('wasted', true);
    if (ui.wsub) ui.wsub.textContent = 'TARGET ELIMINATED • +50 AURA';
  }
  function rematch() {
    hp = MAXHP; dead = false; battle++; slowT = 0; ts = 1;
    cls(document.body, 'dead', false); hpUi();
    stuck.forEach(function (s) { s.mesh.visible = false; }); stuck.length = 0;
    toast('⚔️ Rematch! Target HP restored');
    say('start', true);
  }

  // ------------------------------------------------------------------ attacks
  var CD = { sonic: 2.2, arrow: 2.4, dragon: 3.2, tnt: 3.4 };
  var cool = { sonic: 0, arrow: 0, dragon: 0, tnt: 0 };
  var acts = [];
  var stuck = [];
  var tv = new T3.Vector3(), tv2 = new T3.Vector3(), tv3 = new T3.Vector3();
  function wp(obj, out) { obj.updateWorldMatrix(true, false); return out.setFromMatrixPosition(obj.matrixWorld); }
  function attack(kind) {
    if (!(kind in CD)) return false;
    AU.unlock();
    if (cool[kind] > 0) { toast('⏳ ' + kind.toUpperCase() + ' recharging'); return false; }
    if (dead) { toast('💀 Target is WASTED — tap ↻ Rematch'); return false; }
    if (acts.some(function (a) { return a.kind === kind; })) return false;
    cool[kind] = CD[kind];
    var a = { kind: kind, t: 0, fired: {}, tgt: target.clone() };
    acts.push(a);
    cls(ui.hint, 'gone', true); sty(ui.hint, 'opacity', '0');
    say(kind, true);
    return true;
  }
  function once(a, key, t, fn) { if (!a.fired[key] && a.t >= t) { a.fired[key] = true; fn(); } }

  function runSonic(a, dt) {
    var w = M.warden, k = cl(a.t / 0.7);
    var fire = a.t >= 0.7;
    once(a, 'charge', 0, function () { AU.charge(undefined, 0.7, 1.1); });
    w.torso.rotation.x = fire ? L(-0.45, 0.2, cl((a.t - 0.7) / 0.12)) : -0.45 * k;
    w.jaw.rotation.x = fire ? 1.0 : 0.85 * k;                       // unhinged jaw
    w.lA.rotation.x = -0.7 * k; w.rA.rotation.x = -0.7 * k; w.lA.rotation.z = -0.5 * k; w.rA.rotation.z = 0.5 * k;
    var p = fire ? 1 : 0.35 + k * 0.65; w.glowMat.color.setRGB(0.3 * p, p, p);
    w.core.scale.set(1 + k * 1.6, 1 + k * 1.6, 1);
    once(a, 'fire', 0.7, function () {
      AU.sonic(undefined, 1.4);
      haptic('sonic', [100, 40, 180]);
      try { navigator.vibrate && navigator.vibrate([100, 40, 180]); } catch (e) {}
      shake(0.5);
    });
    if (fire) {
      wp(w.mouth, tv);
      for (var i = 0; i < rings.length; i++) {
        var f = (a.t - 0.7 - i * 0.06) / 0.4, rg = rings[i];
        if (f < 0 || f > 1.1) { if (f > 1.1) rg.visible = false; continue; }
        rg.visible = true;
        rg.position.lerpVectors(tv, a.tgt, Math.min(1, f));
        rg.lookAt(a.tgt);
        var s = 0.12 + f * 0.65 + (f > 1 ? (f - 1) * 4 : 0); rg.scale.set(s, s, s);
      }
    }
    once(a, 'hit', 1.1, function () {
      hit(310, 90, a.tgt);
      shake(1.0); flashA = Math.max(flashA, 0.25);
      fx.burst(a.tgt, [0x5FFFF5, 0xFFFFFF, 0x1D6670], 40, 5, 0.8, 0.07, { g: 0.2 });
    });
    return a.t > 1.6;
  }
  function runArrow(a, dt) {
    var s = M.skel;
    s.root.position.x = s.home.x + Math.sin(a.t * 6) * 0.35;      // strafe
    P.aim(s, 0.5 + 0.5 * Math.sin(a.t * 25));
    for (var i = 0; i < 5; i++) {
      (function (i) {
        var t0 = 0.3 + i * 0.16, ar = a.ar || (a.ar = []);
        once(a, 'f' + i, t0, function () {
          AU.twang(undefined, 0.8);
          var m = arrowPool.shift(); arrowPool.push(m);
          wp(s.lA, tv2); tv2.y += 0.05;
          var off = new T3.Vector3((i - 2) * 0.16, (H(i + battle) - 0.5) * 0.3, 0);
          ar[i] = { m: m, from: tv2.clone(), to: a.tgt.clone().add(off), t: 0 };
          m.visible = true; m.trail.visible = true;
        });
        var A = ar[i];
        if (A && A.t <= 0.35) {
          A.t += dt;
          var f = Math.min(1, A.t / 0.35);
          tv.lerpVectors(A.from, A.to, f); tv.y += Math.sin(f * PI) * 0.35;
          tv3.lerpVectors(A.from, A.to, Math.min(1, f + 0.05)); tv3.y += Math.sin(Math.min(1, f + 0.05) * PI) * 0.35;
          A.m.position.copy(tv); A.m.lookAt(tv3);
          if (A.t > 0.35) {
            A.m.trail.visible = false;
            A.m.position.copy(A.to);
            stuck.push({ mesh: A.m, t: 0, q: A.m.quaternion.clone(), seed: i });
            AU.thunk(undefined, 0.8);
            hit(58, 26, A.to, true);
            fx.burst(A.to, [0xFFE14A, 0xFFFFFF], 6, 2.5, 0.4, 0.04, { g: 0.5 });
            shake(0.18);
          }
        }
      })(i);
    }
    return a.t > 1.8;
  }
  var wobQ = new T3.Quaternion(), wobE = new T3.Euler();
  function updateStuck(dt) {
    for (var i = stuck.length - 1; i >= 0; i--) {
      var s = stuck[i]; s.t += dt;
      var w = Math.exp(-s.t * 2.2) * 0.35;
      wobE.set(Math.sin(s.t * 38 + s.seed) * w, Math.cos(s.t * 31 + s.seed) * w, 0);
      s.mesh.quaternion.copy(s.q).multiply(wobQ.setFromEuler(wobE));
      if (s.t > 3) { s.mesh.visible = false; stuck.splice(i, 1); }
    }
  }
  function runDragon(a, dt) {
    var d = M.dragon, f = cl(a.t / 2.6);
    var hh = 8 * Math.tan(30 * PI / 180), hw = hh * camera.aspect;
    // dive across the top of the frame
    d.root.position.set(L(-hw * 1.9, hw * 1.9, E.io(f)), hh * L(0.85, 0.42, Math.sin(f * PI)), -8.5 + Math.sin(f * PI) * 1.6);
    d.root.rotation.set(0, PI / 2 - 0.35, -0.28 + Math.sin(f * PI) * 0.15);
    var firing = a.t > 0.6 && a.t < 1.95;
    P.flap(d, a.t * 9, firing ? 0.3 : 0.8); P.serpent(d, a.t, firing ? 1 : 0);
    d.neck.forEach(function (n, i) { n.rotation.y += firing ? -0.18 : 0; n.rotation.x += firing ? 0.16 : 0; });
    once(a, 'roar', 0.35, function () { AU.roar(undefined, 1.3); haptic('rumble', [60, 30, 90, 30, 140]); });
    once(a, 'beam', 0.6, function () { AU.beam(undefined, 1.35, 1.1); });
    beamCore.visible = beamGlow.visible = beamOuter.visible = firing;
    if (firing) {
      wp(d.mouth, tv);
      var wob = 1 + Math.sin(a.t * 50) * 0.12;
      VK.span(beamCore, tv, a.tgt, 0.05 * wob); VK.span(beamGlow, tv, a.tgt, 0.13 * wob); VK.span(beamOuter, tv, a.tgt, 0.26 * wob);
      pl.position.copy(a.tgt); pl.intensity = 18 * wob;
      // swirling Ender particles around the beam
      for (var i = 0; i < 3; i++) {
        var u = Math.random();
        tv2.lerpVectors(tv, a.tgt, u);
        var ang = a.t * 14 + u * 20 + i * 2.1;
        tv3.set(Math.cos(ang), Math.sin(ang), Math.cos(ang * 0.7)).multiplyScalar(0.9);
        fx.burst(tv2.add(tv3.clone().multiplyScalar(0.15)), [0xC060FF, 0xE6A8FF, 0x5A1A9A], 1, 1.2, 0.5, 0.05, { g: -0.1, dir: tv3 });
      }
      shake(0.12);
    } else pl.intensity = 0;
    [0.95, 1.35, 1.75].forEach(function (tt, j) {
      once(a, 'h' + j, tt, function () { hit(j === 2 ? 170 : 105, 50, a.tgt, j < 2); fx.burst(a.tgt, [0xC060FF, 0xFFFFFF, 0x220033], 18, 4, 0.7, 0.07, { g: 0.2 }); });
    });
    if (a.t > 2.6) { beamCore.visible = beamGlow.visible = beamOuter.visible = false; pl.intensity = 0; return true; }
    return false;
  }
  function runTnt(a, dt) {
    var c = M.creeper;
    if (a.t < 0.32) { c.root.position.y = c.home.y + Math.sin(a.t / 0.32 * PI) * 0.35; c.head.rotation.x = -0.3; } else c.root.position.y = c.home.y;
    once(a, 'launch', 0.3, function () { AU.pop(undefined, 1.2); AU.whoosh(undefined, 0.6, true); wp(c.head, tv2); a.from = tv2.clone(); a.from.y += 0.35; });
    if (a.t >= 0.3 && a.t < 0.9) {
      var f = (a.t - 0.3) / 0.6;
      tnt.visible = true;
      tnt.position.lerpVectors(a.from, a.tgt, f); tnt.position.y += Math.sin(f * PI) * 1.4;
      tnt.rotation.set(a.t * 9, a.t * 7, 0);
    }
    once(a, 'land', 0.9, function () { AU.thunk(undefined, 1); AU.fuse(undefined, 0.9, 1.3); tnt.rotation.set(0.2, 0.6, 0); });
    if (a.t >= 0.9 && a.t < 1.8) {
      tnt.position.copy(a.tgt);
      var fl = Math.sin(a.t * L(14, 46, (a.t - 0.9) / 0.9)) > 0 ? 1 : 0;
      tntMat.emissive.setRGB(fl, fl, fl);
      var sw = 1 + (a.t - 0.9) * 0.3; tnt.scale.set(sw, sw, sw);
    }
    once(a, 'boom', 1.8, function () {
      tnt.visible = false; tnt.scale.set(1, 1, 1); tntMat.emissive.setRGB(0, 0, 0);
      AU.boom(undefined, 1.5);
      haptic('boom', [90, 30, 160, 40, 120]);
      shake(1.2); flashA = Math.max(flashA, 0.55);
      flashBall.visible = true; flashBall.position.copy(a.tgt); a.fb = 0;
      fx.burst(a.tgt, [0xFFFFFF, 0xFFE14A, 0xFF8A3A, 0xFF3A2A, 0x333333], 70, 7, 1.3, 0.12, { up: 1.5 });
      fx.burst(a.tgt, [0xFF2E9A, 0x2EF2E2, 0x7DFF3A, 0xFFC93C], 50, 6, 1.6, 0.06, { up: 2, g: 0.5 }); // confetti
      hit(330, 120, a.tgt);
    });
    if (a.fb != null) { a.fb += dt; var s = 0.2 + a.fb * 6; flashBall.scale.set(s, s, s); flashBall.material.opacity = Math.max(0, 0.9 - a.fb * 2.4); if (a.fb > 0.4) flashBall.visible = false; }
    return a.t > 2.4;
  }
  var RUN = { sonic: runSonic, arrow: runArrow, dragon: runDragon, tnt: runTnt };

  // ------------------------------------------------------------------ idle life
  function idle(t, dt) {
    var busy = {}; acts.forEach(function (a) { busy[a.kind] = true; });
    [['warden', 'sonic'], ['skel', 'arrow'], ['creeper', 'tnt']].forEach(function (p) {
      var m = M[p[0]];
      if (!busy[p[1]]) {
        P.reset(m);
        m.root.position.copy(m.home);
        P.idle(m, t + m.home.x * 3);
        if (m === M.warden) { var q = 0.55 + 0.45 * Math.sin(t * 4); m.glowMat.color.setRGB(0.25 * q, q, q); m.core.scale.set(1, 1, 1); m.tL.rotation.z = Math.sin(t * 8) * 0.15; m.tR.rotation.z = -Math.sin(t * 8 + 1) * 0.15; }
        if (m === M.creeper) { m.glint.scale.setScalar(Math.max(1, Math.sin(t * 1.3) * 4 - 2.6)); }
      }
      // face the camera at rest, swing round to the target to attack
      var toT = Math.atan2(target.x - m.root.position.x, target.z - m.root.position.z), toCam = Math.atan2(-m.root.position.x, -m.root.position.z) * 0.7 + toT * 0.3;
      var want = busy[p[1]] ? toT : toCam;
      var d = want - m.yaw; while (d > PI) d -= 2 * PI; while (d < -PI) d += 2 * PI;
      m.yaw += d * Math.min(1, dt * (busy[p[1]] ? 14 : 4));
      m.root.rotation.y = m.yaw;
    });
    if (!busy.dragon) {
      var d = M.dragon;
      d.root.position.set(d.home.x + Math.sin(t * 0.5) * 1.1, d.home.y + Math.sin(t * 0.9) * 0.25, d.home.z + Math.cos(t * 0.5) * 0.6);
      // heading follows the orbit velocity (smooth turn at the ends)
      d.root.rotation.set(0, Math.atan2(Math.cos(t * 0.5) * 1.1, -Math.sin(t * 0.5) * 0.6), Math.sin(t * 0.5) * 0.2);
      P.flap(d, t * 4, 0.6); P.serpent(d, t, 0);
    }
  }

  // ------------------------------------------------------------------ input
  function on(el, ev, f) { if (el && el.addEventListener) el.addEventListener(ev, f); }
  ['sonic', 'arrow', 'dragon', 'tnt'].forEach(function (k) {
    var b = $('a_' + (k === 'arrow' ? 'arrow' : k));
    on(b, 'click', function (e) { e && e.stopPropagation && e.stopPropagation(); attack(k); });
  });
  on($('shut'), 'click', function (e) { e && e.stopPropagation && e.stopPropagation(); snap(false); });
  on($('flip'), 'click', function (e) { e && e.stopPropagation && e.stopPropagation(); rematch(); });
  on($('close'), 'click', function (e) { e && e.stopPropagation && e.stopPropagation(); call('close'); });
  on(ui.voice, 'click', function (e) { e && e.stopPropagation && e.stopPropagation(); setVoice(!voiceOn); call('voice', voiceOn ? 'on' : 'off'); });
  function setVoice(v) { voiceOn = !!v; if (ui.voice) ui.voice.textContent = (voiceOn ? '🔊' : '🔇') + ' MAGIN-X'; }
  function lockAt(x, y) {
    var nearRet = Math.hypot(x - ret.x, y - ret.y) < 44;
    if (ret.locked && nearRet) { ret.locked = false; ret.x = W / 2; ret.y = Hh * 0.44; }
    else { ret.locked = true; ret.x = x; ret.y = y; AU.ding(undefined, 0.6); haptic('tick', [15]); say('lock'); }
    applyRet();
  }
  function applyRet() {
    sty(ui.ret, 'left', ret.x + 'px'); sty(ui.ret, 'top', ret.y + 'px');
    cls(ui.ret, 'lock', ret.locked);
    if (ui.retl) ui.retl.textContent = ret.locked ? 'LOCKED ✓' : 'SCANNING…';
    updateTarget();
  }
  on($('stage'), 'pointerdown', function (e) {
    AU.unlock();
    var y = e.clientY, f = bottomFrac();
    if (y > Hh * (1 - f) || y < 120) return;
    lockAt(e.clientX, y);
  });
  window.addEventListener && window.addEventListener('resize', function () {
    W = window.innerWidth || W; Hh = window.innerHeight || Hh;
    if (renderer) renderer.setSize(W, Hh, false);
    if (!ret.locked) { ret.x = W / 2; ret.y = Hh * 0.44; }
    layout(); applyRet();
  });

  // ------------------------------------------------------------------ Snap & Roast
  function roastLine() { return 'TARGET ' + pick(ROASTS); }
  function snap(auto) {
    if (snapping) return false;
    snapping = true;
    AU.shutter(); flashA = 1; haptic('tap', [20]);
    var roast = roastLine();
    var url = null;
    try {
      if (renderer) renderer.render(scene, camera);
      var sc = Math.min(1, 1080 / (W * DPR)) * DPR, cw = Math.round(W * sc), ch = Math.round(Hh * sc);
      var c = document.createElement('canvas'); c.width = cw; c.height = ch;
      var g = c.getContext('2d');
      if (g) {
        if (renderer) g.drawImage(glc, 0, 0, cw, ch);
        g.save(); g.scale(sc, sc);
        // reticle
        g.strokeStyle = ret.locked ? '#FF2E4A' : '#2EF2E2'; g.lineWidth = 4;
        var rx = ret.x, ry = ret.y, rr = 40;
        [[-1, -1], [1, -1], [-1, 1], [1, 1]].forEach(function (q) { g.beginPath(); g.moveTo(rx + q[0] * rr, ry + q[1] * (rr - 16)); g.lineTo(rx + q[0] * rr, ry + q[1] * rr); g.lineTo(rx + q[0] * (rr - 16), ry + q[1] * rr); g.stroke(); });
        g.beginPath(); g.arc(rx, ry, 28, 0, PI * 2); g.setLineDash && g.setLineDash([8, 6]); g.stroke(); g.setLineDash && g.setLineDash([]);
        // HP bar
        var bx = 14, by = 64, bw = W - 28;
        g.fillStyle = 'rgba(0,0,0,.6)'; g.fillRect(bx - 3, by - 3, bw + 6, 20);
        g.fillStyle = '#2a0b12'; g.fillRect(bx, by, bw, 14);
        g.fillStyle = '#FF2E4A'; g.fillRect(bx, by, bw * Math.max(0, hp) / MAXHP, 14);
        g.font = '900 12px "Arial Black", Impact, sans-serif'; g.fillStyle = '#fff'; g.textAlign = 'left'; g.fillText('TARGET HP', bx, by - 8);
        g.textAlign = 'right'; g.fillStyle = '#FFC93C'; g.fillText(Math.round(hp) + ' / ' + MAXHP, bx + bw, by - 8);
        if (dead) {
          g.fillStyle = 'rgba(0,0,0,.35)'; g.fillRect(0, 0, W, Hh);
          g.textAlign = 'center'; g.font = 'italic 900 ' + Math.round(W * 0.17) + 'px "Arial Black", Impact, sans-serif';
          g.lineWidth = 8; g.strokeStyle = '#000'; g.strokeText('WASTED', W / 2, Hh * 0.42); g.fillStyle = '#C8102E'; g.fillText('WASTED', W / 2, Hh * 0.42);
        }
        // roast banner + watermark
        g.textAlign = 'center'; g.font = '900 ' + Math.round(Math.min(22, W * 0.055)) + 'px system-ui, sans-serif';
        g.fillStyle = 'rgba(10,8,18,.78)'; g.fillRect(0, Hh - 128, W, 70);
        g.fillStyle = '#FFE14A'; g.fillText('🔥 ' + roast.toUpperCase(), W / 2, Hh - 98);
        g.font = '800 11px system-ui, sans-serif'; g.fillStyle = '#2EF2E2'; g.fillText('ABSOLUTION AR MOB BATTLE • ROASTED BY MAGIN-X', W / 2, Hh - 74);
        g.restore();
        url = c.toDataURL('image/png');
      }
    } catch (e) { log('snap: ' + e); }
    if (!url) { snapping = false; toast('Couldn\u2019t capture — try again'); return false; }
    toast(auto ? '💀 WASTED — posting the evidence…' : '📸 Roasting…', 6);
    say('snap', true);
    if (Bridge && Bridge.snap) call('snap', url, roast, dead ? 1 : 0, battle);
    else setTimeout(function () { window.AR.onPosted(false, 'Snap ready (no chat bridge)'); }, 300);
    return true;
  }

  // ------------------------------------------------------------------ frame
  var last = 0, raf = window.requestAnimationFrame || function (f) { return setTimeout(function () { f(Date.now()); }, 16); }, errors = 0, frames = 0;
  var cdEls = {}; ['sonic', 'arrow', 'dragon', 'tnt'].forEach(function (k) { var b = $('a_' + k); cdEls[k] = { b: b, c: b && b.querySelector ? b.querySelector('.cd') : null }; });
  function frame(rdt) {
    nowT += rdt;
    // slow-motion on the killing blow
    if (slowT > 0) { slowT -= rdt; ts = slowT > 0.4 ? 0.22 : L(1, 0.22, Math.max(0, slowT) / 0.4); } else ts = 1;
    var dt = rdt * ts;
    idle(nowT, rdt);
    for (var i = acts.length - 1; i >= 0; i--) {
      var a = acts[i]; a.t += dt;
      var done = false;
      try { done = RUN[a.kind](a, dt); } catch (e) { errors++; log(a.kind + ': ' + e); done = true; }
      if (done) {
        acts.splice(i, 1);
        rings.forEach(function (r) { if (a.kind === 'sonic') r.visible = false; });
      }
    }
    updateStuck(dt);
    updatePops(dt);
    fx.update(Math.min(0.05, dt));
    Object.keys(cool).forEach(function (k) {
      if (cool[k] > 0) cool[k] = Math.max(0, cool[k] - rdt);
      var e = cdEls[k]; if (e) { sty(e.c, 'height', (cool[k] / CD[k] * 100).toFixed(1) + '%'); cls(e.b, 'busy', cool[k] > 0); }
    });
    if (dead) {
      deadT += rdt;
      if (deadT > 1.5 && !snapping && !autoSnapped) { autoSnapped = battle; snap(true); }
    }
    if (autoSnapped && autoSnapped !== battle) autoSnapped = 0;
    shakeAmp *= Math.exp(-rdt * 7);
    flashA *= Math.exp(-rdt * 8);
    var sx = (Math.random() - 0.5) * shakeAmp * 18, sy = (Math.random() - 0.5) * shakeAmp * 18;
    sty(ui.stage, 'transform', shakeAmp > 0.02 ? 'translate(' + sx.toFixed(1) + 'px,' + sy.toFixed(1) + 'px)' : 'none');
    sty(ui.flash, 'opacity', flashA.toFixed(3));
    if (sayT > 0 && (sayT -= rdt) <= 0) cls(ui.say, 'on', false);
    if (toastT > 0 && (toastT -= rdt) <= 0) cls(ui.toast, 'on', false);
    frames++;
  }
  var autoSnapped = 0;
  function loop(now) {
    var dt = last ? Math.min(0.1, Math.max(0, (now - last) / 1000)) : 1 / 60;
    last = now;
    try { frame(dt); } catch (e) { errors++; if (errors < 20) log('frame: ' + (e && e.stack || e)); }
    if (renderer && !document.hidden) { try { renderer.render(scene, camera); } catch (e) { errors++; if (errors < 20) log('render: ' + e); } }
    raf(loop);
  }
  hpUi(); applyRet(); AU.init();
  raf(loop);
  setTimeout(function () { say('start', true); }, 600);

  window.AR = {
    attack: attack, snap: snap, rematch: rematch, lockAt: lockAt, setVoice: setVoice,
    setCamera: function (ok) { cls(document.body, 'nocam', !ok); if (!ok) toast('📷 Camera off — battling in the void'); },
    onPosted: function (ok, msg) { snapping = false; toast(msg || (ok ? '📸 Posted to chat · +50 Aura' : 'Couldn\u2019t post the snap'), 3.2); if (ok) { AU.xp ? AU.xp() : AU.ding(undefined, 1); } },
    state: function () { return { hp: hp, dead: dead, battle: battle, acts: acts.map(function (a) { return a.kind; }), cool: Object.assign({}, cool), stuck: stuck.length, pops: pops.length, errors: errors, frames: frames, locked: ret.locked, target: target.toArray(), snapping: snapping }; },
    _cd: CD
  };
  call('ready');
})();
