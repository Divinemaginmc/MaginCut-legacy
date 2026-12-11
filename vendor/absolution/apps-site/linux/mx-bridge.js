#!/usr/bin/env node
'use strict';
/*
 * MAGIN X Linux bridge. One file, plain Node (18+), no npm packages.
 *
 * Runs inside Termux on the phone (127.0.0.1 only) or inside the user's own GitHub Codespace (127.0.0.1, reached
 * through a Cloudflare quick tunnel). MAGIN X talks to it over HTTP; every request needs the shared secret.
 *
 *   GET  /health                      what this machine is (node, platform, workspace)
 *   POST /run      {cmd, cwd, timeout} run a shell command, wait, return exit code + output
 *   POST /read     {path, max}         read a text file
 *   POST /write    {path, content, append}
 *   POST /ls       {path}
 *   POST /proc/start {cmd, cwd, port, name}   background process / dev server (+ public tunnel URL in the cloud)
 *   GET  /proc/list   POST /proc/logs {id}   POST /proc/stop {id}
 *   POST /mcp/start {name, command, env, cwd}  stdio MCP server (npx/uvx/...) kept running
 *   POST /mcp/<name>  JSON-RPC            Streamable HTTP for that server (plain JSON replies)
 *   GET  /mcp/list    POST /mcp/stop {name}
 *
 * Settings come from ~/.maginx/bridge.json (or MX_CONF): {port, host, secret, root, tunnel, report}.
 */
const VERSION = '1.1.0';
const http = require('http');
const fs = require('fs');
const os = require('os');
const net = require('net');
const path = require('path');
const crypto = require('crypto');
const { spawn } = require('child_process');

const HOME = os.homedir();
const CONF_FILE = process.env.MX_CONF || path.join(HOME, '.maginx', 'bridge.json');
let conf = {};
try { conf = JSON.parse(fs.readFileSync(CONF_FILE, 'utf8')); } catch (e) { conf = {}; }
const PORT = Number(process.env.MX_PORT || conf.port || 8765);
const HOST = process.env.MX_HOST || conf.host || '127.0.0.1';
const SECRET = String(process.env.MX_SECRET || conf.secret || '');
const ROOT = expand(process.env.MX_ROOT || conf.root || path.join(HOME, 'maginx'));
const TUNNEL = process.env.MX_TUNNEL || conf.tunnel || '';
const REPORT = conf.report || null;
/** Cloud sandboxes: ports that already have a public address, e.g. {"3000": "https://….vercel.run"}. */
const PUBLIC = conf.public || {};
const SHELL = fs.existsSync('/data/data/com.termux/files/usr/bin/bash') ? '/data/data/com.termux/files/usr/bin/bash'
  : (fs.existsSync('/bin/bash') ? '/bin/bash' : 'sh');
const MAX_OUT = 200000;
const MAX_BODY = 6 * 1024 * 1024;

if (SECRET.length < 16) { console.error('[mx-bridge] no secret (min 16 chars) in ' + CONF_FILE); process.exit(2); }
fs.mkdirSync(ROOT, { recursive: true });

function log(...a) { console.log(new Date().toISOString(), '[mx-bridge]', ...a); }
function expand(p) { p = String(p || ''); return p === '~' ? HOME : p.startsWith('~/') ? path.join(HOME, p.slice(2)) : p; }
function resolvePath(p) { p = expand(p || '.'); return path.isAbsolute(p) ? path.normalize(p) : path.resolve(ROOT, p); }
function isTermux() { return String(process.env.PREFIX || '').includes('com.termux') || fs.existsSync('/data/data/com.termux/files/usr'); }

/** Keeps the start and the end of long output (errors are usually at the end). */
class Cap {
  constructor(max) { this.max = max; this.head = ''; this.tail = ''; this.total = 0; }
  add(s) {
    this.total += s.length;
    if (this.head.length < this.max / 2) { const room = this.max / 2 - this.head.length; this.head += s.slice(0, room); s = s.slice(room); }
    if (s) { this.tail = (this.tail + s); if (this.tail.length > this.max / 2) this.tail = this.tail.slice(-this.max / 2); }
  }
  text() {
    const cut = this.total - this.head.length - this.tail.length;
    return cut > 0 ? this.head + `\n…[${cut} characters cut]…\n` + this.tail : this.head + this.tail;
  }
}

/** The last [n] lines of a process's output. */
class Ring {
  constructor(n) { this.n = n; this.lines = []; this.part = ''; }
  add(s) {
    const parts = (this.part + s).split('\n');
    this.part = parts.pop();
    for (const l of parts) { this.lines.push(l); if (this.lines.length > this.n) this.lines.shift(); }
    if (this.part.length > 4000) { this.lines.push(this.part); this.part = ''; }
  }
  text(k) { const all = this.part ? this.lines.concat([this.part]) : this.lines; return all.slice(-(k || this.n)).join('\n'); }
}

function killTree(child, sig) {
  if (!child || child.exitCode !== null || child.signalCode) return;
  try { process.kill(-child.pid, sig || 'SIGTERM'); } catch (e) { try { child.kill(sig || 'SIGTERM'); } catch (e2) { /* gone */ } }
}

function childEnv(extra) {
  const wantColor = extra && (extra.FORCE_COLOR === '1' || extra.MX_COLOR === '1');
  const base = wantColor
    ? { MX_WORKSPACE: ROOT, TERM: 'xterm-256color', COLORTERM: 'truecolor', FORCE_COLOR: '1', CLICOLOR_FORCE: '1', npm_config_yes: 'true' }
    : { MX_WORKSPACE: ROOT, FORCE_COLOR: '0', NO_COLOR: '1', CI: '1', npm_config_yes: 'true' };
  const env = Object.assign({}, process.env, base, extra || {});
  if (wantColor) { delete env.NO_COLOR; delete env.MX_COLOR; }
  delete env.MX_SECRET;
  return env;
}

// ------------------------------------------------------------------ run

function run(body) {
  return new Promise((resolve) => {
    const cmd = String(body.cmd || body.command || '').trim();
    if (!cmd) return resolve({ status: 400, json: { error: 'cmd is required' } });
    const cwd = resolvePath(body.cwd || '.');
    if (!fs.existsSync(cwd)) return resolve({ status: 400, json: { error: 'No such folder: ' + cwd } });
    const timeout = Math.min(Math.max(Number(body.timeout) || 90, 1), 900) * 1000;
    const started = Date.now();
    const child = spawn(SHELL, ['-lc', cmd], { cwd, env: childEnv(body.env), detached: true, stdio: ['pipe', 'pipe', 'pipe'] });
    const out = new Cap(MAX_OUT), err = new Cap(MAX_OUT);
    let timedOut = false;
    child.stdout.on('data', (d) => out.add(d.toString('utf8')));
    child.stderr.on('data', (d) => err.add(d.toString('utf8')));
    if (body.stdin) child.stdin.write(String(body.stdin));
    child.stdin.end();
    const timer = setTimeout(() => { timedOut = true; killTree(child, 'SIGKILL'); }, timeout);
    child.on('error', (e) => { clearTimeout(timer); resolve({ status: 200, json: { code: 127, stdout: '', stderr: String(e.message), ms: Date.now() - started, timedOut: false } }); });
    child.on('close', (code, signal) => {
      clearTimeout(timer);
      resolve({ status: 200, json: { code: code === null ? -1 : code, signal: signal || null, stdout: out.text(), stderr: err.text(), ms: Date.now() - started, timedOut, cwd } });
    });
  });
}

// ------------------------------------------------------------------ files

function readFile(body) {
  const p = resolvePath(body.path);
  if (!fs.existsSync(p)) return { status: 404, json: { error: 'Not found: ' + p } };
  const st = fs.statSync(p);
  if (st.isDirectory()) return { status: 400, json: { error: p + ' is a folder. Use ls.' } };
  const max = Math.min(Math.max(Number(body.max) || 100000, 100), 1000000);
  const fd = fs.openSync(p, 'r');
  const buf = Buffer.alloc(Math.min(st.size, max));
  fs.readSync(fd, buf, 0, buf.length, 0);
  fs.closeSync(fd);
  if (buf.includes(0)) return { status: 200, json: { path: p, size: st.size, binary: true, content: '' } };
  return { status: 200, json: { path: p, size: st.size, truncated: st.size > max, content: buf.toString('utf8') } };
}

function writeFile(body) {
  const p = resolvePath(body.path);
  if (body.content === undefined || body.content === null) return { status: 400, json: { error: 'content is required' } };
  fs.mkdirSync(path.dirname(p), { recursive: true });
  const data = body.base64 ? Buffer.from(String(body.content), 'base64') : Buffer.from(String(body.content), 'utf8');
  if (body.append) fs.appendFileSync(p, data); else fs.writeFileSync(p, data);
  return { status: 200, json: { path: p, bytes: data.length, appended: !!body.append } };
}

function listDir(body) {
  const p = resolvePath(body.path || '.');
  if (!fs.existsSync(p)) return { status: 404, json: { error: 'Not found: ' + p } };
  const st = fs.statSync(p);
  if (!st.isDirectory()) return { status: 200, json: { path: p, entries: [{ name: path.basename(p), type: 'file', size: st.size }] } };
  const entries = fs.readdirSync(p, { withFileTypes: true }).slice(0, 500).map((d) => {
    let size = 0;
    try { if (d.isFile()) size = fs.statSync(path.join(p, d.name)).size; } catch (e) { /* unreadable */ }
    return { name: d.name, type: d.isDirectory() ? 'dir' : d.isSymbolicLink() ? 'link' : 'file', size };
  }).sort((a, b) => (a.type === 'dir') === (b.type === 'dir') ? a.name.localeCompare(b.name) : a.type === 'dir' ? -1 : 1);
  return { status: 200, json: { path: p, entries } };
}

// ------------------------------------------------------------------ tunnels (cloud only)

const TUNNEL_RX = /https:\/\/[a-z0-9-]+\.trycloudflare\.com/;

/** Opens a Cloudflare quick tunnel (no account needed) to a local port. Resolves to {url, child} or null. */
function openTunnel(port, waitMs) {
  return new Promise((resolve) => {
    if (!TUNNEL) return resolve(null);
    let done = false;
    const child = spawn(TUNNEL, ['tunnel', '--no-autoupdate', '--url', 'http://127.0.0.1:' + port], { detached: true, stdio: ['ignore', 'pipe', 'pipe'] });
    const look = (d) => {
      const m = TUNNEL_RX.exec(d.toString('utf8'));
      if (m && !done) { done = true; resolve({ url: m[0], child }); }
    };
    child.stdout.on('data', look);
    child.stderr.on('data', look);
    child.on('error', () => { if (!done) { done = true; resolve(null); } });
    child.on('close', () => { if (!done) { done = true; resolve(null); } });
    setTimeout(() => { if (!done) { done = true; killTree(child); resolve(null); } }, waitMs || 30000);
  });
}

// ------------------------------------------------------------------ background processes / dev servers

const procs = new Map();
let procSeq = 0;

function portOpen(port) {
  return new Promise((resolve) => {
    const s = net.connect({ port, host: '127.0.0.1' });
    s.setTimeout(800);
    s.on('connect', () => { s.destroy(); resolve(true); });
    s.on('timeout', () => { s.destroy(); resolve(false); });
    s.on('error', () => resolve(false));
  });
}

function procInfo(p, lines) {
  return {
    id: p.id, name: p.name, cmd: p.cmd, cwd: p.cwd, port: p.port || null, url: p.url || null, local: p.port ? 'http://127.0.0.1:' + p.port : null,
    running: p.child.exitCode === null && !p.child.signalCode, exit: p.child.exitCode, started: p.started, logs: lines ? p.ring.text(lines) : undefined
  };
}

async function procStart(body) {
  const cmd = String(body.cmd || body.command || '').trim();
  if (!cmd) return { status: 400, json: { error: 'cmd is required' } };
  const cwd = resolvePath(body.cwd || '.');
  if (!fs.existsSync(cwd)) return { status: 400, json: { error: 'No such folder: ' + cwd } };
  const port = body.port ? Number(body.port) : 0;
  if (port && (port < 1024 || port > 65535 || port === PORT)) return { status: 400, json: { error: 'Pick a port between 1024 and 65535 (not ' + PORT + ').' } };
  const pub = Object.keys(PUBLIC);
  if (port && pub.length && !PUBLIC[String(port)]) return { status: 400, json: { error: 'This cloud Linux can only show ports ' + pub.join(', ') + ' to the internet. Use one of them.' } };
  const clash = [...procs.values()].find((q) => q.port === port && port && q.child.exitCode === null);
  if (clash) return { status: 409, json: { error: 'Port ' + port + ' is already used by process ' + clash.id + ' (' + clash.name + '). Stop it first or pick another port.' } };
  if (procs.size >= 12) return { status: 429, json: { error: 'Too many background processes. Stop one first.' } };
  const id = 'p' + (++procSeq);
  const extraEnv = Object.assign({}, body.env || {}, body.color ? { MX_COLOR: '1' } : {}, port ? { PORT: String(port), HOST: '0.0.0.0', BROWSER: 'none' } : {});
  const env = childEnv(extraEnv);
  const effectiveCmd = body.color ? ('alias ls="ls --color=always" grep="grep --color=always" 2>/dev/null; ' + cmd) : cmd;
  const child = spawn(SHELL, ['-lc', effectiveCmd], { cwd, env, detached: true, stdio: ['ignore', 'pipe', 'pipe'] });
  const p = { id, name: String(body.name || cmd.split(/\s+/).slice(0, 3).join(' ')).slice(0, 60), cmd, cwd, port, child, ring: new Ring(300), started: Date.now(), url: null, tunnel: null };
  child.stdout.on('data', (d) => p.ring.add(d.toString('utf8')));
  child.stderr.on('data', (d) => p.ring.add(d.toString('utf8')));
  child.on('error', (e) => p.ring.add('\n[failed to start] ' + e.message + '\n'));
  child.on('close', (code) => { p.ring.add('\n[exited with code ' + code + ']\n'); if (p.tunnel) killTree(p.tunnel); });
  procs.set(id, p);
  let listening = false;
  if (port) {
    const until = Date.now() + Math.min(Math.max(Number(body.wait) || 45, 3), 90) * 1000;
    while (Date.now() < until && child.exitCode === null) {
      if (await portOpen(port)) { listening = true; break; }
      await new Promise((r) => setTimeout(r, 700));
    }
    if (listening && PUBLIC[String(port)]) {
      p.url = PUBLIC[String(port)];
    } else if (listening && TUNNEL) {
      const t = await openTunnel(port, 30000);
      if (t) { p.url = t.url; p.tunnel = t.child; }
    }
  } else {
    await new Promise((r) => setTimeout(r, 1500));
  }
  return { status: 200, json: Object.assign(procInfo(p, 40), { listening }) };
}

function procStop(body) {
  const p = procs.get(String(body.id || ''));
  if (!p) return { status: 404, json: { error: 'No process ' + body.id } };
  killTree(p.child, 'SIGTERM');
  setTimeout(() => killTree(p.child, 'SIGKILL'), 3000);
  if (p.tunnel) killTree(p.tunnel);
  procs.delete(p.id);
  return { status: 200, json: { stopped: p.id } };
}

// ------------------------------------------------------------------ interactive PTY & live system stats

const ptys = new Map();
let ptySeq = 0;
let prevCpuSnap = null;

const PY_PTY_HELPER = [
  'import os, pty, select, signal, struct, fcntl, termios, sys',
  'cols = int(os.environ.get("MX_COLS", "88"))',
  'rows = int(os.environ.get("MX_ROWS", "28"))',
  'cmd = os.environ.get("MX_PTY_CMD", "")',
  'shell = os.environ.get("MX_PTY_SHELL", "sh")',
  'pid, fd = pty.fork()',
  'if pid == 0:',
  '    argv = [shell, "-lc", cmd] if cmd else [shell, "-il"]',
  '    os.execvp(shell, argv)',
  'try:',
  '    fcntl.ioctl(fd, termios.TIOCSWINSZ, struct.pack("HHHH", rows, cols, 0, 0))',
  'except Exception:',
  '    pass',
  'in_fd = sys.stdin.fileno()',
  'out_fd = sys.stdout.fileno()',
  'fds = [fd, in_fd]',
  'while True:',
  '    try:',
  '        r, _, _ = select.select(fds, [], [], 0.2)',
  '    except Exception:',
  '        break',
  '    if fd in r:',
  '        try:',
  '            d = os.read(fd, 8192)',
  '            if not d: break',
  '            os.write(out_fd, d)',
  '        except OSError:',
  '            break',
  '    if in_fd in r:',
  '        try:',
  '            d = os.read(in_fd, 4096)',
  '            if not d:',
  '                fds = [fd]',
  '            elif d.startswith(b"\x1b]9999;") and b"\x07" in d:',
  '                hdr, rest = d.split(b"\x07", 1)',
  '                parts = hdr[7:].decode("ascii", "ignore").split(";")',
  '                if len(parts) == 2:',
  '                    c2, r2 = int(parts[0]), int(parts[1])',
  '                    fcntl.ioctl(fd, termios.TIOCSWINSZ, struct.pack("HHHH", r2, c2, 0, 0))',
  '                    os.kill(pid, signal.SIGWINCH)',
  '                if rest: os.write(fd, rest)',
  '            else:',
  '                os.write(fd, d)',
  '        except OSError:',
  '            fds = [fd]',
  '_, st = os.waitpid(pid, 0)',
  'sys.exit(os.WEXITSTATUS(st) if os.WIFEXITED(st) else 1)'
].join('\n');

function hasBin(name) {
  const dirs = String(process.env.PATH || '/data/data/com.termux/files/usr/bin:/usr/bin:/bin').split(':');
  for (const d of dirs) {
    if (!d) continue;
    try { fs.accessSync(path.join(d, name), fs.constants.X_OK); return path.join(d, name); } catch (e) { /* next */ }
  }
  return null;
}

function ptyStart(body) {
  const cmd = String(body.cmd || body.command || '').trim();
  const cols = Math.min(Math.max(Number(body.cols) || 84, 32), 200);
  const rows = Math.min(Math.max(Number(body.rows) || 28, 10), 80);
  const cwd = resolvePath(body.cwd || '.');
  if (!fs.existsSync(cwd)) return { status: 400, json: { error: 'No such folder: ' + cwd } };
  if (ptys.size >= 6) {
    const oldest = ptys.keys().next().value;
    if (oldest) ptyStop({ id: oldest });
  }
  const id = 't' + (++ptySeq);
  const promptCmd = '__mx_ec=$?; printf "\\033]777;mx_exit;%d\\007" "$__mx_ec"';
  const env = childEnv(Object.assign({}, body.env || {}, {
    MX_COLOR: '1', TERM: 'xterm-256color', COLORTERM: 'truecolor',
    COLUMNS: String(cols), LINES: String(rows),
    MX_COLS: String(cols), MX_ROWS: String(rows), MX_PTY_CMD: cmd, MX_PTY_SHELL: SHELL,
    PROMPT_COMMAND: promptCmd
  }));
  const py = hasBin('python3') || hasBin('python');
  const scriptBin = hasBin('script');
  let child;
  if (py) {
    child = spawn(py, ['-u', '-c', PY_PTY_HELPER], { cwd, env, detached: true, stdio: ['pipe', 'pipe', 'pipe'] });
  } else if (scriptBin) {
    const inner = cmd ? (SHELL + ' -lc ' + JSON.stringify(cmd)) : (SHELL + ' -il');
    child = spawn(scriptBin, ['-qefc', inner, '/dev/null'], { cwd, env, detached: true, stdio: ['pipe', 'pipe', 'pipe'] });
  } else {
    const args = cmd ? ['-lc', cmd] : ['-i'];
    child = spawn(SHELL, args, { cwd, env, detached: true, stdio: ['pipe', 'pipe', 'pipe'] });
  }
  const t = { id, cmd: cmd || 'bash', cwd, cols, rows, child, chunks: [], baseSeq: 0, seq: 0, bytes: 0, started: Date.now() };
  const push = (buf) => {
    const str = buf.toString('utf8');
    if (!str) return;
    t.chunks.push({ seq: ++t.seq, data: str });
    t.bytes += str.length;
    while (t.bytes > 240000 && t.chunks.length > 1) {
      const dropped = t.chunks.shift();
      t.bytes -= dropped.data.length;
      t.baseSeq = dropped.seq;
    }
  };
  child.stdout.on('data', push);
  child.stderr.on('data', push);
  child.on('error', (e) => push(Buffer.from('\r\n\x1b]777;mx_exit;1\x07[failed to start: ' + e.message + ']\r\n')));
  child.on('close', (code) => { if (typeof code === 'number') push(Buffer.from('\x1b]777;mx_exit;' + code + '\x07')); });
  ptys.set(id, t);
  return { status: 200, json: { id, cmd: t.cmd, cwd, cols, rows, running: true, seq: 0 } };
}

function ptyPoll(body) {
  const t = ptys.get(String(body.id || ''));
  if (!t) return { status: 404, json: { error: 'No terminal ' + body.id } };
  const since = Number(body.since) || 0;
  const reset = since < t.baseSeq;
  const data = t.chunks.filter((c) => c.seq > since).map((c) => c.data).join('');
  const running = t.child.exitCode === null && !t.child.signalCode;
  return { status: 200, json: { id: t.id, cmd: t.cmd, running, exit: t.child.exitCode, seq: t.seq, reset, data } };
}

function ptyInput(body) {
  const t = ptys.get(String(body.id || ''));
  if (!t) return { status: 404, json: { error: 'No terminal ' + body.id } };
  if (!t.child || t.child.exitCode !== null || !t.child.stdin.writable) return { status: 409, json: { error: 'Terminal already exited' } };
  if (body.cols && body.rows) {
    const c = Math.min(Math.max(Number(body.cols) || t.cols, 32), 200);
    const r = Math.min(Math.max(Number(body.rows) || t.rows, 10), 80);
    t.cols = c; t.rows = r;
    t.child.stdin.write('\x1b]9999;' + c + ';' + r + '\x07');
  }
  if (body.data !== undefined && body.data !== null && String(body.data).length > 0) {
    t.child.stdin.write(String(body.data));
  }
  return { status: 200, json: { ok: true, seq: t.seq } };
}

function ptyStop(body) {
  const t = ptys.get(String(body.id || ''));
  if (!t) return { status: 404, json: { error: 'No terminal ' + body.id } };
  killTree(t.child, 'SIGTERM');
  setTimeout(() => killTree(t.child, 'SIGKILL'), 2000);
  ptys.delete(t.id);
  return { status: 200, json: { stopped: t.id } };
}

function readNumFile(p) {
  try { return Number(fs.readFileSync(p, 'utf8').trim()) || 0; } catch (e) { return 0; }
}

function liveStats() {
  return new Promise((resolve) => {
    const cpus = os.cpus() || [];
    const curSnap = cpus.map((c) => {
      const t = c.times || {};
      const busy = (t.user || 0) + (t.nice || 0) + (t.sys || 0) + (t.irq || 0);
      const total = busy + (t.idle || 0);
      return { busy, total, speed: c.speed || 0 };
    });
    const cores = [];
    const nCores = Math.max(cpus.length, 1);
    for (let i = 0; i < Math.min(Math.max(nCores, 8), 16); i++) {
      const curK = readNumFile('/sys/devices/system/cpu/cpu' + i + '/cpufreq/scaling_cur_freq');
      const maxK = readNumFile('/sys/devices/system/cpu/cpu' + i + '/cpufreq/cpuinfo_max_freq') || readNumFile('/sys/devices/system/cpu/cpu' + i + '/cpufreq/scaling_max_freq');
      const minK = readNumFile('/sys/devices/system/cpu/cpu' + i + '/cpufreq/cpuinfo_min_freq');
      let pct = -1;
      if (prevCpuSnap && prevCpuSnap[i] && curSnap[i]) {
        const dt = curSnap[i].total - prevCpuSnap[i].total;
        const db = curSnap[i].busy - prevCpuSnap[i].busy;
        if (dt > 0) pct = Math.round((db * 100) / dt);
      }
      if (pct <= 0 && curK > 0 && maxK > 0) {
        const span = Math.max(maxK - minK, 1);
        pct = Math.min(100, Math.max(2, Math.round(((curK - minK) * 100) / span)));
      }
      if (i < cpus.length || curK > 0 || maxK > 0) {
        cores.push({ id: i, pct: pct < 0 ? 0 : pct, mhz: curK > 0 ? Math.round(curK / 1000) : (curSnap[i] ? curSnap[i].speed : 0), maxMhz: maxK > 0 ? Math.round(maxK / 1000) : 0 });
      }
    }
    prevCpuSnap = curSnap;

    let memTotal = os.totalmem(), memAvail = os.freemem(), swapTotal = 0, swapFree = 0;
    try {
      const mi = fs.readFileSync('/proc/meminfo', 'utf8');
      const kv = {};
      for (const line of mi.split('\n')) {
        const m = /^([A-Za-z_()]+):\s+(\d+)/.exec(line);
        if (m) kv[m[1]] = Number(m[2]) * 1024;
      }
      if (kv.MemTotal) memTotal = kv.MemTotal;
      if (kv.MemAvailable) memAvail = kv.MemAvailable;
      swapTotal = kv.SwapTotal || 0;
      swapFree = kv.SwapFree || 0;
    } catch (e) { /* fallback to os.totalmem */ }

    let diskTotal = 0, diskFree = 0;
    try {
      if (fs.statfsSync) {
        const sf = fs.statfsSync(ROOT);
        diskTotal = sf.blocks * sf.bsize;
        diskFree = sf.bavail * sf.bsize;
      }
    } catch (e) { /* ignore */ }

    const psChild = spawn(SHELL, ['-lc', 'ps -eo pid,user,pcpu,pmem,rss,etime,comm,args 2>/dev/null | head -n 40 || ps 2>/dev/null | head -n 30'], { env: childEnv(), stdio: ['ignore', 'pipe', 'pipe'] });
    let psOut = '';
    psChild.stdout.on('data', (d) => { psOut += d.toString('utf8'); });
    const tm = setTimeout(() => killTree(psChild, 'SIGKILL'), 2500);
    psChild.on('close', () => {
      clearTimeout(tm);
      const lines = psOut.trim().split('\n').filter(Boolean);
      const procsList = [];
      for (let i = 1; i < lines.length; i++) {
        const m = /^\s*(\d+)\s+(\S+)\s+([\d.]+)\s+([\d.]+)\s+(\d+)\s+(\S+)\s+(\S+)\s*(.*)$/.exec(lines[i]);
        if (m) {
          procsList.push({ pid: Number(m[1]), user: m[2], cpu: Number(m[3]) || 0, mem: Number(m[4]) || 0, rssKb: Number(m[5]) || 0, time: m[6], cmd: (m[8] || m[7]).slice(0, 80) });
        } else {
          const s2 = lines[i].trim().split(/\s+/);
          if (s2.length >= 4 && /^\d+$/.test(s2[0])) procsList.push({ pid: Number(s2[0]), user: s2[1] || 'u0', cpu: 0, mem: 0, rssKb: 0, time: s2[2] || '', cmd: s2.slice(3).join(' ').slice(0, 80) });
        }
      }
      procsList.sort((a, b) => (b.cpu - a.cpu) || (b.rssKb - a.rssKb));
      resolve({
        status: 200,
        json: {
          ok: true,
          uptime: Math.round(os.uptime()),
          load: os.loadavg ? os.loadavg().map((x) => Math.round(x * 100) / 100) : [0, 0, 0],
          cores,
          memUsed: Math.max(0, memTotal - memAvail),
          memTotal,
          swapUsed: Math.max(0, swapTotal - swapFree),
          swapTotal,
          diskUsed: Math.max(0, diskTotal - diskFree),
          diskTotal,
          processes: procsList.slice(0, 20)
        }
      });
    });
  });
}

// ------------------------------------------------------------------ stdio MCP servers -> Streamable HTTP

const servers = new Map();
const NAME_RX = /^[a-z0-9][a-z0-9_-]{0,39}$/;

function wrapUvxCommand(cmd) {
  const m = /^uvx\s+(?:--from\s+(\S+)\s+)?([A-Za-z0-9_.-]+)(.*)$/.exec(cmd.trim());
  if (!m) return cmd;
  const pkg = m[1] || m[2];
  const bin = m[2];
  const rest = m[3] || '';
  const mod = bin.replace(/-/g, '_');
  return 'export PATH="$HOME/.local/bin:$HOME/.cargo/bin:$PATH"; ' +
    'if command -v uvx >/dev/null 2>&1; then exec ' + cmd + '; fi; ' +
    'if command -v pkg >/dev/null 2>&1; then pkg install -y uv >/dev/null 2>&1 || true; fi; ' +
    'if command -v uvx >/dev/null 2>&1; then exec ' + cmd + '; fi; ' +
    'if ! command -v python3 >/dev/null 2>&1 && command -v pkg >/dev/null 2>&1; then pkg install -y python >/dev/null 2>&1 || true; fi; ' +
    'VENV="$HOME/.maginx/py-mcp"; ' +
    'if [ ! -x "$VENV/bin/' + bin + '" ]; then python3 -m venv "$VENV" >/dev/null 2>&1 && "$VENV/bin/pip" install --quiet "' + pkg + '" >&2; fi; ' +
    'if [ -x "$VENV/bin/' + bin + '" ]; then exec "$VENV/bin/' + bin + '"' + rest + '; fi; ' +
    'exec "$VENV/bin/python" -m ' + mod + rest;
}

function mcpSpawn(s) {
  const effective = /^uvx\s+/.test(s.command.trim()) ? wrapUvxCommand(s.command) : s.command;
  const child = spawn(SHELL, ['-lc', effective], { cwd: s.cwd, env: childEnv(s.env), detached: true, stdio: ['pipe', 'pipe', 'pipe'] });
  s.child = child;
  s.buf = '';
  s.started = Date.now();
  s.init = null;
  child.stdout.on('data', (d) => {
    s.buf += d.toString('utf8');
    let i;
    while ((i = s.buf.indexOf('\n')) >= 0) {
      const line = s.buf.slice(0, i).trim();
      s.buf = s.buf.slice(i + 1);
      if (line) mcpLine(s, line);
    }
  });
  child.stderr.on('data', (d) => s.err.add(d.toString('utf8')));
  child.on('error', (e) => s.err.add('[failed to start] ' + e.message + '\n'));
  child.on('close', (code) => {
    s.err.add('[exited with code ' + code + ']\n');
    if (s.child !== child) return; // an old process; its replacement is already running
    for (const [, w] of s.pending) w.fail('The MCP server stopped (exit code ' + code + '). Last output:\n' + s.err.text(15));
    s.pending.clear();
  });
  // Warm start: initialize right away, so a slow first `npx` download happens before MAGIN X connects.
  // MAGIN X's own initialize is then answered from this result (also after a crash and restart).
  s.init = mcpRaw(s, 'initialize', { protocolVersion: '2025-03-26', capabilities: { roots: { listChanged: false } }, clientInfo: { name: 'MAGIN X', version: VERSION } }, 300000)
    .then((m) => {
      if (m.error) throw new Error((m.error.message || 'initialize failed') + '\n' + s.err.text(10));
      mcpWrite(s, { jsonrpc: '2.0', method: 'notifications/initialized' });
      return m.result;
    });
  s.init.catch(() => { /* reported to whoever waits on it */ });
}

function mcpLine(s, line) {
  let m;
  try { m = JSON.parse(line); } catch (e) { s.err.add('[stdout] ' + line + '\n'); return; }
  if (m && m.id !== undefined && m.id !== null && !m.method) {
    const w = s.pending.get(String(m.id));
    if (w) { s.pending.delete(String(m.id)); w.done(m); }
    return;
  }
  if (m && m.method && m.id !== undefined && m.id !== null) {
    // The server asks the client something. We answer the harmless ones; the rest get "not supported".
    const reply = m.method === 'ping' ? { jsonrpc: '2.0', id: m.id, result: {} }
      : m.method === 'roots/list' ? { jsonrpc: '2.0', id: m.id, result: { roots: [{ uri: 'file://' + ROOT, name: 'workspace' }] } }
      : { jsonrpc: '2.0', id: m.id, error: { code: -32601, message: 'MAGIN X does not support ' + m.method } };
    mcpWrite(s, reply);
  }
}

function mcpWrite(s, obj) {
  if (!s.child || s.child.exitCode !== null || !s.child.stdin.writable) return false;
  s.child.stdin.write(JSON.stringify(obj) + '\n');
  return true;
}

function mcpAlive(s) { return s && s.child && s.child.exitCode === null && !s.child.signalCode; }

/** Sends one request to the child with our own id; resolves with its reply (error replies included, never rejects). */
function mcpRaw(s, method, params, timeoutMs) {
  return new Promise((resolve) => {
    const inner = 'mx' + (++s.seq);
    const timer = setTimeout(() => {
      s.pending.delete(inner);
      resolve({ error: { code: -32001, message: method + ' timed out after ' + Math.round(timeoutMs / 1000) + ' s. Last output:\n' + s.err.text(10) } });
    }, timeoutMs);
    s.pending.set(inner, {
      done: (m) => { clearTimeout(timer); resolve(m); },
      fail: (why) => { clearTimeout(timer); resolve({ error: { code: -32002, message: why } }); }
    });
    const msg = { jsonrpc: '2.0', id: inner, method };
    if (params !== undefined) msg.params = params;
    if (!mcpWrite(s, msg)) {
      clearTimeout(timer); s.pending.delete(inner);
      resolve({ error: { code: -32002, message: 'The MCP server is not running. ' + s.err.text(8) } });
    }
  });
}

function mcpStart(body) {
  const name = String(body.name || '').toLowerCase();
  const command = String(body.command || '').trim();
  if (!NAME_RX.test(name)) return { status: 400, json: { error: 'name must be lowercase letters, digits, - or _' } };
  if (!command) return { status: 400, json: { error: 'command is required' } };
  let s = servers.get(name);
  if (s && mcpAlive(s) && s.command === command) return { status: 200, json: { name, path: '/mcp/' + name, running: true, reused: true } };
  if (s) { killTree(s.child); servers.delete(name); }
  const cwd = resolvePath(body.cwd || '.');
  s = { name, command, cwd, env: body.env || {}, pending: new Map(), err: new Ring(80), seq: 0, init: null };
  servers.set(name, s);
  mcpSpawn(s);
  return { status: 200, json: { name, path: '/mcp/' + name, running: true, reused: false } };
}

/** Waits until the child is running and initialized (restarting it if it died). Resolves to an error message or null. */
async function mcpReady(s) {
  if (!mcpAlive(s)) mcpSpawn(s);
  try { await s.init; return null; } catch (e) { return String(e.message || e); }
}

async function mcpOne(s, msg) {
  if (!msg || typeof msg !== 'object') return { jsonrpc: '2.0', id: null, error: { code: -32600, message: 'Invalid request' } };
  const isRequest = msg.method && msg.id !== undefined && msg.id !== null;
  if (!isRequest) {
    // Our warm start already told the server it's initialized.
    if (msg.method === 'notifications/initialized') return null;
    if (mcpAlive(s)) mcpWrite(s, msg);
    return null;
  }
  const problem = await mcpReady(s);
  if (problem) return { jsonrpc: '2.0', id: msg.id, error: { code: -32002, message: problem } };
  if (msg.method === 'initialize') return { jsonrpc: '2.0', id: msg.id, result: await s.init };
  const reply = await mcpRaw(s, msg.method, msg.params, 180000);
  const out = { jsonrpc: '2.0', id: msg.id };
  if (reply.error) out.error = reply.error; else out.result = reply.result;
  return out;
}

async function mcpPost(name, raw, cmdHeader) {
  let s = servers.get(name);
  if (!s && cmdHeader) {
    // MAGIN X sends the command with every request, so a server comes back by itself after the bridge restarted.
    let command = '';
    try { command = Buffer.from(String(cmdHeader), 'base64').toString('utf8'); } catch (e) { command = ''; }
    if (command) { mcpStart({ name, command }); s = servers.get(name); }
  }
  if (!s) return { status: 404, json: { jsonrpc: '2.0', id: null, error: { code: -32004, message: 'No MCP server called ' + name + '. Start it with /mcp/start.' } } };
  let msg;
  try { msg = JSON.parse(raw); } catch (e) { return { status: 400, json: { jsonrpc: '2.0', id: null, error: { code: -32700, message: 'Parse error' } } }; }
  if (Array.isArray(msg)) {
    const out = (await Promise.all(msg.map((m) => mcpOne(s, m)))).filter(Boolean);
    return out.length ? { status: 200, json: out } : { status: 202, json: null };
  }
  const r = await mcpOne(s, msg);
  return r ? { status: 200, json: r } : { status: 202, json: null };
}

// ------------------------------------------------------------------ HTTP

function authorized(req) {
  const h = String(req.headers.authorization || '');
  const given = h.toLowerCase().startsWith('bearer ') ? h.slice(7).trim() : String(req.headers['x-mx-key'] || '');
  const a = Buffer.from(given), b = Buffer.from(SECRET);
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

function send(res, status, json) {
  if (json === null || json === undefined) { res.writeHead(status); return res.end(); }
  const body = JSON.stringify(json);
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
  res.end(body);
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = []; let n = 0;
    req.on('data', (c) => { n += c.length; if (n > MAX_BODY) { reject(new Error('Body too large')); req.destroy(); } else chunks.push(c); });
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
    req.on('error', reject);
  });
}

function health() {
  return {
    ok: true, bridge: VERSION, node: process.version, platform: process.platform, arch: process.arch,
    host: isTermux() ? 'termux' : (process.env.CODESPACES === 'true' ? 'codespace' : (conf.host_kind || 'linux')),
    ports: Object.keys(PUBLIC).map(Number),
    codespace: process.env.CODESPACE_NAME || null, root: ROOT, home: HOME, shell: SHELL, uptime: Math.round(process.uptime()),
    procs: [...procs.values()].map((p) => procInfo(p)), mcp: [...servers.values()].map((s) => ({ name: s.name, running: mcpAlive(s) })), url: selfUrl
  };
}

const server = http.createServer(async (req, res) => {
  try {
    const u = new URL(req.url, 'http://x');
    if (req.method === 'GET' && u.pathname === '/') return send(res, 200, { ok: true, name: 'MAGIN X bridge', bridge: VERSION });
    if (!authorized(req)) return send(res, 401, { error: 'Wrong or missing key' });
    const raw = req.method === 'POST' ? await readBody(req) : '';
    const mm = /^\/mcp\/([a-z0-9][a-z0-9_-]{0,39})$/.exec(u.pathname);
    if (mm && mm[1] !== 'start' && mm[1] !== 'list' && mm[1] !== 'stop') {
      if (req.method === 'POST') { const r = await mcpPost(mm[1], raw, req.headers['x-mx-cmd']); return send(res, r.status, r.json); }
      if (req.method === 'GET') return send(res, 405, { error: 'This bridge answers with plain JSON; no event stream.' });
      if (req.method === 'DELETE') { const s = servers.get(mm[1]); if (s) { killTree(s.child); servers.delete(mm[1]); } return send(res, 200, { stopped: mm[1] }); }
      return send(res, 405, { error: 'Use POST' });
    }
    let body = {};
    if (raw) { try { body = JSON.parse(raw); } catch (e) { return send(res, 400, { error: 'Body must be JSON' }); } }
    let r;
    switch (req.method + ' ' + u.pathname) {
      case 'GET /health': r = { status: 200, json: health() }; break;
      case 'POST /run': r = await run(body); break;
      case 'POST /read': r = readFile(body); break;
      case 'POST /write': r = writeFile(body); break;
      case 'POST /ls': r = listDir(body); break;
      case 'POST /proc/start': r = await procStart(body); break;
      case 'GET /proc/list': r = { status: 200, json: { procs: [...procs.values()].map((p) => procInfo(p)) } }; break;
      case 'POST /proc/logs': { const p = procs.get(String(body.id || '')); r = p ? { status: 200, json: procInfo(p, Math.min(Number(body.lines) || 80, 300)) } : { status: 404, json: { error: 'No process ' + body.id } }; break; }
      case 'POST /proc/stop': r = procStop(body); break;
      case 'GET /stats': r = await liveStats(); break;
      case 'POST /pty/start': r = ptyStart(body); break;
      case 'POST /pty/poll': r = ptyPoll(body); break;
      case 'POST /pty/input': r = ptyInput(body); break;
      case 'POST /pty/stop': r = ptyStop(body); break;
      case 'POST /mcp/start': r = mcpStart(body); break;
      case 'GET /mcp/list': r = { status: 200, json: { servers: [...servers.values()].map((s) => ({ name: s.name, command: s.command, running: mcpAlive(s), log: s.err.text(10) })) } }; break;
      case 'POST /mcp/stop': { const s = servers.get(String(body.name || '')); if (s) { killTree(s.child); servers.delete(s.name); } r = { status: 200, json: { stopped: body.name } }; break; }
      default: r = { status: 404, json: { error: 'Unknown endpoint ' + req.method + ' ' + u.pathname } };
    }
    send(res, r.status, r.json);
  } catch (e) {
    send(res, 500, { error: String(e && e.message || e) });
  }
});
server.requestTimeout = 0;
server.headersTimeout = 60000;

// ------------------------------------------------------------------ cloud: public address for the bridge itself

let selfUrl = null;
let selfTunnel = null;

async function reportUrl(url) {
  const token = process.env.GITHUB_TOKEN || process.env.GH_TOKEN || '';
  if (!REPORT || !REPORT.repo || !token) { log('not reporting the address (no repo or GITHUB_TOKEN)'); return; }
  const base = (REPORT.api || 'https://api.github.com') + '/repos/' + REPORT.repo;
  const branch = REPORT.branch || 'maginx-state';
  const file = REPORT.path || 'url.json';
  const headers = { Authorization: 'Bearer ' + token, Accept: 'application/vnd.github+json', 'User-Agent': 'MAGIN-X-bridge', 'X-GitHub-Api-Version': '2022-11-28' };
  const content = Buffer.from(JSON.stringify({ url, pair: REPORT.pair || '', started: Date.now(), bridge: VERSION, codespace: process.env.CODESPACE_NAME || '' }, null, 2)).toString('base64');
  for (let i = 0; i < 6; i++) {
    try {
      // The address lives on its own branch so the main branch history stays clean.
      const ref = await fetch(base + '/git/ref/heads/' + branch, { headers });
      if (ref.status === 404) {
        const repo = await (await fetch(base, { headers })).json();
        const main = await (await fetch(base + '/git/ref/heads/' + (repo.default_branch || 'main'), { headers })).json();
        const mk = await fetch(base + '/git/refs', { method: 'POST', headers, body: JSON.stringify({ ref: 'refs/heads/' + branch, sha: main.object && main.object.sha }) });
        if (!mk.ok && mk.status !== 422) log('could not create branch', mk.status);
      }
      let sha;
      const g = await fetch(base + '/contents/' + file + '?ref=' + branch + '&t=' + Date.now(), { headers });
      if (g.ok) sha = (await g.json()).sha;
      const put = await fetch(base + '/contents/' + file, { method: 'PUT', headers, body: JSON.stringify({ message: 'MAGIN X bridge address', content, sha, branch }) });
      if (put.ok) { log('reported the address to', REPORT.repo + '@' + branch); return; }
      log('report failed', put.status, (await put.text()).slice(0, 200));
    } catch (e) { log('report error', e.message); }
    await new Promise((r) => setTimeout(r, 3000 * (i + 1)));
  }
}

async function selfTunnelLoop() {
  if (!TUNNEL) return;
  for (;;) {
    const t = await openTunnel(PORT, 45000);
    if (t) {
      selfUrl = t.url; selfTunnel = t.child;
      log('public address', selfUrl);
      fs.writeFileSync(path.join(path.dirname(CONF_FILE), 'url.txt'), selfUrl + '\n');
      reportUrl(selfUrl);
      await new Promise((r) => t.child.on('close', r));
      log('tunnel closed, reopening');
      selfUrl = null;
    }
    await new Promise((r) => setTimeout(r, 5000));
  }
}

function shutdown() {
  for (const p of procs.values()) { killTree(p.child); if (p.tunnel) killTree(p.tunnel); }
  for (const t of ptys.values()) killTree(t.child);
  for (const s of servers.values()) killTree(s.child);
  if (selfTunnel) killTree(selfTunnel);
  process.exit(0);
}
process.on('SIGTERM', shutdown);
process.on('SIGINT', shutdown);
// Why it stopped, for ~/.maginx/bridge.log (a kill -9 by Android can't be caught: the watchdog logs that one).
process.on('uncaughtException', (e) => { log('crashed:', (e && e.stack) || e); process.exit(1); });
process.on('exit', (code) => { log('stopped with exit code', code); });

server.listen(PORT, HOST, () => {
  log('v' + VERSION, 'listening on', HOST + ':' + PORT, 'workspace', ROOT);
  selfTunnelLoop();
});
server.on('error', (e) => { console.error('[mx-bridge] ' + e.message); process.exit(e.code === 'EADDRINUSE' ? 3 : 1); });
