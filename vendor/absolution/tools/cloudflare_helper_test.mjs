// Offline test of cloudflare-helper/worker.js: auth, MCP handshake, every tool, Telegram storage, scheduled pings.
// Telegram and the web are faked by replacing global fetch. Run: node tools/cloudflare_helper_test.mjs
import worker, { safeUrl, htmlToText } from "../cloudflare-helper/worker.js";

let failures = 0;
const ok = (c, what) => { console.log((c ? "  ✅ " : "  ❌ ") + what); if (!c) failures++; };

// ---- fakes
const kvData = new Map();
const KV = {
  async get(k) { return kvData.has(k) ? kvData.get(k) : null; },
  async put(k, v) { kvData.set(k, String(v)); },
  async delete(k) { kvData.delete(k); },
  async list({ prefix = "" } = {}) { return { keys: [...kvData.keys()].filter((k) => k.startsWith(prefix)).map((name) => ({ name })) }; },
};
const tgFiles = new Map();
const realFetch = globalThis.fetch;
const seen = [];
globalThis.fetch = async (input, init = {}) => {
  const url = typeof input === "string" ? input : input.url;
  seen.push(url);
  const u = new URL(url);
  if (u.hostname === "api.telegram.org") {
    if (u.pathname.endsWith("/sendDocument")) {
      const fd = init.body;
      const file = fd.get("document");
      const bytes = new Uint8Array(await file.arrayBuffer());
      const id = "FILEid_" + (tgFiles.size + 1).toString().padStart(6, "0");
      tgFiles.set(id, bytes);
      return Response.json({ ok: true, result: { message_id: 10 + tgFiles.size, document: { file_id: id, file_unique_id: "u" + id, file_size: bytes.length, file_name: file.name } } });
    }
    if (u.pathname.endsWith("/getFile")) {
      const { file_id } = JSON.parse(init.body);
      if (!tgFiles.has(file_id)) return Response.json({ ok: false, description: "Bad Request: invalid file_id" }, { status: 400 });
      return Response.json({ ok: true, result: { file_id, file_size: tgFiles.get(file_id).length, file_path: "documents/" + file_id } });
    }
    if (u.pathname.startsWith("/file/")) return new Response(tgFiles.get(u.pathname.split("/").pop()));
    if (u.pathname.endsWith("/sendMessage")) return Response.json({ ok: true, result: { message_id: 99 } });
  }
  if (u.hostname === "example.com") return new Response("<html><head><style>x{}</style></head><body><h1>Hello</h1><p>World &amp; <a href=\"https://a.b/c\">link</a></p><script>bad()</script></body></html>", { headers: { "content-type": "text/html" } });
  if (u.hostname === "api.example.com") return Response.json({ method: init.method || "GET", body: init.body || null, auth: (init.headers || {}).Authorization || null });
  if (u.hostname === "keepalive.example.com") return new Response("ok");
  return new Response("nope", { status: 404 });
};

const KEY = "k".repeat(24);
const env = { MX_KEY: KEY, MX_KV: KV, TG_BOT_TOKEN: "123:abc", TG_CHAT_ID: "-100123" };
const call = (path, init = {}, e = env) => worker.fetch(new Request("https://maginx-helper.me.workers.dev" + path, init), e);
const auth = { Authorization: "Bearer " + KEY, "Content-Type": "application/json" };
let rid = 0;
async function rpc(method, params) {
  const r = await call("/mcp", { method: "POST", headers: auth, body: JSON.stringify({ jsonrpc: "2.0", id: ++rid, method, params }) });
  return r.json();
}
async function tool(name, args) {
  const o = await rpc("tools/call", { name, arguments: args });
  return { text: o.result?.content?.[0]?.text || o.error?.message || "", isError: !!o.result?.isError };
}

console.log("Cloudflare helper");
{
  const r = await call("/");
  const o = await r.json();
  ok(r.status === 200 && o.ok && o.features.kv && o.features.telegram && o.features.key && !JSON.stringify(o).includes(KEY), "GET / status without secrets");
  ok((await call("/mcp", { method: "POST", body: "{}" })).status === 401, "no key → 401");
  ok((await call("/mcp", { method: "POST", headers: { Authorization: "Bearer wrong-key-wrong-key-wrong" }, body: "{}" })).status === 401, "wrong key → 401");
  ok((await call("/mcp", { method: "POST", headers: auth, body: "{}" }, { MX_KEY: "short" })).status === 503, "short MX_KEY → 503 (refuses to run open)");
}
{
  const init = await rpc("initialize", { protocolVersion: "2025-03-26", capabilities: {}, clientInfo: { name: "t", version: "1" } });
  ok(init.result?.serverInfo?.name === "maginx-cloudflare-helper" && init.result.protocolVersion === "2025-03-26", "initialize");
  const n = await call("/mcp", { method: "POST", headers: auth, body: JSON.stringify({ jsonrpc: "2.0", method: "notifications/initialized" }) });
  ok(n.status === 202, "notification → 202");
  const list = await rpc("tools/list", {});
  ok(list.result?.tools?.length === 11 && list.result.tools.every((t) => t.inputSchema?.type === "object"), "tools/list: " + list.result?.tools?.map((t) => t.name).join(", "));
  ok((await rpc("nope/method")).error?.code === -32601, "unknown method → -32601");
}
{
  const f = await tool("fetch_page", { url: "https://example.com/" });
  ok(f.text.includes("# Hello") && f.text.includes("World & link (https://a.b/c)") && !f.text.includes("bad()"), "fetch_page → readable text");
  const p = await tool("fetch_page", { url: "http://192.168.1.1/" });
  ok(p.isError && p.text.includes("Private"), "fetch_page refuses private addresses");
  const h = await tool("http_request", { url: "https://api.example.com/x", method: "POST", headers: { Authorization: "Bearer zzz" }, body: "{\"a\":1}" });
  ok(h.text.startsWith("HTTP 200") && h.text.includes("\"method\":\"POST\"") && h.text.includes("Bearer zzz"), "http_request POST with headers");
}
{
  ok((await tool("kv_put", { key: "plan", value: "ship v-1:19" })).text.startsWith("Saved"), "kv_put");
  ok((await tool("kv_get", { key: "plan" })).text === "ship v-1:19", "kv_get");
  ok((await tool("kv_list", {})).text === "plan", "kv_list");
  await tool("kv_delete", { key: "plan" });
  ok((await tool("kv_get", { key: "plan" })).text.startsWith("No note"), "kv_delete");
  const noKv = await worker.fetch(new Request("https://h/mcp", { method: "POST", headers: auth, body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "tools/call", params: { name: "kv_get", arguments: { key: "x" } } }) }), { MX_KEY: KEY });
  ok((await noKv.json()).result.isError, "kv tools explain a missing KV binding");
}
{
  const s = await tool("telegram_send_file", { name: "notes.md", content: "# saved in telegram" });
  const id = (s.text.match(/file_id: (\S+)/) || [])[1];
  ok(!!id, "telegram_send_file: " + s.text);
  ok((await tool("telegram_get_file", { file_id: id })).text === "# saved in telegram", "telegram_get_file → text");
  const bin = await tool("telegram_send_file", { name: "b.bin", base64: Buffer.from([0, 1, 2, 255]).toString("base64") });
  const bid = (bin.text.match(/file_id: (\S+)/) || [])[1];
  ok((await tool("telegram_get_file", { file_id: bid })).text.includes("AAEC/w=="), "binary file round-trips as base64");
  ok((await tool("telegram_send_message", { text: "done" })).text.includes("99"), "telegram_send_message");
  const put = await call("/tg/files?name=photo.jpg", { method: "PUT", headers: { Authorization: "Bearer " + KEY }, body: new Uint8Array([9, 8, 7]) });
  const po = await put.json();
  ok(po.ok && po.size === 3 && po.name === "photo.jpg", "PUT /tg/files (Storage Pool)");
  const get = await call("/tg/files/" + po.file_id, { headers: { Authorization: "Bearer " + KEY } });
  ok(get.status === 200 && Buffer.from(await get.arrayBuffer()).equals(Buffer.from([9, 8, 7])), "GET /tg/files/<id>");
  const noTg = await worker.fetch(new Request("https://h/tg/files?name=a", { method: "PUT", headers: { Authorization: "Bearer " + KEY }, body: "x" }), { MX_KEY: KEY });
  ok(noTg.status === 500 && (await noTg.json()).error.includes("TG_BOT_TOKEN"), "explains missing Telegram settings");
}
{
  ok((await tool("schedule_ping", { url: "https://keepalive.example.com/health" })).text.includes("1 scheduled"), "schedule_ping");
  let waited;
  await worker.scheduled({}, env, { waitUntil: (p) => { waited = p; } });
  await waited;
  ok((await tool("list_pings", {})).text.includes("HTTP 200"), "cron visited it");
  ok((await tool("schedule_ping", { url: "https://keepalive.example.com/health", remove: true })).text.includes("0 left"), "remove ping");
}
ok(htmlToText("<p>a</p><p>b</p>") === "a\n b" || htmlToText("<p>a</p><p>b</p>").replace(/\s+/g, " ") === "a b", "htmlToText basic");
try { safeUrl("ftp://x"); ok(false, "safeUrl rejects ftp"); } catch (_) { ok(true, "safeUrl rejects ftp"); }

globalThis.fetch = realFetch;
console.log(failures ? `\n${failures} FAILED` : "\nAll Cloudflare helper checks passed");
process.exit(failures ? 1 : 0);
