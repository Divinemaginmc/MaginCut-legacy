/*
 * Absolution — MOBS-3D stage.
 * A transparent, touch-through three.js layer that sits on top of the chat. Box-built,
 * procedurally textured blocky mobs (no game files are copied) act out MAGIN-X's reactions with
 * anticipation, spring overshoot, particles, environmental lighting, camera shake and a layered
 * Web Audio synth. Kotlin drives it through window.Mobs.play(json) and listens on window.MobBridge.
 */
(function () {
  'use strict';
  var ArrowGlow = { m: null, hex: '#8ff7ff' };

  // ------------------------------------------------------------------ bridge + utils
  var Bridge = window.MobBridge || { cue: function () {}, idle: function () {}, ready: function () {}, log: function () {} };
  function cue(kind, id) { try { Bridge.cue(String(kind), String(id || '')); } catch (e) {} }
  function log(m) { try { Bridge.log(String(m)); } catch (e) {} }

  var PI = Math.PI, TAU = PI * 2;
  function clamp(v, a, b) { return v < a ? a : (v > b ? b : v); }
  function lerp(a, b, t) { return a + (b - a) * t; }
  function now() { return performance.now(); }
  function rand(a, b) { return a + Math.random() * (b - a); }
  function pick(arr) { return arr[(Math.random() * arr.length) | 0]; }

  /** Exact CSS cubic-bezier solver — used for the cubic-bezier(0.34,1.56,0.64,1) spring overshoot. */
  function bezier(x1, y1, x2, y2) {
    function a(p1, p2) { return 1 - 3 * p2 + 3 * p1; }
    function b(p1, p2) { return 3 * p2 - 6 * p1; }
    function c(p1) { return 3 * p1; }
    function calc(t, p1, p2) { return ((a(p1, p2) * t + b(p1, p2)) * t + c(p1)) * t; }
    function slope(t, p1, p2) { return 3 * a(p1, p2) * t * t + 2 * b(p1, p2) * t + c(p1); }
    return function (x) {
      if (x <= 0) return 0; if (x >= 1) return 1;
      var t = x;
      for (var i = 0; i < 8; i++) {
        var s = slope(t, x1, x2); if (Math.abs(s) < 1e-6) break;
        t -= (calc(t, x1, x2) - x) / s;
      }
      t = clamp(t, 0, 1);
      return calc(t, y1, y2);
    };
  }
  var E = {
    spring: bezier(0.34, 1.56, 0.64, 1),
    outCubic: function (t) { return 1 - Math.pow(1 - t, 3); },
    inCubic: function (t) { return t * t * t; },
    inOut: function (t) { return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2; },
    outBack: function (t) { var c1 = 1.9, c3 = c1 + 1; return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2); },
    inBack: function (t) { var c1 = 1.7, c3 = c1 + 1; return c3 * t * t * t - c1 * t * t; },
    outElastic: function (t) { if (t === 0 || t === 1) return t; return Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * (TAU / 3)) + 1; },
    sine: function (t) { return -(Math.cos(PI * t) - 1) / 2; },
    bump: function (t) { return Math.sin(clamp(t, 0, 1) * PI); }
  };
  function rng(seed) {
    var s = (seed >>> 0) || 1;
    return function () { s ^= s << 13; s >>>= 0; s ^= s >>> 17; s ^= s << 5; s >>>= 0; return (s % 100000) / 100000; };
  }

  var W = window.innerWidth || 360, H = window.innerHeight || 720;
  var LOW_END = (navigator.hardwareConcurrency || 4) < 6;

  // ------------------------------------------------------------------ audio (layered Web Audio synth)
  var Audio = (function () {
    var ctx = null, master = null, noiseBuf = null, on = true, shaper = null;
    function ac() {
      if (!ctx) {
        var C = window.AudioContext || window.webkitAudioContext; if (!C) return null;
        ctx = new C();
        var comp = ctx.createDynamicsCompressor();
        comp.threshold.value = -14; comp.knee.value = 18; comp.ratio.value = 5; comp.attack.value = 0.003; comp.release.value = 0.18;
        master = ctx.createGain(); master.gain.value = 0.85;
        master.connect(comp); comp.connect(ctx.destination);
        noiseBuf = ctx.createBuffer(1, ctx.sampleRate * 2, ctx.sampleRate);
        var d = noiseBuf.getChannelData(0); for (var i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1;
        shaper = ctx.createWaveShaper();
        var curve = new Float32Array(1024); for (var k = 0; k < 1024; k++) { var x = k / 512 - 1; curve[k] = Math.tanh(x * 3.2); }
        shaper.curve = curve; shaper.connect(master);
      }
      if (ctx.state === 'suspended') { try { ctx.resume(); } catch (e) {} }
      return ctx;
    }
    function T(dt) { return ctx.currentTime + (dt || 0); }
    function env(g, t, a, peak, dur, curve) {
      g.gain.setValueAtTime(0.0001, t);
      g.gain.linearRampToValueAtTime(peak, t + a);
      g.gain.exponentialRampToValueAtTime(0.0001, t + Math.max(a + 0.01, dur));
    }
    function tone(o) {
      if (!on || !ac()) return;
      var t = T(o.at), osc = ctx.createOscillator(), g = ctx.createGain();
      osc.type = o.type || 'sine';
      osc.frequency.setValueAtTime(o.f0, t);
      if (o.f1) osc.frequency.exponentialRampToValueAtTime(Math.max(1, o.f1), t + (o.glide || o.dur));
      if (o.detune) osc.detune.value = o.detune;
      var node = osc;
      if (o.lp || o.hp || o.bp) {
        var f = ctx.createBiquadFilter(); f.type = o.lp ? 'lowpass' : (o.hp ? 'highpass' : 'bandpass');
        f.frequency.setValueAtTime(o.lp || o.hp || o.bp, t); f.Q.value = o.q || 0.8;
        if (o.lp1) f.frequency.exponentialRampToValueAtTime(o.lp1, t + o.dur);
        node.connect(f); node = f;
      }
      if (o.vib) {
        var l = ctx.createOscillator(), lg = ctx.createGain(); l.frequency.value = o.vib; lg.gain.value = o.vibDepth || 6;
        l.connect(lg); lg.connect(osc.frequency); l.start(t); l.stop(t + o.dur + 0.05);
      }
      node.connect(g); g.connect(o.dirty ? shaper : master);
      env(g, t, o.a || 0.005, o.gain || 0.3, o.dur);
      osc.start(t); osc.stop(t + o.dur + 0.05);
    }
    function noise(o) {
      if (!on || !ac()) return;
      var t = T(o.at), src = ctx.createBufferSource(), g = ctx.createGain(), f = ctx.createBiquadFilter();
      src.buffer = noiseBuf; src.loop = true;
      f.type = o.type || 'bandpass'; f.Q.value = o.q || 1;
      f.frequency.setValueAtTime(o.f0 || 1200, t);
      if (o.f1) f.frequency.exponentialRampToValueAtTime(o.f1, t + o.dur);
      src.connect(f); f.connect(g); g.connect(o.dirty ? shaper : master);
      env(g, t, o.a || 0.004, o.gain || 0.2, o.dur);
      src.start(t, Math.random()); src.stop(t + o.dur + 0.05);
    }
    var S = {
      setOn: function (v) { on = !!v; },
      unlock: function () { ac(); },
      sub808: function (at, f0, f1, dur) {
        tone({ at: at, type: 'sine', f0: f0 || 120, f1: f1 || 45, glide: (dur || 0.6) * 0.7, dur: dur || 0.75, gain: 0.95, a: 0.003 });
        tone({ at: at, type: 'triangle', f0: (f0 || 120) * 2, f1: (f1 || 45) * 2, dur: 0.12, gain: 0.35, a: 0.001 });
        noise({ at: at, type: 'lowpass', f0: 900, dur: 0.05, gain: 0.35 });
      },
      shing: function (at) {
        noise({ at: at, type: 'highpass', f0: 5200, f1: 9000, dur: 0.55, gain: 0.32, q: 0.7 });
        tone({ at: at, type: 'sine', f0: 3520, dur: 0.6, gain: 0.07 });
        tone({ at: at + 0.02, type: 'sine', f0: 5274, dur: 0.45, gain: 0.05 });
      },
      chord: function (at, freqs, dur, gain) {
        (freqs || [261.6, 329.6, 392, 493.9, 587.3]).forEach(function (f, i) {
          tone({ at: at + i * 0.012, type: 'sawtooth', f0: f, dur: dur || 1.4, gain: (gain || 0.07), lp: 2400, lp1: 700, detune: (i % 2 ? 7 : -7), a: 0.02 });
          tone({ at: at + i * 0.012, type: 'triangle', f0: f * 2, dur: (dur || 1.4) * 0.8, gain: (gain || 0.07) * 0.5, a: 0.01 });
        });
      },
      chime: function (at, f) {
        var b = f || 1568;
        [1, 2.76, 5.4].forEach(function (m, i) { tone({ at: at, type: 'sine', f0: b * m, dur: 1.1 - i * 0.3, gain: 0.12 / (i + 1), a: 0.002 }); });
      },
      charge: function (at, dur) {
        noise({ at: at, type: 'bandpass', f0: 180, f1: 2600, dur: dur, gain: 0.22, q: 3, a: dur * 0.8 });
        tone({ at: at, type: 'sawtooth', f0: 55, f1: 220, dur: dur, gain: 0.12, lp: 600, lp1: 2200, a: dur * 0.7 });
      },
      boom: function (at) {
        tone({ at: at, type: 'sine', f0: 95, f1: 28, dur: 1.6, gain: 1.0, a: 0.002, dirty: true });
        tone({ at: at, type: 'square', f0: 60, f1: 30, dur: 0.6, gain: 0.25, lp: 400, dirty: true });
        noise({ at: at, type: 'lowpass', f0: 2600, f1: 120, dur: 1.2, gain: 0.55, dirty: true });
        tone({ at: at + 0.01, type: 'sine', f0: 1320, f1: 420, dur: 0.45, gain: 0.12 });
      },
      crackle: function (at, dur) {
        for (var i = 0; i < 18; i++) noise({ at: at + Math.random() * dur, type: 'highpass', f0: rand(2500, 6000), dur: rand(0.012, 0.04), gain: rand(0.08, 0.22) });
      },
      creak: function (at, dur) {
        tone({ at: at, type: 'sawtooth', f0: 70, f1: 140, dur: dur, gain: 0.08, bp: 900, q: 6, vib: 18, vibDepth: 9, a: 0.05 });
      },
      twang: function (at) {
        tone({ at: at, type: 'triangle', f0: 330, f1: 150, glide: 0.18, dur: 0.35, gain: 0.32, a: 0.001 });
        noise({ at: at, type: 'bandpass', f0: 2400, f1: 600, dur: 0.12, gain: 0.25, q: 2 });
      },
      whoosh: function (at, dur) { noise({ at: at, type: 'bandpass', f0: 500, f1: 2400, dur: dur || 0.35, gain: 0.22, q: 1.4, a: (dur || 0.35) * 0.4 }); },
      thud: function (at) {
        tone({ at: at, type: 'sine', f0: 140, f1: 55, dur: 0.22, gain: 0.7, a: 0.001 });
        noise({ at: at, type: 'lowpass', f0: 1100, dur: 0.09, gain: 0.45 });
        noise({ at: at + 0.02, type: 'bandpass', f0: 3000, dur: 0.05, gain: 0.15, q: 3 });
      },
      roar: function (at, dur) {
        var d = dur || 1.8;
        tone({ at: at, type: 'sawtooth', f0: 82, f1: 58, dur: d, gain: 0.32, lp: 900, lp1: 300, vib: 7, vibDepth: 9, a: 0.15, dirty: true });
        tone({ at: at, type: 'sawtooth', f0: 123, f1: 87, dur: d * 0.9, gain: 0.18, lp: 1300, lp1: 400, vib: 11, vibDepth: 14, a: 0.2, dirty: true });
        noise({ at: at, type: 'bandpass', f0: 420, f1: 220, dur: d, gain: 0.35, q: 2.2, a: 0.2, dirty: true });
      },
      flap: function (at) { noise({ at: at, type: 'lowpass', f0: 420, f1: 160, dur: 0.28, gain: 0.32, a: 0.06 }); },
      hrmm: function (at) {
        [0, 0.36, 0.78].forEach(function (o, i) {
          var base = [150, 132, 165][i];
          tone({ at: at + o, type: 'sawtooth', f0: base, f1: base * (i === 2 ? 1.25 : 0.88), dur: 0.32, gain: 0.16, bp: 650, q: 4, vib: 6, vibDepth: 5, a: 0.03 });
          tone({ at: at + o, type: 'sawtooth', f0: base, f1: base * 0.9, dur: 0.32, gain: 0.09, bp: 1250, q: 5, a: 0.03 });
        });
      },
      clank: function (at) {
        tone({ at: at, type: 'square', f0: 180, f1: 90, dur: 0.18, gain: 0.18, lp: 1500 });
        [1, 2.4, 3.9].forEach(function (m, i) { tone({ at: at, type: 'sine', f0: 420 * m, dur: 0.35 - i * 0.08, gain: 0.09 / (i + 1) }); });
      },
      sparkle: function (at) {
        [1046.5, 1318.5, 1568, 2093, 2637].forEach(function (f, i) { tone({ at: at + i * 0.06, type: 'sine', f0: f, dur: 0.5, gain: 0.08, a: 0.003 }); });
      },
      giggle: function (at) {
        for (var i = 0; i < 7; i++) tone({ at: at + i * 0.075, type: 'triangle', f0: 1200 + (i % 3) * 260 + Math.random() * 60, dur: 0.12, gain: 0.08, a: 0.005, vib: 22, vibDepth: 30 });
      },
      xp: function (at) {
        for (var i = 0; i < 4; i++) tone({ at: at + i * 0.07 + Math.random() * 0.03, type: 'sine', f0: rand(1500, 2300), dur: 0.12, gain: 0.07, a: 0.002 });
      },
      heartbeat: function (at) {
        tone({ at: at, type: 'sine', f0: 62, f1: 40, dur: 0.22, gain: 0.85, a: 0.004 });
        tone({ at: at + 0.24, type: 'sine', f0: 55, f1: 38, dur: 0.24, gain: 0.6, a: 0.004 });
      },
      chest: function (at) {
        tone({ at: at, type: 'sawtooth', f0: 90, f1: 160, dur: 0.4, gain: 0.08, bp: 700, q: 5 });
        S.chime(at + 0.25, 1318.5); S.chime(at + 0.33, 1975.5);
      },
      victory: function (at) {
        S.chord(at, [261.6, 329.6, 392, 523.3], 0.5, 0.06);
        S.chord(at + 0.32, [349.2, 440, 523.3, 698.5], 1.4, 0.07);
        S.sub808(at + 0.32, 110, 45, 0.7);
      },
      squeak: function (at) {
        tone({ at: at, type: 'square', f0: 900, f1: 1700, glide: 0.09, dur: 0.11, gain: 0.07, lp: 3200 });
        tone({ at: at + 0.12, type: 'square', f0: 1100, f1: 2000, glide: 0.08, dur: 0.1, gain: 0.06, lp: 3200 });
      },
      hiss: function (at, dur) { noise({ at: at, type: 'highpass', f0: 2600, f1: 5200, dur: dur || 1.4, gain: 0.2, q: 0.6, a: (dur || 1.4) * 0.8 }); },
      pop: function (at) {
        tone({ at: at, type: 'sine', f0: 140, f1: 40, dur: 0.5, gain: 0.8, a: 0.002 });
        noise({ at: at, type: 'lowpass', f0: 2400, f1: 200, dur: 0.6, gain: 0.5, a: 0.002, dirty: true });
      },
      siren: function (at, dur) {
        var n = Math.floor((dur || 3) / 0.5);
        for (var i = 0; i < n; i++) tone({ at: at + i * 0.5, type: 'square', f0: i % 2 ? 960 : 640, dur: 0.48, gain: 0.035, lp: 1800, a: 0.02, vib: 7, vibDepth: 18 });
      },
      radio: function (at) {
        noise({ at: at, type: 'bandpass', f0: 1800, dur: 0.35, gain: 0.16, q: 2.5 });
        tone({ at: at + 0.36, type: 'square', f0: 1200, dur: 0.06, gain: 0.05, lp: 2400 });
        noise({ at: at + 0.9, type: 'bandpass', f0: 2200, dur: 0.18, gain: 0.12, q: 3 });
      },
      hydraulic: function (at) {
        noise({ at: at, type: 'highpass', f0: 3000, f1: 1500, dur: 0.22, gain: 0.16, q: 0.8 });
        tone({ at: at, type: 'sine', f0: 70, f1: 120, dur: 0.18, gain: 0.5 });
      },
      bounceBeat: function (at, bars) {
        for (var i = 0; i < (bars || 8); i++) { S.sub808(at + i * 0.46, 95, 42, 0.38); if (i % 2) noise({ at: at + i * 0.46, type: 'highpass', f0: 6000, dur: 0.05, gain: 0.12 }); }
      },
      chopper: function (at, dur) {
        var n = Math.floor((dur || 3) * 12);
        for (var i = 0; i < n; i++) noise({ at: at + i / 12, type: 'lowpass', f0: 380, dur: 0.06, gain: 0.22 * Math.sin(Math.PI * i / n) + 0.02, a: 0.004 });
      },
      wasted: function (at) {
        tone({ at: at, type: 'sine', f0: 72, f1: 28, glide: 1.6, dur: 2.0, gain: 1.0, a: 0.004 });
        tone({ at: at, type: 'triangle', f0: 144, f1: 50, dur: 0.5, gain: 0.4 });
        noise({ at: at, type: 'lowpass', f0: 600, f1: 90, dur: 1.2, gain: 0.55, dirty: true });
      },
      missionPassed: function (at) {
        [392, 523.3, 659.3, 784, 1046.5].forEach(function (f, i) {
          tone({ at: at + i * 0.11, type: 'triangle', f0: f, dur: 0.32, gain: 0.12 });
          tone({ at: at + i * 0.11, type: 'square', f0: f / 2, dur: 0.25, gain: 0.03, lp: 1400 });
        });
        S.chord(at + 0.6, [523.3, 659.3, 784, 1046.5], 1.8, 0.07);
        S.sub808(at + 0.6, 110, 45, 0.8);
      },
      woof: function (at) {
        tone({ at: at, type: 'sawtooth', f0: 320, f1: 180, dur: 0.14, gain: 0.12, lp: 1400 });
        noise({ at: at, type: 'bandpass', f0: 900, dur: 0.1, gain: 0.12, q: 2 });
      },
      // ---- living-mob micro sounds
      vwoop: function (at) { // Enderman teleport: a pitch sweep through a resonant band + airy noise
        tone({ at: at, type: 'sawtooth', f0: 1400, f1: 110, glide: 0.42, dur: 0.5, gain: 0.12, bp: 900, q: 5, vib: 26, vibDepth: 40, a: 0.01 });
        tone({ at: at, type: 'sine', f0: 700, f1: 60, glide: 0.4, dur: 0.48, gain: 0.25, a: 0.004 });
        noise({ at: at, type: 'bandpass', f0: 3200, f1: 400, dur: 0.45, gain: 0.16, q: 3 });
      },
      hrmmQ: function (at) { // Villager "HRMMM?!": formant pair, rising at the end like a question
        tone({ at: at, type: 'sawtooth', f0: 128, f1: 118, dur: 0.42, gain: 0.2, bp: 700, q: 5, vib: 5, vibDepth: 4, a: 0.03 });
        tone({ at: at, type: 'sawtooth', f0: 128, f1: 118, dur: 0.42, gain: 0.11, bp: 1150, q: 6, a: 0.03 });
        tone({ at: at + 0.46, type: 'sawtooth', f0: 140, f1: 230, glide: 0.34, dur: 0.4, gain: 0.22, bp: 760, q: 5, vib: 7, vibDepth: 6, a: 0.02 });
        tone({ at: at + 0.46, type: 'sawtooth', f0: 140, f1: 230, glide: 0.34, dur: 0.4, gain: 0.12, bp: 1300, q: 6, a: 0.02 });
      },
      boing: function (at) { tone({ at: at, type: 'triangle', f0: 260, f1: 780, glide: 0.12, dur: 0.42, gain: 0.2, vib: 18, vibDepth: 60, a: 0.002 }); },
      snore: function (at) { noise({ at: at, type: 'lowpass', f0: 260, f1: 520, dur: 1.1, gain: 0.12, q: 4, a: 0.5 }); tone({ at: at, type: 'sawtooth', f0: 70, f1: 82, dur: 1.0, gain: 0.05, lp: 300, vib: 22, vibDepth: 6, a: 0.45 }); },
      yawn: function (at) { tone({ at: at, type: 'sawtooth', f0: 210, f1: 120, dur: 1.2, gain: 0.12, lp: 900, lp1: 300, vib: 5, vibDepth: 6, a: 0.25 }); noise({ at: at, type: 'bandpass', f0: 600, f1: 300, dur: 1.1, gain: 0.08, q: 1.5, a: 0.3 }); },
      shutter: function (at) { noise({ at: at, type: 'highpass', f0: 2500, dur: 0.03, gain: 0.3 }); noise({ at: at + 0.07, type: 'bandpass', f0: 1800, dur: 0.05, gain: 0.25, q: 2 }); },
      sniff: function (at) { for (var i = 0; i < 3; i++) noise({ at: at + i * 0.14, type: 'bandpass', f0: 2600, f1: 4200, dur: 0.09, gain: 0.14, q: 2, a: 0.02 }); },
      scream: function (at) { // Enderman unhinged-jaw scream
        tone({ at: at, type: 'sawtooth', f0: 520, f1: 1500, glide: 0.25, dur: 0.75, gain: 0.1, bp: 1600, q: 3, vib: 31, vibDepth: 120, a: 0.01, dirty: true });
        noise({ at: at, type: 'bandpass', f0: 2400, f1: 1200, dur: 0.6, gain: 0.12, q: 2 });
      },
      crunch: function (at) { for (var i = 0; i < 4; i++) noise({ at: at + i * 0.06 + Math.random() * 0.02, type: 'bandpass', f0: rand(1500, 3000), dur: 0.04, gain: 0.16, q: 1.5 }); },
      firework: function (at) { S.pop(at); S.crackle(at + 0.12, 0.7); S.sparkle(at + 0.05); },
      sonic: function (at) { // Warden sonic boom
        S.charge(at, 0.9);
        tone({ at: at + 0.9, type: 'sine', f0: 180, f1: 34, dur: 1.2, gain: 1.0, a: 0.002, dirty: true });
        tone({ at: at + 0.9, type: 'square', f0: 330, f1: 90, dur: 0.5, gain: 0.18, lp: 1800, dirty: true });
        noise({ at: at + 0.9, type: 'bandpass', f0: 1800, f1: 220, dur: 0.9, gain: 0.4, q: 1.2, dirty: true });
      },
      snoreWake: function (at) { tone({ at: at, type: 'square', f0: 600, f1: 1400, glide: 0.08, dur: 0.12, gain: 0.07, lp: 2600 }); },
      pound: function (at) { tone({ at: at, type: 'sine', f0: 90, f1: 38, dur: 0.3, gain: 0.85, a: 0.001, dirty: true }); noise({ at: at, type: 'lowpass', f0: 700, dur: 0.12, gain: 0.4 }); },
      buttons: function (at, n) { for (var i = 0; i < (n || 6); i++) tone({ at: at + i * 0.09 + Math.random() * 0.03, type: 'square', f0: rand(900, 1500), dur: 0.03, gain: 0.04, lp: 3000 }); },
      clap: function (at) { noise({ at: at, type: 'bandpass', f0: 1500, dur: 0.06, gain: 0.35, q: 1.2 }); noise({ at: at + 0.012, type: 'highpass', f0: 3000, dur: 0.04, gain: 0.2 }); }
    };
    return S;
  })();

  // ------------------------------------------------------------------ 2D layers (particles, rings, vignettes)
  var stage = document.getElementById('stage');
  var bk = document.getElementById('bk'), fr = document.getElementById('fr');
  var bx = bk.getContext('2d'), fx = fr.getContext('2d');
  var DPR = Math.min(window.devicePixelRatio || 1, 2);
  var parts = [];   // front particles
  var fxs = [];     // back effects (rings, vignettes, flames…)

  function resize2d() {
    [bk, fr].forEach(function (c) { c.width = Math.round(W * DPR); c.height = Math.round(H * DPR); });
    bx.setTransform(DPR, 0, 0, DPR, 0, 0); fx.setTransform(DPR, 0, 0, DPR, 0, 0);
    bx.imageSmoothingEnabled = false; fx.imageSmoothingEnabled = false;
  }

  function addPart(p) { p.born = now(); parts.push(p); kick(); return p; }
  function addFx(f) { f.born = now() + (f.delay || 0); fxs.push(f); kick(); return f; }

  function burstStars(x, y, n, colors, speed) {
    for (var i = 0; i < n; i++) {
      var a = (i / n) * TAU + rand(-0.2, 0.2), v = rand(0.6, 1) * (speed || 260);
      addPart({ k: 'star', x: x, y: y, vx: Math.cos(a) * v, vy: Math.sin(a) * v - 60, g: 260, life: rand(700, 1100), s: rand(5, 9), c: pick(colors), rot: rand(0, TAU), vr: rand(-6, 6) });
    }
  }
  function burstPixels(x, y, n, colors, speed, up) {
    for (var i = 0; i < n; i++) {
      var a = rand(0, TAU), v = rand(0.3, 1) * (speed || 180);
      addPart({ k: 'px', x: x, y: y, vx: Math.cos(a) * v, vy: Math.sin(a) * v - (up || 0), g: 420, life: rand(450, 900), s: rand(3, 6), c: pick(colors) });
    }
  }

  function drawStar(g, x, y, r, rot) {
    g.save(); g.translate(x, y); g.rotate(rot); g.beginPath();
    for (var i = 0; i < 8; i++) { var rr = i % 2 ? r * 0.42 : r; var a = i * PI / 4; g.lineTo(Math.cos(a) * rr, Math.sin(a) * rr); }
    g.closePath(); g.fill(); g.restore();
  }

  function stepParts(t, dt) {
    fx.clearRect(0, 0, W, H);
    for (var i = parts.length - 1; i >= 0; i--) {
      var p = parts[i], age = t - p.born, q = age / p.life;
      if (q >= 1) { parts.splice(i, 1); continue; }
      if (q < 0) continue;
      p.vx *= (p.drag || 0.985); p.vy = p.vy * (p.drag || 0.985) + (p.g || 0) * dt;
      p.x += p.vx * dt; p.y += p.vy * dt; if (p.vr) p.rot += p.vr * dt;
      var a = q < 0.15 ? q / 0.15 : 1 - Math.pow((q - 0.15) / 0.85, 2);
      fx.globalAlpha = clamp(a, 0, 1);
      switch (p.k) {
        case 'star':
          fx.shadowColor = p.c; fx.shadowBlur = 12; fx.fillStyle = p.c; drawStar(fx, p.x, p.y, p.s * (1 - q * 0.4), p.rot); fx.shadowBlur = 0; break;
        case 'px':
          fx.fillStyle = p.c; fx.fillRect(Math.round(p.x), Math.round(p.y), p.s, p.s); break;
        case 'spark':
          fx.fillStyle = p.c; fx.shadowColor = p.c; fx.shadowBlur = 8; fx.fillRect(p.x, p.y, p.s, p.s); fx.shadowBlur = 0; break;
        case 'glyph':
          fx.font = 'bold ' + Math.round(p.s * (0.8 + E.bump(Math.min(1, q * 3)) * 0.3)) + 'px monospace';
          fx.textAlign = 'center'; fx.fillStyle = p.c; fx.strokeStyle = 'rgba(0,0,0,0.7)'; fx.lineWidth = 3;
          fx.strokeText(p.ch, p.x, p.y); fx.fillText(p.ch, p.x, p.y); break;
        case 'orb':
          var r = p.s * (0.8 + Math.sin(age / 60) * 0.15);
          var gr = fx.createRadialGradient(p.x, p.y, 0, p.x, p.y, r * 2.2);
          gr.addColorStop(0, '#fbffb0'); gr.addColorStop(0.35, '#b6ff3b'); gr.addColorStop(1, 'rgba(80,255,60,0)');
          fx.fillStyle = gr; fx.fillRect(p.x - r * 2.2, p.y - r * 2.2, r * 4.4, r * 4.4); break;
        case 'trail':
          fx.fillStyle = p.c; fx.shadowColor = p.c; fx.shadowBlur = 14;
          fx.beginPath(); fx.arc(p.x, p.y, p.s * (1 - q), 0, TAU); fx.fill(); fx.shadowBlur = 0; break;
        case 'aura':
          var sc = E.spring(Math.min(1, age / 420));
          fx.save(); fx.translate(p.x, p.y - q * 46); fx.scale(sc, sc);
          fx.font = '900 26px monospace'; fx.textAlign = 'center';
          fx.lineWidth = 6; fx.strokeStyle = 'rgba(20,4,13,0.85)'; fx.strokeText(p.ch, 0, 0);
          fx.shadowColor = p.c; fx.shadowBlur = 18; fx.fillStyle = p.c; fx.fillText(p.ch, 0, 0);
          fx.shadowBlur = 0; fx.restore(); break;
      }
    }
    fx.globalAlpha = 1;
  }

  function roundRectPath(g, x, y, w, h, r) {
    g.beginPath(); g.moveTo(x + r, y); g.lineTo(x + w - r, y); g.quadraticCurveTo(x + w, y, x + w, y + r);
    g.lineTo(x + w, y + h - r); g.quadraticCurveTo(x + w, y + h, x + w - r, y + h); g.lineTo(x + r, y + h);
    g.quadraticCurveTo(x, y + h, x, y + h - r); g.lineTo(x, y + r); g.quadraticCurveTo(x, y, x + r, y); g.closePath();
  }

  var SEARCH = { x: 0, y: 0, r: 70 };
  function hexA(h, a) { var n = parseInt(String(h).slice(1), 16) || 0; return 'rgba(' + ((n >> 16) & 255) + ',' + ((n >> 8) & 255) + ',' + (n & 255) + ',' + a + ')'; }
  var sirenEdge = function (x0, y0, x1, y1, c, alpha) { var g = bx.createLinearGradient(x0, y0, x1, y1); g.addColorStop(0, c + alpha + ')'); g.addColorStop(1, c + '0)'); return g; };
  function stepFx(t) {
    bx.clearRect(0, 0, W, H);
    for (var i = fxs.length - 1; i >= 0; i--) {
      var f = fxs[i], age = t - f.born;
      if (age < 0) continue;
      var q = age / f.life;
      if (q >= 1) { fxs.splice(i, 1); continue; }
      bx.save();
      switch (f.k) {
        case 'ring': {
          var r = E.outCubic(q) * f.maxR, a = (1 - q);
          bx.strokeStyle = f.c; bx.globalAlpha = a; bx.lineWidth = f.w * (1 - q * 0.6);
          bx.shadowColor = f.c; bx.shadowBlur = 26;
          bx.beginPath(); bx.arc(f.x, f.y, r, 0, TAU); bx.stroke();
          bx.globalAlpha = a * 0.18; bx.lineWidth = f.w * 3; bx.beginPath(); bx.arc(f.x, f.y, r * 0.97, 0, TAU); bx.stroke();
          break;
        }
        case 'vignette': {
          var inA = Math.min(1, q * 6), outA = q > 0.75 ? 1 - (q - 0.75) / 0.25 : 1, s = inA * outA * (f.a || 0.55);
          var g1 = bx.createRadialGradient(W / 2, H / 2, Math.min(W, H) * 0.35, W / 2, H / 2, Math.max(W, H) * 0.75);
          g1.addColorStop(0, 'rgba(0,0,0,0)'); g1.addColorStop(0.7, f.c1); g1.addColorStop(1, f.c2);
          bx.globalAlpha = s; bx.fillStyle = g1; bx.fillRect(0, 0, W, H);
          if (f.sparkles && Math.random() < 0.35) addPart({ k: 'spark', x: rand(0, W), y: H - rand(0, H * 0.25), vx: rand(-8, 8), vy: rand(-90, -40), g: 0, life: rand(1200, 2000), s: rand(2, 4), c: pick(f.sparkles), drag: 1 });
          break;
        }
        case 'flash': {
          bx.globalAlpha = (1 - q) * (f.a || 0.4); bx.fillStyle = f.c; bx.fillRect(0, 0, W, H); break;
        }
        case 'rectGlow': {
          var r0 = f.r, pad = 6 + E.bump(q) * 8;
          bx.globalAlpha = E.bump(q); bx.strokeStyle = f.c; bx.lineWidth = 3; bx.shadowColor = f.c2 || f.c; bx.shadowBlur = 24;
          roundRectPath(bx, r0.l - pad, r0.t - pad, (r0.r - r0.l) + pad * 2, (r0.b - r0.t) + pad * 2, 18); bx.stroke();
          break;
        }
        case 'spot': {
          var inS = Math.min(1, q * 5), outS = q > 0.82 ? 1 - (q - 0.82) / 0.18 : 1, al = inS * outS * 0.62;
          var rr = f.r, cx = (rr.l + rr.r) / 2, cy = (rr.t + rr.b) / 2, rad = Math.max(rr.r - rr.l, rr.b - rr.t) * 0.75 + 30;
          bx.globalAlpha = al; bx.fillStyle = '#05010a'; bx.fillRect(0, 0, W, H);
          bx.globalCompositeOperation = 'destination-out';
          var sg = bx.createRadialGradient(cx, cy, rad * 0.55, cx, cy, rad * 1.15);
          sg.addColorStop(0, 'rgba(0,0,0,1)'); sg.addColorStop(1, 'rgba(0,0,0,0)');
          bx.globalAlpha = 1; bx.fillStyle = sg; bx.beginPath(); bx.ellipse(cx, cy, rad * 1.35, rad * 1.15, 0, 0, TAU); bx.fill();
          bx.globalCompositeOperation = 'source-over';
          // light cone from above
          var cg = bx.createLinearGradient(cx, 0, cx, cy);
          cg.addColorStop(0, 'rgba(255,240,190,0.0)'); cg.addColorStop(1, 'rgba(255,240,190,0.16)');
          bx.globalAlpha = inS * outS; bx.fillStyle = cg; bx.beginPath();
          bx.moveTo(cx - 22, 0); bx.lineTo(cx + 22, 0); bx.lineTo(cx + rad * 1.1, cy); bx.lineTo(cx - rad * 1.1, cy); bx.closePath(); bx.fill();
          break;
        }
        case 'flames': {
          var rf = f.r, life = 1 - Math.max(0, (q - 0.7) / 0.3);
          if (Math.random() < 0.9 * life) {
            for (var k = 0; k < 2; k++) addPart({ k: 'px', x: rand(rf.l + 8, rf.r - 8), y: rf.t + rand(-2, 6), vx: rand(-12, 12), vy: rand(-120, -60), g: -40, life: rand(380, 700), s: pick([4, 5, 6]), c: pick(['#ffef7a', '#ffb229', '#ff6a1a', '#ff2e2e', '#ffd84d']), drag: 0.97 });
          }
          var fg = bx.createLinearGradient(0, rf.t - 26, 0, rf.t + 6);
          fg.addColorStop(0, 'rgba(255,90,20,0)'); fg.addColorStop(1, 'rgba(255,120,30,0.35)');
          bx.globalAlpha = life; bx.fillStyle = fg; bx.fillRect(rf.l + 4, rf.t - 26, rf.r - rf.l - 8, 32);
          break;
        }
        case 'beam': {
          var grow = E.outCubic(Math.min(1, q / 0.3)), fade = q > 0.45 ? 1 - (q - 0.45) / 0.55 : 1;
          var thick = lerp(f.w, 2, clamp((q - 0.35) / 0.4, 0, 1)) * (0.85 + Math.sin(age / 30) * 0.15);
          var half = W * grow;
          var bg2 = bx.createLinearGradient(0, f.y - thick, 0, f.y + thick);
          bg2.addColorStop(0, 'rgba(176,77,255,0)'); bg2.addColorStop(0.5, 'rgba(240,200,255,1)'); bg2.addColorStop(1, 'rgba(176,77,255,0)');
          bx.globalAlpha = fade; bx.shadowColor = '#c04dff'; bx.shadowBlur = 30; bx.fillStyle = bg2;
          bx.fillRect(f.x - half, f.y - thick, half * 2, thick * 2);
          bx.fillStyle = '#ffffff'; bx.globalAlpha = fade * 0.9; bx.fillRect(f.x - half, f.y - thick * 0.18, half * 2, Math.max(1, thick * 0.36));
          if (Math.random() < 0.7 * fade) addPart({ k: 'px', x: f.x + rand(-half, half), y: f.y + rand(-thick, thick), vx: rand(-20, 20), vy: rand(-50, -10), g: 0, life: rand(400, 800), s: pick([3, 4]), c: pick(['#e7b6ff', '#b04dff', '#ffffff', '#7a2bd8']) });
          break;
        }
        case 'siren': {
          var son = Math.floor(age / 170) % 2, sfade = (q < 0.08 ? q / 0.08 : 1) * (q > 0.85 ? 1 - (q - 0.85) / 0.15 : 1);
          var th = Math.max(26, W * 0.09);
          var cA = son ? 'rgba(255,30,60,' : 'rgba(40,110,255,', cB = son ? 'rgba(40,110,255,' : 'rgba(255,30,60,';
          var a1 = 0.55 * sfade, a2 = 0.32 * sfade;
          bx.fillStyle = sirenEdge(0, 0, th, 0, cA, a1); bx.fillRect(0, 0, th, H);
          bx.fillStyle = sirenEdge(W, 0, W - th, 0, cB, a1); bx.fillRect(W - th, 0, th, H);
          bx.fillStyle = sirenEdge(0, 0, 0, th, cA, a2); bx.fillRect(0, 0, W, th);
          bx.fillStyle = sirenEdge(0, H, 0, H - th, cB, a2); bx.fillRect(0, H - th, W, th);
          break;
        }
        case 'searchlight': {
          var lf = (q < 0.1 ? q / 0.1 : 1) * (q > 0.88 ? 1 - (q - 0.88) / 0.12 : 1), L = SEARCH;
          bx.globalAlpha = 0.42 * lf; bx.fillStyle = '#020611'; bx.fillRect(0, 0, W, H);
          bx.globalCompositeOperation = 'destination-out';
          var lg1 = bx.createRadialGradient(L.x, L.y, L.r * 0.35, L.x, L.y, L.r * 1.1);
          lg1.addColorStop(0, 'rgba(0,0,0,1)'); lg1.addColorStop(1, 'rgba(0,0,0,0)');
          bx.globalAlpha = 1; bx.fillStyle = lg1; bx.beginPath(); bx.ellipse(L.x, L.y, L.r * 1.25, L.r, 0, 0, TAU); bx.fill();
          bx.globalCompositeOperation = 'lighter';
          var lg2 = bx.createRadialGradient(L.x, L.y, 0, L.x, L.y, L.r);
          lg2.addColorStop(0, 'rgba(255,250,220,0.22)'); lg2.addColorStop(1, 'rgba(255,250,220,0)');
          bx.globalAlpha = lf; bx.fillStyle = lg2; bx.beginPath(); bx.ellipse(L.x, L.y, L.r * 1.25, L.r, 0, 0, TAU); bx.fill();
          bx.globalCompositeOperation = 'source-over';
          break;
        }
        case 'crack': {
          if (!f.lines) {
            f.lines = [];
            for (var ci = 0; ci < 9; ci++) { var ca = rand(0, TAU), cl = rand(30, 90), seg = [], cx0 = f.x, cy0 = f.y; for (var cs = 0; cs < 4; cs++) { cx0 += Math.cos(ca) * cl / 4 + rand(-6, 6); cy0 += Math.sin(ca) * cl / 4 + rand(-6, 6); seg.push([cx0, cy0]); } f.lines.push(seg); }
          }
          bx.globalAlpha = q > 0.7 ? 1 - (q - 0.7) / 0.3 : 1; bx.strokeStyle = 'rgba(255,255,255,0.85)'; bx.lineWidth = 1.6; bx.shadowColor = '#bfefff'; bx.shadowBlur = 6;
          f.lines.forEach(function (sg) { bx.beginPath(); bx.moveTo(f.x, f.y); sg.forEach(function (pp) { bx.lineTo(pp[0], pp[1]); }); bx.stroke(); });
          break;
        }
        case 'pulse': {
          var pw = Math.pow(Math.max(0, Math.sin((age / f.period) * PI)), 6);
          var vg = bx.createRadialGradient(W / 2, H, 10, W / 2, H, Math.max(W, H));
          vg.addColorStop(0, 'rgba(0,0,0,0)'); vg.addColorStop(0.6, f.c); vg.addColorStop(1, f.c);
          bx.globalAlpha = (0.15 + pw * 0.45) * (q > 0.85 ? 1 - (q - 0.85) / 0.15 : 1); bx.fillStyle = vg; bx.fillRect(0, 0, W, H);
          break;
        }
      }
      bx.restore();
    }
  }

  // camera shake of the overlay itself (the chat is shaken by Kotlin in sync)
  var shakes = [];
  function shake(amp, dur, freq) { shakes.push({ s: now(), d: dur, a: amp, f: freq || 38 }); kick(); }
  function stepShake(t) {
    var dx = 0, dy = 0;
    for (var i = shakes.length - 1; i >= 0; i--) {
      var s = shakes[i], q = (t - s.s) / s.d;
      if (q >= 1) { shakes.splice(i, 1); continue; }
      var damp = Math.pow(1 - q, 2) * s.a, ph = (t - s.s) / 1000 * s.f;
      dx += Math.sin(ph * 6.1) * damp; dy += Math.cos(ph * 7.3) * damp;
    }
    stage.style.transform = (dx || dy) ? 'translate3d(' + dx.toFixed(2) + 'px,' + dy.toFixed(2) + 'px,0)' : '';
  }

  // ------------------------------------------------------------------ three.js stage
  var renderer = null, scene, camera, hemi, key, rim, ok3d = false;
  try {
    renderer = new THREE.WebGLRenderer({ canvas: document.getElementById('gl'), alpha: true, antialias: !LOW_END, powerPreference: 'high-performance', premultipliedAlpha: true });
    renderer.setPixelRatio(DPR);
    renderer.setClearColor(0x000000, 0);
    if ('useLegacyLights' in renderer) renderer.useLegacyLights = true;
    renderer.shadowMap.enabled = !LOW_END;
    renderer.shadowMap.type = THREE.PCFSoftShadowMap;
    ok3d = true;
  } catch (e) { log('webgl unavailable: ' + e); }

  scene = new THREE.Scene();
  camera = new THREE.PerspectiveCamera(30, W / H, 10, 10000);
  hemi = new THREE.HemisphereLight(0xdfe8ff, 0x2a1630, 0.85); scene.add(hemi);
  key = new THREE.DirectionalLight(0xffffff, 0.95);
  key.castShadow = !LOW_END; key.shadow.mapSize.set(1024, 1024); key.shadow.bias = -0.0015; key.shadow.radius = 3;
  scene.add(key); scene.add(key.target);
  rim = new THREE.DirectionalLight(0xff2e9a, 0.0); scene.add(rim); scene.add(rim.target);
  var glow = new THREE.PointLight(0x2ef2ff, 0, 600, 2); scene.add(glow);

  function resize() {
    W = window.innerWidth || W; H = window.innerHeight || H;
    camera.aspect = W / H;
    var d = (H / 2) / Math.tan(THREE.MathUtils.degToRad(camera.fov / 2));
    camera.position.set(0, 0, d); camera.near = d * 0.25; camera.far = d * 4; camera.lookAt(0, 0, 0);
    camera.updateProjectionMatrix();
    key.position.set(-W * 0.35, H * 0.9, d * 0.6); key.target.position.set(0, 0, 0);
    var sc = key.shadow.camera; sc.left = -W / 2 - 100; sc.right = W / 2 + 100; sc.top = H / 2 + 100; sc.bottom = -H / 2 - 100; sc.near = 10; sc.far = d * 3; sc.updateProjectionMatrix();
    rim.position.set(W * 0.4, H * 0.2, -d * 0.6);
    if (renderer) renderer.setSize(W, H, false);
    resize2d();
  }
  function world(x, y, z) { return new THREE.Vector3(x - W / 2, H / 2 - y, z || 0); }
  var _v = new THREE.Vector3();
  function screenOf(obj) {
    obj.getWorldPosition(_v);
    _v.project(camera);
    return { x: (_v.x + 1) / 2 * W, y: (1 - _v.y) / 2 * H };
  }

  // ------------------------------------------------------------------ pixel textures + box builder
  function hex(c) { return c; }
  function noiseFill(g, w, h, pal, r) { for (var y = 0; y < h; y++) for (var x = 0; x < w; x++) { g.fillStyle = pal[(r() * pal.length) | 0]; g.fillRect(x, y, 1, 1); } }
  function px(g, x, y, c, w, h) { g.fillStyle = c; g.fillRect(x, y, w || 1, h || 1); }

  function makeTex(w, h, fn, seed) {
    // sub-pixel faces (bow string, fletching) still need a ≥1×1 texture or WebGL rejects the upload
    w = Math.max(1, Math.round(w)); h = Math.max(1, Math.round(h));
    var c = document.createElement('canvas'); c.width = w; c.height = h;
    var g = c.getContext('2d');
    var e = null, ec = null, used = false;
    var emi = {
      px: function (x, y, col, ww, hh) {
        if (!e) { ec = document.createElement('canvas'); ec.width = w; ec.height = h; e = ec.getContext('2d'); e.fillStyle = '#000'; e.fillRect(0, 0, w, h); }
        used = true; e.fillStyle = col; e.fillRect(x, y, ww || 1, hh || 1);
      }
    };
    fn(g, w, h, rng(seed || (w * 131 + h * 7)), emi);
    function tx(cv) {
      var t = new THREE.CanvasTexture(cv);
      t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter; t.generateMipmaps = false;
      if ('colorSpace' in t) t.colorSpace = THREE.SRGBColorSpace;
      return t;
    }
    return { map: tx(c), emi: used ? tx(ec) : null };
  }
  var matCache = {};
  function faceMat(w, h, fn, opt, key) {
    var ck = key ? key + ':' + w + 'x' + h : null;
    if (ck && matCache[ck]) return matCache[ck];
    var tx = makeTex(w, h, fn, opt.seed);
    var m = new THREE.MeshLambertMaterial({
      map: tx.map, transparent: !!opt.transparent, alphaTest: opt.alpha ? 0.5 : 0, side: opt.double ? THREE.DoubleSide : THREE.FrontSide,
      emissive: tx.emi ? 0xffffff : 0x000000, emissiveMap: tx.emi || null, emissiveIntensity: tx.emi ? (opt.glow || 1.2) : 0
    });
    if (opt.opacity != null) { m.transparent = true; m.opacity = opt.opacity; }
    if (ck) { m.userData.cached = true; matCache[ck] = m; }
    return m;
  }
  /** Box in "MC pixels". spec: {front, back, side, left, right, top, bottom, all}: draw(g, w, h, r, emi). */
  function box(w, h, d, spec, opt) {
    opt = opt || {};
    var geo = new THREE.BoxGeometry(w, h, d);
    var dims = [[d, h], [d, h], [w, d], [w, d], [w, h], [w, h]];
    var names = [['right', 'side'], ['left', 'side'], ['top'], ['bottom'], ['front'], ['back']];
    var mats = [];
    for (var i = 0; i < 6; i++) {
      var fn = null, nm = '';
      for (var j = 0; j < names[i].length && !fn; j++) { if (spec[names[i][j]]) { fn = spec[names[i][j]]; nm = names[i][j]; } }
      if (!fn) { fn = spec.all; nm = 'all'; }
      mats.push(faceMat(dims[i][0], dims[i][1], fn, opt, opt.key ? opt.key + ':' + nm : null));
    }
    var m = new THREE.Mesh(geo, mats);
    m.castShadow = true; m.receiveShadow = false;
    return m;
  }
  /** A pivot group at (x,y,z) with [mesh] hung so its top sits at the pivot (limbs). */
  function joint(x, y, z, mesh, oy, oz) {
    var j = new THREE.Group(); j.position.set(x, y, z);
    if (mesh) { mesh.position.set(0, oy == null ? 0 : oy, oz || 0); j.add(mesh); }
    return j;
  }
  function solid(pal) { return function (g, w, h, r) { noiseFill(g, w, h, pal, r); }; }
  function plane(w, h, fn, opt) {
    opt = opt || {};
    var m = new THREE.Mesh(new THREE.PlaneGeometry(w, h), faceMat(w, h, fn, { alpha: true, double: true, glow: opt.glow, seed: opt.seed }, opt.key));
    m.castShadow = true; return m;
  }
  function shadowCatcher(size) {
    var m = new THREE.Mesh(new THREE.PlaneGeometry(size, size * 0.6), new THREE.ShadowMaterial({ opacity: 0.32 }));
    m.rotation.x = -PI / 2; m.receiveShadow = true; m.position.y = 0.05; return m;
  }
  function blobShadow(w) {
    var c = document.createElement('canvas'); c.width = c.height = 64; var g = c.getContext('2d');
    var gr = g.createRadialGradient(32, 32, 2, 32, 32, 32); gr.addColorStop(0, 'rgba(0,0,0,0.55)'); gr.addColorStop(1, 'rgba(0,0,0,0)');
    g.fillStyle = gr; g.fillRect(0, 0, 64, 64);
    var m = new THREE.Mesh(new THREE.PlaneGeometry(w, w * 0.5), new THREE.MeshBasicMaterial({ map: new THREE.CanvasTexture(c), transparent: true, depthWrite: false }));
    m.rotation.x = -PI / 2; m.position.y = 0.2; return m;
  }

  // palettes
  var BONE = ['#d9d9d9', '#cfcfcf', '#c4c4c4', '#e6e6e6', '#bdbdbd'];
  var BONE_D = ['#6b6b6b', '#5a5a5a', '#7a7a7a'];
  var TEAL = ['#0b3a41', '#0a3036', '#0d434b', '#08282d', '#0f4952'];
  var TEAL_D = ['#04171a', '#062024', '#031114'];
  var PALE = ['#b9cbbd', '#a9bdae', '#c6d6c9', '#9fb3a4'];
  var SOUL = ['#29e9f4', '#5ff6ff', '#13c6d6', '#b6fdff'];
  var OBS = ['#17121f', '#1c1527', '#130f1a', '#211a2d', '#191322'];
  var DRAKE = ['#161616', '#1c1c1c', '#121212', '#222222', '#191919'];
  var DRAKE_L = ['#4a4a4a', '#575757', '#3d3d3d'];
  var SKIN = ['#b98d71', '#ae8266', '#c3997d', '#a87b60'];
  var ROBE = ['#6e4b30', '#5f4029', '#7b5537', '#664530'];
  var IRON = ['#dcd5ca', '#cfc7ba', '#c4bbac', '#e6e0d6', '#d4ccbf'];
  var VINE = ['#3f7e2b', '#4f9a36', '#2f6a20', '#5aa83f'];
  var OAK = ['#b8945f', '#ad8a55', '#c4a06a', '#a58250'];
  var ALLAY = ['#63d3ff', '#4cc3f5', '#86e0ff', '#58cbf7'];

  // ------------------------------------------------------------------ mobs
  function mobRoot(S, tilt) {
    var root = new THREE.Group(), body = new THREE.Group();
    root.add(body); root.scale.setScalar(S); body.rotation.x = tilt == null ? 0.16 : tilt;
    root.visible = false; scene.add(root);
    return { root: root, body: body, S: S, parts: {} };
  }

  function buildSkeleton() {
    var m = mobRoot(3.1), b = m.body, P = m.parts;
    var head = box(8, 8, 8, {
      front: function (g, w, h, r) {
        noiseFill(g, w, h, BONE, r);
        px(g, 0, 0, '#efefef', 8, 1);
        px(g, 1, 3, '#151515', 2, 2); px(g, 5, 3, '#151515', 2, 2);
        px(g, 3, 5, '#5a5a5a', 2, 1);
        for (var x = 1; x < 7; x++) px(g, x, 6, x % 2 ? '#3a3a3a' : '#d0d0d0');
        px(g, 1, 7, '#9a9a9a', 6, 1);
      },
      top: function (g, w, h, r) { noiseFill(g, w, h, ['#e9e9e9', '#dcdcdc', '#f2f2f2'], r); },
      all: solid(BONE)
    });
    P.head = joint(0, 24, 0, head, 4); b.add(P.head);
    var ribs = function (g, w, h) {
      g.clearRect(0, 0, w, h);
      px(g, 0, 0, '#cfcfcf', w, 1);
      for (var y = 2; y <= 7; y += 2) px(g, 0, y, y % 4 ? '#d6d6d6' : '#c2c2c2', w, 1);
      px(g, (w >> 1) - 1, 0, '#bdbdbd', 2, h);
      px(g, 0, h - 3, '#c8c8c8', w, 2);
    };
    var torso = box(8, 12, 4, { front: ribs, back: ribs, side: ribs, top: solid(BONE), bottom: solid(BONE) }, { alpha: true, double: true });
    P.torso = joint(0, 24, 0, torso, -6); b.add(P.torso);
    function limb() {
      return box(2, 12, 2, { all: function (g, w, h, r) { noiseFill(g, w, h, BONE, r); px(g, 0, 5, '#9d9d9d', w, 1); px(g, 0, 11, '#8a8a8a', w, 1); } });
    }
    P.armR = joint(-5, 22.5, 0, limb(), -5); b.add(P.armR);
    P.armL = joint(5, 22.5, 0, limb(), -5); b.add(P.armL);
    P.legR = joint(-2, 12, 0, limb(), -6); b.add(P.legR);
    P.legL = joint(2, 12, 0, limb(), -6); b.add(P.legL);
    // bow: arc of little planks + two string halves meeting at a nock point (string really pulls back)
    var bow = new THREE.Group();
    var wood = ['#7a4f25', '#8a5a2b', '#6a431f', '#9a6a36'];
    var arcPts = [];
    for (var i = 0; i <= 8; i++) {
      var a = lerp(-1.15, 1.15, i / 8), x = Math.cos(a) * 7 - 7, y = Math.sin(a) * 9;
      arcPts.push(new THREE.Vector3(x, y, 0));
      var seg = box(1.6, 2.6, 1.6, { all: solid(wood) }, { key: 'bowseg' }); seg.position.set(x, y, 0); seg.rotation.z = a; bow.add(seg);
    }
    var top = arcPts[8], bot = arcPts[0];
    var smat = new THREE.MeshBasicMaterial({ color: 0xeeeeee });
    var s1 = new THREE.Mesh(new THREE.BoxGeometry(0.35, 1, 0.35), smat), s2 = s1.clone();
    bow.add(s1); bow.add(s2);
    var nock = new THREE.Vector3(top.x, 0, 0);
    P.bow = bow; P.bowTop = top; P.bowBot = bot; P.s1 = s1; P.s2 = s2; P.nock = nock;
    P.setDraw = function (k) {
      nock.set(top.x - k * 7.5, 0, 0);
      [[s1, top], [s2, bot]].forEach(function (pr) {
        var s = pr[0], e = pr[1], dx = e.x - nock.x, dy = e.y - nock.y, len = Math.sqrt(dx * dx + dy * dy);
        s.scale.y = len; s.position.set((e.x + nock.x) / 2, (e.y + nock.y) / 2, 0); s.rotation.z = Math.atan2(dy, dx) - PI / 2;
      });
    };
    P.setDraw(0);
    bow.position.set(0, -11, 0); bow.rotation.set(PI / 2, -PI / 2, 0);
    P.armL.add(bow);
    m.root.add(blobShadow(16));
    m.idle = function (t) {
      P.head.rotation.z = Math.sin(t / 700) * 0.04;
      P.torso.position.y = 24 + Math.sin(t / 380) * 0.15;
    };
    m.reset = function () {
      [P.head, P.armR, P.armL, P.legR, P.legL, P.torso].forEach(function (o) { o.rotation.set(0, 0, 0); });
      b.rotation.set(0.16, 0, 0); b.position.set(0, 0, 0); P.setDraw(0); P.bow.visible = true;
    };
    return m;
  }

  function buildWarden() {
    var m = mobRoot(2.7), b = m.body, P = m.parts;
    var mats = [];
    var head = box(16, 16, 10, {
      front: function (g, w, h, r, e) {
        noiseFill(g, w, h, TEAL, r);
        px(g, 2, 8, '#020809', 12, 8); px(g, 3, 7, '#041518', 10, 1);
        px(g, 4, 10, '#0a2b2f', 2, 3); px(g, 10, 11, '#0a2b2f', 2, 3);
        px(g, 1, 2, PALE[0], 3, 2); px(g, 12, 3, PALE[1], 3, 2);
        e.px(6, 12, '#0b5f66', 4, 2);
      },
      top: function (g, w, h, r) { noiseFill(g, w, h, TEAL, r); px(g, 3, 2, PALE[2], 4, 3); px(g, 10, 5, PALE[0], 3, 3); },
      all: solid(TEAL)
    }, { glow: 1.0 });
    P.head = joint(0, 34, 0, head, 8); b.add(P.head);
    function tendril(flip) {
      var p = plane(16, 16, function (g, w, h, r, e) {
        g.clearRect(0, 0, w, h);
        var pts = [[1, 15], [2, 13], [3, 12], [4, 10], [5, 9], [6, 7], [7, 6], [8, 4], [9, 3], [10, 2], [12, 1], [13, 1]];
        pts.forEach(function (p, i) {
          px(g, p[0], p[1], TEAL_D[0], 3, 3); px(g, p[0] + 1, p[1], '#0c4a52', 1, 2);
          if (i % 2 === 0) { px(g, p[0] + 1, p[1] + 1, SOUL[0]); e.px(p[0] + 1, p[1] + 1, SOUL[1]); }
        });
      }, { glow: 2.0, key: 'tendril' });
      p.position.set(flip * 8, 12, 0); p.rotation.y = flip * 1.2; if (flip < 0) p.scale.x = -1;
      return p;
    }
    P.tL = tendril(1); P.tR = tendril(-1); P.head.add(P.tL); P.head.add(P.tR);
    var chest = box(18, 21, 11, {
      front: function (g, w, h, r, e) {
        noiseFill(g, w, h, TEAL, r);
        for (var y = 3; y < 15; y += 3) { px(g, 2, y, PALE[y % 4], 5, 1); px(g, 11, y, PALE[(y + 1) % 4], 5, 1); }
        px(g, 6, 5, '#062a2e', 6, 8);
        var core = [[7, 6], [8, 6], [9, 7], [10, 7], [8, 8], [9, 8], [10, 9], [7, 9], [8, 10], [9, 11], [7, 11], [10, 11]];
        core.forEach(function (c, i) { px(g, c[0], c[1], SOUL[i % 4]); e.px(c[0], c[1], SOUL[(i + 1) % 4]); });
        px(g, 3, 17, PALE[1], 12, 2);
      },
      back: function (g, w, h, r) { noiseFill(g, w, h, TEAL, r); for (var y = 2; y < 18; y += 4) px(g, 8, y, PALE[0], 2, 2); },
      all: solid(TEAL)
    }, { glow: 1.6 });
    P.chest = joint(0, 13, 0, chest, 10.5); b.add(P.chest);
    P.chestMat = chest.material[4];
    // ribcage: two rib doors over the soul core; P.ribs(k) swings them open (0..1)
    var coreMat = new THREE.MeshBasicMaterial({ color: 0x5ff6ff });
    P.core = new THREE.Mesh(new THREE.BoxGeometry(5, 5, 1.6), coreMat); P.core.position.set(0, 13, 5.1); P.chest.add(P.core);
    var ribFn = function (g, w, h, r) { noiseFill(g, w, h, TEAL, r); for (var y = 1; y < h; y += 3) px(g, 0, y, PALE[y % 4], w, 1); };
    function ribDoor(flip) {
      var j = new THREE.Group(); j.position.set(flip * 7, 13, 6.0);
      var d = box(7, 12, 1, { all: ribFn }, { key: 'wardenRib' }); d.position.x = -flip * 3.5; j.add(d);
      P.chest.add(j); return j;
    }
    P.ribL = ribDoor(-1); P.ribR = ribDoor(1); P.ribK = 0;
    P.ribs = function (k) { P.ribK = k; P.ribL.rotation.y = -1.35 * k; P.ribR.rotation.y = 1.35 * k; };
    function arm(flip) {
      return box(8, 28, 8, {
        all: function (g, w, h, r) { noiseFill(g, w, h, TEAL, r); px(g, 1, 2, PALE[0], 6, 3); px(g, 2, 18, PALE[2], 4, 2); px(g, 0, h - 3, TEAL_D[0], w, 3); }
      }, { key: 'wardenArm' });
    }
    P.armR = joint(-13, 32, 0, arm(-1), -13); b.add(P.armR);
    P.armL = joint(13, 32, 0, arm(1), -13); b.add(P.armL);
    function leg() { return box(6, 13, 6, { all: function (g, w, h, r) { noiseFill(g, w, h, TEAL, r); px(g, 1, 4, PALE[1], 4, 2); } }, { key: 'wardenLeg' }); }
    P.legR = joint(-5, 13, 0, leg(), -6.5); b.add(P.legR);
    P.legL = joint(5, 13, 0, leg(), -6.5); b.add(P.legL);
    m.root.add(blobShadow(30));
    m.idle = function (t) {
      var beat = Math.pow(Math.max(0, Math.sin(t / 1000 * PI * 1.1)), 8);
      P.chestMat.emissiveIntensity = (P.glowBoost || 1) * (1.2 + beat * 1.6);
      P.tL.rotation.y = 1.2 + Math.sin(t / 420) * 0.12; P.tR.rotation.y = -1.2 - Math.sin(t / 420) * 0.12;
      P.armR.rotation.z = Math.sin(t / 900) * 0.03; P.armL.rotation.z = -Math.sin(t / 900) * 0.03;
      P.core.scale.setScalar(1 + beat * 0.35 + P.ribK * 0.2); coreMat.color.setHSL(0.5, 1, 0.55 + beat * 0.3);
    };
    m.reset = function () {
      [P.head, P.armR, P.armL, P.legR, P.legL, P.chest].forEach(function (o) { o.rotation.set(0, 0, 0); });
      b.rotation.set(0.16, 0, 0); b.position.set(0, 0, 0); P.glowBoost = 1; P.ribs(0);
    };
    return m;
  }

  function buildWolf() {
    var m = mobRoot(5.6, 0.12), b = m.body, P = m.parts;
    var circuit = function (g, w, h, r, e) {
      noiseFill(g, w, h, OBS, r);
      for (var i = 0; i < Math.max(2, (w * h) / 14); i++) {
        var x = (r() * w) | 0, y = (r() * h) | 0, c = r() < 0.75 ? '#2ef2ff' : '#ff2e9a';
        px(g, x, y, c); e.px(x, y, c);
        if (r() < 0.5 && x + 1 < w) { px(g, x + 1, y, c); e.px(x + 1, y, c); }
      }
    };
    // sitting pose: torso tilted up, rear legs folded, front legs straight
    var torso = box(6, 6, 9, { all: circuit }, { glow: 1.4, seed: 11 });
    P.torso = joint(0, 7, -1, torso, 0); P.torso.rotation.x = -0.75; b.add(P.torso);
    var mane = box(8, 7, 6, { all: circuit, front: function (g, w, h, r, e) { circuit(g, w, h, r, e); px(g, 1, h - 2, '#ff2e9a', w - 2, 1); e.px(1, h - 2, '#ff2e9a', w - 2, 1); } }, { glow: 1.4, seed: 21 });
    P.mane = joint(0, 10.5, 1.8, mane, 0); P.mane.rotation.x = -0.35; b.add(P.mane);
    var headBox = box(6, 6, 4, {
      front: function (g, w, h, r, e) {
        noiseFill(g, w, h, OBS, r);
        px(g, 1, 2, '#2ef2ff'); px(g, 4, 2, '#2ef2ff'); e.px(1, 2, '#9ffcff'); e.px(4, 2, '#9ffcff');
        px(g, 0, 1, '#2a2236', 6, 1);
      },
      all: circuit
    }, { glow: 2.2, seed: 31 });
    P.head = joint(0, 15, 3, headBox, 0); b.add(P.head);
    var snout = box(3, 3, 4, { front: function (g, w, h, r) { noiseFill(g, w, h, ['#2a2236', '#30283d'], r); px(g, 1, 0, '#05030a'); }, all: solid(['#251d31', '#2c2339']) });
    snout.position.set(0, -1.5, 3.8); P.head.add(snout);
    var ear = function (x) { var e = box(2, 2, 1, { all: solid(['#1c1527', '#ff2e9a']) }, { key: 'wolfEar' }); e.position.set(x, 4, -0.5); return e; };
    P.head.add(ear(-2)); P.head.add(ear(2));
    function leg(k) { return box(2, 8, 2, { all: circuit }, { glow: 1.2, seed: 41 + k, key: 'wolfLeg' }); }
    P.fl = joint(-1.6, 8, 3.2, leg(1), -4); b.add(P.fl);
    P.fr = joint(1.6, 8, 3.2, leg(2), -4); b.add(P.fr);
    var rl = leg(3); rl.rotation.x = -PI / 2; rl.position.set(-3.2, 1, 0); b.add(rl);
    var rr = leg(4); rr.rotation.x = -PI / 2; rr.position.set(3.2, 1, 0); b.add(rr);
    var tail = box(2, 8, 2, { all: circuit }, { glow: 1.6, seed: 61 });
    P.tail = joint(0, 3, -4.5, tail, -3.6); P.tail.rotation.x = -2.2; b.add(P.tail);
    // anchor where the shades sit
    P.face = new THREE.Object3D(); P.face.position.set(0, 0.7, 2.25); P.head.add(P.face);
    m.root.add(blobShadow(14));
    m.idle = function (t) {
      P.tail.rotation.z = Math.sin(t / 110) * 0.55;
      P.head.rotation.z = Math.sin(t / 900) * 0.05;
      P.mane.position.y = 10.5 + Math.sin(t / 420) * 0.12;
    };
    m.reset = function () { P.head.rotation.set(0, 0, 0); b.rotation.set(0.12, -0.45, 0); b.position.set(0, 0, 0); };
    m.reset();
    return m;
  }

  function buildShades() {
    var art = [
      '##################',
      '#ww###ww##ww###ww#',
      '#w###w###.#w###w##',
      '.######....######.'
    ];
    var g = new THREE.Group();
    var p = plane(18, 4, function (gg, w, h) {
      gg.clearRect(0, 0, w, h);
      for (var y = 0; y < art.length; y++) for (var x = 0; x < art[y].length; x++) {
        var ch = art[y][x]; if (ch === '#') px(gg, x, y, '#0a0a0a'); else if (ch === 'w') px(gg, x, y, '#ffffff');
      }
    }, { key: 'shades' });
    g.add(p);
    var glintMat = new THREE.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: 0, blending: THREE.AdditiveBlending, depthWrite: false });
    var glint = new THREE.Mesh(new THREE.PlaneGeometry(1.4, 6), glintMat);
    glint.rotation.z = -0.6; glint.position.z = 0.1; g.add(glint);
    g.userData.glint = glint;
    g.visible = false; scene.add(g);
    return g;
  }

  function buildDragon() {
    var m = mobRoot(1.15, 0), b = m.body, P = m.parts;
    var scales = function (g, w, h, r) { noiseFill(g, w, h, DRAKE, r); for (var i = 0; i < (w * h) / 22; i++) px(g, (r() * w) | 0, (r() * h) | 0, DRAKE_L[(r() * 3) | 0]); };
    var spike = function () { var s = box(2, 5, 5, { all: solid(DRAKE_L) }, { key: 'spike' }); return s; };
    // body along +z (head forward)
    var torso = box(24, 22, 56, { all: scales }, { seed: 5 });
    P.torso = joint(0, 0, 0, torso, 0); b.add(P.torso);
    for (var i = 0; i < 4; i++) { var s = spike(); s.position.set(0, 13, -20 + i * 13); P.torso.add(s); }
    // neck chain
    var prev = P.torso, z0 = 28; P.neck = [];
    for (var n = 0; n < 5; n++) {
      var seg = box(10, 10, 10, { all: scales }, { key: 'dragonSeg' });
      var j = joint(0, n === 0 ? 4 : 0, n === 0 ? z0 : 10, seg, 0, 5); seg.position.z = 5;
      var sp = spike(); sp.position.set(0, 7, 5); j.add(sp);
      prev.add(j); prev = j; P.neck.push(j);
    }
    var skull = box(16, 14, 16, {
      side: function (g, w, h, r, e) { scales(g, w, h, r); px(g, 9, 4, '#e064ff', 4, 2); px(g, 10, 4, '#ffffff'); e.px(9, 4, '#e064ff', 4, 2); },
      all: scales
    }, { glow: 2.6 });
    P.head = joint(0, 0, 10, skull, 0, 8); prev.add(P.head);
    var snout = box(12, 5, 16, { all: scales, front: function (g, w, h, r) { scales(g, w, h, r); px(g, 2, 1, '#050505', 2, 2); px(g, 8, 1, '#050505', 2, 2); } });
    snout.position.set(0, 1, 23); P.head.add(snout);
    var jaw = box(12, 4, 16, { all: scales, top: function (g, w, h, r, e) { noiseFill(g, w, h, ['#5a1b6e', '#7a2b8f'], r); e.px(0, 0, '#3a0a4a', w, h); } }, { glow: 0.8 });
    P.jaw = joint(0, -3, 15, jaw, -2, 8); P.head.add(P.jaw);
    var hornL = box(2, 4, 6, { all: solid(DRAKE_L) }, { key: 'horn' }); hornL.position.set(-5, 9, 2); hornL.rotation.x = -0.5; P.head.add(hornL);
    var hornR = hornL.clone(); hornR.position.x = 5; P.head.add(hornR);
    // mouth anchor for breath / particles
    P.mouth = new THREE.Object3D(); P.mouth.position.set(0, -1, 32); P.head.add(P.mouth);
    // tail chain
    prev = P.torso; P.tail = [];
    for (var k = 0; k < 10; k++) {
      var ts = box(10 - k * 0.4, 10 - k * 0.4, 10, { all: scales }, { key: 'tailSeg' + k });
      var tj = joint(0, 0, k === 0 ? -28 : -10, ts, 0, -5); ts.position.z = -5;
      var tsp = spike(); tsp.position.set(0, 6.5 - k * 0.2, -5); tj.add(tsp);
      prev.add(tj); prev = tj; P.tail.push(tj);
    }
    // wings: bone arm + membrane, then tip
    var membrane = function (g, w, h, r) {
      g.clearRect(0, 0, w, h);
      for (var y = 0; y < h; y++) for (var x = 0; x < w; x++) {
        if (y > h * (1 - x / w) * 0.25 + (x / w) * h * 0.1 && y < h - (x / w) * h * 0.35) px(g, x, y, ((x >> 2) + (y >> 2)) % 2 ? '#2a2a2a' : '#323232');
      }
      for (var v = 0; v < 4; v++) for (var yy = 0; yy < h * 0.9; yy++) px(g, (v * w / 4 + yy * 0.25) | 0, yy, '#4a4a4a');
    };
    function wing(flip) {
      var shoulder = new THREE.Group(); shoulder.position.set(flip * 12, 9, 10);
      var bone = box(56, 6, 6, { all: solid(DRAKE) }, { key: 'wingBone' }); bone.position.x = flip * 28; shoulder.add(bone);
      var mem = plane(56, 48, membrane, { key: 'membrane' }); mem.rotation.x = -PI / 2; mem.position.set(flip * 28, 0, -24); shoulder.add(mem);
      var tip = new THREE.Group(); tip.position.x = flip * 56; shoulder.add(tip);
      var bone2 = box(52, 4, 4, { all: solid(DRAKE) }, { key: 'wingBone2' }); bone2.position.x = flip * 26; tip.add(bone2);
      var mem2 = plane(52, 40, membrane, { key: 'membrane2' }); mem2.rotation.x = -PI / 2; mem2.position.set(flip * 26, 0, -20); tip.add(mem2);
      if (flip < 0) { mem.scale.x = -1; mem2.scale.x = -1; }
      P.torso.add(shoulder);
      return { s: shoulder, t: tip };
    }
    P.wL = wing(1); P.wR = wing(-1);
    function leg(x, z) { var l = box(5, 12, 5, { all: scales }, { key: 'dragonLeg' }); var j = joint(x, -9, z, l, -6); j.rotation.x = 0.9; P.torso.add(j); return j; }
    leg(-9, 18); leg(9, 18); leg(-9, -18); leg(9, -18);
    P.glow = new THREE.PointLight(0xc04dff, 0, 420, 2); P.mouth.add(P.glow);
    m.idle = function (t) {
      var f = Math.sin(t / 1000 * TAU * 1.55);
      P.wL.s.rotation.z = f * 0.75 + 0.1; P.wR.s.rotation.z = -f * 0.75 - 0.1;
      P.wL.t.rotation.z = Math.sin(t / 1000 * TAU * 1.55 - 0.9) * 0.55; P.wR.t.rotation.z = -Math.sin(t / 1000 * TAU * 1.55 - 0.9) * 0.55;
      for (var i = 0; i < P.tail.length; i++) { P.tail[i].rotation.y = Math.sin(t / 380 - i * 0.55) * 0.12; P.tail[i].rotation.x = Math.sin(t / 520 - i * 0.4) * 0.05; }
      for (var j = 0; j < P.neck.length; j++) P.neck[j].rotation.x = Math.sin(t / 600 - j * 0.5) * 0.05 + (P.neckDip || 0) / P.neck.length;
      P.torso.position.y = -f * 3;
      if (P.lastFlap == null || (f > 0.95 && t - P.lastFlap > 400)) { P.lastFlap = t; if (m.root.visible && P.flapSound) Audio.flap(0); }
    };
    m.reset = function () { P.jaw.rotation.set(0, 0, 0); P.head.rotation.set(0, 0, 0); P.neckDip = 0; P.glow.intensity = 0; b.rotation.set(0, 0, 0); };
    return m;
  }

  function buildVillager() {
    var m = mobRoot(3.0), b = m.body, P = m.parts;
    var head = box(8, 10, 8, {
      front: function (g, w, h, r) {
        noiseFill(g, w, h, SKIN, r);
        px(g, 0, 0, '#5a3f2a', 8, 1);
        px(g, 1, 4, '#ffffff'); px(g, 2, 4, '#2f7a3a'); px(g, 5, 4, '#2f7a3a'); px(g, 6, 4, '#ffffff');
        px(g, 2, 8, '#6d4a37', 4, 1);
      },
      top: solid(['#5a3f2a', '#4e3624']),
      all: function (g, w, h, r) { noiseFill(g, w, h, SKIN, r); px(g, 0, 0, '#5a3f2a', w, 2); }
    });
    P.head = joint(0, 24, 0, head, 5); b.add(P.head);
    var brow = box(6, 1, 0.6, { all: solid(['#3a281b', '#2f2016']) }, { key: 'brow' });
    P.brow = brow; brow.position.set(0, 6.6, 4.2); P.head.add(brow);
    var lids = box(6, 1, 0.5, { all: solid(SKIN) }, { key: 'lids' }); lids.position.set(0, 5.6, 4.15); lids.scale.y = 0.01; P.lids = lids; P.head.add(lids);
    var nose = box(2, 4, 2, { all: solid(['#a87b60', '#9c7158']) }, { key: 'vnose' }); nose.position.set(0, 2.5, 5); P.head.add(nose); P.nose = nose;
    var emer = box(2, 3, 1, { all: function (g, w, h, r, e) { noiseFill(g, w, h, ['#17d65a', '#0fb34a', '#4dff8c'], r); e.px(0, 0, '#2bff7a', w, h); } }, { glow: 1.4, key: 'emerald' });
    emer.position.set(0, 1.5, 3.2); emer.visible = false; P.emerald = emer;
    var robe = box(8, 12, 6, { all: function (g, w, h, r) { noiseFill(g, w, h, ROBE, r); px(g, 0, h - 1, '#4a311f', w, 1); } }, { key: 'robe' });
    P.torso = joint(0, 24, 0, robe, -6); b.add(P.torso);
    var robeLow = box(8, 6, 6, { all: solid(ROBE) }, { key: 'robeLow' }); robeLow.position.set(0, 3, 0); b.add(robeLow);
    var arms = box(8, 4, 4, { all: function (g, w, h, r) { noiseFill(g, w, h, ROBE, r); px(g, 2, 0, SKIN[0], 4, h); } }, { key: 'varms' });
    P.arms = joint(0, 19, 3, arms, -1); P.arms.rotation.x = -0.6; b.add(P.arms); P.arms.add(emer);
    m.root.add(blobShadow(14));
    m.idle = function (t) { P.head.rotation.y = Math.sin(t / 1300) * 0.12; };
    m.reset = function () { P.head.rotation.set(0, 0, 0); P.brow.position.y = 6.6; P.brow.rotation.z = 0; P.lids.scale.y = 0.01; b.rotation.set(0.16, 0, 0); b.position.set(0, 0, 0); P.arms.rotation.set(-0.6, 0, 0); P.emerald.visible = false; P.nose.position.y = 2.5; };
    return m;
  }

  function buildGolem() {
    var m = mobRoot(2.35), b = m.body, P = m.parts;
    var iron = function (g, w, h, r) {
      noiseFill(g, w, h, IRON, r);
      for (var i = 0; i < (w * h) / 30; i++) { var x = (r() * w) | 0, y = (r() * h) | 0; px(g, x, y, '#9a9184'); px(g, x + 1, y + 1, '#9a9184'); }
      for (var v = 0; v < (w * h) / 40; v++) px(g, (r() * w) | 0, (r() * h) | 0, VINE[(r() * 4) | 0]);
    };
    var head = box(8, 10, 8, {
      front: function (g, w, h, r) { iron(g, w, h, r); px(g, 1, 4, '#7a1a14', 2, 1); px(g, 5, 4, '#7a1a14', 2, 1); px(g, 1, 3, '#8a8174', 6, 1); },
      all: iron
    });
    P.head = joint(0, 33, 1, head, 5); b.add(P.head);
    var nose = box(2, 4, 2, { all: solid(IRON) }, { key: 'gnose' }); nose.position.set(0, 2.5, 5); P.head.add(nose);
    var chest = box(18, 12, 11, { all: iron, front: function (g, w, h, r) { iron(g, w, h, r); for (var y = 2; y < h; y += 4) px(g, 1, y, VINE[1], (r() * 8 + 4) | 0, 1); } });
    P.chest = joint(0, 21, 0, chest, 6); b.add(P.chest);
    var waist = box(9, 5, 6, { all: iron }); waist.position.set(0, 18.5, 0); b.add(waist);
    function arm() { return box(4, 30, 6, { all: function (g, w, h, r) { iron(g, w, h, r); px(g, 0, h - 4, '#a59c8f', w, 1); } }, { key: 'garm' }); }
    P.armR = joint(-11, 32, 0, arm(), -14); b.add(P.armR);
    P.armL = joint(11, 32, 0, arm(), -14); b.add(P.armL);
    function leg() { return box(6, 16, 5, { all: iron }, { key: 'gleg' }); }
    P.legR = joint(-4, 16, 0, leg(), -8); b.add(P.legR);
    P.legL = joint(4, 16, 0, leg(), -8); b.add(P.legL);
    // poppy in the right hand
    var poppy = new THREE.Group();
    var stem = box(0.8, 7, 0.8, { all: solid(['#2f7d22', '#3a9a2b']) }, { key: 'stem' }); stem.position.y = 3.5; poppy.add(stem);
    var petals = box(3.4, 3.4, 1.2, { all: function (g, w, h, r) { noiseFill(g, w, h, ['#d8261c', '#e8392b', '#c41e15'], r); px(g, 1, 1, '#2a1a10'); } }, { key: 'petal' });
    petals.position.y = 7.8; poppy.add(petals);
    poppy.position.set(0, -29, 3.5); poppy.rotation.x = 1.4; poppy.visible = false;
    P.armR.add(poppy); P.poppy = poppy; P.petals = petals;
    m.root.add(blobShadow(26));
    m.idle = function (t) { P.head.rotation.y = Math.sin(t / 1500) * 0.06; };
    m.reset = function () {
      [P.head, P.armR, P.armL, P.legR, P.legL].forEach(function (o) { o.rotation.set(0, 0, 0); });
      P.poppy.visible = false; b.rotation.set(0.16, 0, 0); b.position.set(0, 0, 0);
    };
    return m;
  }

  function buildAllay() {
    var m = mobRoot(4.4), b = m.body, P = m.parts;
    var head = box(5, 5, 5, {
      front: function (g, w, h, r, e) { noiseFill(g, w, h, ALLAY, r); px(g, 1, 2, '#0c2a6b'); px(g, 3, 2, '#0c2a6b'); px(g, 1, 1, '#ffffff'); e.px(0, 0, '#1a6c8a', w, h); },
      all: function (g, w, h, r, e) { noiseFill(g, w, h, ALLAY, r); e.px(0, 0, '#1a6c8a', w, h); }
    }, { glow: 1.4 });
    P.head = joint(0, 6.5, 0, head, 2.5); b.add(P.head);
    var torso = box(3, 4, 2, { all: function (g, w, h, r, e) { noiseFill(g, w, h, ALLAY, r); e.px(0, 0, '#1a6c8a', w, h); } }, { glow: 1.2 });
    torso.position.y = 4.5; b.add(torso);
    var wingFn = function (g, w, h) { g.clearRect(0, 0, w, h); for (var y = 0; y < h; y++) for (var x = 0; x < w; x++) if (x + y < w + 1 && y < h - (x >> 2)) px(g, x, y, (x + y) % 2 ? 'rgba(200,245,255,0.85)' : 'rgba(150,225,255,0.85)'); };
    P.wl = joint(1, 5.5, -1.2, plane(8, 5, wingFn, { key: 'awing' }), 0); P.wl.children[0].position.x = 4; b.add(P.wl);
    P.wr = joint(-1, 5.5, -1.2, plane(8, 5, wingFn, { key: 'awing' }), 0); P.wr.children[0].position.x = -4; P.wr.children[0].scale.x = -1; b.add(P.wr);
    var arm = function (x) { var a = box(1, 4, 1, { all: solid(ALLAY) }, { key: 'aarm' }); var j = joint(x, 6, 0, a, -2); b.add(j); return j; };
    P.al = arm(2); P.ar = arm(-2);
    P.light = new THREE.PointLight(0x6ad7ff, 0.8, 160, 2); P.light.position.y = 5; b.add(P.light);
    m.idle = function (t) {
      P.wl.rotation.y = -0.5 + Math.sin(t / 45) * 0.6; P.wr.rotation.y = 0.5 - Math.sin(t / 45) * 0.6;
      b.position.y = Math.sin(t / 260) * 0.8;
      P.al.rotation.z = Math.sin(t / 200) * 0.4; P.ar.rotation.z = -Math.sin(t / 200) * 0.4;
    };
    m.reset = function () { b.rotation.set(0.16, 0, 0); };
    return m;
  }

  function buildChest() {
    var m = mobRoot(4.0), b = m.body, P = m.parts;
    var dark = ['#10201e', '#162b27', '#0c1816', '#1b332e'];
    var base = box(14, 10, 14, { all: function (g, w, h, r) { noiseFill(g, w, h, dark, r); px(g, 0, 0, '#2b4a43', w, 1); } }, { key: 'chestBase' });
    base.position.y = 5; b.add(base);
    var lid = box(14, 5, 14, { all: function (g, w, h, r) { noiseFill(g, w, h, dark, r); px(g, 0, h - 1, '#2b4a43', w, 1); } }, { key: 'chestLid' });
    P.lid = joint(0, 10, -7, lid, 2.5, 7); b.add(P.lid);
    var latch = box(2, 4, 1, { all: function (g, w, h, r, e) { noiseFill(g, w, h, ['#1e8f74', '#27b08f'], r); e.px(0, 0, '#2fe0b4', w, h); } }, { glow: 1.6, key: 'latch' });
    latch.position.set(0, -1, 14.5); P.lid.add(latch);
    P.light = new THREE.PointLight(0x7a2bd8, 0, 220, 2); P.light.position.set(0, 12, 0); b.add(P.light);
    m.root.add(blobShadow(20));
    m.idle = function () {};
    m.reset = function () { P.lid.rotation.set(0, 0, 0); P.light.intensity = 0; };
    return m;
  }

  function textCanvasTex(text, w, h, opt) {
    opt = opt || {};
    var c = document.createElement('canvas'); c.width = w; c.height = h; var g = c.getContext('2d');
    if (opt.bg) opt.bg(g, w, h);
    var lines = String(text || '').split('\n');
    var size = opt.size || Math.floor(h / (lines.length + 0.6));
    g.textAlign = 'center'; g.textBaseline = 'middle';
    for (; size > 8; size--) {
      g.font = '900 ' + size + 'px monospace';
      var maxW = 0; lines.forEach(function (l) { maxW = Math.max(maxW, g.measureText(l).width); });
      if (maxW <= w * 0.88 && size * lines.length * 1.1 <= h * 0.86) break;
    }
    lines.forEach(function (l, i) {
      var y = h / 2 + (i - (lines.length - 1) / 2) * size * 1.1;
      if (opt.stroke) { g.lineWidth = Math.max(3, size / 6); g.strokeStyle = opt.stroke; g.strokeText(l, w / 2, y); }
      g.fillStyle = opt.color || '#2b1a0c'; g.fillText(l, w / 2, y);
    });
    var t = new THREE.CanvasTexture(c);
    t.magFilter = THREE.NearestFilter; t.minFilter = THREE.LinearFilter; t.generateMipmaps = false;
    if ('colorSpace' in t) t.colorSpace = THREE.SRGBColorSpace;
    return t;
  }

  function wrapSign(text) {
    var words = String(text).trim().split(/\s+/), lines = [], cur = '';
    words.forEach(function (wd) { if ((cur + ' ' + wd).trim().length > 11 && cur) { lines.push(cur); cur = wd; } else cur = (cur + ' ' + wd).trim(); });
    if (cur) lines.push(cur);
    return lines.slice(0, 3).join('\n');
  }

  function buildSign(text) {
    var S = 3.0, root = new THREE.Group(), body = new THREE.Group(); root.add(body); root.scale.setScalar(S); body.rotation.x = 0.1;
    var post = box(2, 14, 2, { all: solid(['#7a5a34', '#6b4e2c', '#86653c']) }, { key: 'signPost' }); post.position.y = 7; body.add(post);
    var board = box(26, 13, 2, { all: function (g, w, h, r) { noiseFill(g, w, h, OAK, r); for (var y = 3; y < h; y += 4) px(g, 0, y, '#8f6f40', w, 1); } }, { key: 'signBoard' });
    board.position.y = 18; body.add(board);
    var face = new THREE.Mesh(new THREE.PlaneGeometry(25, 12), new THREE.MeshLambertMaterial({
      map: textCanvasTex(wrapSign(text), 256, 124, {
        bg: function (g, w, h) {
          var r = rng(77); for (var y = 0; y < h; y += 8) for (var x = 0; x < w; x += 8) { g.fillStyle = OAK[(r() * 4) | 0]; g.fillRect(x, y, 8, 8); }
          g.fillStyle = 'rgba(90,60,25,0.55)'; for (var yy = 30; yy < h; yy += 31) g.fillRect(0, yy, w, 3);
        }, color: '#21140a'
      })
    }));
    face.position.set(0, 18, 1.02); body.add(face);
    root.add(blobShadow(20));
    root.traverse(function (o) { if (o.isMesh) o.castShadow = true; });
    root.visible = false; scene.add(root);
    return root;
  }

  function emojiSprite(ch, size) {
    var c = document.createElement('canvas'); c.width = c.height = 96; var g = c.getContext('2d');
    g.font = '72px sans-serif'; g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillText(ch, 48, 54);
    var t = new THREE.CanvasTexture(c); if ('colorSpace' in t) t.colorSpace = THREE.SRGBColorSpace;
    var s = new THREE.Sprite(new THREE.SpriteMaterial({ map: t, transparent: true, depthWrite: false }));
    s.scale.set(size || 40, size || 40, 1); scene.add(s); return s;
  }

  function buildArrow() {
    var g = new THREE.Group();
    var shaft = box(16, 1, 1, { all: solid(['#8a5a2b', '#7a4f25']) }, { key: 'shaft' }); g.add(shaft);
    var head = box(3, 2.2, 2.2, { all: solid(['#b9b9b9', '#9a9a9a', '#e0e0e0']) }, { key: 'ahead' }); head.position.x = 9; g.add(head);
    var fl = box(4, 3, 0.4, { all: solid(['#f2f2f2', '#d8d8d8']) }, { key: 'fletch' }); fl.position.x = -7; g.add(fl);
    var fl2 = fl.clone(); fl2.rotation.x = PI / 2; g.add(fl2);
    // One shared glow material: the Settings → Skins arrow colour recolours every arrow instantly.
    if (!ArrowGlow.m) ArrowGlow.m = new THREE.MeshBasicMaterial({ color: ArrowGlow.hex, transparent: true, opacity: 0.55, blending: THREE.AdditiveBlending, depthWrite: false });
    var aura = new THREE.Mesh(new THREE.BoxGeometry(18, 2.6, 2.6), ArrowGlow.m); g.add(aura);
    g.scale.setScalar(2.6); g.visible = false; scene.add(g);
    return g;
  }

  // ---- GTA × Minecraft cast: Creeper, obsidian lowrider minecart, police chopper + spotlight cone
  var CREEP = ['#4ca33b', '#5fbf47', '#3b8a2d', '#79d466', '#2f6d24', '#55b043'];
  function buildCreeper() {
    var m = mobRoot(3.1), b = m.body, P = m.parts;
    var skin = function (g, w, h, r) { noiseFill(g, w, h, CREEP, r); for (var i = 0; i < (w * h) / 12; i++) px(g, (r() * w) | 0, (r() * h) | 0, r() < 0.5 ? '#9be08a' : '#25561c'); };
    var head = box(8, 8, 8, {
      front: function (g, w, h, r) {
        skin(g, w, h, r);
        px(g, 1, 2, '#0b0b0b', 2, 2); px(g, 5, 2, '#0b0b0b', 2, 2);
        px(g, 3, 4, '#0b0b0b', 2, 3); px(g, 2, 5, '#0b0b0b', 1, 3); px(g, 5, 5, '#0b0b0b', 1, 3);
      },
      all: skin
    }, { key: 'chead' });
    P.head = joint(0, 18, 0, head, 4); b.add(P.head);
    var torso = box(8, 12, 4, { all: skin }, { key: 'ctorso' }); torso.position.y = 12; b.add(torso);
    var leg = function () { return box(4, 6, 4, { all: skin, bottom: solid(['#1f3f18', '#25561c']) }, { key: 'cleg' }); };
    P.legFR = joint(-2, 6, 4, leg(), -3); b.add(P.legFR);
    P.legFL = joint(2, 6, 4, leg(), -3); b.add(P.legFL);
    P.legBR = joint(-2, 6, -4, leg(), -3); b.add(P.legBR);
    P.legBL = joint(2, 6, -4, leg(), -3); b.add(P.legBL);
    var shellMat = new THREE.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: 0, depthWrite: false });
    var shell = new THREE.Mesh(new THREE.BoxGeometry(9, 22, 9), shellMat); shell.position.y = 12.5; b.add(shell);
    P.flash = function (v) { shellMat.opacity = clamp(v, 0, 1) * 0.75; };
    m.root.add(blobShadow(14));
    m.walk = function (ph, amt) { var c = Math.sin(ph) * (amt == null ? 0.6 : amt); P.legFR.rotation.x = c; P.legBL.rotation.x = c; P.legFL.rotation.x = -c; P.legBR.rotation.x = -c; };
    m.idle = function (t) { P.head.rotation.y = Math.sin(t / 1700) * 0.25; };
    m.reset = function () { [P.head, P.legFR, P.legFL, P.legBR, P.legBL].forEach(function (o) { o.rotation.set(0, 0, 0); }); b.rotation.set(0.16, 0, 0); b.position.set(0, 0, 0); P.flash(0); };
    return m;
  }

  function buildCart() {
    var m = mobRoot(3.0, 0.1), b = m.body, P = m.parts;
    var obs = function (g, w, h, r, e) { noiseFill(g, w, h, OBS, r); for (var i = 0; i < (w * h) / 16; i++) { var x = (r() * w) | 0, y = (r() * h) | 0; px(g, x, y, '#4b2a7a'); if (r() < 0.3) e.px(x, y, '#7a2bd8'); } };
    P.chassis = new THREE.Group(); b.add(P.chassis);
    var base = box(26, 3, 14, { all: obs }, { key: 'cartBase', glow: 1.3 }); base.position.y = 5.5; P.chassis.add(base);
    var sideF = box(26, 6, 1.5, { all: obs, front: function (g, w, h, r, e) { obs(g, w, h, r, e); px(g, 0, h - 2, '#c9a227', w, 1); px(g, 2, 1, '#ff2e9a', w - 4, 1); e.px(2, 1, '#ff2e9a', w - 4, 1); } }, { key: 'cartSideF', glow: 1.5 });
    sideF.position.set(0, 10, 6.5); P.chassis.add(sideF);
    var sideB = box(26, 6, 1.5, { all: obs }, { key: 'cartSideB', glow: 1.3 }); sideB.position.set(0, 10, -6.5); P.chassis.add(sideB);
    var endF = box(1.5, 6, 11.5, { all: obs }, { key: 'cartEnd', glow: 1.3 }); endF.position.set(12.25, 10, 0); P.chassis.add(endF);
    var endB = endF.clone(); endB.position.x = -12.25; P.chassis.add(endB);
    var chrome = solid(['#e8e8f0', '#c9c9d6', '#ffffff', '#a9a9b8']);
    var bump = box(1.2, 1.4, 14.5, { all: chrome }, { key: 'cartBump' }); bump.position.set(13.6, 6.5, 0); P.chassis.add(bump);
    var bump2 = bump.clone(); bump2.position.x = -13.6; P.chassis.add(bump2);
    var glowMat = new THREE.MeshBasicMaterial({ color: 0xb04dff, transparent: true, opacity: 0.55, blending: THREE.AdditiveBlending, depthWrite: false });
    P.under = new THREE.Mesh(new THREE.PlaneGeometry(30, 18), glowMat); P.under.rotation.x = -PI / 2; P.under.position.y = 1.2; b.add(P.under);
    P.light = new THREE.PointLight(0xb04dff, 1.4, 260, 2); P.light.position.y = 3; b.add(P.light);
    var wheelFn = function (g, w, h, r) { noiseFill(g, w, h, ['#1b1b22', '#23232c', '#15151a'], r); px(g, 1, 1, '#d8d8e8', w - 2, 1); px(g, 1, h - 2, '#d8d8e8', w - 2, 1); px(g, w >> 1, 0, '#c9a227', 1, h); };
    P.wheels = [];
    [[-8, 7.6], [8, 7.6], [-8, -7.6], [8, -7.6]].forEach(function (q) {
      var wh = box(5, 5, 1.6, { all: wheelFn }, { key: 'cartWheel' }); var j = new THREE.Group(); j.position.set(q[0], 2.5, q[1]); j.add(wh); b.add(j); P.wheels.push(j);
    });
    m.root.add(blobShadow(34));
    m.idle = function () {};
    m.reset = function () { P.chassis.position.set(0, 0, 0); P.chassis.rotation.set(0, 0, 0); b.rotation.set(0.1, 0, 0); };
    return m;
  }

  function buildHeli() {
    var m = mobRoot(2.6, 0.18), b = m.body, P = m.parts;
    var navy = function (g, w, h, r) { noiseFill(g, w, h, ['#121a2c', '#17223a', '#0e1424', '#1c2944'], r); px(g, 0, h >> 1, '#e8e8f0', w, 1); };
    var cab = box(16, 8, 8, { all: navy, front: function (g, w, h, r) { navy(g, w, h, r); px(g, 1, 1, '#7fd6ff', 5, 3); } }, { key: 'heliCab' }); cab.position.y = 4; b.add(cab);
    var tail = box(16, 2.4, 2.4, { all: navy }, { key: 'heliTail' }); tail.position.set(-15, 5.5, 0); b.add(tail);
    var fin = box(2, 6, 1, { all: navy }, { key: 'heliFin' }); fin.position.set(-22, 7.5, 0); b.add(fin);
    var skid = box(16, 0.8, 0.8, { all: solid(['#9a9aa8', '#b8b8c6']) }, { key: 'heliSkid' }); skid.position.set(0, -0.8, 3.4); b.add(skid);
    var skid2 = skid.clone(); skid2.position.z = -3.4; b.add(skid2);
    var bladeMat = new THREE.MeshBasicMaterial({ color: 0x222838, transparent: true, opacity: 0.55, depthWrite: false });
    P.rotor = new THREE.Group(); P.rotor.position.y = 9.2; b.add(P.rotor);
    var bl = new THREE.Mesh(new THREE.BoxGeometry(40, 0.4, 2), bladeMat); P.rotor.add(bl); var bl2 = bl.clone(); bl2.rotation.y = PI / 2; P.rotor.add(bl2);
    var disc = new THREE.Mesh(new THREE.CircleGeometry(20, 24), new THREE.MeshBasicMaterial({ color: 0x8090b0, transparent: true, opacity: 0.12, depthWrite: false, side: THREE.DoubleSide }));
    disc.rotation.x = -PI / 2; P.rotor.add(disc);
    P.beacon = new THREE.Mesh(new THREE.BoxGeometry(1.2, 1.2, 1.2), new THREE.MeshBasicMaterial({ color: 0xff2040 })); P.beacon.position.set(-22, 10.6, 0); b.add(P.beacon);
    P.lamp = new THREE.Group(); P.lamp.position.set(5, -1.5, 0); b.add(P.lamp);
    m.idle = function (t) { P.rotor.rotation.y = t / 22; P.beacon.visible = Math.floor(t / 260) % 2 === 0; b.position.y = Math.sin(t / 420) * 0.8; };
    m.reset = function () { b.rotation.set(0.18, 0, 0); };
    return m;
  }

  function buildCone() {
    var geo = new THREE.ConeGeometry(1, 1, 32, 1, true); geo.translate(0, -0.5, 0); // apex at the origin, opening downwards
    var c = new THREE.Mesh(geo, new THREE.MeshBasicMaterial({ color: 0xfff3c4, transparent: true, opacity: 0.16, blending: THREE.AdditiveBlending, depthWrite: false, side: THREE.DoubleSide }));
    c.visible = false; c.renderOrder = 5; scene.add(c);
    return c;
  }

  // ---- Enderman: tall, purple eyes, unhinging jaw, carries an Ender Chest
  var ENDER = ['#0f0f12', '#141418', '#0b0b0e', '#18181d', '#101014'];
  function buildEnderman() {
    var m = mobRoot(2.25), b = m.body, P = m.parts, skin = solid(ENDER);
    var head = box(8, 6, 8, {
      front: function (g, w, h, r, e) {
        noiseFill(g, w, h, ENDER, r);
        px(g, 0, 4, '#c25ef0', 3, 1); px(g, 5, 4, '#c25ef0', 3, 1); px(g, 1, 4, '#f6dcff'); px(g, 6, 4, '#f6dcff');
        e.px(0, 4, '#e079fa', 3, 1); e.px(5, 4, '#e079fa', 3, 1);
      },
      all: skin
    }, { glow: 2.6, key: 'ehead' });
    P.head = joint(0, 42, 0, head, 5); b.add(P.head);
    var jaw = box(8, 2, 8, { all: skin, top: solid(['#3a0a4a', '#2a0636']) }, { key: 'ejaw' });
    P.jaw = joint(0, 2, -4, jaw, -1, 4); P.head.add(P.jaw);
    var torso = box(8, 12, 4, { all: skin }, { key: 'etorso' });
    P.torso = joint(0, 42, 0, torso, -6); b.add(P.torso);
    function limb() { return box(2, 30, 2, { all: skin }, { key: 'elimb' }); }
    P.armR = joint(-5, 41.5, 0, limb(), -14); b.add(P.armR);
    P.armL = joint(5, 41.5, 0, limb(), -14); b.add(P.armL);
    P.legR = joint(-2, 30, 0, limb(), -15); b.add(P.legR);
    P.legL = joint(2, 30, 0, limb(), -15); b.add(P.legL);
    // Ender Chest held in front (Vault shares / ID copies)
    var obs = function (g, w, h, r, e) { noiseFill(g, w, h, OBS, r); for (var i = 0; i < 6; i++) { var x = (r() * w) | 0, y = (r() * h) | 0; px(g, x, y, '#2a7a6a'); e.px(x, y, '#2fe0b4'); } };
    var ec = new THREE.Group();
    var ecb = box(10, 7, 10, { all: obs }, { glow: 1.3, key: 'echestB' }); ecb.position.y = 3.5; ec.add(ecb);
    var lid = box(10, 3, 10, { all: obs }, { glow: 1.3, key: 'echestL' });
    P.ecLid = joint(0, 7, -5, lid, 1.5, 5); ec.add(P.ecLid);
    var eye = box(2, 2, 0.6, { all: function (g, w, h, r, e) { noiseFill(g, w, h, ['#3cffd2', '#1ec9a4'], r); e.px(0, 0, '#3cffd2', w, h); } }, { glow: 2, key: 'echestEye' });
    eye.position.set(0, -0.5, 5.2); P.ecLid.add(eye);
    ec.position.set(0, 20, 9); ec.visible = false; b.add(ec); P.echest = ec;
    m.root.add(blobShadow(16));
    m.idle = function (t) {
      P.armR.rotation.z = Math.sin(t / 1100) * 0.04; P.armL.rotation.z = -Math.sin(t / 1100) * 0.04;
      if (m.root.visible && t - (P.lastP || 0) > 170) {
        P.lastP = t;
        var sx = m.root.position.x + W / 2 + rand(-18, 18), sy = H / 2 - m.root.position.y - rand(10, 110) * m.root.scale.y / 2.25;
        addPart({ k: 'px', x: sx, y: sy, vx: rand(-10, 10), vy: rand(-30, -10), g: -20, life: 900, s: 3, c: pick(['#c25ef0', '#7a2bd8', '#e079fa']) });
      }
    };
    m.carry = function (on) { P.echest.visible = !!on; P.armL.rotation.x = on ? -0.95 : 0; P.armR.rotation.x = on ? -0.95 : 0; };
    m.reset = function () {
      [P.head, P.armR, P.armL, P.legR, P.legL, P.jaw, P.ecLid].forEach(function (o) { o.rotation.set(0, 0, 0); });
      b.rotation.set(0.12, 0, 0); b.position.set(0, 0, 0); P.echest.visible = false;
    };
    return m;
  }

  // lazy, cached instances
  var M = {};
  function mob(name) {
    if (M[name]) return M[name];
    var t0 = now();
    switch (name) {
      case 'skeleton': M[name] = buildSkeleton(); break;
      case 'warden': M[name] = buildWarden(); break;
      case 'wolf': M[name] = buildWolf(); break;
      case 'dragon': M[name] = buildDragon(); break;
      case 'villager': M[name] = buildVillager(); break;
      case 'golem': M[name] = buildGolem(); break;
      case 'allay': M[name] = buildAllay(); break;
      case 'chest': M[name] = buildChest(); break;
      case 'shades': M[name] = buildShades(); break;
      case 'arrow': M[name] = buildArrow(); break;
      case 'creeper': M[name] = buildCreeper(); break;
      case 'cart': M[name] = buildCart(); break;
      case 'heli': M[name] = buildHeli(); break;
      case 'cone': M[name] = buildCone(); break;
      case 'enderman': M[name] = buildEnderman(); break;
    }
    rigLife(name, M[name]);
    log('built ' + name + ' in ' + Math.round(now() - t0) + 'ms');
    return M[name];
  }
  function show(m, x, y, z) { var o = m.root || m; o.position.copy(world(x, y, z || 0)); o.visible = true; if (m.reset) m.reset(); active.add(m); kick(); }
  function hide(m) { var o = m.root || m; o.visible = false; active.delete(m); }
  function place(m, x, y, z) { (m.root || m).position.copy(world(x, y, z || 0)); }

  // ------------------------------------------------------------------ timeline
  var tasks = [], active = new Set(), transient = [];
  function at(delay, dur, fn, end) { tasks.push({ s: now() + delay, d: Math.max(1, dur), fn: fn, end: end, go: false }); kick(); }
  function once(delay, fn) { at(delay, 1, function () {}, fn); }
  function temp(obj) { transient.push(obj); return obj; }
  function clearAll() {
    tasks.length = 0; parts.length = 0; fxs.length = 0; shakes.length = 0;
    active.forEach(function (m) { (m.root || m).visible = false; }); active.clear();
    transient.forEach(function (o) { if (o.parent) o.parent.remove(o); disposeTree(o); }); transient.length = 0;
    rim.intensity = 0; glow.intensity = 0;
    if (M.shades) { M.shades.visible = false; if (M.shades.parent !== scene) { M.shades.parent.remove(M.shades); scene.add(M.shades); } }
  }
  function disposeTree(o) {
    o.traverse && o.traverse(function (c) {
      if (c.geometry) c.geometry.dispose();
      if (c.material) { (Array.isArray(c.material) ? c.material : [c.material]).forEach(function (mm) { if (mm.userData && mm.userData.cached) return; if (mm.map) mm.map.dispose(); mm.dispose(); }); }
    });
  }
  function riseSign(text, x, y, delay, hold) {
    var s = temp(buildSign(text));
    var base = world(x, y, 10);
    at(delay, 520, function (p) { s.visible = true; s.position.set(base.x, base.y - 60 * (1 - E.spring(p)), base.z); s.scale.setScalar(3.0 * clamp(E.spring(p), 0.01, 2)); s.rotation.z = (1 - p) * 0.25; });
    once(delay, function () { burstPixels(x, y, 10, ['#8f6f40', '#b8945f', '#6b4e2c'], 140, 80); Audio.thud(0); });
    at(delay + 520 + (hold || 1600), 360, function (p) { s.scale.setScalar(3.0 * (1 - E.inBack(p) * 0.999)); }, function () { s.visible = false; });
    return s;
  }
  function popEmoji(ch, x, y, delay, size, dx, dy) {
    var e = temp(emojiSprite(ch, size || 42)), p0 = world(x, y, 30);
    at(delay, 1500, function (p) {
      var sp = E.spring(Math.min(1, p * 3));
      e.position.set(p0.x + (dx || 0) * p, p0.y + (dy == null ? 40 : dy) * E.outCubic(p), p0.z);
      e.scale.setScalar((size || 42) * sp * (p > 0.8 ? 1 - (p - 0.8) / 0.2 : 1));
      e.material.rotation = Math.sin(p * 12) * 0.2;
    }, function () { e.visible = false; });
  }
  function aura(n, x, y, delay) {
    if (!n) return;
    once(delay, function () {
      addPart({ k: 'aura', x: x, y: y, vx: 0, vy: 0, g: 0, life: 1700, ch: (n > 0 ? '+' : '') + n + ' AURA', c: n > 0 ? '#ffd84d' : '#ff4d6d', drag: 1 });
      if (n > 0) Audio.xp(0);
    });
  }

  // ------------------------------------------------------------------ choreography
  var R = null; // current layout
  function rectOr(o) {
    var r = o.rect;
    if (r && r.r > r.l && r.b > r.t) return r;
    var cy = (o.header || 80) + ((o.input || H - 80) - (o.header || 80)) * 0.6;
    return { l: W * 0.12, r: W * 0.72, t: cy - 26, b: cy + 26 };
  }
  function floorY(o) { return Math.min(o.input || H - 70, H - 10) - 6; }

  var Events = {};

  Events.COOL_VIBE = function (o) {
    var r = rectOr(o), cx = (r.l + r.r) / 2, cy = (r.t + r.b) / 2, fy = floorY(o);
    // 0–200 anticipation
    cue('anticip', o.id);
    addFx({ k: 'rectGlow', r: r, c: '#ffd84d', c2: '#2ef2ff', life: 420 });
    shake(1.5, 220, 60);
    rim.color.set(0x2ef2ff); at(0, 3600, function (p) { rim.intensity = E.bump(p) * 1.1; });
    // the star: cyber-wolf springs up bottom-right; the Warden looms behind it
    var wolf = mob('wolf'), warden = mob('warden'), shades = mob('shades');
    var wx = W - 74, wardenX = W - 168;
    show(warden, wardenX, fy, -120); warden.root.scale.setScalar(2.2);
    at(120, 650, function (p) { place(warden, wardenX, fy + 200 * (1 - E.outCubic(p)), -120); warden.body.rotation.y = 0.35; });
    show(wolf, wx, fy, 40);
    at(200, 500, function (p) { var e = E.spring(p); place(wolf, wx + 40 * (1 - e), fy + 170 * (1 - e), 40); wolf.body.rotation.z = (1 - p) * -0.3; });
    once(200, function () { burstPixels(wx, fy, 14, ['#2ef2ff', '#ff2e9a', '#1c1527'], 160, 120); Audio.whoosh(0, 0.3); });
    // look up, then the shades drop and SNAP
    at(560, 260, function (p) { wolf.parts.head.rotation.x = -0.35 * E.sine(p); });
    var face = new THREE.Vector3();
    once(600, function () {
      wolf.root.updateMatrixWorld(true); wolf.parts.face.getWorldPosition(face);
      shades.visible = true; shades.scale.setScalar(wolf.S * 0.62); shades.position.set(face.x, H / 2 + 60, face.z + 6);
      shades.rotation.set(0, -0.45, 0.3);
    });
    at(600, 420, function (p) {
      wolf.root.updateMatrixWorld(true); wolf.parts.face.getWorldPosition(face);
      var e = E.inCubic(p); shades.position.set(face.x, lerp(H / 2 + 60, face.y, e), face.z + 6); shades.rotation.z = 0.3 * (1 - p); shades.scale.setScalar(wolf.S * lerp(0.62, 0.39, e));
      wolf.parts.head.rotation.x = -0.35 * (1 - p);
    }, function () {
      wolf.parts.face.add(shades); shades.position.set(0, 0, 0.15); shades.rotation.set(0, 0, 0); shades.scale.setScalar(0.39);
    });
    once(1020, function () {
      cue('glasses', o.id); shake(3, 260, 50);
      Audio.sub808(0, 120, 45, 0.7); Audio.shing(0.02); Audio.chord(0.05, [261.6, 329.6, 392, 493.9, 587.3], 1.6, 0.06);
      var sp = screenOf(wolf.parts.face);
      burstStars(sp.x, sp.y, 15, ['#ffd84d', '#2ef2ff', '#fff6b0', '#7ffbff'], 300);
      addFx({ k: 'flash', c: '#fff8d6', a: 0.22, life: 180 });
    });
    at(1040, 220, function (p) { var s = 0.39 * (1 + E.bump(p) * 0.25); shades.scale.set(s, s * (1 - E.bump(p) * 0.2), s); });
    at(1180, 380, function (p) { var gl = shades.userData.glint; gl.material.opacity = E.bump(p) * 0.95; gl.position.x = lerp(-8, 8, p); });
    // aura: cyan/gold vignette 3 s with rising sparkles
    addFx({ k: 'vignette', c1: 'rgba(46,242,255,0.20)', c2: 'rgba(255,216,77,0.55)', a: 0.75, life: 3000, delay: 1050, sparkles: ['#ffd84d', '#2ef2ff', '#ffffff'] });
    riseSign(o.sign || '😎 CERTIFIED COOL', wx - 96, fy, 1250, 1500);
    aura(o.aura, cx, r.t - 8, 1300);
    at(1500, 420, function (p) { wolf.parts.head.rotation.x = Math.sin(p * TAU) * 0.18; });
    // exit
    at(3500, 450, function (p) { var e = E.inBack(p); place(wolf, wx, fy + 190 * e, 40); place(warden, wardenX, fy + 220 * e, -120); }, function () {
      hide(wolf); hide(warden); warden.root.scale.setScalar(warden.S);
      if (shades.parent) shades.parent.remove(shades); scene.add(shades); shades.visible = false;
    });
    return 4200;
  };

  Events.ROAST_WIN = function (o) {
    var r = rectOr(o), cx = (r.l + r.r) / 2, cy = (r.t + r.b) / 2, fy = floorY(o);
    var w = mob('warden'), right = (o.side === 'right');
    var wx = clamp(right ? r.l - 30 : r.r + 30, 70, W - 70);
    if (Math.abs(wx - cx) < 60) wx = right ? 70 : W - 70;
    show(w, wx, fy, -40);
    w.body.rotation.y = right ? 0.5 : -0.5;
    glow.color.set(0x2ef2ff); glow.position.copy(world(wx, fy - 70, 40));
    cue('anticip', o.id);
    // emerge from the deep dark
    Audio.creak(0, 0.9);
    at(0, 620, function (p) { place(w, wx, fy + 190 * (1 - E.outCubic(p)), -40); w.body.rotation.z = Math.sin(p * 18) * 0.04 * (1 - p); });
    once(0, function () { burstPixels(wx, fy, 22, TEAL.concat(['#2ef2ff']), 200, 160); });
    // charge: lean back, soul core blazes, particles get sucked into the chest
    at(620, 630, function (p) {
      w.body.rotation.x = 0.16 - 0.28 * E.sine(p); w.parts.head.rotation.x = -0.25 * p; w.parts.glowBoost = 1 + p * 2.5; glow.intensity = p * 2.2;
      if (Math.random() < 0.6) { var c = screenOf(w.parts.chest); var a = rand(0, TAU), d = rand(60, 120); addPart({ k: 'spark', x: c.x + Math.cos(a) * d, y: c.y + Math.sin(a) * d, vx: -Math.cos(a) * d * 2.6, vy: -Math.sin(a) * d * 2.6, g: 0, life: 380, s: 3, c: pick(SOUL), drag: 1 }); }
    });
    once(620, function () { Audio.charge(0, 0.63); });
    // BOOM
    once(1250, function () {
      cue('boom', o.id);
      Audio.boom(0); Audio.crackle(0.05, 1.2);
      shake(4, 620, 34);
      for (var i = 0; i < 5; i++) addFx({ k: 'ring', x: cx, y: cy, maxR: Math.hypot(W, H) * (0.9 + i * 0.08), w: 7 - i, c: i % 2 ? '#7ffbff' : '#2ef2ff', life: 900 + i * 120, delay: i * 90 });
      addFx({ k: 'flash', c: '#bffcff', a: 0.28, life: 260 });
      addFx({ k: 'flames', r: r, life: 2600, delay: 60 });
      burstStars(cx, cy, 12, ['#2ef2ff', '#bffcff'], 340);
    });
    at(1250, 420, function (p) { w.body.rotation.x = 0.16 - 0.12 + 0.42 * E.spring(p) * (1 - p * 0.7); w.parts.head.rotation.x = -0.25 + 0.5 * E.bump(p); w.parts.glowBoost = 3.5 - p * 2.5; glow.intensity = 2.2 * (1 - p); });
    var exitAt = 3600;
    if (o.savage) {
      // the Skeleton climbs the message and plants the verdict on top
      var sk = mob('skeleton'), sx = right ? r.l - 6 : r.r + 6;
      sx = clamp(sx, 26, W - 26);
      once(1550, function () { show(sk, sx, r.b + 40, 30); sk.parts.bow.visible = false; sk.body.rotation.y = right ? 0.9 : -0.9; Audio.whoosh(0, 0.25); });
      at(1550, 1000, function (p) {
        var y = lerp(r.b + 40, r.t + 4, E.inOut(p));
        place(sk, sx, y, 30);
        var c = Math.sin(p * PI * 7);
        sk.parts.armR.rotation.x = -2.6 + c * 0.6; sk.parts.armL.rotation.x = -2.6 - c * 0.6;
        sk.parts.legR.rotation.x = -0.6 + c * 0.5; sk.parts.legL.rotation.x = -0.6 - c * 0.5;
      });
      var topX = clamp(cx + (right ? -30 : 30), 30, W - 30);
      at(2550, 320, function (p) {
        place(sk, lerp(sx, topX, p), r.t - E.bump(p) * 34, 30);
        sk.parts.armR.rotation.x = lerp(-2.6, -0.4, p); sk.parts.armL.rotation.x = lerp(-2.6, -0.4, p);
        sk.parts.legR.rotation.x = 0; sk.parts.legL.rotation.x = 0; sk.body.rotation.y = lerp(right ? 0.9 : -0.9, 0, p);
      });
      once(2870, function () {
        cue('plant', o.id); shake(2, 200);
        burstPixels(topX, r.t, 12, ['#ffffff', '#cfcfcf', '#ffb229'], 160, 90);
        popEmoji('🔥', topX - 44, r.t - 26, 0, 46, -20, 60);
        popEmoji('💀', topX + 40, r.t - 30, 120, 40, 20, 70);
        popEmoji('🔥', topX + 4, r.t - 60, 240, 34, 0, 80);
      });
      riseSign(o.sign || "🔥 THAT'S HOT", clamp(topX + (right ? -70 : 70), 60, W - 60), r.t + 2, 2900, 1300);
      at(2950, 500, function (p) { sk.parts.armR.rotation.x = -2.8 * E.bump(p); sk.parts.armR.rotation.z = 0.3 * E.bump(p); });
      at(4300, 380, function (p) { sk.root.scale.setScalar(sk.S * (1 - E.inBack(p) * 0.99)); }, function () { hide(sk); sk.root.scale.setScalar(sk.S); sk.parts.bow.visible = true; });
      exitAt = 4300;
    } else {
      riseSign(o.sign || "🔥 THAT'S HOT", clamp(wx + (right ? 80 : -80), 60, W - 60), fy, 1500, 1500);
    }
    aura(o.aura, cx, r.t - 10, 1450);
    at(exitAt, 520, function (p) { place(w, wx, fy + 220 * E.inBack(p), -40); }, function () { hide(w); glow.intensity = 0; });
    return exitAt + 600;
  };

  Events.SKELETON_FIX = function (o) {
    var r = rectOr(o), cy = (r.t + r.b) / 2, fy = floorY(o);
    var right = (o.side === 'right');
    var sk = mob('skeleton'), arrow = mob('arrow');
    var fromRight = !right; // shoot across the chat from the opposite side
    var sx = fromRight ? W - 40 : 40, feet = clamp(r.b + 70, r.b + 30, fy);
    var target = { x: fromRight ? r.r : r.l, y: cy };
    show(sk, sx + (fromRight ? 90 : -90), feet, 20);
    sk.body.rotation.y = fromRight ? -1.35 : 1.35;
    at(0, 420, function (p) { place(sk, sx + (fromRight ? 90 : -90) * (1 - E.spring(p)), feet, 20); var c = Math.sin(p * PI * 4); sk.parts.legR.rotation.x = c * 0.6; sk.parts.legL.rotation.x = -c * 0.6; });
    // draw: bow arm up & forward, string hand pulls back (anticipation)
    at(420, 560, function (p) {
      var e = E.outCubic(p);
      sk.parts.armL.rotation.x = -1.57 * e; sk.parts.armR.rotation.x = -1.57 * e; sk.parts.armR.rotation.z = 0.25 * e;
      sk.parts.setDraw(e); sk.body.rotation.z = (fromRight ? 1 : -1) * 0.04 * Math.sin(p * 40) * p;
      sk.parts.head.rotation.x = -0.1 * e;
    });
    once(420, function () { Audio.creak(0, 0.55); });
    var p0 = { x: 0, y: 0 };
    once(1000, function () {
      sk.root.updateMatrixWorld(true);
      var bp = screenOf(sk.parts.bow); p0.x = bp.x; p0.y = bp.y;
      sk.parts.setDraw(0); Audio.twang(0); Audio.whoosh(0.03, 0.32);
      arrow.visible = true; arrow.scale.setScalar(2.6); active.add(arrow);
    });
    at(1000, 120, function (p) { sk.parts.armR.rotation.x = -1.57 + 0.4 * E.bump(p); sk.body.position.z = -2 * E.bump(p); });
    var lastTrail = 0;
    at(1000, 360, function (p, t) {
      var x = lerp(p0.x, target.x, p), y = lerp(p0.y, target.y, p) - Math.sin(p * PI) * 46;
      var nx = lerp(p0.x, target.x, p + 0.02), ny = lerp(p0.y, target.y, p + 0.02) - Math.sin((p + 0.02) * PI) * 46;
      arrow.position.copy(world(x, y, 40));
      arrow.rotation.set(0, 0, Math.atan2(-(ny - y), nx - x));
      if (t - lastTrail > 12) { lastTrail = t; addPart({ k: 'trail', x: x, y: y, vx: 0, vy: 0, g: 0, life: 380, s: 5, c: '#8ff7ff', drag: 1 }); }
    });
    once(1360, function () {
      cue(fromRight ? 'hitL' : 'hitR', o.id); shake(2.5, 220, 46); Audio.thud(0);
      burstPixels(target.x, target.y, 14, ['#ffffff', '#d8d8d8', '#8ff7ff'], 170, 40);
      addFx({ k: 'flash', c: '#ffffff', a: 0.14, life: 140 });
    });
    var rest = arrow.rotation.z;
    at(1360, 800, function (p) { arrow.rotation.z = (fromRight ? PI : 0) + Math.sin(p * 40) * 0.18 * (1 - p); });
    // little victory flourish, then leave
    at(1500, 500, function (p) { sk.parts.armL.rotation.x = lerp(-1.57, -0.2, E.outCubic(p)); sk.parts.armR.rotation.x = lerp(-1.57, 0, p); sk.parts.head.rotation.z = Math.sin(p * TAU) * 0.15; });
    at(2600, 420, function (p) { place(sk, sx + (fromRight ? 100 : -100) * E.inBack(p), feet, 20); }, function () { hide(sk); });
    at(2900, 500, function (p) { arrow.scale.setScalar(2.6 * (1 - E.inBack(p) * 0.99)); }, function () { arrow.visible = false; active.delete(arrow); });
    return 3500;
  };

  Events.TOPIC_SHIFT = function (o) {
    var r = rectOr(o), header = o.header || 90;
    var d = mob('dragon'), y = clamp(r.t - 110, header + 60, H * 0.6), beamY = r.t - 8;
    show(d, W + 300, y, -60);
    d.parts.flapSound = !!o.sound;
    d.body.rotation.y = -PI / 2 + 0.38; d.body.rotation.x = 0.12;
    rim.color.set(0xb04dff); at(0, 3200, function (p) { rim.intensity = E.bump(p) * 1.3; });
    Audio.roar(0.15, 1.9);
    once(900, function () { cue('roar', o.id); shake(2.5, 900, 18); });
    var lastP = 0;
    at(0, 3300, function (p, t) {
      var x = lerp(W + 300, -320, p);
      place(d, x, y + Math.sin(p * PI * 2) * 22, -60);
      d.body.rotation.z = Math.sin(p * PI * 2) * 0.08;
      if (t - lastP > 30) { lastP = t; var m = screenOf(d.parts.mouth); addPart({ k: 'px', x: m.x + rand(-10, 10), y: m.y + rand(-6, 6), vx: rand(20, 80), vy: rand(-30, 30), g: 0, life: rand(500, 900), s: pick([3, 4, 5]), c: pick(['#c04dff', '#e7b6ff', '#7a2bd8', '#ff7ac1']), drag: 0.97 }); }
    });
    // head dips, jaw opens, purple plasma beam → divider
    at(1000, 700, function (p) { d.parts.neckDip = 0.5 * E.bump(p); d.parts.jaw.rotation.x = 0.6 * E.bump(p); d.parts.glow.intensity = 3 * E.bump(p); });
    once(1180, function () {
      var m = screenOf(d.parts.mouth);
      addFx({ k: 'beam', x: clamp(m.x, 0, W), y: beamY, w: 16, life: 1500 });
      Audio.sub808(0, 90, 40, 0.9); Audio.shing(0.05);
      cue('beam', o.id);
    });
    at(3300, 1, function () {}, function () { hide(d); d.parts.flapSound = false; });
    return 3500;
  };

  Events.DRAGON_FLYBY = function (o) {
    var d = mob('dragon'), y = clamp((o.header || 90) + 140, 120, H * 0.5);
    show(d, W + 300, y, -80); d.parts.flapSound = !!o.sound;
    d.body.rotation.y = -PI / 2 + 0.38; d.body.rotation.x = 0.12;
    rim.color.set(0xb04dff); at(0, 3000, function (p) { rim.intensity = E.bump(p) * 1.1; });
    Audio.roar(0.2, 1.6);
    once(800, function () { cue('roar', ''); shake(2, 700, 18); });
    at(0, 3000, function (p) { place(d, lerp(W + 300, -320, p), y + Math.sin(p * PI * 2) * 26, -80); d.parts.jaw.rotation.x = 0.4 * E.bump(clamp((p - 0.25) * 3, 0, 1)); }, function () { hide(d); d.parts.flapSound = false; });
    return 3200;
  };

  Events.CAP_DETECTED = function (o) {
    var r = rectOr(o), cx = (r.l + r.r) / 2, fy = floorY(o);
    var v = mob('villager'), right = (o.side === 'right');
    var fromRight = !right, vx = fromRight ? W - 30 : 30, feet = clamp(r.b + 80, r.b + 40, fy);
    addFx({ k: 'spot', r: r, life: 3500 });
    cue('spot', o.id);
    show(v, vx + (fromRight ? 80 : -80), feet, 20);
    v.body.rotation.y = fromRight ? -0.7 : 0.7;
    at(250, 520, function (p) { place(v, vx + (fromRight ? 80 : -80) * (1 - E.spring(p)), feet, 20); v.body.rotation.z = (fromRight ? 1 : -1) * 0.22 * E.outCubic(p); });
    // squint + head tilt: "Hrmmm"
    at(850, 450, function (p) { var e = E.outCubic(p); v.parts.brow.position.y = 6.6 - 0.8 * e; v.parts.brow.rotation.z = 0.15 * e; v.parts.lids.scale.y = e; v.parts.head.rotation.z = (fromRight ? 1 : -1) * 0.22 * e; });
    once(880, function () { Audio.hrmm(0); });
    for (var i = 0; i < 9; i++) (function (k) {
      once(950 + k * 170, function () { var h = screenOf(v.parts.head); addPart({ k: 'glyph', ch: '?', x: h.x + rand(-18, 18), y: h.y - 30, vx: rand(-14, 14), vy: rand(-70, -45), g: 0, life: 1100, s: rand(16, 24), c: pick(['#ffe36b', '#ffffff', '#ffb3d9']), drag: 1 }); });
    })(i);
    at(1400, 900, function (p) { v.parts.head.rotation.y = Math.sin(p * PI * 3) * 0.3; });
    riseSign(o.sign || '🧢 CAP', clamp(vx + (fromRight ? -90 : 90), 60, W - 60), feet, 1300, 1400);
    aura(o.aura, cx, r.t - 10, 1200);
    at(2900, 450, function (p) { place(v, vx + (fromRight ? 90 : -90) * E.inBack(p), feet, 20); }, function () { hide(v); });
    return 3600;
  };

  Events.RESPECT = function (o) {
    var r = rectOr(o), cx = (r.l + r.r) / 2, fy = floorY(o);
    var g = mob('golem'), right = (o.side === 'right'), fromRight = !right;
    var gx = clamp(fromRight ? r.r + 60 : r.l - 60, 60, W - 60), start = fromRight ? W + 80 : -80, feet = clamp(r.b + 120, r.b + 60, fy);
    show(g, start, feet, 0);
    g.body.rotation.y = fromRight ? -0.8 : 0.8;
    rim.color.set(0xffd36b); at(0, 3400, function (p) { rim.intensity = E.bump(p) * 0.9; });
    at(0, 900, function (p) {
      place(g, lerp(start, gx, E.outCubic(p)), feet - Math.abs(Math.sin(p * PI * 2)) * 4, 0);
      var c = Math.sin(p * PI * 2); g.parts.legR.rotation.x = c * 0.5; g.parts.legL.rotation.x = -c * 0.5; g.parts.armR.rotation.x = -c * 0.35; g.parts.armL.rotation.x = c * 0.35;
    });
    once(0, function () { Audio.clank(0); Audio.clank(0.45); });
    // the offering
    once(900, function () { g.parts.poppy.visible = true; });
    at(900, 600, function (p) {
      var e = E.spring(p);
      g.parts.armR.rotation.x = -1.25 * e; g.parts.legR.rotation.x = 0; g.parts.legL.rotation.x = 0; g.parts.armL.rotation.x = 0;
      g.body.rotation.x = 0.16 + 0.12 * e; g.parts.head.rotation.x = 0.2 * e;
      g.body.rotation.y = lerp(fromRight ? -0.8 : 0.8, fromRight ? -1.2 : 1.2, e);
    });
    once(1350, function () {
      cue('respect', o.id); Audio.sparkle(0);
      var pp = screenOf(g.parts.petals);
      for (var i = 0; i < 12; i++) addPart({ k: 'px', x: pp.x, y: pp.y, vx: rand(-60, 60), vy: rand(-90, -20), g: 60, life: rand(900, 1500), s: pick([3, 4]), c: pick(['#d8261c', '#ff5a4a', '#ffd36b']), drag: 0.98 });
      addFx({ k: 'vignette', c1: 'rgba(255,211,107,0.12)', c2: 'rgba(255,211,107,0.4)', a: 0.6, life: 1800 });
    });
    riseSign(o.sign || '🫡 RESPECT', clamp(gx + (fromRight ? 80 : -80), 60, W - 60), feet, 1450, 1300);
    aura(o.aura, cx, r.t - 10, 1450);
    at(3100, 700, function (p) { place(g, lerp(gx, start, E.inCubic(p)), feet, 0); var c = Math.sin(p * PI * 2); g.parts.legR.rotation.x = c * 0.5; g.parts.legL.rotation.x = -c * 0.5; }, function () { hide(g); });
    return 3900;
  };

  Events.HYPE_LAUGH = function (o) {
    var r = rectOr(o), cx = (r.l + r.r) / 2, cy = (r.t + r.b) / 2;
    var a = mob('allay');
    show(a, W + 40, r.t - 120, 60);
    Audio.giggle(0.1); Audio.giggle(0.9);
    var last = 0;
    at(0, 2600, function (p, t) {
      var ang = p * TAU * 1.5;
      var x = lerp(W + 40, cx, Math.min(1, p * 3)) + Math.sin(ang) * (r.r - r.l) * 0.45 * Math.min(1, p * 3);
      var y = lerp(r.t - 120, cy - 50, Math.min(1, p * 3)) + Math.sin(ang * 2) * 28;
      if (p > 0.82) { x = lerp(x, -60, (p - 0.82) / 0.18); y -= (p - 0.82) * 400; }
      place(a, x, y, 60); a.body.rotation.y = Math.cos(ang) * 0.8; a.body.rotation.z = Math.sin(ang) * 0.3;
      if (t - last > 140) { last = t; addPart({ k: 'glyph', ch: pick(['♪', '♫', '♪']), x: x, y: y, vx: rand(-20, 20), vy: rand(-60, -30), g: 0, life: 900, s: rand(16, 22), c: pick(['#86e0ff', '#ffffff', '#ff7ac1']), drag: 1 }); }
    }, function () { hide(a); });
    once(300, function () { cue('laugh', o.id); });
    popEmoji('😂', cx - 30, r.t - 10, 400, 44, -20, 70);
    popEmoji('😂', cx + 34, r.t - 16, 650, 36, 24, 80);
    popEmoji('💀', cx, r.t - 30, 900, 32, 0, 90);
    aura(o.aura, cx, r.t - 10, 600);
    return 2800;
  };

  Events.EMOTIONAL_SUPPORT = function (o) {
    var r = rectOr(o), cx = (r.l + r.r) / 2;
    var a = mob('allay');
    show(a, -40, r.t - 100, 60);
    Audio.chime(0.2, 1046.5); Audio.chime(0.55, 1318.5);
    at(0, 2600, function (p) {
      var x = lerp(-40, cx, E.outCubic(Math.min(1, p * 2))), y = r.t - 70 + Math.sin(p * TAU * 2) * 10;
      if (p > 0.75) { x = lerp(cx, W + 60, (p - 0.75) / 0.25); y -= (p - 0.75) * 300; }
      place(a, x, y, 60); a.body.rotation.y = 0.5;
    }, function () { hide(a); });
    popEmoji('💙', cx, r.t - 40, 1100, 46, 0, 50);
    once(1200, function () { for (var i = 0; i < 8; i++) addPart({ k: 'glyph', ch: '♥', x: cx + rand(-60, 60), y: r.t, vx: rand(-10, 10), vy: rand(-60, -30), g: 0, life: 1200, s: rand(12, 18), c: pick(['#7fd6ff', '#ff7ac1']), drag: 1 }); });
    addFx({ k: 'vignette', c1: 'rgba(90,216,255,0.10)', c2: 'rgba(90,216,255,0.32)', a: 0.6, life: 2400 });
    return 2800;
  };

  Events.ARGUMENT = function (o) {
    var w = mob('warden'), fy = floorY(o), x = W / 2;
    show(w, x, fy + 120, -60);
    addFx({ k: 'pulse', c: 'rgba(0,30,36,0.85)', period: 900, life: 4200 });
    at(0, 700, function (p) { place(w, x, fy + 120 - 70 * E.outCubic(p), -60); });
    for (var i = 0; i < 4; i++) (function (k) {
      once(500 + k * 900, function () { Audio.heartbeat(0); if (k === 0) cue('heartbeat', o.id); });
      at(500 + k * 900, 500, function (p) { w.parts.glowBoost = 1 + E.bump(p) * 2.6; w.parts.tL.scale.setScalar(1 + E.bump(p) * 0.25); w.parts.tR.scale.set(-(1 + E.bump(p) * 0.25), 1 + E.bump(p) * 0.25, 1); });
    })(i);
    at(3800, 500, function (p) { place(w, x, fy + 50 + 90 * E.inBack(p), -60); }, function () { hide(w); });
    return 4400;
  };

  Events.CHEST_DROP = function (o) {
    var c = mob('chest'), x = W / 2, fy = floorY(o) - 20;
    show(c, x, fy - 200, 20);
    at(0, 450, function (p) { place(c, x, lerp(fy - 200, fy, E.inCubic(p)), 20); });
    once(450, function () { shake(2, 200); Audio.thud(0); burstPixels(x, fy, 12, ['#1b332e', '#2b4a43', '#7a2bd8'], 160, 60); });
    at(450, 200, function (p) { c.root.scale.set(c.S * (1 + E.bump(p) * 0.15), c.S * (1 - E.bump(p) * 0.15), c.S); });
    at(800, 500, function (p) { c.parts.lid.rotation.x = -1.6 * E.spring(p); c.parts.light.intensity = 2.5 * p; });
    once(800, function () { Audio.chest(0); cue('chest', o.id); burstStars(x, fy - 40, 12, ['#b04dff', '#2fe0b4', '#ffffff'], 220); });
    popEmoji(o.emoji || '🎁', x, fy - 50, 950, 48, 0, 90);
    at(2600, 400, function (p) { c.root.scale.setScalar(c.S * (1 - E.inBack(p) * 0.99)); }, function () { hide(c); c.root.scale.setScalar(c.S); });
    return 3100;
  };

  Events.XP_BURST = function (o) {
    var r = rectOr(o), cx = (r.l + r.r) / 2, cy = (r.t + r.b) / 2;
    for (var i = 0; i < 16; i++) addPart({ k: 'orb', x: cx, y: cy, vx: rand(-160, 160), vy: rand(-260, -80), g: 300, life: rand(900, 1400), s: rand(4, 7), drag: 0.98 });
    Audio.xp(0); Audio.xp(0.2); Audio.xp(0.4);
    aura(o.aura, cx, r.t - 10, 200);
    return 1500;
  };

  Events.AURA = function (o) { var r = rectOr(o); aura(o.aura || 50, (r.l + r.r) / 2, r.t - 10, 0); return 1800; };

  Events.VICTORY = function (o) {
    var d = Events.COOL_VIBE(o);
    once(1000, function () { Audio.victory(0); });
    return d;
  };

  // ================================================================== GTA × MINECRAFT CHAOS ENGINE
  function seat(rider, cart, x, y, z, k, ry) {
    if (rider.reset) rider.reset();
    cart.parts.chassis.add(rider.root);
    rider.root.position.set(x, y, z); rider.root.scale.setScalar(rider.S * k / cart.S);
    rider.body.rotation.y = ry || 0; rider.root.visible = true; active.add(rider);
  }
  function unseat(rider) { scene.add(rider.root); rider.root.scale.setScalar(rider.S); hide(rider); }

  /** ★–★★ Cruising: Creeper + Skeleton roll along the input bar in an obsidian lowrider minecart. */
  Events.LOWRIDER = function (o) {
    var fy = floorY(o), cart = mob('cart'), cr = mob('creeper'), sk = mob('skeleton');
    var dir = o.side === 'right' ? -1 : 1, x0 = dir > 0 ? -150 : W + 150, x1 = dir > 0 ? W + 150 : -150;
    show(cart, x0, fy, 40); cart.body.rotation.y = dir > 0 ? 0.32 : PI - 0.32;
    seat(cr, cart, 6, 7, 0, 0.62, 0.4); seat(sk, cart, -6, 7, 0, 0.6, 0.4);
    sk.parts.bow.visible = false;
    cue('cruise', o.id || '');
    if (o.sound !== false) Audio.bounceBeat(0.05, 10);
    var dur = o.dur || 4800, hops = [0.22, 0.48, 0.7];
    at(0, dur, function (p, t) {
      place(cart, lerp(x0, x1, p), fy, 40);
      var C = cart.parts.chassis, hop = 0;
      hops.forEach(function (h) { var q = (p - h) / 0.08; if (q > 0 && q < 1) hop = Math.max(hop, E.bump(q)); });
      C.position.y = 2 + Math.abs(Math.sin(t / 115)) * 1.6 + hop * 9;
      C.rotation.z = Math.sin(t / 230) * 0.05 + hop * 0.32;
      C.rotation.x = Math.sin(t / 170) * 0.05;
      cart.parts.wheels.forEach(function (w) { w.rotation.z = -t / 60; });
      cart.parts.under.material.opacity = 0.4 + Math.sin(t / 90) * 0.15;
      cr.parts.head.rotation.x = Math.sin(t / 115) * 0.12; sk.parts.head.rotation.x = Math.sin(t / 115 + 1) * 0.12;
      sk.parts.armR.rotation.x = -2.4 + Math.sin(t / 230) * 0.4;
    }, function () { unseat(cr); unseat(sk); sk.parts.bow.visible = true; hide(cart); });
    hops.forEach(function (h) {
      once(dur * h, function () { Audio.hydraulic(0); });
      once(dur * (h + 0.08), function () { var w0 = screenOf(cart.parts.wheels[0]); burstPixels(w0.x, fy, 10, ['#ffb229', '#ffef7a', '#ff6a1a'], 180, 60); shake(1.2, 120); });
    });
    return dur + 200;
  };
  Events.GTA_CRUISE = Events.LOWRIDER;

  Events.SIRENS = function (o) {
    var d = o.dur || 5200;
    addFx({ k: 'siren', life: d });
    if (o.sound !== false) { Audio.radio(0); Audio.siren(0.3, d / 1000 - 0.8); }
    cue('siren', o.id || '');
    return d;
  };

  var _apex = new THREE.Vector3(), _down = new THREE.Vector3(0, -1, 0);
  /** Police chopper sweeps a translucent 3D spotlight cone over the active message bubbles. */
  Events.HELI_SPOTLIGHT = function (o) {
    var heli = mob('heli'), cone = mob('cone'), header = o.header || 90, dur = o.dur || 5000;
    var rects = (o.rects && o.rects.length ? o.rects : [rectOr(o)]).slice(0, 8);
    var pts = rects.map(function (r) { return { x: (r.l + r.r) / 2, y: (r.t + r.b) / 2, r: Math.max(46, Math.min(110, Math.max(r.r - r.l, r.b - r.t) * 0.6)) }; });
    if (pts.length === 1) pts.push({ x: W - pts[0].x, y: pts[0].y + 40, r: pts[0].r });
    show(heli, -120, header + 34, -200); heli.body.rotation.y = 0.5;
    show(cone, 0, 0, 0);
    addFx({ k: 'searchlight', life: dur });
    if (o.sound !== false) Audio.chopper(0, dur / 1000);
    at(0, dur, function (p) {
      var hx = lerp(-120, W + 120, E.inOut(p)), hy = header + 34 + Math.sin(p * TAU) * 6;
      place(heli, hx, hy, -200); heli.body.rotation.z = -0.12;
      var seg = p * (pts.length - 1), i = Math.min(pts.length - 2, Math.floor(seg)), f = E.inOut(seg - i), a = pts[i], b2 = pts[i + 1];
      SEARCH.x = lerp(a.x, b2.x, f) + Math.sin(p * 31) * 4; SEARCH.y = lerp(a.y, b2.y, f); SEARCH.r = lerp(a.r, b2.r, f);
      heli.root.updateMatrixWorld(true); heli.parts.lamp.getWorldPosition(_apex);
      var dirv = world(SEARCH.x, SEARCH.y, 0).sub(_apex), dist = dirv.length();
      cone.position.copy(_apex); cone.quaternion.setFromUnitVectors(_down, dirv.normalize());
      cone.scale.set(SEARCH.r * 1.1, dist, SEARCH.r * 0.9);
      cone.material.opacity = 0.16 * (p < 0.08 ? p / 0.08 : (p > 0.9 ? (1 - p) / 0.1 : 1));
    }, function () { hide(heli); hide(cone); });
    return dur + 100;
  };

  /** The Iron Golem chases the Creeper across the screen. */
  Events.GOLEM_CHASE = function (o) {
    var fy = floorY(o), cr = mob('creeper'), g = mob('golem'), dur = o.dur || 4200;
    var dir = Math.random() < 0.5 ? -1 : 1, x0 = dir < 0 ? W + 60 : -60, x1 = dir < 0 ? -260 : W + 260;
    show(cr, x0, fy, 30); show(g, x0 - dir * 170, fy, 0);
    cr.body.rotation.y = dir * 1.35; g.body.rotation.y = dir * 1.25;
    g.root.scale.setScalar(g.S * 0.62); cr.root.scale.setScalar(cr.S * 0.72);
    if (o.sound !== false) { Audio.clank(0); Audio.clank(0.4); Audio.clank(0.8); Audio.clank(1.2); }
    at(0, dur, function (p, t) {
      var xc = lerp(x0, x1, p), xg = lerp(x0 - dir * 170, x1 - dir * 120, p);
      place(cr, xc, fy - Math.abs(Math.sin(t / 70)) * 3, 30); cr.walk(t / 45, 0.9);
      place(g, xg, fy - Math.abs(Math.sin(t / 140)) * 2, 0);
      var c = Math.sin(t / 140), swing = E.bump(clamp((p - 0.45) / 0.15, 0, 1));
      g.parts.legR.rotation.x = c * 0.55; g.parts.legL.rotation.x = -c * 0.55;
      g.parts.armR.rotation.x = -c * 0.4 - swing * 2.2; g.parts.armL.rotation.x = c * 0.4 - swing * 2.2;
      cr.parts.flash(E.bump(clamp((p - 0.4) / 0.2, 0, 1)) * (Math.floor(t / 80) % 2));
      cr.parts.head.rotation.y = -dir * 0.6 * E.bump(clamp((p - 0.3) / 0.3, 0, 1));
    }, function () { hide(cr); hide(g); g.root.scale.setScalar(g.S); cr.root.scale.setScalar(cr.S); });
    once(dur * 0.38, function () { Audio.hiss(0, 0.9); });
    once(dur * 0.55, function () { Audio.clank(0); shake(2, 200); burstPixels(W / 2, fy, 12, IRON, 160, 60); });
    return dur + 100;
  };

  /** ★★★–★★★★ Police pursuit: siren rim lights + chopper spotlight + golem-vs-creeper chase. */
  Events.GTA_PURSUIT = function (o) {
    var d0 = Events.SIRENS(Object.assign({}, o, { dur: 5600 }));
    var d1 = Events.HELI_SPOTLIGHT(Object.assign({}, o, { dur: 5400, sound: o.sound }));
    var d2 = Events.GOLEM_CHASE(Object.assign({}, o, { dur: 4600 }));
    return Math.max(d0, d1, d2);
  };

  Events.CREEPER_HISS = function (o) {
    var fy = floorY(o), cr = mob('creeper'), x = W * 0.5, from = W + 50;
    show(cr, from, fy, 30); cr.body.rotation.y = -1.2;
    at(0, 900, function (p, t) { place(cr, lerp(from, x, E.outCubic(p)), fy, 30); cr.walk(t / 60, 0.7 * (1 - p)); });
    at(900, 300, function (p) { cr.body.rotation.y = lerp(-1.2, 0, E.outCubic(p)); cr.walk(0, 0); });
    once(1100, function () { Audio.hiss(0, 1.5); cue('anticip', o.id || ''); });
    at(1100, 1500, function (p, t) { var fl = Math.floor(t / lerp(200, 50, p)) % 2; cr.parts.flash(fl * (0.4 + p * 0.6)); var sc = 1 + p * 0.22 + Math.sin(t / 30) * 0.02 * p; cr.root.scale.set(cr.S * sc, cr.S * (1 + p * 0.12), cr.S * sc); });
    once(2600, function () {
      hide(cr); cr.root.scale.setScalar(cr.S); cr.parts.flash(0);
      var sy = fy - 40; Audio.pop(0); cue('boom', o.id || ''); shake(3.5, 420, 34);
      burstPixels(x, sy, 40, CREEP.concat(['#ffffff', '#1b1b1b']), 320, 160);
      addFx({ k: 'ring', x: x, y: sy, maxR: Math.max(W, H) * 0.6, w: 6, c: '#9be08a', life: 700 });
      addFx({ k: 'flash', c: '#ffffff', a: 0.3, life: 220 });
    });
    return 3200;
  };

  /** ★★★★★ WASTED on the losing bubble (Kotlin greys the chat + stamps the text in sync). */
  Events.GTA_WASTED = function (o) {
    var r = rectOr(o);
    cue('wasted', o.id || '');
    if (o.sound !== false) Audio.wasted(0);
    shake(5, 900, 14);
    addFx({ k: 'flash', c: '#ffffff', a: 0.35, life: 300 });
    addFx({ k: 'crack', x: (r.l + r.r) / 2, y: (r.t + r.b) / 2, life: 2200 });
    for (var i = 0; i < 18; i++) addPart({ k: 'px', x: rand(r.l, r.r), y: rand(r.t, r.b), vx: rand(-30, 30), vy: rand(-40, 10), g: 40, life: rand(1600, 2200), s: pick([3, 4, 5]), c: pick(['#bdbdbd', '#8a8a8a', '#ffffff', '#5a5a5a']), drag: 0.995 });
    return 2100;
  };
  Events.MISSION_PASSED = function (o) {
    var r = rectOr(o), cx = (r.l + r.r) / 2;
    cue('passed', o.id || '');
    if (o.sound !== false) Audio.missionPassed(0);
    addFx({ k: 'vignette', c1: 'rgba(255,200,60,0.18)', c2: 'rgba(255,200,60,0.5)', a: 0.7, life: 3000, sparkles: ['#ffd84d', '#fff3b0', '#ffffff'] });
    burstStars(cx, r.t, 22, ['#ffd84d', '#fff3b0', '#ffb229'], 360);
    aura(o.aura, cx, r.t - 10, 400);
    return Math.max(3400, Events.DRAGON_FLYBY(o));
  };
  /** WASTED on the loser → gold MISSION PASSED + Ender Dragon flyby for the winner. */
  Events.GTA_FINISHER = function (o) {
    Events.GTA_WASTED({ id: o.loserId || o.id, rect: o.loserRect || o.rect, sound: o.sound, header: o.header, input: o.input });
    once(2150, function () { Events.MISSION_PASSED({ id: o.winnerId || '', rect: o.winnerRect || o.rect, aura: o.aura, sound: o.sound, header: o.header, input: o.input }); });
    return 6200;
  };

  /** One of the 16 emotions acted out by a mob: {mob, emoji, color, anim, snd}. */
  Events.EMOTE = function (o) {
    var fy = floorY(o), name = o.mob || 'allay', m = mob(name), x = W * 0.5, fly = name === 'allay';
    var y = fly ? fy - 140 : fy, anim = o.anim || 'bounce', col = o.color || '#ff2e9a';
    show(m, x, y + 160, 30); m.body.rotation.y = 0;
    var k = (name === 'golem' || name === 'warden') ? 0.6 : (name === 'wolf' ? 0.9 : 0.85); m.root.scale.setScalar(m.S * k);
    at(0, 520, function (p) { place(m, x, y + 160 * (1 - E.spring(p)), 30); });
    addFx({ k: 'vignette', c1: hexA(col, 0.12), c2: hexA(col, 0.42), a: 0.65, life: 2600, delay: 200 });
    at(520, 1900, function (p, t) {
      var bd = m.body, hd = m.parts.head;
      if (anim === 'bounce') bd.position.y = Math.abs(Math.sin(p * PI * 4)) * 6;
      else if (anim === 'shiver') bd.rotation.z = Math.sin(t / 22) * 0.06;
      else if (anim === 'spin') bd.rotation.y = E.inOut(p) * TAU;
      else if (anim === 'slump') { bd.rotation.x = 0.16 + 0.35 * E.outCubic(Math.min(1, p * 2)); if (hd) hd.rotation.x = 0.4 * E.outCubic(Math.min(1, p * 2)); }
      else if (anim === 'stomp') { bd.position.y = Math.max(0, Math.sin(p * PI * 3)) * 5; }
      else if (anim === 'nod' && hd) hd.rotation.x = Math.sin(p * PI * 6) * 0.3;
      if (name === 'creeper' && anim === 'shiver') m.parts.flash((Math.floor(t / 120) % 2) * 0.5);
    });
    for (var i = 0; i < 6; i++) popEmoji(o.emoji || '✨', x + rand(-90, 90), y - rand(40, 120), 420 + i * 160, rand(30, 44), rand(-20, 20), rand(50, 90));
    once(500, function () { Audio.sparkle(0); if (o.snd && typeof Audio[o.snd] === 'function') Audio[o.snd](0.1, 1.2); });
    at(2500, 420, function (p) { place(m, x, y + 180 * E.inBack(p), 30); }, function () { hide(m); m.root.scale.setScalar(m.S); if (m.reset) m.reset(); });
    return 3000;
  };

  // ------------------------------------------------------------------ residents: the cast that LIVES in the chat
  // Separate instances from the reaction cast, so a big reaction never fights over a mob. While a chat
  // is open the Skeleton patrols the top edge of the input bar and the cyber-wolf sits at its left end;
  // cameos (Warden, Allay, Villager) wander through now and then. They react to every message: my
  // messages get an arrow (bubble recoils), incoming ones send a sculk vibration to the wolf.
  // During a big reaction they pop out of the way, then pop straight back.
  var Res = { on: false, built: false, header: 90, input: 0, duck: 0, sk: null, wolf: null, arrow: null, cams: null, cam: null, nextCameo: 0, lastShot: -1e9 };
  var RS = { sk: 0.68, wolf: 0.62, warden: 0.52, allay: 0.8, villager: 0.6, golem: 0.5, creeper: 0.62, enderman: 0.6, dragon: 0.34 };
  function approach(a, b, k) { return a + (b - a) * Math.min(1, Math.max(0, k)); }
  function resFloor() {
    var f = Res.input > 0 ? Res.input : H - 76;
    return clamp(f, (Res.header || 80) + 140, H - 4) - 1;
  }
  function resBuild() {
    if (Res.built) return;
    Res.built = true;
    var fy = resFloor();
    Res.sk = { m: rigLife('skeleton', buildSkeleton()), k: RS.sk, x: W * 0.58, y: fy, dir: -1, state: 'pause', until: 0, tx: W * 0.58, look: 0, phase: 0, shoot: null, born: 0 };
    Res.wolf = { m: rigLife('wolf', buildWolf()), k: RS.wolf, x: 36, y: fy, perkAt: -1e9, lookAt: 0, trickAt: 0, trick: null, born: 0 };
    Res.wolf.m.body.rotation.set(0.12, 0.55, 0);
    Res.arrow = buildArrow();
    Res.cams = { warden: rigLife('warden', buildWarden()), allay: rigLife('allay', buildAllay()), villager: rigLife('villager', buildVillager()) };
    Res.shades = buildShades();
  }
  function resAll() {
    var a = [];
    if (!Res.built) return a;
    a.push(Res.sk.m.root, Res.wolf.m.root, Res.arrow);
    for (var k in Res.cams) a.push(Res.cams[k].root);
    return a;
  }
  function setResidents(on) {
    if (on === Res.on) return;
    if (on) {
      resBuild();
      Res.on = true;
      var t = now(), fy = resFloor();
      Res.sk.born = t + 160; Res.wolf.born = t;
      Res.sk.y = fy; Res.wolf.y = fy;
      Res.sk.x = clamp(rand(W * 0.4, W * 0.75), 100, W - 56); Res.sk.state = 'pause'; Res.sk.until = t + rand(900, 2200); Res.sk.shoot = null;
      Res.sk.m.reset(); Res.sk.m.body.rotation.y = 0.35;
      Res.sk.m.root.visible = true; Res.wolf.m.root.visible = true;
      Res.wolf.trickAt = t + rand(9000, 16000);
      Res.nextCameo = t + rand(7000, 12000);
      SkitNext = t + chaosPick(40000, 14000, 6000); Quiet.at = t; Quiet.slept = false;
      Res.sk.perch = null; Res.sk.jump = null; Res.sk.gag = null; Res.sk.skit = null;
      Res.duck = 0;
      once(0, function () { burstPixels(Res.wolf.x, fy - 4, 8, ['#2ef2ff', '#ff2e9a', '#1c1527'], 110, 70); });
      once(160, function () { burstPixels(Res.sk.x, fy - 4, 8, ['#e6e6e6', '#bdbdbd', '#6b6b6b'], 110, 70); });
    } else {
      Res.on = false;
      Res.cam = null;
      endSkit(true);
      intReset();
      if (Res.sk) Res.sk.shoot = null;
      resAll().forEach(function (o) { o.visible = false; });
    }
    kick();
  }
  function popScale(born, t) { return t < born ? 0.001 : clamp(E.spring(clamp((t - born) / 520, 0, 1)), 0.001, 1.4); }

  function stepSkeleton(s, t, dt, fy) {
    var m = s.m, P = m.parts, b = m.body;
    var minX = 100, maxX = W - 56;
    m.idle(t);
    if (s.jump) { stepJump(s, t, dt); return; }
    if (stepPerch(s, t, dt, fy)) return;
    var hot = typingHot(t);
    if (s.shoot) { stepShot(s, t, dt); }
    else if (s.state === 'walk') {
      var d = s.tx - s.x, stepPx = 34 * dt;
      if (Math.abs(d) <= stepPx) { s.x = s.tx; s.state = 'pause'; s.until = t + rand(1500, 4600); s.look = pick([-0.7, -0.35, 0, 0.35, 0.7]); }
      else { s.x += (d > 0 ? 1 : -1) * stepPx; s.dir = d > 0 ? 1 : -1; }
      s.phase += dt * 8;
      var c = Math.sin(s.phase);
      P.legR.rotation.x = c * 0.6; P.legL.rotation.x = -c * 0.6;
      P.armR.rotation.x = -c * 0.45; P.armL.rotation.x = c * 0.45;
      b.position.y = Math.abs(Math.cos(s.phase)) * 0.7;
      b.rotation.y = approach(b.rotation.y, s.dir * 1.35, dt * 9);
      P.head.rotation.y = approach(P.head.rotation.y, 0, dt * 6);
    } else {
      [P.legR, P.legL, P.armR, P.armL].forEach(function (o) { o.rotation.x = approach(o.rotation.x, 0, dt * 10); o.rotation.z = approach(o.rotation.z, 0, dt * 10); });
      b.position.y = approach(b.position.y, 0, dt * 10);
      b.rotation.y = approach(b.rotation.y, s.look, dt * 5);
      P.head.rotation.y = Math.sin(t / 780) * 0.4;
      P.head.rotation.x = Math.sin(t / 1300) * 0.08;
      if (hot) {
        // lean over the keyboard, watching you type
        var kx = clamp(Typing.x, minX, maxX);
        if (Math.abs(kx - s.x) > 70) { s.tx = clamp(kx + (s.x > kx ? 34 : -34), minX, maxX); s.state = 'walk'; }
        else { b.rotation.x = approach(b.rotation.x, 0.5, dt * 6); b.rotation.y = approach(b.rotation.y, s.x > kx ? -0.45 : 0.45, dt * 5); P.armL.rotation.x = approach(P.armL.rotation.x, 0.4, dt * 6); P.armR.rotation.x = approach(P.armR.rotation.x, 0.4, dt * 6); }
      } else if (t > s.until) {
        var plat = pickPlat(s.x, fy, null, 300);
        if (plat && Math.random() < chaosPick(0.2, 0.45, 0.65)) startJump(s, t, clamp(s.x, plat.l + 24, plat.r - 24), plat.t, plat.id, Chaos.lv === 2 && Math.random() < 0.35);
        else {
          var tx = clamp(s.x + rand(-1, 1) * W * 0.45, minX, maxX);
          if (Math.abs(tx - s.x) < 40) tx = s.x > (minX + maxX) / 2 ? minX + rand(0, 40) : maxX - rand(0, 40);
          s.tx = tx; s.state = 'walk';
        }
      }
    }
    if (!hot && !s.shoot && b.rotation.x > 0.17) b.rotation.x = approach(b.rotation.x, 0.16, dt * 6);
    s.x = clamp(s.x, minX - 10, maxX + 10);
    s.y = approach(s.y, fy, dt * 16);
  }

  /** The resident Skeleton turns, draws and lands an arrow on a fresh bubble. */
  function stepShot(s, t, dt) {
    var m = s.m, P = m.parts, b = m.body, sh = s.shoot, e = t - sh.start, A = Res.arrow;
    var dir = sh.tx > s.x ? 1 : -1, T0 = sh.trick ? 520 : 0;
    if (e < T0) {
      var q0 = e / T0; b.rotation.y = dir * 1.25 + E.inOut(q0) * TAU; b.position.y = E.bump(q0) * 9;
      if (!sh.sp) { sh.sp = true; Audio.whoosh(0, 0.35); pop(m, 0.6); feel(m, 'smug', 3600); }
      return;
    }
    e -= T0;
    if (e < 260) {
      b.rotation.y = approach(b.rotation.y, dir * 1.25, dt * 14);
      [P.legR, P.legL].forEach(function (o) { o.rotation.x = approach(o.rotation.x, 0, dt * 14); });
      b.position.y = approach(b.position.y, 0, dt * 14);
    } else if (e < 760) {
      var p = E.outCubic((e - 260) / 500);
      P.armL.rotation.x = -1.57 * p - 0.45 * p; P.armR.rotation.x = -1.57 * p - 0.45 * p; P.armR.rotation.z = 0.25 * p;
      P.setDraw(p); P.head.rotation.x = -0.3 * p; P.head.rotation.y = approach(P.head.rotation.y, 0, dt * 10);
      b.rotation.y = dir * 1.25; b.rotation.z = -dir * 0.03 * Math.sin(e / 18) * p;
      if (!sh.creak) { sh.creak = true; Audio.creak(0, 0.45); }
    } else if (!sh.fired) {
      sh.fired = true;
      m.root.updateMatrixWorld(true);
      var bp = screenOf(P.bow); sh.x0 = bp.x; sh.y0 = bp.y;
      P.setDraw(0); Audio.twang(0); Audio.whoosh(0.02, 0.28);
      A.visible = true; A.scale.setScalar(2.1);
      b.rotation.z = 0;
    } else if (e < 1080) {
      var q = (e - 760) / 320;
      var x = lerp(sh.x0, sh.tx, q), y = lerp(sh.y0, sh.ty, q) - Math.sin(q * PI) * 40;
      var q2 = Math.min(1, q + 0.03), nx = lerp(sh.x0, sh.tx, q2), ny = lerp(sh.y0, sh.ty, q2) - Math.sin(q2 * PI) * 40;
      A.position.copy(world(x, y, 40)); A.rotation.set(0, 0, Math.atan2(-(ny - y), nx - x));
      if (t - (sh.trail || 0) > 14) { sh.trail = t; addPart({ k: 'trail', x: x, y: y, vx: 0, vy: 0, g: 0, life: 320, s: 4, c: '#8ff7ff', drag: 1 }); }
      P.armR.rotation.x = -2.02 + 0.4 * E.bump(Math.min(1, (e - 760) / 140));
    } else if (!sh.hit) {
      sh.hit = true;
      A.position.copy(world(sh.tx, sh.ty, 40));
      cue(sh.tx < s.x ? 'hitL' : 'hitR', sh.id); Audio.thud(0);
      burstPixels(sh.tx, sh.ty, 12, ['#ffffff', '#d8d8d8', '#8ff7ff'], 150, 40);
      if (sh.label) shout(sh.label, sh.tx + 10, sh.ty - 22, '#ffd84d');
      sh.rest = A.rotation.z;
    } else if (e < 4080) {
      // the arrow sticks in the bubble and wobbles for 3 s
      var w = (e - 1080) / 3000, wa = Math.min(1, (e - 1080) / 520);
      A.rotation.z = sh.rest + Math.sin((e - 1080) / 1000 * TAU * 5) * 0.16 * (1 - w);
      P.armL.rotation.x = lerp(-2.02, 0, E.outCubic(wa)); P.armR.rotation.x = lerp(-2.02, 0, E.outCubic(wa)); P.armR.rotation.z = 0;
      P.head.rotation.x = lerp(-0.3, 0, wa); P.head.rotation.z = Math.sin(wa * TAU) * 0.15;
      if (sh.trick && !sh.lol && e > 1300) { sh.lol = true; feel(m, 'laugh', 1200); Audio.giggle(0); }
    } else if (e < 4380) {
      A.scale.setScalar(2.1 * Math.max(0.001, 1 - E.inBack((e - 4080) / 300)));
    } else {
      A.visible = false; s.shoot = null; s.state = 'pause'; s.until = t + rand(1200, 3000); s.look = dir * 0.4;
      P.head.rotation.z = 0;
    }
  }

  function stepWolf(w, t, dt, fy) {
    var m = w.m, P = m.parts, b = m.body;
    m.idle(t);
    var perk = clamp(1 - (t - w.perkAt) / 900, 0, 1);
    var look = clamp(w.lookAt, -1, 1);
    P.head.rotation.y = approach(P.head.rotation.y, perk > 0 ? look * 0.7 : Math.sin(t / 2100) * 0.35, dt * 8);
    P.head.rotation.x = approach(P.head.rotation.x, perk > 0 ? -0.35 * E.bump(Math.min(1, (t - w.perkAt) / 600)) : 0, dt * 10);
    b.position.y = perk > 0 ? Math.abs(Math.sin(clamp((t - w.perkAt) / 380, 0, 1) * PI)) * 3 : approach(b.position.y, 0, dt * 10);
    if (perk > 0) P.tail.rotation.z = Math.sin(t / 55) * 0.8;
    // little tricks so it never feels frozen: head tilt, happy spin
    if (!w.trick && t > w.trickAt && !(Res.sk && Res.sk.shoot)) { w.trick = { k: pick(['tilt', 'spin', 'tilt']), s: t }; }
    if (w.trick) {
      var q = (t - w.trick.s) / (w.trick.k === 'spin' ? 900 : 1400);
      if (q >= 1) { w.trick = null; w.trickAt = t + rand(12000, 24000); b.rotation.y = 0.55; P.head.rotation.z = 0; }
      else if (w.trick.k === 'tilt') { P.head.rotation.z = Math.sin(q * PI) * 0.4 * (q < 0.5 ? 1 : -1); }
      else { b.rotation.y = 0.55 + E.inOut(q) * TAU; b.position.y = Math.sin(q * PI) * 5; }
    }
    w.y = approach(w.y, fy, dt * 16);
  }

  function startCameo(kind, t, reason) {
    if (!Res.on || Res.cam || Skit || t < busyUntil) return false;
    var m = Res.cams[kind]; if (!m) return false;
    var fromRight = kind === 'warden' ? true : Math.random() < 0.5;
    m.reset(); m.root.visible = true;
    var c = { kind: kind, m: m, s: t, fromRight: fromRight, reason: reason || '' };
    if (kind === 'warden') c.dur = 6200; else if (kind === 'allay') c.dur = 6000; else c.dur = 8200;
    Res.cam = c;
    if (kind === 'warden') Audio.creak(0.1, 0.6);
    return true;
  }

  function stepCameo(c, t, dt, fy) {
    var m = c.m, P = m.parts, b = m.body, e = t - c.s, q = e / c.dur, k = RS[c.kind], fr = c.fromRight;
    if (q >= 1) { m.root.visible = false; Res.cam = null; return; }
    m.idle(t);
    var off = fr ? W + 60 : -60;
    if (c.kind === 'warden') {
      // heavy walk in from the edge, sniff the chat with the soul-core pulsing, walk back out
      var stand = W - 64, x;
      if (e < 1700) { var p = E.outCubic(e / 1700); x = lerp(off, stand, p); var cy = Math.sin(e / 1700 * PI * 3); P.legR.rotation.x = cy * 0.45; P.legL.rotation.x = -cy * 0.45; P.armR.rotation.x = -cy * 0.25; P.armL.rotation.x = cy * 0.25; b.rotation.y = -1.0; }
      else if (e < c.dur - 1700) {
        x = stand; [P.legR, P.legL, P.armR, P.armL].forEach(function (o) { o.rotation.x = approach(o.rotation.x, 0, dt * 8); });
        b.rotation.y = approach(b.rotation.y, -0.35, dt * 4);
        var se = e - 1700;
        P.head.rotation.x = -0.12 + Math.sin(se / 260) * 0.08; P.head.rotation.y = Math.sin(se / 700) * 0.4;
        var beat = Math.pow(Math.max(0, Math.sin(se / 1000 * PI * 1.3)), 10);
        P.glowBoost = 1 + beat * 2.4; P.tL.scale.setScalar(1 + beat * 0.25); P.tR.scale.set(-(1 + beat * 0.25), 1 + beat * 0.25, 1);
        if (!c.beat && se > 500) { c.beat = true; Audio.heartbeat(0); if (c.reason === 'mention') { var hp = screenOf(P.chest); addFx({ k: 'ring', x: hp.x, y: hp.y, maxR: 90, w: 3, c: '#2ef2ff', life: 900 }); } }
      } else { var p2 = E.inCubic((e - (c.dur - 1700)) / 1700); x = lerp(stand, off, p2); var cy2 = Math.sin(p2 * PI * 3); P.legR.rotation.x = cy2 * 0.45; P.legL.rotation.x = -cy2 * 0.45; b.rotation.y = approach(b.rotation.y, 1.2, dt * 6); P.glowBoost = 1; }
      place(m, x, fy, -30);
    } else if (c.kind === 'allay') {
      var ax = lerp(fr ? W + 40 : -40, fr ? -40 : W + 40, q);
      var top = (Res.header || 90) + 40, low = fy - 110;
      var ay = lerp(top, Math.max(top + 10, low), 0.55 + Math.sin(q * TAU * 1.5) * 0.35);
      place(m, ax, ay, 60);
      b.rotation.y = (fr ? -1 : 1) * 0.7 + Math.sin(e / 400) * 0.3; b.rotation.z = Math.sin(e / 300) * 0.15;
      if (t - (c.note || 0) > 420) { c.note = t; addPart({ k: 'glyph', ch: pick(['♪', '♫']), x: ax, y: ay - 10, vx: rand(-12, 12), vy: rand(-40, -24), g: 0, life: 900, s: rand(13, 17), c: pick(['#86e0ff', '#ffffff', '#ff7ac1']), drag: 1 }); }
      if (!c.chime && q > 0.35) { c.chime = true; Audio.chime(0, 1318.5); }
    } else {
      // villager strolls across the floor, stops mid-way: "Hrmm", shakes its head at the chat
      var mid = W * (fr ? 0.62 : 0.38), vx;
      var walkIn = c.dur * 0.38, pauseEnd = c.dur * 0.62;
      if (e < walkIn) { vx = lerp(off, mid, e / walkIn); b.rotation.y = fr ? -1.3 : 1.3; b.position.y = Math.abs(Math.sin(e / 160)) * 0.8; b.rotation.z = Math.sin(e / 160) * 0.05; }
      else if (e < pauseEnd) {
        vx = mid; b.position.y = 0; b.rotation.z = 0; b.rotation.y = approach(b.rotation.y, 0, dt * 5);
        var pe = (e - walkIn) / (pauseEnd - walkIn);
        P.head.rotation.y = Math.sin(pe * PI * 3) * 0.35; P.lids.scale.y = 0.6 * E.bump(pe); P.brow.position.y = 6.6 - 0.6 * E.bump(pe);
        if (!c.hrmm && pe > 0.15) { c.hrmm = true; Audio.hrmm(0); var hp2 = screenOf(P.head); addPart({ k: 'glyph', ch: '?', x: hp2.x, y: hp2.y - 18, vx: 0, vy: -40, g: 0, life: 1000, s: 18, c: '#ffe36b', drag: 1 }); }
      } else { var p3 = (e - pauseEnd) / (c.dur - pauseEnd); vx = lerp(mid, fr ? -60 : W + 60, p3); b.rotation.y = fr ? -1.3 : 1.3; b.position.y = Math.abs(Math.sin(e / 160)) * 0.8; P.head.rotation.y = 0; }
      place(m, vx, fy, -12);
    }
    var pop = clamp(Math.min(1, e / 260) * Math.min(1, (c.dur - e) / 260), 0.001, 1);
    if (c.kind === 'allay') m.root.scale.setScalar(m.S * k * Math.max(0.001, pop * (1 - Res.duck)));
    else m.root.scale.setScalar(m.S * k * Math.max(0.001, 1 - Res.duck));
  }

  function stepResidents(t, dt) {
    if (!Res.on || !Res.built) return false;
    var fy = resFloor();
    var reacting = t < busyUntil;
    Res.duck = approach(Res.duck, reacting ? 1 : 0, dt * (reacting ? 12 : 7));
    if (reacting && Res.cam) { Res.cam.m.root.visible = false; Res.cam = null; }
    if (reacting && Res.sk.shoot) { Res.arrow.visible = false; Res.sk.shoot = null; }
    if (reacting && (Int.held || Res.sk.pose || Res.wolf.pose)) intReset();
    if (reacting && Skit) endSkit(true);
    if (!interact(Res.sk, t, dt, fy) && !Res.sk.skit) { stepSkeleton(Res.sk, t, dt, fy); stepGag(Res.sk, t); }
    if (Int.held !== Res.wolf && !Res.wolf.ph && !Res.wolf.pose && Math.abs(Res.wolf.x - 36) > 2) Res.wolf.x = approach(Res.wolf.x, 36, dt * 1.6);
    if (!interact(Res.wolf, t, dt, fy)) stepWolf(Res.wolf, t, dt, fy);
    stepSkit(t, dt, fy);
    dizzy(Res.sk, t); dizzy(Res.wolf, t);
    var sk = Res.sk, wf = Res.wolf, hide = Res.duck > 0.98;
    sk.m.root.visible = !hide; wf.m.root.visible = !hide;
    place(sk.m, sk.x, sk.y - hopOf(sk, t), 20); place(wf.m, wf.x, wf.y - hopOf(wf, t), 30);
    sk.m.root.scale.setScalar(sk.m.S * sk.k * popScale(sk.born, t) * Math.max(0.001, 1 - Res.duck));
    wf.m.root.scale.setScalar(wf.m.S * wf.k * popScale(wf.born, t) * Math.max(0.001, 1 - Res.duck));
    squash(sk, t); squash(wf, t);
    pushHits(t);
    if (Res.cam) stepCameo(Res.cam, t, dt, fy);
    else if (!reacting) directorTick(t, fy);
    return true;
  }

  // ---- touch: poke (jump / squeak / drop an item / shoot back), drag-flick with bouncy gravity, double-tap 😎 pose
  var Int = { held: null, target: null, dragging: false, downX: 0, downY: 0, samples: [], lastTapAt: 0, lastTapMob: null, lastBoxesAt: 0, boxKey: '' };
  var DROPS = { skeleton: ['🦴', '🏹'], wolf: ['🦴', '💎'], warden: ['💀', '🔊'], allay: ['💎', '🎵'], villager: ['💎', '🍞'] };
  var _bb = new THREE.Box3(), _bc = new THREE.Vector3();
  function intMobs() {
    var a = [];
    if (Res.on && Res.built && Res.duck < 0.05) {
      a.push(Res.sk, Res.wolf); if (Res.cam) a.push(Res.cam);
      if (Skit) Skit.list.forEach(function (x) { if (x.m.root.visible && x.sc > 0.5) a.push(x); });
    }
    return a;
  }
  function kindOf(s) { return s === Res.sk ? 'skeleton' : (s === Res.wolf ? 'wolf' : (s.kind || 'allay')); }
  function screenBox(root) {
    _bb.setFromObject(root); if (_bb.isEmpty()) return null;
    var l = 1e9, t = 1e9, r = -1e9, b = -1e9;
    for (var i = 0; i < 8; i++) {
      _bc.set(i & 1 ? _bb.max.x : _bb.min.x, i & 2 ? _bb.max.y : _bb.min.y, i & 4 ? _bb.max.z : _bb.min.z).project(camera);
      var x = (_bc.x + 1) / 2 * W, y = (1 - _bc.y) / 2 * H;
      if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y;
    }
    return { l: l - 12, t: t - 12, r: r + 12, b: b + 8 };
  }
  function pushHits(t) {
    if (t - Int.lastBoxesAt < 110) return;
    Int.lastBoxesAt = t;
    var out = [];
    intMobs().forEach(function (s) {
      s.box = null;
      if (!s.m.root.visible) return;
      var bb = screenBox(s.m.root); if (!bb) return;
      s.box = bb; out.push(Math.round(bb.l) + ',' + Math.round(bb.t) + ',' + Math.round(bb.r) + ',' + Math.round(bb.b));
    });
    var key = out.join('|');
    if (key !== Int.boxKey) { Int.boxKey = key; try { Bridge.hits(key); } catch (e) {} }
  }
  function intReset() {
    Int.held = null; Int.target = null; Int.dragging = false;
    [Res.sk, Res.wolf].forEach(function (s) { if (s) { s.ph = null; s.pose = null; } });
    if (Res.shades && Res.shades.parent && Res.shades.parent !== scene) { Res.shades.parent.remove(Res.shades); scene.add(Res.shades); }
    if (Res.shades) Res.shades.visible = false;
    if (Int.boxKey !== '') { Int.boxKey = ''; try { Bridge.hits(''); } catch (e) {} }
  }
  function hopOf(s, t) { return s.hop && t - s.hop < 420 ? E.bump((t - s.hop) / 420) * 26 : 0; }
  function squash(s, t) {
    if (!s.squash || t - s.squash > 320) return;
    var k = E.bump((t - s.squash) / 320), sc = s.m.root.scale;
    sc.set(sc.x * (1 + 0.16 * k), sc.y * (1 - 0.24 * k), sc.z * (1 + 0.16 * k));
  }
  function hitMob(x, y) {
    var best = null;
    intMobs().forEach(function (s) {
      var bb = s.box || (s.m.root.visible ? screenBox(s.m.root) : null);
      if (bb) s.box = bb;
      if (bb && x >= bb.l && x <= bb.r && y >= bb.t && y <= bb.b) best = s;
    });
    return best;
  }
  function kickLegs(m, t, a) {
    var P = m.parts, c = Math.sin(t / 60) * a;
    if (P.legR) { P.legR.rotation.x = c; P.legL.rotation.x = -c; }
    if (P.fl) { P.fl.rotation.x = c; P.fr.rotation.x = -c; }
  }
  function interact(s, t, dt, fy) {
    var m = s.m, b = m.body;
    if (Int.held === s) {
      var n = Int.samples.length, vx = n > 1 ? Int.samples[n - 1].x - Int.samples[n - 2].x : 0;
      b.rotation.z = approach(b.rotation.z, clamp(-vx * 0.02, -0.5, 0.5), dt * 10);
      kickLegs(m, t, 1.0);
      return true;
    }
    if (s.ph) {
      var P = s.ph, y0 = s.y;
      P.vy += 2300 * dt; s.x += P.vx * dt; s.y += P.vy * dt; b.rotation.z -= P.spin * dt;
      if (Math.abs(P.vx) + Math.abs(P.vy) > 1500) P.wild = true;
      var pl = s === Res.sk && P.vy > 0 ? platUnder(s.x, y0, s.y) : null;
      if (pl) {
        s.y = pl.t; pop(m, 1); Audio.thud(0); burstPixels(s.x, pl.t, 8, ['#ffffff', '#cfcfcf', '#ff2e9a'], 110, 40);
        if (Math.abs(P.vy) > 420) { P.vy = -Math.abs(P.vy) * 0.42; P.vx *= 0.7; }
        else {
          s.ph = null; b.rotation.z = 0; s.perch = { id: pl.id, until: t + rand(3500, 6500), dx: s.x - pl.l, tx: s.x - pl.l };
          if (P.wild) { s.dizzy = t + 1800; feel(m, 'shocked', 900); }
        }
        return true;
      }
      if (s.x < 16) { s.x = 16; P.vx = Math.abs(P.vx) * 0.6; Audio.thud(0); shake(1.2, 120); }
      if (s.x > W - 16) { s.x = W - 16; P.vx = -Math.abs(P.vx) * 0.6; Audio.thud(0); shake(1.2, 120); }
      var top = (Res.header || 80) + 30; if (s.y < top) { s.y = top; P.vy = Math.abs(P.vy) * 0.4; }
      if (s.y >= fy) {
        s.y = fy;
        if (Math.abs(P.vy) > 260) {
          P.vy = -Math.abs(P.vy) * 0.52; P.vx *= 0.78; P.spin *= 0.6; pop(m, 1);
          burstPixels(s.x, fy, 6, ['#ffffff', '#cfcfcf', '#2ef2ff'], 120, 50); Audio.thud(0);
        } else {
          s.ph = null; pop(m, 0.8);
          if (P.wild) { s.dizzy = t + 1800; feel(m, 'shocked', 900); }
          b.rotation.z = 0; if (s === Res.wolf) b.rotation.set(0.12, 0.55, 0);
          if (s === Res.sk) { s.state = 'pause'; s.until = t + 900; }
        }
      }
      kickLegs(m, t, 0.8);
      return true;
    }
    if (s.pose) { stepPose(s, t, dt); return true; }
    return false;
  }
  function dropItem(ch, x, y, floor) {
    var e = temp(emojiSprite(ch, 30)), fy = Math.max(floor, resFloor() - 6);
    var st = { x: x, y: y, vx: rand(-90, 90), vy: rand(-380, -260), rest: false, last: now() };
    e.position.copy(world(x, y, 50));
    at(0, 2600, function (p, t) {
      var dt = Math.min(0.05, (t - st.last) / 1000); st.last = t;
      if (!st.rest) {
        st.vy += 1500 * dt; st.x += st.vx * dt; st.y += st.vy * dt;
        if (st.y > fy) { st.y = fy; if (Math.abs(st.vy) > 140) { st.vy *= -0.45; st.vx *= 0.7; } else st.rest = true; }
        e.material.rotation += st.vx * dt * 0.02;
      }
      e.position.copy(world(st.x, st.y, 50));
      e.material.opacity = p > 0.8 ? 1 - (p - 0.8) / 0.2 : 1;
    }, function () { e.visible = false; });
    Audio.xp(0.05);
  }
  function poke(s, t, x, y) {
    var kind = kindOf(s), r = Math.random();
    activity(t); Focus.x = x; Focus.y = y; Focus.t = t;
    if (s.onPoke && s.onPoke(t)) { s.hop = t; pop(s.m, 0.8); return; }
    s.hop = t; Audio.squeak(0); cue('poke', kind); pop(s.m, 1);
    feel(s.m, 'shocked', 420);
    once(420, function () { feel(s.m, r < 0.5 ? 'angry' : 'smug', 1500); });
    burstStars(x, y, 5, ['#ffffff', '#ffd84d', '#2ef2ff'], 140);
    if (kind === 'skeleton' && r < 0.4 && !s.shoot && !s.pose) { s.hop = 0; s.pose = { k: 'shoot', s: t, x: x, y: y }; return; }
    var bb = s.box || { l: x - 20, r: x + 20, t: y - 40, b: y };
    if (r < 0.8) dropItem(pick(DROPS[kind] || ['💎']), (bb.l + bb.r) / 2, bb.t + (bb.b - bb.t) * 0.4, bb.b - 4);
    if (kind === 'wolf') { Audio.woof(0.05); s.perkAt = t; }
    var h = s.m.parts.head;
    if (h) at(0, 420, function (p) { h.rotation.z = Math.sin(p * PI * 4) * 0.35 * (1 - p); });
  }
  function startPose(s, t) {
    if (s !== Res.sk && s !== Res.wolf) { var bx0 = s.box || { l: W / 2, r: W / 2, t: H / 2 }; poke(s, t, (bx0.l + bx0.r) / 2, bx0.t + 20); return; }
    if (s.pose && s.pose.k === 'pose') return;
    if (s === Res.sk) { s.shoot = null; Res.arrow.visible = false; }
    if (Res.shades.parent && Res.shades.parent !== scene) { Res.shades.parent.remove(Res.shades); scene.add(Res.shades); }
    s.ph = null; s.hop = 0; s.pose = { k: 'pose', s: t };
  }
  function stepPose(s, t, dt) {
    var m = s.m, P = m.parts, b = m.body, ps = s.pose, e = t - ps.s;
    if (ps.k === 'shoot') {
      var A = Res.arrow;
      if (e < 420) {
        b.rotation.y = approach(b.rotation.y, 0, dt * 12);
        var q = E.outCubic(e / 420); P.armL.rotation.x = -1.57 * q; P.armR.rotation.x = -1.57 * q; P.setDraw(q); P.head.rotation.x = -0.1 * q;
        if (!ps.creak) { ps.creak = true; Audio.creak(0, 0.4); }
      } else if (!ps.fired) {
        ps.fired = true; P.setDraw(0); Audio.twang(0); Audio.whoosh(0.02, 0.25);
        m.root.updateMatrixWorld(true); var bp = screenOf(P.bow); ps.x0 = bp.x; ps.y0 = bp.y;
        A.visible = true; A.scale.setScalar(2.1);
      } else if (e < 760) {
        var f = (e - 420) / 340;
        A.position.copy(world(lerp(ps.x0, ps.x, f), lerp(ps.y0, ps.y, f), lerp(40, camera.position.z * 0.62, f * f)));
        A.rotation.set(0, -PI / 2 + 0.25, 0); A.scale.setScalar(2.1 * (1 + f * 0.6));
      } else if (!ps.hit) {
        ps.hit = true; A.visible = false; Audio.thud(0); Audio.shing(0.02); shake(3, 260, 40);
        addFx({ k: 'crack', x: ps.x, y: ps.y, life: 1600 }); addFx({ k: 'flash', c: '#ffffff', a: 0.12, life: 120 });
        cue('hitGlass', '');
      } else if (e < 1500) {
        var w2 = (e - 760) / 740; P.armL.rotation.x = lerp(-1.57, 0, w2); P.armR.rotation.x = lerp(-1.57, 0, w2); P.head.rotation.z = Math.sin(w2 * TAU) * 0.2;
      } else { s.pose = null; P.head.rotation.z = 0; P.head.rotation.x = 0; s.state = 'pause'; s.until = t + 1500; }
      return;
    }
    var sh = Res.shades, dur = 2900;
    if (e < 300) { b.rotation.y = approach(b.rotation.y, 0, dt * 14); b.position.y = E.bump(e / 300) * 6; }
    if (!ps.on && e > 120) {
      ps.on = true;
      var anchor = P.face || P.head; anchor.add(sh); sh.visible = true; sh.rotation.set(0, 0, 0);
      if (P.face) { sh.position.set(0, 0, 0.15); sh.scale.setScalar(0.39); } else { sh.position.set(0, 4.4, 4.25); sh.scale.setScalar(0.48); }
      ps.dropAt = t;
      Audio.sub808(0, 120, 45, 0.5); Audio.shing(0.02); Audio.chord(0.04, [261.6, 329.6, 392, 493.9], 1.2, 0.05);
      cue('glasses', '');
      var sp = screenOf(anchor); burstStars(sp.x, sp.y, 12, ['#ffd84d', '#2ef2ff', '#ffffff'], 260);
    }
    if (ps.on) {
      var d = (t - ps.dropAt) / 260; if (d < 1) sh.position.y = (P.face ? 0 : 4.4) + (1 - E.inCubic(d)) * 10; else sh.position.y = P.face ? 0 : 4.4;
      var gl = sh.userData.glint, gq = clamp((e - 500) / 380, 0, 1); gl.material.opacity = E.bump(gq) * 0.95; gl.position.x = lerp(-8, 8, gq);
    }
    var k = E.spring(clamp((e - 150) / 400, 0, 1)) * (e > dur - 350 ? Math.max(0, 1 - (e - (dur - 350)) / 350) : 1);
    if (s === Res.sk) {
      P.armL.rotation.x = -2.7 * k; P.armL.rotation.z = -0.35 * k;
      P.armR.rotation.z = 0.6 * k; P.armR.rotation.x = -0.25 * k;
      P.legR.rotation.z = 0.12 * k; P.legL.rotation.z = -0.08 * k;
      P.head.rotation.z = 0.16 * k; P.head.rotation.x = -0.08 * k; b.rotation.z = -0.05 * k;
    } else {
      P.head.rotation.x = -0.3 * k; P.head.rotation.z = 0.18 * k;
      if (P.tail) P.tail.rotation.z = Math.sin(t / 55) * 0.7;
    }
    if (e > dur) {
      if (sh.parent) sh.parent.remove(sh); scene.add(sh); sh.visible = false;
      var sp2 = screenOf(P.head); burstPixels(sp2.x, sp2.y, 8, ['#0a0a0a', '#ffffff'], 140, 40);
      [P.armL, P.armR, P.legR, P.legL, P.head].forEach(function (o) { if (o) o.rotation.set(0, 0, 0); });
      b.rotation.z = 0; b.position.y = 0; if (s === Res.wolf) b.rotation.set(0.12, 0.55, 0);
      s.pose = null; if (s === Res.sk) { s.state = 'pause'; s.until = t + 1200; }
    }
  }
  function onTouch(o) {
    var t = now(), x = +o.x, y = +o.y;
    if (o.t === 'down') {
      Focus.x = x; Focus.y = y; Focus.t = t; activity(t);
      Int.target = hitMob(x, y); Int.downX = x; Int.downY = y; Int.dragging = false; Int.samples = [{ x: x, y: y, t: t }];
      kick();
      return !!Int.target;
    }
    var s = Int.target; if (!s) return false;
    if (o.t === 'move') {
      Int.samples.push({ x: x, y: y, t: t }); if (Int.samples.length > 6) Int.samples.shift();
      if (!Int.dragging && (s === Res.sk || s === Res.wolf) && !s.skit && Math.hypot(x - Int.downX, y - Int.downY) > 12) {
        Int.dragging = true; Int.held = s; s.ph = null; s.pose = null; s.offY = s.y - y;
        if (s === Res.sk) { s.shoot = null; s.perch = null; s.jump = null; s.gag = null; s.m.parts.head.position.y = 24; Res.arrow.visible = false; }
        if (Res.shades.parent && Res.shades.parent !== scene) { Res.shades.parent.remove(Res.shades); scene.add(Res.shades); Res.shades.visible = false; }
        Audio.squeak(0); cue('grab', kindOf(s)); feel(s.m, 'shocked', 2500);
      }
      if (Int.dragging) { s.x = clamp(x, 16, W - 16); s.y = clamp(y + s.offY, (Res.header || 80) + 40, H - 4); Focus.x = x; Focus.y = y; Focus.t = t; }
      kick();
      return true;
    }
    Int.target = null;
    if (Int.dragging) {
      Int.dragging = false; Int.held = null;
      var a = Int.samples[0], z = Int.samples[Int.samples.length - 1], sec = Math.max(16, z.t - a.t) / 1000;
      var vx = clamp((z.x - a.x) / sec, -2600, 2600), vy = clamp((z.y - a.y) / sec, -2600, 2600);
      s.ph = { vx: vx, vy: vy, spin: vx / 260 };
      Audio.whoosh(0, 0.25); cue('flick', kindOf(s));
      kick();
      return true;
    }
    if (o.t === 'cancel') return true;
    if (Int.lastTapMob === s && t - Int.lastTapAt < 330) { Int.lastTapAt = 0; startPose(s, t); }
    else { Int.lastTapMob = s; Int.lastTapAt = t; poke(s, t, x, y); }
    kick();
    return true;
  }

  /**
   * A message landed. The Skeleton never auto-shoots ordinary messages any more (user request): shots
   * are context-only (typo / weak roast, Alive or Madness). Incoming ones send a sculk pulse to the wolf;
   * an @mention summons the Warden; classifier hints (why) drive the signature skits.
   */
  function residentPing(o) {
    if (!Res.on || !Res.built) return;
    var t = now();
    activity(t);
    if (t < busyUntil) return;
    var r = o.rect && o.rect.r > o.rect.l && o.rect.b > o.rect.t ? o.rect : null;
    var fy = resFloor();
    if (r) { Focus.x = (r.l + r.r) / 2; Focus.y = (r.t + r.b) / 2; Focus.t = t - 1200; }
    if (contextReact(o, t, r)) { kick(); return; }
    if (o.k === 'mine') {
      var sk = Res.sk;
      if (!sk.shoot && !sk.skit && !sk.jump && Math.random() < 0.35) { feel(sk.m, pick(['smug', 'laugh', 'shocked']), 900); if (!sk.perch) sk.hop = t; }
    } else {
      var w = Res.wolf;
      w.perkAt = t;
      var src = r ? { x: Math.min(r.r, (r.l + r.r) / 2), y: (r.t + r.b) / 2 } : { x: W * 0.3, y: fy - 120 };
      w.lookAt = clamp((src.x - w.x) / (W * 0.5), -1, 1);
      // sculk vibration: a cyan pulse rides from the bubble down to the wolf
      var wx = w.x, wy = fy - 22, n = 7;
      for (var i = 0; i < n; i++) {
        addPart({ k: 'trail', x: src.x, y: src.y, vx: (wx - src.x) * 2.2, vy: (wy - src.y) * 2.2, g: 0, life: 440 - i * 18, s: 5 - i * 0.4, c: i % 2 ? '#7ffbff' : '#2ef2ff', drag: 1 });
      }
      addFx({ k: 'ring', x: src.x, y: src.y, maxR: 34, w: 2, c: '#2ef2ff', life: 520 });
      addFx({ k: 'ring', x: wx, y: wy, maxR: 44, w: 3, c: '#2ef2ff', life: 620, delay: 430 });
      if (o.k === 'mention') startCameo('warden', t, 'mention');
      else if (!Skit && !Res.cam && cooled('sniff', t) && Math.random() < chaosPick(0.06, 0.18, 0.35)) startSkit('sniff', { rect: r });
    }
    kick();
  }

  // ================================================================== LIVING MOBS
  // One shared per-frame "life" layer for every mob (residents, cameos, skit actors and the reaction
  // cast): breathing (0.4 Hz), weight shift, arm sway, blinking every 2–5 s, ear/tendril twitches,
  // head + pupil look-at (touch → typing → skit focus → idle wander), a squash-stretch spring
  // (1.22, 0.78, 1.22 → 1 with overshoot) and blended facial expressions. Every offset it applies is
  // additive and removed again at the start of the next frame, so it never fights the choreography.
  var Chaos = { lv: 1 };
  var Focus = { x: 0, y: 0, t: -1e9 };
  var Typing = { len: 0, at: -1e9, start: 0, back: 0, backAt: 0, x: 0 };
  var Plat = { list: [] };
  var Quiet = { at: 0, slept: false };
  var Lives = [];
  var CAM = { cam: true };
  var MATC = {};
  function bMat(hex) { var k = 'b' + hex; if (!MATC[k]) { MATC[k] = new THREE.MeshBasicMaterial({ color: hex }); MATC[k].userData.cached = true; } return MATC[k]; }
  function lMat(hex) { var k = 'l' + hex; if (!MATC[k]) { MATC[k] = new THREE.MeshLambertMaterial({ color: hex }); MATC[k].userData.cached = true; } return MATC[k]; }
  function haptic(k) { cue('haptic', k || 'tap'); }
  function activity(t) { Quiet.at = t || now(); Quiet.slept = false; if (Skit && Skit.name === 'sleep' && !Skit.d.wake) Skit.d.wake = Quiet.at; }
  function typingHot(t) { return t - Typing.at < 1600 && Typing.len > 0; }
  function chaosPick(a, b, c) { return Chaos.lv === 0 ? a : (Chaos.lv === 1 ? b : c); }

  var EXPR = {
    neutral: { bz: 0, by: 0, lid: 0, eye: 1, jaw: 0, hx: 0, hz: 0, ear: 0, one: 0, shades: 0, laugh: 0 },
    angry: { bz: 0.5, by: -0.45, lid: 0.35, eye: 0.9, jaw: 0.06, hx: 0.1, hz: 0, ear: -0.4, one: 0, shades: 0, laugh: 0 },
    shocked: { bz: -0.15, by: 1.0, lid: 0, eye: 1.4, jaw: 1, hx: -0.14, hz: 0, ear: 0.7, one: 0, shades: 0, laugh: 0 },
    smug: { bz: 0, by: 0, lid: 0.5, eye: 1, jaw: 0, hx: -0.08, hz: 0.12, ear: 0, one: 1, shades: 1, laugh: 0 },
    sad: { bz: -0.4, by: 0.2, lid: 0.42, eye: 0.95, jaw: 0, hx: 0.34, hz: 0.14, ear: -0.5, one: 0, shades: 0, laugh: 0 },
    laugh: { bz: -0.1, by: 0.4, lid: 0.65, eye: 1, jaw: 0.45, hx: -0.28, hz: 0, ear: 0.25, one: 0, shades: 0, laugh: 1 },
    sus: { bz: 0.25, by: -0.2, lid: 0.55, eye: 1, jaw: 0, hx: 0.04, hz: -0.08, ear: 0.2, one: 0.6, shades: 0, laugh: 0 },
    sleep: { bz: -0.1, by: 0, lid: 1, eye: 1, jaw: 0.12, hx: 0.12, hz: 0.1, ear: -0.3, one: 0, shades: 0, laugh: 0 },
    yawn: { bz: -0.2, by: 0.5, lid: 0.8, eye: 1, jaw: 1, hx: -0.32, hz: 0, ear: 0.4, one: 0, shades: 0, laugh: 0 }
  };
  // Face layout in texture pixels of the head's front face: eyes [x, y, w, h], jaw plate, colours.
  var FACES = {
    skeleton: { w: 8, h: 8, d: 8, oy: 4, eyes: [[1, 3, 2, 2], [5, 3, 2, 2]], skin: 0xd9d9d9, brow: 0x7a7a7a, pupil: 0xffffff, pw: 0.7, jaw: { px: 1, py: 6, pw: 6, ph: 2, teeth: true, col: 0xcfcfcf, inner: 0x0c0c0c, drop: 1.8 } },
    villager: { w: 8, h: 10, d: 8, oy: 5, eyes: [[1, 4, 2, 1], [5, 4, 2, 1]], skin: 0xb98d71, brow: null, pupil: 0x2f7a3a, pw: 0.9, unibrow: true, jaw: { px: 2, py: 8, pw: 4, ph: 1.4, col: 0x8d6248, inner: 0x2a120a, drop: 1.4 } },
    golem: { w: 8, h: 10, d: 8, oy: 5, eyes: [[1, 4, 2, 1], [5, 4, 2, 1]], skin: 0xcfc7ba, brow: 0x7a7266, pupil: 0xff3a2a, pw: 0.8, jaw: { px: 1.5, py: 7.6, pw: 5, ph: 1.8, col: 0xc4bbac, inner: 0x2a2620, drop: 1.6 } },
    creeper: { w: 8, h: 8, d: 8, oy: 4, eyes: [[1, 2, 2, 2], [5, 2, 2, 2]], skin: 0x4ca33b, brow: 0x25561c, pupil: 0x9bff8a, pw: 0.6, cyan: true, jaw: { px: 2, py: 5.2, pw: 4, ph: 2.6, col: 0x0b0b0b, inner: 0x1f6b16, drop: 1.4 } },
    allay: { w: 5, h: 5, d: 5, oy: 2.5, eyes: [[1, 2, 1, 1], [3, 2, 1, 1]], skin: 0x63d3ff, brow: null, pupil: 0xffffff, pw: 0.5 },
    enderman: { w: 8, h: 6, d: 8, oy: 5, eyes: [[0, 4, 3, 1], [5, 4, 3, 1]], skin: 0x111114, brow: null, pupil: null, hinge: 0.95 },
    warden: { w: 16, h: 16, d: 10, oy: 8, eyes: [], eyeY: 7, tendrils: true, jaw: { px: 2, py: 12, pw: 12, ph: 4, col: 0x0b3a41, inner: 0x2ef2e2, drop: 2.6 } },
    dragon: { w: 16, h: 14, d: 16, oy: 0, eyes: [], hinge: 0.5, noShades: true },
    wolf: null
  };

  function faceRig(m, o) {
    var P = m.parts, Hd = P.head, F = { eyes: [], ears: [], faceW: o.w, faceZ: o.d / 2 + 0.05, eyeY: 0, cyan: !!o.cyan, noShades: !!o.noShades };
    m.face = F;
    if (!Hd) return;
    var z = F.faceZ;
    function fx(v) { return v - o.w / 2; }
    function fy(v) { return o.oy + o.h / 2 - v; }
    F.eyeY = o.eyeY != null ? fy(o.eyeY) : fy(o.h * 0.4);
    var ys = 0;
    (o.eyes || []).forEach(function (e) {
      var cx = fx(e[0] + e[2] / 2), cy = fy(e[1] + e[3] / 2), ey = { cx: cx, cy: cy, w: e[2], h: e[3], side: cx < 0 ? -1 : 1 };
      ys += cy;
      if (o.pupil != null) {
        var pw = o.pw || 0.7;
        ey.pupil = new THREE.Mesh(new THREE.BoxGeometry(pw, Math.min(pw, e[3] * 0.9), 0.1), bMat(o.pupil));
        ey.pupil.position.set(cx, cy, z + 0.02); Hd.add(ey.pupil);
      }
      var lg = new THREE.BoxGeometry(e[2] + 0.24, e[3] + 0.24, 0.12); lg.translate(0, -(e[3] + 0.24) / 2, 0);
      ey.lid = new THREE.Mesh(lg, lMat(o.skin)); ey.lid.position.set(cx, cy + (e[3] + 0.24) / 2, z + 0.06); ey.lid.scale.y = 0.001; ey.lid.visible = false; Hd.add(ey.lid);
      if (o.brow != null) {
        ey.brow = new THREE.Mesh(new THREE.BoxGeometry(e[2] + 0.8, 0.6, 0.25), lMat(o.brow));
        ey.by = cy + e[3] / 2 + 0.75; ey.brow.position.set(cx, ey.by, z + 0.1); Hd.add(ey.brow);
      }
      F.eyes.push(ey);
    });
    if (F.eyes.length) F.eyeY = ys / F.eyes.length;
    if (o.jaw) {
      var j = o.jaw, jx = fx(j.px + j.pw / 2), jy = fy(j.py + j.ph / 2);
      var inner = new THREE.Mesh(new THREE.BoxGeometry(j.pw * 0.92, j.ph * 0.92, 0.08), bMat(j.inner)); inner.position.set(jx, jy, z + 0.01); Hd.add(inner);
      var plate;
      if (j.teeth) plate = box(6, 2, 1, { front: function (g, w, h, r) { noiseFill(g, w, h, BONE, r); for (var x = 0; x < w; x++) px(g, x, 0, x % 2 ? '#3a3a3a' : '#d0d0d0'); px(g, 0, h - 1, '#9a9a9a', w, 1); }, all: solid(BONE) }, { key: 'skjaw' });
      else plate = new THREE.Mesh(new THREE.BoxGeometry(j.pw, j.ph, 0.5), lMat(j.col));
      plate.position.set(jx, jy, z + 0.25); Hd.add(plate);
      F.jaw = plate; F.jawMode = 'drop'; F.jawY = jy; F.jawDrop = j.drop || 1.5;
    } else if (o.hinge && P.jaw) { F.jaw = P.jaw; F.jawMode = 'hinge'; F.jawAmp = o.hinge; }
    if (o.unibrow && P.brow) F.unibrow = P.brow;
    if (o.tendrils && P.tL) F.ears.push({ o: P.tL, ax: 'y', side: 1, amp: 0.5 }, { o: P.tR, ax: 'y', side: -1, amp: 0.5 });
  }

  function rigLife(kind, m) {
    if (!m || m.life || !m.parts || !m.body) return m;
    var t = now();
    var L = m.life = {
      kind: kind, seed: Math.random() * 10, sq: 0, sv: 0, blinkAt: t + rand(800, 3000), blinkS: -1e9, twAt: t + rand(2000, 6000), twS: -1e9,
      expr: 'neutral', exprUntil: 0, e: Object.assign({}, EXPR.neutral), hy: 0, hx: 0, pdx: 0, pdy: 0, ap: null, hot: false,
      look: kind !== 'dragon', breathe: kind !== 'dragon' && kind !== 'allay', focus: null, focusUntil: 0, talkUntil: 0,
      w: { x: W / 2, y: H / 2 }, wAt: 0, tf: { x: 0, y: 0 }, shK: 0
    };
    var spec = FACES[kind];
    if (spec) faceRig(m, spec); else m.face = { eyes: [], ears: [], faceW: 8, faceZ: 4, eyeY: 4, noShades: true };
    var r0 = m.reset;
    m.reset = function () { L.ap = null; L.sq = 0; L.sv = 0; L.expr = 'neutral'; L.focus = null; m.body.scale.set(1, 1, 1); if (r0) r0.apply(m, arguments); };
    Lives.push(m);
    return m;
  }
  function pop(m, amt) { if (m && m.life) { m.life.sq = amt == null ? 1 : amt; m.life.sv = 0; } }
  function feel(m, ex, ms) { if (m && m.life && EXPR[ex]) { m.life.expr = ex; m.life.exprUntil = now() + (ms || 1600); } }
  function talk(m, ms) { if (m && m.life) m.life.talkUntil = now() + (ms || 800); }
  function lookAt(m, x, y, ms) { if (m && m.life) { m.life.focus = x === CAM ? CAM : { x: x, y: y }; m.life.focusUntil = now() + (ms || 1500); } }

  function lifeTarget(L, t) {
    if (L.focus && t < L.focusUntil) { L.hot = true; return L.focus; }
    if (t - Focus.t < 3200) { L.hot = true; return Focus; }
    if (typingHot(t)) { L.hot = true; L.tf.x = Typing.x || W * 0.45; L.tf.y = (Res.input || H - 60) + 26; return L.tf; }
    L.hot = false;
    if (t > L.wAt) {
      L.wAt = t + rand(2200, 5500);
      if (Math.random() < 0.35) L.w = CAM; else L.w = { x: rand(W * 0.1, W * 0.9), y: rand(H * 0.2, H * 0.85) };
    }
    return L.w;
  }

  function lifeUndo() {
    for (var i = 0; i < Lives.length; i++) {
      var m = Lives[i], a = m.life.ap; if (!a) continue; m.life.ap = null;
      var P = m.parts, F = m.face;
      if (P.head) { P.head.rotation.x -= a.hx; P.head.rotation.y -= a.hy; P.head.rotation.z -= a.hz; }
      m.body.rotation.z -= a.bz;
      if (a.arm && P.armL && P.armR) { P.armL.rotation.z -= a.arm; P.armR.rotation.z += a.arm; }
      if (a.jr && F.jaw) F.jaw.rotation.x -= a.jr;
      for (var k = 0; k < a.ear.length; k++) F.ears[k].o.rotation[F.ears[k].ax] -= a.ear[k];
      if (a.ub && F.unibrow) F.unibrow.position.y -= a.ub;
    }
  }
  function lifeApply(t, dt) {
    for (var i = 0; i < Lives.length; i++) {
      var m = Lives[i];
      if (!m.root.visible || !m.root.parent) continue;
      try { lifeStep(m, t, dt); } catch (e) { log('life ' + m.life.kind + ': ' + e); }
    }
  }
  function ensureShades(m) {
    var F = m.face; if (F.shades || !m.parts.head || F.noShades) return F.shades;
    var sh = buildShades(); scene.remove(sh); sh.visible = true;
    var s = F.faceW * 0.06, piv = new THREE.Group();
    sh.scale.setScalar(s); sh.position.y = -2 * s; piv.add(sh);
    piv.position.set(0, F.eyeY + 2 * s, F.faceZ + 0.35); piv.visible = false; m.parts.head.add(piv);
    if (F.cyan) sh.userData.glint.material.color.set(0x2ef2ff);
    F.shades = piv; F.shGlint = sh.userData.glint;
    return piv;
  }
  function lifeStep(m, t, dt) {
    var L = m.life, P = m.parts, F = m.face, b = m.body;
    var a = { hx: 0, hy: 0, hz: 0, bz: 0, arm: 0, jr: 0, ear: [], ub: 0 };
    if (L.expr !== 'neutral' && t > L.exprUntil) L.expr = 'neutral';
    var X = EXPR[L.expr] || EXPR.neutral, e = L.e, k = Math.min(1, dt * 9);
    for (var key in e) e[key] += (X[key] - e[key]) * k;
    // squash-stretch spring: underdamped, so it overshoots into a stretch before settling
    L.sv += (-170 * L.sq - 10 * L.sv) * dt; L.sq += L.sv * dt;
    if (Math.abs(L.sq) < 0.0005 && Math.abs(L.sv) < 0.01) { L.sq = 0; L.sv = 0; }
    var br = L.breathe ? Math.sin(t / 1000 * TAU * 0.4 + L.seed) : 0, s = clamp(L.sq, -0.6, 1.2);
    b.scale.set(1 + 0.22 * s + br * 0.008, Math.max(0.3, 1 - 0.22 * s + br * 0.022), 1 + 0.22 * s + br * 0.008);
    if (L.breathe) {
      a.bz = Math.sin(t / 1000 * TAU * 0.12 + L.seed) * 0.022; b.rotation.z += a.bz;
      if (P.armL && P.armR) { a.arm = Math.sin(t / 1000 * TAU * 0.4 + L.seed + 1) * 0.045; P.armL.rotation.z += a.arm; P.armR.rotation.z -= a.arm; }
    }
    if (P.head) {
      if (L.look) {
        var f = lifeTarget(L, t), wy = 0, wx = 0;
        if (f === CAM) { L.pdx = approach(L.pdx, 0, dt * 6); L.pdy = approach(L.pdy, 0, dt * 6); }
        else {
          var sx = m.root.position.x + W / 2, sy = H / 2 - m.root.position.y - P.head.position.y * m.root.scale.y;
          var dx = f.x - sx, dy = f.y - sy;
          wy = Math.atan2(dx, 420); wx = clamp(Math.atan2(dy, 520), -0.45, 0.55);
          L.pdx = approach(L.pdx, clamp(dx / 300, -1, 1), dt * 8); L.pdy = approach(L.pdy, clamp(dy / 300, -1, 1), dt * 8);
        }
        var wgt = L.hot ? 0.9 : 0.5;
        var oy = clamp(wy - b.rotation.y - P.head.rotation.y, -0.85, 0.85) * wgt, ox = clamp(wx - P.head.rotation.x, -0.5, 0.5) * wgt * 0.7;
        L.hy = approach(L.hy, oy, dt * 5); L.hx = approach(L.hx, ox, dt * 5);
        a.hy += L.hy; a.hx += L.hx;
      }
      a.hx += e.hx + e.laugh * Math.sin(t / 70) * 0.12; a.hz += e.hz;
      P.head.rotation.x += a.hx; P.head.rotation.y += a.hy; P.head.rotation.z += a.hz;
    }
    // blink every 2–5 s (15 % double blinks)
    if (t > L.blinkAt) { L.blinkS = t; L.blinkAt = t + (Math.random() < 0.15 ? 260 : rand(2000, 5000)); }
    var bl = t - L.blinkS < 150 ? E.bump((t - L.blinkS) / 150) : 0, lid = Math.max(bl, e.lid);
    for (var i = 0; i < F.eyes.length; i++) {
      var ey = F.eyes[i];
      ey.lid.visible = lid > 0.02; ey.lid.scale.y = Math.max(0.001, lid);
      if (ey.pupil) {
        ey.pupil.position.x = ey.cx + L.pdx * ey.w * 0.26; ey.pupil.position.y = ey.cy - L.pdy * ey.h * 0.22;
        ey.pupil.scale.setScalar(e.eye); ey.pupil.visible = lid < 0.75;
      }
      if (ey.brow) {
        var one = ey.side > 0 ? e.one : 0;
        ey.brow.position.y = ey.by + e.by * 0.9 + one * 0.9; ey.brow.rotation.z = ey.side * e.bz - one * 0.25;
      }
    }
    if (F.unibrow) { a.ub = e.by * 0.6 - Math.max(0, e.bz) * 0.5; F.unibrow.position.y += a.ub; }
    var talkJ = t < L.talkUntil ? Math.abs(Math.sin(t / 55)) * 0.55 : 0;
    var open = clamp(e.jaw + e.laugh * Math.abs(Math.sin(t / 45)) * 0.5 + talkJ, 0, 1.2);
    if (F.jaw) {
      if (F.jawMode === 'drop') F.jaw.position.y = F.jawY - open * F.jawDrop;
      else { a.jr = open * F.jawAmp; F.jaw.rotation.x += a.jr; }
    }
    if (F.ears.length) {
      if (t > L.twAt) { L.twS = t; L.twAt = t + rand(2500, 7000); }
      var tq = (t - L.twS) / 260, tw = tq < 1 ? Math.sin(tq * PI * 3) * (1 - tq) : 0;
      for (var q = 0; q < F.ears.length; q++) {
        var ear = F.ears[q], v = ear.side * (e.ear * ear.amp + tw * ear.amp * 0.6 + Math.sin(t / 1000 * TAU * 0.4 + q) * 0.04);
        ear.o.rotation[ear.ax] += v; a.ear.push(v);
      }
    }
    if (e.shades > 0.02 || F.shades) {
      var sh = ensureShades(m);
      if (sh) {
        L.shK = approach(L.shK, X.shades, dt * 7);
        sh.visible = L.shK > 0.02; sh.rotation.x = -(1 - E.outBack(clamp(L.shK, 0, 1))) * 1.5;
        if (F.shGlint) { var gq = (t / 1400) % 1; F.shGlint.material.opacity = L.shK > 0.9 ? E.bump(clamp(gq * 3, 0, 1)) * 0.9 : 0; F.shGlint.position.x = lerp(-8, 8, clamp(gq * 3, 0, 1)); }
      }
    }
    L.ap = a;
  }

  // ------------------------------------------------------------------ bubble platforms + skeleton parkour
  function platById(id) { for (var i = 0; i < Plat.list.length; i++) if (Plat.list[i].id === id) return Plat.list[i]; return null; }
  function platOk(p, fy) { return !!p && p.t > (Res.header || 80) + 46 && p.t < fy - 36 && p.r - p.l > 56 && p.l > -20 && p.r < W + 20; }
  function pickPlat(x, fy, exclude, maxRise) {
    var best = null, bd = 1e9;
    for (var i = 0; i < Plat.list.length; i++) {
      var p = Plat.list[i]; if (!platOk(p, fy) || p.id === exclude) continue;
      if (fy - p.t > (maxRise || 330)) continue;
      var cx = clamp(x, p.l + 24, p.r - 24), d = Math.abs(cx - x) + Math.abs(fy - p.t) * 0.3 + rand(0, 90);
      if (d < bd) { bd = d; best = p; }
    }
    return best;
  }
  function platUnder(x, y0, y1) {
    for (var i = 0; i < Plat.list.length; i++) {
      var p = Plat.list[i];
      if (x > p.l + 6 && x < p.r - 6 && p.t >= y0 - 2 && p.t <= y1 + 2 && platOk(p, resFloor())) return p;
    }
    return null;
  }
  function startJump(s, t, x1, y1, platId, flip) {
    s.jump = { s: t, x0: s.x, y0: s.y, x1: x1, y1: y1, plat: platId || null, flip: !!flip, h: 26 + Math.abs(s.y - y1) * 0.25 + Math.max(0, s.y - y1) * 0.55 };
    s.perch = null; pop(s.m, 0.7);
  }
  function stepJump(s, t, dt) {
    var j = s.jump, e = t - j.s, m = s.m, P = m.parts, b = m.body;
    var dir = j.x1 >= j.x0 ? 1 : -1;
    b.rotation.y = approach(b.rotation.y, dir * 1.2, dt * 12);
    if (e < 140) return;
    var q = clamp((e - 140) / 540, 0, 1), bq = E.bump(q);
    s.x = lerp(j.x0, j.x1, q); s.y = lerp(j.y0, j.y1, q) - Math.sin(q * PI) * j.h;
    if (P.armL) { P.armL.rotation.x = -2.4 * bq; P.armR.rotation.x = -2.4 * bq; }
    if (P.legR) { P.legR.rotation.x = 0.5 * bq; P.legL.rotation.x = -0.5 * bq; }
    if (j.flip) b.rotation.x = 0.16 - E.inOut(q) * TAU;
    if (!j.wh) { j.wh = true; Audio.whoosh(0, 0.3); }
    if (q >= 1) {
      s.jump = null; b.rotation.x = 0.16; pop(m, 0.9); Audio.thud(0);
      burstPixels(s.x, s.y, 7, ['#cfcfcf', '#9a9a9a', '#ffffff'], 90, 40);
      if (P.armL) { P.armL.rotation.x = 0; P.armR.rotation.x = 0; }
      if (P.legR) { P.legR.rotation.x = 0; P.legL.rotation.x = 0; }
      if (j.plat) { var p = platById(j.plat); if (p) s.perch = { id: j.plat, until: t + rand(3500, 7500), dx: s.x - p.l, tx: s.x - p.l }; }
      s.state = 'pause'; s.until = t + rand(600, 1400);
    }
  }
  /** Skeleton standing / sitting on a bubble. Returns true while perched. */
  function stepPerch(s, t, dt, fy) {
    var pr = s.perch; if (!pr) return false;
    var p = platById(pr.id), m = s.m, P = m.parts, b = m.body;
    if (!platOk(p, fy)) { s.perch = null; s.ph = { vx: rand(-60, 60), vy: -80, spin: rand(-3, 3) }; feel(m, 'shocked', 900); Audio.squeak(0); return true; }
    var wdt = p.r - p.l;
    if (Math.abs(pr.tx - pr.dx) > 1) {
      var st = 30 * dt; pr.dx += clamp(pr.tx - pr.dx, -st, st); s.phase += dt * 8;
      var c = Math.sin(s.phase); P.legR.rotation.x = c * 0.6; P.legL.rotation.x = -c * 0.6; b.rotation.y = approach(b.rotation.y, (pr.tx > pr.dx ? 1 : -1) * 1.3, dt * 9);
      b.position.y = approach(b.position.y, 0, dt * 10);
    } else {
      var edge = pr.dx < 26 || pr.dx > wdt - 26;
      if (edge) {
        // sit on the edge, legs dangling, peering over
        b.position.y = approach(b.position.y, -10.5, dt * 8);
        P.legR.rotation.x = -1.45 + Math.sin(t / 260) * 0.28; P.legL.rotation.x = -1.45 - Math.sin(t / 260) * 0.28;
        b.rotation.y = approach(b.rotation.y, (pr.dx < 26 ? -0.5 : 0.5), dt * 4);
        if (!pr.peek) { pr.peek = true; lookAt(m, s.x + (pr.dx < 26 ? -60 : 60), p.b + 80, 1800); }
      } else {
        b.position.y = approach(b.position.y, 0, dt * 10);
        P.legR.rotation.x = approach(P.legR.rotation.x, 0, dt * 10); P.legL.rotation.x = approach(P.legL.rotation.x, 0, dt * 10);
        b.rotation.y = approach(b.rotation.y, 0.2, dt * 4);
      }
      if (t > s.until && !edge && Math.random() < 0.5) { pr.tx = Math.random() < 0.5 ? 12 : wdt - 12; s.until = t + rand(2000, 3500); }
    }
    s.x = p.l + pr.dx; s.y = p.t;
    if (t > pr.until) {
      b.position.y = 0;
      var nxt = Chaos.lv > 0 && Math.random() < 0.4 ? pickPlat(s.x, fy, p.id, 200) : null;
      if (nxt) startJump(s, t, clamp(s.x, nxt.l + 24, nxt.r - 24), nxt.t, nxt.id, Chaos.lv === 2 && Math.random() < 0.4);
      else startJump(s, t, clamp(s.x + rand(-60, 60), 110, W - 60), fy, null, Chaos.lv === 2 && Math.random() < 0.3);
    }
    return true;
  }
  /** Laughing so hard the skull pops off, spins, and gets caught. */
  function stepGag(s, t) {
    var g = s.gag; if (!g) return;
    var e = t - g.s, P = s.m.parts, h = P.head;
    feel(s.m, 'laugh', 300);
    if (e > 1800) { h.position.y = 24; h.rotation.x = 0; s.gag = null; return; }
    if (e > 380 && e < 1380) {
      var q = (e - 380) / 1000; h.position.y = 24 + Math.sin(q * PI) * 28; h.rotation.x = q * TAU * 2;
      if (!g.up) { g.up = true; Audio.boing(0); var hp = screenOf(h); burstPixels(hp.x, hp.y, 6, ['#ffffff', '#d9d9d9'], 100, 60); }
      P.armL.rotation.x = -2.6 * E.bump(clamp((q - 0.5) * 2, 0, 1)); P.armR.rotation.x = P.armL.rotation.x;
    } else if (e >= 1380) {
      h.position.y = 24; h.rotation.x = 0;
      if (!g.down) { g.down = true; Audio.thud(0); pop(s.m, 0.6); Audio.giggle(0.05); }
      P.armL.rotation.x = approach(P.armL.rotation.x, 0, 0.2); P.armR.rotation.x = P.armL.rotation.x;
    } else { s.m.body.rotation.z = Math.sin(e / 40) * 0.05; if (!g.gg) { g.gg = true; Audio.giggle(0); } }
  }
  function dizzy(s, t) {
    if (!s.dizzy) return;
    if (t > s.dizzy) { s.dizzy = 0; if (s.m.parts.head) s.m.parts.head.rotation.z = 0; return; }
    if (t - (s.dzAt || 0) > 140) {
      s.dzAt = t; var hp = screenOf(s.m.parts.head || s.m.root), a = t / 160;
      addPart({ k: 'star', x: hp.x + Math.cos(a) * 16, y: hp.y - 14 + Math.sin(a) * 5, vx: -Math.sin(a) * 50, vy: Math.cos(a) * 12, g: 0, life: 420, s: 5, c: pick(['#ffd84d', '#ffffff']), rot: 0, vr: 4, drag: 1 });
    }
    s.m.parts.head && (s.m.parts.head.rotation.z = Math.sin(t / 90) * 0.18);
  }

  // ------------------------------------------------------------------ skits: autonomous mob-to-mob scenes
  var Skit = null, SkitNext = 0, Cool = {};
  function castM(kind) {
    if (!Res.cams[kind]) {
      var fn = { golem: buildGolem, creeper: buildCreeper, enderman: buildEnderman, dragon: buildDragon, warden: buildWarden, allay: buildAllay, villager: buildVillager }[kind];
      Res.cams[kind] = rigLife(kind, fn());
    }
    return Res.cams[kind];
  }
  function actor(c, kind, x, y, z) {
    if (kind === 'skeleton') {
      var sk = Res.sk; sk.skit = c.name; sk.shoot = null; sk.jump = null; sk.perch = null; sk.pose = null; sk.gag = null; Res.arrow.visible = false;
      sk.m.body.position.y = 0; sk.m.body.rotation.x = 0.16; c.a.skeleton = sk; return sk;
    }
    var m = castM(kind);
    m.reset(); m.root.visible = true;
    var a = { kind: kind, m: m, x: x, y: y, z: z || 0, k: RS[kind] || 0.6, sc: 0.001, show: 1, lift: 0, hop: 0, box: null, gp: 0 };
    c.a[kind] = a; c.list.push(a); pop(m, 0.8);
    return a;
  }
  function prop(c, obj, scale) { scene.add(obj); obj.scale.setScalar(scale || 1); obj.visible = true; c.temps.push(obj); return obj; }
  function gait(m, ph, amt) {
    var P = m.parts;
    if (m.walk) { m.walk(ph, amt); return; }
    var c = Math.sin(ph) * amt;
    if (P.legR) { P.legR.rotation.x = c; P.legL.rotation.x = -c; }
    if (P.armR && P.armL) { P.armR.rotation.x = -c * 0.7; P.armL.rotation.x = c * 0.7; }
    m.body.position.y = Math.abs(Math.cos(ph)) * 0.6 * Math.min(1, amt * 2);
  }
  function stride(a, tx, dt, speed) {
    var d = tx - a.x, st = (speed || 60) * dt, m = a.m;
    if (Math.abs(d) <= st) { a.x = tx; gait(m, 0, 0); return true; }
    a.x += d > 0 ? st : -st; a.gp = (a.gp || 0) + dt * Math.max(6, (speed || 60) / 7); gait(m, a.gp, 0.6);
    m.body.rotation.y = approach(m.body.rotation.y, (d > 0 ? 1 : -1) * 1.3, dt * 10);
    return false;
  }
  function turnTo(a, yaw, dt) { a.m.body.rotation.y = approach(a.m.body.rotation.y, yaw, dt * 7); }
  function headPt(a) { a.m.root.updateMatrixWorld(true); return screenOf(a.m.parts.head || a.m.root); }
  function glyph(ch, x, y, c, s, vy) { addPart({ k: 'glyph', ch: ch, x: x, y: y, vx: rand(-8, 8), vy: vy == null ? -38 : vy, g: 0, life: 1100, s: s || 16, c: c || '#ffffff', drag: 1 }); }
  function shout(text, x, y, c) { addPart({ k: 'aura', x: x, y: y, vx: 0, vy: 0, g: 0, life: 1600, ch: text, c: c || '#ffe36b', drag: 1 }); }
  function teleportFx(x, y) {
    for (var i = 0; i < 26; i++) addPart({ k: 'px', x: x + rand(-22, 22), y: y - rand(0, 110), vx: rand(-90, 90), vy: rand(-120, 40), g: 60, life: rand(500, 900), s: rand(3, 6), c: pick(['#c25ef0', '#7a2bd8', '#e079fa', '#2a0636']) });
    addFx({ k: 'ring', x: x, y: y - 50, maxR: 60, w: 3, c: '#c25ef0', life: 520 });
    Audio.vwoop(0);
  }
  function startSkit(name, opt) {
    var t = now(); opt = opt || {};
    if (!Res.on || !Res.built || t < busyUntil || Res.duck > 0.05) return false;
    var def = SK[name]; if (!def) return false;
    if (def.min != null && Chaos.lv < def.min && !opt.force) return false;
    if (Skit) { if (!opt.force || Skit.name === name) return false; endSkit(); }
    if (Res.cam) { if (!opt.force) return false; Res.cam.m.root.visible = false; Res.cam = null; }
    if (Int.held || Res.sk.ph || Res.sk.pose) return false;
    var c = { name: name, s: t, a: {}, list: [], temps: [], o: opt, d: {} };
    Skit = c;
    var ok = true;
    try { ok = def.start(c, t, resFloor()) !== false; } catch (e) { log('skit start ' + name + ': ' + (e && e.stack || e)); ok = false; }
    if (!ok) { endSkit(true); return false; }
    Cool[name] = t;
    kick();
    return true;
  }
  function endSkit(silent) {
    var c = Skit; if (!c) return; Skit = null;
    var def = SK[c.name];
    if (!silent) { try { if (def && def.end) def.end(c); } catch (e) { log('skit end: ' + e); } }
    c.list.forEach(function (a) { a.m.root.visible = false; if (a.m.reset) a.m.reset(); });
    c.temps.forEach(function (o) { if (o.parent) o.parent.remove(o); disposeTree(o); });
    if (c.a.skeleton) {
      var sk = Res.sk; sk.skit = null; sk.m.reset(); sk.m.parts.head.position.y = 24;
      sk.state = 'pause'; sk.until = now() + rand(800, 2000); sk.m.body.rotation.y = 0.35; sk.x = clamp(sk.x, 100, W - 56);
    }
    SkitNext = Math.max(SkitNext, now() + 4000);
  }
  var SkitLog = [];
  function stepSkit(t, dt, fy) {
    var c = Skit; if (!c) return;
    var sk = Res.sk;
    if (c.a.skeleton && (Int.held === sk || sk.ph || sk.pose)) { endSkit(true); return; }
    var e = t - c.s, def = SK[c.name], done = false;
    try { done = def.step(c, t, dt, e, fy) === true; if (!done && e > (def.max || 20000)) { done = true; SkitLog.push(c.name + ':timeout'); } } catch (err) { log('skit ' + c.name + ': ' + (err && err.stack || err)); done = true; }
    for (var i = 0; i < c.list.length; i++) {
      var a = c.list[i], m = a.m;
      if (m.idle) m.idle(t);
      a.sc = a.snap ? (a.show ? 1 : 0) : approach(a.sc, a.show ? 1 : 0, dt * (a.show ? 9 : 12));
      m.root.visible = a.sc > 0.01;
      place(m, a.x, a.y - a.lift - hopOf(a, t), a.z);
      m.root.scale.setScalar(m.S * a.k * Math.max(0.001, a.sc) * Math.max(0.001, 1 - Res.duck));
      dizzy(a, t);
    }
    if (done && Skit === c) endSkit();
  }

  // little props
  function propBed() {
    var g = new THREE.Group();
    var frame = box(26, 3, 10, { all: solid(OAK) }, { key: 'bedFrame' }); frame.position.y = 3; g.add(frame);
    var blanket = box(19, 2.4, 10.4, { all: function (gg, w, h, r) { noiseFill(gg, w, h, ['#c8262c', '#b01f25', '#d8343a'], r); px(gg, 0, 0, '#e8e0d0', w, 1); } }, { key: 'bedBlanket' }); blanket.position.set(-3.5, 5.6, 0); g.add(blanket);
    var pillow = box(6, 2.4, 10.4, { all: solid(['#f2f2f2', '#e6e6e6']) }, { key: 'bedPillow' }); pillow.position.set(10, 5.6, 0); g.add(pillow);
    [-12, 12].forEach(function (x) { var l = box(2, 2, 10, { all: solid(['#7a5a34', '#6b4e2c']) }, { key: 'bedLeg' }); l.position.set(x, 1, 0); g.add(l); });
    return g;
  }
  function propAnvil() {
    var g = new THREE.Group(), iron = solid(['#3d3d42', '#47474d', '#333338', '#525258']);
    var a1 = box(10, 3, 8, { all: iron }, { key: 'anvB' }); a1.position.y = 1.5; g.add(a1);
    var a2 = box(5, 4, 4, { all: iron }, { key: 'anvW' }); a2.position.y = 5; g.add(a2);
    var a3 = box(15, 4, 8, { all: iron, top: solid(['#5b5b62', '#66666e']) }, { key: 'anvT' }); a3.position.y = 9; g.add(a3);
    var sw = box(1.4, 9, 1, { all: function (gg, w, h, r, e) { noiseFill(gg, w, h, ['#4ff2ff', '#2ad8e8', '#9ffcff'], r); e.px(0, 0, '#4ff2ff', w, h); } }, { glow: 1.6, key: 'dsword' });
    sw.rotation.z = PI / 2; sw.position.set(0, 11.6, 0); g.add(sw); g.userData.sword = sw;
    return g;
  }
  function propTnt() {
    var g = new THREE.Group();
    var t = box(8, 8, 8, {
      side: function (gg, w, h, r) { noiseFill(gg, w, h, ['#d8261c', '#c41e15', '#e8392b'], r); px(gg, 0, 3, '#f2f2f2', w, 2); px(gg, 1, 3, '#111'); px(gg, 3, 3, '#111'); px(gg, 5, 3, '#111'); },
      top: solid(['#9a9a9a', '#b0b0b0']), all: function (gg, w, h, r) { noiseFill(gg, w, h, ['#d8261c', '#c41e15', '#e8392b'], r); px(gg, 0, 3, '#f2f2f2', w, 2); px(gg, 2, 3, '#111', 4, 1); }
    }, { key: 'tnt' });
    t.position.y = 4; g.add(t);
    var flashMat = new THREE.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: 0, depthWrite: false });
    var f = new THREE.Mesh(new THREE.BoxGeometry(8.4, 8.4, 8.4), flashMat); f.position.y = 4; g.add(f); g.userData.flash = flashMat;
    return g;
  }
  function propPad() { var p = box(4, 1.6, 2, { all: solid(['#1b1b22', '#26262e']), top: function (g, w, h, r) { noiseFill(g, w, h, ['#1b1b22'], r); px(g, 0, 0, '#ff2e9a'); px(g, 3, 0, '#2ef2ff'); } }, { key: 'pad' }); return p; }
  function propPhone() { var p = box(3, 5, 0.6, { all: solid(['#111116']), back: function (g, w, h, r) { noiseFill(g, w, h, ['#ff2e9a', '#ff7ac1'], r); px(g, 0, 0, '#111', 2, 2); } }, { key: 'phone' }); return p; }
  function propPick() {
    var g = new THREE.Group();
    var h = box(1, 10, 1, { all: solid(['#7a4f25', '#8a5a2b']) }, { key: 'pickH' }); h.position.y = -5; g.add(h);
    var hd = box(8, 1.6, 1, { all: function (gg, w, hh, r, e) { noiseFill(gg, w, hh, ['#4ff2ff', '#2ad8e8'], r); e.px(0, 0, '#2ad8e8', w, hh); } }, { glow: 1.2, key: 'pickHead' }); hd.position.y = -10; g.add(hd);
    return g;
  }
  function propFoam() {
    var g = new THREE.Group();
    var shaft = box(14, 1, 1, { all: solid(['#ff9a3d', '#ffb15c']) }, { key: 'foamShaft' }); g.add(shaft);
    var cup = box(1.6, 3.2, 3.2, { all: solid(['#e8392b', '#ff4d3a']) }, { key: 'foamCup' }); cup.position.x = 7.6; g.add(cup);
    var fl = box(4, 3, 0.4, { all: solid(['#2ef2ff', '#7ffbff']) }, { key: 'foamFl' }); fl.position.x = -6; g.add(fl);
    return g;
  }
  function torusRing(c) {
    var m = new THREE.Mesh(new THREE.TorusGeometry(10, 1.8, 6, 28), new THREE.MeshBasicMaterial({ color: 0x5ff6ff, transparent: true, opacity: 0.85, blending: THREE.AdditiveBlending, depthWrite: false }));
    m.visible = false; scene.add(m); c.temps.push(m); return m;
  }

  var SK = {};
  // 😴 8 s of silence: the Skeleton tucks into a red bed (Zzz); the Warden yawns cyan smoke rings.
  SK.sleep = {
    max: 120000,
    start: function (c, t, fy) {
      var sk = actor(c, 'skeleton');
      c.d.bx = clamp(sk.x, 140, W - 90);
      c.d.bed = prop(c, propBed(), sk.m.S * sk.k * 0.001); c.d.bed.position.copy(world(c.d.bx, fy, -6));
      c.d.wardenAt = Chaos.lv > 0 && Math.random() < 0.6 ? t + rand(2500, 4500) : 0;
    },
    step: function (c, t, dt, e, fy) {
      var sk = c.a.skeleton, m = sk.m, P = m.parts, b = m.body, d = c.d, S = m.S * sk.k;
      d.bedK = approach(d.bedK || 0, d.wake && t - d.wake > 500 ? 0 : 1, dt * 8);
      d.bed.scale.setScalar(S * Math.max(0.001, E.outBack(clamp(d.bedK, 0, 1)))); d.bed.position.copy(world(d.bx, fy, -6));
      if (d.wake) {
        var we = t - d.wake;
        if (!d.woke) { d.woke = true; feel(m, 'shocked', 900); pop(m, 1); Audio.snoreWake(0); b.rotation.z = 0; b.position.y = 0; sk.y = fy; sk.hop = t; var hp = headPt(sk); glyph('!', hp.x, hp.y - 20, '#ffd84d', 22); }
        if (d.w) { d.w.show = 0; }
        return we > 800;
      }
      if (!d.inBed) {
        if (stride(sk, d.bx - 17 * S, dt, 46)) {
          d.inBed = t; Audio.thud(0); pop(m, 0.6);
        }
        sk.y = fy; return false;
      }
      var q = clamp((t - d.inBed) / 500, 0, 1);
      b.rotation.y = approach(b.rotation.y, 0, dt * 8); b.rotation.z = -PI / 2 * E.outCubic(q); b.position.y = 6.5 * E.outCubic(q);
      sk.x = d.bx - 17 * S; sk.y = fy;
      P.armL.rotation.x = 0; P.armR.rotation.x = 0;
      feel(m, 'sleep', 600); lookAt(m, CAM, 0, 600);
      if (t - (d.z || 0) > 1300 && q >= 1) { d.z = t; var hp2 = headPt(sk); glyph(pick(['Z', 'z', 'Z']), hp2.x + 6, hp2.y - 10, '#9fd8ff', rand(14, 20), -30); }
      if (t - (d.sn || 0) > 2800 && q >= 1) { d.sn = t; Audio.snore(0); }
      if (d.wardenAt && t > d.wardenAt) {
        if (!d.w) { d.w = actor(c, 'warden', W + 70, fy, -30); }
        var w = d.w, we2 = t - d.wardenAt;
        if (we2 < 2400) stride(w, W - 70, dt, 50);
        else {
          turnTo(w, -0.3, dt);
          if (!d.yawn && we2 > 2800) { d.yawn = t; feel(w.m, 'yawn', 1800); Audio.yawn(0); }
          if (d.yawn && t - d.yawn > 600 && (d.rings || 0) < 3 && t - (d.ringAt || 0) > 420) {
            d.rings = (d.rings || 0) + 1; d.ringAt = t; var hp3 = headPt(w);
            addFx({ k: 'ring', x: hp3.x - 4, y: hp3.y + 4 - d.rings * 18, maxR: 16 + d.rings * 6, w: 3, c: '#7ffbff', life: 1400 });
          }
          if (d.yawn && t - d.yawn > 2200) feel(w.m, 'sleep', 800);
        }
      }
      return false;
    }
  };
  // 🎯 Foam arrow bonks the Warden — then the chase is on.
  SK.foam = {
    min: 1, max: 15000,
    start: function (c, t, fy) {
      var sk = actor(c, 'skeleton'); c.a.skeleton.x = clamp(sk.x, 120, W * 0.55);
      c.d.w = actor(c, 'warden', W + 70, fy, -30); c.d.arrow = prop(c, propFoam(), 1); c.d.arrow.visible = false;
    },
    step: function (c, t, dt, e, fy) {
      var sk = c.a.skeleton, w = c.d.w, d = c.d, P = sk.m.parts, A = d.arrow;
      sk.y = fy;
      if (e < 1900) { stride(w, W - 80, dt, 52); turnTo(sk, 1.2, dt); return; }
      if (e < 2700) {
        turnTo(w, -0.6, dt); var q = E.outCubic((e - 1900) / 800);
        P.armL.rotation.x = -1.57 * q; P.armR.rotation.x = -1.57 * q; P.setDraw(q); feel(sk.m, 'smug', 1200);
        if (!d.cr) { d.cr = true; Audio.creak(0, 0.5); }
        return;
      }
      if (!d.fired) { d.fired = true; P.setDraw(0); Audio.twang(0); sk.m.root.updateMatrixWorld(true); var bp = screenOf(P.bow); d.x0 = bp.x; d.y0 = bp.y; A.visible = true; A.scale.setScalar(2.0); }
      if (e < 3000) {
        var hp = headPt(w), f = (e - 2700) / 300;
        A.position.copy(world(lerp(d.x0, hp.x, f), lerp(d.y0, hp.y, f) - Math.sin(f * PI) * 30, 40)); A.rotation.set(0, 0, Math.atan2(-(hp.y - d.y0), hp.x - d.x0));
        return;
      }
      if (!d.stuck) {
        d.stuck = t; scene.remove(A); w.m.parts.head.add(A); A.position.set(-2, 12, 13); A.rotation.set(0, PI / 2, 0); A.scale.setScalar(0.55);
        Audio.boing(0); haptic('tap'); feel(w.m, 'shocked', 500); pop(w.m, 0.8); P.armL.rotation.x = 0; P.armR.rotation.x = 0;
      }
      A.rotation.x = Math.sin((t - d.stuck) / 40) * 0.3 * Math.max(0, 1 - (t - d.stuck) / 1500);
      if (e < 3900) { if (e > 3400) { feel(w.m, 'angry', 6000); if (!d.roar) { d.roar = true; Audio.roar(0, 0.9); shake(1.5, 300); var hp4 = headPt(w); shout('😤', hp4.x, hp4.y - 30, '#ff4d4d'); } } feel(sk.m, 'laugh', 600); return; }
      if (e < 6200) {
        feel(sk.m, 'shocked', 800);
        stride(sk, 70, dt, 175); stride(w, 170, dt, 115);
        if (t - (d.dust || 0) > 120) { d.dust = t; burstPixels(w.x, fy - 2, 2, ['#6b6b6b', '#9a9a9a'], 50, 20); }
        if (t - (d.hb || 0) > 700) { d.hb = t; Audio.heartbeat(0); }
        return;
      }
      if (!d.leap) { d.leap = true; startJump(sk, t, Math.min(W - 80, 330), fy, null, true); }
      if (sk.jump) { stepJump(sk, t, dt); turnTo(w, 0, dt); feel(w.m, 'shocked', 600); return; }
      if (!d.lol) { d.lol = t; feel(sk.m, 'laugh', 1800); Audio.giggle(0); }
      turnTo(sk, -0.8, dt);
      if (t - d.lol > 600) { feel(w.m, 'angry', 1500); if (stride(w, W + 90, dt, 85)) return true; }
      return false;
    },
    end: function (c) { var A = c.d.arrow; if (A && A.parent) A.parent.remove(A); }
  };
  // 🎮 Couch co-op on the input bar, ending in a high-five.
  SK.coop = {
    min: 1, max: 17000,
    start: function (c, t, fy) {
      var sk = actor(c, 'skeleton'); c.d.sx = clamp(W * 0.55, 160, W - 120);
      c.d.v = actor(c, 'villager', -60, fy, 10);
      c.d.padS = prop(c, propPad(), 1); c.d.padV = prop(c, propPad(), 1);
      sk.m.parts.armR.add(c.d.padS); c.d.padS.position.set(0, -11, 1); c.d.padS.scale.setScalar(1);
      c.d.v.m.parts.arms.add(c.d.padV); c.d.padV.position.set(0, -1, 3); c.d.padV.scale.setScalar(1);
    },
    step: function (c, t, dt, e, fy) {
      var sk = c.a.skeleton, v = c.d.v, d = c.d, P = sk.m.parts, b = sk.m.body;
      sk.y = fy;
      if (!d.sat) { var a1 = stride(sk, d.sx, dt, 60), a2 = stride(v, d.sx - 70, dt, 60); if (!(a1 && a2) && e < 4200) return; }
      if (!d.sat) { d.sat = t; pop(sk.m, 0.6); pop(v.m, 0.6); Audio.thud(0); popEmoji('🎮', (sk.x + v.x) / 2, fy - 90, 0, 34); }
      var se = t - d.sat;
      if (se < 5200) {
        b.rotation.y = approach(b.rotation.y, 0, dt * 6); v.m.body.rotation.y = approach(v.m.body.rotation.y, 0, dt * 6);
        b.position.y = approach(b.position.y, -10.5, dt * 8); v.m.body.position.y = approach(v.m.body.position.y, -4, dt * 8);
        P.legR.rotation.x = -1.45 + Math.sin(t / 300) * 0.2; P.legL.rotation.x = -1.45 - Math.sin(t / 300) * 0.2;
        P.armR.rotation.x = -1.0 + Math.sin(t / 38) * 0.08; P.armL.rotation.x = -1.0 + Math.cos(t / 41) * 0.08;
        v.m.parts.arms.rotation.x = -0.9 + Math.sin(t / 45) * 0.06;
        lookAt(sk.m, (sk.x + v.x) / 2, fy + 120, 400); lookAt(v.m, (sk.x + v.x) / 2, fy + 120, 400);
        if (t - (d.btn || 0) > 700) { d.btn = t; Audio.buttons(0, 5); }
        if (se > 2600 && !d.v1) { d.v1 = true; feel(sk.m, 'smug', 2200); feel(v.m, 'angry', 2200); talk(v.m, 700); Audio.hrmm(0); }
        return;
      }
      if (!d.five) { d.five = t; b.position.y = 0; v.m.body.position.y = 0; P.legR.rotation.x = 0; P.legL.rotation.x = 0; }
      var fe = t - d.five;
      turnTo(sk, -1.1, dt); turnTo(v, 1.1, dt);
      var up = E.bump(clamp(fe / 900, 0, 1));
      P.armL.rotation.x = -2.8 * up; v.m.parts.arms.rotation.x = -0.6 - 2.2 * up;
      if (!d.clap && fe > 450) { d.clap = true; Audio.clap(0); haptic('tap'); burstStars((sk.x + v.x) / 2, fy - 70, 10, ['#ffd84d', '#2ef2ff', '#ff2e9a'], 220); feel(sk.m, 'laugh', 1400); feel(v.m, 'laugh', 1400); sk.hop = t; v.hop = t; }
      if (fe > 1600) { if (stride(v, -70, dt, 70)) return true; }
      return false;
    }
  };
  // ⚒️ Villager + Golem at the anvil while you type a long message.
  SK.anvil = {
    min: 1, max: 16000,
    start: function (c, t, fy) {
      c.d.ax = clamp(W * 0.3, 110, W - 140);
      c.d.g = actor(c, 'golem', -70, fy, -10); c.d.v = actor(c, 'villager', W + 60, fy, -10);
      c.d.anv = prop(c, propAnvil(), 0.001); c.d.S = c.d.g.m.S * c.d.g.k; c.d.anv.position.copy(world(c.d.ax, fy, 0));
    },
    step: function (c, t, dt, e, fy) {
      var d = c.d, g = d.g, v = d.v, S = d.S;
      d.ak = approach(d.ak || 0, d.out ? 0 : 1, dt * 7); d.anv.scale.setScalar(S * 1.3 * Math.max(0.001, E.outBack(clamp(d.ak, 0, 1)))); d.anv.position.copy(world(d.ax, fy, 0));
      if (d.out) { g.show = 0; v.show = 0; return t - d.out > 700; }
      var ga = stride(g, d.ax - 24 * S, dt, 60), va = stride(v, d.ax + 24 * S, dt, 60);
      if (!(ga && va)) return false;
      turnTo(g, 1.0, dt); turnTo(v, -0.9, dt);
      lookAt(v.m, d.ax, fy - 22, 400); lookAt(g.m, d.ax, fy - 22, 400);
      var P = g.m.parts, cyc = (t % 560) / 560;
      P.armR.rotation.x = cyc < 0.6 ? lerp(-0.4, -2.5, E.outCubic(cyc / 0.6)) : lerp(-2.5, -0.4, E.inCubic((cyc - 0.6) / 0.4));
      if (cyc > 0.92 && t - (d.hit || 0) > 400) {
        d.hit = t; d.hits = (d.hits || 0) + 1; Audio.clank(0); pop(g.m, 0.25);
        for (var i = 0; i < 9; i++) addPart({ k: 'spark', x: d.ax + rand(-8, 8), y: fy - 15 * S * 1.3, vx: rand(-160, 160), vy: rand(-220, -60), g: 600, life: rand(300, 600), s: rand(2, 3.5), c: pick(['#ffd84d', '#ff9a3d', '#ffffff', '#4ff2ff']) });
        v.m.parts.nose.position.y = 2.5 + 0.6; talk(v.m, 300);
        if (d.hits % 4 === 0) { Audio.hrmm(0); feel(v.m, 'sus', 1200); }
      }
      v.m.parts.nose.position.y = approach(v.m.parts.nose.position.y, 2.5, dt * 6);
      if ((!typingHot(t) && e > 3500) || e > 14000) {
        d.out = t; popEmoji('⚔️', d.ax, fy - 70, 0, 40); Audio.xp(0); Audio.chime(0.1, 1568);
        burstStars(d.ax, fy - 40, 10, ['#4ff2ff', '#ffffff', '#7DFF3A'], 200);
      }
      return false;
    }
  };
  // ⛏️ Skeleton mines a bubble corner — XP orbs pop out.
  SK.xp = {
    min: 1, max: 11000,
    start: function (c, t, fy) {
      var sk = actor(c, 'skeleton');
      var p = pickPlat(sk.x, fy, null, 260);
      c.d.p = p ? p.id : null;
      c.d.tx = p ? clamp(p.r - 14, p.l + 14, W - 30) : clamp(W - 70, 120, W - 40);
      c.d.ty = p ? p.t : fy;
      c.d.pick = prop(c, propPick(), 1); sk.m.parts.armR.add(c.d.pick); c.d.pick.position.set(0, -11, 0); c.d.pick.rotation.set(0, PI / 2, 0);
      if (p) startJump(sk, t, c.d.tx, c.d.ty, null, false);
    },
    step: function (c, t, dt, e, fy) {
      var sk = c.a.skeleton, d = c.d, P = sk.m.parts;
      if (sk.jump) { stepJump(sk, t, dt); return false; }
      if (d.p) { var p = platById(d.p); if (!platOk(p, fy)) { d.p = null; startJump(sk, t, clamp(sk.x, 110, W - 60), fy, null); return false; } sk.y = p.t; sk.x = clamp(p.r - 14, p.l + 14, W - 30); }
      else sk.y = fy;
      if (!d.mine) { d.mine = t; turnTo(sk, 0.9, 1); }
      var me = t - d.mine;
      if (me < 3300) {
        var cyc = (me % 820) / 820;
        P.armR.rotation.x = cyc < 0.55 ? lerp(-0.2, -2.7, E.outCubic(cyc / 0.55)) : lerp(-2.7, -0.2, E.inCubic((cyc - 0.55) / 0.45));
        if (cyc > 0.9 && t - (d.hit || 0) > 500) {
          d.hit = t; Audio.clank(0); pop(sk.m, 0.2);
          var cx = sk.x + 18, cy = sk.y - 4;
          burstPixels(cx, cy, 6, ['#2b1a4a', '#ff2e9a', '#ffffff'], 120, 60);
          for (var i = 0; i < 3; i++) addPart({ k: 'orb', x: cx, y: cy, vx: rand(-90, 90), vy: rand(-260, -160), g: 520, life: 1100, s: rand(4, 6) });
          Audio.xp(0.05);
        }
        return false;
      }
      P.armR.rotation.x = 0; feel(sk.m, 'smug', 1500);
      if (!d.down) { d.down = true; if (d.p) startJump(sk, t, clamp(sk.x - 40, 110, W - 60), fy, null, Chaos.lv === 2); }
      return !sk.jump && me > 3900;
    },
    end: function (c) { if (c.d.pick && c.d.pick.parent) c.d.pick.parent.remove(c.d.pick); }
  };
  // 📸 Creeper (flip-down shades) + Allay selfie.
  SK.selfie = {
    min: 1, max: 10000,
    start: function (c, t, fy) {
      c.d.cx = clamp(W * 0.38, 110, W - 150);
      c.d.c = actor(c, 'creeper', -60, fy, 0); c.d.al = actor(c, 'allay', W + 40, fy - 140, 60);
      c.d.ph = prop(c, propPhone(), 1); c.d.al.m.parts.ar.add(c.d.ph); c.d.ph.position.set(0, -4, 0.8);
    },
    step: function (c, t, dt, e, fy) {
      var d = c.d, cr = d.c, al = d.al;
      var ca = stride(cr, d.cx, dt, 55);
      var tx = d.cx + 46, ty = fy - 64;
      al.x = approach(al.x, d.out ? W + 60 : tx, dt * 2.2); al.y = approach(al.y, d.out ? fy - 200 : ty, dt * 2.2);
      al.m.body.rotation.y = approach(al.m.body.rotation.y, d.out ? 1 : -0.5, dt * 4);
      if (d.out) { cr.show = t - d.out > 900 ? 0 : 1; if (t - d.out > 300) stride(cr, -80, dt, 70); return t - d.out > 1800; }
      if (!ca || Math.abs(al.x - tx) > 8) return false;
      if (!d.pose) { d.pose = t; feel(cr.m, 'smug', 4200); feel(al.m, 'laugh', 4200); Audio.hydraulic(0); turnTo(cr, 0.25, 1); }
      var pe = t - d.pose;
      al.m.parts.ar.rotation.x = -2.2; lookAt(cr.m, CAM, 0, 400); lookAt(al.m, CAM, 0, 400);
      [3, 2, 1].forEach(function (n, i) { if (pe > 700 + i * 450 && !d['n' + n]) { d['n' + n] = true; glyph(String(n), al.x + 8, al.y - 30, '#ffffff', 20, -20); Audio.squeak(0); } });
      if (pe > 2150 && !d.snap) { d.snap = true; addFx({ k: 'flash', c: '#ffffff', a: 0.55, life: 260 }); Audio.shutter(0); haptic('tap'); popEmoji('📸', (cr.x + al.x) / 2, fy - 120, 120, 40); pop(cr.m, 0.5); }
      if (pe > 3600) d.out = t;
      return false;
    }
  };
  // 🤫 Villager whispers gossip to the Warden — then both slowly turn and stare at you.
  SK.gossip = {
    min: 1, max: 17000,
    start: function (c, t, fy) { c.d.w = actor(c, 'warden', W + 70, fy, -30); c.d.v = actor(c, 'villager', -60, fy, -10); },
    step: function (c, t, dt, e, fy) {
      var d = c.d, w = d.w, v = d.v;
      if (d.out) { feel(w.m, 'sus', 600); var o1 = stride(v, -70, dt, 80), o2 = stride(w, W + 90, dt, 60); return o1 && o2; }
      if (!d.wh) { var wa = stride(w, W - 80, dt, 48), va = stride(v, W - 80 - 62, dt, 56); if (!(wa && va)) return false; }
      if (!d.wh) { d.wh = t; }
      var ge = t - d.wh;
      if (ge < 2600) {
        turnTo(v, 1.2, dt); turnTo(w, -1.0, dt); v.m.body.rotation.z = -0.12; talk(v.m, 300);
        lookAt(w.m, v.x, fy - 40, 400);
        if (t - (d.dot || 0) > 520) { d.dot = t; var hp = headPt(v); glyph(pick(['…', 'psst', '🤫']), hp.x + 16, hp.y - 12, '#ffe36b', 14, -24); }
        if (ge > 1400 && !d.perk) { d.perk = true; feel(w.m, 'shocked', 600); Audio.heartbeat(0); }
        return false;
      }
      v.m.body.rotation.z = 0;
      if (ge < 5600) {
        turnTo(v, 0, dt * 0.35); turnTo(w, 0, dt * 0.35);
        lookAt(v.m, CAM, 0, 400); lookAt(w.m, CAM, 0, 400); feel(v.m, 'sus', 600); feel(w.m, 'sus', 600);
        if (!d.hm && ge > 3400) { d.hm = true; Audio.hrmmQ(0); var hp2 = headPt(v); shout('HRMMM…', hp2.x, hp2.y - 26); }
        return false;
      }
      d.out = t; return false;
    }
  };
  // 🧨 TNT behind a bubble pops into neon confetti (Full GTA Madness).
  SK.tnt = {
    min: 2, max: 5000,
    start: function (c, t, fy) {
      var p = pickPlat(W / 2, fy, null, 600);
      c.d.x = p ? clamp(p.r - 6, 30, W - 30) : rand(W * 0.2, W * 0.8); c.d.y = p ? p.t + 4 : fy;
      c.d.tnt = prop(c, propTnt(), 0.001); c.d.tnt.position.copy(world(c.d.x, c.d.y, -20)); Audio.hiss(0, 1.6);
    },
    step: function (c, t, dt, e, fy) {
      var d = c.d, T = d.tnt;
      if (e < 1700) {
        T.scale.setScalar(2.2 * E.outBack(clamp(e / 300, 0, 1)) * (1 + 0.08 * Math.sin(e / 50) * (e / 1700)));
        T.userData.flash.opacity = Math.floor(e / 160) % 2 ? 0.75 : 0; T.rotation.y = Math.sin(e / 300) * 0.3;
        if (t - (d.sp || 0) > 70) { d.sp = t; addPart({ k: 'spark', x: d.x, y: d.y - 20, vx: rand(-40, 40), vy: rand(-90, -40), g: 200, life: 300, s: 2.5, c: pick(['#ffd84d', '#ff9a3d']) }); }
        return false;
      }
      if (!d.boom) {
        d.boom = true; T.visible = false; Audio.firework(0); shake(3, 280); haptic('pulse');
        burstPixels(d.x, d.y - 16, 46, ['#ff2e9a', '#2ef2ff', '#7DFF3A', '#ffd84d', '#b04dff'], 340, 160);
        burstStars(d.x, d.y - 16, 14, ['#ff2e9a', '#2ef2ff', '#ffd84d'], 300);
        addFx({ k: 'ring', x: d.x, y: d.y - 16, maxR: 90, w: 4, c: '#ff2e9a', life: 600 });
      }
      return e > 2600;
    }
  };
  // 🐉 Ender Dragon circling far in the background.
  SK.dragonCircle = {
    min: 0, max: 11000,
    start: function (c, t, fy) { var a = actor(c, 'dragon', W / 2, 120, -520); a.k = 0.42; a.m.parts.flapSound = false; c.d.r = Math.random() < 0.5 ? 1 : -1; },
    step: function (c, t, dt, e, fy) {
      var a = c.a.dragon, q = e / 10000, top = (Res.header || 90);
      var ang = q * TAU * c.d.r;
      a.x = W / 2 + Math.cos(ang) * W * 0.62; a.y = top + 110 + Math.sin(ang) * 46;
      var vx = -Math.sin(ang) * c.d.r;
      a.m.body.rotation.y = approach(a.m.body.rotation.y, vx > 0 ? PI / 2 : -PI / 2, dt * 2); a.m.body.rotation.z = Math.cos(ang) * 0.25;
      a.show = q < 0.94 ? 1 : 0;
      return e > 10200;
    }
  };
  // 👀 Dragon peeks down from the header (drama).
  SK.dragonPeek = {
    min: 1, max: 7000,
    start: function (c, t, fy) { var a = actor(c, 'dragon', rand(W * 0.3, W * 0.7), 0, 20); a.k = 0.5; a.m.parts.flapSound = false; a.snap = true; c.d.x = a.x; },
    step: function (c, t, dt, e, fy) {
      var a = c.a.dragon, S = a.m.S * a.k, top = (Res.header || 90), P = a.m.parts;
      a.m.body.rotation.x = PI / 2; a.m.body.rotation.y = 0;
      var reach = 108 * S, inQ = E.outBack(clamp(e / 700, 0, 1)), outQ = e > 4300 ? E.inBack(clamp((e - 4300) / 600, 0, 1)) : 0;
      a.x = c.d.x; a.y = top + 46 - reach - 160 * (1 - inQ) - 200 * outQ;
      P.head.rotation.x = -1.2; P.head.rotation.y = Math.sin(e / 600) * 0.5;
      if (!c.d.snort && e > 900) { c.d.snort = true; Audio.roar(0, 0.6); feel(a.m, 'shocked', 400); }
      if (e > 1400 && e < 3800 && t - (c.d.sm || 0) > 260) { c.d.sm = t; var hp = headPt(a); addPart({ k: 'trail', x: hp.x + rand(-6, 6), y: hp.y + 10, vx: rand(-20, 20), vy: rand(20, 50), g: 0, life: 700, s: 5, c: '#b04dff', drag: 1 }); }
      if (e > 2000 && e < 2600) talk(a.m, 200);
      return e > 5000;
    }
  };
  // 🟣 Enderman teleports in (purple cube burst + vwoop), stares, maybe carries an Ender Chest.
  SK.ender = {
    min: 0, max: 9000,
    start: function (c, t, fy) {
      var x = c.o.x || rand(W * 0.25, W * 0.75);
      var a = actor(c, 'enderman', clamp(x, 60, W - 60), fy, -10); a.snap = true; a.sc = 1;
      teleportFx(a.x, fy); if (c.o.vault) { a.m.carry(true); }
      a.onPoke = function (tt) { if (!c.d.scream) c.d.scream = tt; return true; };
    },
    step: function (c, t, dt, e, fy) {
      var a = c.a.enderman, d = c.d, m = a.m;
      if (d.gone) { return t - d.gone > 600; }
      if (d.scream) {
        var se = t - d.scream;
        if (!d.scr) { d.scr = true; feel(m, 'shocked', 1200); Audio.scream(0); shake(2, 400); haptic('pulse'); }
        a.x += Math.sin(t / 25) * 1.2;
        if (se > 900 && !d.hid) {
          d.hid = true; teleportFx(a.x, a.y);
          var p = pickPlat(W / 2, fy, null, 700);
          a.x = p ? clamp(p.l + 10, 40, W - 40) : rand(60, W - 60); a.y = p ? p.b + 30 : fy; a.z = -60;
          teleportFx(a.x, a.y); lookAt(m, CAM, 0, 3000); feel(m, 'sus', 1600);
        }
        if (se > 2400) { teleportFx(a.x, a.y); a.show = 0; d.gone = t; }
        return false;
      }
      lookAt(m, CAM, 0, 400);
      if (c.o.vault && e > 600 && e < 3200) {
        m.parts.ecLid.rotation.x = -1.1 * E.bump(clamp((e - 600) / 2600, 0, 1));
        if (!d.ch) { d.ch = true; Audio.chest(0); var hp = headPt(a); popEmoji('🔐', hp.x, hp.y + 30, 200, 34); }
      }
      if (e > 900 && e < 1100) talk(m, 120);
      if (e > 4200) { teleportFx(a.x, a.y); a.show = 0; d.gone = t; }
      return false;
    }
  };
  // 🤨 Villager pops up: "HRMMM?!" (heavy backspacing / bluffs / suspicious links).
  SK.hrmm = {
    min: 0, max: 5000,
    start: function (c, t, fy) {
      var x = c.o.x || W * 0.72; var v = actor(c, 'villager', clamp(x, 60, W - 60), fy, 30);
      v.m.parts.emerald.visible = c.o.why !== 'backspace';
    },
    step: function (c, t, dt, e, fy) {
      var v = c.a.villager, m = v.m, P = m.parts;
      v.lift = -40 * (1 - E.outBack(clamp(e / 380, 0, 1)));
      feel(m, 'sus', 600); lookAt(m, CAM, 0, 400);
      P.head.rotation.y = Math.sin(e / 140) * 0.3 * (e > 400 && e < 2400 ? 1 : 0);
      P.nose.position.y = 2.5 + Math.sin(e / 60) * 0.5 * Math.max(0, 1 - e / 1500);
      if (!c.d.say && e > 250) {
        c.d.say = true; Audio.hrmmQ(0); talk(m, 900); pop(m, 0.6);
        var hp = headPt(v); shout(c.o.why === 'link' ? 'HRMMM?! 🔗' : (c.o.why === 'bluff' ? 'HRMMM?! 🧢' : 'HRMMM?!'), hp.x, hp.y - 28);
        glyph('?', hp.x - 14, hp.y - 10, '#ffe36b', 20); glyph('!', hp.x + 14, hp.y - 10, '#ff4d6d', 20);
      }
      if (e > 2900) v.show = 0;
      return e > 3500;
    }
  };
  // 🌹 Iron Golem kneels by a sad message with a poppy + healing particles; Allay brings a cookie.
  SK.kneel = {
    min: 0, max: 15000,
    start: function (c, t, fy) {
      var r = c.o.rect, tx = r ? clamp(r.l > W / 2 ? r.l - 30 : r.r + 30, 70, W - 70) : W * 0.6;
      c.d.tx = tx; c.d.ty = r ? clamp((r.t + r.b) / 2, (Res.header || 90) + 40, fy - 20) : fy - 140;
      c.d.side = r && r.l > W / 2 ? 1 : -1;
      c.d.g = actor(c, 'golem', tx > W / 2 ? W + 70 : -70, fy, -10);
      if (Chaos.lv > 0) c.d.al = actor(c, 'allay', tx > W / 2 ? -40 : W + 40, fy - 220, 60);
    },
    step: function (c, t, dt, e, fy) {
      var d = c.d, g = d.g, P = g.m.parts, b = g.m.body;
      if (d.out) { P.poppy.visible = false; b.position.y = approach(b.position.y, 0, dt * 6); P.legR.rotation.x = approach(P.legR.rotation.x, 0, dt * 6); if (d.al) { d.al.x = approach(d.al.x, W + 80, dt * 1.6); d.al.y = approach(d.al.y, fy - 260, dt * 1.6); } return stride(g, g.x > W / 2 ? W + 90 : -90, dt, 55); }
      if (!stride(g, d.tx, dt, 55)) return false;
      if (!d.k) { d.k = t; Audio.thud(0); pop(g.m, 0.5); haptic('tap'); }
      var ke = t - d.k, q = E.outCubic(clamp(ke / 600, 0, 1));
      turnTo(g, d.side * 0.7, dt);
      b.position.y = -7 * q; P.legR.rotation.x = -1.5 * q; P.legL.rotation.x = 0.6 * q;
      P.poppy.visible = true; P.armR.rotation.x = -1.25 * q;
      feel(g.m, 'sad', 600); lookAt(g.m, d.tx + d.side * 40, d.ty, 500);
      if (t - (d.heal || 0) > 180) {
        d.heal = t;
        addPart({ k: 'glyph', ch: pick(['+', '♥', '✚']), x: d.tx + d.side * rand(10, 70), y: d.ty + rand(-14, 14), vx: rand(-10, 10), vy: rand(-46, -26), g: 0, life: 1200, s: rand(12, 17), c: pick(['#7DFF3A', '#ff7ac1', '#b6ff3b']), drag: 1 });
      }
      if (!d.ch && ke > 600) { d.ch = true; Audio.chime(0, 1046.5); Audio.chime(0.25, 1318.5); }
      if (d.al) {
        var al = d.al; al.x = approach(al.x, d.tx + d.side * 50, dt * 2); al.y = approach(al.y, d.ty - 50, dt * 2);
        if (!d.cookie && ke > 1800) { d.cookie = true; dropItem('🍪', al.x, al.y, fy - 6); Audio.crunch(0.5); feel(al.m, 'laugh', 1500); }
      }
      if (ke > 5600) d.out = t;
      return false;
    }
  };
  // 🎵 Allay orbits a funny message leaving music notes + a star trail.
  SK.orbit = {
    min: 0, max: 7000,
    start: function (c, t, fy) {
      var r = c.o.rect;
      if (!r) { var p = pickPlat(W / 2, fy, null, 700); r = p ? { l: p.l, t: p.t, r: p.r, b: p.b } : { l: W * 0.25, r: W * 0.75, t: fy - 200, b: fy - 150 }; }
      c.d.r = r; c.d.al = actor(c, 'allay', r.r + 30, (r.t + r.b) / 2, 60);
    },
    step: function (c, t, dt, e, fy) {
      var r = c.d.r, al = c.d.al, q = e / 4600, a = q * TAU * 2;
      var cx = (r.l + r.r) / 2, cy = (r.t + r.b) / 2, rx = (r.r - r.l) / 2 + 26, ry = (r.b - r.t) / 2 + 24;
      al.x = cx + Math.cos(a) * rx; al.y = cy + Math.sin(a) * ry + 10; al.z = Math.sin(a) > 0 ? 60 : -40;
      al.m.body.rotation.y = Math.atan2(-Math.sin(a), 0.4); feel(al.m, 'laugh', 400);
      if (t - (c.d.n || 0) > 240) { c.d.n = t; glyph(pick(['♪', '♫']), al.x, al.y - 10, pick(['#86e0ff', '#ffffff', '#ff7ac1']), rand(13, 17), rand(-40, -24)); addPart({ k: 'star', x: al.x, y: al.y, vx: 0, vy: 0, g: 0, life: 500, s: 4, c: '#ffd84d', rot: 0, vr: 3, drag: 1 }); }
      if (t - (c.d.ch || 0) > 600) { c.d.ch = t; Audio.chime(0, pick([1046.5, 1174.7, 1318.5, 1568])); }
      if (q > 0.92) al.show = 0;
      return q >= 1;
    }
  };
  // 🫀 Warden pounds the input bar, opens its ribcage and fires a Sonic Boom (torus shockwaves).
  SK.boom = {
    min: 0, max: 13000,
    start: function (c, t, fy) { c.d.w = actor(c, 'warden', W + 70, fy, 20); c.d.tx = clamp(W * 0.62, 120, W - 80); c.d.rings = [torusRing(c), torusRing(c), torusRing(c)]; },
    step: function (c, t, dt, e, fy) {
      var d = c.d, w = d.w, P = w.m.parts;
      if (d.out) { P.ribs(Math.max(0, P.ribK - dt * 2)); return stride(w, W + 90, dt, 70); }
      if (!stride(w, d.tx, dt, 70)) return false;
      if (!d.at) d.at = t;
      var be = t - d.at;
      turnTo(w, 0, dt); feel(w.m, 'angry', 600);
      if (be < 1500) {
        var cyc = (be % 500) / 500, up = cyc < 0.65 ? E.outCubic(cyc / 0.65) : 1 - E.inCubic((cyc - 0.65) / 0.35);
        P.armL.rotation.x = -2.6 * up; P.armR.rotation.x = -2.6 * up;
        if (cyc > 0.95 && t - (d.pd || 0) > 300) { d.pd = t; Audio.pound(0); shake(2, 180); cue('pound', ''); burstPixels(w.x - 30, fy, 5, ['#0b3a41', '#2ef2e2'], 100, 50); burstPixels(w.x + 30, fy, 5, ['#0b3a41', '#2ef2e2'], 100, 50); pop(w.m, 0.3); }
        return false;
      }
      P.armL.rotation.x = approach(P.armL.rotation.x, 0.3, dt * 6); P.armR.rotation.x = P.armL.rotation.x;
      if (!d.ch) { d.ch = true; Audio.sonic(0); Audio.heartbeat(0); }
      if (be < 2400) { P.ribs(Math.min(1, P.ribK + dt * 2.2)); P.glowBoost = 1 + (be - 1500) / 300; feel(w.m, 'shocked', 400); return false; }
      if (!d.fire) { d.fire = t; cue('sonic', ''); haptic('pulse'); shake(5, 600, 30); addFx({ k: 'flash', c: '#2ef2e2', a: 0.18, life: 300 }); var hp = headPt(w); d.hx = hp.x; d.hy = hp.y + 10; addFx({ k: 'ring', x: hp.x, y: hp.y, maxR: Math.max(W, H) * 0.6, w: 6, c: '#5ff6ff', life: 700 }); }
      var fe = t - d.fire, zc = camera.position.z;
      d.rings.forEach(function (R, i) {
        var q = clamp((fe - i * 140) / 700, 0, 1); R.visible = q > 0 && q < 1;
        R.position.copy(world(d.hx, d.hy, lerp(30, zc * 0.55, q))); R.scale.setScalar(lerp(1.2, 9, q)); R.material.opacity = 0.85 * (1 - q);
      });
      if (fe > 1300) { P.glowBoost = 1; d.out = t; }
      return false;
    }
  };
  // 👃 Warden peeks in from the edge and sniffs a fresh incoming message.
  SK.sniff = {
    min: 0, max: 5000,
    start: function (c, t, fy) { c.d.w = actor(c, 'warden', W + 80, fy, -30); var r = c.o.rect; c.d.src = r ? { x: (r.l + r.r) / 2, y: (r.t + r.b) / 2 } : { x: W * 0.35, y: fy - 160 }; },
    step: function (c, t, dt, e, fy) {
      var d = c.d, w = d.w, P = w.m.parts;
      if (e < 3000) { w.x = approach(w.x, W - 34, dt * 4); turnTo(w, -0.9, dt); }
      else { w.x = approach(w.x, W + 90, dt * 3); }
      lookAt(w.m, d.src.x, d.src.y, 400);
      if (e > 700 && e < 2800) {
        P.head.rotation.x = Math.sin(e / 70) * 0.06; feel(w.m, 'sus', 400);
        if (!d.sn) { d.sn = true; Audio.sniff(0); Audio.heartbeat(0.4); }
        if (t - (d.p || 0) > 60) {
          d.p = t; var hp = headPt(w), f = rand(0, 1);
          addPart({ k: 'trail', x: lerp(d.src.x, hp.x, f * 0.3), y: lerp(d.src.y, hp.y, f * 0.3), vx: (hp.x - d.src.x) * 1.6, vy: (hp.y - d.src.y) * 1.6, g: 0, life: 520, s: 3.5, c: pick(['#2ef2ff', '#7ffbff']), drag: 1 });
        }
      }
      return e > 4300;
    }
  };
  // 🎆 Creeper hype: swells, flashes, pops into fireworks (harmless), then poofs back smug.
  SK.creeperHype = {
    min: 1, max: 14000,
    start: function (c, t, fy) { c.d.c = actor(c, 'creeper', -60, fy, 0); c.d.tx = clamp(W * 0.45, 100, W - 100); },
    step: function (c, t, dt, e, fy) {
      var d = c.d, cr = d.c, P = cr.m.parts;
      if (!d.at) { if (!stride(cr, d.tx, dt, 70)) return false; d.at = t; Audio.hiss(0, 1.4); turnTo(cr, 0, 1); }
      var he = t - d.at;
      if (he < 1500) { var q = he / 1500; cr.k = RS.creeper * (1 + 0.35 * q); P.flash(Math.floor(he / Math.max(60, 200 - q * 140)) % 2 ? 0.9 : 0); feel(cr.m, 'shocked', 400); cr.x += Math.sin(t / 20) * q; return false; }
      if (!d.pop) { d.pop = t; cr.show = 0; cr.snap = true; P.flash(0); Audio.firework(0); haptic('pulse'); shake(2.5, 300); var hp = { x: cr.x, y: fy - 50 }; burstStars(hp.x, hp.y, 18, ['#7DFF3A', '#ff2e9a', '#2ef2ff', '#ffd84d'], 320); burstPixels(hp.x, hp.y, 30, ['#7DFF3A', '#ff2e9a', '#2ef2ff', '#ffd84d'], 300, 120); }
      if (t - d.pop > 1100 && !d.back) { d.back = true; cr.k = RS.creeper; cr.show = 1; cr.snap = false; cr.sc = 0.001; feel(cr.m, 'smug', 2400); burstPixels(cr.x, fy - 30, 10, ['#ffffff', '#cfcfcf'], 120, 60); Audio.pop(0); }
      if (d.back && t - d.pop > 3200) { return stride(cr, W + 80, dt, 80); }
      return false;
    }
  };
  // 🕺 Allay dances to the Lounge / radio music.
  SK.dance = {
    min: 0, max: 12000,
    start: function (c, t, fy) { c.d.al = actor(c, 'allay', W * 0.5, (Res.header || 90) + 90, 60); },
    step: function (c, t, dt, e, fy) {
      var al = c.d.al, beat = (e % 470) / 470;
      al.y = (Res.header || 90) + 90 - E.bump(beat) * 16; al.x = W * 0.5 + Math.sin(e / 940 * PI) * 50;
      al.m.body.rotation.y = Math.floor(e / 1880) % 2 ? e / 160 : Math.sin(e / 235) * 0.6; feel(al.m, 'laugh', 400);
      if (t - (c.d.n || 0) > 470) { c.d.n = t; glyph(pick(['♪', '♫', '♬']), al.x + rand(-20, 20), al.y - 16, pick(['#86e0ff', '#ff7ac1', '#ffd84d']), rand(14, 19)); pop(al.m, 0.25); }
      if (e > 9500) al.show = 0;
      return e > 10200 || (!Music.on && !c.o.force);
    }
  };
  var Music = { on: false };

  // ------------------------------------------------------------------ the autonomous director
  var SKIT_COOL = { foam: 60000, coop: 45000, anvil: 30000, xp: 30000, selfie: 50000, gossip: 50000, tnt: 25000, dragonCircle: 40000, dragonPeek: 45000, ender: 40000, hrmm: 18000, kneel: 25000, orbit: 15000, boom: 30000, sniff: 14000, creeperHype: 35000, dance: 20000, sleep: 0 };
  function cooled(name, t) { return t - (Cool[name] || -1e9) > (SKIT_COOL[name] || 20000); }
  function directorTick(t, fy) {
    if (Skit || Res.cam || t < busyUntil || Int.held) return;
    if (!Quiet.slept && t - Quiet.at > 8000 && !typingHot(t)) { Quiet.slept = true; if (startSkit('sleep')) return; }
    if (typingHot(t) && Typing.len >= 60 && t - Typing.start > 1800 && cooled('anvil', t) && Chaos.lv > 0) { if (startSkit('anvil')) return; }
    if (Music.on && cooled('dance', t)) { if (startSkit('dance')) return; }
    if (t < SkitNext) return;
    SkitNext = t + chaosPick(rand(55000, 95000), rand(18000, 34000), rand(7000, 13000));
    var pool = chaosPick(['cameo', 'cameo', 'dragonCircle', 'ender'],
      ['cameo', 'foam', 'coop', 'xp', 'selfie', 'gossip', 'dragonCircle', 'ender', 'cameo'],
      ['foam', 'coop', 'xp', 'selfie', 'gossip', 'dragonCircle', 'dragonPeek', 'ender', 'tnt', 'tnt', 'boom', 'creeperHype', 'cameo']);
    for (var tries = 0; tries < 4; tries++) {
      var n = pick(pool);
      if (n === 'cameo') { var r = Math.random(); if (startCameo(r < 0.4 ? 'allay' : (r < 0.7 ? 'villager' : 'warden'), t, 'idle')) return; continue; }
      if (cooled(n, t) && startSkit(n)) return;
    }
  }
  /** Context reactions from Kotlin's message classifier (why = typo | weak | sad | laugh | link | hype | meme | argument | vault | bluff). */
  function contextReact(o, t, r) {
    var why = o.why || '';
    if (!why) return false;
    if (Skit && Skit.name === 'sleep') endSkit();
    switch (why) {
      case 'typo': case 'weak':
        if (o.k !== 'mine' || Chaos.lv === 0 || !r || Skit || Res.sk.shoot || Res.sk.perch || Res.sk.jump) return false;
        if (t - Res.lastShot < 15000 || Math.random() > chaosPick(0, 0.55, 0.9)) return false;
        var fy = resFloor(); if (r.b > fy - 8 || r.t < (Res.header || 0)) return false;
        Res.lastShot = t;
        Res.sk.shoot = { start: t, id: o.id || '', tx: clamp(r.l + Math.min(18, (r.r - r.l) * 0.2), 8, W - 8), ty: clamp(r.b - Math.min(14, (r.b - r.t) * 0.35), 0, fy - 30), fired: false, hit: false, trick: true, label: why === 'typo' ? 'TYPO 🎯' : 'WEAK 🥱' };
        Res.sk.state = 'shoot';
        return true;
      case 'sad': return cooled('kneel', t) && startSkit('kneel', { rect: r, force: true });
      case 'laugh':
        if (!Skit && !Res.sk.shoot && !Res.sk.jump && !Res.sk.perch && Math.random() < 0.5) { Res.sk.gag = { s: t }; return true; }
        return cooled('orbit', t) && startSkit('orbit', { rect: r });
      case 'link': case 'bluff': return cooled('hrmm', t) && startSkit('hrmm', { why: why, force: true });
      case 'hype': return Chaos.lv > 0 && cooled('creeperHype', t) && startSkit('creeperHype');
      case 'meme': return Chaos.lv > 0 && cooled('coop', t) && startSkit('coop');
      case 'argument': return Chaos.lv === 2 ? (cooled('boom', t) && startSkit('boom', { force: true })) : (cooled('sniff', t) && startSkit('sniff', { rect: r }));
      case 'vault': return startSkit('ender', { vault: true, force: true });
      case 'drama': return Chaos.lv > 0 && cooled('dragonPeek', t) && startSkit('dragonPeek');
    }
    return false;
  }

  // ------------------------------------------------------------------ loop
  var running = false, lastT = 0, idleSince = 0, idleTold = true;
  function kick() { if (!running) { running = true; lastT = now(); idleTold = false; requestAnimationFrame(frame); } }
  function frame(t) {
    var dt = Math.min(0.05, (t - lastT) / 1000); lastT = t;
    var tn = now();
    lifeUndo();
    for (var i = 0; i < tasks.length; i++) {
      var k = tasks[i];
      if (tn < k.s) continue;
      var p = Math.min(1, (tn - k.s) / k.d);
      try { k.fn(p, tn); } catch (e) { log('task: ' + e); }
      if (p >= 1) { k.done = true; if (k.end) { try { k.end(); } catch (e2) { log('end: ' + e2); } } }
    }
    for (var j = tasks.length - 1; j >= 0; j--) if (tasks[j].done) tasks.splice(j, 1);
    active.forEach(function (m) { if (m.idle && (m.root ? m.root.visible : m.visible)) { try { m.idle(tn); } catch (e) {} } });
    var resLive = false;
    try { resLive = stepResidents(tn, dt); } catch (e) { log('residents: ' + (e && e.stack || e)); }
    try { lifeApply(tn, dt); } catch (e) { log('life: ' + e); }
    stepFx(tn); stepParts(tn, dt); stepShake(tn);
    if (ok3d) renderer.render(scene, camera);
    var busy = tasks.length || parts.length || fxs.length || shakes.length || active.size || resLive;
    if (busy) { idleSince = tn; requestAnimationFrame(frame); return; }
    if (tn - idleSince < 250) { requestAnimationFrame(frame); return; }
    running = false;
    transient.forEach(function (o) { if (o.parent) o.parent.remove(o); disposeTree(o); }); transient.length = 0;
    if (ok3d) renderer.render(scene, camera);
    bx.clearRect(0, 0, W, H); fx.clearRect(0, 0, W, H);
    if (!idleTold) { idleTold = true; try { Bridge.idle(); } catch (e) {} }
  }

  window.addEventListener('resize', function () { resize(); kick(); });

  // ------------------------------------------------------------------ public API
  var queue = [], busyUntil = 0;
  window.Mobs = {
    play: function (json) {
      var o = typeof json === 'string' ? JSON.parse(json) : json;
      if (o.w && o.h) { if (Math.abs(o.w - W) > 2 || Math.abs(o.h - H) > 2) { W = o.w; H = o.h; resize(); } }
      Audio.setOn(o.sound !== false);
      var fn = Events[o.ev];
      if (!fn) { log('unknown event ' + o.ev); return 0; }
      // A new reaction interrupts the previous one cleanly (no stacking chaos on screen).
      if (now() < busyUntil && !o.stack) clearAll();
      var d = 0;
      try { d = fn(o) || 2000; } catch (e) { log('play ' + o.ev + ': ' + (e && e.stack || e)); }
      busyUntil = now() + d;
      kick();
      return d;
    },
    prewarm: function () {
      var names = ['wolf', 'shades', 'warden', 'skeleton', 'arrow', 'dragon', 'villager', 'golem', 'allay', 'chest', 'creeper', 'cart', 'heli', 'cone', 'enderman'];
      var i = 0;
      (function next() {
        if (i >= names.length) {
          try { resBuild(); } catch (e) { log('resBuild: ' + e); }
          if (ok3d) {
            // compile every shader once, off-screen, so the first reaction has zero hitch
            names.forEach(function (n) { var m = M[n]; if (m) { var o = m.root || m; o.visible = true; o.position.set(0, -H * 4, 0); } });
            try { renderer.compile(scene, camera); renderer.render(scene, camera); } catch (e) {}
            names.forEach(function (n) { var m = M[n]; if (m) (m.root || m).visible = false; });
            renderer.render(scene, camera);
          }
          try { Bridge.ready(); } catch (e) {}
          return;
        }
        mob(names[i++]);
        setTimeout(next, 0);
      })();
    },
    unlockAudio: function () { Audio.unlock(); },
    /** Chat layout + resident switch: {w,h,header,input,sound,residents}. Safe to call every frame. */
    layout: function (json) {
      var o = typeof json === 'string' ? JSON.parse(json) : json;
      if (o.w && o.h) { if (Math.abs(o.w - W) > 2 || Math.abs(o.h - H) > 2) { W = o.w; H = o.h; resize(); } }
      if (o.header > 0) Res.header = o.header;
      if (o.input > 0) Res.input = o.input;
      if ('sound' in o) Audio.setOn(o.sound !== false);
      if ('chaos' in o) Chaos.lv = clamp(o.chaos | 0, 0, 2);
      if (o.bubbles && o.bubbles.length != null) {
        Plat.list = [];
        for (var bi = 0; bi < o.bubbles.length && bi < 24; bi++) { var q = o.bubbles[bi]; if (q && q.r > q.l && q.b > q.t) Plat.list.push({ id: String(q.id), l: +q.l, t: +q.t, r: +q.r, b: +q.b }); }
      }
      if ('residents' in o) setResidents(!!o.residents);
      if (o.arrow && /^#[0-9a-fA-F]{6}$/.test(o.arrow)) { ArrowGlow.hex = o.arrow; if (ArrowGlow.m) ArrowGlow.m.color.set(o.arrow); }
      kick();
    },
    /** A message landed: {k:'mine'|'theirs'|'mention', id, rect}. */
    ping: function (json) {
      var o = typeof json === 'string' ? JSON.parse(json) : json;
      try { residentPing(o); } catch (e) { log('ping: ' + e); }
    },
    cameo: function (kind) { if (SK[kind]) return startSkit(kind, { force: true }); return startCameo(kind || 'allay', now(), 'manual'); },
    /** Run a living-mob skit right now: sleep, foam, coop, anvil, xp, selfie, gossip, tnt, dragonCircle, dragonPeek, ender, hrmm, kneel, orbit, boom, sniff, creeperHype, dance. */
    skit: function (name, json) { var o = json ? (typeof json === 'string' ? JSON.parse(json) : json) : {}; o.force = true; try { return startSkit(name, o); } catch (e) { log('skit: ' + e); return false; } },
    skits: function () { return Object.keys(SK).join(','); },
    /** Composer state: {len}. Drives keyboard-watching, the anvil scene and the heavy-backspace HRMMM. */
    typing: function (json) {
      var o = typeof json === 'string' ? JSON.parse(json) : json, t = now(), len = Math.max(0, o.len | 0), drop = Typing.len - len;
      if (drop > 0 && drop <= 3) {
        if (t - Typing.backAt > 2500) Typing.back = 0;
        Typing.back += drop; Typing.backAt = t;
        if (Typing.back >= 14) { Typing.back = 0; if (cooled('hrmm', t)) startSkit('hrmm', { why: 'backspace', force: true }); }
      }
      if (len > 0 && (Typing.len === 0 || t - Typing.at > 2500)) Typing.start = t;
      Typing.len = len; Typing.at = len > 0 ? t : -1e9;
      Typing.x = clamp(W * 0.12 + (len % 34) * W * 0.022, 40, W * 0.82);
      activity(t); kick();
    },
    /** Any finger on the chat (not only on mobs): mobs glance at it. */
    focus: function (json) { var o = typeof json === 'string' ? JSON.parse(json) : json; Focus.x = +o.x; Focus.y = +o.y; Focus.t = now(); activity(Focus.t); kick(); },
    music: function (on) { Music.on = !!on; if (on) kick(); },
    chaos: function (lv) { Chaos.lv = clamp(lv | 0, 0, 2); },
    /** Finger on the stage (Kotlin forwards only gestures that start on a mob): {t, x, y} in CSS px. */
    touch: function (json) {
      var o = typeof json === 'string' ? JSON.parse(json) : json;
      try { return onTouch(o); } catch (e) { log('touch: ' + (e && e.stack || e)); return false; }
    },
    clear: function () { clearAll(); endSkit(true); kick(); },
    /** Debug snapshot for tests. */
    state: function () {
      var bad = 0;
      Lives.forEach(function (m) { var r = m.root; if (!r.visible) return; [r.position.x, r.position.y, r.position.z, r.scale.x, m.body.scale.y, m.body.rotation.z, m.parts.head ? m.parts.head.rotation.y : 0].forEach(function (v) { if (!isFinite(v)) bad++; }); });
      return { bad: bad, timeouts: SkitLog.slice(), skit: Skit ? Skit.name : null, chaos: Chaos.lv, plats: Plat.list.length, lives: Lives.length, perch: !!(Res.sk && Res.sk.perch), shoot: !!(Res.sk && Res.sk.shoot), cam: Res.cam ? Res.cam.kind : null }; },
    events: function () { return Object.keys(Events).join(','); }
  };

  resize();
  setTimeout(function () { window.Mobs.prewarm(); }, 30);
})();
