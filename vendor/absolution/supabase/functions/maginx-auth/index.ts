// MAGIN X - "Sign in with Google" for chat sync.
//
// The app sends the Google ID token it got from Android Credential Manager. This function asks Google
// to verify it (signature, expiry, issuer), checks that it was issued to OUR OAuth client
// (MX_GOOGLE_CLIENT_IDS, comma separated), then asks the database for a 180-day MAGIN X session token
// (mxs_...). The database only accepts that request from this function (shared secret MX_FN_SECRET).
//
// Deploy with verify_jwt = false (the app calls it with the publishable key, which is not a JWT).

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ ok: false, error: "POST only" }, 405);

  let idToken = "";
  try {
    const body = await req.json();
    idToken = String(body?.id_token ?? "");
  } catch (_) {
    return json({ ok: false, error: "Bad request" }, 400);
  }
  if (idToken.length < 100 || idToken.length > 8000) return json({ ok: false, error: "Missing Google token" }, 400);

  const allowed = (Deno.env.get("MX_GOOGLE_CLIENT_IDS") ?? "").split(",").map((s) => s.trim()).filter(Boolean);
  if (allowed.length === 0) {
    return json({ ok: false, error: "Google sign-in is not switched on for MAGIN X yet (server not configured)." }, 503);
  }

  // Google verifies the signature and expiry for us.
  const g = await fetch("https://oauth2.googleapis.com/tokeninfo?id_token=" + encodeURIComponent(idToken));
  if (!g.ok) return json({ ok: false, error: "Google could not verify this sign-in. Try again." }, 401);
  const t = await g.json();
  const iss = String(t.iss ?? "");
  if (iss !== "accounts.google.com" && iss !== "https://accounts.google.com") {
    return json({ ok: false, error: "Not a Google sign-in." }, 401);
  }
  if (!allowed.includes(String(t.aud ?? ""))) return json({ ok: false, error: "This sign-in was made for another app." }, 401);
  if (Number(t.exp ?? 0) * 1000 < Date.now()) return json({ ok: false, error: "Sign-in expired. Try again." }, 401);
  if (String(t.email_verified ?? "true") === "false") return json({ ok: false, error: "Verify your Google email first." }, 401);

  const url = Deno.env.get("SUPABASE_URL") ?? "";
  const key = Deno.env.get("SUPABASE_ANON_KEY") || req.headers.get("apikey") || "";
  const r = await fetch(`${url}/rest/v1/rpc/mx_session_issue`, {
    method: "POST",
    headers: { apikey: key, "Content-Type": "application/json" },
    body: JSON.stringify({
      p_secret: Deno.env.get("MX_FN_SECRET") ?? "",
      p_sub: String(t.sub ?? ""),
      p_email: String(t.email ?? ""),
      p_name: String(t.name ?? t.given_name ?? ""),
      p_picture: String(t.picture ?? ""),
    }),
  });
  if (!r.ok) return json({ ok: false, error: "Account server is busy. Try again." }, 502);
  const out = await r.json();
  return json(out, out?.ok ? 200 : 401);
});
