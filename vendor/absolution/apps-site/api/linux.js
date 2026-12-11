// MAGIN X cloud Linux: https://maginx-apps.vercel.app/api/linux
// The owner's Vercel Sandbox (free Hobby quota; Vercel pauses it at the limit and never bills). Each session is a fresh
// Linux VM running mx-bridge.js. Supabase decides who may start one (Owner Console switch + monthly minutes).
//
//   POST {action:"start",  install}  -> {ok, url, secret, minutes_left, expires, ports, cloud:true}
//   POST {action:"stop",   install}  -> {ok, stopped}
//   POST {action:"status", install}  -> {ok, cloud, minutes, minutes_left, active}
//   POST {action:"stop_all", key}    -> owner kill switch (Owner Console key)
//   GET                              -> {ok, sdk, oidc, bridge, api} health check, no secrets
//   GET ?get=termux-paste.sh|mx-bridge.js|watchdog.sh -> the Termux paste-mode setup script / the bridge (public files)
// MX_LINUX_API (Vercel env var, same value as admin_private.config 'mx_linux_api'): only this function may begin,
// record or end sessions, so nobody can fill the shared monthly minutes by calling Supabase directly.
const crypto = require("crypto");
const fs = require("fs");
const path = require("path");

const SUPABASE = "https://ykutypzblaanhvxzrmar.supabase.co";
const KEY = "sb_publishable_AsnfV4X9pxGyUzEoa8h8yA_pJvjLh4W"; // publishable (public) key: can only call the public RPCs
const BRIDGE_PORT = 8765;
const APP_PORTS = [3000, 5173, 8080];
const DIR = "/vercel/sandbox/.maginx";
const ROOT = "/vercel/sandbox/maginx";

// @vercel/sandbox is pinned to 4.0.0 and loaded with import(): its CommonJS build (and @vercel/drives in 4.1+) require()
// the ESM-only @workflow/serde, which Vercel's Node runtime refuses (ERR_REQUIRE_ESM). The ESM build imports it fine.
let SandboxClass = null;
async function sdk() {
  if (!SandboxClass) SandboxClass = (await import("@vercel/sandbox")).Sandbox;
  return SandboxClass;
}
/** Tests swap the SDK and Supabase for fakes. */
function _set(fakes) {
  if (fakes.Sandbox) SandboxClass = fakes.Sandbox;
  if (fakes.rpc) rpc = fakes.rpc;
  if (fakes.fetch) httpFetch = fakes.fetch;
  if (fakes.wait !== undefined) WAIT_MS = fakes.wait;
  if (fakes.api !== undefined) API_KEY = fakes.api;
}
let WAIT_MS = 1000;
let API_KEY = process.env.MX_LINUX_API || "";
let httpFetch = (...a) => fetch(...a);

let rpc = async (fn, args) => {
  const r = await fetch(`${SUPABASE}/rest/v1/rpc/${fn}`, {
    method: "POST",
    headers: { apikey: KEY, Authorization: `Bearer ${KEY}`, "Content-Type": "application/json" },
    body: JSON.stringify(args),
  });
  let o = null;
  try { o = await r.json(); } catch (_) { /* below */ }
  if (!r.ok || !o) throw new Error("MAGIN X's database didn't answer (HTTP " + r.status + ").");
  return o;
};

/** Files anyone may download with GET ?get=<name> (no secrets in them). */
const PUBLIC_FILES = ["termux-paste.sh", "mx-bridge.js", "watchdog.sh"];

let bridgeSource = null;
function bridge() {
  if (bridgeSource == null) bridgeSource = fs.readFileSync(path.join(__dirname, "..", "linux", "mx-bridge.js"), "utf8");
  return bridgeSource;
}

function send(res, status, o) {
  res.statusCode = status;
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", "no-store");
  res.end(JSON.stringify(o));
}

async function readBody(req) {
  if (req.body && typeof req.body === "object") return req.body;
  if (typeof req.body === "string") { try { return JSON.parse(req.body); } catch (_) { return {}; } }
  const chunks = [];
  let size = 0;
  for await (const c of req) { size += c.length; if (size > 20000) break; chunks.push(c); }
  try { return JSON.parse(Buffer.concat(chunks).toString("utf8") || "{}"); } catch (_) { return {}; }
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/** Polls the bridge's public GET / until it answers. */
async function waitForBridge(url, ms) {
  const until = Date.now() + ms;
  while (Date.now() < until) {
    try {
      const r = await httpFetch(url.replace(/\/$/, "") + "/", { signal: AbortSignal.timeout(4000) });
      if (r.ok) return true;
    } catch (_) { /* not up yet */ }
    await sleep(WAIT_MS);
  }
  return false;
}

async function stopNames(names) {
  const S = await sdk();
  await Promise.all((names || []).map(async (name) => {
    try { const s = await S.get({ name }); await s.stop(); } catch (_) { /* already gone */ }
  }));
}

async function start(install) {
  const b = await rpc("mx_linux_begin", { p_install: install, p_api: API_KEY });
  if (!b.ok) return { status: 403, body: { ok: false, error: b.error || "Not allowed." } };
  if (b.reuse && b.url && b.secret) {
    if (await waitForBridge(b.url, 5000)) {
      return { status: 200, body: { ok: true, url: b.url, secret: b.secret, minutes_left: b.minutes_left, expires: b.expires, ports: b.ports || APP_PORTS, cloud: true, reused: true } };
    }
    await rpc("mx_linux_end", { p_install: install, p_api: API_KEY }).catch(() => null);
  }
  const minutes = Math.max(1, Math.min(45, Number(b.session_minutes) || 15));
  const S = await sdk();
  let sbx;
  try {
    sbx = await S.create({
      ports: [BRIDGE_PORT, ...APP_PORTS],
      timeout: minutes * 60 * 1000,
      resources: { vcpus: 2 },
      persistent: false,
      tags: { app: "maginx", kind: "linux" },
    });
  } catch (e) {
    const m = String((e && e.message) || e);
    const quota = /quota|limit|exceed|paused|402|429/i.test(m);
    return { status: 503, body: { ok: false, error: quota ? "The MAGIN X cloud is out of free time for now. Termux and your GitHub Codespace still work." : "Couldn't start a cloud Linux: " + m.slice(0, 200) } };
  }
  try {
    const secret = crypto.randomBytes(24).toString("hex");
    const pub = {};
    for (const p of APP_PORTS) pub[String(p)] = sbx.domain(p);
    const url = sbx.domain(BRIDGE_PORT);
    const conf = { port: BRIDGE_PORT, host: "0.0.0.0", secret, root: ROOT, public: pub, host_kind: "cloud" };
    await sbx.writeFiles([
      { path: DIR + "/mx-bridge.js", content: bridge() },
      { path: DIR + "/bridge.json", content: JSON.stringify(conf), mode: 0o600 },
    ]);
    await sbx.runCommand({ cmd: "node", args: [DIR + "/mx-bridge.js"], env: { MX_CONF: DIR + "/bridge.json" }, detached: true });
    if (!(await waitForBridge(url, 25000))) throw new Error("The cloud Linux didn't answer in time.");
    const st = await rpc("mx_linux_started", { p_install: install, p_name: sbx.name, p_url: url.replace(/\/$/, ""), p_secret: secret, p_minutes: minutes, p_ports: APP_PORTS, p_api: API_KEY });
    if (!st.ok) throw new Error(st.error || "Couldn't record the session.");
    if (Array.isArray(st.old) && st.old.length) stopNames(st.old.filter((n) => n !== sbx.name));
    return { status: 200, body: { ok: true, url: url.replace(/\/$/, ""), secret, minutes_left: Math.max(0, (Number(b.minutes_left) || 0)), expires: st.expires, ports: APP_PORTS, cloud: true } };
  } catch (e) {
    try { await sbx.stop(); } catch (_) { /* ignore */ }
    return { status: 502, body: { ok: false, error: String((e && e.message) || e).slice(0, 300) } };
  }
}

module.exports = async (req, res) => {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  if (req.method === "OPTIONS") { res.statusCode = 204; return res.end(); }
  if (req.method === "GET") {
    // ?get=termux-paste.sh / mx-bridge.js: the Termux paste-mode setup (Google Play Termux can't take app commands).
    const want = new URL(req.url || "/", "http://x").searchParams.get("get");
    if (want != null) {
      if (!PUBLIC_FILES.includes(want)) return send(res, 404, { ok: false, error: "No such file" });
      let text;
      try { text = want === "mx-bridge.js" ? bridge() : fs.readFileSync(path.join(__dirname, "..", "linux", want), "utf8"); } catch (_) { return send(res, 500, { ok: false, error: "File missing" }); }
      res.statusCode = 200;
      res.setHeader("Content-Type", (want.endsWith(".js") ? "application/javascript" : "text/x-shellscript") + "; charset=utf-8");
      res.setHeader("Cache-Control", "public, max-age=60");
      return res.end(text);
    }
    let ok = true, why;
    try { await sdk(); } catch (e) { ok = false; why = String((e && (e.code || "") + " " + e.message) || e).slice(0, 240); }
    return send(res, 200, { ok: true, sdk: ok, sdk_error: why, node: process.version, oidc: !!(process.env.VERCEL_OIDC_TOKEN || (req.headers && req.headers["x-vercel-oidc-token"])), bridge: (() => { try { return bridge().length > 1000; } catch (_) { return false; } })(), api: API_KEY.length >= 32 });
  }
  if (req.method !== "POST") return send(res, 405, { ok: false, error: "POST only" });
  const body = await readBody(req);
  const action = String(body.action || "");
  const install = String(body.install || "");
  try {
    if (action === "stop_all") {
      const r = await rpc("admin_mx_linux_end_all", { p_key: String(body.key || "") });
      if (!r.ok) return send(res, 403, r);
      await stopNames(r.names);
      return send(res, 200, { ok: true, stopped: (r.names || []).length });
    }
    if (!/^[0-9a-f-]{16,40}$/.test(install)) return send(res, 400, { ok: false, error: "Update MAGIN X and try again." });
    if (action === "status") return send(res, 200, await rpc("mx_linux_status", { p_install: install }));
    if (action === "stop") {
      const r = await rpc("mx_linux_end", { p_install: install, p_api: API_KEY });
      if (!r.ok) return send(res, 403, r);
      await stopNames(r.names);
      return send(res, 200, { ok: true, stopped: (r.names || []).length });
    }
    if (action === "start") { const r = await start(install); return send(res, r.status, r.body); }
    return send(res, 400, { ok: false, error: "Unknown action" });
  } catch (e) {
    return send(res, 500, { ok: false, error: String((e && e.message) || e).slice(0, 300) });
  }
};
module.exports._set = _set;
