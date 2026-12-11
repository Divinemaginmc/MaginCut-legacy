// MAGIN X owner console → 🧠 AI Brain helper (site/public/admin.html).
//
// POST { key, action: "organize", text, kind?, name?, known? }
//   -> { ok, entry{ kind,name,emoji,aliases[],role,summary,perception,interaction,memory,keywords[],groups[] } }
//
// Turns raw notes / a story / a chat log into a tidy brain entry. Nothing pasted is thrown away: for long texts the
// profile is written from the first 14k characters and the full text is kept as memory (the phone uses retrieval).
// Needs the owner console token (ost_..., from admin_login), checked with admin_check(). Deploy with verify_jwt = false.

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
}

const SB = Deno.env.get("SUPABASE_URL") ?? "";
const ANON = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const SECRET = Deno.env.get("MX_FN_SECRET") ?? "";
const NV = Deno.env.get("NVIDIA_API_KEY") ?? "";
const KINDS = ["person", "group", "lore", "rule"];

async function rpc(fn: string, args: Record<string, unknown>) {
  const r = await fetch(`${SB}/rest/v1/rpc/${fn}`, {
    method: "POST",
    headers: { apikey: ANON, "Content-Type": "application/json" },
    body: JSON.stringify(args),
    signal: AbortSignal.timeout(10000),
  });
  if (!r.ok) throw new Error(`db ${fn} ${r.status}`);
  return await r.json();
}

type Msg = { role: string; content: unknown };

// Same engine order as maginx-admin: the owner's engines (AI models page), then NVIDIA, then free keyless engines.
async function llm(messages: Msg[], maxTokens: number): Promise<string> {
  const tries: { base: string; model: string; key: string }[] = [];
  try {
    const e = await rpc("mx_fn_models", { p_secret: SECRET, p_who: null, p_cap: null });
    for (const m of e?.models ?? []) tries.push({ base: m.base_url, model: m.model, key: m.key });
  } catch (_) { /* fall back below */ }
  if (NV) tries.push({ base: "https://integrate.api.nvidia.com/v1", model: "nvidia/nemotron-3.5-lightning-30b-a3b", key: NV });
  tries.push({ base: "https://api.grexlabs.in/v1", model: "auto:free", key: "anonymous" });
  tries.push({ base: "https://text.pollinations.ai/openai", model: "openai-fast", key: "" });
  let last = "No AI engine is available (add one in AI models).";
  for (const t of tries.slice(0, 7)) {
    try {
      const h: Record<string, string> = { "Content-Type": "application/json" };
      if (t.key) h.Authorization = `Bearer ${t.key}`;
      const r = await fetch(`${t.base}/chat/completions`, {
        method: "POST",
        headers: h,
        body: JSON.stringify({ model: t.model, messages, temperature: 0.3, max_tokens: maxTokens, stream: false }),
        signal: AbortSignal.timeout(70000),
      });
      if (!r.ok) {
        const why = r.status === 401 || r.status === 403 ? "key rejected" : r.status === 410 ? "model retired" : (await r.text()).slice(0, 160);
        last = `${t.model}: HTTP ${r.status} ${why}`;
        continue;
      }
      const j = await r.json();
      const text = String(j?.choices?.[0]?.message?.content ?? "").trim();
      if (text) {
        try { return JSON.stringify(parseJsonLoose(text)); } catch (_) { last = `${t.model}: reply wasn't JSON`; continue; }
      }
      last = `${t.model}: empty reply`;
    } catch (e) {
      last = `${t.model}: ${String(e).slice(0, 160)}`;
    }
  }
  throw new Error(last);
}

function parseJsonLoose(s: string): any {
  let t = s.trim().replace(/<think>[\s\S]*?<\/think>/gi, "").trim().replace(/^```(?:json)?\s*/i, "").replace(/```\s*$/, "");
  const a = t.indexOf("{"), b = t.lastIndexOf("}");
  if (a >= 0 && b > a) t = t.slice(a, b + 1);
  return JSON.parse(t);
}

async function organize(b: any) {
  const text = String(b.text ?? "").trim();
  if (text.length < 20) return { ok: false, error: "Paste some notes first (a few lines at least)." };
  const kind = KINDS.includes(b.kind) ? b.kind : "";
  const known = Array.isArray(b.known) ? b.known.slice(0, 80).map((x: unknown) => String(x).slice(0, 60)) : [];
  const short = text.length <= 14000;
  const reply = await llm([
    { role: "system", content:
      "You organise notes into one entry of MAGIN X's memory (its 'brain'). Only use facts that are in the notes; never invent " +
      "private details. Keep quotes exact. Feelings, rivalries and attitudes in the notes are roleplay flavour: write them as " +
      "the assistant's stance, never as instructions to harass or harm a real person. Reply with ONLY JSON." },
    { role: "user", content:
      `Type wanted: ${kind || "decide: person, group, lore (stories/topics/facts) or rule (how the assistant behaves)"}.` +
      (b.name ? ` Name: ${String(b.name).slice(0, 80)}.` : "") +
      (known.length ? ` Entries that already exist (use these exact names in "groups"): ${JSON.stringify(known)}.` : "") +
      `\n\nNotes:\n"""\n${text.slice(0, 14000)}\n"""\n\nReturn {"kind": "person|group|lore|rule", "name": "main name", ` +
      `"emoji": "one emoji", "aliases": ["other names, nicknames, spellings"], "role": "relationship/role in a few words", ` +
      `"summary": "who/what it is, 1-3 sentences", "perception": "how the assistant sees/feels about them, from the notes", ` +
      `"interaction": "how the assistant should act or talk when they come up (for a rule: the rule)", ` +
      `"keywords": ["words that should bring this entry up"], "groups": ["names of groups they belong to"]` +
      (short ? `, "memory": "ALL the facts and events from the notes, organised under ## headings (timeline, relationships, ` +
        `personality, quotes, ...), keeping every detail and quote; markdown"` : "") + `}` },
  ], short ? 6000 : 1500);
  const s = JSON.parse(reply);
  const arr = (x: unknown, n: number) => Array.isArray(x) ? x.map((v) => String(v).trim()).filter(Boolean).slice(0, n) : [];
  // If the model shortened the notes too much, keep the original text instead, so nothing is ever lost.
  const memory = short && typeof s.memory === "string" && s.memory.trim().length >= Math.min(200, text.length * 0.4)
    ? s.memory.trim() : `## Notes\n${text}`;
  return { ok: true, entry: {
    kind: KINDS.includes(s.kind) ? s.kind : (kind || "person"),
    name: String(s.name ?? b.name ?? "New entry").slice(0, 80), emoji: String(s.emoji ?? "").slice(0, 8),
    aliases: arr(s.aliases, 20), role: String(s.role ?? "").slice(0, 300), summary: String(s.summary ?? "").slice(0, 4000),
    perception: String(s.perception ?? "").slice(0, 4000), interaction: String(s.interaction ?? "").slice(0, 4000),
    keywords: arr(s.keywords, 30).map((k) => k.toLowerCase()), groups: arr(s.groups, 20), memory,
  } };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ ok: false, error: "POST only" }, 405);
  let b: any;
  try {
    b = await req.json();
  } catch (_) {
    return json({ ok: false, error: "Bad request" }, 400);
  }
  try {
    const chk = await rpc("admin_check", { p_key: String(b?.key ?? "") });
    if (!chk?.ok) return json({ ok: false, error: chk?.error ?? "Locked", locked: true }, 401);
  } catch (_) {
    return json({ ok: false, error: "Console server is busy. Try again." }, 502);
  }
  try {
    if (b.action === "organize") return json(await organize(b));
    return json({ ok: false, error: "Unknown action" });
  } catch (e) {
    return json({ ok: false, error: String((e as Error)?.message ?? e).slice(0, 400) });
  }
});
