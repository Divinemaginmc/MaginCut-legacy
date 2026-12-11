// Headless harness: real three.min.js + stubbed DOM/canvas; runs the mobs engine with a fake clock.
const fs = require('fs'), vm = require('vm');
const dir = require('path').join(__dirname, '../../app/src/main/assets/mobs3d/');
let clock = 0; const rafq = []; const cues = []; const logs = [];
function ctx2d() { const h = { get: (t, k) => k in t ? t[k] : (k === 'createRadialGradient' || k === 'createLinearGradient' ? () => ({ addColorStop() {} }) : (k === 'measureText' ? () => ({ width: 10 }) : (k === 'getImageData' ? () => ({ data: new Uint8ClampedArray(4) }) : () => {}))), set: (t, k, v) => { t[k] = v; return true; } }; return new Proxy({}, h); }
function canvas() { return { width: 300, height: 150, style: {}, getContext: () => ctx2d(), addEventListener() {}, getBoundingClientRect: () => ({ left: 0, top: 0, width: 360, height: 760 }) }; }
const els = {};
const document = { getElementById: id => els[id] || (els[id] = Object.assign(canvas(), { id })), createElement: () => canvas(), createElementNS: () => canvas(), body: { appendChild() {} } };
const window = { innerWidth: 360, innerHeight: 760, devicePixelRatio: 2, addEventListener() {}, document,
  MobBridge: { cue: (k, i) => cues.push([k, i, clock]), idle() {}, ready() { window.__ready = true; }, log: m => logs.push(m), hits() {} } };
const sandbox = { window, document, navigator: { hardwareConcurrency: 8 }, performance: { now: () => clock }, requestAnimationFrame: f => rafq.push(f),
  setTimeout: (f) => { f(); return 0; }, clearTimeout() {}, console, Math, Date, JSON, Float32Array, Uint8Array, Uint8ClampedArray, Uint16Array, Uint32Array, Int32Array, Int16Array, Int8Array, ArrayBuffer, DataView, Map, Set, WeakMap, Proxy, Object, Array, Symbol, Promise, Error, TypeError, Number, String, Boolean, RegExp, parseInt, parseFloat, isFinite, isNaN };
sandbox.self = sandbox; sandbox.globalThis = sandbox; window.performance = sandbox.performance;
vm.createContext(sandbox);
vm.runInContext(fs.readFileSync(dir + 'three.min.js', 'utf8'), sandbox);
window.THREE = sandbox.THREE;
vm.runInContext(fs.readFileSync(dir + 'mobs.js', 'utf8'), sandbox);
const M = window.Mobs;
function step(ms, fps = 60) { const n = Math.ceil(ms / (1000 / fps)); for (let i = 0; i < n; i++) { clock += 1000 / fps; const q = rafq.splice(0); q.forEach(f => f(clock)); } }
module.exports = { M, step, cues, logs, window, get clock() { return clock; } };
