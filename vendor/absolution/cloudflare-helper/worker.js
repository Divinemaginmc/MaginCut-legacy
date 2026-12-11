// MAGIN X Cloudflare helper: a free Cloudflare Worker each person deploys to their own account.
//
//  GET  /                    public status (which features are switched on; never secrets)
//  POST /mcp                 MCP server (streamable HTTP, plain JSON replies: no SSE needed)
//  PUT  /tg/files?name=x     Storage Pool: store a file in your Telegram channel -> {ok, file_id, size}
//  GET  /tg/files/<file_id>  Storage Pool: read it back
//
// Everything except GET / needs  Authorization: Bearer <MX_KEY>.
// Settings (Workers → your worker → Settings → Variables and secrets):
//   MX_KEY        secret, required, 20+ characters
//   TG_BOT_TOKEN  secret, optional: a bot from @BotFather (Telegram storage + messages)
//   TG_CHAT_ID    optional: the channel/chat the bot posts to (e.g. -1001234567890)
//   MX_KV         KV namespace binding, optional: notes + the scheduled pings list
// A Cron Trigger (wrangler.toml) runs the scheduled pings, e.g. to keep a free Supabase project from pausing.

const VERSION = "1.0.0";
const PROTOCOL = "2025-06-18";
const MAX_FETCH = 2_000_000; // bytes read from a fetched page
const MAX_TG_UP = 50 * 1024 * 1024; // Telegram bots can upload 50 MB
const MAX_TG_INLINE = 1024 * 1024; // telegram_get_file returns at most 1 MB to the AI (free Workers have little CPU time)
const PINGS_KEY = "cron:pings";

const json = (o, status = 200, extra = {}) =>
  new Response(JSON.stringify(o), { status, headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store", ...extra } });

function features(env) {
  return { kv: !!env.MX_KV, telegram: !!(env.TG_BOT_TOKEN && env.TG_CHAT_ID), key: !!(env.MX_KEY && String(env.MX_KEY).length >= 20) };
}

/** Constant-time compare so the key can't be guessed byte by byte. */
function sameKey(a, b) {
  const x = new TextEncoder().encode(String(a || ""));
  const y = new TextEncoder().encode(String(b || ""));
  let diff = x.length ^ y.length;
  for (let i = 0; i < Math.max(x.length, y.length); i++) diff |= (x[i] || 0) ^ (y[i] || 0);
  return diff === 0;
}

function authorized(req, env) {
  const key = String(env.MX_KEY || "");
  if (key.length < 20) return false;
  const h = req.headers.get("Authorization") || "";
  const given = h.toLowerCase().startsWith("bearer ") ? h.slice(7).trim() : (req.headers.get("x-mx-key") || "");
  return sameKey(given, key);
}

// ------------------------------------------------------------------ small helpers

function b64encode(bytes) {
  let s = "";
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  return btoa(s);
}
function b64decode(str) {
  const bin = atob(String(str).replace(/\s+/g, ""));
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

async function readCapped(resp, max) {
  const reader = resp.body ? resp.body.getReader() : null;
  if (!reader) return { bytes: new Uint8Array(0), truncated: false };
  const chunks = [];
  let got = 0;
  let truncated = false;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    if (got + value.length > max) { chunks.push(value.subarray(0, max - got)); got = max; truncated = true; try { await reader.cancel(); } catch (_) {} break; }
    chunks.push(value);
    got += value.length;
  }
  const bytes = new Uint8Array(got);
  let o = 0;
  for (const c of chunks) { bytes.set(c, o); o += c.length; }
  return { bytes, truncated };
}

/** Rough HTML → text (titles, links and paragraphs survive; scripts and styles don't). */
function htmlToText(html) {
  return String(html)
    .replace(/<(script|style|noscript|svg|iframe)[\s\S]*?<\/\1>/gi, " ")
    .replace(/<!--[\s\S]*?-->/g, " ")
    .replace(/<a\s[^>]*href="([^"#][^"]*)"[^>]*>([\s\S]*?)<\/a>/gi, (_, href, t) => `${t.replace(/<[^>]+>/g, "").trim()} (${href})`)
    .replace(/<(br|\/p|\/div|\/li|\/h[1-6]|\/tr|\/section|\/article)\s*\/?>/gi, "\n")
    .replace(/<li[^>]*>/gi, "• ")
    .replace(/<h([1-6])[^>]*>/gi, (_, n) => "\n" + "#".repeat(Number(n)) + " ")
    .replace(/<[^>]+>/g, " ")
    .replace(/&nbsp;/g, " ").replace(/&amp;/g, "&").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"').replace(/&#39;/g, "'")
    .replace(/[ \t\f\v]+/g, " ")
    .replace(/\n\s*\n\s*\n+/g, "\n\n")
    .trim();
}

function safeUrl(raw) {
  let u;
  try { u = new URL(String(raw || "")); } catch (_) { throw new Error("That isn't a valid web address."); }
  if (u.protocol !== "https:" && u.protocol !== "http:") throw new Error("Only http and https addresses work.");
  const h = u.hostname.toLowerCase();
  if (h === "localhost" || h.endsWith(".local") || h.endsWith(".internal") || /^(127\.|10\.|192\.168\.|169\.254\.|0\.)/.test(h) || /^172\.(1[6-9]|2\d|3[01])\./.test(h) || h === "[::1]") {
    throw new Error("Private network addresses aren't allowed.");
  }
  return u;
}

// ------------------------------------------------------------------ Telegram

async function tg(env, method, body) {
  if (!env.TG_BOT_TOKEN || !env.TG_CHAT_ID) throw new Error("Telegram isn't set up on this helper (add TG_BOT_TOKEN and TG_CHAT_ID).");
  const r = await fetch(`https://api.telegram.org/bot${env.TG_BOT_TOKEN}/${method}`, body instanceof FormData
    ? { method: "POST", body }
    : { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body || {}) });
  let o = null;
  try { o = await r.json(); } catch (_) { /* below */ }
  if (!o || !o.ok) throw new Error("Telegram said: " + ((o && o.description) || "HTTP " + r.status));
  return o.result;
}

async function tgUpload(env, name, bytes, caption) {
  if (bytes.length > MAX_TG_UP) throw new Error("Telegram bots can store files up to 50 MB.");
  const fd = new FormData();
  fd.append("chat_id", String(env.TG_CHAT_ID));
  fd.append("disable_notification", "true");
  if (caption) fd.append("caption", String(caption).slice(0, 1000));
  fd.append("document", new Blob([bytes]), String(name || "file.bin").replace(/[\\/\r\n]/g, "_").slice(0, 120));
  const m = await tg(env, "sendDocument", fd);
  const doc = m.document || {};
  return { file_id: doc.file_id, unique_id: doc.file_unique_id, size: doc.file_size || bytes.length, message_id: m.message_id, name: doc.file_name || name };
}

async function tgDownload(env, fileId) {
  if (!/^[A-Za-z0-9_-]{10,200}$/.test(String(fileId || ""))) throw new Error("That isn't a Telegram file id.");
  const f = await tg(env, "getFile", { file_id: fileId });
  if (!f.file_path) throw new Error("Telegram can only send back files up to 20 MB.");
  const r = await fetch(`https://api.telegram.org/file/bot${env.TG_BOT_TOKEN}/${f.file_path}`);
  if (!r.ok) throw new Error("Telegram download failed (HTTP " + r.status + ").");
  return { resp: r, size: f.file_size || 0, path: f.file_path };
}

// ------------------------------------------------------------------ MCP tools

const TOOLS = [
  {
    name: "fetch_page",
    description: "Fetch a web page or API from Cloudflare's network (works when a site blocks phones or MAGIN X's own fetch). Returns readable text by default.",
    inputSchema: { type: "object", properties: { url: { type: "string" }, as: { type: "string", enum: ["text", "html", "json"], description: "text (default): HTML turned into readable text" }, max_chars: { type: "integer", description: "Default 40000" } }, required: ["url"] },
  },
  {
    name: "http_request",
    description: "Send any HTTP request (GET/POST/PUT/PATCH/DELETE) from Cloudflare with your own headers and body. Returns status, headers and body.",
    inputSchema: { type: "object", properties: { url: { type: "string" }, method: { type: "string" }, headers: { type: "object" }, body: { type: "string" } }, required: ["url"] },
  },
  { name: "kv_get", description: "Read a note saved in this helper's storage (Cloudflare KV).", inputSchema: { type: "object", properties: { key: { type: "string" } }, required: ["key"] } },
  { name: "kv_put", description: "Save a note in this helper's storage (Cloudflare KV, up to 1 MB). Optional ttl_seconds makes it expire.", inputSchema: { type: "object", properties: { key: { type: "string" }, value: { type: "string" }, ttl_seconds: { type: "integer" } }, required: ["key", "value"] } },
  { name: "kv_list", description: "List saved note keys, optionally starting with a prefix.", inputSchema: { type: "object", properties: { prefix: { type: "string" } } } },
  { name: "kv_delete", description: "Delete a saved note.", inputSchema: { type: "object", properties: { key: { type: "string" } }, required: ["key"] } },
  {
    name: "telegram_send_file",
    description: "Store a file in the user's private Telegram channel (free, up to 50 MB). Give text in `content` or bytes in `base64`. Returns a file_id to read it back later.",
    inputSchema: { type: "object", properties: { name: { type: "string" }, content: { type: "string" }, base64: { type: "string" }, caption: { type: "string" } }, required: ["name"] },
  },
  { name: "telegram_get_file", description: "Read back a file stored with telegram_send_file (up to 1 MB here; bigger files: GET /tg/files/<file_id>). Text files come back as text, others as base64.", inputSchema: { type: "object", properties: { file_id: { type: "string" } }, required: ["file_id"] } },
  { name: "telegram_send_message", description: "Send a message to the user's Telegram channel/chat (e.g. a reminder or a finished-task notice).", inputSchema: { type: "object", properties: { text: { type: "string" } }, required: ["text"] } },
  {
    name: "schedule_ping",
    description: "Add (or remove) a web address this helper visits every few hours, e.g. to keep a free Supabase or Render project awake. Needs KV.",
    inputSchema: { type: "object", properties: { url: { type: "string" }, remove: { type: "boolean" } }, required: ["url"] },
  },
  { name: "list_pings", description: "Show the scheduled pings and how the last visit went.", inputSchema: { type: "object", properties: {} } },
];

function needKv(env) { if (!env.MX_KV) throw new Error("This helper has no KV storage yet (add a KV namespace binding named MX_KV)."); }
function str(v, max, what) {
  const s = String(v == null ? "" : v);
  if (!s.trim()) throw new Error(what + " is missing.");
  if (s.length > max) throw new Error(what + " is too long.");
  return s;
}

async function callTool(name, a, env) {
  a = a || {};
  switch (name) {
    case "fetch_page": {
      const u = safeUrl(a.url);
      const r = await fetch(u.toString(), { headers: { "User-Agent": "Mozilla/5.0 (compatible; MAGIN-X-helper/" + VERSION + ")", Accept: "text/html,application/json;q=0.9,*/*;q=0.8" }, redirect: "follow" });
      const { bytes, truncated } = await readCapped(r, MAX_FETCH);
      const type = r.headers.get("content-type") || "";
      let body = new TextDecoder().decode(bytes);
      const as = a.as || (type.includes("json") ? "json" : "text");
      if (as === "text" && type.includes("html")) body = htmlToText(body);
      const max = Math.min(Math.max(Number(a.max_chars) || 40000, 1000), 200000);
      const cut = body.length > max;
      return `HTTP ${r.status} · ${type.split(";")[0] || "unknown"} · ${r.url}\n\n${body.slice(0, max)}${cut || truncated ? "\n\n[… cut]" : ""}`;
    }
    case "http_request": {
      const u = safeUrl(a.url);
      const method = String(a.method || "GET").toUpperCase();
      if (!/^(GET|POST|PUT|PATCH|DELETE|HEAD|OPTIONS)$/.test(method)) throw new Error("Unknown method " + method);
      const headers = {};
      if (a.headers && typeof a.headers === "object") for (const [k, v] of Object.entries(a.headers)) headers[k] = String(v);
      const r = await fetch(u.toString(), { method, headers, body: method === "GET" || method === "HEAD" ? undefined : (a.body == null ? undefined : String(a.body)) });
      const { bytes, truncated } = await readCapped(r, MAX_FETCH);
      const hs = [...r.headers].filter(([k]) => !/^(set-cookie|cf-|report-to|nel)/i.test(k)).slice(0, 30).map(([k, v]) => `${k}: ${v}`).join("\n");
      const text = new TextDecoder().decode(bytes);
      return `HTTP ${r.status}\n${hs}\n\n${text.slice(0, 100000)}${truncated || text.length > 100000 ? "\n[… cut]" : ""}`;
    }
    case "kv_get": {
      needKv(env);
      const v = await env.MX_KV.get("note:" + str(a.key, 400, "key"));
      return v == null ? `No note called "${a.key}".` : v;
    }
    case "kv_put": {
      needKv(env);
      const value = String(a.value == null ? "" : a.value);
      if (value.length > 1_000_000) throw new Error("Notes can be up to 1 MB.");
      const ttl = Number(a.ttl_seconds) || 0;
      await env.MX_KV.put("note:" + str(a.key, 400, "key"), value, ttl >= 60 ? { expirationTtl: Math.floor(ttl) } : undefined);
      return `Saved "${a.key}" (${value.length} characters${ttl >= 60 ? `, expires in ${Math.floor(ttl)} s` : ""}).`;
    }
    case "kv_list": {
      needKv(env);
      const r = await env.MX_KV.list({ prefix: "note:" + String(a.prefix || ""), limit: 200 });
      const keys = r.keys.map((k) => k.name.slice(5));
      return keys.length ? keys.join("\n") : "No notes yet.";
    }
    case "kv_delete": {
      needKv(env);
      await env.MX_KV.delete("note:" + str(a.key, 400, "key"));
      return `Deleted "${a.key}".`;
    }
    case "telegram_send_file": {
      const bytes = a.base64 ? b64decode(a.base64) : new TextEncoder().encode(String(a.content == null ? "" : a.content));
      if (!bytes.length) throw new Error("Give the file's text in `content` or its bytes in `base64`.");
      const f = await tgUpload(env, str(a.name, 120, "name"), bytes, a.caption);
      return `Stored "${f.name}" in Telegram (${f.size} bytes). file_id: ${f.file_id}`;
    }
    case "telegram_get_file": {
      const { resp, size } = await tgDownload(env, a.file_id);
      if (size > MAX_TG_INLINE) return `That file is ${size} bytes; download it from ${"/tg/files/" + a.file_id} instead.`;
      const { bytes } = await readCapped(resp, MAX_TG_INLINE);
      const text = new TextDecoder("utf-8", { fatal: false }).decode(bytes);
      const binary = text.includes("\uFFFD") || /[\x00-\x08\x0E-\x1F]/.test(text.slice(0, 4000));
      return binary ? `base64 (${bytes.length} bytes):\n${b64encode(bytes)}` : text;
    }
    case "telegram_send_message": {
      const m = await tg(env, "sendMessage", { chat_id: env.TG_CHAT_ID, text: str(a.text, 4000, "text") });
      return `Sent (message ${m.message_id}).`;
    }
    case "schedule_ping": {
      needKv(env);
      const u = safeUrl(a.url).toString();
      const list = JSON.parse((await env.MX_KV.get(PINGS_KEY)) || "[]");
      const next = a.remove ? list.filter((p) => p.url !== u) : list.some((p) => p.url === u) ? list : [...list, { url: u, added: Date.now() }];
      if (next.length > 20) throw new Error("Up to 20 scheduled pings.");
      await env.MX_KV.put(PINGS_KEY, JSON.stringify(next));
      return a.remove ? `Removed ${u}. ${next.length} left.` : `Will visit ${u} every few hours. ${next.length} scheduled.`;
    }
    case "list_pings": {
      needKv(env);
      const list = JSON.parse((await env.MX_KV.get(PINGS_KEY)) || "[]");
      if (!list.length) return "No scheduled pings.";
      return list.map((p) => `${p.url} · last: ${p.last ? new Date(p.last).toISOString() + " HTTP " + p.status : "not yet"}`).join("\n");
    }
    default:
      throw Object.assign(new Error("Unknown tool " + name), { rpc: -32602 });
  }
}

async function mcp(req, env) {
  let msg;
  try { msg = await req.json(); } catch (_) { return json({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "Parse error" } }, 400); }
  const batch = Array.isArray(msg);
  const out = [];
  for (const m of batch ? msg : [msg]) {
    if (!m || typeof m !== "object" || m.id === undefined || m.id === null) continue; // notifications get no reply
    const reply = (result) => out.push({ jsonrpc: "2.0", id: m.id, result });
    const fail = (code, message) => out.push({ jsonrpc: "2.0", id: m.id, error: { code, message } });
    try {
      switch (m.method) {
        case "initialize":
          reply({ protocolVersion: (m.params && m.params.protocolVersion) || PROTOCOL, capabilities: { tools: { listChanged: false } }, serverInfo: { name: "maginx-cloudflare-helper", version: VERSION } });
          break;
        case "ping": reply({}); break;
        case "tools/list": reply({ tools: TOOLS }); break;
        case "tools/call": {
          const p = m.params || {};
          try {
            const text = await callTool(p.name, p.arguments, env);
            reply({ content: [{ type: "text", text }] });
          } catch (e) {
            if (e.rpc) fail(e.rpc, e.message);
            else reply({ content: [{ type: "text", text: e.message || String(e) }], isError: true });
          }
          break;
        }
        default: fail(-32601, "Method not found: " + m.method);
      }
    } catch (e) { fail(-32603, e.message || String(e)); }
  }
  if (!out.length) return new Response(null, { status: 202 });
  return json(batch ? out : out[0]);
}

// ------------------------------------------------------------------ scheduled pings

async function runPings(env) {
  if (!env.MX_KV) return 0;
  const list = JSON.parse((await env.MX_KV.get(PINGS_KEY)) || "[]");
  for (const p of list) {
    try {
      const r = await fetch(p.url, { headers: { "User-Agent": "MAGIN-X-helper/" + VERSION + " (keep-alive)" } });
      p.status = r.status;
      try { await r.body?.cancel(); } catch (_) {}
    } catch (e) { p.status = 0; }
    p.last = Date.now();
  }
  await env.MX_KV.put(PINGS_KEY, JSON.stringify(list));
  return list.length;
}

// ------------------------------------------------------------------ entry

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";
    if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization, Content-Type, Mcp-Session-Id, Mcp-Protocol-Version", "Access-Control-Allow-Methods": "GET, POST, PUT, OPTIONS" } });
    if (path === "/" && req.method === "GET") {
      return json({ ok: true, name: "maginx-cloudflare-helper", version: VERSION, features: features(env), mcp: url.origin + "/mcp" }, 200, { "Access-Control-Allow-Origin": "*" });
    }
    if (!features(env).key) return json({ ok: false, error: "Set the MX_KEY secret (20+ characters) on this worker first." }, 503);
    if (!authorized(req, env)) return json({ ok: false, error: "Wrong or missing key." }, 401, { "WWW-Authenticate": "Bearer" });
    try {
      if (path === "/mcp") {
        if (req.method === "GET") return new Response("This server replies with plain JSON; no event stream.", { status: 405, headers: { Allow: "POST" } });
        if (req.method === "DELETE") return new Response(null, { status: 204 });
        if (req.method === "POST") return await mcp(req, env);
      }
      if (path === "/tg/files" && req.method === "PUT") {
        const len = Number(req.headers.get("content-length") || 0);
        if (len > MAX_TG_UP) return json({ ok: false, error: "Telegram bots can store files up to 50 MB." }, 413);
        const { bytes, truncated } = await readCapped(new Response(req.body), MAX_TG_UP + 1);
        if (truncated) return json({ ok: false, error: "Telegram bots can store files up to 50 MB." }, 413);
        const f = await tgUpload(env, url.searchParams.get("name") || "file.bin", bytes, url.searchParams.get("caption"));
        return json({ ok: true, ...f });
      }
      if (path.startsWith("/tg/files/") && req.method === "GET") {
        const { resp, size } = await tgDownload(env, decodeURIComponent(path.slice("/tg/files/".length)));
        const headers = { "Content-Type": "application/octet-stream", "Cache-Control": "private, max-age=3600" };
        const length = size || Number(resp.headers.get("content-length") || 0);
        if (length > 0) headers["Content-Length"] = String(length);
        return new Response(resp.body, { status: 200, headers });
      }
      if (path === "/pings/run" && req.method === "POST") return json({ ok: true, pinged: await runPings(env) });
      return json({ ok: false, error: "Not found" }, 404);
    } catch (e) {
      return json({ ok: false, error: e.message || String(e) }, 500);
    }
  },

  async scheduled(_event, env, ctx) {
    ctx.waitUntil(runPings(env));
  },
};

// For the offline test (tools/cloudflare_helper_test.mjs).
export { TOOLS, htmlToText, safeUrl, sameKey, VERSION };
