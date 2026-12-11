/*
 * VoxKit — shared anime-cel voxel toolkit for the ABSOLUTION trailer + AR Mob Battle.
 *  · Toon materials (3-step ramp) + global warm rim light (shader hook, auto-disabled on GPU error)
 *  · Inverted-hull black ink outlines on every voxel box
 *  · Character builders: Player (diamond armour + enchanted sword), Warden, Skeleton, Sunglasses
 *    Creeper, Iron Golem, Allay, Ender Dragon, Herobrine, Entity 303, Mojang Command-Block Guardian
 *  · Pooled voxel FX (bursts, sparks) and a procedural Web Audio synth (drums, clangs, thunder,
 *    sonic booms, dragon roars…). Zero external media: everything is generated in code.
 */
(function () {
  'use strict';
  var T = window.THREE;
  var VK = window.VoxKit = {};
  var rand = Math.random;

  // ------------------------------------------------------------------ materials
  VK.rim = { value: new T.Color(1.0, 0.55, 0.22) };
  VK.rimOff = false;
  VK.ink = 0.035;
  var toonMats = [], matCache = {}, grad = null;

  function gradient() {
    if (grad) return grad;
    var d = new Uint8Array([78, 78, 78, 255, 168, 168, 168, 255, 255, 255, 255, 255]);
    grad = new T.DataTexture(d, 3, 1, T.RGBAFormat);
    grad.minFilter = T.NearestFilter; grad.magFilter = T.NearestFilter; grad.generateMipmaps = false;
    grad.needsUpdate = true;
    return grad;
  }
  function rimHook(m) {
    m.onBeforeCompile = function (sh) {
      if (VK.rimOff) return;
      sh.uniforms.uRim = VK.rim;
      sh.fragmentShader = sh.fragmentShader
        .replace('#define TOON', '#define TOON\nuniform vec3 uRim;')
        .replace('#include <aomap_fragment>',
          '#include <aomap_fragment>\n\tfloat vkRim = 1.0 - clamp(dot(normal, normalize(vViewPosition)), 0.0, 1.0);\n\ttotalEmissiveRadiance += uRim * (vkRim * vkRim * vkRim);');
    };
    m.customProgramCacheKey = function () { return VK.rimOff ? 'vk-plain' : 'vk-rim'; };
  }
  /** Called from renderer.debug.onShaderError: drop the rim hook, keep rendering plain toon. */
  VK.disableRim = function () {
    if (VK.rimOff) return;
    VK.rimOff = true;
    toonMats.forEach(function (m) { m.needsUpdate = true; });
  };
  /** Toon material. opts: {emissive, ei (intensity), glow (unlit), opacity, map, add (additive)} */
  VK.mat = function (color, opts) {
    opts = opts || {};
    var key = color + '|' + (opts.emissive || '') + '|' + (opts.ei || '') + '|' + (opts.glow ? 1 : 0) + '|' + (opts.opacity || 1) + '|' + (opts.add ? 1 : 0) + '|' + (opts.map ? opts.map.uuid : '');
    if (!opts.unique && matCache[key]) return matCache[key];
    var m;
    if (opts.glow) {
      m = new T.MeshBasicMaterial({ color: color, toneMapped: false, map: opts.map || null });
      if (opts.opacity < 1 || opts.add) { m.transparent = true; m.opacity = opts.opacity || 1; m.depthWrite = false; }
      if (opts.add) m.blending = T.AdditiveBlending;
    } else {
      m = new T.MeshToonMaterial({ color: color, gradientMap: gradient(), map: opts.map || null });
      if (opts.emissive != null) { m.emissive = new T.Color(opts.emissive); m.emissiveIntensity = opts.ei || 1; }
      if (opts.opacity < 1) { m.transparent = true; m.opacity = opts.opacity; }
      rimHook(m);
      toonMats.push(m);
    }
    if (!opts.unique) matCache[key] = m;
    return m;
  };
  var inkMat = new T.MeshBasicMaterial({ color: 0x050308, side: T.BackSide });
  VK.inkMat = inkMat;
  var geoCache = {};
  function boxGeo(w, h, d) {
    var k = w.toFixed(3) + 'x' + h.toFixed(3) + 'x' + d.toFixed(3);
    return geoCache[k] || (geoCache[k] = new T.BoxGeometry(w, h, d));
  }
  VK.boxGeo = boxGeo;

  /** Voxel box with black ink outline. Returns the mesh (outline is its child). */
  VK.box = function (w, h, d, mat, x, y, z, noInk) {
    var m = new T.Mesh(boxGeo(w, h, d), mat);
    m.position.set(x || 0, y || 0, z || 0);
    if (!noInk && !(mat.isMeshBasicMaterial && mat.transparent)) {
      var k = VK.ink * 2;
      var o = new T.Mesh(boxGeo(w + k, h + k, d + k), inkMat);
      o.raycast = function () {};
      m.add(o);
    }
    return m;
  };
  /** Limb: pivot group at (x,y,z); box hangs below the pivot. */
  VK.limb = function (parent, w, h, d, mat, x, y, z) {
    var g = new T.Group();
    g.position.set(x, y, z);
    g.add(VK.box(w, h, d, mat, 0, -h / 2, 0));
    parent.add(g);
    return g;
  };

  function canvasTex(w, h, draw) {
    var c = document.createElement('canvas');
    c.width = w; c.height = h;
    var g = c.getContext('2d');
    if (g) draw(g, w, h);
    var t = new T.CanvasTexture(c);
    t.magFilter = T.NearestFilter; t.minFilter = T.NearestFilter; t.generateMipmaps = false;
    t.colorSpace = T.SRGBColorSpace;
    return t;
  }
  VK.canvasTex = canvasTex;

  // ------------------------------------------------------------------ characters
  function face(head, s, eyeMat, pupilMat, y, w) {
    var ex = (w || 0.11) * s;
    head.add(VK.box(0.09 * s, 0.06 * s, 0.02 * s, eyeMat, -ex, y * s, 0.231 * s, true));
    head.add(VK.box(0.09 * s, 0.06 * s, 0.02 * s, eyeMat, ex, y * s, 0.231 * s, true));
    if (pupilMat) {
      head.add(VK.box(0.045 * s, 0.06 * s, 0.022 * s, pupilMat, -ex + 0.022 * s, y * s, 0.236 * s, true));
      head.add(VK.box(0.045 * s, 0.06 * s, 0.022 * s, pupilMat, ex - 0.022 * s, y * s, 0.236 * s, true));
    }
  }

  /**
   * Hinged jaw for talking rigs (AudioJawSyncEngine drives a.jaw.rotation.x 0 → 0.55 rad).
   * The pivot sits mid-head so a positive rotation swings the chin DOWN; a dark mouth plate behind it
   * only shows while the jaw is open.
   */
  function addJaw(a, s, color, opt) {
    opt = opt || {};
    var w = (opt.w || 0.3) * s, y = (opt.y || 0.1) * s, z = (opt.z || 0.231) * s;
    a.head.add(VK.box(w * 0.86, 0.075 * s, 0.012 * s, VK.mat(opt.inner || 0x14060c), 0, y - 0.005 * s, z + 0.002 * s, true));
    a.jaw = new T.Group(); a.jaw.position.set(0, y + 0.03 * s, 0); a.head.add(a.jaw);
    a.jawPlate = VK.box(w, 0.075 * s, 0.03 * s, VK.mat(color), 0, -0.065 * s, z + 0.012 * s, true);
    a.jaw.add(a.jawPlate);
    return a.jaw;
  }
  VK.addJaw = addJaw;

  /** Generic blocky humanoid (1.95 tall at s=1). Front = +Z. */
  function humanoid(o) {
    var s = o.s || 1;
    var root = new T.Group(), body = new T.Group();
    root.add(body);
    var a = { root: root, body: body, kind: o.kind, s: s, h: 1.95 * s };
    a.lL = VK.limb(body, 0.24 * s, 0.75 * s, 0.24 * s, VK.mat(o.pants), -0.12 * s, 0.75 * s, 0);
    a.rL = VK.limb(body, 0.24 * s, 0.75 * s, 0.24 * s, VK.mat(o.pants), 0.12 * s, 0.75 * s, 0);
    if (o.shoes) {
      a.lL.add(VK.box(0.25 * s, 0.14 * s, 0.25 * s, VK.mat(o.shoes), 0, -0.68 * s, 0, true));
      a.rL.add(VK.box(0.25 * s, 0.14 * s, 0.25 * s, VK.mat(o.shoes), 0, -0.68 * s, 0, true));
    }
    a.torso = VK.box(0.48 * s, 0.72 * s, 0.26 * s, VK.mat(o.shirt), 0, 1.11 * s, 0);
    body.add(a.torso);
    a.lA = VK.limb(body, 0.22 * s, 0.72 * s, 0.22 * s, VK.mat(o.sleeve || o.shirt), -0.36 * s, 1.45 * s, 0);
    a.rA = VK.limb(body, 0.22 * s, 0.72 * s, 0.22 * s, VK.mat(o.sleeve || o.shirt), 0.36 * s, 1.45 * s, 0);
    if (o.hand) {
      a.lA.add(VK.box(0.221 * s, 0.2 * s, 0.221 * s, VK.mat(o.hand), 0, -0.62 * s, 0, true));
      a.rA.add(VK.box(0.221 * s, 0.2 * s, 0.221 * s, VK.mat(o.hand), 0, -0.62 * s, 0, true));
    }
    a.head = new T.Group();
    a.head.position.y = 1.47 * s;
    body.add(a.head);
    a.headBox = VK.box(0.46 * s, 0.46 * s, 0.46 * s, VK.mat(o.skin), 0, 0.23 * s, 0);
    a.head.add(a.headBox);
    if (o.hair) a.head.add(VK.box(0.47 * s, 0.13 * s, 0.47 * s, VK.mat(o.hair), 0, 0.41 * s, 0, true));
    if (o.jaw !== false) addJaw(a, s, o.jawColor || o.skin);
    return a;
  }
  /** Hand anchor: things held in the hand of an arm limb (points forward when the arm hangs). */
  function handAnchor(arm, s) {
    var g = new T.Group();
    g.position.set(0, -0.64 * s, 0.02 * s);
    g.rotation.x = Math.PI / 2;
    arm.add(g);
    return g;
  }

  VK.hand = handAnchor;
  VK.humanoid = humanoid;
  VK.face = face;

  VK.player = function (s) {
    s = s || 1;
    var dia = 0x45E6E0, diaD = 0x1C9C9F;
    var a = humanoid({ kind: 'player', s: s, skin: 0xC8946E, hair: 0x4A2F1B, shirt: dia, sleeve: dia, pants: diaD, shoes: dia, hand: 0xC8946E });
    face(a.head, s, VK.mat(0xffffff), VK.mat(0x3B4CC0), 0.22, 0.1);
    // diamond helmet ring + chest plate highlight
    a.head.add(VK.box(0.5 * s, 0.14 * s, 0.5 * s, VK.mat(dia, { emissive: 0x0b5555, ei: 0.6 }), 0, 0.42 * s, 0));
    a.head.add(VK.box(0.5 * s, 0.3 * s, 0.08 * s, VK.mat(dia), 0, 0.3 * s, -0.22 * s, true));
    a.torso.add(VK.box(0.3 * s, 0.22 * s, 0.03 * s, VK.mat(0xA9FFFB, { emissive: 0x2EF2E2, ei: 0.4 }), 0, 0.12 * s, 0.14 * s, true));
    // enchanted sword
    var hand = handAnchor(a.rA, s);
    var sw = new T.Group();
    hand.add(sw);
    sw.add(VK.box(0.06 * s, 0.22 * s, 0.06 * s, VK.mat(0x5A3A1E), 0, 0, 0));
    sw.add(VK.box(0.34 * s, 0.06 * s, 0.08 * s, VK.mat(0x2EF2E2, { glow: true }), 0, 0.12 * s, 0));
    a.bladeMat = VK.mat(0x9FFFFF, { emissive: 0x8A5BFF, ei: 1.2, unique: true });
    a.blade = VK.box(0.1 * s, 0.95 * s, 0.05 * s, a.bladeMat, 0, 0.62 * s, 0);
    sw.add(a.blade);
    a.bladeGlow = new T.Mesh(boxGeo(0.26 * s, 1.1 * s, 0.2 * s), VK.mat(0xB57BFF, { glow: true, add: true, opacity: 0.35, unique: true }));
    a.bladeGlow.position.y = 0.62 * s;
    sw.add(a.bladeGlow);
    a.sword = sw;
    a.tip = new T.Object3D(); a.tip.position.y = 1.1 * s; sw.add(a.tip);
    return a;
  };

  VK.herobrine = function (s) {
    s = s || 1;
    var a = humanoid({ kind: 'herobrine', s: s, skin: 0xB98A6A, hair: 0x3B2A1E, shirt: 0x2CB5C4, pants: 0x3A3FA8, shoes: 0x5a5a5a, hand: 0xB98A6A });
    a.eyeMat = VK.mat(0xffffff, { glow: true });
    a.head.add(VK.box(0.13 * s, 0.07 * s, 0.02 * s, a.eyeMat, -0.11 * s, 0.22 * s, 0.232 * s, true));
    a.head.add(VK.box(0.13 * s, 0.07 * s, 0.02 * s, a.eyeMat, 0.11 * s, 0.22 * s, 0.232 * s, true));
    a.eyeHalo = new T.Mesh(boxGeo(0.5 * s, 0.16 * s, 0.05 * s), VK.mat(0xE8FBFF, { glow: true, add: true, opacity: 0.5 }));
    a.eyeHalo.position.set(0, 0.22 * s, 0.25 * s);
    a.head.add(a.eyeHalo);
    a.aura = new T.Group();
    a.root.add(a.aura);
    a.auraBolts = [];
    var bm = VK.mat(0xCFF6FF, { glow: true, add: true, opacity: 0.9 });
    for (var i = 0; i < 18; i++) {
      var b = new T.Mesh(boxGeo(0.035 * s, 0.32 * s, 0.035 * s), bm);
      a.aura.add(b);
      a.auraBolts.push(b);
    }
    return a;
  };
  /** Crackling lightning aura (deterministic per tick so scrubbing looks stable). */
  VK.crackle = function (a, t, power) {
    var tick = Math.floor(t * 14);
    var s = a.s;
    for (var i = 0; i < a.auraBolts.length; i++) {
      var b = a.auraBolts[i];
      var r = hash(tick * 31 + i * 7);
      b.visible = power > 0 && r < 0.35 + power * 0.5;
      if (!b.visible) continue;
      var ang = hash(tick + i * 13) * Math.PI * 2, rad = (0.45 + hash(i * 3 + tick) * 0.35) * s;
      b.position.set(Math.cos(ang) * rad, (0.2 + hash(i + tick * 5) * 1.8) * s, Math.sin(ang) * rad);
      b.rotation.set(hash(i * 11 + tick) * 3, ang, hash(i * 17 + tick) * 3);
      b.scale.y = 0.6 + power * 1.4;
    }
  };

  VK.entity303 = function (s) {
    s = s || 1;
    var a = humanoid({ kind: 'e303', s: s, skin: 0x2a2226, shirt: 0x17151c, sleeve: 0xEDEDED, pants: 0x121016, shoes: 0x0a0a0a, hand: 0x2a2226 });
    // white hood around the head, open at the front
    var hood = VK.mat(0xF2F2F2);
    a.head.add(VK.box(0.54 * s, 0.1 * s, 0.56 * s, hood, 0, 0.5 * s, 0));
    a.head.add(VK.box(0.08 * s, 0.52 * s, 0.56 * s, hood, -0.27 * s, 0.24 * s, 0));
    a.head.add(VK.box(0.08 * s, 0.52 * s, 0.56 * s, hood, 0.27 * s, 0.24 * s, 0));
    a.head.add(VK.box(0.54 * s, 0.52 * s, 0.08 * s, hood, 0, 0.24 * s, -0.25 * s));
    a.torso.add(VK.box(0.5 * s, 0.24 * s, 0.28 * s, hood, 0, 0.3 * s, 0, true));
    a.eyeMat = VK.mat(0xFF1A2E, { glow: true });
    a.head.add(VK.box(0.1 * s, 0.06 * s, 0.02 * s, a.eyeMat, -0.1 * s, 0.22 * s, 0.232 * s, true));
    a.head.add(VK.box(0.1 * s, 0.06 * s, 0.02 * s, a.eyeMat, 0.1 * s, 0.22 * s, 0.232 * s, true));
    a.blades = [];
    [a.lA, a.rA].forEach(function (arm) {
      var h = handAnchor(arm, s);
      var g = new T.Group();
      h.add(g);
      g.add(VK.box(0.07 * s, 0.2 * s, 0.07 * s, VK.mat(0x222222), 0, 0, 0));
      var bl = VK.box(0.07 * s, 1.15 * s, 0.03 * s, VK.mat(0xFF2442, { glow: true }), 0, 0.68 * s, 0);
      g.add(bl);
      var gl = new T.Mesh(boxGeo(0.24 * s, 1.3 * s, 0.16 * s), VK.mat(0xFF0030, { glow: true, add: true, opacity: 0.4 }));
      gl.position.y = 0.68 * s;
      g.add(gl);
      a.blades.push(g);
    });
    return a;
  };

  /** MAGIN-X — the cyber-overlord referee: obsidian suit, violet trims, cyan visor, holo halo. */
  VK.maginx = function (s) {
    s = s || 1;
    var a = humanoid({ kind: 'magin', s: s, skin: 0x1a1022, hair: 0x0c0612, shirt: 0x120a1c, sleeve: 0x2a1240, pants: 0x0d0814, shoes: 0x3a1a5a, hand: 0x22122e, jawColor: 0x1a1022 });
    a.visorMat = VK.mat(0x2EF2FF, { glow: true, unique: true });
    a.head.add(VK.box(0.48 * s, 0.09 * s, 0.03 * s, a.visorMat, 0, 0.24 * s, 0.235 * s, true));
    a.trimMat = VK.mat(0xB04DFF, { glow: true, unique: true });
    a.torso.add(VK.box(0.06 * s, 0.6 * s, 0.03 * s, a.trimMat, 0, 0, 0.14 * s, true));
    a.torso.add(VK.box(0.5 * s, 0.05 * s, 0.28 * s, a.trimMat, 0, 0.3 * s, 0, true));
    [-1, 1].forEach(function (k) { a.torso.add(VK.box(0.2 * s, 0.1 * s, 0.3 * s, VK.mat(0x2a1240), k * 0.3 * s, 0.34 * s, 0)); });
    a.halo = new T.Group(); a.halo.position.y = 0.62 * s; a.head.add(a.halo);
    a.haloMat = VK.mat(0xFF2E9A, { glow: true, add: true, opacity: 0.85, unique: true });
    for (var i = 0; i < 12; i++) {
      var ang = i / 12 * Math.PI * 2, b = new T.Mesh(boxGeo(0.09 * s, 0.03 * s, 0.03 * s), a.haloMat);
      b.position.set(Math.cos(ang) * 0.26 * s, 0, Math.sin(ang) * 0.26 * s); b.rotation.y = -ang; a.halo.add(b);
    }
    a.glowMats = [a.visorMat, a.trimMat, a.haloMat];
    return a;
  };

  VK.skeleton = function (s) {
    s = s || 1;
    var bone = VK.mat(0xD9D9D4), dark = VK.mat(0x8E8E88);
    var root = new T.Group(), body = new T.Group();
    root.add(body);
    var a = { root: root, body: body, kind: 'skeleton', s: s, h: 1.95 * s };
    a.lL = VK.limb(body, 0.11 * s, 0.75 * s, 0.11 * s, bone, -0.12 * s, 0.75 * s, 0);
    a.rL = VK.limb(body, 0.11 * s, 0.75 * s, 0.11 * s, bone, 0.12 * s, 0.75 * s, 0);
    a.torso = new T.Group();
    body.add(a.torso);
    a.torso.add(VK.box(0.09 * s, 0.72 * s, 0.09 * s, bone, 0, 1.11 * s, 0));
    for (var i = 0; i < 3; i++) a.torso.add(VK.box(0.44 * s, 0.06 * s, 0.18 * s, i ? bone : dark, 0, (1.36 - i * 0.14) * s, 0));
    a.torso.add(VK.box(0.4 * s, 0.1 * s, 0.14 * s, bone, 0, 0.8 * s, 0));
    a.lA = VK.limb(body, 0.11 * s, 0.72 * s, 0.11 * s, bone, -0.3 * s, 1.45 * s, 0);
    a.rA = VK.limb(body, 0.11 * s, 0.72 * s, 0.11 * s, bone, 0.3 * s, 1.45 * s, 0);
    a.head = new T.Group(); a.head.position.y = 1.47 * s; body.add(a.head);
    a.head.add(VK.box(0.46 * s, 0.46 * s, 0.46 * s, VK.mat(0xE3E3DD), 0, 0.23 * s, 0));
    var sock = VK.mat(0x1a1a1a);
    a.head.add(VK.box(0.12 * s, 0.1 * s, 0.02 * s, sock, -0.11 * s, 0.24 * s, 0.232 * s, true));
    a.head.add(VK.box(0.12 * s, 0.1 * s, 0.02 * s, sock, 0.11 * s, 0.24 * s, 0.232 * s, true));
    a.head.add(VK.box(0.3 * s, 0.05 * s, 0.02 * s, sock, 0, 0.08 * s, 0.232 * s, true));
    a.eyeMat = VK.mat(0x9ff6ff, { glow: true, unique: true });
    a.head.add(VK.box(0.04 * s, 0.04 * s, 0.025 * s, a.eyeMat, -0.11 * s, 0.24 * s, 0.236 * s, true));
    a.head.add(VK.box(0.04 * s, 0.04 * s, 0.025 * s, a.eyeMat, 0.11 * s, 0.24 * s, 0.236 * s, true));
    // bow in the left hand
    var h = handAnchor(a.lA, s);
    var bow = new T.Group(); h.add(bow); bow.rotation.z = Math.PI / 2;
    var wood = VK.mat(0x7A4E26);
    bow.add(VK.box(0.06 * s, 0.4 * s, 0.06 * s, wood, 0, 0, 0.0));
    var up = VK.box(0.06 * s, 0.34 * s, 0.06 * s, wood, 0, 0.32 * s, -0.08 * s); up.rotation.x = 0.5; bow.add(up);
    var dn = VK.box(0.06 * s, 0.34 * s, 0.06 * s, wood, 0, -0.32 * s, -0.08 * s); dn.rotation.x = -0.5; bow.add(dn);
    bow.add(VK.box(0.012 * s, 0.9 * s, 0.012 * s, VK.mat(0xEEEEEE, { glow: true }), 0, 0, -0.2 * s, true));
    a.bow = bow;
    if (!a.jaw) addJaw(a, s, 0xD9D9D9, { w: 0.28, y: 0.09, inner: 0x0c0c0c });
    return a;
  };

  VK.creeper = function (s) {
    s = s || 1;
    var tex = canvasTex(8, 8, function (g) {
      var cs = ['#3DAA36', '#58C84C', '#2E8A2A', '#74D663', '#46B83A'];
      for (var y = 0; y < 8; y++) for (var x = 0; x < 8; x++) { g.fillStyle = cs[(x * 7 + y * 13 + x * y) % 5]; g.fillRect(x, y, 1, 1); }
    });
    var skin = VK.mat(0xffffff, { map: tex });
    var root = new T.Group(), body = new T.Group();
    root.add(body);
    var a = { root: root, body: body, kind: 'creeper', s: s, h: 1.7 * s, skinMat: skin };
    a.legs = [];
    [[-0.13, 0.13], [0.13, 0.13], [-0.13, -0.13], [0.13, -0.13]].forEach(function (p) {
      a.legs.push(VK.limb(body, 0.22 * s, 0.34 * s, 0.22 * s, skin, p[0] * s, 0.34 * s, p[1] * s));
    });
    a.torso = VK.box(0.46 * s, 0.82 * s, 0.26 * s, skin, 0, 0.75 * s, 0);
    body.add(a.torso);
    a.head = new T.Group(); a.head.position.y = 1.16 * s; body.add(a.head);
    a.head.add(VK.box(0.5 * s, 0.5 * s, 0.5 * s, skin, 0, 0.25 * s, 0));
    var blk = VK.mat(0x111111);
    a.head.add(VK.box(0.12 * s, 0.1 * s, 0.02 * s, blk, 0, 0.17 * s, 0.252 * s, true));
    a.head.add(VK.box(0.22 * s, 0.1 * s, 0.02 * s, blk, 0, 0.09 * s, 0.252 * s, true));
    // sunglasses
    a.shades = new T.Group();
    a.shades.position.set(0, 0.31 * s, 0.27 * s);
    a.head.add(a.shades);
    a.shades.add(VK.box(0.54 * s, 0.05 * s, 0.03 * s, blk, 0, 0.05 * s, 0));
    a.shades.add(VK.box(0.2 * s, 0.13 * s, 0.03 * s, blk, -0.13 * s, -0.02 * s, 0));
    a.shades.add(VK.box(0.2 * s, 0.13 * s, 0.03 * s, blk, 0.13 * s, -0.02 * s, 0));
    a.glint = VK.box(0.05 * s, 0.05 * s, 0.035 * s, VK.mat(0xffffff, { glow: true }), -0.18 * s, 0.02 * s, 0.005 * s, true);
    a.shades.add(a.glint);
    a.chargeAura = new T.Mesh(boxGeo(0.8 * s, 1.9 * s, 0.6 * s), VK.mat(0x6FD8FF, { glow: true, add: true, opacity: 0.25, unique: true }));
    a.chargeAura.position.y = 0.85 * s; a.chargeAura.visible = false;
    root.add(a.chargeAura);
    return a;
  };

  VK.warden = function (s) {
    s = s || 1;
    var dk = VK.mat(0x0D3640), md = VK.mat(0x15535E), glow = VK.mat(0x3FF2F0, { glow: true, unique: true });
    var root = new T.Group(), body = new T.Group();
    root.add(body);
    var a = { root: root, body: body, kind: 'warden', s: s, h: 2.9 * s, glowMat: glow };
    a.lL = VK.limb(body, 0.36 * s, 0.9 * s, 0.36 * s, dk, -0.24 * s, 0.9 * s, 0);
    a.rL = VK.limb(body, 0.36 * s, 0.9 * s, 0.36 * s, dk, 0.24 * s, 0.9 * s, 0);
    a.torso = new T.Group(); body.add(a.torso); a.torso.position.y = 0.9 * s;
    a.torso.add(VK.box(1.0 * s, 1.15 * s, 0.6 * s, dk, 0, 0.58 * s, 0));
    a.ribs = [];
    for (var i = 0; i < 3; i++) {
      var r = VK.box(0.62 * s, 0.07 * s, 0.03 * s, glow, 0, (0.62 + i * 0.16) * s, 0.31 * s, true);
      a.torso.add(r); a.ribs.push(r);
    }
    a.core = VK.box(0.22 * s, 0.22 * s, 0.04 * s, glow, 0, 0.5 * s, 0.32 * s, true);
    a.torso.add(a.core);
    a.lA = VK.limb(a.torso, 0.32 * s, 1.15 * s, 0.32 * s, md, -0.67 * s, 1.08 * s, 0);
    a.rA = VK.limb(a.torso, 0.32 * s, 1.15 * s, 0.32 * s, md, 0.67 * s, 1.08 * s, 0);
    a.head = new T.Group(); a.head.position.y = 1.15 * s; a.torso.add(a.head);
    a.head.add(VK.box(0.8 * s, 0.6 * s, 0.6 * s, md, 0, 0.36 * s, 0));
    a.jaw = new T.Group(); a.jaw.position.set(0, 0.1 * s, 0.05 * s); a.head.add(a.jaw);
    a.jaw.add(VK.box(0.7 * s, 0.14 * s, 0.5 * s, dk, 0, -0.04 * s, 0.02 * s));
    a.jaw.add(VK.box(0.5 * s, 0.05 * s, 0.05 * s, glow, 0, 0.0, 0.28 * s, true));
    a.tL = new T.Group(); a.tL.position.set(-0.42 * s, 0.58 * s, 0); a.head.add(a.tL);
    a.tR = new T.Group(); a.tR.position.set(0.42 * s, 0.58 * s, 0); a.head.add(a.tR);
    a.tL.add(VK.box(0.42 * s, 0.32 * s, 0.08 * s, glow, -0.2 * s, 0.14 * s, 0));
    a.tR.add(VK.box(0.42 * s, 0.32 * s, 0.08 * s, glow, 0.2 * s, 0.14 * s, 0));
    a.mouth = new T.Object3D(); a.mouth.position.set(0, 0.2 * s, 0.4 * s); a.head.add(a.mouth);
    return a;
  };

  VK.golem = function (s) {
    s = s || 1;
    var iron = VK.mat(0xD9D2C3), vine = VK.mat(0x3E8A2E), dark = VK.mat(0x9B9284);
    var root = new T.Group(), body = new T.Group();
    root.add(body);
    var a = { root: root, body: body, kind: 'golem', s: s, h: 2.7 * s };
    a.lL = VK.limb(body, 0.34 * s, 0.9 * s, 0.32 * s, iron, -0.24 * s, 0.9 * s, 0);
    a.rL = VK.limb(body, 0.34 * s, 0.9 * s, 0.32 * s, iron, 0.24 * s, 0.9 * s, 0);
    a.torso = VK.box(1.1 * s, 0.9 * s, 0.6 * s, iron, 0, 1.4 * s, 0);
    body.add(a.torso);
    a.torso.add(VK.box(0.7 * s, 0.25 * s, 0.4 * s, dark, 0, -0.55 * s, 0));
    a.torso.add(VK.box(0.12 * s, 0.7 * s, 0.03 * s, vine, -0.3 * s, 0.05 * s, 0.31 * s, true));
    a.torso.add(VK.box(0.4 * s, 0.1 * s, 0.03 * s, vine, 0.15 * s, 0.25 * s, 0.31 * s, true));
    a.lA = VK.limb(body, 0.3 * s, 1.4 * s, 0.3 * s, iron, -0.7 * s, 1.8 * s, 0);
    a.rA = VK.limb(body, 0.3 * s, 1.4 * s, 0.3 * s, iron, 0.7 * s, 1.8 * s, 0);
    a.head = new T.Group(); a.head.position.y = 1.85 * s; body.add(a.head);
    a.head.add(VK.box(0.5 * s, 0.6 * s, 0.5 * s, iron, 0, 0.3 * s, 0));
    a.head.add(VK.box(0.12 * s, 0.24 * s, 0.12 * s, dark, 0, 0.18 * s, 0.3 * s, true));
    a.head.add(VK.box(0.42 * s, 0.07 * s, 0.03 * s, dark, 0, 0.44 * s, 0.26 * s, true));
    face(a.head, s, VK.mat(0x8a0000, { glow: true }), null, 0.36, 0.12);
    var h = handAnchor(a.lA, s);
    var poppy = new T.Group(); h.add(poppy); poppy.position.y = 0.0;
    poppy.add(VK.box(0.03 * s, 0.2 * s, 0.03 * s, vine, 0, 0.1 * s, 0, true));
    poppy.add(VK.box(0.12 * s, 0.08 * s, 0.12 * s, VK.mat(0xE0262E), 0, 0.22 * s, 0));
    a.poppy = poppy;
    return a;
  };

  VK.allay = function (s) {
    s = s || 1;
    var blue = VK.mat(0x6FD8FF, { emissive: 0x1f6f9a, ei: 0.8 }), wing = VK.mat(0xE6FBFF, { glow: true, add: true, opacity: 0.55 });
    var root = new T.Group(), body = new T.Group();
    root.add(body);
    var a = { root: root, body: body, kind: 'allay', s: s, h: 0.8 * s };
    body.add(VK.box(0.22 * s, 0.3 * s, 0.16 * s, blue, 0, 0.3 * s, 0));
    a.head = new T.Group(); a.head.position.y = 0.46 * s; body.add(a.head);
    a.head.add(VK.box(0.3 * s, 0.3 * s, 0.3 * s, blue, 0, 0.12 * s, 0));
    face(a.head, s * 0.66, VK.mat(0xffffff, { glow: true }), null, 0.2, 0.09);
    a.wl = new T.Group(); a.wl.position.set(-0.08 * s, 0.4 * s, -0.09 * s); body.add(a.wl);
    a.wr = new T.Group(); a.wr.position.set(0.08 * s, 0.4 * s, -0.09 * s); body.add(a.wr);
    a.wl.add(new T.Mesh(boxGeo(0.36 * s, 0.26 * s, 0.01 * s), wing)); a.wl.children[0].position.x = -0.18 * s;
    a.wr.add(new T.Mesh(boxGeo(0.36 * s, 0.26 * s, 0.01 * s), wing)); a.wr.children[0].position.x = 0.18 * s;
    a.halo = new T.Mesh(new T.SphereGeometry(0.45 * s, 10, 8), VK.mat(0x9FE8FF, { glow: true, add: true, opacity: 0.18 }));
    a.halo.position.y = 0.4 * s; root.add(a.halo);
    return a;
  };

  VK.dragon = function (s) {
    s = s || 1;
    var blk = VK.mat(0x17141C), dk = VK.mat(0x26222E), eye = VK.mat(0xD15CFF, { glow: true });
    var root = new T.Group(), body = new T.Group();
    root.add(body);
    var a = { root: root, body: body, kind: 'dragon', s: s, h: 1.6 * s };
    body.add(VK.box(1.1 * s, 0.9 * s, 2.6 * s, blk, 0, 0, 0));
    for (var i = 0; i < 4; i++) body.add(VK.box(0.14 * s, 0.24 * s, 0.24 * s, dk, 0, 0.55 * s, (-0.9 + i * 0.6) * s, true));
    a.neck = [];
    var prev = body, z0 = 1.3 * s;
    for (i = 0; i < 5; i++) {
      var n = new T.Group(); n.position.set(0, i ? 0 : 0.15 * s, i ? 0.42 * s : z0);
      n.add(VK.box(0.42 * s, 0.42 * s, 0.46 * s, blk, 0, 0, 0.2 * s));
      n.add(VK.box(0.1 * s, 0.14 * s, 0.14 * s, dk, 0, 0.27 * s, 0.2 * s, true));
      prev.add(n); a.neck.push(n); prev = n;
    }
    a.head = new T.Group(); a.head.position.set(0, 0.05 * s, 0.5 * s); prev.add(a.head);
    a.head.add(VK.box(0.7 * s, 0.45 * s, 0.75 * s, blk, 0, 0.05 * s, 0.25 * s));
    a.head.add(VK.box(0.42 * s, 0.24 * s, 0.5 * s, blk, 0, 0.0, 0.8 * s));
    a.head.add(VK.box(0.16 * s, 0.07 * s, 0.03 * s, eye, -0.22 * s, 0.15 * s, 0.63 * s, true));
    a.head.add(VK.box(0.16 * s, 0.07 * s, 0.03 * s, eye, 0.22 * s, 0.15 * s, 0.63 * s, true));
    a.head.add(VK.box(0.08 * s, 0.2 * s, 0.14 * s, dk, -0.22 * s, 0.36 * s, 0.05 * s, true));
    a.head.add(VK.box(0.08 * s, 0.2 * s, 0.14 * s, dk, 0.22 * s, 0.36 * s, 0.05 * s, true));
    a.jaw = new T.Group(); a.jaw.position.set(0, -0.12 * s, 0.55 * s); a.head.add(a.jaw);
    a.jaw.add(VK.box(0.4 * s, 0.1 * s, 0.6 * s, dk, 0, -0.03 * s, 0.25 * s));
    a.mouth = new T.Object3D(); a.mouth.position.set(0, -0.05 * s, 1.1 * s); a.head.add(a.mouth);
    a.tail = [];
    prev = body;
    for (i = 0; i < 9; i++) {
      var tg = new T.Group(); tg.position.set(0, i ? 0 : 0.05 * s, i ? -0.4 * s : -1.3 * s);
      var w = (0.4 - i * 0.025) * s;
      tg.add(VK.box(w, w, 0.42 * s, blk, 0, 0, -0.2 * s));
      if (i % 2 === 0) tg.add(VK.box(0.08 * s, 0.14 * s, 0.14 * s, dk, 0, w / 2 + 0.06 * s, -0.2 * s, true));
      prev.add(tg); a.tail.push(tg); prev = tg;
    }
    function wing(side) {
      var g = new T.Group(); g.position.set(side * 0.5 * s, 0.35 * s, 0.3 * s); body.add(g);
      g.add(VK.box(1.9 * s, 0.1 * s, 0.3 * s, blk, side * 0.95 * s, 0, 0));
      g.add(VK.box(1.9 * s, 0.03 * s, 1.5 * s, dk, side * 0.95 * s, 0, -0.85 * s));
      var tip = new T.Group(); tip.position.x = side * 1.9 * s; g.add(tip);
      tip.add(VK.box(1.8 * s, 0.08 * s, 0.24 * s, blk, side * 0.9 * s, 0, 0));
      tip.add(VK.box(1.8 * s, 0.03 * s, 1.3 * s, dk, side * 0.9 * s, 0, -0.75 * s));
      g.tip = tip;
      return g;
    }
    a.wL = wing(-1); a.wR = wing(1);
    a.legs = [];
    [[-0.45, 0.8], [0.45, 0.8], [-0.45, -0.8], [0.45, -0.8]].forEach(function (p) {
      a.legs.push(VK.limb(body, 0.24 * s, 0.6 * s, 0.24 * s, blk, p[0] * s, -0.3 * s, p[1] * s));
    });
    return a;
  };

  var cmdTex = null;
  function commandTex() {
    if (cmdTex) return cmdTex;
    cmdTex = canvasTex(16, 16, function (g) {
      for (var y = 0; y < 16; y++) for (var x = 0; x < 16; x++) {
        var edge = x === 0 || y === 0 || x === 15 || y === 15;
        g.fillStyle = edge ? '#5C2A12' : ((x + y * 3) % 7 === 0 ? '#E07A2A' : ((x * y) % 5 === 0 ? '#C4561E' : '#B9481A'));
        g.fillRect(x, y, 1, 1);
      }
      g.fillStyle = '#2b2b2b'; g.fillRect(4, 4, 8, 8);
      g.fillStyle = '#FFD24A';
      [[5, 6], [6, 7], [7, 8], [6, 9], [5, 10]].forEach(function (p) { g.fillRect(p[0], p[1] - 2, 1, 1); });
      g.fillRect(8, 8, 3, 1);
      g.fillStyle = '#FFE9A0'; g.fillRect(1, 1, 2, 1); g.fillRect(13, 14, 2, 1);
    });
    return cmdTex;
  }
  VK.guardian = function (s) {
    s = s || 1;
    var root = new T.Group(), body = new T.Group();
    root.add(body);
    var a = { root: root, body: body, kind: 'guardian', s: s, h: 1.8 * s };
    a.cube = VK.box(1.4 * s, 1.4 * s, 1.4 * s, VK.mat(0xffffff, { map: commandTex(), emissive: 0x7a2a00, ei: 0.7 }), 0, 0, 0);
    body.add(a.cube);
    a.eye = VK.box(0.36 * s, 0.2 * s, 0.03 * s, VK.mat(0xFFE14A, { glow: true }), 0, 0.1 * s, 0.72 * s, true);
    a.cube.add(a.eye);
    a.ring = new T.Mesh(new T.TorusGeometry(1.25 * s, 0.07 * s, 6, 28), VK.mat(0xFFC93C, { glow: true }));
    a.ring.rotation.x = Math.PI / 2; body.add(a.ring);
    a.ring2 = new T.Mesh(new T.TorusGeometry(1.05 * s, 0.05 * s, 6, 24), VK.mat(0xFF5A2A, { glow: true }));
    body.add(a.ring2);
    a.halo = new T.Mesh(new T.SphereGeometry(1.5 * s, 12, 10), VK.mat(0xFFB040, { glow: true, add: true, opacity: 0.16 }));
    body.add(a.halo);
    a.mouth = new T.Object3D(); a.mouth.position.set(0, 0, 0.8 * s); body.add(a.mouth);
    return a;
  };

  // ------------------------------------------------------------------ poses
  var P = VK.pose = {};
  P.reset = function (a) {
    ['lA', 'rA', 'lL', 'rL', 'head', 'body', 'jaw', 'torso'].forEach(function (k) { if (a[k] && a[k].rotation) a[k].rotation.set(0, 0, 0); });
    a.body.position.set(0, 0, 0);
    if (a.legs) a.legs.forEach(function (l) { l.rotation.set(0, 0, 0); });
  };
  P.idle = function (a, t) {
    var b = Math.sin(t * 2.2);
    a.body.position.y = b * 0.015 * a.s;
    if (a.lA) { a.lA.rotation.z = -0.06 - b * 0.03; a.rA.rotation.z = 0.06 + b * 0.03; }
    if (a.head) a.head.rotation.y = Math.sin(t * 0.7) * 0.12;
  };
  P.walk = function (a, t, amp, speed) {
    var ph = t * (speed || 8), sw = Math.sin(ph) * (amp == null ? 0.7 : amp);
    if (a.lL) { a.lL.rotation.x = sw; a.rL.rotation.x = -sw; }
    if (a.lA) { a.lA.rotation.x = -sw * 0.8; a.rA.rotation.x = sw * 0.8; }
    if (a.legs) a.legs.forEach(function (l, i) { l.rotation.x = (i === 0 || i === 3 ? 1 : -1) * sw * 0.8; });
    a.body.position.y = Math.abs(Math.cos(ph)) * 0.06 * a.s;
  };
  P.run = function (a, t) {
    P.walk(a, t, 1.1, 14);
    a.body.rotation.x = 0.22;
  };
  /** Sword swing k: 0 = wound up overhead, 1 = follow-through low. */
  P.swing = function (a, k) {
    if (!a.rA) return;
    var e = k < 0.25 ? k / 0.25 * 0.15 : 0.15 + (1 - Math.pow(1 - (k - 0.25) / 0.75, 3)) * 0.85;
    a.rA.rotation.x = -2.9 + e * 3.4;
    a.rA.rotation.z = 0.3 - e * 0.5;
    a.body.rotation.y = 0.5 - e * 0.9;
    a.body.rotation.x = e * 0.25;
  };
  P.guard = function (a) {
    if (!a.rA) return;
    a.rA.rotation.x = -1.2; a.rA.rotation.z = 0.3;
    a.lA.rotation.x = -0.6; a.lA.rotation.z = -0.3;
  };
  P.aim = function (a, k) { // skeleton draws the bow toward +Z
    if (!a.rA) return;
    a.lA.rotation.x = -1.5; a.lA.rotation.y = 0.1;
    a.rA.rotation.x = -1.5; a.rA.rotation.y = -0.5 + k * 0.3;
    a.rA.position.z = -0.1 * k * a.s;
  };
  P.flap = function (d, t, amp) {
    var f = Math.sin(t) * (amp || 0.7);
    d.wL.rotation.z = f; d.wR.rotation.z = -f;
    d.wL.tip.rotation.z = f * 0.7; d.wR.tip.rotation.z = -f * 0.7;
    d.body.position.y = -f * 0.25 * d.s;
  };
  P.serpent = function (d, t, roar) {
    for (var i = 0; i < d.neck.length; i++) { d.neck[i].rotation.x = Math.sin(t * 1.6 - i * 0.5) * 0.08 - (roar || 0) * 0.12; d.neck[i].rotation.y = Math.sin(t * 1.1 - i * 0.6) * 0.06; }
    for (i = 0; i < d.tail.length; i++) { d.tail[i].rotation.y = Math.sin(t * 2.2 - i * 0.55) * 0.16; d.tail[i].rotation.x = Math.sin(t * 1.4 - i * 0.4) * 0.05; }
    d.jaw.rotation.x = (roar || 0) * 0.65;
  };

  // ------------------------------------------------------------------ helpers
  function hash(n) { var x = Math.sin(n * 127.1 + 311.7) * 43758.5453; return x - Math.floor(x); }
  VK.hash = hash;
  VK.ease = {
    io: function (t) { t = clamp01(t); return t < 0.5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2; },
    out: function (t) { t = clamp01(t); return 1 - Math.pow(1 - t, 3); },
    in: function (t) { t = clamp01(t); return t * t * t; },
    back: function (t) { t = clamp01(t); var c = 1.70158; return 1 + (c + 1) * Math.pow(t - 1, 3) + c * Math.pow(t - 1, 2); }
  };
  function clamp01(t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
  VK.clamp01 = clamp01;
  VK.lerp = function (a, b, t) { return a + (b - a) * t; };
  /** Orient a unit-height mesh (along +Y) to span from a → b. */
  var _up = new T.Vector3(0, 1, 0), _d = new T.Vector3();
  VK.span = function (mesh, a, b, thick) {
    _d.subVectors(b, a);
    var len = _d.length() || 0.0001;
    mesh.position.copy(a).addScaledVector(_d, 0.5);
    mesh.quaternion.setFromUnitVectors(_up, _d.multiplyScalar(1 / len));
    mesh.scale.set(thick || 1, len, thick || 1);
    return mesh;
  };
  VK.boltGeo = new T.BoxGeometry(1, 1, 1);
  /** Jagged lightning: positions an array of unit boxes from a → b (seeded for stable scrubbing). */
  var _p = new T.Vector3(), _q = new T.Vector3();
  VK.bolt = function (segs, a, b, seed, jag, thick) {
    var n = segs.length;
    _p.copy(a);
    for (var i = 0; i < n; i++) {
      var t = (i + 1) / n;
      _q.lerpVectors(a, b, t);
      if (i < n - 1) {
        _q.x += (hash(seed + i * 3.1) - 0.5) * jag;
        _q.z += (hash(seed + i * 5.7) - 0.5) * jag;
        _q.y += (hash(seed + i * 7.3) - 0.5) * jag * 0.3;
      }
      VK.span(segs[i], _p, _q, thick);
      segs[i].visible = true;
      _p.copy(_q);
    }
  };

  // ------------------------------------------------------------------ pooled voxel FX
  VK.Fx = function (scene, max) {
    max = max || 700;
    var geo = new T.BoxGeometry(1, 1, 1);
    var mat = new T.MeshBasicMaterial({ toneMapped: false });
    var im = new T.InstancedMesh(geo, mat, max);
    im.instanceMatrix.setUsage(T.DynamicDrawUsage);
    im.frustumCulled = false;
    var col = new T.Color();
    for (var i = 0; i < max; i++) im.setColorAt(i, col.set(0xffffff));
    scene.add(im);
    var ps = [], m4 = new T.Matrix4(), q = new T.Quaternion(), e = new T.Euler(), v = new T.Vector3(), sc = new T.Vector3();
    var fx = { mesh: im, gravity: -9 };
    fx.burst = function (pos, colors, n, speed, life, size, opts) {
      opts = opts || {};
      for (var i = 0; i < n; i++) {
        if (ps.length >= max) ps.shift();
        var th = rand() * Math.PI * 2, ph = opts.flat ? (rand() - 0.5) * 0.4 : Math.acos(2 * rand() - 1);
        var sp = speed * (0.35 + rand() * 0.65);
        var d = opts.dir;
        var vx = Math.sin(ph) * Math.cos(th) * sp, vy = Math.cos(ph) * sp * (opts.flat ? 0.2 : 1) + (opts.up || 0), vz = Math.sin(ph) * Math.sin(th) * sp;
        if (d) { vx = vx * 0.35 + d.x * speed; vy = vy * 0.35 + d.y * speed; vz = vz * 0.35 + d.z * speed; }
        ps.push({ x: pos.x, y: pos.y, z: pos.z, vx: vx, vy: vy, vz: vz, life: life * (0.6 + rand() * 0.6), age: 0,
          s: size * (0.6 + rand() * 0.8), c: colors[(rand() * colors.length) | 0], rx: rand() * 6, ry: rand() * 6, g: opts.g == null ? 1 : opts.g, drag: opts.drag || 0.6 });
      }
    };
    fx.update = function (dt) {
      var n = 0;
      for (var i = ps.length - 1; i >= 0; i--) {
        var p = ps[i];
        p.age += dt;
        if (p.age >= p.life) { ps.splice(i, 1); continue; }
      }
      for (i = 0; i < ps.length && n < max; i++) {
        p = ps[i];
        p.vy += fx.gravity * p.g * dt;
        var dr = Math.exp(-p.drag * dt);
        p.vx *= dr; p.vz *= dr;
        p.x += p.vx * dt; p.y += p.vy * dt; p.z += p.vz * dt;
        if (fx.floor && p.y < fx.floor(p.x, p.z)) { p.y = fx.floor(p.x, p.z); p.vy *= -0.3; p.vx *= 0.6; p.vz *= 0.6; }
        var k = 1 - p.age / p.life, s = p.s * (k < 0.3 ? k / 0.3 : 1);
        e.set(p.rx + p.age * 4, p.ry + p.age * 3, 0);
        q.setFromEuler(e);
        m4.compose(v.set(p.x, p.y, p.z), q, sc.set(s, s, s));
        im.setMatrixAt(n, m4);
        im.setColorAt(n, col.set(p.c));
        n++;
      }
      im.count = n;
      im.instanceMatrix.needsUpdate = true;
      if (im.instanceColor) im.instanceColor.needsUpdate = true;
    };
    fx.clear = function () { ps.length = 0; im.count = 0; };
    fx.count = function () { return ps.length; };
    return fx;
  };

  // ------------------------------------------------------------------ procedural audio
  VK.Audio = function () {
    var A = { ctx: null, on: true, master: null, nb: null };
    function ctx() {
      if (A.ctx) return A.ctx;
      var C = window.AudioContext || window.webkitAudioContext;
      if (!C) return null;
      try {
        A.ctx = new C();
        var comp = A.ctx.createDynamicsCompressor();
        comp.threshold.value = -12; comp.knee.value = 18; comp.ratio.value = 5; comp.attack.value = 0.004; comp.release.value = 0.2;
        A.master = A.ctx.createGain(); A.master.gain.value = 0.8;
        A.master.connect(comp); comp.connect(A.ctx.destination);
        var len = A.ctx.sampleRate * 2, buf = A.ctx.createBuffer(1, len, A.ctx.sampleRate), d = buf.getChannelData(0);
        for (var i = 0; i < len; i++) d[i] = Math.random() * 2 - 1;
        A.nb = buf;
      } catch (e) { A.ctx = null; }
      return A.ctx;
    }
    A.init = ctx;
    A.unlock = function () { var c = ctx(); if (c && c.state !== 'running' && c.resume) c.resume(); };
    A.running = function () { return !!(A.ctx && A.ctx.state === 'running'); };
    A.now = function () { var c = ctx(); return c ? c.currentTime : 0; };
    function env(g, at, a, peak, d, sus) {
      g.gain.setValueAtTime(0.0001, at);
      g.gain.linearRampToValueAtTime(peak, at + a);
      g.gain.exponentialRampToValueAtTime(Math.max(0.0001, sus || 0.0001), at + a + d);
    }
    /** Oscillator voice. o: {f, f2, type, vol, dur, at, a, det, lp, q, vib} */
    A.tone = function (o) {
      var c = ctx(); if (!c || !A.on) return;
      var at = Math.max(c.currentTime, o.at || c.currentTime), dur = o.dur || 0.3;
      var os = c.createOscillator(), g = c.createGain();
      os.type = o.type || 'sine';
      os.frequency.setValueAtTime(o.f, at);
      if (o.f2) os.frequency.exponentialRampToValueAtTime(Math.max(1, o.f2), at + dur);
      if (o.det) os.detune.value = o.det;
      var node = os;
      if (o.lp) { var f = c.createBiquadFilter(); f.type = 'lowpass'; f.frequency.value = o.lp; f.Q.value = o.q || 0.8; os.connect(f); node = f; }
      if (o.vib) { var l = c.createOscillator(), lg = c.createGain(); l.frequency.value = o.vib; lg.gain.value = o.vibAmt || 12; l.connect(lg); lg.connect(os.frequency); l.start(at); l.stop(at + dur + 0.1); }
      node.connect(g); g.connect(o.out || A.master);
      env(g, at, o.a || 0.005, o.vol || 0.2, dur);
      os.start(at); os.stop(at + dur + 0.05);
    };
    /** Filtered noise. o: {dur, vol, at, type, f, f2, q, a} */
    A.noise = function (o) {
      var c = ctx(); if (!c || !A.on) return;
      var at = Math.max(c.currentTime, o.at || c.currentTime), dur = o.dur || 0.3;
      var s = c.createBufferSource(); s.buffer = A.nb; s.loop = true;
      var f = c.createBiquadFilter(); f.type = o.type || 'lowpass'; f.frequency.setValueAtTime(o.f || 1200, at); f.Q.value = o.q || 0.7;
      if (o.f2) f.frequency.exponentialRampToValueAtTime(Math.max(20, o.f2), at + dur);
      var g = c.createGain();
      s.connect(f); f.connect(g); g.connect(o.out || A.master);
      env(g, at, o.a || 0.004, o.vol || 0.2, dur);
      s.start(at, Math.random() * 1.5); s.stop(at + dur + 0.05);
    };
    // ---- drums
    A.kick = function (at, v) { A.tone({ f: 150, f2: 42, dur: 0.32, vol: 0.9 * (v || 1), at: at, type: 'sine' }); A.noise({ dur: 0.02, vol: 0.2 * (v || 1), f: 3000, at: at }); };
    A.taiko = function (at, v) { A.tone({ f: 95, f2: 48, dur: 0.6, vol: 0.85 * (v || 1), at: at }); A.noise({ dur: 0.18, vol: 0.32 * (v || 1), f: 600, f2: 120, at: at }); };
    A.snare = function (at, v) { A.noise({ dur: 0.18, vol: 0.45 * (v || 1), type: 'highpass', f: 1500, at: at }); A.tone({ f: 220, f2: 140, dur: 0.1, vol: 0.25 * (v || 1), at: at, type: 'triangle' }); };
    A.tom = function (at, f, v) { A.tone({ f: f || 140, f2: (f || 140) * 0.55, dur: 0.35, vol: 0.55 * (v || 1), at: at }); };
    A.hat = function (at, v) { A.noise({ dur: 0.04, vol: 0.12 * (v || 1), type: 'highpass', f: 7000, at: at }); };
    A.shaker = function (at, v) { A.noise({ dur: 0.07, vol: 0.07 * (v || 1), type: 'bandpass', f: 5200, q: 1.5, at: at, a: 0.02 }); };
    A.heart = function (at, v) { A.tone({ f: 70, f2: 40, dur: 0.18, vol: 0.7 * (v || 1), at: at }); A.tone({ f: 62, f2: 38, dur: 0.22, vol: 0.55 * (v || 1), at: at + 0.22 }); };
    // ---- melodic
    A.pluck = function (at, f, v) { A.tone({ f: f, dur: 0.45, vol: 0.13 * (v || 1), at: at, type: 'sawtooth', lp: 1800, q: 4 }); A.tone({ f: f * 2, dur: 0.2, vol: 0.04 * (v || 1), at: at, type: 'triangle' }); };
    A.bass = function (at, f, dur, v) { A.tone({ f: f, dur: dur || 0.3, vol: 0.32 * (v || 1), at: at, type: 'sawtooth', lp: 380, q: 3 }); A.tone({ f: f / 2, dur: dur || 0.3, vol: 0.22 * (v || 1), at: at }); };
    A.pad = function (at, fs, dur, v, bright) {
      fs.forEach(function (f) {
        [-9, 9].forEach(function (d) { A.tone({ f: f, dur: dur, vol: 0.045 * (v || 1), at: at, a: Math.min(1.2, dur * 0.35), type: 'sawtooth', det: d, lp: bright || 900, q: 0.6 }); });
      });
    };
    A.brass = function (at, fs, dur, v) { fs.forEach(function (f) { A.tone({ f: f, dur: dur || 0.4, vol: 0.09 * (v || 1), at: at, a: 0.02, type: 'sawtooth', lp: 1400, q: 2, det: 5 }); }); };
    A.choir = function (at, fs, dur, v) { fs.forEach(function (f, i) { A.tone({ f: f, dur: dur, vol: 0.05 * (v || 1), at: at, a: dur * 0.4, type: 'triangle', vib: 5 + i * 0.3, vibAmt: f * 0.012 }); A.tone({ f: f * 2, dur: dur, vol: 0.015 * (v || 1), at: at, a: dur * 0.5, type: 'sine', vib: 5.5 }); }); };
    A.bell = function (at, f, v) { [1, 2.76, 5.4].forEach(function (m, i) { A.tone({ f: f * m, dur: 1.4 / (i + 1), vol: 0.08 * (v || 1) / (i + 1), at: at }); }); };
    // ---- SFX
    A.clang = function (at, v) {
      v = v || 1;
      [1, 2.41, 3.88, 5.6, 7.1].forEach(function (m, i) { A.tone({ f: 520 * m * (0.97 + Math.random() * 0.06), dur: 0.9 / (1 + i * 0.5), vol: 0.13 * v / (1 + i * 0.4), at: at, type: i ? 'sine' : 'triangle' }); });
      A.noise({ dur: 0.06, vol: 0.5 * v, type: 'highpass', f: 2500, at: at });
    };
    A.thunder = function (at, v) {
      v = v || 1;
      A.noise({ dur: 0.12, vol: 0.7 * v, type: 'highpass', f: 1800, at: at });
      A.noise({ dur: 3.2, vol: 0.75 * v, f: 420, f2: 60, at: (at || 0) + 0.05, a: 0.06 });
      A.noise({ dur: 1.6, vol: 0.4 * v, type: 'bandpass', f: 180, q: 0.8, at: (at || 0) + 0.3, a: 0.2 });
      A.tone({ f: 48, f2: 30, dur: 2.4, vol: 0.5 * v, at: at });
    };
    A.zap = function (at, v) { A.noise({ dur: 0.25, vol: 0.4 * (v || 1), type: 'bandpass', f: 3500, f2: 900, q: 3, at: at }); A.tone({ f: 1400, f2: 180, dur: 0.22, vol: 0.12 * (v || 1), at: at, type: 'square' }); };
    A.sonic = function (at, v) {
      v = v || 1;
      A.tone({ f: 900, f2: 60, dur: 0.9, vol: 0.32 * v, at: at, type: 'sawtooth', lp: 2400 });
      A.tone({ f: 55, f2: 28, dur: 1.4, vol: 0.9 * v, at: at });
      A.noise({ dur: 1.0, vol: 0.5 * v, type: 'bandpass', f: 1400, f2: 200, q: 1.2, at: at });
    };
    A.charge = function (at, dur, v) { A.tone({ f: 80, f2: 600, dur: dur || 1, vol: 0.18 * (v || 1), at: at, type: 'sawtooth', lp: 1200, a: (dur || 1) * 0.8 }); A.noise({ dur: dur || 1, vol: 0.12 * (v || 1), type: 'bandpass', f: 400, f2: 4000, q: 2, at: at, a: (dur || 1) * 0.8 }); };
    A.roar = function (at, v) {
      v = v || 1;
      A.tone({ f: 190, f2: 70, dur: 1.6, vol: 0.4 * v, at: at, type: 'sawtooth', lp: 900, q: 6, vib: 13, vibAmt: 25, a: 0.08 });
      A.tone({ f: 120, f2: 55, dur: 1.7, vol: 0.3 * v, at: at, type: 'square', lp: 500, vib: 9, vibAmt: 14, a: 0.1 });
      A.noise({ dur: 1.5, vol: 0.35 * v, type: 'bandpass', f: 700, f2: 300, q: 2.5, at: at, a: 0.1 });
    };
    A.boom = function (at, v) {
      v = v || 1;
      A.tone({ f: 120, f2: 30, dur: 1.2, vol: 1.0 * v, at: at });
      A.noise({ dur: 1.4, vol: 0.85 * v, f: 2000, f2: 80, at: at });
      A.noise({ dur: 0.08, vol: 0.6 * v, type: 'highpass', f: 1200, at: at });
    };
    A.whoosh = function (at, v, up) { A.noise({ dur: 0.45, vol: 0.3 * (v || 1), type: 'bandpass', f: up ? 400 : 2400, f2: up ? 3000 : 300, q: 1.6, at: at, a: 0.15 }); };
    A.twang = function (at, v) { A.tone({ f: 260, f2: 120, dur: 0.25, vol: 0.25 * (v || 1), at: at, type: 'triangle' }); A.noise({ dur: 0.12, vol: 0.2 * (v || 1), type: 'bandpass', f: 2600, f2: 900, q: 3, at: at }); };
    A.thunk = function (at, v) { A.tone({ f: 300, f2: 90, dur: 0.12, vol: 0.3 * (v || 1), at: at, type: 'square', lp: 900 }); A.noise({ dur: 0.05, vol: 0.25 * (v || 1), f: 1500, at: at }); };
    A.beam = function (at, dur, v) {
      v = v || 1;
      A.tone({ f: 70, dur: dur, vol: 0.4 * v, at: at, type: 'sawtooth', lp: 500, vib: 22, vibAmt: 10, a: 0.05 });
      A.tone({ f: 420, f2: 260, dur: dur, vol: 0.12 * v, at: at, type: 'square', lp: 1600, vib: 30, vibAmt: 40, a: 0.05 });
      A.noise({ dur: dur, vol: 0.25 * v, type: 'bandpass', f: 900, q: 1, at: at, a: 0.05 });
    };
    A.glitch = function (at, v) { for (var i = 0; i < 6; i++) A.tone({ f: 200 + Math.random() * 1800, dur: 0.05, vol: 0.12 * (v || 1), at: (at || A.now()) + i * 0.045, type: 'square' }); };
    A.fuse = function (at, dur, v) { A.noise({ dur: dur || 1, vol: 0.18 * (v || 1), type: 'highpass', f: 4000, at: at, a: 0.05 }); };
    A.pop = function (at, v) { A.tone({ f: 900, f2: 1800, dur: 0.08, vol: 0.15 * (v || 1), at: at, type: 'triangle' }); };
    A.ding = function (at, v) { A.tone({ f: 1320, dur: 0.35, vol: 0.18 * (v || 1), at: at, type: 'triangle' }); A.tone({ f: 1980, dur: 0.25, vol: 0.08 * (v || 1), at: (at || 0) + 0.04 }); };
    A.shutter = function (at) { A.noise({ dur: 0.05, vol: 0.4, type: 'highpass', f: 3000, at: at }); A.noise({ dur: 0.07, vol: 0.3, type: 'highpass', f: 2200, at: (at || A.now()) + 0.09 }); };
    A.wind = function (at, dur, v) { A.noise({ dur: dur, vol: 0.12 * (v || 1), type: 'bandpass', f: 500, f2: 900, q: 0.6, at: at, a: dur * 0.4 }); };
    A.rise = function (at, dur, v) { A.noise({ dur: dur, vol: 0.25 * (v || 1), type: 'bandpass', f: 300, f2: 6000, q: 1.2, at: at, a: dur * 0.9 }); A.tone({ f: 110, f2: 880, dur: dur, vol: 0.1 * (v || 1), at: at, type: 'sawtooth', lp: 2500, a: dur * 0.9 }); };
    A.slash = function (at, v) { A.noise({ dur: 0.18, vol: 0.38 * (v || 1), type: 'bandpass', f: 5000, f2: 900, q: 2, at: at, a: 0.01 }); };
    return A;
  };

  // ------------------------------------------------------------------ text sprite
  VK.textSprite = function (text, color, px, stroke) {
    var c = document.createElement('canvas');
    var g = c.getContext('2d');
    px = px || 64;
    c.width = 512; c.height = 128;
    if (g) {
      g.font = '900 ' + px + 'px Impact, "Arial Black", sans-serif';
      g.textAlign = 'center'; g.textBaseline = 'middle';
      g.lineWidth = 10; g.strokeStyle = stroke || '#000';
      g.strokeText(text, 256, 64);
      g.fillStyle = color || '#fff';
      g.fillText(text, 256, 64);
    }
    var t = new T.CanvasTexture(c);
    t.colorSpace = T.SRGBColorSpace;
    var sp = new T.Sprite(new T.SpriteMaterial({ map: t, transparent: true, depthTest: false, depthWrite: false, toneMapped: false }));
    sp.scale.set(2, 0.5, 1);
    sp.renderOrder = 999;
    return sp;
  };
})();
