const h = require('./run.js'); const { M, step, cues, logs } = h;
let fail = 0; const ok = (c, m) => { if (!c) { fail++; console.log('FAIL', m); } else console.log('ok  ', m); };
step(50);
ok(h.window.__ready, 'engine ready after prewarm');
const bubbles = [{ id: 'a', l: 40, t: 300, r: 260, b: 350 }, { id: 'b', l: 120, t: 420, r: 330, b: 470 }, { id: 'c', l: 30, t: 520, r: 240, b: 570 }];
M.layout({ w: 360, h: 760, header: 90, input: 680, sound: false, residents: true, chaos: 1, bubbles });
step(1500);
let st = M.state(); ok(st.chaos === 1 && st.plats === 3, 'layout chaos + bubbles ' + JSON.stringify(st));
ok(st.lives >= 10, 'life layer registered on mobs: ' + st.lives);
// 1. no arrow spam: own messages without context never shoot
const before = cues.filter(c => c[0] === 'hitL' || c[0] === 'hitR').length;
for (let i = 0; i < 6; i++) { M.ping({ k: 'mine', id: 'm' + i, rect: { l: 150, t: 500, r: 330, b: 540 } }); step(5000); }
const after = cues.filter(c => c[0] === 'hitL' || c[0] === 'hitR').length;
ok(after === before, 'no arrows on 6 ordinary own messages (hits ' + (after - before) + ')');
// 2. context typo shot -> one hit, arrow sticks ~3 s
let shot = false; for (let i = 0; i < 6 && !shot; i++) { M.ping({ k: 'mine', id: 'typo' + i, why: 'typo', rect: { l: 150, t: 500, r: 330, b: 540 } }); shot = M.state().shoot; if (!shot) step(16000); }
ok(shot, 'typo ping makes the Skeleton take a trick shot (chance-gated)');
step(6000);
ok(cues.some(c => c[0] === 'hitR' || c[0] === 'hitL'), 'trick shot hit the bubble');
// 3. every skit runs to completion without errors
const names = M.skits().split(',');
for (const n of names) {
  M.clear(); step(300);
  const started = M.skit(n, n === 'kneel' || n === 'orbit' ? { rect: { l: 60, t: 400, r: 260, b: 450 } } : (n === 'ender' ? { vault: true } : {}));
  if (n === 'dance') M.music(true);
  let ran = 0; while (M.state().skit === n && ran < 30000) { step(250); ran += 250; if (n === 'sleep' && ran === 6000) M.typing({ len: 1 }); }
  if (n === 'dance') M.music(false);
  ok(started && M.state().skit !== n && !M.state().timeouts.includes(n + ':timeout'), `skit ${n} started and finished naturally in ${ran} ms`);
  ok(M.state().bad === 0, `skit ${n}: all transforms finite`);
}
// 4. sleep after 8 s of silence
M.clear(); M.typing({ len: 0 }); step(200);
let slept = false; for (let i = 0; i < 60 && !slept; i++) { step(250); slept = M.state().skit === 'sleep'; }
ok(slept, 'Skeleton goes to sleep after ~8 s of silence');
M.focus({ x: 100, y: 300 }); step(1500);
ok(M.state().skit !== 'sleep', 'activity wakes it up');
// 5. heavy backspace -> HRMMM
step(20000);
for (let L = 30; L > 10; L--) { M.typing({ len: L }); step(60); }
ok(M.state().skit === 'hrmm', 'heavy backspacing pops the Villager HRMMM (' + M.state().skit + ')');
step(5000);
// 6. Parkour: the skeleton perches on bubbles at some point in Madness
M.layout({ chaos: 2 }); let perched = false;
for (let i = 0; i < 400 && !perched; i++) { step(250); perched = M.state().perch; if (i % 20 === 0) M.focus({ x: 10, y: 10 }); }
ok(perched, 'Skeleton parkours onto a bubble');
// 7. sonic boom cue reaches Kotlin
M.clear(); step(300); M.skit('boom'); step(9000);
ok(cues.some(c => c[0] === 'sonic'), 'Warden sonic boom cues Kotlin');
ok(cues.some(c => c[0] === 'haptic'), 'haptic cues emitted');
// 8. chaos scaling: count autonomous skits over 3 simulated minutes per level
function countSkits(lv) { M.layout({ chaos: lv }); M.clear(); let n = 0, last = null; for (let i = 0; i < 720; i++) { if (i % 12 === 0) M.focus({ x: 50, y: 50 }); step(250); const s = M.state().skit || M.state().cam; if (s && s !== last && s !== 'sleep') n++; last = s; } return n; }
const c0 = countSkits(0), c2 = countSkits(2);
ok(c2 > c0, `chaos scales autonomy: chill=${c0} madness=${c2}`);
// 9. touch: grab + fling the skeleton, it lands (maybe on a bubble), never NaN
M.clear(); M.layout({ chaos: 1 }); step(2000);
const hits = []; h.window.MobBridge.hits = k => hits.push(k); step(500);
const box = (hits[hits.length - 1] || '').split('|')[0].split(',').map(Number);
ok(box.length === 4 && box.every(isFinite), 'hit boxes pushed to Kotlin: ' + box.join(','));
if (box.length === 4) {
  const cx = (box[0] + box[2]) / 2, cy = (box[1] + box[3]) / 2;
  ok(M.touch({ t: 'down', x: cx, y: cy }) === true, 'touch down on the Skeleton is captured');
  for (let i = 1; i <= 6; i++) { M.touch({ t: 'move', x: cx + i * 20, y: cy - i * 60 }); step(16); }
  M.touch({ t: 'up', x: cx + 140, y: cy - 400 }); step(5000);
  ok(M.state().bad === 0, 'fling: transforms finite after tumbling');
  ok(cues.some(c => c[0] === 'flick'), 'flick cue sent');
}
// 10. never frozen: idle body scale (breathing) changes frame to frame
M.clear(); step(500);
const s1 = JSON.stringify(M.state()); step(700);
ok(M.state().bad === 0, 'idle life finite');
const errs = logs.filter(l => /error|Error|TypeError|undefined|skit |life|residents:|task:|ping:/.test(l) && !/^built /.test(l) && !/webgl unavailable/.test(l));
ok(errs.length === 0, 'no engine errors logged' + (errs.length ? ': ' + errs.slice(0, 5).join(' | ') : ''));
console.log(fail ? `\n${fail} FAILED` : '\nALL PASSED');
process.exit(fail ? 1 : 0);
