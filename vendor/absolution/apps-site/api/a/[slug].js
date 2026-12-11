// MAGIN X Vibe Studio live apps: https://maginx-apps.vercel.app/api/a/<slug>
// Its own domain on purpose: apps people build never share an origin (cookies, storage) with the Absolution sites.
const SUPABASE = "https://ykutypzblaanhvxzrmar.supabase.co";
const KEY = "sb_publishable_AsnfV4X9pxGyUzEoa8h8yA_pJvjLh4W"; // publishable (public) key: can only call the public RPCs

function page(res, status, title, body) {
  res.statusCode = status;
  res.setHeader("Content-Type", "text/html; charset=utf-8");
  res.setHeader("Cache-Control", "no-store");
  res.end(`<!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>${title}</title>
<style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#0b0b0f;color:#eee;font-family:system-ui,sans-serif;text-align:center;padding:24px}
h1{font-size:22px;margin:0 0 8px}p{color:#9b9b9b;margin:0}</style></head><body><div><h1>${title}</h1><p>${body}</p></div></body></html>`);
}

module.exports = async (req, res) => {
  const slug = String((req.query && req.query.slug) || "").toLowerCase();
  if (!/^[a-z0-9-]{3,40}$/.test(slug)) return page(res, 404, "App not found", "Check the link and try again.");
  let data = null;
  try {
    const r = await fetch(`${SUPABASE}/rest/v1/rpc/mx_app_get`, {
      method: "POST",
      headers: { apikey: KEY, Authorization: `Bearer ${KEY}`, "Content-Type": "application/json" },
      body: JSON.stringify({ p_slug: slug }),
    });
    if (r.ok) data = await r.json();
  } catch (_) { /* below */ }
  if (!data) return page(res, 503, "Couldn't load this app", "Please try again in a moment.");
  if (!data.ok || typeof data.html !== "string") return page(res, 404, "App not found", "It may have been deleted by its maker.");
  res.statusCode = 200;
  res.setHeader("Content-Type", "text/html; charset=utf-8");
  res.setHeader("Cache-Control", "public, max-age=0, s-maxage=20, stale-while-revalidate=60");
  res.setHeader("X-Robots-Tag", "noindex");
  res.setHeader("Referrer-Policy", "no-referrer");
  res.setHeader("X-Content-Type-Options", "nosniff");
  res.end(data.html);
};
