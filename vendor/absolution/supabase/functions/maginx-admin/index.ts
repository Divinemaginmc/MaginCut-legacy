// MAGIN X owner console helpers (site/public/admin.html -> AI models / MCP plugins / Skills / Image templates).
//
// Everything here needs the owner console token (ost_..., from admin_login) and is checked with admin_check().
// It runs on the server because browsers can't call most MCP servers or model APIs (CORS), and because the image and
// writing helpers use server-side keys (NVIDIA_API_KEY) or the owner's own engines (mx_fn_models with MX_FN_SECRET).
//
// POST { key, action, ... }
//   mcp_test        { url, headers? }                 -> { ok, transport, server, tools[], suggestion{ id,name,icon,description,author,homepage } }
//   model_test      { id } | { base_url, model, api_key? } -> { ok, ms, reply, tools_ok, vision_ok? }  (saved to last_test when id given)
//   model_list      { base_url, api_key? }            -> { ok, models[] }
//   skill_write     { idea }                          -> { ok, skill{ id,name,category,icon,description,instruction,triggers[],personas[],default_on } }
//   template_image  { b64, mime }                     -> { ok, image, template{ id,name,emoji,cat,prompt,edit? } }
//   plugin_art      { name, description }             -> { ok, image }   (FLUX on NVIDIA, else Pollinations; optional)
//   upload          { b64, mime, folder }             -> { ok, url }     (images up to 6 MB, into absolution-media/mx/<folder>/)
//
// Deploy with verify_jwt = false.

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
const SERVICE = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const SECRET = Deno.env.get("MX_FN_SECRET") ?? "";
const NV = Deno.env.get("NVIDIA_API_KEY") ?? "";
const BUCKET = "absolution-media";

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

// ------------------------------------------------------------------ LLM helper (owner's engines first, NVIDIA fallback)

type Msg = { role: string; content: unknown };

async function llm(messages: Msg[], opts: { vision?: boolean; maxTokens?: number } = {}): Promise<string> {
  const tries: { base: string; model: string; key: string }[] = [];
  try {
    const e = await rpc("mx_fn_models", { p_secret: SECRET, p_who: null, p_cap: null });
    for (const m of e?.models ?? []) if (!opts.vision || m.vision) tries.push({ base: m.base_url, model: m.model, key: m.key });
  } catch (_) { /* fall back below */ }
  if (NV) {
    // NVIDIA retired the Llama 3.x/4 endpoints (HTTP 410); these are the current ones on build.nvidia.com.
    if (opts.vision) {
      tries.push({ base: "https://integrate.api.nvidia.com/v1", model: "nvidia/nemotron-3.5-super-vl-120b-a12b", key: NV });
      tries.push({ base: "https://integrate.api.nvidia.com/v1", model: "google/gemma-3-12b-it", key: NV });
    } else {
      tries.push({ base: "https://integrate.api.nvidia.com/v1", model: "nvidia/nemotron-3.5-lightning-30b-a3b", key: NV });
    }
  }
  if (!opts.vision) {
    // Free, keyless engines (the same ones the app falls back to), so listings and skills work without any key.
    tries.push({ base: "https://api.grexlabs.in/v1", model: "auto:free", key: "anonymous" });
    tries.push({ base: "https://text.pollinations.ai/openai", model: "openai-fast", key: "" });
  }
  let last = "No AI engine is available (add one in AI models, or set NVIDIA_API_KEY).";
  for (const t of tries.slice(0, 7)) {
    try {
      const h: Record<string, string> = { "Content-Type": "application/json" };
      if (t.key) h.Authorization = `Bearer ${t.key}`;
      const r = await fetch(`${t.base}/chat/completions`, {
        method: "POST",
        headers: h,
        body: JSON.stringify({ model: t.model, messages, temperature: 0.4, max_tokens: opts.maxTokens ?? 1400, stream: false }),
        signal: AbortSignal.timeout(60000),
      });
      if (!r.ok) {
        const why = r.status === 401 || r.status === 403 ? "key rejected" : r.status === 410 ? "model retired" : (await r.text()).slice(0, 160);
        last = `${t.model}: HTTP ${r.status} ${why}`;
        continue;
      }
      const j = await r.json();
      const text = String(j?.choices?.[0]?.message?.content ?? "").trim();
      if (text) return text;
      last = `${t.model}: empty reply`;
    } catch (e) {
      last = `${t.model}: ${String(e).slice(0, 160)}`;
    }
  }
  throw new Error(last);
}

function parseJsonLoose(s: string): any {
  let t = s.trim().replace(/^```(?:json)?\s*/i, "").replace(/```\s*$/, "");
  const a = t.indexOf("{"), b = t.lastIndexOf("}");
  if (a >= 0 && b > a) t = t.slice(a, b + 1);
  return JSON.parse(t);
}

function slug(s: string, max = 40) {
  return String(s ?? "").toLowerCase().replace(/[^a-z0-9]+/g, "_").replace(/^_+|_+$/g, "").slice(0, max) || "item";
}

// ------------------------------------------------------------------ MCP probing

async function* sse(body: ReadableStream<Uint8Array>): AsyncGenerator<{ event: string; data: string }> {
  const reader = body.pipeThrough(new TextDecoderStream()).getReader();
  let buf = "", event = "message", data: string[] = [];
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buf += value;
      let i: number;
      while ((i = buf.indexOf("\n")) >= 0) {
        const line = buf.slice(0, i).replace(/\r$/, "");
        buf = buf.slice(i + 1);
        if (line === "") {
          if (data.length) yield { event, data: data.join("\n") };
          event = "message";
          data = [];
        } else if (line.startsWith("event:")) event = line.slice(6).trim();
        else if (line.startsWith("data:")) data.push(line.slice(5).replace(/^ /, ""));
      }
    }
  } finally {
    try { await reader.cancel(); } catch (_) { /* closed */ }
  }
}

async function readRpc(r: Response, id: number): Promise<any> {
  const ct = r.headers.get("content-type") ?? "";
  if (ct.includes("text/event-stream") && r.body) {
    for await (const ev of sse(r.body)) {
      try {
        const j = JSON.parse(ev.data);
        if (j?.id === id) return j;
      } catch (_) { /* ignore */ }
    }
    throw new Error("The server closed the stream without answering.");
  }
  const t = await r.text();
  try {
    return JSON.parse(t);
  } catch (_) {
    throw new Error(`Not a JSON-RPC answer: ${t.slice(0, 160)}`);
  }
}

const INIT = (id: number) => ({
  jsonrpc: "2.0", id, method: "initialize",
  params: { protocolVersion: "2025-06-18", capabilities: {}, clientInfo: { name: "magin-x-console", version: "1.4" } },
});

async function mcpStreamable(url: string, extra: Record<string, string>) {
  const base: Record<string, string> = { ...extra, "Content-Type": "application/json", Accept: "application/json, text/event-stream" };
  const r1 = await fetch(url, { method: "POST", headers: base, body: JSON.stringify(INIT(1)), signal: AbortSignal.timeout(15000) });
  if (r1.status === 401 || r1.status === 403) throw Object.assign(new Error(`The server wants a key (HTTP ${r1.status}). Add the header it needs.`), { auth: true });
  if (!r1.ok) throw Object.assign(new Error(`HTTP ${r1.status}`), { status: r1.status });
  const init = await readRpc(r1, 1);
  if (init?.error) throw new Error(`initialize failed: ${JSON.stringify(init.error).slice(0, 200)}`);
  const sid = r1.headers.get("mcp-session-id");
  const h: Record<string, string> = { ...base, "mcp-protocol-version": String(init?.result?.protocolVersion ?? "2025-06-18") };
  if (sid) h["mcp-session-id"] = sid;
  await fetch(url, { method: "POST", headers: h, body: JSON.stringify({ jsonrpc: "2.0", method: "notifications/initialized" }), signal: AbortSignal.timeout(10000) })
    .then((r) => r.body?.cancel()).catch(() => {});
  const tools: any[] = [];
  let cursor: string | undefined;
  for (let page = 0; page < 5; page++) {
    const id = 2 + page;
    const r = await fetch(url, { method: "POST", headers: h, body: JSON.stringify({ jsonrpc: "2.0", id, method: "tools/list", params: cursor ? { cursor } : {} }), signal: AbortSignal.timeout(15000) });
    if (!r.ok) throw new Error(`tools/list HTTP ${r.status}`);
    const j = await readRpc(r, id);
    if (j?.error) throw new Error(`tools/list failed: ${JSON.stringify(j.error).slice(0, 200)}`);
    tools.push(...(j?.result?.tools ?? []));
    cursor = j?.result?.nextCursor;
    if (!cursor) break;
  }
  if (sid) fetch(url, { method: "DELETE", headers: h }).then((r) => r.body?.cancel()).catch(() => {});
  return { transport: "streamable-http", server: init?.result?.serverInfo ?? {}, instructions: init?.result?.instructions ?? "", tools };
}

async function mcpLegacySse(url: string, extra: Record<string, string>) {
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), 25000);
  try {
    const g = await fetch(url, { headers: { ...extra, Accept: "text/event-stream" }, signal: ctl.signal });
    if (!g.ok || !g.body) throw new Error(`SSE HTTP ${g.status}`);
    const events = sse(g.body);
    let endpoint = "";
    for await (const ev of events) {
      if (ev.event === "endpoint") { endpoint = new URL(ev.data.trim(), url).toString(); break; }
    }
    if (!endpoint) throw new Error("No endpoint event from the SSE server.");
    const post = (b: unknown) =>
      fetch(endpoint, { method: "POST", headers: { ...extra, "Content-Type": "application/json" }, body: JSON.stringify(b), signal: AbortSignal.timeout(10000) })
        .then((r) => r.body?.cancel());
    const waitFor = async (id: number) => {
      for await (const ev of events) {
        try { const j = JSON.parse(ev.data); if (j?.id === id) return j; } catch (_) { /* skip */ }
      }
      throw new Error("The SSE stream closed early.");
    };
    await post(INIT(1));
    const init = await waitFor(1);
    if (init?.error) throw new Error(`initialize failed: ${JSON.stringify(init.error).slice(0, 200)}`);
    await post({ jsonrpc: "2.0", method: "notifications/initialized" });
    await post({ jsonrpc: "2.0", id: 2, method: "tools/list", params: {} });
    const tl = await waitFor(2);
    return { transport: "sse", server: init?.result?.serverInfo ?? {}, instructions: init?.result?.instructions ?? "", tools: tl?.result?.tools ?? [] };
  } finally {
    clearTimeout(timer);
    ctl.abort();
  }
}

async function mcpTest(url: string, headers: Record<string, string>) {
  try {
    return await mcpStreamable(url, headers);
  } catch (e: any) {
    if (e?.auth) throw e;
    try {
      return await mcpLegacySse(url, headers);
    } catch (e2) {
      throw new Error(`Streamable HTTP: ${e?.message ?? e}. Legacy SSE: ${(e2 as Error)?.message ?? e2}`);
    }
  }
}

// ------------------------------------------------------------------ storage

function b64ToBytes(b64: string): Uint8Array {
  const clean = b64.replace(/^data:[^,]*,/, "");
  const bin = atob(clean);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

async function upload(bytes: Uint8Array, mime: string, folder: string): Promise<string> {
  if (!SERVICE) throw new Error("Storage key missing on the server.");
  const ext = mime.includes("png") ? "png" : mime.includes("webp") ? "webp" : "jpg";
  const path = `mx/${slug(folder, 20)}/${crypto.randomUUID().replace(/-/g, "").slice(0, 16)}.${ext}`;
  const r = await fetch(`${SB}/storage/v1/object/${BUCKET}/${path}`, {
    method: "POST",
    headers: { Authorization: `Bearer ${SERVICE}`, apikey: SERVICE, "Content-Type": mime, "x-upsert": "true", "cache-control": "31536000" },
    body: bytes,
  });
  if (!r.ok) throw new Error(`Upload failed (HTTP ${r.status}) ${(await r.text()).slice(0, 120)}`);
  return `${SB}/storage/v1/object/public/${BUCKET}/${path}`;
}

// ------------------------------------------------------------------ actions

/** Hosts the cloud can never reach (and must not probe): loopback, LAN, link-local, CGNAT/tailnet. */
function privateHost(u: string): boolean {
  let h = "";
  try { h = new URL(u).hostname.toLowerCase().replace(/^\[|\]$/g, ""); } catch (_) { return true; }
  if (h === "localhost" || h.endsWith(".local") || h.endsWith(".internal") || h === "0.0.0.0" || h === "::1" || (h.includes(":") && /^(f[cd]|fe80)/.test(h))) return true;
  const m = h.match(/^(\d+)\.(\d+)\.\d+\.\d+$/);
  if (!m) return false;
  const a = +m[1], b2 = +m[2];
  return a === 0 || a === 127 || a === 10 || (a === 192 && b2 === 168) || (a === 172 && b2 >= 16 && b2 <= 31) || (a === 169 && b2 === 254) || (a === 100 && b2 >= 64 && b2 <= 127);
}
const LOCAL_ERR = "That address only exists on your own device or network, so the cloud can't reach it. Use a public https address.";
/** GPT-6 family: Chat Completions only does tool calls with reasoning_effort "none" (and short test replies need it too). */
function tuneBody(model: string, body: any): any {
  if (/(^|\/)gpt-6/i.test(model) && body.reasoning_effort == null) body.reasoning_effort = "none";
  return body;
}
const isPuter = (u: string) => { try { return new URL(u).hostname === "api.puter.com"; } catch (_) { return false; } };

const SKILL_CATEGORIES = ["Coding", "Android", "Visuals", "Planning", "Roast", "Writing", "Study", "Life", "Business"];
const PERSONAS = ["default", "mentor", "roast", "psychology", "learning", "search", "coder", "story", "creative"];

async function act(b: any) {
  switch (b.action) {
    case "mcp_test": {
      const url = String(b.url ?? "").trim();
      if (!/^https:\/\/[^\s]+$/.test(url)) return { ok: false, error: "Paste an https:// MCP server URL." };
      const headers: Record<string, string> = {};
      for (const [k, v] of Object.entries(b.headers ?? {})) if (k && typeof v === "string" && v) headers[k] = v;
      const t0 = Date.now();
      const res = await mcpTest(url, headers);
      const ms = Date.now() - t0;
      const tools = (res.tools ?? []).map((t: any) => ({
        name: String(t?.name ?? ""), description: String(t?.description ?? "").slice(0, 400),
        schema: t?.inputSchema ?? { type: "object", properties: {} },
        readOnly: t?.annotations?.readOnlyHint === true,
      })).filter((t: any) => t.name);
      let suggestion: any = null;
      try {
        const reply = await llm([
          { role: "system", content: "You write store listings for MCP plugins in the MAGIN X Android app. Reply with ONLY a JSON object." },
          { role: "user", content:
            `MCP server at ${url}\nServer info: ${JSON.stringify(res.server).slice(0, 300)}\nInstructions: ${String(res.instructions).slice(0, 600)}\n` +
            `Tools:\n${tools.slice(0, 40).map((t: any) => `- ${t.name}: ${t.description.slice(0, 160)}`).join("\n")}\n\n` +
            `Return {"id": "short-kebab-id", "name": "Short product name (max 28 chars)", "icon": "one emoji", ` +
            `"description": "One or two plain sentences (max 160 chars) saying what the user can do with it. No hype, no 'MCP' jargon.", ` +
            `"author": "who runs it, if obvious, else empty", "homepage": "https URL if obvious, else empty"}` },
        ], { maxTokens: 400 });
        suggestion = parseJsonLoose(reply);
      } catch (e) {
        suggestion = { error: String((e as Error).message ?? e).slice(0, 200) };
      }
      const host = new URL(url).hostname.replace(/^www\.|^mcp\./, "");
      const s = suggestion && !suggestion.error ? suggestion : {};
      return {
        ok: true, ms, transport: res.transport, server: res.server, tools,
        suggestion: {
          id: slug(s.id || res.server?.name || host, 40).replace(/_/g, "-"),
          name: String(s.name || res.server?.name || host).slice(0, 40),
          icon: String(s.icon || "🧩").slice(0, 8),
          description: String(s.description || `Tools from ${host}.`).slice(0, 240),
          author: String(s.author || ""), homepage: /^https:\/\//.test(String(s.homepage)) ? String(s.homepage) : "",
        },
        suggestion_error: suggestion?.error,
      };
    }

    case "model_list": {
      const base = String(b.base_url ?? "").trim().replace(/\/+$/, "").replace(/\/chat\/completions$/, "");
      if (!/^https:\/\//.test(base)) return { ok: false, error: "The base URL must start with https://" };
      if (privateHost(base)) return { ok: false, error: LOCAL_ERR };
      if (isPuter(base)) {
        // Puter's public catalogue carries tool/vision flags; /models needs a signed-in session.
        const r = await fetch("https://api.puter.com/puterai/chat/models/details", { signal: AbortSignal.timeout(20000) });
        if (!r.ok) return { ok: false, error: `Puter model list: HTTP ${r.status}` };
        const j = await r.json();
        const meta: Record<string, { tools: boolean; vision: boolean; in?: number; out?: number }> = {};
        for (const m of (Array.isArray(j?.models) ? j.models : [])) {
          const id = String(m?.id ?? "");
          if (!id || meta[id] || !(m?.modalities?.output ?? ["text"]).includes("text")) continue;
          const c = m?.costs ?? {};
          meta[id] = { tools: !!m?.tool_call, vision: (m?.modalities?.input ?? []).includes("image"),
            in: typeof c.prompt_tokens === "number" ? c.prompt_tokens / 100 : undefined, out: typeof c.completion_tokens === "number" ? c.completion_tokens / 100 : undefined };
        }
        return { ok: true, models: Object.keys(meta).sort(), meta };
      }
      const h: Record<string, string> = {};
      if (b.api_key) h.Authorization = `Bearer ${b.api_key}`;
      const r = await fetch(`${base}/models`, { headers: h, signal: AbortSignal.timeout(15000) });
      if (!r.ok) return { ok: false, error: `HTTP ${r.status}: ${(await r.text()).slice(0, 200)}` };
      const j = await r.json();
      const ids = (Array.isArray(j?.data) ? j.data : Array.isArray(j) ? j : []).map((m: any) => String(m?.id ?? m?.name ?? "")).filter(Boolean);
      return { ok: true, models: ids.slice(0, 500) };
    }

    case "model_test": {
      let m: any;
      if (b.id) {
        m = await rpc("mx_fn_model", { p_secret: SECRET, p_id: String(b.id) });
        if (!m?.ok) return { ok: false, error: m?.error ?? "Unknown engine" };
      } else {
        m = { base_url: String(b.base_url ?? "").trim().replace(/\/+$/, "").replace(/\/chat\/completions$/, ""), model: String(b.model ?? "").trim(), key: String(b.api_key ?? ""), vision: !!b.vision };
        if (!/^https:\/\//.test(m.base_url) || !m.model) return { ok: false, error: "Fill in the base URL (https://) and the model id." };
      }
      if (privateHost(m.base_url)) return { ok: false, error: LOCAL_ERR };
      const h: Record<string, string> = { "Content-Type": "application/json" };
      if (m.key) h.Authorization = `Bearer ${m.key}`;
      const call = async (body: unknown) => {
        const t0 = Date.now();
        const r = await fetch(`${m.base_url}/chat/completions`, { method: "POST", headers: h, body: JSON.stringify(tuneBody(m.model, body as any)), signal: AbortSignal.timeout(60000) });
        const text = await r.text();
        let j: any = null;
        try { j = JSON.parse(text); } catch (_) { /* not json */ }
        return { status: r.status, ms: Date.now() - t0, j, text: text.slice(0, 300) };
      };
      const result: any = { ok: false };
      try {
        const a = await call({ model: m.model, messages: [{ role: "user", content: "Reply with exactly: MAGIN X online" }], max_tokens: 20, temperature: 0 });
        const reply = String(a.j?.choices?.[0]?.message?.content ?? "").trim();
        result.ms = a.ms;
        result.status = a.status;
        if (a.status !== 200 || !reply) {
          result.error = a.j?.error?.message ?? a.text ?? `HTTP ${a.status}`;
        } else {
          result.ok = true;
          result.reply = reply.slice(0, 120);
          const t = await call({
            model: m.model, max_tokens: 60, temperature: 0,
            messages: [{ role: "user", content: "What is the weather in Nairobi? Use the tool." }],
            tools: [{ type: "function", function: { name: "get_weather", description: "Weather for a city", parameters: { type: "object", properties: { city: { type: "string" } }, required: ["city"] } } }],
          });
          result.tools_ok = t.status === 200 && Array.isArray(t.j?.choices?.[0]?.message?.tool_calls) && t.j.choices[0].message.tool_calls.length > 0;
          if (m.vision) {
            const red = "iVBORw0KGgoAAAANSUhEUgAAAAgAAAAICAIAAABLbSncAAAAEklEQVR4nGP8z8DAwMDAxMDAAAAfJAEC0qU3PgAAAABJRU5ErkJggg==";
            const v = await call({
              model: m.model, max_tokens: 20, temperature: 0,
              messages: [{ role: "user", content: [{ type: "text", text: "One word: what colour is this image?" }, { type: "image_url", image_url: { url: `data:image/png;base64,${red}` } }] }],
            });
            result.vision_ok = v.status === 200 && /red/i.test(String(v.j?.choices?.[0]?.message?.content ?? ""));
          }
        }
      } catch (e) {
        result.error = String((e as Error).message ?? e).slice(0, 200);
      }
      if (b.id) await rpc("mx_fn_model_tested", { p_secret: SECRET, p_id: String(b.id), p_result: result }).catch(() => {});
      return result;
    }

    case "skill_write": {
      const idea = String(b.idea ?? "").trim();
      if (idea.length < 10) return { ok: false, error: "Paste a few lines describing the skill." };
      const reply = await llm([
        { role: "system", content:
          "You turn rough notes into a MAGIN X chat skill: an expert instruction block appended to the assistant's system prompt " +
          "when it fits the conversation. Rules order: Safety > Truth > user's instructions > persona > skills. Reply with ONLY JSON." },
        { role: "user", content:
          `Rough idea:\n"""\n${idea.slice(0, 6000)}\n"""\n\nReturn {"id": "snake_case_id", "name": "Title Case (max 28 chars)", ` +
          `"category": one of ${JSON.stringify(SKILL_CATEGORIES)}, "icon": "one emoji", ` +
          `"description": "one sentence for the settings list (max 150 chars)", ` +
          `"instruction": "starts with the NAME IN CAPS and a colon, then 3-8 precise, testable rules in plain sentences (max 1200 chars). ` +
          `No fluff, no 'you are an AI'. Must never override safety or make the assistant attack the user.", ` +
          `"triggers": ["5-12 lowercase words or short phrases in user messages that should switch it on"], ` +
          `"personas": subset of ${JSON.stringify(PERSONAS)} where it always applies (may be empty), "default_on": true or false}` },
      ], { maxTokens: 1200 });
      const s = parseJsonLoose(reply);
      const skill = {
        id: slug(s.id || s.name, 40),
        name: String(s.name ?? "New skill").slice(0, 40),
        category: SKILL_CATEGORIES.includes(s.category) ? s.category : "Planning",
        icon: String(s.icon ?? "✨").slice(0, 8),
        description: String(s.description ?? "").slice(0, 200),
        instruction: String(s.instruction ?? "").slice(0, 2000),
        triggers: (Array.isArray(s.triggers) ? s.triggers : []).map((x: unknown) => String(x).toLowerCase().slice(0, 40)).filter(Boolean).slice(0, 16),
        personas: (Array.isArray(s.personas) ? s.personas : []).map(String).filter((p: string) => PERSONAS.includes(p)),
        default_on: s.default_on !== false,
      };
      if (skill.instruction.length < 20) return { ok: false, error: "The AI didn't return a usable instruction. Try again." };
      return { ok: true, skill };
    }

    case "template_image": {
      const b64 = String(b.b64 ?? "");
      const mime = /^image\/(png|jpeg|webp)$/.test(String(b.mime)) ? String(b.mime) : "image/jpeg";
      if (b64.length < 200) return { ok: false, error: "Choose an image first." };
      if (b64.length > 8_500_000) return { ok: false, error: "That image is too big (max about 6 MB)." };
      const bytes = b64ToBytes(b64);
      const image = await upload(bytes, mime, "tpl");
      const reply = await llm([
        { role: "system", content: "You reverse-engineer images into reusable text-to-image prompts for the MAGIN X image templates. Reply with ONLY JSON." },
        { role: "user", content: [
          { type: "text", text:
            "Describe this image as a reusable template. Return {\"name\": \"2-3 word title\", \"emoji\": \"one emoji\", " +
            "\"cat\": \"TEMPLATES\" (a full scene) or \"STYLES\" (an art style) or \"PHOTO\" (a restyle of a person's photo), " +
            "\"prompt\": \"one detailed prompt (40-90 words): subject, setting, composition, lighting, colour palette, lens/medium, mood, quality words. No names of real people, no text in image.\", " +
            "\"edit\": \"only when cat is PHOTO: an instruction like 'Transform the person in this photo into ...' else empty\"}" },
          { type: "image_url", image_url: { url: `data:${mime};base64,${b64.replace(/^data:[^,]*,/, "")}` } },
        ] },
      ], { vision: true, maxTokens: 700 });
      const t = parseJsonLoose(reply);
      const cat = ["TEMPLATES", "STYLES", "PHOTO", "TRENDING"].includes(t.cat) ? t.cat : "TEMPLATES";
      return {
        ok: true, image,
        template: {
          id: "r_" + slug(t.name, 30), name: String(t.name ?? "New template").slice(0, 30), emoji: String(t.emoji ?? "🎨").slice(0, 8),
          cat, prompt: String(t.prompt ?? "").slice(0, 1500), edit: cat === "PHOTO" ? String(t.edit ?? "").slice(0, 600) : "",
        },
      };
    }

    case "plugin_art": {
      const prompt = `App store icon art for "${String(b.name ?? "").slice(0, 40)}": ${String(b.description ?? "").slice(0, 200)}. ` +
        "Minimal glossy 3D emblem centred on a dark gradient background, soft rim light, no text, no letters.";
      const tried: string[] = [];
      // 1) FLUX on NVIDIA (needs a working NVIDIA_API_KEY).
      if (NV) {
        try {
          const auth = { Authorization: `Bearer ${NV}`, Accept: "application/json", "NVCF-POLL-SECONDS": "5" };
          const deadline = Date.now() + 40000;
          let r = await fetch("https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.1-schnell", {
            method: "POST", headers: { ...auth, "Content-Type": "application/json" },
            body: JSON.stringify({ prompt, width: 768, height: 768, steps: 4 }), signal: AbortSignal.timeout(40000),
          });
          while (r.status === 202 && Date.now() < deadline) {
            const rid = r.headers.get("nvcf-reqid") ?? "";
            await r.body?.cancel();
            if (!rid) break;
            await new Promise((ok) => setTimeout(ok, 1500));
            r = await fetch(`https://api.nvcf.nvidia.com/v2/nvcf/pexec/status/${rid}`, { headers: auth, signal: AbortSignal.timeout(20000) });
          }
          if (r.ok && r.status !== 202) {
            const j = await r.json();
            const b64 = j?.artifacts?.[0]?.base64 ?? j?.image ?? "";
            if (b64) return { ok: true, image: await upload(b64ToBytes(b64), "image/jpeg", "plugins"), engine: "flux" };
            tried.push("NVIDIA FLUX: empty reply");
          } else {
            await r.body?.cancel();
            tried.push(`NVIDIA FLUX: ${r.status === 401 || r.status === 403 ? "the NVIDIA key was rejected (renew it at build.nvidia.com)" : "HTTP " + r.status}`);
          }
        } catch (e) { tried.push(`NVIDIA FLUX: ${String((e as Error)?.message ?? e).slice(0, 80)}`); }
      } else tried.push("NVIDIA FLUX: no NVIDIA_API_KEY");
      // 2) Pollinations FLUX (free, keyless). Its free tier allows one image every ~45 s per IP and the edge IPs are
      //    shared, so on a FREE_LIMIT / busy answer wait out the window once and try again (well inside the 150 s limit).
      const seed = Math.floor(Math.random() * 1e6);
      const purl = `https://image.pollinations.ai/prompt/${encodeURIComponent(prompt)}?width=768&height=768&nologo=true&model=flux&seed=${seed}`;
      for (let i = 0; i < 2; i++) {
        let wait = 0;
        try {
          const r = await fetch(purl, { headers: { "User-Agent": "MAGIN-X-Console/1.5" }, signal: AbortSignal.timeout(40000) });
          const ct = r.headers.get("content-type") ?? "";
          if (r.ok && ct.startsWith("image/")) {
            const bytes = new Uint8Array(await r.arrayBuffer());
            if (bytes.length > 2000) return { ok: true, image: await upload(bytes, ct.includes("png") ? "image/png" : "image/jpeg", "plugins"), engine: "pollinations" };
            tried.push("Pollinations: empty image");
          } else {
            const t = (await r.text()).slice(0, 400);
            if (r.status === 402 || r.status === 429 || r.status === 503) {
              const m = /retry after (\d+)\s*s/i.exec(t);
              wait = Math.min(48, Math.max(5, m ? Number(m[1]) + 2 : 47));
            }
            if (i === 1 || !wait) tried.push(`Pollinations: HTTP ${r.status}${r.status === 402 ? " (free limit, 1 image per 45 s)" : r.status === 503 ? " (busy)" : ""}`);
          }
        } catch (e) { tried.push(`Pollinations: ${String((e as Error)?.message ?? e).slice(0, 80)}`); }
        if (!wait || i === 1) break;
        await new Promise((ok) => setTimeout(ok, wait * 1000));
      }
      return { ok: false, error: `No image engine could draw it right now. ${tried.join(" · ")}. Keep the emoji, upload your own image, or try again in a minute.` };
    }

    case "upload": {
      const b64 = String(b.b64 ?? "");
      const mime = /^image\/(png|jpeg|webp)$/.test(String(b.mime)) ? String(b.mime) : "";
      if (!mime) return { ok: false, error: "Only PNG, JPEG or WebP images." };
      if (b64.length < 100 || b64.length > 8_500_000) return { ok: false, error: "Image missing or too big (max about 6 MB)." };
      return { ok: true, url: await upload(b64ToBytes(b64), mime, String(b.folder ?? "misc")) };
    }
  }
  return { ok: false, error: "Unknown action" };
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
    return json(await act(b));
  } catch (e) {
    return json({ ok: false, error: String((e as Error)?.message ?? e).slice(0, 400) });
  }
});
