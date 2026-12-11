/*
 * ABSOLUTION — 5-minute real-time anime battle trailer (Three.js + Web Audio, zero video files).
 * TrailerDirector: a deterministic 300 s timeline of shots. Every frame is a pure function of the
 * playhead T (so the scrub bar can jump anywhere), while one-shot sounds / bursts / cards are
 * events fired only when the playhead crosses them during normal playback.
 */
(function () {
  'use strict';
  var T3 = window.THREE, VK = window.VoxKit, P = VK.pose, E = VK.ease, H = VK.hash, L = VK.lerp, cl = VK.clamp01;
  var PI = Math.PI;
  var DUR = 300;
  var Bridge = window.TrailerBridge || null;
  var qs = (location.search || '');
  var REPLAY = /mode=replay/.test(qs);
  function log(m) { try { if (Bridge && Bridge.log) Bridge.log(String(m)); } catch (e) {} }
  function haptic(k) { try { if (Bridge && Bridge.haptic) Bridge.haptic(k); } catch (e) {} }
  function $(id) { return document.getElementById(id); }

  // ------------------------------------------------------------------ renderer
  var W = window.innerWidth || 360, Hh = window.innerHeight || 760;
  var canvas = $('gl');
  var renderer = null, pr = Math.min(window.devicePixelRatio || 1, 1.75);
  try {
    renderer = new T3.WebGLRenderer({ canvas: canvas, antialias: false, alpha: false, powerPreference: 'high-performance', preserveDrawingBuffer: false });
    renderer.setPixelRatio(pr);
    renderer.setSize(W, Hh, false);
    renderer.debug.onShaderError = function () { log('shader error → rim off'); VK.disableRim(); };
  } catch (e) { renderer = null; log('webgl unavailable: ' + e); }

  var scene = new T3.Scene();
  var camera = new T3.PerspectiveCamera(55, W / Hh, 0.1, 900);
  var look = new T3.Vector3();
  scene.fog = new T3.Fog(0xF2B878, 45, 170);

  // ------------------------------------------------------------------ lights
  var sunDir = new T3.Vector3(-0.5, 0.2, -1).normalize();
  var sun = new T3.DirectionalLight(0xFFD7A0, 2.2);
  sun.position.copy(sunDir).multiplyScalar(100);
  scene.add(sun);
  var hemi = new T3.HemisphereLight(0xBFD6FF, 0xC89A5A, 0.9);
  scene.add(hemi);
  var flashLight = new T3.PointLight(0xDDF4FF, 0, 80, 1.6);
  scene.add(flashLight);

  // ------------------------------------------------------------------ sky
  var skyU = {
    uTop: { value: new T3.Color(0x4A6FB5) }, uMid: { value: new T3.Color(0xF6B26B) }, uBot: { value: new T3.Color(0xF7C77E) },
    uSun: { value: sunDir.clone() }, uMoon: { value: sunDir.clone() }, uSunCol: { value: new T3.Color(0xFFD08A) },
    uEcl: { value: 0 }, uFlash: { value: 0 }, uGold: { value: 0 }
  };
  var sky = new T3.Mesh(new T3.SphereGeometry(500, 32, 16), new T3.ShaderMaterial({
    uniforms: skyU, side: T3.BackSide, depthWrite: false, fog: false,
    vertexShader: 'varying vec3 vDir;\nvoid main(){ vDir = position; vec4 p = modelViewMatrix * vec4(position,1.0); gl_Position = projectionMatrix * p; }',
    fragmentShader: [
      'uniform vec3 uTop; uniform vec3 uMid; uniform vec3 uBot; uniform vec3 uSun; uniform vec3 uMoon; uniform vec3 uSunCol;',
      'uniform float uEcl; uniform float uFlash; uniform float uGold;',
      'varying vec3 vDir;',
      'float hsh(vec3 p){ return fract(sin(dot(p, vec3(12.9898,78.233,45.164))) * 43758.5453); }',
      'void main(){',
      '  vec3 d = normalize(vDir);',
      '  float h = d.y;',
      '  vec3 col = mix(uMid, uTop, smoothstep(0.0, 0.6, h));',
      '  col = mix(uBot, col, smoothstep(-0.2, 0.05, h));',
      '  float sd = max(dot(d, uSun), 0.0);',
      '  float md = max(dot(d, uMoon), 0.0);',
      '  float moon = smoothstep(0.99905, 0.99925, md) * step(0.02, uEcl);',
      '  float disc = smoothstep(0.9989, 0.9992, sd);',
      '  col += uSunCol * (pow(sd, 8.0) * 0.55 + pow(sd, 64.0) * 0.7) * (1.0 - uEcl * 0.8);',
      '  col = mix(col, uSunCol * 1.8, disc * (1.0 - moon));',
      '  col += vec3(1.0, 0.55, 0.35) * pow(sd, 240.0) * uEcl * 3.0 * (1.0 - moon);',
      '  col += vec3(1.0, 0.82, 0.5) * pow(sd, 22.0) * uEcl * 0.35;',
      '  col = mix(col, vec3(0.01, 0.0, 0.02), moon);',
      '  float st = step(0.9965, hsh(floor(d * 240.0))) * smoothstep(0.05, 0.4, h) * uEcl;',
      '  col += vec3(st);',
      '  col += vec3(1.0, 0.78, 0.3) * uGold * 0.35 * smoothstep(-0.1, 0.5, h);',
      '  col += vec3(uFlash);',
      '  gl_FragColor = vec4(col, 1.0);',
      '  #include <tonemapping_fragment>',
      '  #include <colorspace_fragment>',
      '}'
    ].join('\n')
  }));
  sky.frustumCulled = false;
  scene.add(sky);

  // ------------------------------------------------------------------ terrain
  var N = 96, HALF = 48, HG = new Float32Array(N * N);
  function smooth(t) { t = cl(t); return t * t * (3 - 2 * t); }
  function flat(h, x, z, cx, cz, r, to) { var d = Math.hypot(x - cx, z - cz); return to + (h - to) * smooth((d - r) / 9); }
  function rawH(x, z) {
    var h = 3.2 + 2.6 * Math.sin(x * 0.09 + z * 0.035) + 1.9 * Math.sin(z * 0.12 - x * 0.045 + 1.3) + 1.1 * Math.sin((x + z) * 0.21) + 0.6 * Math.sin(x * 0.37 - z * 0.29);
    h = flat(h, x, z, 0, 2, 15, 1);
    h = flat(h, x, z, -26, -30, 13, 1);
    h = flat(h, x, z, 26, -26, 10, 1);
    return Math.max(0, Math.round(h));
  }
  for (var i = 0; i < N; i++) for (var j = 0; j < N; j++) HG[i * N + j] = rawH(i - HALF + 0.5, j - HALF + 0.5);
  function cellH(i, j) { if (i < 0 || j < 0 || i >= N || j >= N) return 0; return HG[i * N + j]; }
  /** Smoothed ground height (bilinear over column tops) so walkers glide up dune steps. */
  function gs(x, z) {
    var fx = x + HALF - 0.5, fz = z + HALF - 0.5, i0 = Math.floor(fx), j0 = Math.floor(fz), tx = fx - i0, tz = fz - j0;
    var a = cellH(i0, j0), b = cellH(i0 + 1, j0), c = cellH(i0, j0 + 1), d = cellH(i0 + 1, j0 + 1);
    return L(L(a, b, tx), L(c, d, tx), tz);
  }
  (function buildTerrain() {
    var geo = new T3.BoxGeometry(1, 1, 1), ink = new T3.BoxGeometry(1.06, 1.0, 1.06);
    var mat = VK.mat(0xffffff);
    var im = new T3.InstancedMesh(geo, mat, N * N), io = new T3.InstancedMesh(ink, VK.inkMat, N * N);
    var m4 = new T3.Matrix4(), c = new T3.Color(), q = new T3.Quaternion(), v = new T3.Vector3(), s = new T3.Vector3();
    var sands = [0xE9C98B, 0xDDBA77, 0xF1D79E, 0xD6AF6B, 0xE4C283];
    var n = 0;
    for (var i = 0; i < N; i++) for (var j = 0; j < N; j++) {
      var h = HG[i * N + j], hh = h + 4;
      m4.compose(v.set(i - HALF + 0.5, h - hh / 2, j - HALF + 0.5), q, s.set(1, hh, 1));
      im.setMatrixAt(n, m4);
      m4.compose(v.set(i - HALF + 0.5, h - hh / 2 + 0.02, j - HALF + 0.5), q, s.set(1, hh, 1));
      io.setMatrixAt(n, m4);
      im.setColorAt(n, c.set(sands[Math.floor(H(i * 31 + j * 17) * sands.length)]));
      n++;
    }
    scene.add(im); scene.add(io);
    var plane = new T3.Mesh(new T3.PlaneGeometry(1400, 1400), VK.mat(0xE2BF80));
    plane.rotation.x = -PI / 2; plane.position.y = -0.03;
    scene.add(plane);
  })();

  // ------------------------------------------------------------------ landmarks
  var sandstone = VK.mat(0xE3CB8F), sandD = VK.mat(0xC9A86A), terra = VK.mat(0xD8752E), terraB = VK.mat(0x3D7EC4);
  (function pyramid() {
    var g = new T3.Group(); g.position.set(-26, 1, -30);
    for (var l = 0; l < 12; l++) {
      var w = 23 - l * 2;
      g.add(VK.box(w, 1, w, l % 3 === 2 ? sandD : sandstone, 0, l + 0.5, 0));
    }
    g.add(VK.box(1, 1, 1, VK.mat(0xFFC93C, { emissive: 0x7a4a00, ei: 0.8 }), 0, 12.5, 0));
    g.add(VK.box(2.2, 3, 0.4, VK.mat(0x2a1a10), 0, 1.5, 11.4, true));
    scene.add(g);
  })();
  var temple = new T3.Group();
  (function buildTemple() {
    var g = temple; g.position.set(26, 1, -26);
    g.add(VK.box(13, 6, 11, sandstone, 0, 3, 0));
    g.add(VK.box(13.2, 0.6, 11.2, terra, 0, 4.2, 0, true));
    g.add(VK.box(9, 3, 7, sandD, 0, 7.5, -1));
    g.add(VK.box(3, 3, 0.3, terraB, 0, 7.5, 2.6, true));
    [-5, 5].forEach(function (x) {
      g.add(VK.box(3, 10, 3, sandstone, x, 5, 5));
      g.add(VK.box(3.2, 0.5, 3.2, terra, x, 8.2, 5, true));
      g.add(VK.box(3.4, 0.6, 3.4, sandD, x, 10.3, 5));
      g.add(VK.box(0.8, 1.2, 0.2, VK.mat(0x1a120c), x, 7, 6.55, true));
    });
    g.add(VK.box(2.4, 3.2, 0.3, VK.mat(0x1a120c), 0, 1.6, 5.55, true));
    scene.add(g);
  })();
  (function cacti() {
    var cm = VK.mat(0x2F8A3A), cd = VK.mat(0x1F6A2A);
    for (var k = 0; k < 34; k++) {
      var x = (H(k * 3.3) - 0.5) * 92, z = (H(k * 7.1 + 2) - 0.5) * 92;
      if (Math.hypot(x, z - 2) < 19 || Math.hypot(x + 26, z + 30) < 15 || Math.hypot(x - 26, z + 26) < 11) continue;
      var g = new T3.Group(); g.position.set(x, gs(x, z), z);
      var h = 2 + Math.floor(H(k) * 3);
      g.add(VK.box(0.7, h, 0.7, cm, 0, h / 2, 0));
      if (H(k * 9) > 0.4) { g.add(VK.box(0.8, 0.5, 0.5, cd, 0.6, h * 0.55, 0)); g.add(VK.box(0.5, 1.2, 0.5, cm, 0.95, h * 0.55 + 0.6, 0)); }
      if (H(k * 13) > 0.5) { g.add(VK.box(0.8, 0.5, 0.5, cd, -0.6, h * 0.4, 0)); g.add(VK.box(0.5, 1, 0.5, cm, -0.95, h * 0.4 + 0.5, 0)); }
      scene.add(g);
    }
  })();

  // clouds (storm)
  var cloudMat = VK.mat(0x2C2838, { emissive: 0x000000, unique: true });
  var clouds = new T3.Group(); scene.add(clouds);
  for (var ci = 0; ci < 22; ci++) {
    var cg = new T3.Group();
    var cx = (H(ci * 2.7) - 0.5) * 150, cz = (H(ci * 5.3) - 0.5) * 150 - 20;
    cg.position.set(cx, 0, cz);
    for (var cb = 0; cb < 6; cb++) cg.add(VK.box(6 + H(ci * 9 + cb) * 10, 2 + H(ci + cb * 3) * 2.5, 6 + H(ci * 4 + cb) * 9, cloudMat, (H(ci + cb * 11) - 0.5) * 14, H(cb + ci) * 2, (H(cb * 5 + ci) - 0.5) * 12, true));
    clouds.add(cg);
  }

  // sandstorm particles
  var SAND_N = 1400;
  var sandGeo = new T3.BufferGeometry();
  var sandPos = new Float32Array(SAND_N * 3), sandSeed = new Float32Array(SAND_N * 3);
  for (i = 0; i < SAND_N; i++) { sandSeed[i * 3] = H(i * 1.7); sandSeed[i * 3 + 1] = H(i * 2.9 + 1); sandSeed[i * 3 + 2] = H(i * 4.3 + 2); }
  sandGeo.setAttribute('position', new T3.BufferAttribute(sandPos, 3));
  var sandMat = new T3.PointsMaterial({ color: 0xF3D6A0, size: 0.13, transparent: true, opacity: 0.6, depthWrite: false });
  var sandPts = new T3.Points(sandGeo, sandMat);
  sandPts.frustumCulled = false;
  scene.add(sandPts);

  // ------------------------------------------------------------------ cast
  var A = {
    player: VK.player(1), warden: VK.warden(1), skel: VK.skeleton(1), creeper: VK.creeper(1), golem: VK.golem(1),
    allay: VK.allay(1), dragon: VK.dragon(2.0), hero: VK.herobrine(1.06), e303: VK.entity303(1.06)
  };
  A.g = [VK.guardian(1.3), VK.guardian(1.3), VK.guardian(1.3), VK.guardian(1.3)];
  var ACTORS = [A.player, A.warden, A.skel, A.creeper, A.golem, A.allay, A.dragon, A.hero, A.e303].concat(A.g);
  var HEROES = [A.player, A.warden, A.skel, A.creeper, A.golem, A.allay, A.dragon];
  var shadowGeo = new T3.CircleGeometry(1, 16), shadowMat = new T3.MeshBasicMaterial({ color: 0x000000, transparent: true, opacity: 0.32, depthWrite: false });
  var goldShell = VK.mat(0xFFD24A, { glow: true, add: true, opacity: 0.22 });
  ACTORS.forEach(function (a) {
    scene.add(a.root);
    var sh = new T3.Mesh(shadowGeo, shadowMat);
    sh.rotation.x = -PI / 2;
    var r = a.kind === 'dragon' ? 3.2 : a.kind === 'warden' || a.kind === 'golem' ? 0.9 : a.kind === 'guardian' ? 0 : 0.55;
    sh.scale.set(r, r, r);
    sh.visible = r > 0;
    scene.add(sh);
    a.shadow = sh;
    a.shell = new T3.Mesh(new T3.SphereGeometry(1, 12, 10), goldShell);
    a.shell.scale.set(a.h * 0.42, a.h * 0.62, a.h * 0.42);
    a.shell.position.y = a.h * 0.5;
    a.shell.visible = false;
    a.root.add(a.shell);
  });
  // Herobrine's netherite blade (white-hot edge)
  (function () {
    var h = VK.hand(A.hero.rA, A.hero.s), s = A.hero.s;
    var g = new T3.Group(); h.add(g);
    g.add(VK.box(0.06 * s, 0.22 * s, 0.06 * s, VK.mat(0x222222), 0, 0, 0));
    g.add(VK.box(0.32 * s, 0.06 * s, 0.08 * s, VK.mat(0xE8FBFF, { glow: true }), 0, 0.12 * s, 0));
    g.add(VK.box(0.1 * s, 1.0 * s, 0.05 * s, VK.mat(0x3a3540, { emissive: 0x6688aa, ei: 0.5 }), 0, 0.65 * s, 0));
    var gl = new T3.Mesh(VK.boxGeo(0.22 * s, 1.1 * s, 0.16 * s), VK.mat(0xCFF6FF, { glow: true, add: true, opacity: 0.35 }));
    gl.position.y = 0.65 * s; g.add(gl);
    A.hero.sword = g;
  })();

  // ------------------------------------------------------------------ deterministic FX meshes
  var fxRoot = new T3.Group(); scene.add(fxRoot);
  function addm(geo, mat) { var m = new T3.Mesh(geo, mat); m.visible = false; m.frustumCulled = false; fxRoot.add(m); return m; }
  var ringGeo = new T3.TorusGeometry(1, 0.12, 6, 28);
  var cyanAdd = VK.mat(0x5FFFF5, { glow: true, add: true, opacity: 0.85 });
  var rings = []; for (i = 0; i < 7; i++) rings.push(addm(ringGeo, cyanAdd));
  var cyl = new T3.CylinderGeometry(1, 1, 1, 14, 1, true);
  var beamCore = addm(cyl, VK.mat(0xF6D8FF, { glow: true }));
  var beamGlow = addm(cyl, VK.mat(0xA03CFF, { glow: true, add: true, opacity: 0.55 }));
  var goldCore = VK.mat(0xFFF2B0, { glow: true }), goldGlow = VK.mat(0xFFB020, { glow: true, add: true, opacity: 0.5 });
  var cmdBeams = []; for (i = 0; i < 6; i++) cmdBeams.push([addm(cyl, goldCore), addm(cyl, goldGlow)]);
  var chanMats = [0x5FFFF5, 0xC060FF, 0xFFFFFF, 0x7FDFFF, 0x7DFF3A, 0xFFC93C].map(function (c) { return VK.mat(c, { glow: true, add: true, opacity: 0.75 }); });
  var chanBeams = chanMats.map(function (m) { return addm(cyl, m); });
  var boltMat = VK.mat(0xE6FAFF, { glow: true });
  var boltHalo = VK.mat(0x8FD8FF, { glow: true, add: true, opacity: 0.45 });
  var bolts = []; for (i = 0; i < 5; i++) { var bs = [], bh = []; for (j = 0; j < 12; j++) { bs.push(addm(VK.boltGeo, boltMat)); bh.push(addm(VK.boltGeo, boltHalo)); } bolts.push({ s: bs, h: bh }); }
  var shockMat = VK.mat(0xFFFFFF, { glow: true, add: true, opacity: 0.7, unique: true });
  var shock = addm(new T3.RingGeometry(0.85, 1, 48), shockMat); shock.rotation.x = -PI / 2;
  var orb = addm(new T3.SphereGeometry(1, 18, 14), VK.mat(0xF0E6FF, { glow: true, add: true, opacity: 0.85 }));
  var orbHalo = addm(new T3.SphereGeometry(1, 18, 14), VK.mat(0xB57BFF, { glow: true, add: true, opacity: 0.3 }));
  var slashMat = VK.mat(0xE6D6FF, { glow: true, add: true, opacity: 0.8, unique: true });
  var slash = addm(new T3.TorusGeometry(1.6, 0.08, 4, 32, PI * 1.1), slashMat);
  var arrowGeo = new T3.BoxGeometry(0.05, 0.05, 0.9), arrowMat = VK.mat(0xEDE2C8, { glow: true }), arrowGold = VK.mat(0xFFD24A, { glow: true });
  var trailMat = VK.mat(0xBFF6FF, { glow: true, add: true, opacity: 0.5 });
  var arrows = []; for (i = 0; i < 15; i++) { var am = addm(arrowGeo, arrowMat); var tr = new T3.Mesh(VK.boxGeo(0.03, 0.03, 1.6), trailMat); tr.position.z = -1.1; am.add(tr); arrows.push(am); }
  // sky portal
  var portal = new T3.Group(); portal.position.set(0, 34, -28); portal.visible = false; scene.add(portal);
  var portalRing = new T3.Mesh(new T3.TorusGeometry(9, 0.6, 8, 48), VK.mat(0xFFC93C, { glow: true }));
  var portalRing2 = new T3.Mesh(new T3.TorusGeometry(10.4, 0.25, 6, 48), VK.mat(0xFF6A2A, { glow: true }));
  var portalTex = VK.canvasTex(128, 128, function (g, w, h) {
    var gr = g.createRadialGradient(64, 64, 4, 64, 64, 64);
    gr.addColorStop(0, '#FFF6D0'); gr.addColorStop(0.35, '#FFC93C'); gr.addColorStop(0.7, '#FF6A2A'); gr.addColorStop(1, 'rgba(255,80,20,0)');
    g.fillStyle = gr; g.fillRect(0, 0, w, h);
    g.strokeStyle = 'rgba(255,255,220,0.8)'; g.lineWidth = 3;
    for (var k = 0; k < 6; k++) { g.beginPath(); g.arc(64, 64, 10 + k * 9, k, k + 2.2); g.stroke(); }
  });
  portalTex.magFilter = T3.LinearFilter; portalTex.minFilter = T3.LinearFilter;
  var portalDisc = new T3.Mesh(new T3.CircleGeometry(9, 40), new T3.MeshBasicMaterial({ map: portalTex, transparent: true, blending: T3.AdditiveBlending, depthWrite: false, toneMapped: false, side: T3.DoubleSide }));
  portal.add(portalRing); portal.add(portalRing2); portal.add(portalDisc);
  var raysMat = VK.mat(0xFFD27A, { glow: true, add: true, opacity: 0.12, unique: true });
  var rays = []; for (i = 0; i < 5; i++) { var rm = new T3.Mesh(new T3.CylinderGeometry(1.2, 3.5, 1, 10, 1, true), raysMat); portal.add(rm); rays.push(rm); }

  var fx = VK.Fx(scene, 800);
  fx.floor = function (x, z) { return gs(x, z); };
  var AU = VK.Audio();

  // ------------------------------------------------------------------ HUD
  var linesCv = $('lines'), lctx = linesCv && linesCv.getContext ? linesCv.getContext('2d') : null;
  var ui = { card: $('card'), cap: $('cap'), cmd: $('cmd'), title: $('title'), enter: $('enter'), later: $('later'), snd: $('snd'),
    bar: $('bar'), pp: $('pp'), time: $('time'), scrub: $('scrub'), skip: $('skip'), flash: $('flash'), fade: $('fade') };
  function sty(el, k, v) { if (el && el.style && el.style[k] !== v) el.style[k] = v; }
  function cls(el, c, on) { if (el && el.classList) { if (on) el.classList.add(c); else el.classList.remove(c); } }
  var cardTimer = 0, capTimer = 0, cmdTimer = 0;
  function card(name, sub, color) {
    if (!ui.card) return;
    var n = ui.card.querySelector ? ui.card.querySelector('.name') : null, s = ui.card.querySelector ? ui.card.querySelector('.sub') : null;
    if (n) n.textContent = name; if (s) s.textContent = sub || '';
    sty(ui.card, '--c', color || '#2EF2E2');
    if (ui.card.style && ui.card.style.setProperty) ui.card.style.setProperty('--c', color || '#2EF2E2');
    cls(ui.card, 'on', true); cardTimer = 2.8;
  }
  function cap(text, dur, big) {
    if (!ui.cap) return;
    ui.cap.textContent = text; cls(ui.cap, 'big', !!big); cls(ui.cap, 'on', true); capTimer = dur || 3;
  }
  function cmd(text) { if (!ui.cmd) return; ui.cmd.textContent = ''; cls(ui.cmd, 'on', true); cmdTimer = 4.2; cmdText = text; cmdAge = 0; }
  var cmdText = '', cmdAge = 0;
  function clearHud() { cls(ui.card, 'on', false); cls(ui.cap, 'on', false); cls(ui.cmd, 'on', false); cardTimer = capTimer = cmdTimer = 0; }

  // impact frames / shake / speed lines
  var impactAge = 9, impactLevel = 0, shakeAmp = 0, flashA = 0, slBurst = 0;
  function impact(level) { impactAge = 0; impactLevel = level || 1; shakeAmp = Math.max(shakeAmp, 0.5 * (level || 1)); flashA = Math.max(flashA, 0.6); haptic(level > 1 ? 'boom' : 'hit'); }
  function shake(a) { shakeAmp = Math.max(shakeAmp, a); }
  function flash(a) { flashA = Math.max(flashA, a); }

  // ------------------------------------------------------------------ helpers
  var V = function (x, y, z) { return new T3.Vector3(x, y, z); };
  var tv1 = new T3.Vector3(), tv2 = new T3.Vector3(), tv3 = new T3.Vector3();
  function C(px, py, pz, lx, ly, lz, fov, roll) {
    camera.position.set(px, py, pz); look.set(lx, ly, lz);
    camera.fov = fov || 55; camRoll = roll || 0;
  }
  var camRoll = 0, SL = 0, fadeV = 0, lbOn = true;
  function CL(a, b, k, ease) {
    var e = (ease || E.io)(k);
    C(L(a[0], b[0], e), L(a[1], b[1], e), L(a[2], b[2], e), L(a[3], b[3], e), L(a[4], b[4], e), L(a[5], b[5], e), L(a[6] || 55, b[6] || 55, e), L(a[7] || 0, b[7] || 0, e));
  }
  function orbit(cx, cy, cz, r, h, ang, fov, ly) { C(cx + Math.sin(ang) * r, cy + h, cz + Math.cos(ang) * r, cx, ly == null ? cy : ly, cz, fov); }
  function put(a, x, z, ry, dy) {
    a.root.visible = true;
    a.root.position.set(x, gs(x, z) + (dy || 0), z);
    a.root.rotation.set(0, ry || 0, 0);
    return a;
  }
  function face(a, tx, tz) { a.root.rotation.y = Math.atan2(tx - a.root.position.x, tz - a.root.position.z); }
  function headOf(a, out) { return (out || tv1).set(0, a.h * 0.86, 0).applyMatrix4(a.root.matrixWorld); }
  function wp(obj, out) { obj.updateWorldMatrix(true, false); return (out || tv1).setFromMatrixPosition(obj.matrixWorld); }
  function hideAll() {
    for (var i = 0; i < ACTORS.length; i++) {
      var a = ACTORS[i];
      a.root.visible = false; a.shell.visible = false;
      a.root.rotation.set(0, 0, 0);
      P.reset(a);
      a.root.scale.set(1, 1, 1);
      if (a.lA) { a.lA.rotation.set(0, 0, 0); a.rA.rotation.set(0, 0, 0); a.rA.position.z = 0; }
    }
    for (i = 0; i < fxRoot.children.length; i++) fxRoot.children[i].visible = false;
    portal.visible = false;
    A.creeper.chargeAura.visible = false;
    A.creeper.shades.position.y = 0.31 * A.creeper.s;
    A.creeper.skinMat.emissive && A.creeper.skinMat.emissive.setRGB(0, 0, 0);
    A.e303.blades.forEach(function (b) { b.visible = true; b.scale.set(1, 1, 1); });
    A.player.bladeGlow.scale.set(1, 1, 1);
    A.player.bladeMat.emissiveIntensity = 1.2;
    A.hero.aura.visible = true;
    A.allay.halo.visible = true;
    flashLight.intensity = 0;
    SL = 0; camRoll = 0; fadeV = 0; lbOn = true;
  }
  function boltAt(idx, from, to, seed, thick) {
    var b = bolts[idx];
    VK.bolt(b.s, from, to, seed, 3.2, thick || 0.12);
    VK.bolt(b.h, from, to, seed, 3.2, (thick || 0.12) * 4);
  }
  function beam(core, glow, from, to, w) {
    VK.span(core, from, to, w * 0.45); core.visible = true;
    if (glow) { VK.span(glow, from, to, w); glow.visible = true; }
  }
  /** Generic flowing life for a hero standing in place. */
  function life(a, t) {
    if (a.kind === 'allay') { a.body.position.y = Math.sin(t * 3) * 0.12; a.wl.rotation.y = Math.sin(t * 22) * 0.6; a.wr.rotation.y = -Math.sin(t * 22) * 0.6; return; }
    if (a.kind === 'dragon') { P.flap(a, t * 0.8, 0.12); P.serpent(a, t, 0); return; }
    if (a.kind === 'guardian') { a.ring.rotation.z = t * 1.5; a.ring2.rotation.y = t * 2.2; a.body.position.y = Math.sin(t * 1.4) * 0.3; a.cube.rotation.y = Math.sin(t * 0.7) * 0.4; return; }
    if (a.kind === 'warden') { var p = 0.6 + 0.4 * Math.sin(t * 5); a.glowMat.color.setRGB(0.25 * p, 0.95 * p, 0.94 * p); a.tL.rotation.z = Math.sin(t * 9) * 0.12; a.tR.rotation.z = -Math.sin(t * 9 + 1) * 0.12; }
    if (a.kind === 'herobrine') VK.crackle(a, t, 0.5);
    P.idle(a, t);
  }
  var LINE = { player: [0, 8], warden: [-3.5, 9], creeper: [-6.2, 9.8], skel: [3.4, 9.4], golem: [6.6, 9.9], allay: [5.0, 9.1], dragon: [0, 17] };
  function lineup(t, opts) {
    opts = opts || {};
    Object.keys(LINE).forEach(function (k, idx) {
      var a = A[k], p = LINE[k];
      put(a, p[0] + (opts.dx || 0), p[1] + (opts.dz || 0), PI, k === 'allay' ? 2.3 : k === 'dragon' ? 1.2 : 0);
      life(a, t + idx * 0.7);
      if (opts.gold) a.shell.visible = true;
    });
  }
  var VP = { hero: [-1.6, -6], e303: [2.4, -6.8] };
  function villains(t) {
    put(A.hero, VP.hero[0], VP.hero[1], 0); life(A.hero, t);
    put(A.e303, VP.e303[0], VP.e303[1], 0); life(A.e303, t + 1);
    P.guard(A.e303);
  }

  // ------------------------------------------------------------------ environment keyframes
  function kf(t, keys) {
    if (t <= keys[0][0]) return keys[0][1];
    for (var i = 1; i < keys.length; i++) if (t < keys[i][0]) { var a = keys[i - 1], b = keys[i]; return L(a[1], b[1], smooth((t - a[0]) / (b[0] - a[0]))); }
    return keys[keys.length - 1][1];
  }
  var K_STORM = [[0, 0], [60, 0], [74, 1], [225, 1], [245, 0.45], [270, 0.3], [276, 0.6], [286, 0.4], [292, 0]];
  var K_ECL = [[0, 0], [114, 0], [124, 0.25], [160, 0.4], [205, 0.55], [220, 1], [287, 1], [293, 0]];
  var K_GOLD = [[0, 0], [226, 0], [240, 1], [270, 1], [282, 0.7], [292, 0.35], [300, 0.3]];
  var K_SAND = [[0, 0.35], [5, 0.7], [54, 0.4], [60, 0.8], [124, 1], [225, 0.6], [270, 0.4], [288, 0.2], [300, 0.25]];
  var cA = new T3.Color(), cB = new T3.Color(), cC = new T3.Color();
  var PAL = {
    day: [0x4A6FB5, 0xF6B26B, 0xF7C77E, 0xFFD7A0, 0xFF8A3A],
    storm: [0x1C1A2A, 0x4C3E52, 0x6B5450, 0xAFC0E0, 0x7FA9FF],
    ecl: [0x060310, 0x4A0C1E, 0x1E0A12, 0xFF7A5A, 0xFF2A4A],
    gold: [0x5A3A8A, 0xFFC24A, 0xFFD48A, 0xFFE2A0, 0xFFD24A]
  };
  function mix4(idx, st, ec, go, out) {
    out.set(PAL.day[idx]);
    cA.set(PAL.storm[idx]); out.lerp(cA, st);
    cA.set(PAL.ecl[idx]); out.lerp(cA, ec);
    cA.set(PAL.gold[idx]); out.lerp(cA, go * 0.75);
    return out;
  }
  var env = { storm: 0, ecl: 0, gold: 0, sand: 0 };
  function envAt(T, wall) {
    env.storm = kf(T, K_STORM); env.ecl = kf(T, K_ECL); env.gold = kf(T, K_GOLD); env.sand = kf(T, K_SAND);
    var st = env.storm * (1 - env.ecl * 0.6), ec = env.ecl, go = env.gold;
    mix4(0, st, ec, go, skyU.uTop.value); mix4(1, st, ec, go, skyU.uMid.value); mix4(2, st, ec, go, skyU.uBot.value);
    mix4(3, st, ec, go, sun.color); mix4(4, st, ec, go, VK.rim.value);
    VK.rim.value.multiplyScalar(0.55 + go * 0.25);
    skyU.uEcl.value = ec; skyU.uGold.value = go * (portal.visible ? 1 : 0.4);
    // moon slides over the sun as the eclipse grows
    tv2.set(0.12, 0.05, 0).multiplyScalar(Math.max(0, 1 - ec) * 0.6);
    skyU.uMoon.value.copy(sunDir).add(tv2).normalize();
    sun.intensity = L(L(2.3, 0.9, env.storm), 0.45, ec) + go * 1.1;
    hemi.intensity = L(0.95, 0.5, Math.max(env.storm * 0.7, ec)) + go * 0.35;
    hemi.color.copy(skyU.uTop.value).lerp(cB.set(0xffffff), 0.5);
    scene.fog.color.copy(skyU.uMid.value).lerp(skyU.uBot.value, 0.5);
    renderer && renderer.setClearColor(scene.fog.color);
    var cy = L(70, 30, smooth((T - 60) / 14)) + (T > 240 ? (T - 240) * 1.4 : 0);
    clouds.visible = T > 58 && cy < 120;
    clouds.position.y = cy;
    clouds.rotation.y = wall * 0.004;
    cloudMat.color.set(0x2C2838).lerp(cC.set(0x6A2030), ec * 0.5).lerp(cC.set(0xC79A50), go * 0.5);
    sandMat.opacity = 0.15 + env.sand * 0.6;
    sandMat.color.set(0xF3D6A0).lerp(cC.set(0x8A6A70), ec * 0.6).lerp(cC.set(0xFFE29A), go * 0.4);
  }
  function updateSand(t) {
    var cx = camera.position.x, cy = camera.position.y, cz = camera.position.z, R = 26;
    var wind = 6 + env.storm * 10;
    for (var i = 0; i < SAND_N; i++) {
      var sx = sandSeed[i * 3], sy = sandSeed[i * 3 + 1], sz = sandSeed[i * 3 + 2];
      var x = ((sx * 2 * R + t * wind * (0.6 + sz)) % (2 * R)) - R;
      var z = ((sz * 2 * R - t * wind * 0.3) % (2 * R)) - R;
      if (z < -R) z += 2 * R;
      var y = sy * 10 - 3 + Math.sin(t * 2 + i) * 0.3;
      sandPos[i * 3] = cx + x; sandPos[i * 3 + 1] = Math.max(gs(cx + x, cz + z) + 0.05, cy + y); sandPos[i * 3 + 2] = cz + z;
    }
    sandGeo.attributes.position.needsUpdate = true;
  }

  // ------------------------------------------------------------------ shots + events
  var SHOTS = [], EVENTS = [];
  function S(t0, t1, name, fn) { SHOTS.push({ t0: t0, t1: t1, name: name, fn: fn }); }
  function ev(t, fn) { EVENTS.push({ t: t, fn: fn }); }
  function burstAt(x, y, z, colors, n, sp, life, size, opts) { fx.burst(tv3.set(x, y, z), colors, n, sp, life, size, opts); }
  var SANDC = [0xE9C98B, 0xD6AF6B, 0xF6E2B4, 0xC89A5A];
  var BUMP = function (at) { AU.taiko(at, 1); };

  // ===== ACT I — 0:00–1:00 desert flyover, heroes assemble
  S(0, 5, 'cold open', function (lt, k, t) {
    fadeV = 1 - smooth((lt - 2.6) / 2.4);
    CL([30, 3.5, 34, 10, 4, 10, 50], [26, 4.2, 30, 0, 6, 0, 50], k);
  });
  ev(0.2, function (at) { cap('ABSOLUTE MAGIN PRESENTS', 3.6, true); AU.wind(at, 6, 1.2); AU.pad(at + 0.3, [73.4, 110, 146.8], 5, 0.8, 500); });
  S(5, 17, 'flyover', function (lt, k, t) {
    var e = E.io(k);
    C(L(46, -2, e), L(20, 11, e) + Math.sin(lt * 0.6) * 0.6, L(52, 8, e), L(-10, 6, e), L(4, 9, e), L(-6, -30, e), 58, Math.sin(lt * 0.4) * 0.05);
  });
  ev(5.4, function () { cap('A world of sand… and sunset.', 3.2); });
  ev(10.5, function (at) { AU.whoosh(at, 0.9, true); });
  S(17, 25, 'pyramid orbit', function (lt, k, t) {
    orbit(-26, 12, -30, 24, 6 - k * 2, 0.35 + k * 1.1, 52, 10);
    var d = A.dragon, e = cl(lt / 7.5), a0 = 0.35, a1 = 1.45;
    var x0 = -26 + Math.sin(a0 + 0.25) * 19, z0 = -30 + Math.cos(a0 + 0.25) * 19, x1 = -26 - Math.sin(a1) * 24, z1 = -30 - Math.cos(a1) * 24;
    put(d, L(x0, x1, e), L(z0, z1, e), 0, 0);
    d.root.position.y = 19 - e * 4 + Math.sin(lt * 1.3) * 1.2;
    face(d, x1, z1);
    d.root.rotation.z = -0.25;
    P.flap(d, lt * 5, 0.75); P.serpent(d, lt, 0);
  });
  ev(19.3, function (at) { AU.roar(at, 1); shake(0.15); });
  ev(20.6, function (at) { AU.whoosh(at, 1); });
  S(25, 29, 'player crest', function (lt, k, t) {
    var x = L(10, 12.6, k), z = 21;
    put(A.player, x, z, -PI / 2 - 0.4);
    P.walk(A.player, lt, 0.6, 6);
    var y = gs(x, z);
    C(x + 3.5, y + 0.6, z + 5.5, x - 1, y + 2.2, z - 3, 46);
  });
  ev(25.2, function (at) { AU.wind(at, 3, 0.8); });
  S(29, 33, 'player sword', function (lt, k, t) {
    var x = 12.6, z = 21, y = gs(x, z);
    put(A.player, x, z, 0.6);
    var raise = E.out(cl((lt - 0.4) / 1.2));
    A.player.rA.rotation.x = L(0, -2.6, raise); A.player.rA.rotation.z = L(0, 0.2, raise);
    A.player.head.rotation.x = -0.15 * raise;
    A.player.bladeMat.emissiveIntensity = 1.2 + raise * 2.5 + Math.sin(t * 9) * 0.3;
    A.player.bladeGlow.scale.set(1 + raise * 0.7, 1 + raise * 0.2, 1 + raise * 0.7);
    CL([x + 1.6, y + 1.5, z + 2.4, x, y + 1.7, z, 42], [x + 1.0, y + 1.85, z + 1.6, x, y + 2.1, z, 36], k);
  });
  ev(29.5, function (at) { card('THE PLAYER', 'DIAMOND-FORGED • ENCHANTED BLADE', '#2EF2E2'); AU.slash(at); AU.bell(at + 0.05, 880, 1.2); });
  ev(30.6, function (at) { burstAt(12.6, gs(12.6, 21) + 3.3, 21, [0xB57BFF, 0xFFFFFF, 0x2EF2E2], 26, 3, 1, 0.08, { g: -0.2 }); });
  S(33, 39, 'warden rises', function (lt, k, t) {
    var x = -4, z = 3, y0 = gs(x, z);
    var up = E.out(cl((lt - 0.4) / 2.6));
    put(A.warden, x, z, 0.3, -3.2 + up * 3.2);
    life(A.warden, t);
    A.warden.head.rotation.x = -0.3 * (1 - up);
    A.warden.jaw.rotation.x = lt > 3.4 && lt < 4.4 ? 0.5 : 0;
    var p = 0.5 + 0.5 * Math.sin(t * 3); A.warden.glowMat.color.setRGB(0.25 * p + 0.1, p, p);
    CL([x + 1.5, y0 + 0.8, z + 6.5, x, y0 + 2, z, 48], [x + 2.4, y0 + 0.4, z + 4.8, x, y0 + 2.6, z, 44], k);
  });
  [33.3, 34.4, 35.5].forEach(function (tt) { ev(tt, function (at) { AU.heart(at, 1.1); burstAt(-4, gs(-4, 3) + 0.2, 3, SANDC, 30, 4.5, 1.4, 0.18, { up: 4 }); shake(0.18); }); });
  ev(35.2, function (at) { card('THE WARDEN', 'DEEP DARK • SONIC BOOM', '#3FF2F0'); });
  ev(36.4, function (at) { AU.roar(at, 0.6); });
  S(39, 44, 'skeleton tower', function (lt, k, t) {
    var x = 21, z = -21, y = 11.6;
    A.skel.root.visible = true;
    A.skel.root.position.set(x, y, z); A.skel.root.rotation.set(0, 0.5, 0);
    var draw = cl((lt - 0.8) / 1.6);
    P.aim(A.skel, lt < 3.5 ? draw : 0);
    A.skel.eyeMat.color.setRGB(0.6 + 0.4 * Math.sin(t * 6), 1, 1);
    A.skel.head.rotation.x = -0.2;
    if (lt > 3.5) {
      var a = arrows[0], f = cl((lt - 3.5) / 1.2);
      a.visible = true; a.position.set(x + 0.5 + f * 10, y + 1.5 + f * 18, z + 0.8 + f * 16); a.lookAt(x + 20, y + 40, z + 40);
    }
    CL([x + 4, y - 5, z + 8, x, y + 1, z, 50], [x + 2.5, y - 1, z + 4.4, x, y + 1.4, z, 44], k);
  });
  ev(40.0, function () { card('THE SKELETON', 'NEVER MISSES • (MOSTLY)', '#EDE2C8'); });
  ev(42.5, function (at) { AU.twang(at, 1.2); });
  S(44, 49, 'creeper cool', function (lt, k, t) {
    var x = L(-12, -8, E.out(cl(lt / 2.2))), z = 12, y = gs(x, z);
    put(A.creeper, x, z, 0.4 + (lt < 2.2 ? -PI / 2 + 0.4 : 0));
    if (lt < 2.2) { A.creeper.body.rotation.z = Math.sin(lt * 10) * 0.08; A.creeper.legs.forEach(function (l, i) { l.rotation.x = Math.sin(lt * 14 + i * 1.6) * 0.5; }); }
    else P.idle(A.creeper, t);
    var gl = lt > 2.6 && lt < 3.4 ? Math.sin((lt - 2.6) / 0.8 * PI) * 3 : 0.2;
    A.creeper.glint.scale.set(1 + gl, 1 + gl, 1);
    CL([x + 1.5, y + 1.2, z + 4, x, y + 1.1, z, 44], [-8 + 0.9, y + 1.5, z + 2.2, -8, y + 1.5, z, 36], k);
  });
  ev(45.0, function () { card('SUNGLASSES CREEPER', 'TOO COOL TO EXPLODE… YET', '#7DFF3A'); });
  ev(46.6, function (at) { AU.ding(at, 1.2); });
  S(49, 54, 'golem + allay', function (lt, k, t) {
    var x = 7, z = L(14, 11, k), y = gs(x, z);
    put(A.golem, x, z, PI + 0.3);
    P.walk(A.golem, lt, 0.35, 4);
    A.golem.lA.rotation.x = lt > 3 ? -1.2 : A.golem.lA.rotation.x;
    var an = lt * 2.2;
    put(A.allay, x + Math.cos(an) * 1.8, z + Math.sin(an) * 1.8, -an, 2.4 + Math.sin(lt * 3) * 0.3);
    life(A.allay, t);
    C(x - 2.2, y + 1.2, z - 5.5, x, y + 2, z, 48);
  });
  [49.4, 50.9, 52.4].forEach(function (tt) { ev(tt, function (at) { AU.taiko(at, 0.7); shake(0.12); burstAt(7, gs(7, 12) + 0.1, 12.5, SANDC, 10, 2.5, 0.8, 0.12, { up: 2 }); }); });
  ev(49.6, function () { card('IRON GOLEM & ALLAY', 'THE WALL • THE SPARK', '#FFC93C'); });
  ev(52.2, function (at) { AU.bell(at, 1320, 0.8); burstAt(5.6, gs(6, 12) + 2.6, 11.6, [0xFF6B9A, 0x9FE8FF], 14, 1.5, 1.2, 0.07, { g: -0.1 }); });
  S(54, 60, 'heroes assemble', function (lt, k, t) {
    lineup(t);
    var d = A.dragon, land = E.out(cl((lt - 0.2) / 2.4));
    put(d, 0, 17, PI, 1.2 + (1 - land) * 12);
    P.flap(d, lt * 5, 0.8 * (1 - land) + 0.12); P.serpent(d, t, lt > 2.4 && lt < 4 ? 1 : 0);
    CL([0, 2.6, -1.5, 0, 3, 10, 50], [0, 3.6, -10, 0, 4.5, 10, 62], k, E.out);
  });
  ev(56.4, function (at) { AU.roar(at, 1.3); AU.boom(at, 0.5); shake(0.35); burstAt(0, gs(0, 17) + 0.2, 17, SANDC, 60, 7, 1.6, 0.22, { up: 3, flat: true }); });
  ev(57.0, function () { cap('THE HEROES ASSEMBLE', 2.8, true); });

  // ===== ACT II — 1:00–2:15 villains descend, face-offs
  var STRIKES1 = [[3, -18, -40], [6.5, 22, -36], [9, -30, -10], [11, 8, -44]];
  S(60, 72, 'storm rolls', function (lt, k, t) {
    lineup(t);
    Object.keys(LINE).forEach(function (kk) { var a = A[kk]; if (a.head) a.head.rotation.x = -0.35 * smooth(lt / 3); });
    CL([4, 2.2, 15, -2, 8, -20, 58], [2, 3, 13.5, -4, 12, -20, 64], k);
    STRIKES1.forEach(function (s, idx) {
      var dt = lt - s[0];
      if (dt >= 0 && dt < 0.3) {
        boltAt(idx % 5, V(s[1] + 3, 34, s[2]), V(s[1], gs(s[1], s[2]), s[2]), Math.floor(dt * 20) + idx * 9, 0.22);
        flashLight.position.set(s[1], 12, s[2]); flashLight.intensity = 60 * (1 - dt / 0.3);
        skyU.uFlash.value = 0.35 * (1 - dt / 0.3);
        cloudMat.emissive.setRGB(0.4, 0.45, 0.6).multiplyScalar(1 - dt / 0.3);
      }
    });
  });
  STRIKES1.forEach(function (s) { ev(60 + s[0], function (at) { AU.thunder(at, 1); flash(0.25); shake(0.2); }); });
  ev(64, function () { cap('MAGIN-X: “Something just logged in… and it isn\u2019t us.”', 3.4); });
  S(72, 84, 'herobrine descends', function (lt, k, t) {
    lineup(t);
    var d = E.out(cl(lt / 10));
    put(A.hero, VP.hero[0], VP.hero[1], 0, 22 * (1 - d));
    life(A.hero, t); VK.crackle(A.hero, t, 1);
    A.hero.lA.rotation.z = -0.5 * (1 - d) - 0.1; A.hero.rA.rotation.z = 0.5 * (1 - d) + 0.1;
    var y = A.hero.root.position.y;
    if (lt < 5) C(2, 1.8, 6, VP.hero[0], y + 1.5, VP.hero[1], 60);
    else CL([4, y + 1.2, 0, VP.hero[0], y + 1.4, VP.hero[1], 48], [2.2, y + 1.7, -2.2, VP.hero[0], y + 1.8, VP.hero[1], 40], (lt - 5) / 7);
    if (lt < 0.3) { boltAt(0, V(-1, 40, -6), V(VP.hero[0], gs(VP.hero[0], VP.hero[1]), VP.hero[1]), 3 + Math.floor(lt * 20), 0.3); skyU.uFlash.value = 0.4 * (1 - lt / 0.3); }
  });
  ev(72.1, function (at) { AU.thunder(at, 1.3); flash(0.5); shake(0.3); });
  ev(79.0, function () { card('HEROBRINE', 'GHOST OF THE OVERWORLD', '#E8FBFF'); });
  ev(81.6, function (at) { AU.boom(at, 0.9); impact(1); burstAt(VP.hero[0], 1.1, VP.hero[1], SANDC.concat([0xCFF6FF]), 70, 8, 1.6, 0.2, { up: 2, flat: true }); });
  ev(82.4, function () { cap('HEROBRINE: “You built this world. I\u2019ll unbuild it.”', 3.4); });
  S(84, 94, 'entity 303', function (lt, k, t) {
    lineup(t);
    put(A.hero, VP.hero[0], VP.hero[1], 0); life(A.hero, t);
    var vis = lt > 0.7 && (lt > 3.2 || H(Math.floor(lt * 18)) > 0.45);
    if (vis) {
      put(A.e303, VP.e303[0] + (lt < 3.2 ? (H(Math.floor(lt * 18) + 3) - 0.5) * 0.8 : 0), VP.e303[1], -0.2);
      P.guard(A.e303);
      var ig = E.back(cl((lt - 4.5) / 0.6));
      A.e303.blades.forEach(function (b) { b.scale.set(1, Math.max(0.001, ig), 1); });
      A.e303.head.rotation.y = Math.sin(t * 0.8) * 0.2;
    }
    var x = VP.e303[0], z = VP.e303[1], y = gs(x, z);
    var fc = E.io(cl((lt - 2) / 2.5));
    orbit(L(-0.2, x, fc), y, L(-6.2, z, fc), L(7.5, 3.4, E.io(k)), 1.7, -0.6 + k * 0.9, 44, y + 1.6);
  });
  ev(84.8, function (at) { AU.glitch(at, 0.7); });
  ev(86.0, function (at) { AU.glitch(at, 1.2); burstAt(VP.e303[0], 2, VP.e303[1], [0xFF1A2E, 0x220000, 0xFFFFFF], 50, 4, 1, 0.12, { g: 0.2 }); flash(0.15); });
  ev(87.2, function (at) { AU.glitch(at, 1); });
  ev(88.5, function (at) { AU.zap(at, 1.2); AU.zap(at + 0.12, 1); shake(0.12); });
  ev(89.0, function () { card('ENTITY 303', 'THE CORRUPTED HACKER', '#FF1A2E'); });
  ev(91.8, function () { cap('ENTITY 303: “Your mods can\u2019t save you.”', 3); });
  S(94, 104, 'face-off', function (lt, k, t) {
    lineup(t); villains(t); VK.crackle(A.hero, t, 0.8);
    var cut = Math.floor(lt / 2.5), cl2 = (lt % 2.5) / 2.5;
    A.player.root.rotation.y = PI; A.player.rA.rotation.x = -0.4;
    if (cut % 2 === 0) {
      var p = A.player.root.position, hy = p.y + 1.7;
      C(p.x - 0.3, hy, p.z - L(2.2, 1.4, cl2), p.x, hy, p.z, L(38, 30, cl2));
    } else {
      var q = A.hero.root.position, qy = q.y + 1.78;
      C(q.x + 0.25, qy, q.z + L(2.2, 1.3, cl2), q.x, qy, q.z, L(38, 28, cl2));
      if (cut === 3) A.hero.eyeHalo.scale.set(1 + cl2 * 2.5, 1 + cl2, 1);
    }
  });
  [94, 96.5, 99, 101.5].forEach(function (tt, i) { ev(tt, function (at) { AU.taiko(at, 1.2); AU.heart(at + 0.6, 0.8); if (i === 3) { AU.zap(at + 1.1, 0.8); flash(0.3); } }); });
  S(104, 114, 'close-ups', function (lt, k, t) {
    lineup(t); villains(t);
    var p;
    if (lt < 3) {
      p = A.warden.root.position; A.warden.tL.rotation.z = Math.sin(t * 16) * 0.3; A.warden.tR.rotation.z = -Math.sin(t * 16) * 0.3;
      A.warden.jaw.rotation.x = 0.3 + Math.sin(t * 7) * 0.1;
      C(p.x + 0.4, p.y + 2.9, p.z - 2.4, p.x, p.y + 2.6, p.z, 40);
    } else if (lt < 6) {
      p = A.e303.root.position;
      A.e303.blades.forEach(function (b, i) { b.rotation.z = t * (i ? 9 : -9); });
      C(p.x - 0.6, p.y + 1.7, p.z + 2.6, p.x, p.y + 1.5, p.z, 42);
    } else if (lt < 8) {
      p = A.creeper.root.position;
      A.creeper.shades.position.y = (0.31 - 0.12 * E.io((lt - 6) / 0.9)) * A.creeper.s;
      C(p.x, p.y + 1.45, p.z - 1.6, p.x, p.y + 1.45, p.z, 34);
    } else {
      p = A.hero.root.position;
      A.hero.lA.rotation.x = -2.8 * E.out((lt - 8) / 0.6);
      VK.crackle(A.hero, t, 1);
      C(p.x + 3, p.y + 1.2, p.z + 6, p.x, p.y + 2.5, p.z + 3, 52);
      if (lt > 9.2 && lt < 9.6) { boltAt(1, V(0, 40, 1), V(0.5, 1, 1.5), Math.floor(lt * 20), 0.35); skyU.uFlash.value = 0.5; flashLight.position.set(0, 6, 1); flashLight.intensity = 80; }
    }
  });
  ev(104.2, function (at) { AU.roar(at, 0.5); });
  ev(107.2, function (at) { AU.zap(at, 0.8); AU.slash(at + 0.3); });
  ev(110.2, function (at) { AU.ding(at, 1); AU.whoosh(at, 0.5); });
  ev(113.2, function (at) { AU.thunder(at, 1.4); AU.boom(at, 1); impact(2); burstAt(0.5, 1.1, 1.5, SANDC, 80, 9, 1.4, 0.2, { up: 3 }); });
  S(114, 124, 'standoff', function (lt, k, t) {
    lineup(t); villains(t);
    CL([32, 2.6, 1.5, 0, 2.2, 1.5, 46], [27, 3.8, 3.5, 0, 2.5, 1.5, 50], k);
    SL = 0.15;
  });
  ev(114.5, function (at) { AU.wind(at, 8, 1.6); });
  ev(116.5, function () { cap('MAGIN-X: “Squad… it\u2019s go time.”', 3); });
  ev(120.5, function () { cap('HEROBRINE: “Then come.”', 2.6); });
  S(124, 135, 'charge', function (lt, k, t) {
    var run = E.in(cl(lt / 10.6));
    Object.keys(LINE).forEach(function (kk, idx) {
      if (kk === 'dragon' || kk === 'allay') return;
      var p = LINE[kk], z = L(p[1], 1.2 + (p[1] - 8) * 0.3, run);
      put(A[kk], p[0] * L(1, 0.7, run), z, PI);
      if (lt > 0.6) P.run(A[kk], t + idx); else life(A[kk], t);
    });
    put(A.allay, 5 * L(1, 0.7, run), L(9.1, 3, run), PI, 2.4); life(A.allay, t);
    put(A.dragon, 0, L(17, 6, run), PI, 1.2 + run * 6); P.flap(A.dragon, t * 5, 0.8); P.serpent(A.dragon, t, 0);
    put(A.hero, L(VP.hero[0], -0.2, run), L(VP.hero[1], -0.6, run), 0); if (lt > 1) P.run(A.hero, t); VK.crackle(A.hero, t, 1);
    put(A.e303, L(VP.e303[0], 2.6, run), L(VP.e303[1], -1.4, run), 0); if (lt > 1) P.run(A.e303, t + 2); P.guard(A.e303);
    if (lt > 10.2) P.swing(A.player, cl((lt - 10.2) / 0.4));
    var p0 = A.player.root.position;
    C(p0.x + 2.4, p0.y + 0.6, p0.z + 1.4, p0.x - 0.4, p0.y + 1.4, p0.z - 4, L(60, 72, run));
    SL = run * 0.9;
  });
  ev(124.3, function (at) { AU.rise(at, 10.5, 1.2); });
  ev(126, function () { cap('⚔  CHARGE  ⚔', 2, true); });

  // ===== ACT III — 2:15–3:45 full battle
  var CLASH = [];
  for (var c = 0; c < 8; c++) CLASH.push(135 + c * 1.25);
  S(135, 145, 'sword clashes', function (lt, k, t) {
    var ang = lt * 0.25, cx = 0, cz = -0.2;
    var px = cx + Math.sin(ang) * 1.05, pz = cz + Math.cos(ang) * 1.05;
    put(A.player, px, pz, 0); face(A.player, cx - Math.sin(ang), cz - Math.cos(ang));
    put(A.hero, cx - Math.sin(ang) * 1.05, cz - Math.cos(ang) * 1.05, 0); face(A.hero, px, pz);
    VK.crackle(A.hero, t, 1);
    var ph = (lt % 1.25) / 1.25, idx = Math.floor(lt / 1.25);
    if (idx % 2 === 0) { P.swing(A.player, ph); P.guard(A.hero); A.hero.rA.rotation.x = -1.8 + ph * 0.4; }
    else { P.swing(A.hero, ph); P.guard(A.player); A.player.rA.rotation.x = -1.8 + ph * 0.4; }
    if (ph > 0.3 && ph < 0.5) { slash.visible = true; slash.position.set(cx, gs(cx, cz) + 1.6, cz); slash.rotation.set(0.4, ang + (idx % 2 ? PI : 0), ph * 3); slashMat.opacity = 0.9 * (1 - (ph - 0.3) / 0.2); }
    var cut = Math.floor(lt / 2.5) % 3, y = gs(cx, cz);
    if (cut === 0) C(cx + 4.5 * Math.cos(ang), y + 1.6, cz - 4.5 * Math.sin(ang), cx, y + 1.5, cz, 46);
    else if (cut === 1) C(px * 2.6, y + 0.4, pz * 2.6, cx, y + 1.9, cz, 54, 0.12);
    else C(cx + 1.6, y + 3.6, cz + 1.6, cx, y + 1.2, cz, 60, -0.1);
    SL = 0.55 + (ph > 0.3 && ph < 0.45 ? 0.4 : 0);
    // backdrop melee
    put(A.e303, 6, -5, -0.6); P.guard(A.e303); A.e303.blades.forEach(function (b, i) { b.rotation.z = t * 8 * (i ? 1 : -1); });
    put(A.warden, 4.5, -2.5, 2.4); life(A.warden, t);
  });
  CLASH.forEach(function (tt, i) {
    ev(tt + 0.48, function (at) {
      AU.clang(at, 1.1); burstAt(0, gs(0, -0.2) + 1.6, -0.2, [0xFFFFFF, 0xFFE14A, 0xB57BFF, 0xCFF6FF], 22, 6, 0.5, 0.07);
      if (i % 3 === 2) impact(1); else shake(0.25);
    });
  });
  var VOLLEYS = [0.8, 3.3, 5.8, 8.3];
  var SKP = [8.5, 5.5], TGT = [3.6, -6.2];
  S(145, 155, 'arrow volley', function (lt, k, t) {
    put(A.skel, SKP[0], SKP[1], 0); face(A.skel, TGT[0], TGT[1]);
    var inV = VOLLEYS.some(function (v) { return lt > v - 0.6 && lt < v + 0.5; });
    P.aim(A.skel, inV ? 1 : 0.2);
    A.skel.root.position.x += Math.sin(lt * 1.3) * 0.8;
    put(A.e303, TGT[0], TGT[1], 0); face(A.e303, SKP[0], SKP[1]); P.guard(A.e303);
    A.e303.blades.forEach(function (b, i) { b.rotation.z = t * 14 * (i ? 1 : -1); });
    var from = tv1.set(A.skel.root.position.x, A.skel.root.position.y + 1.4, A.skel.root.position.z);
    var n = 0;
    VOLLEYS.forEach(function (v, vi) {
      for (var a = 0; a < 5; a++) {
        var st = v + a * 0.09, f = (lt - st) / 0.55;
        var ar = arrows[n % arrows.length]; n++;
        if (f < 0) continue;
        var last = vi === VOLLEYS.length - 1;
        var tx = TGT[0] + (a - 2) * (last ? 0.9 : 0.25), tz = TGT[1] + (last ? (H(a) - 0.5) * 1.6 : 0), ty = last ? gs(tx, tz) + 0.25 : A.e303.root.position.y + 1.2 + (a - 2) * 0.12;
        if (f > 1) {
          if (!last || f > 1 + 3 / 0.55) continue;
          ar.visible = true; ar.position.set(tx, ty, tz); ar.rotation.set(0.9 + Math.sin(lt * 30 + a) * 0.08 * Math.exp(-(f - 1) * 2), Math.atan2(tx - from.x, tz - from.z), 0);
          continue;
        }
        ar.visible = true;
        ar.material = vi === 2 ? arrowGold : arrowMat;
        tv2.set(L(from.x, tx, f), L(from.y, ty, f) + Math.sin(f * PI) * 1.4, L(from.z, tz, f));
        tv3.set(L(from.x, tx, f + 0.05), L(from.y, ty, f + 0.05) + Math.sin(Math.min(1, f + 0.05) * PI) * 1.4, L(from.z, tz, f + 0.05));
        ar.position.copy(tv2); ar.lookAt(tv3);
      }
    });
    var y = gs(TGT[0], TGT[1]);
    if (lt < 4) C(SKP[0] + 1.2, A.skel.root.position.y + 2.1, SKP[1] + 2.2, TGT[0], y + 1.4, TGT[1], 50);
    else if (lt < 7) C(TGT[0] - 3.2, y + 1.3, TGT[1] - 1.4, TGT[0] + 0.6, y + 1.5, TGT[1] + 0.8, 50);
    else orbit(TGT[0], y, TGT[1], 4.2, 1.5, 0.3 + (lt - 7) * 0.35, 46, y + 1.2);
    SL = lt > 7 ? 0.25 : 0;
  });
  VOLLEYS.forEach(function (v, vi) {
    for (var a = 0; a < 5; a++) (function (a) {
      ev(145 + v + a * 0.09, function (at) { AU.twang(at, 0.7); });
      ev(145 + v + a * 0.09 + 0.55, function (at) {
        if (vi === VOLLEYS.length - 1) { AU.thunk(at, 0.9); burstAt(TGT[0] + (a - 2) * 0.9, gs(TGT[0], TGT[1]) + 0.2, TGT[1], SANDC, 6, 2, 0.6, 0.08, { up: 2 }); }
        else { AU.clang(at, 0.35); burstAt(TGT[0], gs(TGT[0], TGT[1]) + 1.3, TGT[1], [0xFFE14A, 0xFF1A2E, 0xFFFFFF], 8, 4, 0.4, 0.06); }
      });
    })(a);
  });
  ev(150.6, function () { cap('SKELETON: “Golden arrows. Because I\u2019m worth it.”', 2.8); });
  var WP = [-3, 4], WT = [2.4, -5.4];
  S(155, 165, 'sonic boom', function (lt, k, t) {
    put(A.warden, WP[0], WP[1], 0); face(A.warden, WT[0], WT[1]);
    var charge = cl(lt / 3.5), fire = lt >= 3.6;
    A.warden.torso.rotation.x = fire ? L(-0.35, 0.15, cl((lt - 3.6) / 0.25)) : -0.35 * charge;
    A.warden.jaw.rotation.x = fire ? 0.9 : 0.6 * charge;
    A.warden.lA.rotation.x = -0.6 * charge; A.warden.rA.rotation.x = -0.6 * charge;
    A.warden.lA.rotation.z = -0.5 * charge; A.warden.rA.rotation.z = 0.5 * charge;
    var p = fire ? 1 : 0.4 + charge * 0.6 + Math.sin(t * 20) * 0.1 * charge;
    A.warden.glowMat.color.setRGB(0.3 * p, p, p);
    A.warden.core.scale.set(1 + charge * 1.5, 1 + charge * 1.5, 1);
    // victim
    var kb = E.out(cl((lt - 3.9) / 1.6));
    var dx = WT[0] - WP[0], dz = WT[1] - WP[1], dl = Math.hypot(dx, dz);
    var vx = WT[0] + dx / dl * kb * 7, vz = WT[1] + dz / dl * kb * 7;
    put(A.e303, vx, vz, 0, Math.sin(kb * PI) * 2.2); face(A.e303, WP[0], WP[1]);
    if (kb > 0 && kb < 1) { A.e303.body.rotation.x = -kb * 1.4; A.e303.lA.rotation.x = -2; A.e303.rA.rotation.x = -2; }
    else if (kb >= 1) { A.e303.body.rotation.x = lt < 7.5 ? -1.5 : L(-1.5, 0, cl((lt - 7.5) / 1.2)); }
    if (fire) {
      wp(A.warden.mouth, tv2);
      for (var r = 0; r < 7; r++) {
        var f = (lt - 3.6 - r * 0.07) / 0.55;
        if (f < 0 || f > 1) continue;
        var rg = rings[r]; rg.visible = true;
        rg.position.set(L(tv2.x, WT[0], f), L(tv2.y, gs(WT[0], WT[1]) + 1.4, f), L(tv2.z, WT[1], f));
        rg.lookAt(WT[0], gs(WT[0], WT[1]) + 1.4, WT[1]);
        var sc = 0.5 + f * 1.4; rg.scale.set(sc, sc, sc);
      }
    }
    var y = gs(WP[0], WP[1]);
    if (lt < 3.6) C(WP[0] - 1.6, y + 1.2, WP[1] + 3.4, WT[0], y + 2, WT[1], L(52, 40, charge));
    else if (lt < 6.2) { var mx = (WP[0] + WT[0]) / 2, mz = (WP[1] + WT[1]) / 2, nx = -(WT[1] - WP[1]) / dl, nz = (WT[0] - WP[0]) / dl; C(mx - nx * 13, y + 2.4, mz - nz * 13, mx, y + 1.8, mz, 54); }
    else C(vx + 3.5, gs(vx, vz) + 1.5, vz + 3, vx, gs(vx, vz) + 1, vz, 46);
    SL = lt > 3.6 && lt < 5 ? 0.9 : 0.15 * charge;
  });
  ev(155.2, function (at) { AU.charge(at, 3.4, 1.3); AU.heart(at + 1, 1); AU.heart(at + 2.2, 1.2); });
  ev(155.5, function () { card('SONIC BOOM', 'WARDEN ULTIMATE', '#3FF2F0'); });
  ev(158.6, function (at) { AU.sonic(at, 1.4); impact(2); haptic('sonic'); });
  ev(159.1, function (at) { impact(1); burstAt(WT[0], 1.8, WT[1], [0x5FFFF5, 0xFFFFFF, 0x1D6670], 50, 9, 0.9, 0.12); });
  ev(160.6, function (at) { AU.boom(at, 0.8); shake(0.5); burstAt(WT[0] + 4.5, 1.2, WT[1] - 6, SANDC, 80, 9, 1.6, 0.22, { up: 4 }); });
  var DR0 = [-44, 9, -16], DR1 = [44, 9, -4];
  S(165, 177, 'dragon strafe', function (lt, k, t) {
    var f = cl((lt - 0.5) / 9.5);
    var dx = L(DR0[0], DR1[0], f), dz = L(DR0[2], DR1[2], f), dy = DR0[1] + Math.sin(f * PI) * 2 - (f > 0.3 && f < 0.7 ? 2.5 : 0);
    var d = A.dragon;
    d.root.visible = true; d.root.position.set(dx, dy, dz); face(d, DR1[0], DR1[2]); d.root.rotation.z = Math.sin(lt * 0.8) * 0.15;
    var firing = lt > 1.8 && lt < 8.2;
    P.flap(d, lt * 5.5, firing ? 0.35 : 0.8); P.serpent(d, t, firing ? 1 : 0);
    d.neck.forEach(function (n) { n.rotation.x += firing ? 0.12 : 0; });
    var hx = L(-1, 6, cl((lt - 5.5) / 0.4));
    put(A.hero, hx, -7, 0); face(A.hero, dx, dz); VK.crackle(A.hero, t, 1);
    if (lt > 5.5 && lt < 5.9) { A.hero.root.visible = H(Math.floor(lt * 30)) > 0.5; }
    put(A.golem, -6, 3, PI); life(A.golem, t);
    put(A.allay, -5, 3.2, PI, 2.6); life(A.allay, t);
    if (firing) {
      wp(d.mouth, tv2);
      var gx = dx + 7, gz = dz + 3;
      tv3.set(gx, gs(gx, gz), gz);
      beam(beamCore, beamGlow, tv2, tv3, 1.1 + Math.sin(t * 40) * 0.15);
      flashLight.position.copy(tv3).y += 2; flashLight.color.set(0xC060FF); flashLight.intensity = 40;
    } else flashLight.color.set(0xDDF4FF);
    if (lt < 5) C(dx - 10, dy + 3, dz - 6, dx + 6, dy - 2, dz + 2, 58);
    else C(4, 1.4, 4, dx, dy - 2, dz, 62, Math.sin(lt * 2) * 0.03);
    SL = firing ? 0.45 : 0.2;
  });
  ev(165.8, function (at) { AU.roar(at, 1.4); });
  ev(166.6, function () { card('ENDER DRAGON', 'PLASMA STRAFE', '#C060FF'); });
  ev(166.8, function (at) { AU.beam(at, 6.4, 1.1); });
  for (var sb = 0; sb < 17; sb++) (function (sb) {
    var tt = 166.9 + sb * 0.37;
    ev(tt, function (at) {
      var f = cl((tt - 165 - 0.5) / 9.5), gx = L(DR0[0], DR1[0], f) + 7, gz = L(DR0[2], DR1[2], f) + 3;
      AU.boom(at, 0.35); shake(0.18);
      burstAt(gx, gs(gx, gz) + 0.2, gz, [0xC060FF, 0x220033, 0xF6D8FF, 0xE9C98B], 26, 7, 1.1, 0.18, { up: 5 });
    });
  })(sb);
  ev(170.6, function (at) { AU.glitch(at, 0.8); });
  var STRIKES2 = [[0.6, -4, 6], [1.2, 3, 9], [1.8, -7, 8], [2.4, 6, 7], [3.0, 0, 11], [3.6, -2, 4], [4.2, 8, 5], [4.8, -5, 10], [5.4, -6.2, 9.8], [6.0, 2, 6], [6.6, 4.5, 8]];
  S(177, 187, 'lightning storm', function (lt, k, t) {
    lineup(t);
    put(A.hero, VP.hero[0], VP.hero[1], 0, 2.5 + Math.sin(t) * 0.2); life(A.hero, t); VK.crackle(A.hero, t, 1);
    A.hero.lA.rotation.x = -3; A.hero.rA.rotation.x = -3; A.hero.rA.rotation.z = 0.3; A.hero.lA.rotation.z = -0.3;
    put(A.golem, 4.8, 8.6, PI); A.golem.body.rotation.x = 0.4; A.golem.lA.rotation.x = -1.4; A.golem.rA.rotation.x = -1.4;
    put(A.allay, 4.8, 8.2, PI, 1); life(A.allay, t);
    var charged = lt > 5.4;
    if (charged) { A.creeper.chargeAura.visible = true; A.creeper.chargeAura.material.opacity = 0.2 + 0.15 * Math.sin(t * 20); }
    STRIKES2.forEach(function (s, idx) {
      var dt = lt - s[0];
      if (dt >= 0 && dt < 0.22) {
        var hp = A.hero.root.position;
        boltAt(idx % 5, V(hp.x + (H(idx) - 0.5) * 6, 32, hp.z), V(s[1], gs(s[1], s[2]), s[2]), idx * 13 + Math.floor(dt * 30), 0.2);
        flashLight.position.set(s[1], 5, s[2]); flashLight.intensity = 70 * (1 - dt / 0.22);
        skyU.uFlash.value = 0.25 * (1 - dt / 0.22);
      }
    });
    if (lt < 5.2) orbit(0, 2, 2, 20, 12, 0.6 + lt * 0.12, 58, 1.5);
    else { var cp = A.creeper.root.position; C(cp.x + 1.2, cp.y + 1.5, cp.z - 2.2, cp.x, cp.y + 1.1, cp.z, 40); }
  });
  STRIKES2.forEach(function (s) {
    ev(177 + s[0], function (at) { AU.thunder(at, 0.7); shake(0.2); burstAt(s[1], gs(s[1], s[2]) + 0.2, s[2], SANDC.concat([0xE6FAFF]), 18, 6, 0.9, 0.14, { up: 4 }); });
  });
  ev(177.4, function () { card('HEROBRINE', 'STORMCALLER', '#E8FBFF'); });
  ev(182.6, function () { cap('CREEPER: “…did I just get BUFFED?”', 3); });
  ev(182.4, function (at) { AU.zap(at, 1.2); flash(0.4); });
  var CRP0 = [-6.2, 9.8], CRT = [6.5, -12];
  S(187, 197, 'charged creeper', function (lt, k, t) {
    var run = E.io(cl(lt / 3.8)), cx = L(CRP0[0], CRT[0] - 1.2, run), cz = L(CRP0[1], CRT[1] + 1.4, run);
    var boom = lt >= 6.6;
    put(A.e303, CRT[0], CRT[1], 0); face(A.e303, cx, cz);
    if (lt < 4) A.e303.body.rotation.x = L(-1.5, 0, cl(lt / 1.4));
    P.guard(A.e303);
    if (lt > 4.3 && !boom) { A.e303.head.rotation.x = -0.3; A.e303.lA.rotation.x = -2.2; A.e303.rA.rotation.x = -2.2; }
    if (!boom || lt > 9) {
      put(A.creeper, cx, cz, 0); face(A.creeper, CRT[0], CRT[1]);
      A.creeper.chargeAura.visible = true;
      if (lt < 3.8) A.creeper.legs.forEach(function (l, i) { l.rotation.x = Math.sin(lt * 18 + i * 1.6) * 0.8; });
      if (lt > 4.2 && !boom) {
        var fl = Math.sin(lt * L(8, 40, cl((lt - 4.2) / 2.4))) > 0 ? 1 : 0;
        A.creeper.skinMat.emissive.setRGB(fl, fl, fl);
        var sw = 1 + cl((lt - 4.2) / 2.4) * 0.25; A.creeper.root.scale.set(sw, 1 + (sw - 1) * 0.5, sw);
      }
      if (lt > 9) { A.creeper.root.scale.set(1, 1, 1); A.creeper.skinMat.emissive.setRGB(0, 0, 0); }
    } else {
      shock.visible = true; var sr = E.out(cl((lt - 6.6) / 1.2)) * 14; shock.scale.set(sr, sr, sr); shock.position.set(CRT[0], gs(CRT[0], CRT[1]) + 0.3, CRT[1]); shockMat.opacity = 0.8 * (1 - cl((lt - 6.6) / 1.2));
    }
    if (lt < 4) C(cx + 2.6, gs(cx, cz) + 1.2, cz + 2.6, cx, gs(cx, cz) + 1, cz, 50);
    else if (lt < 6.6) { var y = gs(cx, cz); C(cx - 0.6, y + 1.2, cz + 2.2, CRT[0], y + 1.4, CRT[1], L(44, 32, (lt - 4) / 2.6)); }
    else C(CRT[0] + 10, gs(CRT[0], CRT[1]) + 4, CRT[1] + 12, CRT[0], gs(CRT[0], CRT[1]) + 2, CRT[1], 58);
    SL = lt > 5.8 && lt < 6.6 ? 0.8 : 0;
  });
  ev(191.2, function (at) { AU.fuse(at, 2.4, 1.2); });
  ev(193.6, function (at) {
    AU.boom(at, 1.6); AU.thunder(at + 0.05, 0.6); impact(2);
    burstAt(CRT[0], 1.6, CRT[1], [0xFFFFFF, 0xFFE14A, 0xFF8A3A, 0x7DFF3A, 0x6FD8FF, 0x333333], 160, 13, 2, 0.22, { up: 4 });
  });
  ev(194.0, function (at) { impact(1); });
  ev(196.0, function () { cap('CREEPER: “…I\u2019m fine.” 😎', 2.4); });
  S(197, 212, 'melee orbit', function (lt, k, t) {
    var ang = lt / 15 * PI * 2;
    // golem uppercut on 303
    var up = cl((lt - 0.8) / 2.2);
    put(A.golem, -1.5, -3.5, 0); face(A.golem, 1, -4.5);
    A.golem.rA.rotation.x = lt < 0.8 ? -0.3 : L(0.4, -3, E.out(cl((lt - 0.8) / 0.25)));
    put(A.e303, 1, -4.5, 0, Math.sin(up * PI) * 5); face(A.e303, -1.5, -3.5); A.e303.body.rotation.x = -up * 6;
    if (lt > 3) { A.e303.root.position.y = gs(1, -4.5); A.e303.body.rotation.x = 0; P.guard(A.e303); A.e303.blades.forEach(function (b, i) { b.rotation.z = t * 12 * (i ? 1 : -1); }); }
    // player aerial slash on herobrine
    var jump = cl((lt - 3) / 1.6);
    put(A.player, 0.8, 1.5, PI, Math.sin(jump * PI) * 3.2); face(A.player, -1.2, -0.8);
    if (jump > 0 && jump < 1) P.swing(A.player, jump); else P.guard(A.player);
    put(A.hero, -1.2, -0.8, 0); face(A.hero, 0.8, 1.5); VK.crackle(A.hero, t, 1); P.guard(A.hero);
    if (lt > 4.6 && lt < 6) A.hero.body.rotation.x = -0.3;
    put(A.warden, 3.5, -1.2, 0); face(A.warden, 1, -4.5); life(A.warden, t); A.warden.lA.rotation.x = Math.sin(t * 4) * 0.8 - 0.6; A.warden.rA.rotation.x = -Math.sin(t * 4) * 0.8 - 0.6;
    put(A.skel, -5, 3, 0); face(A.skel, -1.2, -0.8); P.aim(A.skel, 0.5 + 0.5 * Math.sin(t * 3));
    put(A.creeper, 4.5, 3.5, 0); face(A.creeper, 0, 0); P.idle(A.creeper, t);
    put(A.allay, -2.5, 2.5, 0, 2.6 + Math.sin(t * 3) * 0.3); life(A.allay, t);
    var d = A.dragon; d.root.visible = true; d.root.position.set(Math.sin(t * 0.5) * 14, 11, Math.cos(t * 0.5) * 14 - 2); d.root.rotation.set(0, t * 0.5 + PI / 2, -0.35); P.flap(d, t * 5, 0.6); P.serpent(d, t, 0);
    orbit(0, 1.2, -1, 12, 3.5 + Math.sin(ang) * 1.5, ang + 0.4, 54, 1.8);
    var hit = [0.95, 4.4, 6.2, 8.1, 10.0, 12.2].some(function (h) { return lt > h && lt < h + 0.3; });
    SL = hit ? 0.8 : 0.25;
  });
  [0.95, 2.2, 3.3, 4.4, 5.3, 6.2, 7.2, 8.1, 9.1, 10.0, 11.1, 12.2, 13.3].forEach(function (h, i) {
    ev(197 + h, function (at) {
      if (i % 2 === 0) AU.clang(at, 0.9); else AU.taiko(at, 0.8);
      AU.slash(at, 0.6);
      burstAt((H(i) - 0.5) * 5, 2, (H(i + 4) - 0.5) * 5 - 1, [0xFFFFFF, 0xFFE14A, 0xFF1A2E, 0x5FFFF5], 18, 5, 0.6, 0.08);
      if (i === 3 || i === 9) impact(1); else shake(0.25);
    });
  });
  ev(197.2, function () { cap('MAGIN-X: “THIS is the content I signed up for.”', 3); });
  ev(198.0, function (at) { AU.boom(at, 0.6); });
  S(212, 225, 'villains overpower', function (lt, k, t) {
    var fallen = lt > 5.6;
    Object.keys(LINE).forEach(function (kk, idx) {
      if (kk === 'dragon') return;
      var p = LINE[kk], a = A[kk];
      put(a, p[0] * 0.8, p[1] * 0.55 + (fallen ? 1.5 : 0), PI, kk === 'allay' ? (fallen ? 0.3 : 2) : 0);
      if (fallen) { a.body.rotation.x = -PI / 2 * E.out(cl((lt - 5.6) / 0.5)); a.body.position.y = 0.2; }
      else { life(a, t + idx); P.guard(a); }
    });
    put(A.dragon, -9, 12, PI * 0.8, fallen ? 0 : 4); A.dragon.body.rotation.z = fallen ? 0.8 : 0; P.serpent(A.dragon, t, 0);
    put(A.hero, VP.hero[0], VP.hero[1] + 2, 0, L(0, 4, cl(lt / 3))); VK.crackle(A.hero, t, 1);
    A.hero.rA.rotation.x = -3.1; A.hero.lA.rotation.x = -3.1;
    put(A.e303, VP.e303[0], VP.e303[1] + 2, 0); P.guard(A.e303);
    var hp = A.hero.root.position;
    if (lt < 5.6) {
      for (var b = 0; b < 4; b++) { if (H(Math.floor(lt * 10) + b) > 0.4) boltAt(b, V(hp.x + Math.sin(b * 1.7) * 14, 30, hp.z + Math.cos(b * 1.7) * 14), V(hp.x, hp.y + 3.9, hp.z), Math.floor(lt * 14) + b * 7, 0.15); }
      orb.visible = true; var os = 0.3 + cl(lt / 5) * 1.6; orb.scale.set(os, os, os); orb.position.set(hp.x, hp.y + 4.4, hp.z);
      C(hp.x + 5, hp.y + 1, hp.z + 8, hp.x, hp.y + 3.5, hp.z, 50);
    } else if (lt < 6.2) {
      boltAt(0, V(hp.x, hp.y + 4.4, hp.z), V(0, 1, 4), Math.floor(lt * 30), 0.6);
      shock.visible = true; var sr = (lt - 5.6) / 0.6 * 18; shock.scale.set(sr, sr, sr); shock.position.set(0, 1.3, 4); shockMat.opacity = 0.8;
      C(10, 4, 14, 0, 2, 2, 60);
    } else {
      var pp = A.player.root.position;
      C(pp.x + 1.5, pp.y + 0.7, pp.z - 1.4, pp.x, pp.y + 0.3, pp.z + 0.4, 46);
      fadeV = 0.45 * smooth((lt - 10) / 3);
    }
  });
  ev(212.3, function (at) { AU.charge(at, 5.3, 1.4); AU.rise(at, 5.3, 0.8); });
  ev(213.0, function () { cap('HEROBRINE: “Kneel.”', 2.4); });
  ev(217.6, function (at) { AU.thunder(at, 1.6); AU.boom(at, 1.4); impact(2); burstAt(0, 1.5, 4, SANDC.concat([0xE6FAFF, 0xFFFFFF]), 140, 13, 2, 0.22, { up: 5 }); });
  ev(218.1, function (at) { impact(1); });
  ev(220.0, function (at) { AU.heart(at, 0.9); });
  ev(221.5, function () { cap('PLAYER: “…not… yet.”', 3); AU.heart(AU.now() + 0.4, 0.8); });

  // ===== ACT IV — 3:45–4:30 Mojang Celestials
  S(225, 233, 'portal opens', function (lt, k, t) {
    Object.keys(LINE).forEach(function (kk) { if (kk === 'dragon') return; var p = LINE[kk], a = A[kk]; put(a, p[0] * 0.8, p[1] * 0.55 + 1.5, PI, 0.2); a.body.rotation.x = -PI / 2; a.body.position.y = 0.2; });
    villains(t); A.hero.head.rotation.x = -0.5; A.e303.head.rotation.x = -0.5;
    portal.visible = true;
    var o = E.back(cl((lt - 1) / 3));
    portal.scale.set(Math.max(0.001, o), Math.max(0.001, o), 1);
    portalDisc.rotation.z = -t * 0.8; portalRing2.rotation.z = t * 0.5;
    rays.forEach(function (r, i) { r.visible = o > 0.5; r.scale.set(1, 30, 1); r.position.set(Math.sin(i * 1.3) * 5, -16, Math.cos(i * 1.7) * 3); r.rotation.z = Math.sin(t * 0.3 + i) * 0.15; });
    raysMat.opacity = 0.12 * cl((lt - 3) / 2);
    var pp = A.player.root.position;
    CL([pp.x + 0.8, pp.y + 0.6, pp.z + 0.8, 0, 30, -28, 62], [pp.x + 2, pp.y + 1.2, pp.z + 4, 0, 26, -28, 66], k);
  });
  ev(225.6, function (at) { AU.choir(at, [293.7, 370, 440], 6, 1.2); AU.bell(at + 1, 1760, 1); });
  ev(226.0, function (at) { AU.glitch(at, 0.5); flash(0.35); });
  ev(228.0, function () { cap('MAGIN-X: “Mojang\u2019s Celestials… answer the call.”', 3.4); });
  var GPOS = [[-7, -4], [7, -4], [-8, 7], [8, 7]];
  S(233, 243, 'guardians descend', function (lt, k, t) {
    Object.keys(LINE).forEach(function (kk) { if (kk === 'dragon') return; var p = LINE[kk], a = A[kk]; put(a, p[0] * 0.8, p[1] * 0.55 + 1.5, PI, 0.2); a.body.rotation.x = -PI / 2; a.body.position.y = 0.2; });
    villains(t); A.hero.head.rotation.x = -0.6; A.e303.head.rotation.x = -0.6; A.e303.body.position.z = -0.3;
    portal.visible = true; portal.scale.set(1, 1, 1); portalDisc.rotation.z = -t * 0.8; portalRing2.rotation.z = t * 0.5;
    A.g.forEach(function (g, i) {
      var d = E.out(cl((lt - i * 0.7) / 5));
      g.root.visible = true;
      g.root.position.set(L(portal.position.x + (i - 1.5) * 3, GPOS[i][0], d), L(portal.position.y, 10, d), L(portal.position.z, GPOS[i][1], d));
      face(g, 0, 2); life(g, t + i);
      g.body.rotation.y = (1 - d) * 6;
    });
    if (lt < 6) CL([0, 3, 18, 0, 18, -10, 64], [0, 4, 16, 0, 12, -4, 60], lt / 6);
    else { var g0 = A.g[1].root.position; C(g0.x - 2.5, g0.y + 0.4, g0.z + 4.2, g0.x, g0.y + 0.1, g0.z, 42); }
  });
  ev(233.4, function (at) { AU.rise(at, 4, 0.8); AU.choir(at + 0.5, [293.7, 370, 440, 587], 7, 1.2); });
  ev(236.0, function () { card('MOJANG CELESTIALS', 'COMMAND BLOCK GUARDIANS', '#FFC93C'); });
  [234.5, 235.2, 235.9, 236.6].forEach(function (tt) { ev(tt, function (at) { AU.bell(at, 880, 0.7); }); });
  S(243, 255, 'empowerment', function (lt, k, t) {
    villains(t); A.hero.head.rotation.x = -0.3;
    portal.visible = true; portalDisc.rotation.z = -t * 0.8;
    A.g.forEach(function (g, i) { put(g, GPOS[i][0], GPOS[i][1], 0, 9); g.root.position.y = 10; face(g, 0, 4); life(g, t + i); });
    var order = ['warden', 'skel', 'creeper', 'golem', 'allay', 'player'];
    Object.keys(LINE).forEach(function (kk, idx) {
      if (kk === 'dragon') return;
      var p = LINE[kk], a = A[kk];
      var bi = order.indexOf(kk), bt = bi === 5 ? 5 : bi * 0.9 + 0.5;
      var rise = E.out(cl((lt - bt - 0.4) / 1.4));
      put(a, p[0] * 0.8, p[1] * 0.55 + 1.5, PI, kk === 'allay' ? L(0.3, 2.4, rise) : 0);
      a.body.rotation.x = -PI / 2 * (1 - rise); a.body.position.y = 0.2 * (1 - rise);
      if (rise > 0) { a.shell.visible = true; life(a, t + idx); }
      if (lt > bt && lt < bt + 1.6) {
        var gi = bi % 4, gb = cmdBeams[bi % 6];
        wp(A.g[gi].mouth, tv2);
        tv3.copy(a.root.position); tv3.y += a.h * 0.6;
        beam(gb[0], gb[1], tv2, tv3, (bi === 5 ? 1.4 : 0.7) * (1 - cl((lt - bt - 1.2) / 0.4)));
      }
    });
    put(A.dragon, -9, 12, PI * 0.8, L(0, 6, E.out(cl((lt - 6) / 3)))); P.flap(A.dragon, t * 5, lt > 6 ? 0.7 : 0); P.serpent(A.dragon, t, lt > 7 && lt < 8.5 ? 1 : 0); if (lt > 6) A.dragon.shell.visible = true;
    if (lt < 9) { var pp = A.player.root.position; orbit(pp.x, pp.y, pp.z, 5.5, 2.2, 0.4 + lt * 0.18, 52, pp.y + 1.2); }
    else CL([0, 1.6, -3, 0, 2.6, 6, 58], [0, 1.2, -5, 0, 3.2, 6, 64], (lt - 9) / 3);
  });
  [243.5, 244.4, 245.3, 246.2, 247.1, 248].forEach(function (tt, i) { ev(tt, function (at) { AU.beam(at, 1.4, i === 5 ? 1.2 : 0.6); AU.bell(at + 0.3, 660 * (1 + i * 0.25), 0.7); if (i === 5) { flash(0.5); shake(0.3); haptic('pulse'); } }); });
  ev(249.2, function () { cmd('/effect give @a absolution 999 255 true'); });
  ev(252.0, function () { cap('ALL HEROES: EMPOWERED', 2.6, true); });
  S(255, 270, 'counterattack', function (lt, k, t) {
    lineup(t, { gold: true, dz: -3 });
    A.g.forEach(function (g, i) { put(g, GPOS[i][0], GPOS[i][1], 0, 9); g.root.position.y = 10; face(g, 0, -8); life(g, t + i); });
    portal.visible = true; portalDisc.rotation.z = -t * 0.8;
    var push = E.out(cl(lt / 12));
    put(A.hero, VP.hero[0], VP.hero[1] - push * 5, 0); VK.crackle(A.hero, t, 1 - push * 0.5); P.guard(A.hero); A.hero.body.rotation.x = -0.25;
    put(A.e303, VP.e303[0], VP.e303[1] - push * 4.5, 0); P.guard(A.e303);
    var shatter = lt > 5;
    A.e303.blades.forEach(function (b) { b.visible = !shatter; });
    // guardian beams at villains
    A.g.forEach(function (g, i) {
      var on = (lt > 0.5 + i * 0.6 && lt < 3.5 + i * 0.6) || (lt > 9 && lt < 12);
      if (!on) return;
      wp(g.mouth, tv2); var v = i % 2 ? A.e303 : A.hero; tv3.copy(v.root.position); tv3.y += 1.3;
      beam(cmdBeams[i][0], cmdBeams[i][1], tv2, tv3, 0.6);
    });
    // golden arrows rain
    for (var a = 0; a < 10; a++) {
      var f = ((lt - 6 - a * 0.12) % 1.2) / 0.7;
      if (lt < 6 || lt > 9.5 || f < 0 || f > 1) continue;
      var ar = arrows[a]; ar.visible = true; ar.material = arrowGold;
      var hp2 = A.hero.root.position;
      ar.position.set(hp2.x + (H(a) - 0.5) * 3, L(16, hp2.y + 0.4, f), hp2.z + (H(a + 9) - 0.5) * 3); ar.rotation.set(PI / 2, 0, 0);
    }
    if (lt > 6 && lt < 9) { P.aim(A.skel, 1); A.skel.lA.rotation.x = -2.6; A.skel.rA.rotation.x = -2.6; }
    // warden & golem double attack
    if (lt > 3 && lt < 6) { A.warden.jaw.rotation.x = 0.9; A.golem.rA.rotation.x = -2.6; }
    var cut = Math.floor(lt / 3);
    var vp = A.hero.root.position;
    if (cut === 0) C(vp.x + 5, vp.y + 2, vp.z + 6, vp.x, vp.y + 1.5, vp.z, 50);
    else if (cut === 1) { var ep = A.e303.root.position; C(ep.x + 1.8, ep.y + 1.6, ep.z + 2.4, ep.x, ep.y + 1.3, ep.z, 42); }
    else if (cut === 2) C(-7, 2.5, -2, vp.x, vp.y + 1, vp.z, 52);
    else if (cut === 3) orbit(0, 9, 0, 16, 2, lt * 0.3, 56, 6);
    else C(0, 2.2, 10, 0, 2, -6, 58);
    SL = 0.35;
  });
  [255.5, 256.1, 256.7, 257.3].forEach(function (tt) { ev(tt, function (at) { AU.beam(at, 3, 0.6); }); });
  ev(258.2, function (at) { AU.sonic(at, 1); AU.boom(at + 0.2, 0.7); shake(0.4); });
  ev(260.0, function (at) { AU.clang(at, 1.4); AU.glitch(at + 0.05, 1); impact(1); var ep = A.e303.root.position; burstAt(ep.x, ep.y + 1.4, ep.z, [0xFF1A2E, 0xFF6A7A, 0xFFFFFF], 70, 8, 1.2, 0.1); });
  ev(260.3, function () { cap('ENTITY 303: “My blades—?!”', 2.4); });
  for (var ga = 0; ga < 8; ga++) (function (ga) { ev(261 + ga * 0.3, function (at) { AU.twang(at, 0.5); AU.thunk(at + 0.6, 0.6); }); })(ga);
  ev(264.0, function (at) { AU.beam(at, 3, 1); AU.choir(at, [293.7, 370, 440], 3, 1); });
  ev(267.5, function () { cap('MAGIN-X: “Finish it.”', 2.4); });

  // ===== ACT V — 4:30–5:00 slow-motion ultimate + title
  S(270, 282, 'ultimate charge', function (lt, k, t) {
    lineup(t, { gold: true, dz: -3 });
    A.g.forEach(function (g, i) { put(g, GPOS[i][0], GPOS[i][1], 0, 9); g.root.position.y = 10; face(g, 0, 0); life(g, t + i); });
    portal.visible = true; portalDisc.rotation.z = -t * 0.3;
    put(A.hero, VP.hero[0], VP.hero[1] - 5, 0); VK.crackle(A.hero, t, 0.6); A.hero.body.rotation.x = -0.2;
    put(A.e303, VP.e303[0], VP.e303[1] - 4.5, 0); A.e303.blades.forEach(function (b) { b.visible = false; });
    var lift = E.out(cl(lt / 6)), p = A.player;
    put(p, 0, 5, PI, lift * 8); p.root.rotation.y = PI;
    p.rA.rotation.x = -3.05; p.lA.rotation.x = -2.6; p.lA.rotation.z = -0.4;
    p.lL.rotation.x = -0.6 * lift; p.rL.rotation.x = 0.3 * lift;
    var ch = cl((lt - 2) / 8);
    p.bladeMat.emissiveIntensity = 2 + ch * 6;
    p.bladeGlow.scale.set(1 + ch * 4, 1 + ch * 1.4, 1 + ch * 4);
    wp(p.tip, tv2);
    var tip = tv2.clone();
    orb.visible = ch > 0; var os = 0.2 + ch * 1.8; orb.scale.set(os, os, os); orb.position.copy(tip);
    orbHalo.visible = ch > 0; orbHalo.scale.set(os * 2, os * 2, os * 2); orbHalo.position.copy(tip);
    var srcs = [A.warden, A.dragon, A.golem, A.allay, A.creeper, A.skel];
    srcs.forEach(function (s2, i) {
      if (lt < 2 + i * 0.5) return;
      tv3.copy(s2.root.position); tv3.y += s2.h * 0.7;
      VK.span(chanBeams[i], tv3, tip, 0.18 + 0.06 * Math.sin(t * 20 + i)); chanBeams[i].visible = true;
    });
    A.g.forEach(function (g, i) { if (lt > 5) { wp(g.mouth, tv3); beam(cmdBeams[i][0], cmdBeams[i][1], tv3, tip, 0.5); } });
    var ang = 0.3 + lt * 0.16;
    orbit(0, tip.y - 1.5, 5, L(9, 6, lift), L(-2.5, 0.5, lift), ang, L(56, 48, k), tip.y - 0.6);
    SL = 0.2 + 0.25 * Math.sin(lt * 2) * Math.sin(lt * 2);
  });
  ev(270.2, function (at) { AU.rise(at, 11, 1.5); AU.charge(at + 2, 9, 1); });
  [271, 273, 275, 277, 279, 280.5].forEach(function (tt) { ev(tt, function (at) { AU.heart(at, 1.1); }); });
  ev(272.0, function () { cap('MAGIN-X: “Everyone… lend him your power!”', 3.2); });
  ev(276.0, function () { card('ABSOLUTION STRIKE', 'ULTIMATE • ALL HEROES', '#FFC93C'); });
  S(282, 288, 'finisher', function (lt, k, t) {
    lineup(t, { gold: true, dz: -3 });
    portal.visible = true;
    var p = A.player;
    var dive = E.in(cl(lt / 0.6));
    put(p, 0, L(5, -2, dive), PI, L(8, 0, dive));
    if (lt < 0.6) { P.swing(p, dive); p.bladeGlow.scale.set(5, 2.4, 5); p.bladeMat.emissiveIntensity = 8; }
    else { p.body.rotation.x = 0.5; p.lL.rotation.x = -1.2; p.rL.rotation.x = 0.4; p.rA.rotation.x = -0.6; p.bladeGlow.scale.set(2, 1.2, 2); }
    var gone = lt > 1.3;
    if (!gone) {
      put(A.hero, VP.hero[0], VP.hero[1] - 5, 0); VK.crackle(A.hero, t, 1); A.hero.body.rotation.x = -0.3;
      put(A.e303, VP.e303[0], VP.e303[1] - 4.5, 0); A.e303.blades.forEach(function (b) { b.visible = false; });
    }
    A.g.forEach(function (g, i) { put(g, GPOS[i][0], GPOS[i][1], 0, 9); g.root.position.y = 10; life(g, t + i); });
    if (lt > 0.6) {
      shock.visible = true; var sr = E.out(cl((lt - 0.6) / 3)) * 70; shock.scale.set(sr, sr, sr); shock.position.set(0, 1.4, -2); shockMat.opacity = 0.9 * (1 - cl((lt - 0.6) / 3));
      slash.visible = lt < 1.2; slash.position.set(0, 3, -2.5); slash.rotation.set(PI / 2, 0, 0); slash.scale.set(6, 6, 6); slashMat.opacity = 0.9;
    }
    if (lt < 0.6) C(0.5, 0.8, -0.5, 0, 6, -2, 70, 0.1);
    else if (lt < 3) C(0, 26, 22, 0, 1, -4, 58);
    else CL([3.2, 1.2, -0.5, 0, 1.2, -2, 44], [2.4, 1.3, -0.9, 0, 1.4, -2, 38], (lt - 3) / 3);
    SL = lt < 0.6 ? 1 : lt < 1.5 ? 0.7 : 0;
  });
  ev(282.0, function (at) { AU.whoosh(at, 1.4); AU.slash(at + 0.4, 1.4); });
  ev(282.6, function (at) { AU.boom(at, 1.8); AU.sonic(at, 1); AU.thunder(at + 0.1, 1); impact(2); haptic('boom'); burstAt(0, 1.6, -2, SANDC.concat([0xFFFFFF, 0xFFD24A, 0xB57BFF]), 200, 16, 2.2, 0.24, { up: 6 }); });
  ev(282.9, function (at) { impact(2); });
  ev(283.3, function (at) {
    impact(2);
    [A.hero, A.e303].forEach(function (v, i) { burstAt(VP[i ? 'e303' : 'hero'][0], 1.8, VP[i ? 'e303' : 'hero'][1] - 5, i ? [0xFF1A2E, 0xF2F2F2, 0x111111] : [0x2CB5C4, 0x3A3FA8, 0xE8FBFF, 0xB98A6A], 90, 7, 2.2, 0.16, { up: 3, g: 0.4 }); });
    AU.glitch(at, 1.2);
  });
  ev(285.0, function (at) { AU.wind(at, 4, 0.8); });
  S(288, 292, 'dawn returns', function (lt, k, t) {
    lineup(t, { gold: lt < 2, dz: -3 });
    put(A.player, 0, 5, PI); A.player.rA.rotation.x = -2.6 * E.out(cl((lt - 1) / 1)); A.player.head.rotation.x = -0.2;
    A.g.forEach(function (g, i) { put(g, GPOS[i][0], GPOS[i][1], 0, 9); g.root.position.y = 10 + E.in(k) * 30; life(g, t + i); });
    portal.visible = k < 0.9; portal.scale.set(1 - k, 1 - k, 1);
    CL([0, 2, -3, 0, 2.4, 8, 56], [0, 3.5, -10, 0, 3, 8, 60], k);
  });
  ev(288.4, function () { cap('MAGIN-X: “GG. Absolutely cinematic.”', 3); });
  ev(289.4, function (at) { AU.pop(at); burstAt(5, 5, 6, [0xFF2E9A, 0x2EF2E2, 0x7DFF3A, 0xFFC93C], 60, 6, 2, 0.1, { g: 0.4, up: 4 }); });
  S(292, 300.0001, 'title', function (lt, k, t) {
    lineup(t, { dz: -3 });
    A.player.rA.rotation.x = -2.6;
    var e = E.io(cl(lt / 8));
    C(L(0, 7, e), L(3.5, 7.5, e), L(-12, -16, e), L(0, 0, e), L(3, 3.4, e), L(5, 5, e), 56);
    lbOn = false;
  });
  ev(292.4, function (at) { titleOn(true); AU.boom(at, 0.8); AU.brass(at, [146.8, 220, 293.7, 370], 2.4, 1.2); AU.choir(at, [293.7, 370, 440, 587], 8, 1.4); shake(0.2); });
  ev(294.0, function () { enterOn(true); });
  EVENTS.sort(function (a, b) { return a.t - b.t; });

  // ------------------------------------------------------------------ music
  var SECTIONS = [
    { t: 0, bpm: 84, k: 'intro' }, { t: 5, bpm: 84, k: 'desert' }, { t: 54, bpm: 84, k: 'build' },
    { t: 60, bpm: 100, k: 'dread' }, { t: 124, bpm: 100, k: 'charge' }, { t: 135, bpm: 150, k: 'battle' },
    { t: 212, bpm: 80, k: 'fall' }, { t: 219, bpm: 60, k: 'silence' }, { t: 225, bpm: 120, k: 'ascend' },
    { t: 255, bpm: 150, k: 'counter' }, { t: 270, bpm: 60, k: 'slowmo' }, { t: 281.2, bpm: 60, k: 'none' },
    { t: 292.4, bpm: 90, k: 'title' }
  ];
  var NT = { D2: 73.42, Eb2: 77.78, F2: 87.31, G2: 98, A2: 110, Bb2: 116.5, C3: 130.8, D3: 146.8, Eb3: 155.6, Fs3: 185, G3: 196, A3: 220, Bb3: 233.1, C4: 261.6, D4: 293.7, Eb4: 311.1, Fs4: 370, G4: 392, A4: 440, Bb4: 466.2, C5: 523.3, D5: 587.3 };
  var PHRY = [NT.D4, NT.Eb4, NT.Fs4, NT.G4, NT.A4, NT.Bb4, NT.C5, NT.D5];
  var MEL = [0, -1, 2, -1, 4, 3, 2, -1, 1, -1, 0, -1, -1, -1, 2, 1, 0, -1, 4, -1, 5, 4, 3, -1, 2, 1, 2, -1, 0, -1, -1, -1];
  var DES_CH = [[NT.D3, NT.A3, NT.Fs4], [NT.Eb3, NT.G3, NT.Bb3], [NT.D3, NT.Fs3, NT.A3], [NT.C3, NT.Eb3, NT.G3]];
  var BAT_R = [NT.D2, NT.Bb2 / 2 * 2, NT.C3 / 2 * 2, NT.A2];
  var BAT_CH = [[NT.D3, NT.F2 * 2, NT.A3], [NT.Bb2, NT.D3, NT.F2 * 2], [NT.C3, NT.Eb3, NT.G3], [NT.A2, NT.Eb3, NT.G3]];
  var ASC_CH = [[NT.D4, NT.Fs4, NT.A4], [NT.Bb3, NT.D4, 349.2], [NT.C4, 329.6, NT.G4], [NT.D4, NT.Fs4, NT.A4]];
  var ASC_R = [NT.D2, NT.Bb2 / 2 * 2 / 2 * 2, NT.C3, NT.D2];
  function beat(sec, n, at, ts) {
    var bar = Math.floor(n / 8), st = n % 8, b16 = n % 16;
    switch (sec.k) {
      case 'desert':
        if (b16 === 0) AU.pad(at, DES_CH[Math.floor(n / 16) % 4], 30 / sec.bpm * 16, 1, 800);
        if (st === 0) AU.taiko(at, 0.55); if (st === 3 || st === 6) AU.taiko(at, 0.25);
        AU.shaker(at, st % 2 ? 0.6 : 1);
        if (n >= 16) { var m = MEL[n % 32]; if (m >= 0) AU.pluck(at, PHRY[m], 0.9); }
        break;
      case 'build':
        AU.snare(at, 0.15 + (ts - 54) / 6 * 0.5); if (st % 2 === 0) AU.taiko(at, 0.6 + (ts - 54) / 10);
        if (n % 2 === 0) AU.snare(at + 30 / sec.bpm / 2, 0.1 + (ts - 54) / 6 * 0.4);
        break;
      case 'dread':
        if (n % 32 === 0) AU.pad(at, [NT.D2 * 2, NT.A2 * 2, NT.Eb3], 30 / sec.bpm * 32, 1.2, 600);
        AU.bass(at, st === 7 ? NT.Eb2 : NT.D2, 0.22, 0.8);
        if (st === 0 || st === 3 || st === 6) AU.taiko(at, st ? 0.6 : 1);
        if (ts > 94) AU.hat(at, 0.6);
        if (ts > 104 && st === 4) AU.snare(at, 0.5);
        break;
      case 'charge':
        AU.snare(at, 0.3 + (ts - 124) / 11 * 0.6); AU.snare(at + 0.15, 0.2 + (ts - 124) / 11 * 0.5);
        AU.bass(at, NT.D2, 0.2); if (st % 2 === 0) AU.kick(at, 0.9);
        if (st === 0) AU.brass(at, [NT.D3, NT.A3, NT.D4], 0.5, 0.6 + (ts - 124) / 11);
        break;
      case 'battle': case 'counter':
        var major = sec.k === 'counter', ci = Math.floor(bar / 2) % 4;
        if (st % 2 === 0) AU.kick(at, 1);
        if (st === 2 || st === 6) AU.snare(at, 0.8);
        AU.hat(at, st % 2 ? 0.5 : 0.9);
        AU.bass(at, major ? ASC_R[ci] : BAT_R[ci], 0.18, 0.9);
        if (st === 0 && bar % 2 === 0) { if (major) AU.choir(at, ASC_CH[ci], 1.6, 0.9); else AU.brass(at, BAT_CH[ci], 0.45, 1); }
        if (!major && st % 2 === 1) AU.pluck(at, PHRY[[0, 2, 4, 3, 0, 5, 4, 2][st]], 0.6);
        if (major && st % 2 === 1) AU.bell(at, [587.3, 740, 880, 1174.7][n % 4], 0.4);
        if (bar % 4 === 3 && st >= 4) AU.tom(at, [180, 150, 120, 95][st - 4], 1);
        break;
      case 'fall':
        if (n % 8 === 0) AU.taiko(at, 0.9 - (ts - 212) / 8);
        if (n === 0) AU.pad(at, [NT.D2 * 2, NT.Eb3, NT.A3], 7, 1, 500);
        break;
      case 'silence':
        if (n % 2 === 0) AU.heart(at, 0.5);
        break;
      case 'ascend':
        if (b16 === 0) AU.choir(at, ASC_CH[Math.floor(n / 16) % 4], 30 / sec.bpm * 16, 1.1);
        if (st === 0) AU.taiko(at, 0.9); if (st === 4 && ts > 233) AU.taiko(at, 0.5);
        if (ts > 237 && st % 2 === 0) AU.kick(at, 0.7);
        AU.bell(at, [NT.D5, 740, 880, 740][n % 4], 0.25);
        break;
      case 'slowmo':
        if (n === 0) AU.pad(at, [NT.D3, NT.A3, NT.D4, NT.Fs4], 11, 1.3, 1200);
        break;
      case 'title':
        if (n % 16 === 0 && n > 0) AU.pad(at, [NT.D3, NT.Fs3, NT.A3, NT.D4], 30 / sec.bpm * 16, 0.9, 1000);
        if (n % 2 === 0) AU.bell(at, [NT.D5, 740, 880, 1174.7, 880, 740][(n / 2) % 6], 0.22);
        if (n % 8 === 0 && n > 0) AU.taiko(at, 0.4);
        break;
    }
  }
  var mSec = -1, mStep = 0, mNext = 0;
  function secIndex(t) { var s = 0; for (var i = 0; i < SECTIONS.length; i++) if (t >= SECTIONS[i].t) s = i; return s; }
  function mReset(t) { var si = secIndex(t), s = SECTIONS[si], sp = 30 / s.bpm; var n = Math.max(0, Math.ceil((t - s.t) / sp - 1e-6)); mSec = si; mStep = n; mNext = s.t + n * sp; }
  function mTick(t) {
    if (!AU.running()) return;
    if (mSec < 0) mReset(t);
    var guard = 0;
    while (mNext < t + 0.3 && guard++ < 48) {
      var si = secIndex(mNext);
      if (si !== mSec) { mSec = si; mStep = 0; mNext = SECTIONS[si].t; }
      var s = SECTIONS[mSec], at = AU.now() + Math.max(0, mNext - t);
      if (mNext >= t - 0.05) beat(s, mStep, at, mNext);
      mStep++; mNext = s.t + mStep * 30 / s.bpm;
    }
  }

  // ------------------------------------------------------------------ title / exits
  var titleShown = false, enterShown = false, exited = false;
  function titleOn(on) { titleShown = on; cls(ui.title, 'on', on); }
  function enterOn(on) { enterShown = on; cls(ui.enter, 'on', on); }
  function markWatched() { try { window.localStorage && localStorage.setItem('abs_trailer_watched', 'true'); } catch (e) {} }
  function exit(reason) {
    if (exited) return;
    exited = true;
    markWatched();
    playing = false;
    try { if (AU.ctx && AU.master) AU.master.gain.setTargetAtTime(0.0001, AU.now(), 0.15); } catch (e) {}
    sty(ui.fade, 'transition', 'opacity .45s'); sty(ui.fade, 'opacity', '1');
    setTimeout(function () { try { if (Bridge && Bridge.done) Bridge.done(reason); } catch (e) {} }, 480);
  }

  // ------------------------------------------------------------------ playback state + controls
  var Tp = 0, playing = true, lastT = 0, wall = 0, shotIdx = -1, errors = 0, frames = 0, seekedFlag = true;
  var barTimer = 0;
  function fmt(s) { s = Math.max(0, Math.floor(s)); return Math.floor(s / 60) + ':' + ('0' + (s % 60)).slice(-2); }
  function showBar() { cls(ui.bar, 'on', true); barTimer = 3.6; }
  function seek(t) {
    Tp = Math.max(0, Math.min(DUR, t));
    lastT = Tp; seekedFlag = true;
    fx.clear(); clearHud(); impactAge = 9; shakeAmp = 0; flashA = 0;
    titleOn(Tp >= 292.4); enterOn(Tp >= 294);
    mSec = -1;
  }
  var ACTS = [0, 60, 135, 225, 270, 292.4];
  function skip() {
    for (var i = 0; i < ACTS.length; i++) if (ACTS[i] > Tp + 1) { seek(ACTS[i]); return; }
    seek(292.4);
  }
  function setPlaying(p) { if (p && !playing) mSec = -1; playing = p; if (ui.pp) ui.pp.textContent = p ? '❚❚' : '▶'; if (p) AU.unlock(); }
  function on(el, evn, f) { if (el && el.addEventListener) el.addEventListener(evn, f); }
  on(ui.later, 'click', function (e) { e.stopPropagation && e.stopPropagation(); exit(REPLAY ? 'close' : 'later'); });
  on(ui.enter, 'click', function (e) { e.stopPropagation && e.stopPropagation(); exit('enter'); });
  on(ui.pp, 'click', function (e) { e.stopPropagation && e.stopPropagation(); setPlaying(!playing); showBar(); });
  on(ui.skip, 'click', function (e) { e.stopPropagation && e.stopPropagation(); skip(); showBar(); });
  on(ui.snd, 'click', function (e) { e.stopPropagation && e.stopPropagation(); AU.unlock(); sty(ui.snd, 'display', 'none'); });
  on(ui.scrub, 'input', function () { seek(parseFloat(ui.scrub.value) || 0); showBar(); });
  on(ui.bar, 'pointerdown', function (e) { e.stopPropagation && e.stopPropagation(); showBar(); });
  on(document, 'pointerdown', function () { AU.unlock(); showBar(); });
  on(document, 'visibilitychange', function () { if (document.hidden) { wasPlaying = playing; setPlaying(false); try { AU.ctx && AU.ctx.suspend(); } catch (e) {} } else { try { AU.ctx && AU.ctx.resume(); } catch (e) {} if (wasPlaying) setPlaying(true); } });
  var wasPlaying = true;
  if (ui.later) ui.later.textContent = REPLAY ? '✕ Close' : 'Watch Later ›';
  window.addEventListener && window.addEventListener('resize', function () {
    W = window.innerWidth || W; Hh = window.innerHeight || Hh;
    camera.aspect = W / Hh; camera.updateProjectionMatrix();
    if (renderer) renderer.setSize(W, Hh, false);
    if (linesCv) { linesCv.width = Math.floor(W * 0.75); linesCv.height = Math.floor(Hh * 0.75); }
  });
  if (linesCv) { linesCv.width = Math.floor(W * 0.75); linesCv.height = Math.floor(Hh * 0.75); }

  // ------------------------------------------------------------------ frame
  function drawLines(amount, t) {
    if (!lctx) return;
    var w = linesCv.width, h = linesCv.height;
    lctx.clearRect(0, 0, w, h);
    if (amount <= 0.02) return;
    var cx = w / 2, cy = h / 2, R = Math.hypot(w, h) / 2, n = Math.floor(30 + amount * 60), tick = Math.floor(t * 24);
    lctx.fillStyle = 'rgba(255,255,255,' + (0.35 + amount * 0.45).toFixed(3) + ')';
    for (var i = 0; i < n; i++) {
      var a = H(i * 7.3 + tick * 0.37) * PI * 2, r0 = R * (0.45 + H(i + tick) * 0.3 * (1 - amount * 0.5)), wdt = 0.004 + H(i * 3 + tick) * 0.012;
      lctx.beginPath();
      lctx.moveTo(cx + Math.cos(a - wdt) * R * 1.1, cy + Math.sin(a - wdt) * R * 1.1);
      lctx.lineTo(cx + Math.cos(a) * r0, cy + Math.sin(a) * r0);
      lctx.lineTo(cx + Math.cos(a + wdt) * R * 1.1, cy + Math.sin(a + wdt) * R * 1.1);
      lctx.fill();
    }
  }
  var lastFilter = '';
  function applyImpact(dt) {
    impactAge += dt;
    var f = '';
    if (impactAge < 0.065) f = 'grayscale(1) contrast(8) invert(1)';
    else if (impactAge < 0.13) f = 'grayscale(1) contrast(6)';
    else if (impactLevel > 1 && impactAge < 0.19) f = 'grayscale(1) contrast(8) invert(1)';
    if (f !== lastFilter) { sty(canvas, 'filter', f || 'none'); lastFilter = f; }
  }
  function frame(dt) {
    wall += dt;
    if (playing && !exited) Tp = Math.min(DUR, Tp + dt);
    var t = Tp;
    // events (only when advancing normally)
    if (!seekedFlag && t > lastT && t - lastT < 0.5) {
      for (var i = 0; i < EVENTS.length; i++) {
        var e = EVENTS[i];
        if (e.t > lastT && e.t <= t) { try { e.fn(AU.now() + Math.max(0, e.t - t)); } catch (err) { errors++; log('event ' + e.t + ': ' + err); } }
      }
    }
    seekedFlag = false;
    lastT = t;
    // shot
    var si = 0;
    for (i = 0; i < SHOTS.length; i++) if (t >= SHOTS[i].t0) si = i;
    shotIdx = si;
    var sh = SHOTS[si];
    hideAll();
    envAt(t, wall);
    var lt = t - sh.t0, k = cl(lt / (sh.t1 - sh.t0));
    sh.fn(lt, k, t >= DUR - 0.001 ? DUR + wall : t);
    // shadows follow
    for (i = 0; i < ACTORS.length; i++) {
      var a = ACTORS[i];
      a.shadow.visible = a.root.visible && a.kind !== 'guardian';
      if (a.shadow.visible) {
        var px = a.root.position.x, pz = a.root.position.z, g = gs(px, pz), hgt = Math.max(0, a.root.position.y - g);
        a.shadow.position.set(px, g + 0.04, pz);
        var sc = (a.kind === 'dragon' ? 3.2 : a.kind === 'warden' || a.kind === 'golem' ? 0.9 : 0.55) / (1 + hgt * 0.15);
        a.shadow.scale.set(sc, sc, sc);
      }
    }
    // camera never clips into the dunes
    var cg = gs(camera.position.x, camera.position.z) + 0.4;
    if (camera.position.y < cg) camera.position.y = cg;
    // camera finish: shake + roll
    shakeAmp *= Math.exp(-dt * 5);
    flashA *= Math.exp(-dt * 9);
    var sx = (H(wall * 61) - 0.5) * shakeAmp * 0.6, sy = (H(wall * 47 + 3) - 0.5) * shakeAmp * 0.6;
    camera.position.x += sx; camera.position.y += sy;
    camera.lookAt(look);
    if (camRoll) camera.rotateZ(camRoll);
    camera.aspect = W / Hh;
    // portrait phones: widen the vertical FOV so the horizontal framing still holds the action
    if (camera.aspect < 16 / 9) { var fz = Math.min(2.1, Math.sqrt((16 / 9) / camera.aspect)); camera.fov = 2 * Math.atan(Math.tan(camera.fov * PI / 360) * fz) * 180 / PI; }
    camera.updateProjectionMatrix();
    updateSand(wall);
    fx.update(Math.min(dt, 0.05));
    // HUD
    if (cardTimer > 0 && (cardTimer -= dt) <= 0) cls(ui.card, 'on', false);
    if (capTimer > 0 && (capTimer -= dt) <= 0) cls(ui.cap, 'on', false);
    if (cmdTimer > 0) {
      cmdAge += dt;
      if (ui.cmd) ui.cmd.textContent = cmdText.slice(0, Math.floor(cmdAge * 28)) + (Math.floor(wall * 3) % 2 ? '▌' : '');
      if ((cmdTimer -= dt) <= 0) cls(ui.cmd, 'on', false);
    }
    if (barTimer > 0 && (barTimer -= dt) <= 0) cls(ui.bar, 'on', false);
    if (frames % 6 === 0) {
      if (ui.time) ui.time.textContent = fmt(t) + ' / 5:00';
      if (ui.scrub && document.activeElement !== ui.scrub) { ui.scrub.value = String(t.toFixed(1)); if (ui.scrub.style && ui.scrub.style.setProperty) ui.scrub.style.setProperty('--p', (t / DUR * 100).toFixed(2) + '%'); }
      sty(ui.snd, 'display', AU.ctx && !AU.running() && playing ? 'block' : 'none');
    }
    sty(ui.fade, 'opacity', exited ? '1' : String(Math.max(0, Math.min(1, fadeV)).toFixed(3)));
    sty(ui.flash, 'opacity', String(Math.min(1, flashA).toFixed(3)));
    cls(document.body, 'nolb', !lbOn);
    drawLines(Math.max(SL, slBurst), wall);
    applyImpact(dt);
    if (playing) mTick(t);
    frames++;
  }
  var lastNow = 0, slowFrames = 0, fastFrames = 0, raf = window.requestAnimationFrame || function (f) { return setTimeout(function () { f(Date.now()); }, 16); };
  function loop(now) {
    var dt = lastNow ? Math.min(0.1, Math.max(0, (now - lastNow) / 1000)) : 1 / 60;
    lastNow = now;
    try { frame(dt); } catch (err) { errors++; if (errors < 20) log('frame: ' + (err && err.stack || err)); }
    if (renderer) {
      try { renderer.render(scene, camera); } catch (err) { errors++; if (errors < 20) log('render: ' + err); }
      // adaptive resolution: keep 60 fps on mid-range phones
      if (dt > 0.024) { slowFrames++; fastFrames = 0; } else { fastFrames++; slowFrames = Math.max(0, slowFrames - 1); }
      if (slowFrames > 45 && pr > 0.85) { pr = Math.max(0.85, pr - 0.25); renderer.setPixelRatio(pr); renderer.setSize(W, Hh, false); slowFrames = 0; }
      else if (fastFrames > 600 && pr < Math.min(window.devicePixelRatio || 1, 1.75) - 0.01) { pr = Math.min(pr + 0.25, Math.min(window.devicePixelRatio || 1, 1.75)); renderer.setPixelRatio(pr); renderer.setSize(W, Hh, false); fastFrames = 0; }
    }
    raf(loop);
  }
  AU.init();
  AU.unlock();
  raf(loop);

  // ------------------------------------------------------------------ public API (Kotlin + tests)
  window.Trailer = {
    seek: seek, play: function () { setPlaying(true); }, pause: function () { setPlaying(false); }, skip: skip,
    exit: exit,
    state: function () {
      var p = camera.position;
      return { t: Tp, shot: SHOTS[shotIdx] ? SHOTS[shotIdx].name : null, shotIdx: shotIdx, shots: SHOTS.length, events: EVENTS.length, errors: errors, frames: frames,
        cam: [p.x, p.y, p.z], fov: camera.fov, playing: playing, title: titleShown, enter: enterShown, exited: exited, fx: fx.count() };
    },
    shots: function () { return SHOTS.map(function (s) { return [s.t0, s.t1, s.name]; }); },
    _frame: frame,
    _dbg: { ground: gs, actors: A, camera: camera, look: look }
  };
  try { if (Bridge && Bridge.ready) Bridge.ready(); } catch (e) {}
})();
