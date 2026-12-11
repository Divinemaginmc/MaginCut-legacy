// Serves cloudflare-helper/worker.js on 127.0.0.1:<port> (Node's http → the Worker's fetch handler), for the Kotlin
// McpClient check in tools/kt/LinuxCheckTest.kt. Usage: node tools/cloudflare_helper_serve.mjs <port> <key>
import http from "node:http";
import worker from "../cloudflare-helper/worker.js";

const [port, key] = [Number(process.argv[2] || 8799), process.argv[3] || "k".repeat(24)];
const kv = new Map();
const env = {
  MX_KEY: key,
  MX_KV: {
    async get(k) { return kv.has(k) ? kv.get(k) : null; },
    async put(k, v) { kv.set(k, String(v)); },
    async delete(k) { kv.delete(k); },
    async list({ prefix = "" } = {}) { return { keys: [...kv.keys()].filter((k) => k.startsWith(prefix)).map((name) => ({ name })) }; },
  },
};
http.createServer(async (req, res) => {
  const chunks = [];
  for await (const c of req) chunks.push(c);
  const body = chunks.length ? Buffer.concat(chunks) : undefined;
  const r = await worker.fetch(new Request("http://127.0.0.1:" + port + req.url, { method: req.method, headers: req.headers, body: req.method === "GET" || req.method === "HEAD" ? undefined : body }), env);
  res.writeHead(r.status, Object.fromEntries(r.headers));
  res.end(Buffer.from(await r.arrayBuffer()));
}).listen(port, "127.0.0.1", () => console.log("helper on", port));
