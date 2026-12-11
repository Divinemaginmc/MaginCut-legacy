#!/usr/bin/env node
'use strict';
/*
 * apps-site/api/linux.js offline: a fake Vercel Sandbox that runs the REAL mx-bridge.js on this machine, and a fake
 * Supabase that mimics mx_linux_begin/started/end/status. Checks start → real command → reuse → stop, quota refusals,
 * the owner kill switch, and that a failed start never leaves a sandbox running.
 * Run: node tools/linux_cloud_api_test.js
 */
const { spawn } = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');
const api = require('../apps-site/api/linux.js');

let failures = 0;
const ok = (c, what) => { console.log((c ? '  ✅ ' : '  ❌ ') + what); if (!c) failures++; };
const INSTALL = '0123456789abcdef-0042';

// ---- fake Vercel Sandbox: files go to a temp dir, `node mx-bridge.js` really runs, domain(p) = http://127.0.0.1:<mapped>
const sandboxes = new Map();
let createFails = null;
let bridgeBroken = false;
class FakeSandbox {
  static async create(opts) {
    if (createFails) throw new Error(createFails);
    const s = new FakeSandbox(opts);
    sandboxes.set(s.name, s);
    return s;
  }
  static async get({ name }) { const s = sandboxes.get(name); if (!s) throw new Error('not found'); return s; }
  constructor(opts) {
    this.opts = opts;
    this.name = 'sbx_' + Math.random().toString(36).slice(2, 10);
    this.dir = fs.mkdtempSync(path.join(os.tmpdir(), 'mxsbx-'));
    this.ports = {};
    for (const p of opts.ports) this.ports[p] = 19000 + Math.floor(Math.random() * 900);
    this.stopped = false;
  }
  domain(p) { if (!this.ports[p]) throw new Error('port not exposed'); return 'http://127.0.0.1:' + this.ports[p]; }
  map(p) { return path.join(this.dir, p.replace(/^\/vercel\/sandbox\//, '')); }
  async writeFiles(files) {
    for (const f of files) { fs.mkdirSync(path.dirname(this.map(f.path)), { recursive: true }); fs.writeFileSync(this.map(f.path), f.content); }
  }
  async runCommand(o) {
    const conf = this.map(o.env.MX_CONF);
    const c = JSON.parse(fs.readFileSync(conf, 'utf8'));
    c.root = this.map(c.root);
    fs.writeFileSync(conf, JSON.stringify(c));
    if (bridgeBroken) return {};
    this.child = spawn(process.execPath, [this.map(o.args[0])], { env: Object.assign({}, process.env, { MX_CONF: conf, MX_PORT: String(this.ports[8765]) }), stdio: 'ignore' });
    return {};
  }
  async stop() { this.stopped = true; if (this.child) this.child.kill(); }
}

// ---- fake Supabase
const db = { cloud: true, left: 30, sessions: [], ownerKey: 'owner-key' };
const API = 'k'.repeat(40);
async function rpc(fn, a) {
  if (['mx_linux_begin', 'mx_linux_started', 'mx_linux_end'].includes(fn) && a.p_api !== API) return { ok: false, error: "The MAGIN X cloud Linux isn't set up yet." };
  const open = () => db.sessions.filter((s) => !s.ended && s.expires > Date.now());
  switch (fn) {
    case 'mx_linux_begin': {
      if (!db.cloud) return { ok: false, error: 'The MAGIN X cloud Linux is switched off right now.' };
      const s = open().find((x) => x.install === a.p_install);
      if (s) return { ok: true, reuse: true, name: s.name, url: s.url, secret: s.secret, ports: s.ports, expires: s.expires, minutes_left: db.left };
      if (db.left < 1) return { ok: false, error: "You've used your 30 cloud minutes this month." };
      return { ok: true, reuse: false, session_minutes: 15, minutes_left: db.left };
    }
    case 'mx_linux_started': {
      const old = open().filter((x) => x.install === a.p_install).map((x) => { x.ended = true; return x.name; });
      const expires = Date.now() + a.p_minutes * 60000;
      db.sessions.push({ install: a.p_install, name: a.p_name, url: a.p_url, secret: a.p_secret, ports: a.p_ports, expires });
      return { ok: true, old, expires };
    }
    case 'mx_linux_end': return { ok: true, names: open().filter((x) => x.install === a.p_install).map((x) => { x.ended = true; return x.name; }) };
    case 'mx_linux_status': return { ok: true, cloud: db.cloud, minutes: 30, minutes_left: db.left, active: open().find((x) => x.install === a.p_install) ? {} : null };
    case 'admin_mx_linux_end_all':
      if (a.p_key !== db.ownerKey) return { ok: false, error: 'Wrong key' };
      return { ok: true, names: open().map((x) => { x.ended = true; return x.name; }) };
    default: throw new Error('unknown rpc ' + fn);
  }
}
api._set({ Sandbox: FakeSandbox, rpc, wait: 150, api: '' });

function call(body, method = 'POST') {
  return new Promise((resolve) => {
    const res = {
      statusCode: 200, headers: {},
      setHeader(k, v) { this.headers[k.toLowerCase()] = v; },
      end(s) { resolve({ status: this.statusCode, body: s ? JSON.parse(s) : null, headers: this.headers }); },
    };
    api({ method, body, headers: {} }, res);
  });
}

async function main() {
  console.log('api/linux (fake Vercel Sandbox running the real bridge)');
  const h = await call(null, 'GET');
  ok(h.status === 200 && h.body.bridge === true && h.headers['access-control-allow-origin'] === '*', 'GET health: bridge file found');
  ok((await call({ action: 'start', install: 'nope' })).status === 400, 'bad install id → 400');
  const nk = await call({ action: 'start', install: INSTALL });
  ok(nk.status === 403 && /set up/.test(nk.body.error) && sandboxes.size === 0 && h.body.api === false, 'no MX_LINUX_API key → refused, no sandbox, health says api:false');
  api._set({ api: API });
  ok((await call(null, 'GET')).body.api === true, 'health says api:true once the key is set');

  const s1 = await call({ action: 'start', install: INSTALL });
  ok(s1.status === 200 && s1.body.ok && s1.body.cloud && s1.body.secret.length === 48 && s1.body.ports.join() === '3000,5173,8080', 'start: ' + JSON.stringify({ status: s1.status, err: s1.body.error, url: s1.body.url }));
  const sbx = [...sandboxes.values()][0];
  ok(sbx && sbx.opts.persistent === false && sbx.opts.resources.vcpus === 2 && sbx.opts.timeout === 15 * 60000 && sbx.opts.ports[0] === 8765, 'sandbox options: 2 vCPU, 15 min, not persistent, bridge port exposed');
  const conf = JSON.parse(fs.readFileSync(path.join(sbx.dir, '.maginx/bridge.json'), 'utf8'));
  ok(conf.host === '0.0.0.0' && conf.public['3000'] === sbx.domain(3000) && conf.host_kind === 'cloud', 'bridge.json: public ports + cloud');

  const run = await fetch(s1.body.url + '/run', { method: 'POST', headers: { Authorization: 'Bearer ' + s1.body.secret, 'Content-Type': 'application/json' }, body: JSON.stringify({ cmd: 'echo cloud-ok && node -v' }) });
  const ro = await run.json();
  ok(ro.code === 0 && ro.stdout.includes('cloud-ok'), 'real command through the returned url + secret');
  const noKey = await fetch(s1.body.url + '/run', { method: 'POST', body: '{"cmd":"ls"}' });
  ok(noKey.status === 401, 'the bridge refuses calls without the secret');
  const proc = await fetch(s1.body.url + '/proc/start', { method: 'POST', headers: { Authorization: 'Bearer ' + s1.body.secret, 'Content-Type': 'application/json' }, body: JSON.stringify({ cmd: 'sleep 30', port: 4444 }) });
  ok(proc.status === 400, 'dev servers only on the public ports (4444 refused)');

  const s2 = await call({ action: 'start', install: INSTALL });
  ok(s2.body.ok && s2.body.reused && s2.body.url === s1.body.url && sandboxes.size === 1, 'second start reuses the running session');

  const st = await call({ action: 'status', install: INSTALL });
  ok(st.body.ok && st.body.cloud && st.body.active, 'status shows the active session');

  const stop = await call({ action: 'stop', install: INSTALL });
  ok(stop.body.ok && stop.body.stopped === 1 && sbx.stopped, 'stop ends the session and stops the sandbox');

  db.left = 0;
  const q = await call({ action: 'start', install: INSTALL });
  ok(q.status === 403 && /used your/.test(q.body.error) && sandboxes.size === 1, 'out of minutes → refused before any sandbox is made');
  db.left = 30; db.cloud = false;
  const off = await call({ action: 'start', install: INSTALL });
  ok(off.status === 403 && /switched off/.test(off.body.error), 'owner switched the cloud off → refused');
  db.cloud = true;

  createFails = 'Sandbox quota exceeded for this billing period';
  const qf = await call({ action: 'start', install: INSTALL });
  ok(qf.status === 503 && /out of free time/.test(qf.body.error), 'Vercel quota hit → friendly message');
  createFails = null;

  bridgeBroken = true;
  const bb = await call({ action: 'start', install: INSTALL });
  const last = [...sandboxes.values()].pop();
  ok(bb.status === 502 && last.stopped && !db.sessions.some((x) => x.name === last.name), 'bridge never answered → sandbox stopped, nothing recorded');
  bridgeBroken = false;

  const s3 = await call({ action: 'start', install: INSTALL });
  const k1 = await call({ action: 'stop_all', key: 'wrong' });
  ok(k1.status === 403, 'kill switch needs the owner key');
  const k2 = await call({ action: 'stop_all', key: 'owner-key' });
  const s3box = [...sandboxes.values()].find((x) => s3.body.url === x.domain(8765));
  ok(k2.body.ok && k2.body.stopped === 1 && s3box && s3box.stopped, 'kill switch stops every running sandbox');

  for (const s of sandboxes.values()) { try { s.child && s.child.kill(); } catch (_) {} fs.rmSync(s.dir, { recursive: true, force: true }); }
  console.log(failures ? `\n${failures} FAILED` : '\nAll cloud Linux API checks passed');
  process.exit(failures ? 1 : 0);
}
main().catch((e) => { console.error(e); process.exit(1); });
