#!/usr/bin/env node
'use strict';
/*
 * Codespace + cloud paths of mx-bridge.js, offline:
 *  - a fake `cloudflared` prints a trycloudflare URL -> the bridge reports it to a fake GitHub API on a side branch
 *  - dev servers get their own tunnel URL
 *  - cloud sandboxes (conf.public) only allow their public ports and hand out those addresses
 */
const { spawn } = require('child_process');
const http = require('http');
const fs = require('fs');
const os = require('os');
const path = require('path');

const BRIDGE = path.join(__dirname, '..', 'maginx', 'src', 'main', 'assets', 'linux', 'mx-bridge.js');
let failures = 0;
function ok(c, what) { console.log((c ? '  ✅ ' : '  ❌ ') + what); if (!c) failures++; }
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function startBridge(dir, conf, env) {
  fs.writeFileSync(path.join(dir, 'bridge.json'), JSON.stringify(conf));
  const child = spawn(process.execPath, [BRIDGE], { env: Object.assign({}, process.env, { MX_CONF: path.join(dir, 'bridge.json') }, env || {}), stdio: ['ignore', 'pipe', 'pipe'] });
  child.log = '';
  child.stdout.on('data', (d) => { child.log += d; });
  child.stderr.on('data', (d) => { child.log += d; });
  for (let i = 0; i < 50; i++) { try { await fetch(`http://127.0.0.1:${conf.port}/`); break; } catch (e) { await sleep(100); } }
  return child;
}

async function main() {
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'mxc-'));
  // Fake cloudflared: prints a URL like the real one does (on stderr), then stays alive.
  const fake = path.join(tmp, 'cloudflared');
  fs.writeFileSync(fake, '#!/bin/sh\nPORT=$(echo "$@" | sed "s/.*127.0.0.1://")\necho "INF | https://fake-$PORT.trycloudflare.com |" 1>&2\nexec sleep 600\n');
  fs.chmodSync(fake, 0o755);

  // Fake GitHub API.
  const gh = { refs: { main: 'abc123' }, files: {}, calls: [] };
  const api = http.createServer((req, res) => {
    let body = '';
    req.on('data', (c) => { body += c; });
    req.on('end', () => {
      const u = new URL(req.url, 'http://x');
      gh.calls.push(req.method + ' ' + u.pathname + ' ' + (req.headers.authorization || ''));
      const j = (code, o) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
      let m;
      if (req.method === 'GET' && u.pathname === '/repos/me/maginx-linux') return j(200, { default_branch: 'main' });
      if (req.method === 'GET' && (m = /^\/repos\/me\/maginx-linux\/git\/ref\/heads\/(.+)$/.exec(u.pathname))) return gh.refs[m[1]] ? j(200, { object: { sha: gh.refs[m[1]] } }) : j(404, {});
      if (req.method === 'POST' && u.pathname === '/repos/me/maginx-linux/git/refs') { const b = JSON.parse(body); gh.refs[b.ref.replace('refs/heads/', '')] = b.sha; return j(201, {}); }
      if (req.method === 'GET' && (m = /^\/repos\/me\/maginx-linux\/contents\/(.+)$/.exec(u.pathname))) { const f = gh.files[u.searchParams.get('ref') + ':' + m[1]]; return f ? j(200, { sha: 'sha1' }) : j(404, {}); }
      if (req.method === 'PUT' && (m = /^\/repos\/me\/maginx-linux\/contents\/(.+)$/.exec(u.pathname))) { const b = JSON.parse(body); gh.files[b.branch + ':' + m[1]] = JSON.parse(Buffer.from(b.content, 'base64').toString()); return j(201, {}); }
      j(404, { path: u.pathname });
    });
  });
  await new Promise((r) => api.listen(0, '127.0.0.1', r));
  const apiUrl = 'http://127.0.0.1:' + api.address().port;

  const PORT = 19000 + Math.floor(Math.random() * 500);
  const SECRET = 'codespace-secret-0123456789';
  console.log('codespace: tunnel + address report');
  const b1 = await startBridge(tmp, { port: PORT, secret: SECRET, root: path.join(tmp, 'w1'), tunnel: fake,
    report: { repo: 'me/maginx-linux', branch: 'maginx-state', path: 'url.json', pair: 'p1', api: apiUrl } }, { GITHUB_TOKEN: 'ghu_test' });
  try {
    let rep = null;
    for (let i = 0; i < 40 && !rep; i++) { await sleep(150); rep = gh.files['maginx-state:url.json']; }
    ok(rep && rep.url === `https://fake-${PORT}.trycloudflare.com`, 'reported ' + (rep && rep.url));
    ok(rep && rep.pair === 'p1' && rep.started > 0, 'report carries the pair code and start time');
    ok(gh.refs['maginx-state'] === 'abc123', 'side branch created from main');
    ok(gh.calls.every((c) => c.endsWith('Bearer ghu_test')), 'uses the codespace GITHUB_TOKEN');
    const h = await (await fetch(`http://127.0.0.1:${PORT}/health`, { headers: { Authorization: 'Bearer ' + SECRET } })).json();
    ok(h.url === rep.url, 'health shows the public address');
    const ps = await (await fetch(`http://127.0.0.1:${PORT}/proc/start`, { method: 'POST', headers: { Authorization: 'Bearer ' + SECRET },
      body: JSON.stringify({ cmd: `node -e "require('http').createServer((q,s)=>s.end('x')).listen(process.env.PORT)"`, port: PORT + 1 }) })).json();
    ok(ps.listening && ps.url === `https://fake-${PORT + 1}.trycloudflare.com`, 'dev server gets its own tunnel: ' + ps.url);
    const clash = await fetch(`http://127.0.0.1:${PORT}/proc/start`, { method: 'POST', headers: { Authorization: 'Bearer ' + SECRET }, body: JSON.stringify({ cmd: 'sleep 1', port: PORT + 1 }) });
    ok(clash.status === 409, 'a second server on the same port is refused (409)');
  } finally { b1.kill('SIGTERM'); }

  console.log('cloud sandbox: public ports only');
  await sleep(300);
  const P2 = PORT + 10;
  const b2 = await startBridge(tmp, { port: P2, secret: SECRET, root: path.join(tmp, 'w2'), host_kind: 'cloud', public: { [String(P2 + 1)]: 'https://sb-3000.vercel.run' } });
  try {
    const h = await (await fetch(`http://127.0.0.1:${P2}/health`, { headers: { Authorization: 'Bearer ' + SECRET } })).json();
    ok(h.host === 'cloud' && h.ports[0] === P2 + 1, 'health: host cloud, public ports listed');
    const bad = await fetch(`http://127.0.0.1:${P2}/proc/start`, { method: 'POST', headers: { Authorization: 'Bearer ' + SECRET }, body: JSON.stringify({ cmd: 'sleep 1', port: P2 + 5 }) });
    ok(bad.status === 400 && /only show ports/.test((await bad.json()).error), 'other ports are refused with a clear message');
    const good = await (await fetch(`http://127.0.0.1:${P2}/proc/start`, { method: 'POST', headers: { Authorization: 'Bearer ' + SECRET },
      body: JSON.stringify({ cmd: `node -e "require('http').createServer((q,s)=>s.end('x')).listen(process.env.PORT)"`, port: P2 + 1 }) })).json();
    ok(good.listening && good.url === 'https://sb-3000.vercel.run', 'public port gets the sandbox address');
  } finally { b2.kill('SIGTERM'); api.close(); }
  await sleep(300);
  fs.rmSync(tmp, { recursive: true, force: true });
  if (failures) { console.log(b1.log.slice(-2000)); console.log(`\n${failures} check(s) failed`); process.exit(1); }
  console.log('\nAll codespace/cloud bridge checks passed');
}
main().catch((e) => { console.error(e); process.exit(1); });
