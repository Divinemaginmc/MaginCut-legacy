// maginx-mcp: hosted MCP bridge for servers that normally only run on a computer (npx / docker / uvx).
// Phones can't start local processes, so MAGIN X reaches these as ordinary remote MCP servers over Streamable HTTP:
//
//   POST /functions/v1/maginx-mcp/brave   Brave Search (web, news, images, videos). Each user sends THEIR OWN key:
//                                         header "X-Brave-Key: <key>" (or "Authorization: Bearer <key>").
//   POST /functions/v1/maginx-mcp/time    Current time and time-zone conversion (the official "time" server). No key.
//   GET  /functions/v1/maginx-mcp         Lists the bridged servers.
//
// Stateless: no sessions, every reply is plain JSON. Keys are only forwarded to the upstream API, never stored or logged.
// Deploy with verify_jwt = false (phones call it without a Supabase session).

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, content-type, accept, mcp-session-id, mcp-protocol-version, x-brave-key",
  "Access-Control-Allow-Methods": "GET, POST, DELETE, OPTIONS",
};
const json = (body: unknown, status = 200) =>
  new Response(body === null ? null : JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });

const PROTOCOLS = ["2025-06-18", "2025-03-26", "2024-11-05"];

type Tool = { name: string; description: string; inputSchema: Record<string, unknown>; annotations?: Record<string, unknown> };
type Ctx = { key: string };
type Server = {
  name: string; title: string; version: string; instructions: string; needsKey: boolean;
  tools: Tool[];
  call: (tool: string, args: Record<string, any>, ctx: Ctx) => Promise<string>;
};

class ToolError extends Error {}

// ------------------------------------------------------------------ Brave Search

const BRAVE = "https://api.search.brave.com/res/v1";
const FRESH = { type: "string", enum: ["pd", "pw", "pm", "py"], description: "Only results from the past day (pd), week (pw), month (pm) or year (py)." };
const COUNTRY = { type: "string", description: "Two-letter country code to bias results, e.g. KE, US, GB." };
const readOnly = { readOnlyHint: true, openWorldHint: true };

const clamp = (v: unknown, lo: number, hi: number, d: number) => {
  const n = Number(v);
  return Number.isFinite(n) ? Math.max(lo, Math.min(hi, Math.round(n))) : d;
};
const strip = (s: unknown) => String(s ?? "").replace(/<[^>]+>/g, "").replace(/&#39;/g, "'").replace(/&quot;/g, '"').replace(/&amp;/g, "&").trim();

async function brave(path: string, params: Record<string, string | number | undefined>, key: string) {
  if (!key) throw new ToolError("Add your Brave Search API key in this plugin's settings first (free plan at api-dashboard.search.brave.com).");
  const u = new URL(`${BRAVE}/${path}`);
  for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== "") u.searchParams.set(k, String(v));
  const r = await fetch(u, { headers: { Accept: "application/json", "X-Subscription-Token": key }, signal: AbortSignal.timeout(20_000) });
  if (r.status === 401 || r.status === 403) throw new ToolError("Brave rejected the API key. Check it in this plugin's settings (api-dashboard.search.brave.com → API keys).");
  if (r.status === 422) {
    const t = await r.text();
    throw new ToolError(/subscription|plan/i.test(t) ? "Your Brave plan doesn't include this search type." : `Brave couldn't run that search: ${t.slice(0, 200)}`);
  }
  if (r.status === 429) throw new ToolError("Brave's rate limit was hit (the free plan allows about 1 search per second and a monthly quota). Try again shortly.");
  if (!r.ok) throw new ToolError(`Brave Search error (HTTP ${r.status}).`);
  return await r.json();
}

const braveServer: Server = {
  name: "brave-search", title: "Brave Search", version: "1.0.0", needsKey: true,
  instructions: "Independent web index. Use brave_web_search for facts and sources, brave_news_search for recent events, brave_image_search / brave_video_search for media. Cite the URLs you use.",
  tools: [
    {
      name: "brave_web_search",
      description: "Search the web with Brave's independent index. Returns titles, URLs, snippets and page age. Use for current facts, documentation, comparisons and sources.",
      inputSchema: {
        type: "object", required: ["query"],
        properties: {
          query: { type: "string", description: "Search query (max 400 characters)." },
          count: { type: "integer", minimum: 1, maximum: 20, description: "Results to return (default 10)." },
          offset: { type: "integer", minimum: 0, maximum: 9, description: "Page offset for more results (default 0)." },
          freshness: FRESH, country: COUNTRY,
        },
      },
      annotations: readOnly,
    },
    {
      name: "brave_news_search",
      description: "Search recent news articles. Returns headline, source, age, URL and summary. Use for breaking news and what happened recently.",
      inputSchema: {
        type: "object", required: ["query"],
        properties: {
          query: { type: "string", description: "News search query." },
          count: { type: "integer", minimum: 1, maximum: 20, description: "Articles to return (default 10)." },
          freshness: FRESH, country: COUNTRY,
        },
      },
      annotations: readOnly,
    },
    {
      name: "brave_image_search",
      description: "Search for images. Returns the image URL, thumbnail, title and the page it comes from.",
      inputSchema: {
        type: "object", required: ["query"],
        properties: {
          query: { type: "string", description: "What to find images of." },
          count: { type: "integer", minimum: 1, maximum: 20, description: "Images to return (default 8)." },
        },
      },
      annotations: readOnly,
    },
    {
      name: "brave_video_search",
      description: "Search for videos (YouTube and others). Returns title, URL, duration, age and description.",
      inputSchema: {
        type: "object", required: ["query"],
        properties: {
          query: { type: "string", description: "Video search query." },
          count: { type: "integer", minimum: 1, maximum: 20, description: "Videos to return (default 8)." },
          freshness: FRESH,
        },
      },
      annotations: readOnly,
    },
  ],
  async call(tool, a, { key }) {
    const q = String(a.query ?? "").trim().slice(0, 400);
    if (!q) throw new ToolError("query is required.");
    const country = typeof a.country === "string" && /^[a-z]{2}$/i.test(a.country) ? a.country.toUpperCase() : undefined;
    const freshness = ["pd", "pw", "pm", "py"].includes(a.freshness) ? a.freshness : undefined;
    switch (tool) {
      case "brave_web_search": {
        const d = await brave("web/search", { q, count: clamp(a.count, 1, 20, 10), offset: clamp(a.offset, 0, 9, 0), freshness, country, safesearch: "moderate", extra_snippets: "true" }, key);
        const out: string[] = [];
        const ib = d?.infobox?.results?.[0];
        if (ib) out.push(`Infobox: ${strip(ib.title)}: ${strip(ib.long_desc || ib.description)}`.slice(0, 600));
        (d?.web?.results ?? []).forEach((r: any, i: number) => {
          const extra = (r.extra_snippets ?? []).slice(0, 2).map(strip).join(" … ");
          out.push(`${i + 1}. ${strip(r.title)}\n${r.url}${r.age ? `\n(${r.age})` : ""}\n${strip(r.description)}${extra ? `\n${extra}` : ""}`);
        });
        (d?.news?.results ?? []).slice(0, 3).forEach((r: any) => out.push(`News: ${strip(r.title)}\n${r.url}${r.age ? ` (${r.age})` : ""}`));
        return out.length ? out.join("\n\n") : `No web results for "${q}".`;
      }
      case "brave_news_search": {
        const d = await brave("news/search", { q, count: clamp(a.count, 1, 20, 10), freshness, country, safesearch: "moderate" }, key);
        const out = (d?.results ?? []).map((r: any, i: number) =>
          `${i + 1}. ${strip(r.title)}\n${r.url}\n${[r.meta_url?.hostname, r.age].filter(Boolean).join(" · ")}\n${strip(r.description)}`);
        return out.length ? out.join("\n\n") : `No news for "${q}".`;
      }
      case "brave_image_search": {
        const d = await brave("images/search", { q, count: clamp(a.count, 1, 20, 8), safesearch: "strict" }, key);
        const out = (d?.results ?? []).map((r: any, i: number) =>
          `${i + 1}. ${strip(r.title)}\nImage: ${r.properties?.url ?? r.thumbnail?.src ?? ""}\nThumbnail: ${r.thumbnail?.src ?? ""}\nPage: ${r.url}${r.source ? ` (${r.source})` : ""}`);
        return out.length ? out.join("\n\n") : `No images for "${q}".`;
      }
      case "brave_video_search": {
        const d = await brave("videos/search", { q, count: clamp(a.count, 1, 20, 8), freshness, safesearch: "moderate" }, key);
        const out = (d?.results ?? []).map((r: any, i: number) =>
          `${i + 1}. ${strip(r.title)}\n${r.url}\n${[r.video?.duration, r.age, r.meta_url?.hostname].filter(Boolean).join(" · ")}\n${strip(r.description)}`);
        return out.length ? out.join("\n\n") : `No videos for "${q}".`;
      }
    }
    throw new ToolError(`Unknown tool ${tool}`);
  },
};

// ------------------------------------------------------------------ Time

function zoneOk(tz: string) {
  try { new Intl.DateTimeFormat("en-US", { timeZone: tz }); return true; } catch { return false; }
}
function partsIn(tz: string, d: Date) {
  const f = new Intl.DateTimeFormat("en-CA", { timeZone: tz, hourCycle: "h23", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit", weekday: "long" });
  const p: Record<string, string> = {};
  for (const x of f.formatToParts(d)) p[x.type] = x.value;
  return p;
}
function offsetMin(tz: string, d: Date) {
  const p = partsIn(tz, d);
  const asUtc = Date.UTC(+p.year, +p.month - 1, +p.day, +p.hour, +p.minute, +p.second);
  return Math.round((asUtc - d.getTime()) / 60000);
}
const fmtOff = (m: number) => `${m < 0 ? "-" : "+"}${String(Math.floor(Math.abs(m) / 60)).padStart(2, "0")}:${String(Math.abs(m) % 60).padStart(2, "0")}`;
function describe(tz: string, d: Date) {
  const p = partsIn(tz, d);
  return { timezone: tz, datetime: `${p.year}-${p.month}-${p.day}T${p.hour}:${p.minute}:${p.second}${fmtOff(offsetMin(tz, d))}`, day_of_week: p.weekday, utc_offset: fmtOff(offsetMin(tz, d)) };
}
function needZone(v: unknown, field: string) {
  const tz = String(v ?? "").trim();
  if (!tz) throw new ToolError(`${field} is required (an IANA name like Africa/Nairobi).`);
  if (!zoneOk(tz)) throw new ToolError(`Unknown time zone "${tz}". Use an IANA name like Africa/Nairobi or America/New_York.`);
  return tz;
}

const timeServer: Server = {
  name: "time", title: "Time", version: "1.0.0", needsKey: false,
  instructions: "Use get_current_time before answering anything about today's date or the time somewhere; use convert_time for meetings across time zones.",
  tools: [
    {
      name: "get_current_time",
      description: "Get the current date, time and day of the week in a time zone.",
      inputSchema: { type: "object", required: ["timezone"], properties: { timezone: { type: "string", description: "IANA time zone, e.g. Africa/Nairobi, Europe/London, America/New_York." } } },
      annotations: { readOnlyHint: true },
    },
    {
      name: "convert_time",
      description: "Convert a time of day (today) from one time zone to another.",
      inputSchema: {
        type: "object", required: ["source_timezone", "time", "target_timezone"],
        properties: {
          source_timezone: { type: "string", description: "IANA zone the time is in." },
          time: { type: "string", description: "24-hour time, HH:MM." },
          target_timezone: { type: "string", description: "IANA zone to convert to." },
        },
      },
      annotations: { readOnlyHint: true },
    },
  ],
  async call(tool, a) {
    if (tool === "get_current_time") return JSON.stringify(describe(needZone(a.timezone, "timezone"), new Date()), null, 2);
    if (tool === "convert_time") {
      const src = needZone(a.source_timezone, "source_timezone"), dst = needZone(a.target_timezone, "target_timezone");
      const m = /^([01]?\d|2[0-3]):([0-5]\d)$/.exec(String(a.time ?? "").trim());
      if (!m) throw new ToolError("time must be HH:MM in 24-hour format, e.g. 14:30.");
      const today = partsIn(src, new Date());
      // Wall-clock time in src -> instant: subtract src's offset, then re-check once for DST edges.
      const wall = Date.UTC(+today.year, +today.month - 1, +today.day, +m[1], +m[2]);
      const first = wall - offsetMin(src, new Date(wall)) * 60000;
      const at = new Date(wall - offsetMin(src, new Date(first)) * 60000);
      const diffH = (offsetMin(dst, at) - offsetMin(src, at)) / 60;
      return JSON.stringify({ source: describe(src, at), target: describe(dst, at), time_difference: `${diffH >= 0 ? "+" : ""}${diffH}h` }, null, 2);
    }
    throw new ToolError(`Unknown tool ${tool}`);
  },
};

// ------------------------------------------------------------------ MCP plumbing

const SERVERS: Record<string, Server> = { brave: braveServer, time: timeServer };

function keyFrom(req: Request) {
  const x = req.headers.get("x-brave-key")?.trim();
  if (x) return x;
  const auth = req.headers.get("authorization")?.trim() ?? "";
  const m = /^Bearer\s+(.+)$/i.exec(auth);
  // Supabase JWTs (anon key etc.) are not upstream keys.
  return m && !m[1].startsWith("eyJ") ? m[1].trim() : "";
}

async function handle(msg: any, s: Server, ctx: Ctx): Promise<any | null> {
  const id = msg?.id;
  const isRequest = id !== undefined && id !== null;
  const reply = (result: unknown) => ({ jsonrpc: "2.0", id, result });
  const fail = (code: number, message: string) => ({ jsonrpc: "2.0", id: isRequest ? id : null, error: { code, message } });
  if (!msg || msg.jsonrpc !== "2.0" || typeof msg.method !== "string") return fail(-32600, "Invalid request");
  if (!isRequest) return null; // notifications (initialized, cancelled, …)
  switch (msg.method) {
    case "initialize": {
      const asked = msg.params?.protocolVersion;
      return reply({
        protocolVersion: PROTOCOLS.includes(asked) ? asked : PROTOCOLS[1],
        capabilities: { tools: { listChanged: false } },
        serverInfo: { name: `maginx-${s.name}`, title: s.title, version: s.version },
        instructions: s.instructions,
      });
    }
    case "ping": return reply({});
    case "tools/list": return reply({ tools: s.tools });
    case "tools/call": {
      const name = String(msg.params?.name ?? "");
      if (!s.tools.some((t) => t.name === name)) return fail(-32602, `Unknown tool: ${name}`);
      const args = msg.params?.arguments && typeof msg.params.arguments === "object" ? msg.params.arguments : {};
      try {
        const text = await s.call(name, args, ctx);
        return reply({ content: [{ type: "text", text: text.slice(0, 60_000) }], isError: false });
      } catch (e) {
        const text = e instanceof ToolError ? e.message : `The ${s.title} bridge hit an error: ${(e as Error)?.message ?? e}`;
        return reply({ content: [{ type: "text", text }], isError: true });
      }
    }
    case "resources/list": return reply({ resources: [] });
    case "prompts/list": return reply({ prompts: [] });
    default: return fail(-32601, `Method not found: ${msg.method}`);
  }
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { headers: cors });
  const path = new URL(req.url).pathname.replace(/\/+$/, "");
  const slug = path.split("/").pop() ?? "";
  const s = SERVERS[slug];

  if (!s) {
    if (req.method === "GET") {
      return json({
        bridge: "maginx-mcp",
        servers: Object.entries(SERVERS).map(([k, v]) => ({ path: k, name: v.title, needs_key: v.needsKey, tools: v.tools.map((t) => t.name) })),
      });
    }
    return json({ error: `Unknown server. Use one of: ${Object.keys(SERVERS).join(", ")}` }, 404);
  }

  if (req.method === "GET") return json({ error: "This server is stateless; POST JSON-RPC messages to it." }, 405);
  if (req.method === "DELETE") return new Response(null, { status: 204, headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  let body: any;
  try { body = await req.json(); } catch { return json({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "Parse error" } }, 400); }
  const ctx: Ctx = { key: keyFrom(req) };

  if (Array.isArray(body)) {
    const out = (await Promise.all(body.slice(0, 20).map((m) => handle(m, s, ctx)))).filter((x) => x !== null);
    return out.length ? json(out) : new Response(null, { status: 202, headers: cors });
  }
  const out = await handle(body, s, ctx);
  return out === null ? new Response(null, { status: 202, headers: cors }) : json(out);
});
