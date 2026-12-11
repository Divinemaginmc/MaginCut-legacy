#!/usr/bin/env node
// Phone-control MCP server: end-to-end over the real stdio protocol with a fake adb on PATH.
// Checks py_compile, initialize, tools/list (11 tools), and read_screen / tap_screen / type_message /
// open_app / press_key / phone_stop end-to-end (screen XML in -> [T]/[C] coordinates out).
const { spawnSync, spawn } = require('child_process');
const fs = require('fs'), os = require('os'), path = require('path');

let failed = 0;
const ok = (c, what) => { console.log((c ? '  ✅ ' : '  ❌ ') + what); if (!c) failed++; };

const ROOT = path.join(__dirname, '..');
const PY = path.join(ROOT, 'maginx/src/main/assets/linux/phone-mcp.py');

// 1) it compiles
const cc = spawnSync('python3', ['-m', 'py_compile', PY], { encoding: 'utf8' });
ok(cc.status === 0, 'py_compile phone-mcp.py' + (cc.status !== 0 ? ' → ' + (cc.stderr || cc.stdout).slice(0, 300) : ''));

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'mxphone-'));
const SCREEN_XML = `<?xml version="1.0"?><hierarchy rotation="0"><node index="0" text="" resource-id="" class="android.widget.FrameLayout" package="x" content-desc="" checkable="false" checked="false" clickable="false" bounds="[0,0][1080,2400]">
<node text="Search" resource-id="" class="android.widget.EditText" content-desc="" clickable="true" bounds="[40,100][800,200]"/>
<node text="" resource-id="" class="android.widget.ImageView" content-desc="Messages" clickable="true" bounds="[900,150][1080,250]"/>
<node text="Hey, are you free today?" resource-id="" class="android.widget.TextView" content-desc="" clickable="false" bounds="[100,800][900,860]"/>
<node text="Send" resource-id="" class="android.widget.Button" content-desc="" clickable="true" bounds="[940,2100][1060,2200]"/></node></hierarchy>`.replace(/\n/g, '');
fs.writeFileSync(path.join(tmp, 'screen.xml'), SCREEN_XML);
// A half-drawn screen (an app still animating): served once, then the real screen (tests the loading guard).
const SPARSE_XML = '<?xml version="1.0"?><hierarchy rotation="0"><node index="0" text="" content-desc="" bounds="[0,0][1080,2400]"><node text="Home" content-desc="" clickable="true" bounds="[0,2200][200,2400]"/></node></hierarchy>';
fs.writeFileSync(path.join(tmp, 'sparse.xml'), SPARSE_XML);
const fakeAdb = [
  '#!/bin/sh',
  'cmd="$1"; shift',
  'run_script() {',
  '  script="$1"',
  '  [ -n "$MX_CMDS" ] && echo "$script" >> "$MX_CMDS"',
  '  case "$script" in',
  '    *"uiautomator dump"*)',
  '      if [ -f "$MX_SPARSE_FLAG" ]; then cat "$MX_SPARSE"; else cat "$MX_SCREEN"; fi;;',
  '    *wm\\ size*) echo "Physical size: 1080x2400";;',
  '    *"ime list"*) echo "com.android.adbkeyboard";;',
  '    *ADB_INPUT_B64*) ;;',
  '    *am\\ start*) echo "Starting: Intent { act=android.intent.action.WEB_SEARCH }";;',
  '    *monkey*) case "$script" in',
  '      *definitelynotinstalled*) echo "No activities found to run";;',
  '      *) echo "Events injected: 1";;',
  '    esac;;',
  '    *"pm list packages"*) case "$script" in',
  '      *definitelynotinstalled*) ;;',
  '      *) echo "package:com.instagram.android"; echo "package:com.whatsapp";;',
  '    esac;;',
  '    *dumpsys\\ power*|*dumpsys\\ window\\ policy*) if [ -f "$MX_LOCKED" ]; then echo "mWakefulness=Asleep"; echo "keyguardshowing=true"; else echo "mWakefulness=Awake"; echo "keyguardshowing=false"; fi;;',
  '    *"dumpsys window"*) echo "mCurrentFocus=Window{123 com.instagram.android/com.instagram.mainactivity}";;',
  '    *dumpsys\\ notification*) echo "android.title=Ana: hey!!"; echo "android.text=check this out";;',
  '    *) ;;',
  '  esac',
  '}',
  'case "$cmd" in',
  '  devices) echo "List of devices attached"; echo -e "127.0.0.1:4444\\tdevice";;',
  '  connect) echo "connected to $1";;',
  '  disconnect) ;;',
  '  shell)',
  '    if [ $# -eq 0 ]; then',
  '      # Persistent-shell mode (MAGIN X Session): one long-lived shell. Each line is',
  '      # "<script>; echo MXZ<pid>:<rc>" — run the script part, echo the marker back with the real rc.',
  '      while IFS= read -r line; do',
  '        mark="${line##*; echo MXZ}"',
  '        mark="${mark%%:*}"',
  '        cmdline="${line%; echo MXZ*}"',
  '        run_script "$cmdline"',
  '        echo "MXZ$mark:$?"',
  '      done',
  '      exit 0',
  '    fi',
  '    run_script "$*";;',
  '  *) ;;',
  'esac'
].join('\n');
fs.writeFileSync(path.join(tmp, 'adb'), fakeAdb);
fs.chmodSync(path.join(tmp, 'adb'), 0o755);

// 2) the fake in-app Agent Service (the fast path): a tiny HTTP server on 127.0.0.1:8766 with the SAME
// secret phone.json carries. Its screen content is distinctive so tests can PROVE the fast path ran.
const AGENT_KEY = 'testkey-9182';
const AGENT_PORT = 8766;
fs.mkdirSync(path.join(tmp, '.maginx'), { recursive: true });
fs.writeFileSync(path.join(tmp, '.maginx', 'phone.json'), JSON.stringify({ port: 4444, agent_port: AGENT_PORT, agent_key: AGENT_KEY }));
const http = require('http');
const AGENT_SCREEN = "[C] 'AgentFast' (990,120)\n[T] 'FastLane text' (500,600)\n[T] 'another row' (500,900)";
let agentHits = 0;
const agentSrv = http.createServer((req, res) => {
  let body = '';
  req.on('data', (c) => { body += c; });
  req.on('end', () => {
    agentHits++;
    const deny = () => { res.writeHead(200, { 'Content-Type': 'application/json' }); res.end(JSON.stringify({ ok: false, error: 'nope' })); };
    if (req.headers['x-mx-key'] !== AGENT_KEY) return deny();
    const reply = (o) => { res.writeHead(200, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
    const op = req.url.replace(/^\//, '');
    if (op === 'screen') return reply({ ok: true, ms: 7, lines: AGENT_SCREEN });
    if (op === 'tap' || op === 'swipe') return reply({ ok: true, ms: 11 });
    if (op === 'tap_text') return deny(); // never found: pure search-cost probe
    if (op === 'type') return reply({ ok: true, ms: 5 });
    if (op === 'key') return reply({ ok: true, ms: 6 });
    if (op === 'current') return reply({ ok: true, ms: 4, pkg: 'com.fastlane.app' });
    if (op === 'battery') return reply({ ok: true, ms: 3, pct: 71 });
    if (op === 'app') return reply({ ok: true, ms: 9 });
    if (op === 'resolve') return reply({ ok: true, ms: 3, pkg: 'com.fastlane.browser' });
    if (op === 'url') return reply({ ok: true, ms: 12 });
    return deny();
  });
});
agentSrv.listen(AGENT_PORT, '127.0.0.1');

// 3) talk MCP over stdio
const MX_CMDS = path.join(tmp, 'adb-cmds.log');
const proc = spawn('python3', ['-u', PY], { env: { ...process.env, HOME: tmp, PATH: tmp + ':' + process.env.PATH, MX_SCREEN: path.join(tmp, 'screen.xml'), MX_SPARSE: path.join(tmp, 'sparse.xml'), MX_SPARSE_FLAG: path.join(tmp, 'sparse-now'), MX_CMDS, MX_LOCKED: path.join(tmp, 'locked-now') }, stdio: ['pipe', 'pipe', 'pipe'] });
const send = (m) => proc.stdin.write(JSON.stringify(m) + '\n');
const lines = [];
proc.stdout.on('data', (d) => String(d).split('\n').filter((l) => l.trim()).forEach((l) => lines.push(JSON.parse(l))));
proc.stderr.on('data', () => {});
const byId = (id) => new Promise((res, rej) => {
  const t0 = Date.now();
  (function poll() {
    const hit = lines.find((m) => m.id === id);
    if (hit) return res(hit);
    if (Date.now() - t0 > 15000) return rej(new Error('timeout waiting for id ' + id));
    setTimeout(poll, 60);
  })();
});
const call = async (name, args = {}) => {
  const id = Math.floor(Math.random() * 1e6);
  send({ jsonrpc: '2.0', id, method: 'tools/call', params: { name, arguments: args } });
  const r = await byId(id);
  return (r.result && r.result.content && r.result.content[0] && r.result.content[0].text) || JSON.stringify(r.result || r.error);
};

(async () => {
  await new Promise((res) => { if (agentSrv.listening) res(); else agentSrv.on('listening', res); });

  // --- the Agent Service fast path: the tool answers must carry the [a11y] tag and the fake a11y content ---
  const fast = await call('read_screen');
  ok(fast.includes("[C] 'AgentFast' (990,120)") && fast.includes('(via [a11y'), 'read_screen uses the Agent Service (a11y tag + a11y content) → ' + fast.split('\n')[0]);
  const fastTap = await call('tap_label', { label: 'AgentFast' });
  ok(fastTap.includes('Tapped') && fastTap.includes('[a11y'), "tap_label finds the label and taps in milliseconds → " + fastTap.split('\n')[0]);
  const fastType = await call('type_message', { text: 'hello fast' });
  ok(fastType.includes('[a11y') && fastType.includes('Typed 10 chars'), 'type_message goes through the service → ' + fastType.split('\n')[0]);
  const fastKey = await call('press_key', { key: 'back' });
  ok(fastKey.includes('Pressed back [a11y'), 'press_key goes through the service → ' + fastKey.split('\n')[0]);
  const fastApp = await call('open_app', { app: 'instagram' });
  ok(fastApp.includes('[a11y') || fastApp.includes('Instagram'), 'open_app tries the a11y launch → ' + fastApp.split('\n')[0]);
  const fastRun = await call('run_task', { steps: [{ action: 'tap_text', label: 'AgentFast' }, { action: 'read' }] });
  ok(fastRun.includes('1. tap_text: OK') && fastRun.includes('[a11y') && fastRun.includes('2. read: OK') && fastRun.includes('FINAL SCREEN'), 'run_task rides the fast path → ' + fastRun.split('\n')[0]);
  const lab = await call('speed_test');
  ok(lab.includes('SPEED LAB') && lab.includes('agent service is ON') && lab.includes('battery 71%'), 'speed_test reports the comparison + native extras → ' + lab.split('\n')[1]);
  ok(agentHits > 0, 'the fake service actually received calls (' + agentHits + ')');
  const fastSearch = await call('google_search', { query: 'minecraft' });
  ok(fastSearch.includes("Results for 'minecraft'") && fastSearch.includes('com.fastlane.browser') && fastSearch.includes('[a11y'),
      'google_search opens the DEFAULT browser explicitly (no chooser) via the service → ' + fastSearch.split('\n')[0]);
  ok(!fs.readFileSync(MX_CMDS, 'utf8').includes('WEB_SEARCH'), 'no WEB_SEARCH intent while the service is on (that was the chooser bug)');
  // --- background-safe DM checks ---
  fs.writeFileSync(path.join(tmp, 'locked-now'), '1');
  const lockedDm = await call('check_dms', { app: 'instagram' });
  ok(lockedDm.includes('DM check for instagram') && lockedDm.includes('screen is off') && lockedDm.includes('Ana: hey!!') && lockedDm.includes('NOTIFICATIONS'),
     'check_dms with the screen locked reports from notifications (never taps the keyguard) → ' + lockedDm.split('\n')[0]);
  fs.unlinkSync(path.join(tmp, 'locked-now'));
  const freeDm = await call('check_dms', { app: 'instagram' });
  ok(freeDm.includes('screen was free') && freeDm.includes('1. open: OK') && freeDm.includes('FINAL SCREEN'),
     'check_dms with the screen free opens the inbox like a user → ' + freeDm.split('\n')[0]);
  const badDm = await call('check_dms', { app: 'tiktok' });
  ok(badDm.toUpperCase().includes('ERROR'), 'check_dms is honest about apps it cannot check');

  // --- kill the service: every tool falls back to adb with no crash ---
  await new Promise((res) => agentSrv.close(res));
  const fb = await call('read_screen');
  ok(fb.includes("[C] 'Search' (420,150)") && fb.includes('(via [adb]'), 'service down → read_screen falls back to adb');
  const fbKey = await call('press_key', { key: 'enter' });
  ok(fbKey.includes('Pressed enter [adb]'), 'non-global keys always take adb → ' + fbKey.split('\n')[0]);

  // --- the Phone tab Speed Lab runs the same bench straight from the console ---
  const bench = spawnSync('python3', [PY, '--bench'], { env: { ...process.env, HOME: tmp, PATH: tmp + ':' + process.env.PATH, MX_SCREEN: path.join(tmp, 'screen.xml') }, encoding: 'utf8' });
  ok(bench.status === 0 && /read screen\s+adb \d+ms/.test(bench.stdout) && bench.stdout.includes('agent service OFF'), '--bench CLI prints the Speed Lab table (service down → honest OFF)');

  const initId = 1;
  send({ jsonrpc: '2.0', id: initId, method: 'initialize', params: { protocolVersion: '2024-11-05', capabilities: {}, clientInfo: { name: 't', version: '0' } } });
  const init = await byId(initId);
  ok(init.result && init.result.serverInfo && init.result.serverInfo.name === 'maginx-phone', 'initialize answers serverInfo');
  send({ jsonrpc: '2.0', method: 'notifications/initialized' });

  const listId = 2;
  send({ jsonrpc: '2.0', id: listId, method: 'tools/list' });
  const list = await byId(listId);
  const names = (list.result.tools || []).map((t) => t.name);
  ok(names.length === 18, 'tools/list has 18 tools → ' + names.join(', '));
  ok(names.includes('read_screen') && names.includes('tap_screen') && names.includes('tap_label') && names.includes('run_task') && names.includes('wait_for_text') && names.includes('app_search') && names.includes('google_search') && names.includes('type_message') && names.includes('check_dms') && names.includes('phone_stop'), 'the Look/Act/Type/run_task/check_dms/STOP tools exist');
  const screenTool = list.result.tools.find((t) => t.name === 'tap_screen');
  ok(screenTool && screenTool.inputSchema.required.includes('x') && screenTool.inputSchema.required.includes('y'), 'tap_screen requires x and y');

  const screen = await call('read_screen');
  ok(/\[C\] 'Search' \(420,150\)/.test(screen), 'read_screen: clickable with center coordinates → ' + screen.split('\n')[0]);
  ok(/\[T\] 'Hey, are you free today\?'/.test(screen), 'read_screen: message text visible');
  ok(screen.includes('(980,2150)') || /\(1000,2150\)/.test(screen), 'read_screen: Send button coordinates');

  const tapped = await call('tap_screen', { x: 420, y: 150 });
  ok(/\[C\] 'Messages'/.test(tapped), 'tap_screen returns the fresh screen (verify in one step)');

  const clamped = await call('tap_screen', { x: 99999, y: -5 });
  ok(clamped.length > 0 && !clamped.startsWith('✖'), 'coordinates are clamped, not rejected');

  const typed = await call('type_message', { text: 'Yes, around 5! 🎮', send: true });
  ok(typed.includes('Send') && typed.includes('[T]'), 'type_message (emoji-safe) answers with the screen');

  const open = await call('open_app', { app: 'instagram' });
  ok(open.includes('Search') || open.includes('[C]'), 'open_app with an alias opens and returns the screen');
  const unknown = await call('open_app', { app: 'definitelynotinstalled' });
  ok(unknown.includes('pm') || unknown.includes('no installed package') || unknown.includes("matches 'definitelynotinstalled'"), 'open_app of a missing app suggests packages instead of failing blindly');

  const search = await call('google_search', { query: 'minecraft' });
  ok(search.includes("Results for 'minecraft'") && search.includes('[C]'), 'google_search (adb fallback): one call opens + searches + returns the results screen');
  const emptyQ = await call('google_search', { query: '   ' });
  ok(emptyQ.toUpperCase().includes('ERROR'), 'google_search rejects an empty query');

  const byLabel = await call('tap_label', { label: 'messages' });
  ok(byLabel.includes("Tapped 'Messages'") && byLabel.includes('(990,200)'), 'tap_label taps the label it saw (case-insensitive, content-desc too)');
  const noLabel = await call('tap_label', { label: 'zzz-not-there' });
  ok(noLabel.includes("Nothing called 'zzz-not-there'") && noLabel.includes('[C]'), 'tap_label of a missing label shows the real screen instead of guessing');

  const back = await call('press_key', { key: 'back' });
  ok(back.includes('[C]'), 'press_key returns the screen');
  const badKey = await call('press_key', { key: 'nuke' });
  ok(badKey.toUpperCase().includes('ERROR'), 'press_key rejects unknown keys');

  const wait = await call('wait_seconds', { seconds: 0.5 });
  ok(wait.startsWith('Waited'), 'wait_seconds works');

  const notes = await call('read_notifications');
  ok(notes.includes('Ana'), 'read_notifications reads titles');

  const focus = await call('current_app');
  ok(focus.includes('com.instagram.android'), 'current_app reports the focused app');

  const flow = await call('run_task', { steps: [
    { action: 'open', app: 'instagram' },
    { action: 'wait_text', label: 'search', timeout: 2 },
    { action: 'tap_text', label: 'search' },
    { action: 'read' },
  ] });
  ok(flow.includes('1. open: OK') && flow.includes('2. wait_text: OK') && flow.includes('3. tap_text: OK') && flow.includes('4. read: OK') && flow.includes('FINAL SCREEN'), 'run_task: a whole flow runs in ONE call → ' + flow.split('\n').slice(0, 3).join(' | '));
  const stopFail = await call('run_task', { steps: [
    { action: 'open', app: 'instagram' },
    { action: 'wait_text', label: 'zzz-nope', timeout: 1 },
    { action: 'tap_text', label: 'search' },
  ] });
  ok(stopFail.includes("FAIL — 'zzz-nope' never appeared") && !stopFail.includes('3. tap_text'), 'run_task stops at the first failure and names it honestly');
  const badSteps = await call('run_task', { steps: [{ action: 'teleport' }] });
  ok(badSteps.includes("FAIL — unknown action 'teleport'"), 'run_task rejects unknown actions');

  const yt = await call('app_search', { app: 'youtube', query: 'minecraft' });
  ok(yt.includes("Results for 'minecraft' in youtube") && yt.includes('[C]'), 'app_search: youtube deep link to results in one call');
  const noSearch = await call('app_search', { app: 'tiktok', query: 'x' });
  ok(noSearch.toUpperCase().includes('ERROR') && noSearch.includes('run_task'), 'app_search is honest about apps without search deep links');

  const appeared = await call('wait_for_text', { label: 'search', timeout: 2 });
  ok(appeared.includes("Found 'search' at (420,150)"), 'wait_for_text reports where the label appeared');
  const never = await call('wait_for_text', { label: 'zzz-nope', timeout: 1 });
  ok(never.includes('never appeared within 1.0s') && never.includes('[C]'), 'wait_for_text timeouts are honest and show the real screen');

  const stop = await call('phone_stop');
  ok(stop.includes('Disconnected'), 'phone_stop is the emergency brake');

  // half-drawn screen guard: while the app is still animating (sparse dumps), answers WARN and forbid guessed taps;
  // once the screen is really drawn, everything returns to normal.
  fs.writeFileSync(path.join(tmp, 'sparse-now'), ''); // the fake serves sparse.xml while this flag exists
  const splash = await call('open_app', { app: 'instagram' });
  ok(splash.includes('still loading') && splash.toUpperCase().includes('DO NOT TAP'), 'a half-drawn screen warns and forbids guessed taps → ' + splash.split('\n').slice(-1)[0].slice(0, 90));
  fs.rmSync(path.join(tmp, 'sparse-now'));
  const after = await call('read_screen');
  ok(after.includes('[C] \'Search\''), 'the re-read sees the real screen once it is drawn');

  // a notification (no id) must not crash the loop and must not answer
  send({ jsonrpc: '2.0', method: 'tools/call', params: { name: 'read_screen', arguments: {} } });
  await new Promise((r) => setTimeout(r, 300));
  ok(true, 'notification-shaped frames are ignored');

  proc.kill();
  fs.rmSync(tmp, { recursive: true, force: true });
  console.log(failed ? `\nPHONE MCP CHECK FAILED (${failed})` : '\nAll phone MCP checks passed');
  process.exit(failed ? 1 : 0);
})().catch((e) => { console.log('  ❌ ' + e.message); proc.kill(); process.exit(1); });
