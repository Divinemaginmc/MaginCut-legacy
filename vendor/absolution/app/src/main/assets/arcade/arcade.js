/*
 * Absolution — ⚔️ Battle Arcade. Seven 60fps <canvas> mini-games that run live between phones
 * (Kotlin relays every message over Supabase Realtime Broadcast + the chat's MQTT side channel),
 * against MAGIN-X bots, or pass-and-play on one phone.
 *
 * Kotlin → JS:  Arcade.boot(cfg) · Arcade.net(msg) · Arcade.result(res)
 * JS → Kotlin:  ArcadeBridge.send(json) · result(json) · haptic(kind) · exit() · ready() · log(msg)
 *
 * The match host is the referee: it runs authoritative physics for the 1v1 action games
 * (Air Hockey, Beam Clash), resolves reflex/trivia rounds and announces the winner. Games that are
 * fair to simulate locally (Arena, Flappy) share a seed so every phone sees the same hazards.
 */
(function () {
  'use strict';

  // ================================================================== bridge
  var B = window.ArcadeBridge || {
    send: function () {}, result: function (j) { console.log('RESULT', j); }, haptic: function () {},
    exit: function () { console.log('EXIT'); }, ready: function () {}, log: function (m) { console.log(m); }
  };
  function log(m) { try { B.log(String(m)); } catch (e) {} }

  // ================================================================== utils
  var PI = Math.PI, TAU = PI * 2;
  function clamp(v, a, b) { return v < a ? a : (v > b ? b : v); }
  function lerp(a, b, t) { return a + (b - a) * t; }
  function now() { return performance.now(); }
  function rand(a, b) { return a + Math.random() * (b - a); }
  function pick(a) { return a[(Math.random() * a.length) | 0]; }
  function dist(ax, ay, bx, by) { var dx = ax - bx, dy = ay - by; return Math.sqrt(dx * dx + dy * dy); }
  function mulberry(seed) {
    var a = (seed >>> 0) || 1;
    return function () { a |= 0; a = a + 0x6D2B79F5 | 0; var t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; };
  }
  var E = {
    out: function (t) { return 1 - Math.pow(1 - t, 3); },
    inOut: function (t) { return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2; },
    back: function (t) { var c1 = 1.9, c3 = c1 + 1; return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2); },
    bump: function (t) { return Math.sin(clamp(t, 0, 1) * PI); }
  };
  var COLORS = ['#ff2e9a', '#2ef2ff', '#b04dff', '#ffd24d', '#7dff4d', '#ff7a3d', '#ffffff', '#5a8cff'];
  var PINK = '#ff2e9a', CYAN = '#2ef2ff', VIOLET = '#b04dff', GOLD = '#ffd24d', BG = '#14040d', PLUM = '#5a0f33';

  // ================================================================== canvas
  var cv = document.getElementById('c'), g = cv.getContext('2d', { alpha: false });
  var W = 360, H = 720, DPR = 1;
  function resize() {
    DPR = Math.min(window.devicePixelRatio || 1, 2.5);
    W = window.innerWidth || 360; H = window.innerHeight || 720;
    cv.width = Math.round(W * DPR); cv.height = Math.round(H * DPR);
    g.setTransform(DPR, 0, 0, DPR, 0, 0);
    if (game && game.resize) game.resize();
  }
  window.addEventListener('resize', resize);

  var FONT = "'Chakra', 'Roboto', sans-serif";
  function font(px, w) { return (w || 700) + ' ' + Math.round(px) + 'px ' + FONT; }
  var glowCache = {};
  /** Pre-rendered additive glow sprite (no per-frame shadowBlur). */
  function glow(color, r) {
    var k = color + r;
    if (glowCache[k]) return glowCache[k];
    var c = document.createElement('canvas'), s = Math.ceil(r * 2 * DPR); c.width = c.height = Math.max(2, s);
    var x = c.getContext('2d'), gr = x.createRadialGradient(s / 2, s / 2, 0, s / 2, s / 2, s / 2);
    gr.addColorStop(0, color); gr.addColorStop(0.25, color + 'aa'); gr.addColorStop(1, color + '00');
    x.fillStyle = gr; x.fillRect(0, 0, s, s);
    glowCache[k] = c; return c;
  }
  function drawGlow(color, x, y, r, a) {
    var s = glow(color, Math.max(4, Math.round(r / 4) * 4));
    g.save(); g.globalCompositeOperation = 'lighter'; g.globalAlpha = a == null ? 1 : a;
    g.drawImage(s, x - r, y - r, r * 2, r * 2); g.restore();
  }
  function text(str, x, y, px, color, align, alpha, stroke) {
    g.save(); g.font = font(px); g.textAlign = align || 'center'; g.textBaseline = 'middle';
    if (alpha != null) g.globalAlpha = alpha;
    if (stroke) { g.lineWidth = Math.max(3, px / 6); g.strokeStyle = stroke; g.strokeText(str, x, y); }
    g.fillStyle = color || '#fff'; g.fillText(str, x, y); g.restore();
  }
  function rrect(x, y, w, h, r) {
    g.beginPath(); g.moveTo(x + r, y); g.lineTo(x + w - r, y); g.quadraticCurveTo(x + w, y, x + w, y + r);
    g.lineTo(x + w, y + h - r); g.quadraticCurveTo(x + w, y + h, x + w - r, y + h); g.lineTo(x + r, y + h);
    g.quadraticCurveTo(x, y + h, x, y + h - r); g.lineTo(x, y + r); g.quadraticCurveTo(x, y, x + r, y); g.closePath();
  }
  function glass(x, y, w, h, r, border) {
    g.save(); rrect(x, y, w, h, r); g.fillStyle = 'rgba(30,8,22,0.78)'; g.fill();
    g.lineWidth = 1.2; g.strokeStyle = border || 'rgba(255,122,193,0.45)'; g.stroke(); g.restore();
  }
  function bgGradient(c1, c2) {
    var gr = g.createLinearGradient(0, 0, 0, H); gr.addColorStop(0, c1); gr.addColorStop(1, c2);
    g.fillStyle = gr; g.fillRect(0, 0, W, H);
  }

  // ================================================================== audio (Web Audio synth)
  var Sfx = (function () {
    var ctx = null, master = null, on = true;
    function ac() {
      if (!on) return null;
      if (!ctx) { try { ctx = new (window.AudioContext || window.webkitAudioContext)(); master = ctx.createGain(); master.gain.value = 0.55; master.connect(ctx.destination); } catch (e) { on = false; return null; } }
      if (ctx.state === 'suspended') try { ctx.resume(); } catch (e) {}
      return ctx;
    }
    function tone(f0, f1, dur, type, gain, at) {
      var c = ac(); if (!c) return; var t = c.currentTime + (at || 0);
      var o = c.createOscillator(), gn = c.createGain(); o.type = type || 'square';
      o.frequency.setValueAtTime(f0, t); if (f1) o.frequency.exponentialRampToValueAtTime(Math.max(20, f1), t + dur);
      gn.gain.setValueAtTime(0.0001, t); gn.gain.exponentialRampToValueAtTime(gain || 0.2, t + 0.008); gn.gain.exponentialRampToValueAtTime(0.0001, t + dur);
      o.connect(gn); gn.connect(master); o.start(t); o.stop(t + dur + 0.02);
    }
    function noise(dur, f, gain, at, type) {
      var c = ac(); if (!c) return; var t = c.currentTime + (at || 0), n = Math.floor(c.sampleRate * dur);
      var b = c.createBuffer(1, n, c.sampleRate), d = b.getChannelData(0); for (var i = 0; i < n; i++) d[i] = Math.random() * 2 - 1;
      var s = c.createBufferSource(); s.buffer = b; var fl = c.createBiquadFilter(); fl.type = type || 'bandpass'; fl.frequency.value = f || 1200; fl.Q.value = 1.2;
      var gn = c.createGain(); gn.gain.setValueAtTime(gain || 0.25, t); gn.gain.exponentialRampToValueAtTime(0.0001, t + dur);
      s.connect(fl); fl.connect(gn); gn.connect(master); s.start(t); s.stop(t + dur);
    }
    return {
      setOn: function (v) { on = !!v; }, unlock: function () { ac(); },
      tick: function () { tone(880, 0, 0.06, 'square', 0.08); },
      beep: function (hi) { tone(hi ? 1320 : 660, 0, hi ? 0.32 : 0.14, 'square', 0.14); },
      hit: function (p) { tone(420 + (p || 0) * 500, 160, 0.09, 'triangle', 0.32); noise(0.05, 2600, 0.12); },
      wall: function () { tone(260, 140, 0.07, 'sine', 0.18); },
      goal: function () { tone(220, 880, 0.35, 'sawtooth', 0.16); noise(0.4, 600, 0.2, 0, 'lowpass'); },
      flap: function () { noise(0.12, 500, 0.16, 0, 'lowpass'); },
      boom: function () { tone(120, 30, 0.6, 'sine', 0.5); noise(0.5, 300, 0.3, 0, 'lowpass'); },
      zap: function () { tone(1600, 300, 0.12, 'sawtooth', 0.08); },
      place: function (x) { tone(x ? 520 : 780, x ? 390 : 980, 0.12, 'triangle', 0.22); },
      wrong: function () { tone(200, 120, 0.2, 'square', 0.12); },
      right: function () { tone(660, 0, 0.08, 'square', 0.12); tone(990, 0, 0.16, 'square', 0.12, 0.08); },
      eye: function () { tone(330, 1320, 0.18, 'sawtooth', 0.18); noise(0.2, 3000, 0.1); },
      dead: function () { tone(400, 60, 0.5, 'sawtooth', 0.18); },
      chord: function (freqs, dur, gain) {
        (freqs || [261.6, 329.6, 392, 493.9, 587.3]).forEach(function (f, i) { tone(f, 0, dur || 1.6, 'triangle', (gain || 0.07), i * 0.04); });
      },
      victory: function () {
        var S = this; [523.3, 659.3, 784].forEach(function (f, i) { tone(f, 0, 0.16, 'square', 0.12, i * 0.1); });
        S.chord([523.3, 659.3, 784, 987.8, 1174.7], 1.8, 0.07);
        tone(110, 45, 0.7, 'sine', 0.5, 0.32);
      },
      lose: function () { [392, 349.2, 311.1, 261.6].forEach(function (f, i) { tone(f, 0, 0.2, 'triangle', 0.12, i * 0.14); }); }
    };
  })();

  // ================================================================== particles + shake
  var parts = [];
  function burst(x, y, n, colors, speed, life, size) {
    for (var i = 0; i < n; i++) {
      var a = rand(0, TAU), s = rand(0.3, 1) * (speed || 240);
      parts.push({ x: x, y: y, vx: Math.cos(a) * s, vy: Math.sin(a) * s, life: life || rand(380, 700), born: now(), c: pick(colors || [PINK, CYAN]), s: size || rand(2, 4.5), g: 0 });
    }
    if (parts.length > 700) parts.splice(0, parts.length - 700);
  }
  function confetti(n) {
    for (var i = 0; i < n; i++) parts.push({ x: rand(0, W), y: rand(-60, -10), vx: rand(-40, 40), vy: rand(80, 260), life: rand(1800, 3200), born: now(), c: pick([PINK, CYAN, GOLD, VIOLET, '#fff']), s: rand(3, 6), g: 60, rot: rand(0, TAU), vr: rand(-8, 8), sq: true });
  }
  function stepParts(dt) {
    var t = now();
    g.save(); g.globalCompositeOperation = 'lighter';
    for (var i = parts.length - 1; i >= 0; i--) {
      var p = parts[i], q = (t - p.born) / p.life;
      if (q >= 1) { parts.splice(i, 1); continue; }
      p.vx *= 0.985; p.vy = p.vy * 0.985 + (p.g || 0) * dt; p.x += p.vx * dt; p.y += p.vy * dt;
      g.globalAlpha = 1 - q * q; g.fillStyle = p.c;
      if (p.sq) { p.rot += p.vr * dt; g.save(); g.translate(p.x, p.y); g.rotate(p.rot); g.fillRect(-p.s, -p.s / 2, p.s * 2, p.s); g.restore(); }
      else g.fillRect(p.x - p.s / 2, p.y - p.s / 2, p.s, p.s);
    }
    g.restore();
  }
  var shakeAmp = 0, shakeUntil = 0;
  function shake(a, ms) { shakeAmp = Math.max(shakeAmp, a); shakeUntil = Math.max(shakeUntil, now() + (ms || 250)); }
  function haptic(k) { try { B.haptic(k); } catch (e) {} }

  // ================================================================== input
  var pointers = {};
  function pt(e) { return { id: e.pointerId, x: e.clientX, y: e.clientY }; }
  cv.addEventListener('pointerdown', function (e) {
    e.preventDefault(); Sfx.unlock(); var p = pt(e); p.sx = p.x; p.sy = p.y; pointers[p.id] = p;
    if (uiDown(p)) return;
    if (game && phase === 'play' && game.down) game.down(p);
  }, { passive: false });
  cv.addEventListener('pointermove', function (e) {
    e.preventDefault(); var p = pointers[e.pointerId]; if (!p) return;
    var px = p.x, py = p.y; p.x = e.clientX; p.y = e.clientY; p.dx = p.x - px; p.dy = p.y - py;
    if (game && phase === 'play' && game.move) game.move(p);
  }, { passive: false });
  function up(e) { var p = pointers[e.pointerId]; delete pointers[e.pointerId]; if (p && game && game.up) game.up(p); }
  cv.addEventListener('pointerup', up); cv.addEventListener('pointercancel', up);
  document.addEventListener('touchmove', function (e) { if (e.target === cv) e.preventDefault(); }, { passive: false });

  // ================================================================== match state
  var CFG = null, game = null, phase = 'boot', goAt = 0, meIdx = 0, players = [], isHost = true, live = false, mode = 'bot';
  var resultShown = null, exitBtn = { x: 10, y: 10, w: 84, h: 34 }, backBtn = null, cancelled = null;
  function P(i) { return players[i] || { id: '?', name: '?' }; }
  function idxOf(id) { for (var i = 0; i < players.length; i++) if (players[i].id === id) return i; return -1; }
  function colorOf(i) { return COLORS[i % COLORS.length]; }
  function isBot(i) { return mode === 'bot' && i !== meIdx; }
  /** Players this phone simulates/decides for (me + bots on the host). */
  function controls(i) { return i === meIdx || (mode === 'local') || (isBot(i) && isHost); }

  var Net = {
    send: function (d) { if (!live) return; try { B.send(JSON.stringify(d)); } catch (e) {} },
    handlers: [],
  };

  function safeTop() { return Math.max(10, (window.visualViewport ? 0 : 0) + 10); }

  function uiDown(p) {
    if (p.x >= exitBtn.x && p.x <= exitBtn.x + exitBtn.w && p.y >= exitBtn.y && p.y <= exitBtn.y + exitBtn.h) { quit(); return true; }
    if (backBtn && phase === 'over' && p.x >= backBtn.x && p.x <= backBtn.x + backBtn.w && p.y >= backBtn.y && p.y <= backBtn.y + backBtn.h) { try { B.exit(); } catch (e) {} return true; }
    return false;
  }
  function quit() {
    if (live && phase === 'play' && isHost) Net.send({ k: 'quit' });
    try { B.exit(); } catch (e) {}
  }

  /**
   * Game decided. [winner] = player index or -1 (draw). Live: only the host reports (Kotlin pays
   * Aura + posts MAGIN-X's crown); everyone else gets the overlay from Arcade.result().
   */
  function finish(winner, ranking, detail) {
    if (phase === 'over') return;
    phase = 'over';
    var wid = winner >= 0 ? P(winner).id : '';
    if (!live || isHost) {
      try { B.result(JSON.stringify({ w: wid, r: (ranking || []).map(function (i) { return P(i).id; }), detail: detail || '' })); } catch (e) {}
    }
    showResult(winner, live ? null : 0, detail);
  }
  function showResult(winner, payout, detail) {
    resultShown = { w: winner, pay: payout, detail: detail || '', at: now() };
    var iWon = winner === meIdx || (mode === 'local' && winner >= 0);
    if (iWon || mode === 'local') { Sfx.victory(); haptic('win'); confetti(140); }
    else if (winner >= 0) { Sfx.lose(); haptic('lose'); }
    phase = 'over';
  }

  function drawHud(title, sub) {
    var top = safeTop();
    exitBtn.y = top;
    glass(exitBtn.x, exitBtn.y, exitBtn.w, exitBtn.h, 12, 'rgba(255,46,154,0.6)');
    text('✕ EXIT', exitBtn.x + exitBtn.w / 2, exitBtn.y + exitBtn.h / 2 + 1, 13, '#fff');
    text(title, W / 2 + 30, top + 12, 14, '#fff');
    if (sub) text(sub, W / 2 + 30, top + 30, 11, 'rgba(255,255,255,0.7)');
  }

  function drawCountdown() {
    var t = now();
    if (t >= goAt + 700) return;
    var left = goAt - t, n = Math.ceil(left / 1000);
    g.save(); g.fillStyle = 'rgba(10,2,8,' + (left > 0 ? 0.55 : 0.55 * (1 - (t - goAt) / 700)) + ')'; g.fillRect(0, 0, W, H); g.restore();
    if (left > 0) {
      var f = 1 - (left % 1000) / 1000, s = 1 + (1 - E.out(Math.min(1, f * 2.5))) * 0.8;
      if (lastCount !== n) { lastCount = n; if (n <= 3) Sfx.beep(false); }
      if (n <= 3) text(String(n), W / 2, H / 2, 120 * s, '#fff', 'center', 1 - f * 0.4, PINK);
      else text('GET READY', W / 2, H / 2, 34, '#fff', 'center', 1, PINK);
      if (game && game.hint) text(game.hint, W / 2, H / 2 + 90, 15, CYAN, 'center', 0.9);
    } else {
      if (lastCount !== 0) { lastCount = 0; Sfx.beep(true); haptic('tick'); }
      var q = (t - goAt) / 700;
      text('GO!', W / 2, H / 2, 110 * (1 + q * 0.6), CYAN, 'center', 1 - q, PINK);
    }
  }
  var lastCount = -1;

  function drawResult() {
    if (!resultShown && !cancelled) return;
    var t = now(), q = Math.min(1, (t - (resultShown ? resultShown.at : cancelled.at)) / 600);
    g.save(); g.fillStyle = 'rgba(8,2,6,' + (0.72 * q) + ')'; g.fillRect(0, 0, W, H); g.restore();
    var cw = Math.min(W - 40, 340), ch = 300, cx = (W - cw) / 2, cy = H / 2 - ch / 2 + (1 - E.back(q)) * 80;
    glass(cx, cy, cw, ch, 22, 'rgba(255,210,77,0.7)');
    if (cancelled) {
      text('MATCH CANCELLED', W / 2, cy + 70, 22, '#fff');
      text(cancelled.why, W / 2, cy + 110, 14, 'rgba(255,255,255,0.75)');
    } else {
      var w = resultShown.w;
      text(w >= 0 ? '👑' : '🤝', W / 2, cy + 58 + Math.sin(t / 300) * 4, 46);
      text(w >= 0 ? (mode === 'local' ? P(w).name + ' WINS' : (w === meIdx ? 'YOU WIN!' : P(w).name.toUpperCase() + ' WINS')) : 'DRAW', W / 2, cy + 118, 26, w >= 0 ? GOLD : '#fff', 'center', 1, 'rgba(20,4,13,0.9)');
      if (resultShown.detail) text(resultShown.detail, W / 2, cy + 152, 13, 'rgba(255,255,255,0.8)');
      if (live) {
        if (resultShown.pay != null && w >= 0) text('+' + resultShown.pay + ' AURA → ' + P(w).name, W / 2, cy + 190, 18, GOLD);
        else if (w >= 0) text('Paying out Aura…', W / 2, cy + 190, 14, 'rgba(255,255,255,0.6)');
      } else text(w === meIdx ? '+40 XP · practice match' : '+10 XP · practice match', W / 2, cy + 190, 15, '#7dff4d');
    }
    backBtn = { x: cx + 30, y: cy + ch - 74, w: cw - 60, h: 48 };
    g.save(); rrect(backBtn.x, backBtn.y, backBtn.w, backBtn.h, 16);
    var gr = g.createLinearGradient(backBtn.x, 0, backBtn.x + backBtn.w, 0); gr.addColorStop(0, PINK); gr.addColorStop(1, VIOLET);
    g.fillStyle = gr; g.fill(); g.restore();
    text('BACK TO CHAT', W / 2, backBtn.y + backBtn.h / 2 + 1, 16, '#fff');
  }

  // ================================================================== loop
  var lastT = 0;
  function frame(t) {
    requestAnimationFrame(frame);
    var dt = Math.min(0.05, (t - lastT) / 1000 || 0.016); lastT = t;
    var sx = 0, sy = 0;
    if (now() < shakeUntil) { var k = (shakeUntil - now()) / 300; sx = (Math.random() * 2 - 1) * shakeAmp * Math.min(1, k); sy = (Math.random() * 2 - 1) * shakeAmp * Math.min(1, k); } else shakeAmp = 0;
    g.setTransform(DPR, 0, 0, DPR, sx * DPR, sy * DPR);
    if (!game) { bgGradient('#1c0614', BG); text('Loading arcade…', W / 2, H / 2, 18, '#fff'); return; }
    if (phase === 'intro' && now() >= goAt) { phase = 'play'; if (game.go) game.go(); }
    try { if (game.update) game.update(dt, phase === 'play'); } catch (e) { log('update: ' + (e && e.stack || e)); }
    try { game.draw(dt); } catch (e) { log('draw: ' + (e && e.stack || e)); }
    stepParts(dt);
    g.setTransform(DPR, 0, 0, DPR, 0, 0);
    drawHud(game.title, game.sub ? game.sub() : '');
    if (phase === 'intro' || now() < goAt + 700) drawCountdown();
    drawResult();
  }

  // ================================================================== GAMES
  var Games = {};

  // ---------------------------------------------------------------- 👁️ Ender Reflex Duel
  Games.reflex = function () {
    var R = { title: '👁️ VOID REFLEX DUEL', hint: 'Tap the instant the Void Eye opens', round: 0, points: [], phaseR: 'idle', flashAt: 0, roundAt: 0, myMs: null, times: {}, roundRes: null, early: false, totals: [] };
    var rng = mulberry(CFG.seed);
    var delays = []; for (var i = 0; i < 9; i++) delays.push(2000 + rng() * 3000);
    players.forEach(function (_, i) { R.points[i] = 0; R.totals[i] = 0; });
    R.sub = function () { return 'Round ' + Math.max(1, R.round) + ' · first to 2'; };
    function startRound(r) {
      R.round = r; R.phaseR = 'wait'; R.roundAt = now(); R.flashAt = now() + delays[(r - 1) % delays.length]; R.myMs = null; R.early = false; R.times = {}; R.roundRes = null; R.eyeSfx = false;
      if (isHost && mode === 'bot') players.forEach(function (_, i) {
        if (!isBot(i)) return;
        var early = Math.random() < 0.07, ms = early ? 9999 : Math.round(rand(205, 390));
        setTimeout(function () { report(i, ms, r); }, early ? rand(500, 1500) : (R.flashAt - now()) + ms);
      });
    }
    function report(i, ms, r) {
      if (r !== R.round) return;
      if (R.times[i] != null) return;
      R.times[i] = ms;
      if (isHost) maybeResolve();
    }
    function maybeResolve() {
      if (R.phaseR === 'result') return;
      var all = players.every(function (_, i) { return R.times[i] != null; });
      if (!all && now() < R.flashAt + 3200) return;
      var best = -1, bms = 9999;
      players.forEach(function (_, i) { var ms = R.times[i] == null ? 9999 : R.times[i]; if (ms < bms) { bms = ms; best = i; } });
      var times = {}; players.forEach(function (p, i) { times[p.id] = R.times[i] == null ? 9999 : R.times[i]; });
      Net.send({ k: 'rr', r: R.round, w: best >= 0 ? P(best).id : '', t: times });
      applyRound(R.round, best, times);
    }
    function applyRound(r, best, times) {
      if (R.phaseR === 'result' && R.roundRes && R.roundRes.r === r) return;
      R.phaseR = 'result'; R.roundRes = { r: r, w: best, t: times, at: now() };
      players.forEach(function (p, i) { var ms = times[p.id]; if (ms != null && ms < 9999) R.totals[i] += ms; else R.totals[i] += 1500; R.times[i] = ms; });
      if (best >= 0) { R.points[best]++; burst(W / 2, H * 0.42, 40, [GOLD, '#7dff4d', CYAN], 320); if (best === meIdx) { Sfx.right(); haptic('tap'); } else Sfx.wrong(); }
      if (!isHost) return;
      var champ = -1; R.points.forEach(function (pt, i) { if (pt >= 2) champ = i; });
      if (champ >= 0 || r >= 5) {
        if (champ < 0) { var mx = -1; R.points.forEach(function (pt, i) { if (pt > mx || (pt === mx && R.totals[i] < R.totals[champ])) { mx = pt; champ = i; } }); }
        var rank = players.map(function (_, i) { return i; }).sort(function (a, b) { return (R.points[b] - R.points[a]) || (R.totals[a] - R.totals[b]); });
        setTimeout(function () { finish(champ, rank, 'Best reflex: ' + bestMs(champ) + ' ms'); }, 1400);
      } else {
        setTimeout(function () { Net.send({ k: 'rs', r: r + 1 }); startRound(r + 1); }, 1900);
      }
    }
    function bestMs(i) { return Math.round(R.totals[i] / Math.max(1, R.round)); }
    R.go = function () { startRound(1); };
    R.down = function () {
      if (R.phaseR !== 'wait' && R.phaseR !== 'flash') return;
      if (R.myMs != null) return;
      var t = now();
      if (t < R.flashAt) { R.early = true; R.myMs = 9999; Sfx.wrong(); shake(6, 250); }
      else { R.myMs = Math.round(t - R.flashAt); Sfx.hit(1); burst(W / 2, H * 0.42, 24, ['#7dff4d', CYAN], 260); }
      report(meIdx, R.myMs, R.round);
      Net.send({ k: 'rx', r: R.round, ms: R.myMs });
    };
    R.net = function (d, from) {
      var i = idxOf(from);
      if (d.k === 'rx' && i >= 0) report(i, d.ms, d.r);
      else if (d.k === 'rs' && !isHost) startRound(d.r);
      else if (d.k === 'rr' && !isHost) applyRound(d.r, idxOf(d.w), d.t || {});
    };
    R.update = function (dt, playing) {
      if (!playing) return;
      if (R.phaseR === 'wait' && now() >= R.flashAt) { R.phaseR = 'flash'; Sfx.eye(); }
      if (isHost && (R.phaseR === 'flash' || R.phaseR === 'wait')) maybeResolve();
    };
    R.draw = function () {
      var t = now(), open = R.phaseR === 'flash' || (R.phaseR === 'result');
      bgGradient(open && R.phaseR === 'flash' ? '#06281b' : '#1a0716', '#07020a');
      if (R.phaseR === 'flash' && t - R.flashAt < 120) { g.fillStyle = 'rgba(125,255,77,' + (0.5 * (1 - (t - R.flashAt) / 120)) + ')'; g.fillRect(0, 0, W, H); }
      // end-stone stars
      for (var s = 0; s < 40; s++) { var sx = (s * 97) % W, sy = (s * 53 + t * 0.01 * (s % 3 + 1)) % H; g.fillStyle = 'rgba(176,77,255,0.35)'; g.fillRect(sx, sy, 2, 2); }
      var cx = W / 2, cy = H * 0.42, r = Math.min(W, H) * 0.2;
      var lid = open ? 1 : 0.08 + 0.04 * Math.sin(t / 200);
      drawGlow(open ? '#7dff4d' : VIOLET, cx, cy, r * (open ? 2.6 : 1.8), open ? 0.9 : 0.35);
      // eye (pixel style)
      g.save(); g.translate(cx, cy);
      g.fillStyle = '#0b2e1a'; g.beginPath(); g.ellipse(0, 0, r, r * lid, 0, 0, TAU); g.fill();
      if (lid > 0.2) {
        g.fillStyle = '#2f8f5b'; g.beginPath(); g.ellipse(0, 0, r * 0.82, r * 0.82 * lid, 0, 0, TAU); g.fill();
        g.fillStyle = '#7dff4d'; g.beginPath(); g.ellipse(0, 0, r * 0.55, r * 0.55 * lid, 0, 0, TAU); g.fill();
        g.fillStyle = '#04140a'; g.fillRect(-r * 0.12, -r * 0.42 * lid, r * 0.24, r * 0.84 * lid);
        g.fillStyle = 'rgba(255,255,255,0.85)'; g.fillRect(r * 0.18, -r * 0.35 * lid, r * 0.14, r * 0.14);
      }
      g.lineWidth = 4; g.strokeStyle = open ? '#7dff4d' : VIOLET; g.beginPath(); g.ellipse(0, 0, r, Math.max(2, r * lid), 0, 0, TAU); g.stroke();
      g.restore();
      if (R.phaseR === 'wait') text(R.myMs != null ? 'TOO EARLY! 💀' : 'Wait for the Void Eye…', cx, cy + r + 54, 20, R.myMs != null ? '#ff4d6d' : '#fff', 'center', 0.75 + 0.25 * Math.sin(t / 220));
      if (R.phaseR === 'flash') text(R.myMs == null ? 'TAP!' : (R.myMs >= 9999 ? 'TOO EARLY' : R.myMs + ' ms'), cx, cy + r + 54, R.myMs == null ? 46 : 34, '#7dff4d', 'center', 1, 'rgba(0,0,0,0.6)');
      // scoreboard
      var y0 = H * 0.68;
      players.forEach(function (p, i) {
        var y = y0 + i * 30; if (y > H - 20) return;
        var ms = R.roundRes ? R.roundRes.t[p.id] : (R.times[i]);
        glass(24, y - 12, W - 48, 26, 10, i === meIdx ? 'rgba(46,242,255,0.6)' : null);
        text((R.roundRes && R.roundRes.w === i ? '👑 ' : '') + p.name.slice(0, 16), 36, y + 1, 13, colorOf(i), 'left');
        text('●'.repeat(R.points[i]) + '○'.repeat(Math.max(0, 2 - R.points[i])), W / 2 + 40, y + 1, 13, GOLD);
        text(ms == null ? (R.phaseR === 'result' ? '—' : '…') : (ms >= 9999 ? 'early' : ms + 'ms'), W - 36, y + 1, 13, '#fff', 'right');
      });
    };
    return R;
  };

  // ---------------------------------------------------------------- ❌ Neon Tic-Tac-Toe
  Games.ttt = function () {
    var T = { title: '❌ NEON TIC-TAC-TOE', hint: 'Pink X vs Cyan O', board: [0, 0, 0, 0, 0, 0, 0, 0, 0], turn: 0, starter: 0, moves: 0, win: null, games: 0, draws: 0, anims: {} };
    T.sub = function () { return (T.win ? '' : (T.turn === meIdx || mode === 'local' ? (mode === 'local' ? P(T.turn).name + "'s turn" : 'Your turn') : P(T.turn).name + ' is thinking…')); };
    var LINES = [[0, 1, 2], [3, 4, 5], [6, 7, 8], [0, 3, 6], [1, 4, 7], [2, 5, 8], [0, 4, 8], [2, 4, 6]];
    function winner(b) { for (var i = 0; i < 8; i++) { var l = LINES[i]; if (b[l[0]] && b[l[0]] === b[l[1]] && b[l[1]] === b[l[2]]) return { p: b[l[0]], line: l }; } return null; }
    function geom() { var s = Math.min(W - 40, H * 0.55), x = (W - s) / 2, y = H * 0.5 - s / 2 + 20; return { s: s, x: x, y: y, c: s / 3 }; }
    function place(i, who, remote) {
      if (T.win || T.board[i] || who !== T.turn) return false;
      T.board[i] = who + 1; T.moves++; T.anims[i] = now(); Sfx.place(who === 0); haptic('tick');
      var gm = geom(); burst(gm.x + (i % 3 + 0.5) * gm.c, gm.y + ((i / 3 | 0) + 0.5) * gm.c, 18, [who === 0 ? PINK : CYAN, '#fff'], 220);
      if (!remote) Net.send({ k: 'mv', i: i, n: T.moves });
      var w = winner(T.board);
      if (w) { T.win = { p: w.p - 1, line: w.line, at: now() }; shake(5, 300); Sfx.boom(); endGame(w.p - 1); }
      else if (T.moves >= 9) { T.win = { p: -1, at: now() }; endGame(-1); }
      else { T.turn = 1 - T.turn; if (isBot(T.turn) && isHost) setTimeout(botMove, rand(450, 900)); }
      return true;
    }
    function endGame(p) {
      if (p >= 0) { if (!live || isHost) setTimeout(function () { finish(p, [p, 1 - p], 'Three in a row'); }, 1100); return; }
      T.draws++;
      if (T.draws >= 3) { if (!live || isHost) setTimeout(function () { finish(-1, [0, 1], '3 draws — nobody blinked'); }, 1100); return; }
      setTimeout(function () { T.board = [0, 0, 0, 0, 0, 0, 0, 0, 0]; T.moves = 0; T.win = null; T.starter = 1 - T.starter; T.turn = T.starter; T.anims = {}; if (isBot(T.turn) && isHost) setTimeout(botMove, 700); }, 1500);
    }
    function minimax(b, me, depth) {
      var w = winner(b); if (w) return w.p === me + 1 ? 10 - depth : depth - 10;
      if (b.every(function (x) { return x; })) return 0;
      var turnP = (b.filter(function (x) { return x; }).length + T.starter) % 2;
      var best = turnP === me ? -99 : 99;
      for (var i = 0; i < 9; i++) if (!b[i]) { b[i] = turnP + 1; var s = minimax(b, me, depth + 1); b[i] = 0; best = turnP === me ? Math.max(best, s) : Math.min(best, s); }
      return best;
    }
    function botMove() {
      if (T.win || !isBot(T.turn)) return;
      var free = []; for (var i = 0; i < 9; i++) if (!T.board[i]) free.push(i);
      var choice = pick(free);
      if (Math.random() > 0.28) { var bs = -99; free.forEach(function (i) { T.board[i] = T.turn + 1; var s = minimax(T.board, T.turn, 0); T.board[i] = 0; if (s > bs) { bs = s; choice = i; } }); }
      place(choice, T.turn, false);
    }
    T.go = function () { T.turn = 0; if (isBot(0) && isHost) setTimeout(botMove, 600); };
    T.down = function (p) {
      var gm = geom(); if (p.x < gm.x || p.x > gm.x + gm.s || p.y < gm.y || p.y > gm.y + gm.s) return;
      var i = ((p.y - gm.y) / gm.c | 0) * 3 + ((p.x - gm.x) / gm.c | 0);
      if (mode === 'local') place(i, T.turn, false); else if (T.turn === meIdx) place(i, meIdx, false);
    };
    T.net = function (d, from) { if (d.k === 'mv') place(d.i, idxOf(from), true); };
    T.draw = function () {
      var t = now(); bgGradient('#1b0718', '#08020a');
      var gm = geom();
      drawGlow(T.turn === 0 ? PINK : CYAN, W / 2, gm.y + gm.s / 2, gm.s * 0.9, 0.25);
      g.save(); g.lineCap = 'round';
      for (var k = 1; k < 3; k++) {
        g.strokeStyle = 'rgba(255,122,193,0.85)'; g.lineWidth = 4;
        g.beginPath(); g.moveTo(gm.x + gm.c * k, gm.y + 8); g.lineTo(gm.x + gm.c * k, gm.y + gm.s - 8); g.stroke();
        g.beginPath(); g.moveTo(gm.x + 8, gm.y + gm.c * k); g.lineTo(gm.x + gm.s - 8, gm.y + gm.c * k); g.stroke();
      }
      for (var i = 0; i < 9; i++) {
        var v = T.board[i]; if (!v) continue;
        var cx = gm.x + (i % 3 + 0.5) * gm.c, cy = gm.y + ((i / 3 | 0) + 0.5) * gm.c, a = Math.min(1, (t - (T.anims[i] || 0)) / 260), r = gm.c * 0.3;
        drawGlow(v === 1 ? PINK : CYAN, cx, cy, r * 2.2, 0.55);
        g.lineWidth = 9; g.strokeStyle = v === 1 ? PINK : CYAN;
        if (v === 1) {
          var e1 = Math.min(1, a * 2), e2 = clamp(a * 2 - 1, 0, 1);
          g.beginPath(); g.moveTo(cx - r, cy - r); g.lineTo(cx - r + 2 * r * e1, cy - r + 2 * r * e1); g.stroke();
          if (e2 > 0) { g.beginPath(); g.moveTo(cx + r, cy - r); g.lineTo(cx + r - 2 * r * e2, cy - r + 2 * r * e2); g.stroke(); }
        } else { g.beginPath(); g.arc(cx, cy, r, -PI / 2, -PI / 2 + TAU * E.out(a)); g.stroke(); }
      }
      if (T.win && T.win.line) {
        var l = T.win.line, q = Math.min(1, (t - T.win.at) / 300);
        var ax = gm.x + (l[0] % 3 + 0.5) * gm.c, ay = gm.y + ((l[0] / 3 | 0) + 0.5) * gm.c, bx = gm.x + (l[2] % 3 + 0.5) * gm.c, by = gm.y + ((l[2] / 3 | 0) + 0.5) * gm.c;
        g.strokeStyle = '#fff'; g.lineWidth = 7; g.beginPath(); g.moveTo(ax, ay); g.lineTo(lerp(ax, bx, q), lerp(ay, by, q)); g.stroke();
        drawGlow(GOLD, lerp(ax, bx, q), lerp(ay, by, q), 60, 0.8);
      }
      g.restore();
      // players
      [0, 1].forEach(function (i) {
        var y = i === 0 ? gm.y - 50 : gm.y + gm.s + 34;
        glass(30, y - 18, W - 60, 36, 12, T.turn === i && !T.win ? (i === 0 ? PINK : CYAN) : null);
        text((i === 0 ? '✕ ' : '◯ ') + P(i).name.slice(0, 18) + (i === meIdx && mode !== 'local' ? ' (you)' : ''), W / 2, y + 1, 15, i === 0 ? PINK : CYAN);
      });
      if (T.draws) text('Draws: ' + T.draws + '/3', W / 2, H - 30, 12, 'rgba(255,255,255,0.6)');
    };
    return T;
  };

  // ---------------------------------------------------------------- 🧠 Room Speed Trivia
  var QUESTIONS = [
    ['What block do you need to build a Nether portal?', ['obsidian']], ['How many hearts does a Minecraft player have by default?', ['10', 'ten']],
    ['What mob drops Ender Pearls?', ['enderman', 'endermen']], ['Which planet is known as the Red Planet?', ['mars']],
    ['What is the capital of Japan?', ['tokyo']], ['In what game do you catch Pokémon with a Poké Ball?', ['pokemon', 'pokémon']],
    ['What colour do you get by mixing blue and yellow?', ['green']], ['Who is the plumber hero of Nintendo?', ['mario', 'super mario']],
    ['What is 7 × 8?', ['56', 'fifty six']], ['What is the largest ocean on Earth?', ['pacific', 'pacific ocean']],
    ['What gas do plants absorb from the air?', ['co2', 'carbon dioxide']], ['Which company makes the PlayStation?', ['sony']],
    ['What is the fastest land animal?', ['cheetah']], ['What is the hardest natural material?', ['diamond', 'diamonds']],
    ['Which game features the Ender Dragon?', ['minecraft']], ['How many sides does a hexagon have?', ['6', 'six']],
    ['What is the chemical symbol for gold?', ['au']], ['In which country are the pyramids of Giza?', ['egypt']],
    ['What is the boiling point of water in °C?', ['100', 'one hundred']], ['Which battle royale has a "Battle Bus"?', ['fortnite']],
    ['Who painted the Mona Lisa?', ['da vinci', 'leonardo da vinci', 'leonardo']], ['What is the square root of 144?', ['12', 'twelve']],
    ['Which animal is known as the King of the Jungle?', ['lion']], ['What is the main language spoken in Brazil?', ['portuguese']],
    ['How many players are on a football (soccer) team on the field?', ['11', 'eleven']], ['What is the smallest planet in our solar system?', ['mercury']],
    ['Which hedgehog runs fast in SEGA games?', ['sonic']], ['What is frozen water called?', ['ice']],
    ['Which mob explodes and hisses in Minecraft?', ['creeper']], ['What year did World War II end?', ['1945']],
    ['Which ninja anime features Naruto Uzumaki?', ['naruto']], ['What is the largest continent?', ['asia']],
    ['How many minutes are in an hour?', ['60', 'sixty']], ['What is the capital of Kenya?', ['nairobi']],
    ['What currency is used in the United Kingdom?', ['pound', 'pounds', 'pound sterling', 'gbp']], ['What do bees make?', ['honey']],
    ['Which game has Master Chief?', ['halo']], ['What is H2O?', ['water']], ['Which ore glows red in Minecraft caves?', ['redstone']],
    ['How many legs does a spider have?', ['8', 'eight']], ['Which tool mines obsidian in Minecraft?', ['diamond pickaxe', 'netherite pickaxe', 'pickaxe']],
    ['What is the tallest mountain on Earth?', ['everest', 'mount everest']], ['Which social app is known for short vertical videos with a music note logo?', ['tiktok']],
    ['What is 15 + 27?', ['42', 'forty two']], ['Which superhero is from Wakanda?', ['black panther']], ['Which element has the symbol O?', ['oxygen']],
    ['What do you call a baby cat?', ['kitten']], ['Which game is about crewmates and impostors?', ['among us']], ['What is the longest river in Africa?', ['nile', 'the nile']],
    ['How many days are in a leap year?', ['366']], ['Which instrument has 88 keys?', ['piano']], ['What shape has three sides?', ['triangle']]
  ];
  function norm(s) { return String(s || '').toLowerCase().replace(/[^a-z0-9\s]/g, ' ').replace(/\b(the|a|an)\b/g, ' ').replace(/\s+/g, ' ').trim(); }
  function lev(a, b) { var m = a.length, n = b.length, d = []; for (var i = 0; i <= m; i++) { d[i] = [i]; } for (var j = 0; j <= n; j++) d[0][j] = j; for (i = 1; i <= m; i++) for (j = 1; j <= n; j++) d[i][j] = Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1)); return d[m][n]; }
  function correct(ans, accepted) { var a = norm(ans); if (!a) return false; return accepted.some(function (x) { var b = norm(x); if (a === b) return true; var tol = b.length >= 9 ? 2 : (b.length >= 5 ? 1 : 0); return tol > 0 && lev(a, b) <= tol; }); }

  Games.trivia = function () {
    var Q = { title: '🧠 ROOM SPEED TRIVIA', hint: 'Type the answer first to score', r: 0, score: [], q: null, state: 'idle', startAt: 0, winner: -1, revealAt: 0, ROUNDS: 5, LIMIT: 20000 };
    var rng = mulberry(CFG.seed), order = QUESTIONS.map(function (_, i) { return i; });
    for (var i = order.length - 1; i > 0; i--) { var j = (rng() * (i + 1)) | 0, t = order[i]; order[i] = order[j]; order[j] = t; }
    players.forEach(function (_, i) { Q.score[i] = 0; });
    Q.sub = function () { return 'Question ' + Math.max(1, Q.r) + '/' + Q.ROUNDS; };
    var form = document.getElementById('ans'), inp = document.getElementById('ansIn');
    form.onsubmit = function (e) {
      e.preventDefault(); if (Q.state !== 'ask') return;
      var v = inp.value; if (!v.trim()) return;
      if (correct(v, Q.q[1])) { inp.value = ''; Sfx.right(); claim(meIdx, Q.r); Net.send({ k: 'ta', r: Q.r }); }
      else { Sfx.wrong(); form.classList.remove('bad'); void form.offsetWidth; form.classList.add('bad'); inp.select(); }
    };
    function ask(r) {
      Q.r = r; Q.q = QUESTIONS[order[(r - 1) % order.length]]; Q.state = 'ask'; Q.startAt = now(); Q.winner = -1;
      form.style.display = 'flex'; inp.value = ''; setTimeout(function () { try { inp.focus(); } catch (e) {} }, 60);
      Sfx.beep(true);
      if (isHost && mode === 'bot') players.forEach(function (_, i) {
        if (!isBot(i)) return;
        if (Math.random() < 0.62) setTimeout(function () { if (Q.r === r && Q.state === 'ask') claim(i, r); }, rand(3500, 11000));
      });
    }
    function claim(i, r) { if (r !== Q.r || Q.state !== 'ask') return; if (isHost) resolve(i); else Q.pending = i; }
    function resolve(i) {
      if (Q.state !== 'ask') return;
      Net.send({ k: 'tr', r: Q.r, w: i >= 0 ? P(i).id : '' });
      reveal(Q.r, i);
    }
    function reveal(r, i) {
      if (r !== Q.r || Q.state === 'reveal') return;
      Q.state = 'reveal'; Q.winner = i; Q.revealAt = now(); form.style.display = 'none'; try { inp.blur(); } catch (e) {}
      if (i >= 0) { Q.score[i]++; burst(W / 2, H * 0.3, 40, [GOLD, CYAN, PINK], 300); if (i === meIdx) haptic('tap'); }
      if (!isHost) return;
      var lead = Math.max.apply(null, Q.score), left = Q.ROUNDS - r;
      var clinched = Q.score.filter(function (s) { return s + left >= lead; }).length === 1;
      if (r >= Q.ROUNDS || (clinched && lead > 0 && r >= 3)) {
        var champ = Q.score.indexOf(lead);
        var rank = players.map(function (_, k) { return k; }).sort(function (a, b) { return Q.score[b] - Q.score[a]; });
        setTimeout(function () { finish(lead > 0 ? champ : -1, rank, lead + ' correct answer' + (lead === 1 ? '' : 's')); }, 1800);
      } else setTimeout(function () { Net.send({ k: 'tq', r: r + 1 }); ask(r + 1); }, 2600);
    }
    Q.go = function () { ask(1); };
    Q.net = function (d, from) {
      if (d.k === 'ta' && isHost) claim(idxOf(from), d.r);
      else if (d.k === 'tq' && !isHost) ask(d.r);
      else if (d.k === 'tr' && !isHost) reveal(d.r, idxOf(d.w));
    };
    Q.update = function () { if (Q.state === 'ask' && isHost && now() - Q.startAt > Q.LIMIT) resolve(-1); };
    Q.draw = function () {
      var t = now(); bgGradient('#170a26', '#07020a');
      var cw = W - 32, cx = 16, cy = 70;
      glass(cx, cy, cw, 170, 18, 'rgba(46,242,255,0.55)');
      text('MAGIN-X ASKS', W / 2, cy + 22, 12, CYAN);
      if (Q.q) {
        wrapText(Q.q[0], W / 2, cy + 70, cw - 30, 19, '#fff');
        if (Q.state === 'ask') {
          var left = 1 - (t - Q.startAt) / Q.LIMIT;
          g.fillStyle = 'rgba(255,255,255,0.12)'; g.fillRect(cx + 16, cy + 148, cw - 32, 6);
          g.fillStyle = left > 0.3 ? CYAN : '#ff4d6d'; g.fillRect(cx + 16, cy + 148, (cw - 32) * clamp(left, 0, 1), 6);
        } else if (Q.state === 'reveal') {
          text('✔ ' + Q.q[1][0].toUpperCase(), W / 2, cy + 128, 18, '#7dff4d');
          text(Q.winner >= 0 ? (Q.winner === meIdx ? 'YOU GOT IT FIRST!' : P(Q.winner).name + ' got it first') : 'Nobody got it 💀', W / 2, cy + 200, 16, Q.winner >= 0 ? GOLD : '#ff7ac1');
        }
      }
      players.forEach(function (p, i) {
        var y = 290 + i * 32; if (y > H * 0.7) return;
        glass(24, y - 13, W - 48, 28, 10, i === meIdx ? 'rgba(46,242,255,0.6)' : null);
        text(p.name.slice(0, 18), 36, y + 1, 14, colorOf(i), 'left');
        text(Q.score[i] + ' ★', W - 36, y + 1, 15, GOLD, 'right');
      });
    };
    Q.cleanup = function () { form.style.display = 'none'; };
    return Q;
  };
  function wrapText(str, x, y, maxW, px, color) {
    g.save(); g.font = font(px); var words = String(str).split(' '), lines = [], cur = '';
    words.forEach(function (w) { var t = cur ? cur + ' ' + w : w; if (g.measureText(t).width > maxW && cur) { lines.push(cur); cur = w; } else cur = t; });
    if (cur) lines.push(cur); g.restore();
    lines.slice(0, 4).forEach(function (l, i) { text(l, x, y + (i - (Math.min(lines.length, 4) - 1) / 2) * px * 1.25, px, color); });
  }

  // ---------------------------------------------------------------- 🏒 Neon Cyber Air Hockey
  Games.hockey = function () {
    var A = { title: '🏒 NEON AIR HOCKEY', hint: 'Drag your paddle · first to 5', TW: 1, TH: 1.6, PR: 0.075, KR: 0.045, GOAL: 0.36, score: [0, 0], trail: [], lastSend: 0, flash: null };
    // Table coordinates: player 0 (host) defends the bottom (y = TH), player 1 the top (y = 0).
    var puck = { x: 0.5, y: 0.8, vx: 0, vy: 0 }, pad = [{ x: 0.5, y: 1.4, vx: 0, vy: 0, tx: 0.5, ty: 1.4 }, { x: 0.5, y: 0.2, vx: 0, vy: 0, tx: 0.5, ty: 0.2 }];
    var flip = meIdx === 1 && mode !== 'local'; // guest sees its own side at the bottom
    var resetAt = 0, served = false, snap = null, touchOwner = {};
    A.sub = function () { return P(0).name.slice(0, 10) + '  ' + A.score[0] + ' : ' + A.score[1] + '  ' + P(1).name.slice(0, 10); };
    function geom() { var s = Math.min(W / A.TW, (H - 120) / A.TH) * 0.94, w = A.TW * s, h = A.TH * s; return { s: s, x: (W - w) / 2, y: 70 + (H - 90 - h) / 2, w: w, h: h }; }
    function toScreen(x, y) { var gm = geom(); if (flip) { x = A.TW - x; y = A.TH - y; } return { x: gm.x + x * gm.s, y: gm.y + y * gm.s }; }
    function toTable(sx, sy) { var gm = geom(); var x = (sx - gm.x) / gm.s, y = (sy - gm.y) / gm.s; if (flip) { x = A.TW - x; y = A.TH - y; } return { x: x, y: y }; }
    function serve(toward) { puck.x = 0.5; puck.y = A.TH / 2; puck.vx = rand(-0.15, 0.15); puck.vy = toward === 0 ? 0.35 : -0.35; served = true; }
    function sim(dt) {
      // paddles chase targets (smooth, speed-limited) and stay in their half
      pad.forEach(function (p, i) {
        var minY = i === 0 ? A.TH / 2 + A.PR : A.PR, maxY = i === 0 ? A.TH - A.PR : A.TH / 2 - A.PR;
        var tx = clamp(p.tx, A.PR, A.TW - A.PR), ty = clamp(p.ty, minY, maxY);
        var nx = lerp(p.x, tx, Math.min(1, dt * 28)), ny = lerp(p.y, ty, Math.min(1, dt * 28));
        p.vx = (nx - p.x) / dt; p.vy = (ny - p.y) / dt; p.x = nx; p.y = ny;
      });
      if (!served) return;
      puck.vx *= Math.pow(0.82, dt); puck.vy *= Math.pow(0.82, dt);
      var sp = Math.sqrt(puck.vx * puck.vx + puck.vy * puck.vy), MAX = 3.2;
      if (sp > MAX) { puck.vx *= MAX / sp; puck.vy *= MAX / sp; }
      puck.x += puck.vx * dt; puck.y += puck.vy * dt;
      if (puck.x < A.KR) { puck.x = A.KR; puck.vx = Math.abs(puck.vx); bounce(); }
      if (puck.x > A.TW - A.KR) { puck.x = A.TW - A.KR; puck.vx = -Math.abs(puck.vx); bounce(); }
      var inGoal = Math.abs(puck.x - 0.5) < A.GOAL / 2;
      if (puck.y < A.KR) { if (inGoal) { if (puck.y < -A.KR) goal(0); } else { puck.y = A.KR; puck.vy = Math.abs(puck.vy); bounce(); } }
      if (puck.y > A.TH - A.KR) { if (inGoal) { if (puck.y > A.TH + A.KR) goal(1); } else { puck.y = A.TH - A.KR; puck.vy = -Math.abs(puck.vy); bounce(); } }
      pad.forEach(function (p) {
        var d = dist(puck.x, puck.y, p.x, p.y), min = A.PR + A.KR;
        if (d < min && d > 0) {
          var nx = (puck.x - p.x) / d, ny = (puck.y - p.y) / d;
          puck.x = p.x + nx * min; puck.y = p.y + ny * min;
          var rvx = puck.vx - p.vx, rvy = puck.vy - p.vy, dot = rvx * nx + rvy * ny;
          if (dot < 0) { puck.vx -= 1.9 * dot * nx; puck.vy -= 1.9 * dot * ny; }
          puck.vx += p.vx * 0.35; puck.vy += p.vy * 0.35;
          var s = toScreen(puck.x, puck.y); hitFx(s.x, s.y, Math.min(1, Math.sqrt(puck.vx * puck.vx + puck.vy * puck.vy) / 2.5));
          if (live && isHost) Net.send({ k: 'hit', x: puck.x, y: puck.y });
        }
      });
    }
    function bounce() { Sfx.wall(); }
    function hitFx(x, y, p) { Sfx.hit(p); burst(x, y, 10 + (p * 14 | 0), [CYAN, PINK, '#fff'], 200 + p * 200); if (p > 0.5) shake(3 * p, 140); haptic('tick'); }
    function goal(scorer) {
      if (!served) return; served = false;
      A.score[scorer]++; A.flash = { who: scorer, at: now() }; Sfx.goal(); shake(8, 400); haptic('goal');
      var s = toScreen(0.5, scorer === 0 ? 0 : A.TH); burst(s.x, s.y, 60, [scorer === 0 ? PINK : CYAN, GOLD, '#fff'], 380);
      if (live && isHost) Net.send({ k: 'gl', s: A.score, w: scorer });
      if (A.score[scorer] >= 5) { if (!live || isHost) setTimeout(function () { finish(scorer, [scorer, 1 - scorer], A.score[0] + ' – ' + A.score[1]); }, 900); return; }
      resetAt = now() + 1100; puck.x = 0.5; puck.y = A.TH / 2; puck.vx = puck.vy = 0; A.nextServe = 1 - scorer;
    }
    function bot(dt) {
      var p = pad[1], speedK = 0.85;
      if (puck.y < A.TH / 2 + 0.1) { p.tx = puck.x + puck.vx * 0.05; p.ty = puck.vy < 0 ? Math.max(A.PR, puck.y - 0.12) : puck.y - 0.02; }
      else { p.tx = lerp(p.tx, 0.5 + (puck.x - 0.5) * 0.4, dt * 3); p.ty = lerp(p.ty, 0.18, dt * 3); }
      p.tx = lerp(p.x, p.tx, speedK); p.ty = lerp(p.y, p.ty, speedK);
    }
    A.go = function () { serve(Math.random() < 0.5 ? 0 : 1); };
    A.down = function (pt) { touchOwner[pt.id] = whichPad(pt); A.move(pt); };
    A.move = function (pt) {
      var who = touchOwner[pt.id]; if (who == null) who = touchOwner[pt.id] = whichPad(pt);
      if (who < 0) return;
      var tt = toTable(pt.x, pt.y - 30); pad[who].tx = tt.x; pad[who].ty = tt.y;
    };
    A.up = function (pt) { delete touchOwner[pt.id]; };
    function whichPad(pt) {
      if (mode === 'local') { var tt = toTable(pt.x, pt.y); return tt.y > A.TH / 2 ? 0 : 1; }
      return meIdx;
    }
    A.net = function (d) {
      if (d.k === 'pd' && isHost) { pad[1].tx = d.x; pad[1].ty = d.y; }
      else if (d.k === 'st' && !isHost) { snap = d; snap.rt = now(); A.score = d.s || A.score; served = !!d.v; }
      else if (d.k === 'gl' && !isHost) { A.score = d.s; A.flash = { who: d.w, at: now() }; Sfx.goal(); shake(8, 400); haptic('goal'); var s = toScreen(0.5, d.w === 0 ? 0 : A.TH); burst(s.x, s.y, 60, [d.w === 0 ? PINK : CYAN, GOLD], 380); }
      else if (d.k === 'hit' && !isHost) { var s2 = toScreen(d.x, d.y); hitFx(s2.x, s2.y, 0.6); }
    };
    var acc = 0;
    A.update = function (dt, playing) {
      if (!playing) return;
      if (!live || isHost) {
        if (mode === 'bot') bot(dt);
        if (!served && resetAt && now() > resetAt) { resetAt = 0; serve(A.nextServe); }
        acc += dt; var step = 1 / 120; while (acc >= step) { sim(step); acc -= step; }
        if (live && now() - A.lastSend > 33) { A.lastSend = now(); Net.send({ k: 'st', px: +puck.x.toFixed(4), py: +puck.y.toFixed(4), vx: +puck.vx.toFixed(3), vy: +puck.vy.toFixed(3), ax: +pad[0].x.toFixed(4), ay: +pad[0].y.toFixed(4), s: A.score, v: served ? 1 : 0 }); }
      } else {
        // guest: own paddle locally (instant feel), host paddle + puck from snapshots with extrapolation
        var p = pad[1], minY = A.PR, maxY = A.TH / 2 - A.PR;
        var tx = clamp(p.tx, A.PR, A.TW - A.PR), ty = clamp(p.ty, minY, maxY);
        p.x = lerp(p.x, tx, Math.min(1, dt * 28)); p.y = lerp(p.y, ty, Math.min(1, dt * 28));
        if (now() - A.lastSend > 33) { A.lastSend = now(); Net.send({ k: 'pd', x: +p.x.toFixed(4), y: +p.y.toFixed(4) }); }
        if (snap) {
          var age = Math.min(0.12, (now() - snap.rt) / 1000);
          var ex = snap.px + snap.vx * age, ey = snap.py + snap.vy * age;
          puck.x = lerp(puck.x, ex, Math.min(1, dt * 20)); puck.y = lerp(puck.y, ey, Math.min(1, dt * 20));
          pad[0].x = lerp(pad[0].x, snap.ax, Math.min(1, dt * 18)); pad[0].y = lerp(pad[0].y, snap.ay, Math.min(1, dt * 18));
        }
      }
      A.trail.push({ x: puck.x, y: puck.y }); if (A.trail.length > 14) A.trail.shift();
    };
    A.draw = function () {
      var t = now(); g.fillStyle = BG; g.fillRect(0, 0, W, H);
      var gm = geom();
      g.save(); rrect(gm.x, gm.y, gm.w, gm.h, 26); g.fillStyle = '#0c0410'; g.fill();
      g.lineWidth = 3; g.strokeStyle = 'rgba(255,46,154,0.9)'; g.stroke(); g.clip();
      // ice grid
      g.strokeStyle = 'rgba(46,242,255,0.06)'; g.lineWidth = 1;
      for (var i = 1; i < 10; i++) { g.beginPath(); g.moveTo(gm.x + gm.w * i / 10, gm.y); g.lineTo(gm.x + gm.w * i / 10, gm.y + gm.h); g.stroke(); }
      for (i = 1; i < 16; i++) { g.beginPath(); g.moveTo(gm.x, gm.y + gm.h * i / 16); g.lineTo(gm.x + gm.w, gm.y + gm.h * i / 16); g.stroke(); }
      // centre line + circle
      g.strokeStyle = 'rgba(176,77,255,0.6)'; g.lineWidth = 2;
      g.beginPath(); g.moveTo(gm.x, gm.y + gm.h / 2); g.lineTo(gm.x + gm.w, gm.y + gm.h / 2); g.stroke();
      g.beginPath(); g.arc(gm.x + gm.w / 2, gm.y + gm.h / 2, gm.s * 0.16, 0, TAU); g.stroke();
      // goals
      var gw = A.GOAL * gm.s;
      [[gm.y, flip ? 0 : 1], [gm.y + gm.h, flip ? 1 : 0]].forEach(function (gg) {
        var owner = gg[1], col = owner === 0 ? PINK : CYAN;
        drawGlow(col, gm.x + gm.w / 2, gg[0], gw * 0.8, 0.7);
        g.fillStyle = col; g.fillRect(gm.x + gm.w / 2 - gw / 2, gg[0] - 3, gw, 6);
      });
      // trail
      g.globalCompositeOperation = 'lighter';
      A.trail.forEach(function (p, k) { var s = toScreen(p.x, p.y); g.globalAlpha = k / A.trail.length * 0.5; g.fillStyle = CYAN; g.beginPath(); g.arc(s.x, s.y, A.KR * gm.s * (k / A.trail.length), 0, TAU); g.fill(); });
      g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
      // puck
      var ps = toScreen(puck.x, puck.y);
      drawGlow('#ffffff', ps.x, ps.y, A.KR * gm.s * 2.6, 0.6);
      g.fillStyle = '#f2f2ff'; g.beginPath(); g.arc(ps.x, ps.y, A.KR * gm.s, 0, TAU); g.fill();
      g.fillStyle = '#2a2236'; g.beginPath(); g.arc(ps.x, ps.y, A.KR * gm.s * 0.6, 0, TAU); g.fill();
      // paddles
      pad.forEach(function (p, i) {
        var s = toScreen(p.x, p.y), col = i === 0 ? PINK : CYAN, r = A.PR * gm.s;
        drawGlow(col, s.x, s.y, r * 2.4, 0.7);
        g.fillStyle = col; g.beginPath(); g.arc(s.x, s.y, r, 0, TAU); g.fill();
        g.fillStyle = 'rgba(20,4,13,0.8)'; g.beginPath(); g.arc(s.x, s.y, r * 0.62, 0, TAU); g.fill();
        g.fillStyle = col; g.beginPath(); g.arc(s.x, s.y, r * 0.32, 0, TAU); g.fill();
      });
      g.restore();
      // score labels
      var me = flip ? 1 : 0, op = 1 - me;
      text(String(A.score[op]), gm.x + gm.w - 24, gm.y + gm.h / 2 - 28, 30, op === 0 ? PINK : CYAN, 'center', 0.85);
      text(String(A.score[me]), gm.x + gm.w - 24, gm.y + gm.h / 2 + 30, 30, me === 0 ? PINK : CYAN, 'center', 0.85);
      text(P(op).name.slice(0, 14), gm.x + 14, gm.y + gm.h / 2 - 20, 12, 'rgba(255,255,255,0.6)', 'left');
      text(P(me).name.slice(0, 14) + (mode === 'local' ? '' : ' (you)'), gm.x + 14, gm.y + gm.h / 2 + 20, 12, 'rgba(255,255,255,0.6)', 'left');
      if (A.flash && t - A.flash.at < 1100) { var q = (t - A.flash.at) / 1100; text('GOAL!', W / 2, H / 2, 64 * (1 + q * 0.3), A.flash.who === 0 ? PINK : CYAN, 'center', 1 - q, '#fff'); }
    };
    return A;
  };

  // ---------------------------------------------------------------- 🌀 Warden Arena Survival
  Games.arena = function () {
    var S = { title: '🌀 THRUM ARENA', hint: 'Drag anywhere to move · dodge everything', me: null, others: {}, alive: [], deadAt: [], hazards: [], sched: [], lastSend: 0, t0: 0 };
    var rng = mulberry(CFG.seed);
    // deterministic hazard schedule (same on every phone)
    (function () {
      var t = 900, k = 0;
      while (t < 180000) {
        var gap = Math.max(380, 1400 - t / 60), type = rng() < 0.5 ? 'boom' : 'arrow';
        if (t > 30000 && rng() < 0.25) type = 'volley';
        S.sched.push({ t: t, type: type, a: rng(), b: rng(), c: rng(), d: rng(), k: k++ });
        t += gap * (0.6 + rng() * 0.8);
      }
    })();
    var R = 0.028;
    var pos = players.map(function (_, i) { var a = i / players.length * TAU; return { x: 0.5 + Math.cos(a) * 0.25, y: 0.5 + Math.sin(a) * 0.25, tx: 0, ty: 0, vx: 0, vy: 0 }; });
    players.forEach(function (_, i) { S.alive[i] = true; S.deadAt[i] = 0; });
    S.sub = function () { var n = S.alive.filter(Boolean).length; return n + ' alive · ' + (S.t0 ? ((now() - S.t0) / 1000).toFixed(1) : '0.0') + 's'; };
    function geom() { var s = Math.min(W - 24, H - 140), x = (W - s) / 2, y = 80 + (H - 100 - s) / 2; return { s: s, x: x, y: y }; }
    function hazardAt(h, el) {
      // el = ms since the hazard started
      if (h.type === 'boom') { var warn = 900; if (el < warn) return { warn: el / warn }; var q = (el - warn) / 1100; if (q > 1) return null; return { r: 0.04 + q * 0.30, q: q }; }
      var warnA = 750; if (el < warnA) return { warn: el / warnA };
      var q2 = (el - warnA) / 1300; if (q2 > 1) return null; return { q: q2 };
    }
    function arrowLine(h, off) {
      var side = (h.a * 4) | 0, u = 0.1 + h.b * 0.8, v = 0.1 + h.c * 0.8, s, e;
      if (side === 0) { s = { x: -0.1, y: u }; e = { x: 1.1, y: v }; } else if (side === 1) { s = { x: 1.1, y: u }; e = { x: -0.1, y: v }; }
      else if (side === 2) { s = { x: u, y: -0.1 }; e = { x: v, y: 1.1 }; } else { s = { x: u, y: 1.1 }; e = { x: v, y: -0.1 }; }
      if (off) { var dx = e.x - s.x, dy = e.y - s.y, L = Math.sqrt(dx * dx + dy * dy), nx = -dy / L * off, ny = dx / L * off; s = { x: s.x + nx, y: s.y + ny }; e = { x: e.x + nx, y: e.y + ny }; }
      return { s: s, e: e };
    }
    function segDist(px, py, ax, ay, bx, by) { var dx = bx - ax, dy = by - ay, l = dx * dx + dy * dy, t = l ? clamp(((px - ax) * dx + (py - ay) * dy) / l, 0, 1) : 0; return dist(px, py, ax + dx * t, ay + dy * t); }
    function danger(x, y, el0) {
      // is (x,y) hit at time el0 (ms since GO)?
      for (var i = 0; i < S.sched.length; i++) {
        var h = S.sched[i]; if (h.t > el0) break; var el = el0 - h.t; if (el > 3000) continue;
        var st = hazardAt(h, el); if (!st || st.warn != null) continue;
        if (h.type === 'boom') { var cx = 0.15 + h.b * 0.7, cy = 0.15 + h.c * 0.7; if (Math.abs(dist(x, y, cx, cy) - st.r) < 0.022 + R) return true; }
        else {
          var offs = h.type === 'volley' ? [-0.09, 0, 0.09] : [0];
          for (var o = 0; o < offs.length; o++) {
            var ln = arrowLine(h, offs[o]), ax = lerp(ln.s.x, ln.e.x, st.q), ay = lerp(ln.s.y, ln.e.y, st.q), bx = lerp(ln.s.x, ln.e.x, Math.max(0, st.q - 0.06)), by = lerp(ln.s.y, ln.e.y, Math.max(0, st.q - 0.06));
            if (segDist(x, y, ax, ay, bx, by) < R + 0.008) return true;
          }
        }
      }
      return false;
    }
    function kill(i, el) {
      if (!S.alive[i]) return; S.alive[i] = false; S.deadAt[i] = el;
      var gm = geom(); burst(gm.x + pos[i].x * gm.s, gm.y + pos[i].y * gm.s, 40, [colorOf(i), '#fff', CYAN], 300);
      if (i === meIdx) { Sfx.dead(); shake(9, 400); haptic('boom'); } else Sfx.zap();
      if (controls(i) && live) Net.send({ k: 'dd', u: P(i).id, t: el });
      checkEnd();
    }
    function checkEnd() {
      if (!(isHost || !live)) return;
      var alive = []; S.alive.forEach(function (a, i) { if (a) alive.push(i); });
      if (alive.length <= (players.length > 1 ? 1 : 0)) {
        var w = alive.length === 1 ? alive[0] : S.deadAt.indexOf(Math.max.apply(null, S.deadAt));
        var rank = players.map(function (_, i) { return i; }).sort(function (a, b) { var da = S.alive[a] ? 1e9 : S.deadAt[a], db = S.alive[b] ? 1e9 : S.deadAt[b]; return db - da; });
        setTimeout(function () { finish(w, rank, 'Survived ' + ((S.alive[w] ? now() - S.t0 : S.deadAt[w]) / 1000).toFixed(1) + 's'); }, 900);
        S.ended = true;
      }
    }
    S.go = function () { S.t0 = now(); };
    S.down = function (p) { };
    S.move = function (p) {
      if (!S.alive[meIdx] || p.dx == null) return;
      var gm = geom(); pos[meIdx].x = clamp(pos[meIdx].x + p.dx / gm.s * 1.25, R, 1 - R); pos[meIdx].y = clamp(pos[meIdx].y + p.dy / gm.s * 1.25, R, 1 - R);
    };
    S.net = function (d, from) {
      var i = idxOf(from); if (i < 0) return;
      if (d.k === 'ps') { pos[i].tx = d.x; pos[i].ty = d.y; pos[i].has = true; }
      else if (d.k === 'dd') { var j = idxOf(d.u); if (j >= 0) kill(j, d.t); }
    };
    function warned(x, y, el0) {
      // penalty for standing inside a hazard that is still telegraphing
      var pen = 0;
      for (var i = 0; i < S.sched.length; i++) {
        var h = S.sched[i]; if (h.t > el0 + 200) break; var e = el0 - h.t; if (e > 3000) continue;
        var st = hazardAt(h, Math.max(0, e)); if (!st) continue;
        if (h.type === 'boom') { var d = dist(x, y, 0.15 + h.b * 0.7, 0.15 + h.c * 0.7); if (d < 0.38) pen += (0.38 - d) * 60; }
        else if (st.warn != null) { var offs = h.type === 'volley' ? [-0.09, 0, 0.09] : [0]; for (var o = 0; o < offs.length; o++) { var ln = arrowLine(h, offs[o]); var sd = segDist(x, y, ln.s.x, ln.s.y, ln.e.x, ln.e.y); if (sd < 0.07) pen += (0.07 - sd) * 400; } }
      }
      return pen;
    }
    function botAI(i, el, dt) {
      var p = pos[i]; if (!S.alive[i]) return;
      var best = null, bs = 1e9;
      if (!p.think || el - p.think > 90) {
        p.think = el;
        for (var k = 0; k < 17; k++) {
          var a = k / 16 * TAU, rr = k === 16 ? 0 : (k % 2 ? 0.07 : 0.15), nx = clamp(p.x + Math.cos(a) * rr, R, 1 - R), ny = clamp(p.y + Math.sin(a) * rr, R, 1 - R);
          var sc = (danger(nx, ny, el + 150) ? 100 : 0) + (danger(nx, ny, el + 350) ? 50 : 0) + (danger(nx, ny, el + 650) ? 20 : 0) + warned(nx, ny, el) + dist(nx, ny, 0.5, 0.5) * 1.5 + Math.random() * 0.5;
          if (sc < bs) { bs = sc; best = { x: nx, y: ny }; }
        }
        p.goal = best;
      }
      best = p.goal || { x: p.x, y: p.y };
      // bots are human-ish: they react a bit slower as the match heats up
      var skill = Math.max(0.35, 1 - el / 120000), sp = 0.62 * skill * dt, dx = best.x - p.x, dy = best.y - p.y, L = Math.sqrt(dx * dx + dy * dy);
      if (L > 1e-4) { var m = Math.min(1, sp / L); p.x += dx * m; p.y += dy * m; }
    }
    S.update = function (dt, playing) {
      if (!playing || S.ended) return;
      var el = now() - S.t0;
      players.forEach(function (_, i) {
        if (isBot(i) && isHost) botAI(i, el, dt);
        if (!controls(i) && pos[i].has) { pos[i].x = lerp(pos[i].x, pos[i].tx, Math.min(1, dt * 12)); pos[i].y = lerp(pos[i].y, pos[i].ty, Math.min(1, dt * 12)); }
        if (controls(i) && S.alive[i] && danger(pos[i].x, pos[i].y, el)) kill(i, el);
      });
      if (live && now() - S.lastSend > 66 && S.alive[meIdx]) { S.lastSend = now(); Net.send({ k: 'ps', x: +pos[meIdx].x.toFixed(4), y: +pos[meIdx].y.toFixed(4) }); }
    };
    var veins = null;
    function buildVeins(s) {
      var c = document.createElement('canvas'); c.width = c.height = Math.ceil(s * DPR); var x = c.getContext('2d'); x.scale(DPR, DPR);
      x.fillStyle = '#04171a'; x.fillRect(0, 0, s, s);
      var r = mulberry(7); for (var i = 0; i < 420; i++) { x.fillStyle = r() < 0.7 ? 'rgba(11,58,65,0.9)' : 'rgba(46,242,226,0.18)'; var px = r() * s, py = r() * s, w = 3 + r() * 9; x.fillRect(px, py, w, w); }
      x.strokeStyle = 'rgba(46,242,226,0.22)'; x.lineWidth = 2;
      for (i = 0; i < 26; i++) { x.beginPath(); var vx = r() * s, vy = r() * s; x.moveTo(vx, vy); for (var k = 0; k < 6; k++) { vx += (r() - 0.5) * 60; vy += (r() - 0.5) * 60; x.lineTo(vx, vy); } x.stroke(); }
      return c;
    }
    S.draw = function () {
      var t = now(), el = S.t0 ? t - S.t0 : -1; g.fillStyle = '#020a0c'; g.fillRect(0, 0, W, H);
      var gm = geom();
      if (!veins || veins.s !== gm.s) { veins = buildVeins(gm.s); veins.s = gm.s; }
      g.drawImage(veins, gm.x, gm.y, gm.s, gm.s);
      g.strokeStyle = 'rgba(46,242,226,0.7)'; g.lineWidth = 2; g.strokeRect(gm.x, gm.y, gm.s, gm.s);
      function X(v) { return gm.x + v * gm.s; } function Y(v) { return gm.y + v * gm.s; }
      if (el >= 0) for (var i = 0; i < S.sched.length; i++) {
        var h = S.sched[i]; if (h.t > el) break; var e = el - h.t; if (e > 3000) continue;
        var st = hazardAt(h, e); if (!st) continue;
        if (h.type === 'boom') {
          var cx = X(0.15 + h.b * 0.7), cy = Y(0.15 + h.c * 0.7);
          if (st.warn != null) { g.strokeStyle = 'rgba(46,242,255,' + (0.3 + 0.5 * Math.sin(st.warn * 20)) + ')'; g.setLineDash([6, 6]); g.lineWidth = 2; g.beginPath(); g.arc(cx, cy, 16 + st.warn * 10, 0, TAU); g.stroke(); g.strokeStyle = 'rgba(46,242,255,' + (0.12 + 0.18 * st.warn) + ')'; g.beginPath(); g.arc(cx, cy, 0.34 * gm.s, 0, TAU); g.stroke(); g.setLineDash([]); drawGlow(CYAN, cx, cy, 30, 0.4 * st.warn); }
          else {
            if (!h.played) { h.played = true; Sfx.boom(); shake(2, 160); }
            g.strokeStyle = 'rgba(127,251,255,' + (1 - st.q) + ')'; g.lineWidth = 0.044 * gm.s; g.beginPath(); g.arc(cx, cy, st.r * gm.s, 0, TAU); g.stroke();
            g.strokeStyle = 'rgba(46,242,255,' + (0.25 * (1 - st.q)) + ')'; g.lineWidth = 0.09 * gm.s; g.beginPath(); g.arc(cx, cy, st.r * gm.s, 0, TAU); g.stroke();
          }
        } else {
          var offs = h.type === 'volley' ? [-0.09, 0, 0.09] : [0];
          offs.forEach(function (o) {
            var ln = arrowLine(h, o);
            if (st.warn != null) { g.strokeStyle = 'rgba(255,77,109,' + (0.25 + 0.4 * st.warn) + ')'; g.setLineDash([8, 8]); g.lineWidth = 2; g.beginPath(); g.moveTo(X(ln.s.x), Y(ln.s.y)); g.lineTo(X(ln.e.x), Y(ln.e.y)); g.stroke(); g.setLineDash([]); }
            else {
              if (!h.played) { h.played = true; Sfx.zap(); }
              var ax = X(lerp(ln.s.x, ln.e.x, st.q)), ay = Y(lerp(ln.s.y, ln.e.y, st.q)), bx = X(lerp(ln.s.x, ln.e.x, Math.max(0, st.q - 0.06))), by = Y(lerp(ln.s.y, ln.e.y, Math.max(0, st.q - 0.06)));
              g.strokeStyle = '#f4f4f4'; g.lineWidth = 3; g.beginPath(); g.moveTo(ax, ay); g.lineTo(bx, by); g.stroke();
              drawGlow('#8ff7ff', ax, ay, 14, 0.8);
            }
          });
        }
      }
      players.forEach(function (p, i) {
        var x = X(pos[i].x), y = Y(pos[i].y), col = colorOf(i), r = R * gm.s;
        if (!S.alive[i]) { text('💀', x, y, 18, '#fff', 'center', 0.6); return; }
        drawGlow(col, x, y, r * 3, i === meIdx ? 0.9 : 0.55);
        g.fillStyle = col; g.beginPath(); g.arc(x, y, r, 0, TAU); g.fill();
        g.fillStyle = '#fff'; g.beginPath(); g.arc(x - r * 0.3, y - r * 0.3, r * 0.3, 0, TAU); g.fill();
        text(i === meIdx ? 'YOU' : p.name.slice(0, 8), x, y - r - 10, 10, col);
      });
      if (!S.alive[meIdx] && phase === 'play') text('ELIMINATED — spectating', W / 2, H - 26, 14, '#ff7ac1');
    };
    return S;
  };

  // ---------------------------------------------------------------- 🐉 Ender Dragon Flappy Race
  Games.flappy = function () {
    var F = { title: '🐉 DRAGON FLAPPY RACE', hint: 'Tap to flap · furthest distance wins', towers: [], lastSend: 0, t0: 0 };
    var rng = mulberry(CFG.seed);
    for (var i = 0; i < 400; i++) { var gap = Math.max(0.21, 0.31 - i * 0.0015); F.towers.push({ x: 1.1 + i * 0.62, c: 0.22 + rng() * 0.56, gap: gap }); }
    var st = players.map(function () { return { y: 0.45, vy: 0, d: 0, alive: true, flaps: 0, ty: 0.45, td: 0, has: false }; });
    var G = 2.5, FLAP = -0.78, DW = 0.07, DH = 0.05;
    F.sub = function () { return Math.floor(st[meIdx].d * 10) + ' m · ' + st.filter(function (s) { return s.alive; }).length + ' flying'; };
    function speed(el) { return 0.42 + el / 1000 * 0.004; }
    function collide(s) {
      if (s.y < DH / 2 || s.y > 1 - DH / 2) return true;
      var x = s.d + 0.25;
      for (var i = 0; i < F.towers.length; i++) {
        var tw = F.towers[i]; if (tw.x - x > 0.2) break; if (x - tw.x > 0.2) continue;
        if (Math.abs(x - tw.x) < 0.06 + DW / 2) { if (s.y - DH / 2 < tw.c - tw.gap / 2 || s.y + DH / 2 > tw.c + tw.gap / 2) return true; }
      }
      return false;
    }
    function crash(i) {
      var s = st[i]; if (!s.alive) return; s.alive = false;
      if (i === meIdx) { Sfx.dead(); shake(8, 350); haptic('boom'); burst(W * 0.25, s.y * H, 40, [VIOLET, '#000', PINK], 300); }
      if (controls(i) && live) Net.send({ k: 'fd', u: P(i).id, d: s.d, f: s.flaps });
      check();
    }
    function check() {
      if (!(isHost || !live)) return;
      var elapsed = now() - F.t0;
      var any = st.some(function (s) { return s.alive; });
      if (any && elapsed < 120000) return;
      var rank = players.map(function (_, i) { return i; }).sort(function (a, b) { return (st[b].d - st[a].d) || (st[a].flaps - st[b].flaps); });
      F.ended = true;
      setTimeout(function () { finish(rank[0], rank, Math.floor(st[rank[0]].d * 10) + ' m flown'); }, 900);
    }
    function flap(i) { var s = st[i]; if (!s.alive) return; s.vy = FLAP; s.flaps++; if (i === meIdx) { Sfx.flap(); } }
    F.go = function () { F.t0 = now(); };
    F.down = function () { flap(meIdx); };
    F.net = function (d, from) {
      var i = idxOf(from); if (i < 0) return;
      if (d.k === 'fp') { st[i].td = d.d; st[i].ty = d.y; st[i].flaps = d.f || st[i].flaps; st[i].has = true; }
      else if (d.k === 'fd') { var j = idxOf(d.u); if (j >= 0) { st[j].d = d.d; st[j].flaps = d.f || st[j].flaps; st[j].alive = true; crash(j); } }
    };
    function botThink(i, el) {
      var s = st[i], x = s.d + 0.25, next = null;
      for (var k = 0; k < F.towers.length; k++) if (F.towers[k].x + 0.06 > x) { next = F.towers[k]; break; }
      var target = next ? next.c + 0.03 : 0.5, err = Math.min(0.09, el / 1000 * 0.0012) * (i % 2 ? 1 : -1);
      if (s.y > target + err && s.vy > -0.1 && Math.random() < 0.5) flap(i);
    }
    F.update = function (dt, playing) {
      if (!playing || F.ended) return;
      var el = now() - F.t0, v = speed(el);
      st.forEach(function (s, i) {
        if (controls(i)) {
          if (!s.alive) return;
          if (isBot(i)) botThink(i, el);
          s.vy += G * dt; s.y += s.vy * dt; s.d += v * dt;
          if (collide(s)) crash(i);
        } else if (s.has) { s.d = lerp(s.d, s.td + (s.alive ? v * 0.05 : 0), Math.min(1, dt * 10)); s.y = lerp(s.y, s.ty, Math.min(1, dt * 12)); }
      });
      if (live && now() - F.lastSend > 80 && st[meIdx].alive) { F.lastSend = now(); Net.send({ k: 'fp', d: +st[meIdx].d.toFixed(3), y: +st[meIdx].y.toFixed(3), f: st[meIdx].flaps }); }
      if (el > 120000) check();
    };
    function drawDragon(x, y, sc, col, alpha, flapT) {
      g.save(); g.globalAlpha = alpha; g.translate(x, y); g.scale(sc, sc);
      var wing = Math.sin(flapT) * 0.9;
      g.fillStyle = '#3a1d5c'; g.beginPath(); g.moveTo(-6, -2); g.lineTo(-22, -16 - wing * 14); g.lineTo(6, -4); g.fill();
      g.fillStyle = '#141414'; g.fillRect(-18, -6, 30, 12); g.fillRect(10, -9, 14, 12); g.fillRect(-28, -3, 12, 6);
      g.fillStyle = '#2a2a2a'; for (var k = -14; k < 10; k += 6) g.fillRect(k, -10, 3, 4);
      g.fillStyle = col; g.fillRect(18, -6, 4, 3);
      g.fillStyle = '#4a2a6e'; g.beginPath(); g.moveTo(-4, -2); g.lineTo(-16, -20 - wing * 18); g.lineTo(8, -4); g.fill();
      g.restore();
    }
    F.draw = function () {
      var t = now(); bgGradient('#1a0b2a', '#06020c');
      for (var s = 0; s < 60; s++) { var sx = ((s * 131 - st[meIdx].d * 40 * (s % 3 + 1)) % W + W) % W, sy = (s * 71) % H; g.fillStyle = s % 5 ? 'rgba(255,255,255,0.35)' : 'rgba(176,77,255,0.6)'; g.fillRect(sx, sy, 2, 2); }
      var me = st[meIdx], camX = me.d, scale = W / 1.0;
      function SX(d) { return W * 0.25 + (d - camX) * scale; }
      F.towers.forEach(function (tw) {
        var x = SX(tw.x - 0.25); if (x < -60 || x > W + 60) return;
        var w = 0.12 * scale, top = (tw.c - tw.gap / 2) * H, bot = (tw.c + tw.gap / 2) * H;
        g.fillStyle = '#120d1a'; g.fillRect(x - w / 2, 0, w, top); g.fillRect(x - w / 2, bot, w, H - bot);
        g.fillStyle = 'rgba(176,77,255,0.5)'; for (var k = 0; k < 8; k++) { g.fillRect(x - w / 2 + ((k * 13) % w), (k * 37) % Math.max(1, top), 4, 4); g.fillRect(x - w / 2 + ((k * 17) % w), bot + (k * 41) % Math.max(1, H - bot), 4, 4); }
        g.fillStyle = '#2b1f3d'; g.fillRect(x - w / 2 - 4, top - 10, w + 8, 10); g.fillRect(x - w / 2 - 4, bot, w + 8, 10);
        drawGlow(VIOLET, x, top, 20, 0.5); drawGlow(VIOLET, x, bot, 20, 0.5);
      });
      // ghosts first
      st.forEach(function (s, i) {
        if (i === meIdx) return; var x = SX(s.d); if (x < -40 || x > W + 40) return;
        drawDragon(x, s.y * H, 1.1, colorOf(i), s.alive ? 0.42 : 0.18, t / 70 + i);
        text(P(i).name.slice(0, 8) + ' ' + Math.floor(s.d * 10) + 'm', x, s.y * H - 28, 10, colorOf(i), 'center', 0.7);
      });
      drawGlow(PINK, W * 0.25, me.y * H, 30, 0.4);
      drawDragon(W * 0.25, me.y * H, 1.3, '#e064ff', me.alive ? 1 : 0.4, me.alive ? t / 60 : 0);
      if (!me.alive && phase === 'play') text('CRASHED — ' + Math.floor(me.d * 10) + ' m · watching the race', W / 2, H - 30, 14, '#ff7ac1');
      // mini leaderboard
      var order = players.map(function (_, i) { return i; }).sort(function (a, b) { return st[b].d - st[a].d; });
      order.slice(0, 4).forEach(function (i, k) { text((k === 0 ? '👑 ' : (k + 1) + '. ') + P(i).name.slice(0, 10) + ' ' + Math.floor(st[i].d * 10) + 'm', W - 12, 70 + k * 18, 11, colorOf(i), 'right', st[i].alive ? 1 : 0.5); });
    };
    return F;
  };

  // ---------------------------------------------------------------- ⚡ Beam Clash Tug-of-War
  Games.beam = function () {
    var M = { title: '⚡ BEAM CLASH', hint: 'TAP TAP TAP — push the beam!', p: 0, taps: [0, 0], seen: [0, 0], lastSend: 0, lastTick: 0, rate: [0, 0], botNext: 0 };
    // p in [-1, 1]: -1 = beam blasted player 0's side (player 1 wins), +1 = player 0 wins.
    var flip = meIdx === 1 && mode !== 'local';
    M.sub = function () { return P(0).name.slice(0, 10) + ' vs ' + P(1).name.slice(0, 10); };
    function tap(i) {
      M.taps[i]++; if (i === meIdx || mode === 'local') { Sfx.zap(); }
      var y = clashY(); burst(W / 2 + rand(-20, 20), y, 4, [i === 0 ? CYAN : VIOLET, '#fff'], 220);
      if (M.taps[i] % 6 === 0) shake(2, 90);
    }
    function clashY() { var pp = flip ? -M.p : M.p; var top = 110, bot = H - 90; return lerp(bot, top, (pp + 1) / 2); }
    M.down = function (pt) {
      if (mode === 'local') { tap(pt.y > H / 2 ? 0 : 1); return; }
      tap(meIdx);
    };
    M.net = function (d, from) {
      var i = idxOf(from);
      if (d.k === 'tp' && isHost && i >= 0) { var add = d.n - M.taps[i]; if (add > 0) for (var k = 0; k < Math.min(add, 12); k++) tap(i); }
      else if (d.k === 'bp' && !isHost) { M.p = d.p; if (d.end != null) M.ended = true; }
    };
    M.update = function (dt, playing) {
      if (!playing || M.ended) return;
      var t = now();
      if (isBot(1) && isHost && t > M.botNext) { tap(1); var el = t - goAt; M.botNext = t + 1000 / (5.5 + Math.min(3.5, el / 4000) + Math.sin(t / 700) * 1.5); }
      if (!live || isHost) {
        if (t - M.lastTick > 50) {
          M.lastTick = t;
          var d0 = M.taps[0] - M.seen[0], d1 = M.taps[1] - M.seen[1]; M.seen = M.taps.slice();
          M.rate[0] = lerp(M.rate[0], d0 * 20, 0.3); M.rate[1] = lerp(M.rate[1], d1 * 20, 0.3);
          M.p = clamp(M.p + (d0 - d1) * 0.021, -1, 1);
          if (live) Net.send({ k: 'bp', p: +M.p.toFixed(3) });
          if (Math.abs(M.p) >= 1) {
            M.ended = true; var w = M.p > 0 ? 0 : 1;
            if (live) Net.send({ k: 'bp', p: M.p, end: w });
            shake(14, 700); Sfx.boom(); haptic('boom');
            setTimeout(function () { finish(w, [w, 1 - w], 'Beam overpowered'); }, 1000);
          }
        }
      } else if (t - M.lastSend > 50) { M.lastSend = t; Net.send({ k: 'tp', n: M.taps[meIdx] }); }
    };
    M.draw = function () {
      var t = now(); g.fillStyle = '#07020a'; g.fillRect(0, 0, W, H);
      var y = clashY(), topY = 96, botY = H - 70;
      var bottomCol = flip ? VIOLET : CYAN, topCol = flip ? CYAN : VIOLET;
      // casters
      drawGlow(bottomCol, W / 2, botY, 70, 0.8); drawGlow(topCol, W / 2, topY, 70, 0.8);
      g.fillStyle = bottomCol; g.fillRect(W / 2 - 18, botY - 6, 36, 30); g.fillStyle = topCol; g.fillRect(W / 2 - 18, topY - 24, 36, 30);
      // beams
      var wob = Math.sin(t / 40) * 3;
      function beam(y1, y2, col) {
        var gr = g.createLinearGradient(0, y1, 0, y2); gr.addColorStop(0, col); gr.addColorStop(1, '#ffffff');
        g.save(); g.globalCompositeOperation = 'lighter';
        g.fillStyle = col + '44'; g.fillRect(W / 2 - 26 - wob, Math.min(y1, y2), 52 + wob * 2, Math.abs(y2 - y1));
        g.fillStyle = gr; g.fillRect(W / 2 - 9, Math.min(y1, y2), 18, Math.abs(y2 - y1));
        g.restore();
      }
      beam(botY, y, bottomCol); beam(topY, y, topCol);
      var pulse = 1 + Math.sin(t / 50) * 0.15;
      drawGlow('#ffffff', W / 2, y, 70 * pulse, 0.9); drawGlow(bottomCol, W / 2, y + 10, 60, 0.6); drawGlow(topCol, W / 2, y - 10, 60, 0.6);
      if (Math.random() < 0.6) burst(W / 2, y, 2, [bottomCol, topCol, '#fff'], 260, 300, 3);
      // labels + meters
      var me = flip ? 1 : 0;
      text(P(1 - me).name.slice(0, 16), W / 2, topY - 46, 13, topCol);
      text(P(me).name.slice(0, 16) + (mode === 'local' ? '' : ' (you)'), W / 2, botY + 40, 13, bottomCol);
      if (phase === 'play' && !M.ended) text('TAP!', mode === 'local' ? W * 0.82 : W / 2, mode === 'local' ? H * 0.75 : H * 0.62, 30 + Math.sin(t / 90) * 4, '#fff', 'center', 0.25);
      if (mode === 'local' && phase === 'play') { g.strokeStyle = 'rgba(255,255,255,0.08)'; g.beginPath(); g.moveTo(0, H / 2); g.lineTo(W, H / 2); g.stroke(); }
    };
    return M;
  };

  // ================================================================== public API
  window.Arcade = {
    boot: function (json) {
      var cfg = typeof json === 'string' ? JSON.parse(json) : json;
      CFG = cfg; players = cfg.players || []; mode = cfg.mode || 'bot'; live = mode === 'live';
      meIdx = Math.max(0, idxOf(cfg.me)); isHost = !live || cfg.host === cfg.me;
      Sfx.setOn(cfg.sound !== false);
      var make = Games[cfg.game] || Games.reflex;
      if (game && game.cleanup) game.cleanup();
      parts.length = 0; resultShown = null; cancelled = null; backBtn = null; lastCount = -1;
      game = make(); phase = 'intro'; goAt = now() + (cfg.delay || 3000);
      if (game.resize) game.resize();
      log('boot ' + cfg.game + ' mode=' + mode + ' host=' + isHost + ' me=' + meIdx + '/' + players.length);
    },
    net: function (json) {
      var d = typeof json === 'string' ? JSON.parse(json) : json;
      var from = d._from;
      if (d.k === 'quit') { if (phase !== 'over') { cancelled = { why: 'The host left the match', at: now() }; phase = 'over'; } return; }
      if (game && game.net) try { game.net(d, from); } catch (e) { log('net: ' + e); }
    },
    result: function (json) {
      var r = typeof json === 'string' ? JSON.parse(json) : json;
      var w = idxOf(r.w);
      if (resultShown) { resultShown.pay = r.pay; resultShown.w = w; return; }
      if (game && game.cleanup) game.cleanup();
      showResult(w, r.pay, r.detail);
    },
    debugState: function () { return JSON.stringify({ phase: phase, game: CFG && CFG.game, players: players.length, parts: parts.length }); }
  };

  resize();
  requestAnimationFrame(frame);
  setTimeout(function () { try { B.ready(); } catch (e) {} }, 0);
})();
