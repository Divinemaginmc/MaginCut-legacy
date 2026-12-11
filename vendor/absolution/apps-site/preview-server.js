// Local preview runner for the MAGIN X apps site (the sandbox reset wiped the last one).
// Mirrors what Vercel does in production: static files from public/, the serverless functions from api/,
// one process, no host allowlist, no frame-blocking — so the e2b preview host and iframes work.
//   node preview-server.js  (port 8130)
const http = require("http");
const fs = require("fs");
const path = require("path");

const PORT = Number(process.env.PORT || 8130);
const ROOT = __dirname;
const PUBLIC = path.join(ROOT, "public");

const TYPES = {
  ".html": "text/html; charset=utf-8", ".js": "text/javascript; charset=utf-8", ".css": "text/css; charset=utf-8",
  ".json": "application/json", ".png": "image/png", ".jpg": "image/jpeg", ".jpeg": "image/jpeg",
  ".webp": "image/webp", ".svg": "image/svg+xml", ".ico": "image/x-icon", ".txt": "text/plain; charset=utf-8",
  ".woff2": "font/woff2", ".mp4": "video/mp4", ".apk": "application/vnd.android.package-archive"
};

// req.query, the way Vercel's Node functions see it.
function attachQuery(req) {
  const u = new URL(req.url, "http://local");
  const q = {};
  for (const [k, v] of u.searchParams) q[k] = v;
  req.query = q;
  return u;
}

async function route(req, res) {
  const u = attachQuery(req);
  const p = u.pathname;

  if (p === "/api/linux" || p.startsWith("/api/linux/")) {
    return require("./api/linux.js")(req, res);
  }
  if (p === "/api/a" || p.startsWith("/api/a/")) {
    // /api/a/<slug> → req.query.slug (what [slug].js reads)
    if (!req.query.slug && p.startsWith("/api/a/")) req.query.slug = p.slice("/api/a/".length);
    return require("./api/a/[slug].js")(req, res);
  }

  // Static: public/<path>, index.html for "/" and unknown paths.
  let rel = decodeURIComponent(p).replace(/^\/+/, "") || "index.html";
  let f = path.normalize(path.join(PUBLIC, rel));
  if (!f.startsWith(PUBLIC)) { res.statusCode = 403; return res.end("Forbidden"); }
  if (!fs.existsSync(f) || fs.statSync(f).isDirectory()) f = path.join(PUBLIC, "index.html");
  if (!fs.existsSync(f)) { res.statusCode = 404; return res.end("Not found"); }
  res.setHeader("Content-Type", TYPES[path.extname(f).toLowerCase()] || "application/octet-stream");
  fs.createReadStream(f).pipe(res);
}

const server = http.createServer((req, res) => {
  route(req, res).catch((e) => {
    if (!res.headersSent) res.statusCode = 500;
    try { res.end("Preview error: " + (e.message || e)); } catch (_) {}
  });
});

process.on("uncaughtException", (e) => console.log("[preview]", e.message));
process.on("unhandledRejection", (e) => console.log("[preview]", String(e)));

server.listen(PORT, "0.0.0.0", () => console.log(`MAGIN X apps site preview: http://0.0.0.0:${PORT}`));
