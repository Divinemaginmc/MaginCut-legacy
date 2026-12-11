#!/usr/bin/env node
'use strict';
/*
 * End-to-end test of maginx/src/main/assets/linux/mx-bridge.js with real processes.
 *   node tools/linux_bridge_test.js            (fake stdio MCP server, offline)
 *   node tools/linux_bridge_test.js --npx      (+ a real npm MCP server: @modelcontextprotocol/server-everything)
 */
const { spawn } = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');

const BRIDGE = path.join(__dirname, '..', 'maginx', 'src', 'main', 'assets', 'linux', 'mx-bridge.js');
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'mxb-'));
const PORT = 18000 + Math.floor(Math.random() * 1000);
const SECRET = 'test-secret-' + Math.random().toString(16).slice(2, 14);
const BASE = 'http://127.0.0.1:' + PORT;
let failures = 0;

function ok(cond, what) { console.log((cond ? '  ✅ ' : '  ❌ ') + what); if (!cond) failures++; }
async function call(method, p, body, key) {
  const r = await fetch(BASE + p, {
    method, headers: { Authorization: 'Bearer ' + (key === undefined ? SECRET : key), 'Content-Type': 'application/json', Accept: 'application/json, text/event-stream' },
    body: body === undefined ? undefined : (typeof body === 'string' ? body : JSON.stringify(body))
  });
  const t = await r.text();
  let j = null; try { j = t ? JSON.parse(t) : null; } catch (e) { j = t; }
  return { status: r.status, json: j };
}

const FAKE_MCP = `
const rl = require('readline').createInterface({ input: process.stdin });
process.stderr.write('fake server up\\n');
rl.on('line', (l) => {
  const m = JSON.parse(l);
  if (m.id === undefined) return;
  let result;
  if (m.method === 'initialize') result = { protocolVersion: '2025-03-26', capabilities: { tools: {} }, serverInfo: { name: 'fake', version: '1' } };
  else if (m.method === 'tools/list') result = { tools: [{ name: 'echo', description: 'Echo', inputSchema: { type: 'object', properties: { text: { type: 'string' } } } }] };
  else if (m.method === 'tools/call') result = { content: [{ type: 'text', text: 'echo: ' + m.params.arguments.text }] };
  else if (m.method === 'crash') process.exit(5);
  else { process.stdout.write(JSON.stringify({ jsonrpc: '2.0', id: m.id, error: { code: -32601, message: 'nope' } }) + '\\n'); return; }
  // Interleave a notification and a server->client request to make sure the bridge routes by id.
  process.stdout.write(JSON.stringify({ jsonrpc: '2.0', method: 'notifications/message', params: { level: 'info', data: 'hi' } }) + '\\n');
  process.stdout.write(JSON.stringify({ jsonrpc: '2.0', id: 'srv-1', method: 'ping' }) + '\\n');
  setTimeout(() => process.stdout.write(JSON.stringify({ jsonrpc: '2.0', id: m.id, result }) + '\\n'), 30);
});`;

async function main() {
  fs.writeFileSync(path.join(tmp, 'fake-mcp.js'), FAKE_MCP);
  fs.writeFileSync(path.join(tmp, 'bridge.json'), JSON.stringify({ port: PORT, secret: SECRET, root: path.join(tmp, 'work') }));
  const bridge = spawn(process.execPath, [BRIDGE], { env: Object.assign({}, process.env, { MX_CONF: path.join(tmp, 'bridge.json') }), stdio: ['ignore', 'pipe', 'pipe'] });
  let blog = '';
  bridge.stdout.on('data', (d) => { blog += d; });
  bridge.stderr.on('data', (d) => { blog += d; });
  for (let i = 0; i < 50; i++) { try { await fetch(BASE + '/'); break; } catch (e) { await new Promise((r) => setTimeout(r, 100)); } }

  try {
    console.log('auth');
    ok((await call('GET', '/health', undefined, 'wrong-key-wrong-key')).status === 401, 'wrong key is refused');
    ok((await call('GET', '/health', undefined, '')).status === 401, 'missing key is refused');
    const h = await call('GET', '/health');
    ok(h.status === 200 && h.json.ok && h.json.bridge === '1.1.0', 'health with the key: ' + (h.json && h.json.node));

    console.log('run');
    const r1 = await call('POST', '/run', { cmd: 'echo hello && echo oops 1>&2; exit 3' });
    ok(r1.json.code === 3 && r1.json.stdout.trim() === 'hello' && r1.json.stderr.trim() === 'oops', 'exit code, stdout and stderr');
    const r2 = await call('POST', '/run', { cmd: 'sleep 5', timeout: 1 });
    ok(r2.json.timedOut === true && r2.json.ms < 3000, 'timeout kills the command (' + r2.json.ms + ' ms)');
    const r3 = await call('POST', '/run', { cmd: 'pwd' });
    ok(r3.json.stdout.trim() === path.join(tmp, 'work'), 'runs in the workspace by default');
    const r4 = await call('POST', '/run', { cmd: 'head -c 500000 /dev/zero | tr "\\0" a' });
    ok(r4.json.stdout.length < 210000 && r4.json.stdout.includes('characters cut'), 'huge output is trimmed (head + tail)');
    ok((await call('POST', '/run', { cmd: 'echo x', cwd: '/nope/nope' })).status === 400, 'missing folder is a clear error');
    const r5 = await call('POST', '/run', { cmd: 'echo -n "$MX_SECRET"' });
    ok(r5.json.stdout === '', 'the secret is not leaked into commands');

    console.log('files');
    ok((await call('POST', '/write', { path: 'app/index.html', content: '<h1>hi</h1>' })).json.bytes === 11, 'write creates folders');
    ok((await call('POST', '/write', { path: 'app/index.html', content: '!', append: true })).json.appended, 'append');
    ok((await call('POST', '/read', { path: 'app/index.html' })).json.content === '<h1>hi</h1>!', 'read back');
    const ls = await call('POST', '/ls', { path: 'app' });
    ok(ls.json.entries.length === 1 && ls.json.entries[0].name === 'index.html', 'ls');
    ok((await call('POST', '/read', { path: 'nope.txt' })).status === 404, 'missing file is 404');

    console.log('background process + dev server');
    const port = PORT + 1;
    const ps = await call('POST', '/proc/start', { cmd: `node -e "require('http').createServer((q,s)=>s.end('served')).listen(process.env.PORT)"`, port, name: 'web' });
    ok(ps.json.listening === true && ps.json.local === 'http://127.0.0.1:' + port, 'dev server is listening on its port');
    ok((await (await fetch('http://127.0.0.1:' + port)).text()) === 'served', 'dev server answers');
    ok((await call('GET', '/proc/list')).json.procs.length === 1, 'listed');
    ok((await call('POST', '/proc/stop', { id: ps.json.id })).json.stopped === ps.json.id, 'stopped');
    await new Promise((r) => setTimeout(r, 600));
    let closed = false; try { await fetch('http://127.0.0.1:' + port); } catch (e) { closed = true; }
    ok(closed, 'port is closed after stop');
    const bad = await call('POST', '/proc/start', { cmd: 'echo hi', port: PORT });
    ok(bad.status === 400, "can't take the bridge's own port");

    console.log('MCP (fake stdio server)');
    const st = await call('POST', '/mcp/start', { name: 'fake', command: `node ${JSON.stringify(path.join(tmp, 'fake-mcp.js'))}` });
    ok(st.json.path === '/mcp/fake', 'started');
    const init = await call('POST', '/mcp/fake', { jsonrpc: '2.0', id: 1, method: 'initialize', params: { protocolVersion: '2025-03-26', capabilities: {}, clientInfo: { name: 't', version: '1' } } });
    ok(init.status === 200 && init.json.id === 1 && init.json.result.serverInfo.name === 'fake', 'initialize (reply routed by id past a notification + server ping)');
    const note = await call('POST', '/mcp/fake', { jsonrpc: '2.0', method: 'notifications/initialized' });
    ok(note.status === 202, 'notification -> 202');
    const [a, b] = await Promise.all([
      call('POST', '/mcp/fake', { jsonrpc: '2.0', id: 7, method: 'tools/call', params: { name: 'echo', arguments: { text: 'A' } } }),
      call('POST', '/mcp/fake', { jsonrpc: '2.0', id: 7, method: 'tools/call', params: { name: 'echo', arguments: { text: 'B' } } })
    ]);
    ok(a.json.result.content[0].text === 'echo: A' && b.json.result.content[0].text === 'echo: B', 'two calls with the same client id stay separate');
    const tl = await call('POST', '/mcp/fake', { jsonrpc: '2.0', id: 'x', method: 'tools/list' });
    ok(tl.json.result.tools[0].name === 'echo', 'tools/list (string id)');
    const batch = await call('POST', '/mcp/fake', [{ jsonrpc: '2.0', id: 1, method: 'tools/list' }, { jsonrpc: '2.0', method: 'notifications/x' }]);
    ok(Array.isArray(batch.json) && batch.json.length === 1, 'batch');
    const crash = await call('POST', '/mcp/fake', { jsonrpc: '2.0', id: 9, method: 'crash' });
    ok(crash.json.error && /exit code 5/.test(crash.json.error.message), 'crash gives a readable error: ' + (crash.json.error && crash.json.error.message.split('\n')[0]));
    const after = await call('POST', '/mcp/fake', { jsonrpc: '2.0', id: 10, method: 'tools/list' });
    ok(after.json.result && after.json.result.tools[0].name === 'echo', 'next call restarts + re-initializes it by itself');
    const reinit = await call('POST', '/mcp/fake', { jsonrpc: '2.0', id: 11, method: 'initialize', params: {} });
    ok(reinit.json.id === 11 && reinit.json.result && reinit.json.result.serverInfo.name === 'fake', 'a client initialize is answered from the warm start');
    const slowName = 'slow';
    fs.writeFileSync(path.join(tmp, 'slow.js'), FAKE_MCP.replace("rl.on('line'", "const t0 = Date.now(); rl.on('line'").replace('setTimeout(() =>', 'setTimeout(() =>').replace(', 30);', ', m.method === "initialize" ? 1500 : 30);'));
    await call('POST', '/mcp/start', { name: slowName, command: `node ${JSON.stringify(path.join(tmp, 'slow.js'))}` });
    const tw = Date.now();
    await new Promise((r) => setTimeout(r, 1700));
    const fast = await call('POST', '/mcp/slow', { jsonrpc: '2.0', id: 1, method: 'initialize', params: {} });
    ok(fast.json.result && Date.now() - tw < 2600, 'slow first start happens before the client connects (warm start)');
    ok((await call('POST', '/mcp/nope', { jsonrpc: '2.0', id: 1, method: 'x' })).status === 404, 'unknown server is 404');
    ok((await call('POST', '/mcp/start', { name: 'Bad Name', command: 'x' })).status === 400, 'bad names are refused');
    ok((await call('GET', '/mcp/list')).json.servers.some((x) => x.name === 'fake'), 'listed');

    console.log('MCP comes back by itself after a bridge restart (X-Mx-Cmd)');
    const cmdB64 = Buffer.from(`node ${JSON.stringify(path.join(tmp, 'fake-mcp.js'))}`).toString('base64');
    const auto = await fetch(BASE + '/mcp/autostart', { method: 'POST', headers: { Authorization: 'Bearer ' + SECRET, 'Content-Type': 'application/json', 'X-Mx-Cmd': cmdB64 },
      body: JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'tools/list' }) }).then((r) => r.json());
    ok(auto.result && auto.result.tools[0].name === 'echo', 'unknown server + X-Mx-Cmd header starts it and answers');

    {
      console.log('PTY & live stats (v1.1.0 endpoints)');
      const ptyStart = await call('POST', '/pty/start', { cmd: '', cols: 80, rows: 24 });
      ok(ptyStart.status === 200 && ptyStart.json && ptyStart.json.id, '/pty/start opens interactive session');
      const ptyId = ptyStart.json.id;
      await new Promise((r) => setTimeout(r, 150));
      await call('POST', '/pty/input', { id: ptyId, data: 'echo MX_PTY_READY\r' });
      let ptySeen = '';
      let since = 0;
      for (let k = 0; k < 15 && !ptySeen.includes('MX_PTY_READY'); k++) {
        await new Promise((r) => setTimeout(r, 120));
        const pp = await call('POST', '/pty/poll', { id: ptyId, since });
        if (pp.json && pp.json.data) ptySeen += pp.json.data;
        if (pp.json && typeof pp.json.seq === 'number') since = pp.json.seq;
      }
      ok(ptySeen.includes('MX_PTY_READY'), '/pty/input + /pty/poll round-trips interactive shell output');
      const pstop = await call('POST', '/pty/stop', { id: ptyId });
      ok(pstop.status === 200, '/pty/stop cleans up session');
      const ptyStats = await call('GET', '/stats');
      ok(ptyStats.status === 200 && ptyStats.json && Array.isArray(ptyStats.json.cores), '/stats returns CPU & memory snapshot');

      console.log('Hot-upgrade simulation (v1.0.1 -> v1.1.0 via /write mx-bridge.new.js + $PPID swap)');
      const upDir = fs.mkdtempSync(path.join(os.tmpdir(), 'mx-hotup-'));
      const dotMx = path.join(upDir, '.maginx');
      fs.mkdirSync(dotMx, { recursive: true });
      const upPort = 47221 + Math.floor(Math.random() * 400);
      const upSecret = 'upsec-' + Date.now();
      const v110Src = fs.readFileSync(path.join(__dirname, '..', 'maginx', 'src', 'main', 'assets', 'linux', 'mx-bridge.js'), 'utf8');
      const wdSrc = fs.readFileSync(path.join(__dirname, '..', 'maginx', 'src', 'main', 'assets', 'linux', 'watchdog.sh'), 'utf8');
      // Synthesize a legacy 1.0.1 bridge without /pty/* endpoints to prove the exact upgrade path
      const v101Src = v110Src
        .replace("const VERSION = '1.1.0';", "const VERSION = '1.0.1';")
        .replace("case 'POST /pty/start': r = ptyStart(body); break;", "");
      fs.writeFileSync(path.join(dotMx, 'mx-bridge.js'), v101Src);
      fs.writeFileSync(path.join(dotMx, 'watchdog.sh'), wdSrc, { mode: 0o700 });
      fs.writeFileSync(path.join(dotMx, 'bridge.json'), JSON.stringify({ port: upPort, host: '127.0.0.1', secret: upSecret, root: path.join(upDir, 'work') }));
      const upEnv = { ...process.env, HOME: upDir, SHELL: '/bin/bash' };
      const upChild = spawn(process.execPath, [path.join(dotMx, 'mx-bridge.js'), path.join(dotMx, 'bridge.json')], { env: upEnv, detached: true, stdio: 'ignore' });
      upChild.unref();
      const upCall = async (method, p, body) => {
        const r = await fetch(`http://127.0.0.1:${upPort}${p}`, {
          method,
          headers: { Authorization: `Bearer ${upSecret}`, 'Content-Type': 'application/json' },
          body: body === undefined ? undefined : JSON.stringify(body),
        });
        const txt = await r.text();
        let json = null;
        try { json = JSON.parse(txt); } catch {}
        return { status: r.status, json, txt };
      };
      try {
        for (let i = 0; i < 20; i++) {
          try { const h = await upCall('GET', '/health'); if (h.status === 200) break; } catch {}
          await new Promise((r) => setTimeout(r, 100));
        }
        const hOld = await upCall('GET', '/health');
        ok(hOld.json && hOld.json.bridge === '1.0.1', 'legacy bridge starts at 1.0.1');
        const failPty = await upCall('POST', '/pty/start', { cmd: '', cols: 80, rows: 24 });
        ok(failPty.status === 404, 'legacy 1.0.1 returns 404 Unknown endpoint POST /pty/start');
        await upCall('POST', '/write', { path: '~/.maginx/mx-bridge.new.js', content: v110Src });
        await upCall('POST', '/write', { path: '~/.maginx/watchdog.sh', content: wdSrc });
        const swapCmd =
          'node --check "$HOME/.maginx/mx-bridge.new.js" && ' +
          'mv -f "$HOME/.maginx/mx-bridge.new.js" "$HOME/.maginx/mx-bridge.js" && ' +
          'chmod 600 "$HOME/.maginx/mx-bridge.js" "$HOME/.maginx/watchdog.sh" 2>/dev/null && ' +
          'BPID=$PPID && ' +
          '(nohup "$SHELL" -c "sleep 0.1; kill -TERM $BPID 2>/dev/null; sleep 0.25; kill -KILL $BPID 2>/dev/null; exec \\"\\$SHELL\\" \\"\\$HOME/.maginx/watchdog.sh\\"" </dev/null >/dev/null 2>&1 &) && ' +
          'echo MX_SWAPPED';
        const sw = await upCall('POST', '/run', { cmd: swapCmd, timeout: 15 });
        ok(sw.json && String(sw.json.stdout || '').includes('MX_SWAPPED'), 'node --check mx-bridge.new.js + $PPID swap succeeds on Node ' + process.version);
        let upgraded = false;
        for (let i = 0; i < 24; i++) {
          await new Promise((r) => setTimeout(r, 180));
          try {
            const hNew = await upCall('GET', '/health');
            if (hNew.json && hNew.json.bridge === '1.1.0') { upgraded = true; break; }
          } catch {}
        }
        ok(upgraded, 'hot-upgraded bridge comes back online at v1.1.0');
        const okPty = await upCall('POST', '/pty/start', { cmd: '', cols: 80, rows: 24 });
        ok(okPty.status === 200 && okPty.json && okPty.json.id, 'upgraded bridge serves POST /pty/start cleanly');
        if (okPty.json && okPty.json.id) await upCall('POST', '/pty/stop', { id: okPty.json.id });
      } finally {
        try {
          await upCall('POST', '/run', { cmd: 'rm -rf "$HOME/.maginx"; kill -KILL $PPID 2>/dev/null || true', timeout: 3 });
        } catch {}
        try { process.kill(-upChild.pid, 'SIGKILL'); } catch {}
        await new Promise((r) => setTimeout(r, 250));
        fs.rmSync(upDir, { recursive: true, force: true });
      }
    }

    if (process.argv.includes('--npx')) {
      console.log('MCP (real npm package via npx, first run downloads it)');
      await call('POST', '/mcp/start', { name: 'everything', command: 'npx -y @modelcontextprotocol/server-everything' });
      const t0 = Date.now();
      const i2 = await call('POST', '/mcp/everything', { jsonrpc: '2.0', id: 1, method: 'initialize', params: { protocolVersion: '2025-03-26', capabilities: {}, clientInfo: { name: 'maginx', version: '1' } } });
      ok(i2.json && i2.json.result, 'initialize ' + (Date.now() - t0) + ' ms · ' + JSON.stringify(i2.json.result ? i2.json.result.serverInfo : i2.json.error).slice(0, 160));
      await call('POST', '/mcp/everything', { jsonrpc: '2.0', method: 'notifications/initialized' });
      const l2 = await call('POST', '/mcp/everything', { jsonrpc: '2.0', id: 2, method: 'tools/list' });
      const names = (l2.json.result ? l2.json.result.tools : []).map((t) => t.name);
      ok(names.length > 3, 'tools/list: ' + names.slice(0, 8).join(', '));
      const echoName = names.find((n) => /echo/i.test(n)) || 'echo';
      const c2 = await call('POST', '/mcp/everything', { jsonrpc: '2.0', id: 3, method: 'tools/call', params: { name: echoName, arguments: { message: 'MAGIN X' } } });
      ok(c2.json.result && JSON.stringify(c2.json.result).includes('MAGIN X'), 'tools/call ' + echoName + ': ' + JSON.stringify(c2.json.result || c2.json.error).slice(0, 120));
      const add = names.find((n) => /^(add|get-sum|get_sum)$/i.test(n));
      if (add) {
        const c3 = await call('POST', '/mcp/everything', { jsonrpc: '2.0', id: 4, method: 'tools/call', params: { name: add, arguments: { a: 2, b: 40 } } });
        ok(JSON.stringify(c3.json).includes('42'), 'tools/call ' + add + '(2, 40): ' + JSON.stringify(c3.json.result || c3.json.error).slice(0, 120));
      }
    }
  } finally {
    bridge.kill('SIGTERM');
    await new Promise((r) => setTimeout(r, 300));
    fs.rmSync(tmp, { recursive: true, force: true });
  }
  if (failures) { console.log('\nBridge log:\n' + blog.slice(-3000)); console.log(`\n${failures} check(s) failed`); process.exit(1); }
  console.log('\nAll bridge checks passed');
}
main().catch((e) => { console.error(e); process.exit(1); });
