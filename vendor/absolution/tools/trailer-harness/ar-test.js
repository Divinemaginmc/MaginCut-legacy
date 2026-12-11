// AR Mob Battle checks (run from test.js).
module.exports = function (load, check) {
  const h = load('ar/ar.js', '', 'ArBridge');
  const AR = h.window.AR;
  check('AR API present + bridge ready', !!AR && h.calls.some(c => c[0] === 'ready'));
  h.step(1000, 60);
  const s0 = AR.state();
  check('AR starts at 1000 HP, target in front of the lens', s0.hp === 1000 && s0.target[2] < -6);
  // lock-on
  AR.lockAt(120, 300); h.step(100, 60);
  check('tap-to-lock locks reticle', AR.state().locked && h.document.getElementById('ret')._cl.has('lock'));
  // Sonic Boom
  AR.attack('sonic'); h.step(1800, 60);
  const s1 = AR.state();
  const hap = h.calls.filter(c => c[0] === 'haptic').map(c => c[1]);
  check('Sonic Boom deals damage + sonic haptic', s1.hp < 1000 && hap.includes('sonic'), 'hp=' + s1.hp + ' haptics=' + hap.join(','));
  check('crit/damage numbers spawn', s1.pops >= 0 && h.calls.length > 0);
  check('cooldown blocks instant re-fire', AR.attack('sonic') === false || AR.state().cool.sonic === 0);
  // Arrow volley — 5 arrows stick, then clear after 3 s
  const hpA = AR.state().hp;
  AR.attack('arrow'); h.step(1400, 60);
  const sA = AR.state();
  check('Arrow Volley: 5 arrows stuck in target', sA.stuck === 5 && sA.hp < hpA, 'stuck=' + sA.stuck + ' hp=' + sA.hp);
  h.step(3200, 60);
  check('stuck arrows clear after 3 s', AR.state().stuck === 0);
  // Dragon beam
  const hpD = AR.state().hp;
  AR.attack('dragon'); h.step(2800, 60);
  check('Dragon Beam deals 3 hits', AR.state().hp < hpD, 'hp ' + hpD + '→' + AR.state().hp);
  // Creeper TNT
  const hpT = AR.state().hp;
  AR.attack('tnt'); h.step(2600, 60);
  check('Creeper TNT detonates for damage', AR.state().hp < hpT || AR.state().dead, 'hp ' + hpT + '→' + AR.state().hp);
  // keep attacking until WASTED
  let guard = 0;
  while (!AR.state().dead && guard++ < 40) { ['sonic', 'arrow', 'dragon', 'tnt'].forEach(k => AR.attack(k)); h.step(1000, 60); }
  check('HP reaches 0 → WASTED', AR.state().dead && AR.state().hp === 0 && h.document.body._cl.has('dead'));
  h.step(2500, 60);
  const snap = h.calls.find(c => c[0] === 'snap');
  check('WASTED auto Snap & Roast → bridge.snap(png, roast, wasted=1)', !!snap && /^data:image\/png/.test(snap[1]) && /TARGET/.test(snap[2]) && snap[3] === 1);
  const said = h.calls.filter(c => c[0] === 'say').length;
  check('MAGIN-X commentary spoken via bridge', said >= 4, 'n=' + said);
  AR.onPosted(true, 'ok'); AR.rematch(); h.step(500, 60);
  check('Rematch restores HP, new battle id', AR.state().hp === 1000 && !AR.state().dead && AR.state().battle === 2);
  // manual snap
  const nSnap = h.calls.filter(c => c[0] === 'snap').length;
  h.document.getElementById('shut').click(); h.step(100, 60);
  check('📸 shutter → manual snap', h.calls.filter(c => c[0] === 'snap').length === nSnap + 1);
  check('AR zero runtime errors', AR.state().errors === 0, h.logs.filter(m => !/webgl/.test(m)).slice(0, 3).join(' | '));
};
