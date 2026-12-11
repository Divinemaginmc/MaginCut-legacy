// MAGIN X - Server-side image proxy (Cloudflare Workers AI FLUX #1 -> NVIDIA NIM FLUX #2).
//
// Keeps CLOUDFLARE_API_TOKEN and NVIDIA_API_KEY 100% private on the server (never inside the public APK).
// Keys come from Deno.env or admin_private.config (synced from GitHub Secrets over OIDC via site-publish).
// Works for both signed-in accounts (`token`) and normal MAGIN X installs (`install` / `x-mx-install`).
//
// POST { token?, install?, prompt, aspect: "square" | "portrait" | "landscape" | "post", fast?: boolean }
//   -> { ok: true, b64, model, via, left } or { ok: false, error }

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-mx-install, x-mx-token",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const DEFAULT_CF_ACCOUNT = "d79756beab35baad1cd70a5a09a1e5a1";

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
}

const SIZES: Record<string, [number, number]> = {
  square: [1024, 1024],
  portrait: [768, 1344],
  landscape: [1344, 768],
  post: [896, 1120],
};

const CF_SIZES: Record<string, [number, number]> = {
  square: [1024, 1024],
  portrait: [576, 1024],
  landscape: [1024, 576],
  post: [768, 1024],
};

async function cloudflare(prompt: string, aspect: string, account: string, token: string) {
  const [w, h] = CF_SIZES[aspect] ?? CF_SIZES.square;
  const r = await fetch(
    `https://api.cloudflare.com/client/v4/accounts/${account}/ai/run/@cf/black-forest-labs/flux-1-schnell`,
    {
      method: "POST",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: JSON.stringify({ prompt: prompt.slice(0, 2048), width: w, height: h }),
      signal: AbortSignal.timeout(45_000),
    },
  );
  const text = await r.text();
  if (!r.ok) return { ok: false, status: r.status, text: text.slice(0, 240) };
  try {
    const j = JSON.parse(text);
    const b64 = String(j?.result?.image ?? "");
    if (!j?.success || b64.length < 400) return { ok: false, status: 502, text: text.slice(0, 240) };
    return { ok: true, b64 };
  } catch (_) {
    return { ok: false, status: 502, text: "invalid JSON from Cloudflare" };
  }
}

async function nim(model: string, prompt: string, w: number, h: number, steps: number, key: string, budgetMs: number) {
  const ww = Math.max(256, Math.floor(Math.min(w, 1024) / 16) * 16);
  const hh = Math.max(256, Math.floor(Math.min(h, 1024) / 16) * 16);
  const body: Record<string, unknown> = { prompt, width: ww, height: hh, steps };
  if (model === "flux.1-dev") { body.mode = "base"; body.cfg_scale = 3.5; }
  const auth = { Authorization: `Bearer ${key}`, Accept: "application/json", "NVCF-POLL-SECONDS": "5" };
  const deadline = Date.now() + budgetMs;
  const left = () => Math.max(1000, deadline - Date.now());
  for (let attempt = 0; attempt < 4; attempt++) {
    let r = await fetch(`https://ai.api.nvidia.com/v1/genai/black-forest-labs/${model}`, {
      method: "POST",
      headers: { ...auth, "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal: AbortSignal.timeout(left()),
    });
    while (r.status === 202 && Date.now() < deadline) {
      const rid = r.headers.get("nvcf-reqid") ?? "";
      await r.body?.cancel();
      if (!rid) break;
      await new Promise((ok) => setTimeout(ok, 1500));
      r = await fetch(`https://api.nvcf.nvidia.com/v2/nvcf/pexec/status/${rid}`, { headers: auth, signal: AbortSignal.timeout(left()) });
    }
    if (r.status === 202) return { ok: false, status: 504, text: "still rendering" };
    if (r.status === 422) {
      const text = await r.text();
      let extra: string[] = [];
      try {
        const d = JSON.parse(text)?.detail;
        if (Array.isArray(d)) extra = d.filter((x) => x?.type === "extra_forbidden").map((x) => String(x?.loc?.[x.loc.length - 1] ?? ""));
      } catch (_) { /* not JSON */ }
      extra = extra.filter((k) => k && k !== "prompt" && k in body);
      if (!extra.length) return { ok: false, status: 422, text: text.slice(0, 300) };
      for (const k of extra) delete body[k];
      continue;
    }
    if (!r.ok) return { ok: false, status: r.status, text: (await r.text()).slice(0, 300) };
    const j = await r.json();
    const b64 = j?.artifacts?.[0]?.base64 ?? j?.image ?? "";
    const reason = j?.artifacts?.[0]?.finishReason ?? "";
    if (!b64 || (reason && reason !== "SUCCESS")) return { ok: false, status: 422, text: `finish ${reason || "empty"}` };
    return { ok: true, b64 };
  }
  return { ok: false, status: 422, text: "schema mismatch" };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ ok: false, error: "POST only" }, 405);

  let token = "", install = "", prompt = "", aspect = "square", fast = true;
  try {
    const b = await req.json();
    token = String(b?.token ?? "").trim();
    install = String(b?.install ?? req.headers.get("x-mx-install") ?? "").trim();
    prompt = String(b?.prompt ?? "").trim().slice(0, 2000);
    aspect = String(b?.aspect ?? "square").trim().toLowerCase();
    if (typeof b?.fast === "boolean") fast = b.fast;
  } catch (_) {
    return json({ ok: false, error: "Bad request" }, 400);
  }
  if (!prompt) return json({ ok: false, error: "Describe the image." }, 400);
  if (!token && install.length < 6) return json({ ok: false, error: "Missing MAGIN X install id." }, 403);

  const url = Deno.env.get("SUPABASE_URL") ?? "";
  const anon = Deno.env.get("SUPABASE_ANON_KEY") || req.headers.get("apikey") || "";
  const fnSecret = Deno.env.get("MX_FN_SECRET") ?? "";

  // Signed-in accounts still track HD quota when a session token is supplied; anonymous installs pass straight through.
  let left = -1;
  if (token.startsWith("mxs_") && url && anon && fnSecret) {
    try {
      const q = await fetch(`${url}/rest/v1/rpc/mx_hd_take`, {
        method: "POST",
        headers: { apikey: anon, "Content-Type": "application/json" },
        body: JSON.stringify({ p_secret: fnSecret, p_tok: token }),
      });
      if (q.ok) {
        const quota = await q.json();
        if (typeof quota?.left === "number") left = quota.left;
      }
    } catch (_) { /* non-fatal */ }
  }

  let cfAccount = (Deno.env.get("CLOUDFLARE_ACCOUNT_ID") ?? "").trim();
  let cfToken = (Deno.env.get("CLOUDFLARE_API_TOKEN") ?? "").trim();
  let nvKey = (Deno.env.get("NVIDIA_API_KEY") ?? "").trim();

  if ((!cfToken || !nvKey) && url && anon && fnSecret) {
    try {
      const kr = await fetch(`${url}/rest/v1/rpc/mx_fn_image_keys`, {
        method: "POST",
        headers: { apikey: anon, "Content-Type": "application/json" },
        body: JSON.stringify({ p_secret: fnSecret }),
      });
      if (kr.ok) {
        const kj = await kr.json();
        if (!cfAccount && kj?.cf_account) cfAccount = String(kj.cf_account).trim();
        if (!cfToken && kj?.cf_token) cfToken = String(kj.cf_token).trim();
        if (!nvKey && kj?.nv_key) nvKey = String(kj.nv_key).trim();
      }
    } catch (_) { /* fall back to env */ }
  }
  if (!cfAccount) cfAccount = DEFAULT_CF_ACCOUNT;

  const errors: string[] = [];

  // Priority #1: Owner's Cloudflare Workers AI FLUX
  if (cfAccount && cfToken) {
    try {
      const cf = await cloudflare(prompt, aspect, cfAccount, cfToken);
      if (cf.ok) return json({ ok: true, b64: cf.b64, model: "Cloudflare FLUX", via: "Cloudflare FLUX", left });
      errors.push(`cf: ${cf.status} ${cf.text}`);
    } catch (e) {
      errors.push(`cf: ${String(e).slice(0, 160)}`);
    }
  } else {
    errors.push("cf: token not synced yet");
  }

  // Priority #2: NVIDIA NIM FLUX backup
  if (nvKey) {
    const [w, h] = SIZES[aspect] ?? SIZES.square;
    const plan: Array<[string, number, number, number, number]> = fast
      ? [["flux.1-schnell", w, h, 4, 45_000], ["flux.1-dev", w, h, 20, 70_000]]
      : [["flux.1-dev", w, h, 24, 75_000], ["flux.1-schnell", w, h, 4, 45_000]];
    for (const [model, ww, hh, steps, budget] of plan) {
      try {
        const r = await nim(model, prompt, ww, hh, steps, nvKey, budget);
        if (r.ok) return json({ ok: true, b64: r.b64, model: "NVIDIA FLUX", via: "NVIDIA FLUX", left });
        errors.push(`nim(${model}): ${r.status} ${r.text}`);
      } catch (e) {
        errors.push(`nim(${model}): ${String(e).slice(0, 160)}`);
      }
    }
  } else {
    errors.push("nim: key missing");
  }

  return json({ ok: false, error: "Cloudflare & NVIDIA image engines busy.", detail: errors.join(" | ") }, 502);
});
