#!/usr/bin/env node
'use strict';
/*
 * Termux paste mode (Google Play Termux, no RUN_COMMAND) end to end on this machine: serves apps-site/api/linux.js
 * locally, runs the exact line MAGIN X shows (curl … | bash -s <secret> <base>) with a temporary HOME, and checks that
 * the bridge answers with the key, the shell start files are hooked once, autostart brings a stopped bridge back,
 * running the line again is safe, and a bad line is refused. Node is already installed here, so `pkg` never runs.
 * Run: node tools/linux_termux_paste_test.js
 */
const http = require('http');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { execSync, spawn } = require('child_process');
const api = require('../apps-site/api/linux.js');

let failures = 0;
const ok = (c, what) => { console.log((c ? '  ✅ ' : '  ❌ ') + what); if (!c) failures++; };
const SECRET = 'ab'.repeat(24);
const HOME = fs.mkdtempSync(path.join(os.tmpdir(), 'mxtermux-'));
const pk = (pat, sig) => { try { execSync(`pkill ${sig || ''} -f '${pat}'`); } catch (_) { /* none running */ } };
const WD = 'mxtermux-.*[.]maginx/watchdog[.]sh';
const BR = '^node .*mxtermux-.*mx-bridge[.]js';
const kill = () => { pk(WD); pk(BR); };   // watchdog first, or it restarts the bridge
const count = (pat) => { try { return execSync(`pgrep -f '${pat}'`).toString().trim().split('\n').filter(Boolean).length; } catch (_) { return 0; } };
const waitUp = async (n) => { for (let i = 0; i < n; i++) { if ((await get('http://127.0.0.1:8765/')).code === 200) return true; await sleep(300); } return false; };
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function get(url, headers) {
  return new Promise((resolve) => {
    const req = http.get(url, { headers: headers || {} }, (res) => {
      let b = ''; res.on('data', (d) => (b += d)); res.on('end', () => resolve({ code: res.statusCode, body: b }));
    });
    req.on('error', () => resolve({ code: 0, body: '' }));
    req.setTimeout(3000, () => { req.destroy(); resolve({ code: 0, body: '' }); });
  });
}

function paste(secret, base) {
  // The line LinuxController.pasteLine() builds, pointed at the local server.
  const line = `curl -fsSL '${base}termux-paste.sh' | bash -s ${secret} '${base}'`;
  return sh(line, 90000);
}

/** Runs a bash line without blocking this process (it also serves the API that curl downloads from). */
function sh(line, timeout) {
  return new Promise((resolve) => {
    const c = spawn('bash', ['-c', line], { env: Object.assign({}, process.env, { HOME }) });
    let stdout = '', stderr = '';
    c.stdout.on('data', (d) => (stdout += d)); c.stderr.on('data', (d) => (stderr += d));
    const t = setTimeout(() => c.kill('SIGKILL'), timeout);
    c.on('close', (status) => { clearTimeout(t); resolve({ status, stdout, stderr }); });
  });
}

(async () => {
  const srv = http.createServer((req, res) => api(req, res)).listen(0, '127.0.0.1');
  await new Promise((r) => srv.once('listening', r));
  const base = `http://127.0.0.1:${srv.address().port}/api/linux?get=`;
  try {
    console.log('API serves the public files only');
    const script = await get(base + 'termux-paste.sh');
    ok(script.code === 200 && script.body.startsWith('# MAGIN X'), 'GET ?get=termux-paste.sh → the script');
    const br = await get(base + 'mx-bridge.js');
    const wd = await get(base + 'watchdog.sh');
    ok(wd.code === 200 && wd.body === fs.readFileSync(path.join(__dirname, '..', 'maginx/src/main/assets/linux/watchdog.sh'), 'utf8'), 'GET ?get=watchdog.sh → byte-identical to the app copy');
    ok(br.code === 200 && br.body === fs.readFileSync(path.join(__dirname, '..', 'maginx/src/main/assets/linux/mx-bridge.js'), 'utf8'), 'GET ?get=mx-bridge.js → byte-identical to the app copy');
    ok((await get(base + '../api/linux.js')).code === 404 && (await get(base + 'package.json')).code === 404, 'other names → 404 (no path tricks)');
    ok(JSON.parse((await get(base.replace('?get=', ''))).body).ok === true, 'plain GET is still the health check');

    let h;
    console.log('Paste line (first time)');
    kill();
    let r = await paste(SECRET, base);
    ok(r.status === 0 && /Done ✓/.test(r.stdout), 'setup prints Done ✓ (exit ' + r.status + ')' + (r.status ? '\n' + r.stdout + r.stderr : ''));
    const conf = (() => { try { return JSON.parse(fs.readFileSync(path.join(HOME, '.maginx/bridge.json'), 'utf8')); } catch (_) { return {}; } })();
    ok(conf.secret === SECRET && conf.host === '127.0.0.1' && conf.port === 8765, 'bridge.json: key, 127.0.0.1, port 8765');
    ok((fs.statSync(path.join(HOME, '.maginx/bridge.json')).mode & 0o077) === 0, 'bridge.json is private (600)');
    h = await get('http://127.0.0.1:8765/health', { Authorization: 'Bearer ' + SECRET });
    ok(h.code === 200 && JSON.parse(h.body).ok === true, 'bridge answers /health with the key');
    ok((await get('http://127.0.0.1:8765/health', { Authorization: 'Bearer wrong' + SECRET })).code === 401, 'wrong key → 401');
    const hooks = (f) => (fs.existsSync(path.join(HOME, f)) ? fs.readFileSync(path.join(HOME, f), 'utf8').split('# MAGIN X').length - 1 : 0);
    ok(hooks('.bashrc') === 1 && hooks('.profile') === 1, '~/.bashrc and ~/.profile hooked once');
    ok(!fs.existsSync(path.join(HOME, '.bash_profile')), 'no ~/.bash_profile created (it would hide ~/.profile)');
    ok(count(WD) === 1 && count(BR) === 1, 'one watchdog, one bridge');

    console.log('Watchdog (Android kills the bridge with signal 9; Termux itself stays open)');
    pk(BR, '-9');
    await sleep(400);
    ok(await waitUp(20), 'bridge is back by itself within a few seconds');
    const logText = fs.readFileSync(path.join(HOME, '.maginx/bridge.log'), 'utf8');
    ok(/\[mx-watchdog\] bridge stopped: killed by Android \(signal 9\)/.test(logText), 'bridge.log says it was killed by Android (signal 9)');
    ok(/stopped with exit code|listening on/.test(logText), 'bridge.log has the bridge\'s own start/stop lines');
    ok(count(WD) === 1 && count(BR) === 1, 'still one watchdog, one bridge');
    h = await get('http://127.0.0.1:8765/health', { Authorization: 'Bearer ' + SECRET });
    ok(h.code === 200 && JSON.parse(h.body).bridge === '1.1.0', 'restarted bridge answers with the key (v1.1.0)');

    console.log('Autostart (a new Termux session after Android killed everything, watchdog too)');
    kill(); await sleep(500);
    ok((await get('http://127.0.0.1:8765/')).code === 0, 'bridge stopped');
    const s = await sh('. "$HOME/.bashrc"', 20000);
    ok(/Linux bridge started/.test(s.stdout), 'opening a shell starts it and says so');
    let up = false;
    for (let i = 0; i < 20 && !up; i++) { await sleep(300); up = (await get('http://127.0.0.1:8765/')).code === 200; }
    ok(up, 'bridge is back');
    const s2 = await sh('. "$HOME/.bashrc"', 20000);
    ok(!/started/.test(s2.stdout), 'another shell while it runs → no second bridge');
    ok(count(WD) === 1 && count(BR) === 1, 'one watchdog, one bridge after autostart');

    console.log('Paste again (update) and bad lines');
    fs.writeFileSync(path.join(HOME, '.bash_profile'), '# user file\n');
    r = await paste(SECRET, base);
    ok(r.status === 0 && /Done ✓/.test(r.stdout), 'second paste works');
    ok(hooks('.bashrc') === 1 && hooks('.profile') === 1 && hooks('.bash_profile') === 1, 'still one hook per file (+ existing ~/.bash_profile)');
    h = await get('http://127.0.0.1:8765/health', { Authorization: 'Bearer ' + SECRET });
    ok(h.code === 200, 'bridge answers after the update');
    await sleep(2500);
    ok(count(WD) === 1 && count(BR) === 1, 'the update replaced the old watchdog (still exactly one of each)');
    for (const bad of ['', 'abc', 'ZZ'.repeat(20), 'ab'.repeat(20) + 'g']) {
      const b = await paste(bad, base);
      ok(b.status !== 0 && /incomplete/.test(b.stdout), `bad key ${JSON.stringify(bad.slice(0, 12))} refused`);
    }

    console.log('GitHub / F-Droid Termux scripts (what MAGIN X sends through RUN_COMMAND)');
    kill(); await sleep(300);
    const A = path.join(__dirname, '..', 'maginx/src/main/assets/linux');
    const b64 = (f) => fs.readFileSync(path.join(A, f)).toString('base64');
    const conf2 = JSON.stringify({ port: 8765, host: '127.0.0.1', secret: SECRET, root: HOME + '/maginx' });
    fs.rmSync(path.join(HOME, '.maginx/watchdog.sh'), { force: true });
    const st = await new Promise((resolve) => {
      const c = spawn('bash', ['-c', fs.readFileSync(path.join(A, 'termux-setup.sh'), 'utf8'), 'mx', b64('mx-bridge.js'), conf2, b64('watchdog.sh')], { env: Object.assign({}, process.env, { HOME }) });
      let out = ''; c.stdout.on('data', (d) => (out += d)); c.on('close', (code) => resolve({ code, out }));
    });
    ok(st.code === 0 && /MX_OK/.test(st.out), 'termux-setup.sh → MX_OK');
    ok(fs.readFileSync(path.join(HOME, '.maginx/watchdog.sh'), 'utf8') === fs.readFileSync(path.join(A, 'watchdog.sh'), 'utf8'), 'setup wrote the watchdog ($3)');
    const starter = spawn('bash', ['-c', fs.readFileSync(path.join(A, 'termux-start.sh'), 'utf8'), 'mx'], { env: Object.assign({}, process.env, { HOME }), stdio: 'ignore', detached: true });
    ok(await waitUp(30), 'termux-start.sh starts the bridge');
    ok(count(WD) === 1, 'it runs the watchdog');
    pk(BR, '-9'); await sleep(400);
    ok(await waitUp(20), 'killed bridge comes back (GitHub Termux too)');
    try { process.kill(-starter.pid, 'SIGKILL'); } catch (_) { /* gone */ }
  } finally {
    kill();
    srv.close();
    fs.rmSync(HOME, { recursive: true, force: true });
  }
  console.log(failures ? `\n${failures} FAILED` : '\nAll Termux paste-mode checks passed');
  process.exit(failures ? 1 : 0);
})();
