// Headless harness for assets/trailer + assets/ar: real three.min.js, Proxy-based DOM stub,
// fake clock. Loads VoxKit + the page script into a vm context and exposes stepping helpers.
const fs = require('fs'), vm = require('vm'), path = require('path');
const ASSETS = path.join(__dirname, '../../app/src/main/assets/');
function load(page, query, bridgeName) {
  let clock = 0; const rafq = []; const logs = []; const calls = []; const timers = [];
  function ctx2d() {
    return new Proxy({}, { get: (t, k) => k in t ? t[k] : (k === 'createRadialGradient' || k === 'createLinearGradient' ? () => ({ addColorStop() {} })
      : k === 'measureText' ? () => ({ width: 10 }) : k === 'getImageData' ? () => ({ data: new Uint8ClampedArray(4) }) : () => {}), set: (t, k, v) => { t[k] = v; return true; } });
  }
  const els = {};
  function el(id) {
    const style = { setProperty() {} };
    const cl = new Set();
    const e = { id, style, width: 300, height: 150, textContent: '', value: '0', children: [], listeners: {},
      classList: { add: c => cl.add(c), remove: c => cl.delete(c), contains: c => cl.has(c), toggle: (c, on) => (on ? cl.add(c) : cl.delete(c)) },
      getContext: () => ctx2d(), addEventListener(k, f) { (this.listeners[k] = this.listeners[k] || []).push(f); },
      querySelector: () => el(id + '_child'), appendChild() {}, getBoundingClientRect: () => ({ left: 0, top: 0, width: 360, height: 760 }),
      toDataURL: () => 'data:image/png;base64,AAAA', click() { (this.listeners.click || []).forEach(f => f({ stopPropagation() {} })); } };
    e._cl = cl;
    return e;
  }
  const document = { getElementById: id => els[id] || (els[id] = el(id)), createElement: () => el('tmp'), createElementNS: () => el('tmp'),
    body: el('body'), addEventListener() {}, hidden: false, activeElement: null };
  const bridge = new Proxy({}, { get: (t, k) => (...a) => { calls.push([k, ...a, clock]); if (k === 'log') logs.push(a[0]); return ''; } });
  const store = {};
  const window = { innerWidth: 360, innerHeight: 760, devicePixelRatio: 2, addEventListener() {}, document,
    localStorage: { getItem: k => (k in store ? store[k] : null), setItem: (k, v) => { store[k] = String(v); } } };
  window[bridgeName] = bridge;
  const sandbox = { window, document, location: { search: query || '' }, navigator: { hardwareConcurrency: 8, vibrate() { calls.push(['vibrate', clock]); return true; } },
    performance: { now: () => clock }, requestAnimationFrame: f => rafq.push(f), localStorage: window.localStorage,
    setTimeout: (f, ms) => { timers.push([clock + (ms || 0), f]); return timers.length; }, clearTimeout() {}, setInterval: () => 0, clearInterval() {},
    console, Math, Date, JSON, Float32Array, Uint8Array, Uint8ClampedArray, Uint16Array, Uint32Array, Int32Array, Int16Array, Int8Array, ArrayBuffer, DataView,
    Map, Set, WeakMap, Proxy, Object, Array, Symbol, Promise, Error, TypeError, Number, String, Boolean, RegExp, parseInt, parseFloat, isFinite, isNaN };
  sandbox.self = sandbox; sandbox.globalThis = sandbox; window.performance = sandbox.performance; window.requestAnimationFrame = sandbox.requestAnimationFrame;
  window.location = sandbox.location; window.navigator = sandbox.navigator; window.setTimeout = sandbox.setTimeout;
  vm.createContext(sandbox);
  vm.runInContext(fs.readFileSync(ASSETS + 'mobs3d/three.min.js', 'utf8'), sandbox);
  window.THREE = sandbox.THREE;
  vm.runInContext(fs.readFileSync(ASSETS + 'shared/voxkit.js', 'utf8'), sandbox, { filename: 'voxkit.js' });
  vm.runInContext(fs.readFileSync(ASSETS + page, 'utf8'), sandbox, { filename: page });
  function step(ms, fps = 60, each) {
    const n = Math.ceil(ms / (1000 / fps));
    for (let i = 0; i < n; i++) {
      clock += 1000 / fps;
      const q = rafq.splice(0); q.forEach(f => f(clock));
      for (let j = timers.length - 1; j >= 0; j--) if (timers[j][0] <= clock) { const f = timers[j][1]; timers.splice(j, 1); f(); }
      if (each) each(i);
    }
  }
  return { window, document, els, step, logs, calls, store, get clock() { return clock; } };
}
module.exports = { load };
