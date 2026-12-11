// node tools/trailer-harness/test.js — trailer timeline sanity (all 300 s) + AR battle checks.
const { load } = require('./run');
let fail = 0;
function check(name, ok, extra) { console.log((ok ? 'PASS ' : 'FAIL ') + name + (extra ? '  ' + extra : '')); if (!ok) fail++; }
const noise = m => !/webgl unavailable/.test(m);

// ---------------- trailer: full linear playthrough at 30 fps
{
  const h = load('trailer/trailer.js', '', 'TrailerBridge');
  const Tr = h.window.Trailer;
  check('trailer API present', !!Tr && Tr.shots().length >= 30, 'shots=' + (Tr && Tr.shots().length));
  const shots = Tr.shots();
  let contiguous = shots[0][0] === 0 && Math.abs(shots[shots.length - 1][1] - 300) < 0.01;
  for (let i = 1; i < shots.length; i++) if (Math.abs(shots[i][0] - shots[i - 1][1]) > 1e-6) contiguous = false;
  check('shots tile 0..300 s with no gaps', contiguous);
  const seen = new Set(); let bad = 0, under = 0, firstBad = null, underAt = [];
  const D = Tr._dbg;
  const THREE = h.window.THREE, fr = new THREE.Frustum(), pm = new THREE.Matrix4(), framed = {}, tmp = new THREE.Vector3();
  function inView() {
    const cam = D.camera; cam.updateMatrixWorld(); pm.multiplyMatrices(cam.projectionMatrix, cam.matrixWorldInverse); fr.setFromProjectionMatrix(pm);
    let n = 0;
    for (const k of Object.keys(D.actors)) { const arr = Array.isArray(D.actors[k]) ? D.actors[k] : [D.actors[k]];
      for (const a of arr) { if (!a.root.visible) continue; a.root.updateMatrixWorld(true); for (const fy of [0.1, 0.5, 0.88]) { tmp.set(0, a.h * fy, 0).applyMatrix4(a.root.matrixWorld); if (fr.containsPoint(tmp)) { n++; break; } } } }
    return n;
  }
  h.step(301000, 30, () => {
    const s = Tr.state(); seen.add(s.shot);
    const f = framed[s.shot] || (framed[s.shot] = [0, 0, []]); f[1]++; if (inView() > 0) f[0]++; else if (f[2].length < 4) f[2].push(s.t.toFixed(1));
    if (!s.cam.every(Number.isFinite) || !Number.isFinite(s.fov)) { bad++; if (!firstBad) firstBad = s.t; }
    const g = D.ground(s.cam[0], s.cam[2]);
    if (s.cam[1] < g + 0.15) { under++; if (underAt.length < 6) underAt.push(s.t.toFixed(1) + '@' + s.shot); }
    for (const k of Object.keys(D.actors)) {
      const a = D.actors[k]; const arr = Array.isArray(a) ? a : [a];
      for (const x of arr) { const p = x.root.position; if (!(Number.isFinite(p.x) && Number.isFinite(p.y) && Number.isFinite(p.z))) { bad++; if (!firstBad) firstBad = s.t + ' ' + k; } }
    }
  });
  const EMPTY_OK = new Set(['cold open', 'flyover', 'portal opens']);
  const weak = Object.entries(framed).filter(([k, v]) => !EMPTY_OK.has(k) && v[0] / v[1] < 0.9).map(([k, v]) => k + ' ' + Math.round(v[0] / v[1] * 100) + '% [' + v[2].join(' ') + ']');
  check('every cast shot keeps a character in frame (≥90%)', weak.length === 0, weak.join(', '));
  const st = Tr.state();
  check('playhead reaches 5:00', st.t >= 299.99, 't=' + st.t.toFixed(2));
  check('every shot rendered', seen.size === shots.length, seen.size + '/' + shots.length);
  check('camera + cast finite on every frame', bad === 0, firstBad ? 'first at ' + firstBad : '');
  check('camera never below the dunes', under === 0, underAt.join(', '));
  check('zero runtime errors', st.errors === 0, h.logs.filter(noise).slice(0, 5).join(' | '));
  check('title + Enter App shown at the end', st.title && st.enter);
  const haptics = h.calls.filter(c => c[0] === 'haptic').length;
  check('impact haptics fired', haptics >= 10, 'n=' + haptics);
  // exit flow
  h.document.getElementById('enter').click();
  h.step(1000, 30);
  const done = h.calls.find(c => c[0] === 'done');
  check('Enter App → bridge.done("enter") + localStorage flag', !!done && done[1] === 'enter' && h.store.abs_trailer_watched === 'true');
}
// ---------------- trailer: random scrubbing
{
  const h = load('trailer/trailer.js', '?mode=replay', 'TrailerBridge');
  const Tr = h.window.Trailer; let bad = 0;
  for (let i = 0; i < 160; i++) { Tr.seek(Math.random() * 300); h.step(200, 30); const s = Tr.state(); if (!s.cam.every(Number.isFinite)) bad++; }
  Tr.seek(10); h.step(500, 30); Tr.skip(); h.step(100, 30);
  const s1 = Tr.state();
  check('scrub 160 random positions without NaN/errors', bad === 0 && s1.errors === 0, h.logs.filter(noise).slice(0, 3).join(' | '));
  check('skip jumps to next act', s1.t >= 60 && s1.t < 61, 't=' + s1.t.toFixed(2));
  h.document.getElementById('later').click(); h.step(1000, 30);
  const done = h.calls.find(c => c[0] === 'done');
  check('replay mode: close pill → done("close")', !!done && done[1] === 'close');
}
// ---------------- trailer: Watch Later on first launch
{
  const h = load('trailer/trailer.js', '', 'TrailerBridge');
  h.step(3000, 30);
  h.document.getElementById('later').click(); h.step(1000, 30);
  const done = h.calls.find(c => c[0] === 'done');
  check('Watch Later → done("later") + abs_trailer_watched', !!done && done[1] === 'later' && h.store.abs_trailer_watched === 'true');
}
if (require('fs').existsSync(require('path').join(__dirname, '../../app/src/main/assets/ar/ar.js'))) require('./ar-test')(load, check);
console.log(fail ? `\n${fail} FAILED` : '\nALL PASS');
process.exit(fail ? 1 : 0);
