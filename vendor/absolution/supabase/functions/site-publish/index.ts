// Absolution website publisher. Called only by the GitHub Actions build (build-apk.yml).
//
// No shared secret: the build sends its GitHub OIDC token (audience "absolution-site"); this function
// checks the signature against GitHub's public keys and that it was minted for this repository (checked by its
// numeric id, which survives renames/transfers: jevibeapexer/Manux -> Divinemaginmc/Absolution-).
// Then it either hands out a signed upload URL for one file in the public `absolution-media` bucket
// (apk/... or site/...), or writes one row of the public site catalog (site_items).
//
// POST { action: "sign", path, contentType? }            -> { ok, url }
// POST { action: "item", slug, kind, sort?, data }        -> { ok }

import { createRemoteJWKSet, jwtVerify } from "npm:jose@5.9.6";

const REPO_ID = "1466369977"; // github.com/Divinemaginmc/Absolution- (formerly jevibeapexer/Manux)
const ISSUER = "https://token.actions.githubusercontent.com";
const JWKS = createRemoteJWKSet(new URL(`${ISSUER}/.well-known/jwks`));
const BUCKET = "absolution-media";

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ ok: false, error: "POST only" }, 405);
  const auth = req.headers.get("authorization") ?? "";
  const token = auth.replace(/^Bearer\s+/i, "");
  try {
    const { payload } = await jwtVerify(token, JWKS, { issuer: ISSUER, audience: "absolution-site" });
    if (String(payload.repository_id ?? "") !== REPO_ID) return json({ ok: false, error: "Wrong repository" }, 403);
  } catch (_) {
    return json({ ok: false, error: "Not a build of this repository" }, 401);
  }

  const url = Deno.env.get("SUPABASE_URL") ?? "";
  const svc = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  if (!url || !svc) return json({ ok: false, error: "Server not configured" }, 503);
  const headers = { apikey: svc, Authorization: `Bearer ${svc}` };

  let b: Record<string, unknown>;
  try { b = await req.json(); } catch (_) { return json({ ok: false, error: "Bad request" }, 400); }

  if (b.action === "sign") {
    const path = String(b.path ?? "");
    if (!/^(apk|site)\/[A-Za-z0-9._\/-]{1,160}$/.test(path) || path.includes("..")) {
      return json({ ok: false, error: "Bad path" }, 400);
    }
    const r = await fetch(`${url}/storage/v1/object/upload/sign/${BUCKET}/${path}`, {
      method: "POST",
      headers: { ...headers, "Content-Type": "application/json", "x-upsert": "true" },
      body: "{}",
    });
    const t = await r.text();
    if (!r.ok) return json({ ok: false, error: `sign ${r.status}`, detail: t.slice(0, 300) }, 502);
    const signed = JSON.parse(t)?.url ?? "";
    if (!signed) return json({ ok: false, error: "No signed URL" }, 502);
    return json({ ok: true, url: `${url}/storage/v1${signed}`, public: `${url}/storage/v1/object/public/${BUCKET}/${path}` });
  }

  if (b.action === "item") {
    const slug = String(b.slug ?? "");
    const kind = String(b.kind ?? "");
    if (!/^[a-z0-9-]{1,40}$/.test(slug) || !["app", "media"].includes(kind)) return json({ ok: false, error: "Bad item" }, 400);
    const data = (b.data && typeof b.data === "object") ? b.data as Record<string, unknown> : {};
    // Keep an owner-set external link across builds.
    const cur = await fetch(`${url}/rest/v1/site_items?slug=eq.${slug}&select=data`, { headers });
    const rows = cur.ok ? await cur.json() : [];
    const ext = rows?.[0]?.data?.external_url;
    if (ext) data.external_url = ext;
    const r = await fetch(`${url}/rest/v1/site_items?on_conflict=slug`, {
      method: "POST",
      headers: { ...headers, "Content-Type": "application/json", Prefer: "resolution=merge-duplicates,return=minimal" },
      body: JSON.stringify({ slug, kind, data, sort: Number(b.sort ?? 100) || 100, updated_at: new Date().toISOString() }),
    });
    if (!r.ok) return json({ ok: false, error: `save ${r.status}`, detail: (await r.text()).slice(0, 300) }, 502);
    // Free plan = 1 GB: once a new build is live, delete the older builds of this app.
    let removed = 0;
    const build = String((data as Record<string, unknown>).build ?? "");
    if (kind === "app" && /^\d+$/.test(build)) {
      try {
        const list = async (prefix: string) => {
          const l = await fetch(`${url}/storage/v1/object/list/${BUCKET}`, {
            method: "POST", headers: { ...headers, "Content-Type": "application/json" },
            body: JSON.stringify({ prefix, limit: 1000, offset: 0 }),
          });
          return l.ok ? await l.json() as Array<{ name: string; id: string | null }> : [];
        };
        const old: string[] = [];
        for (const dir of await list(`apk/${slug}/`)) {
          if (dir.id === null && dir.name !== build) {
            for (const f of await list(`apk/${slug}/${dir.name}/`)) if (f.id) old.push(`apk/${slug}/${dir.name}/${f.name}`);
          }
        }
        if (old.length) {
          const d = await fetch(`${url}/storage/v1/object/${BUCKET}`, {
            method: "DELETE", headers: { ...headers, "Content-Type": "application/json" }, body: JSON.stringify({ prefixes: old }),
          });
          if (d.ok) removed = old.length;
        }
      } catch (_) { /* cleanup is best effort */ }
    }
    return json({ ok: true, removed });
  }

  if (b.action === "image_keys") {
    const secret = Deno.env.get("MX_FN_SECRET") ?? "";
    if (!secret) return json({ ok: false, error: "MX_FN_SECRET missing" }, 503);
    const clean = (v: unknown) => {
      const s = String(v ?? "").trim();
      return s.endsWith("_DEFAULT_VALUE") ? "" : s;
    };
    const r = await fetch(`${url}/rest/v1/rpc/mx_fn_set_image_keys`, {
      method: "POST",
      headers: { ...headers, "Content-Type": "application/json" },
      body: JSON.stringify({
        p_secret: secret,
        p_cf_account: clean(b.cf_account),
        p_cf_token: clean(b.cf_token),
        p_nv_key: clean(b.nv_key),
      }),
    });
    if (!r.ok) return json({ ok: false, error: `rpc ${r.status}`, detail: (await r.text()).slice(0, 300) }, 502);
    return json(await r.json());
  }

  return json({ ok: false, error: "Unknown action" }, 400);
});
