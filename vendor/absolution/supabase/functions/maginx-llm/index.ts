// MAGIN X cloud - one OpenAI-compatible endpoint for every phone.
//
// The owner picks the real engines in the admin console (AI models tab: any OpenAI-compatible URL + key, or keyless).
// Phones only ever talk to THIS function and only ever see the model name "magin-x": the engine list, keys and the real
// model ids stay in the database (mx_models / admin_private.mx_model_keys) and are read with the shared secret
// MX_FN_SECRET through mx_fn_models(). Engines are tried in priority order; the first one that answers wins.
//
//   POST /maginx-llm/chat/completions   (also /maginx-llm and /maginx-llm/v1/chat/completions)
//     body: a normal OpenAI chat request. model "magin-x-deep" prefers engines marked deep; images in the messages
//     pick engines marked vision. Streaming (SSE) is supported.
//     headers: x-mx-install = the app's install id (used for the daily fair-use cap).
//   GET  /maginx-llm/models -> the public model list (magin-x, magin-x-deep)
//
// Deploy with verify_jwt = false (the app calls it with the publishable key, which is not a JWT).

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-mx-install, x-mx-token",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
};

const PUBLIC_NAME = "magin-x";

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
}
function fail(message: string, status: number, type = "server_error") {
  return json({ error: { message, type, code: status } }, status);
}

type Engine = { id: string; base_url: string; model: string; vision: boolean; tools: boolean; deep: boolean; key: string };

function hasImage(messages: unknown): boolean {
  if (!Array.isArray(messages)) return false;
  return messages.some((m) => Array.isArray(m?.content) && m.content.some((p: any) => p?.type === "image_url" || p?.type === "input_image"));
}

/** Removes everything that could tell the phone which engine answered. */
function scrub(o: any) {
  if (!o || typeof o !== "object") return o;
  o.model = PUBLIC_NAME;
  delete o.system_fingerprint;
  delete o.provider;
  delete o.service_tier;
  delete o.x_groq;
  delete o.prompt_filter_results;
  return o;
}

/** Re-writes an SSE stream line by line so every chunk says model "magin-x". */
function scrubStream(body: ReadableStream<Uint8Array>): ReadableStream<Uint8Array> {
  const enc = new TextEncoder();
  let buf = "";
  const fix = (line: string) => {
    if (!line.startsWith("data:")) return line;
    const data = line.slice(5).trim();
    if (!data || data === "[DONE]") return line;
    try {
      return "data: " + JSON.stringify(scrub(JSON.parse(data)));
    } catch (_) {
      return line;
    }
  };
  return body.pipeThrough(new TextDecoderStream()).pipeThrough(
    new TransformStream<string, Uint8Array>({
      transform(chunk, ctl) {
        buf += chunk;
        let i: number;
        while ((i = buf.indexOf("\n")) >= 0) {
          const line = buf.slice(0, i).replace(/\r$/, "");
          buf = buf.slice(i + 1);
          ctl.enqueue(enc.encode(fix(line) + "\n"));
        }
      },
      flush(ctl) {
        if (buf) ctl.enqueue(enc.encode(fix(buf)));
      },
    }),
  );
}

async function engines(who: string, cap: number): Promise<{ ok: boolean; models?: Engine[]; error?: string }> {
  const url = Deno.env.get("SUPABASE_URL") ?? "";
  const key = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  const r = await fetch(`${url}/rest/v1/rpc/mx_fn_models`, {
    method: "POST",
    headers: { apikey: key, "Content-Type": "application/json" },
    body: JSON.stringify({ p_secret: Deno.env.get("MX_FN_SECRET") ?? "", p_who: who, p_cap: cap }),
    signal: AbortSignal.timeout(8000),
  });
  if (!r.ok) return { ok: false, error: "db" };
  return await r.json();
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  const path = new URL(req.url).pathname;

  if (req.method === "GET") {
    if (/\/models\/?$/.test(path)) {
      return json({ object: "list", data: [PUBLIC_NAME, PUBLIC_NAME + "-deep"].map((id) => ({ id, object: "model", owned_by: "magin-x" })) });
    }
    return json({ ok: true, name: "MAGIN X cloud" });
  }
  if (req.method !== "POST") return fail("POST only", 405, "invalid_request_error");

  let body: any;
  try {
    body = await req.json();
  } catch (_) {
    return fail("Bad request", 400, "invalid_request_error");
  }
  if (!body || !Array.isArray(body.messages) || body.messages.length === 0) return fail("messages is required", 400, "invalid_request_error");
  if (JSON.stringify(body).length > 1_500_000) return fail("Request too large", 413, "invalid_request_error");

  const install = (req.headers.get("x-mx-install") ?? "").trim();
  const ip = (req.headers.get("x-forwarded-for") ?? "").split(",")[0].trim();
  const who = /^[0-9a-f-]{16,40}$/.test(install) ? "i:" + install : "ip:" + (ip || "unknown");
  const cap = who.startsWith("i:") ? 400 : 150;

  let list: Engine[] = [];
  try {
    const e = await engines(who, cap);
    if (!e.ok) {
      if (e.error === "limit") return fail("You've reached today's MAGIN X cloud limit. It resets at midnight (UTC).", 429, "rate_limit");
      return fail("MAGIN X cloud is unavailable right now. Try again in a moment.", 503);
    }
    list = e.models ?? [];
  } catch (_) {
    return fail("MAGIN X cloud is unavailable right now. Try again in a moment.", 503);
  }
  if (list.length === 0) return fail("MAGIN X cloud isn't switched on yet.", 503);

  const wantsVision = hasImage(body.messages);
  const wantsDeep = String(body.model ?? "").endsWith("-deep");
  const wantsTools = Array.isArray(body.tools) && body.tools.length > 0;

  let order = list.slice();
  if (wantsVision) {
    order = order.filter((m) => m.vision);
    if (order.length === 0) return fail("MAGIN X cloud can't read images right now.", 503);
  }
  if (wantsDeep) order = [...order.filter((m) => m.deep), ...order.filter((m) => !m.deep)];
  if (wantsTools) order = [...order.filter((m) => m.tools), ...order.filter((m) => !m.tools)];

  const stream = body.stream === true;
  const started = Date.now();
  let lastStatus = 503;

  for (const m of order.slice(0, 5)) {
    if (Date.now() - started > 100_000) break;
    const payload: any = { ...body, model: m.model };
    if (wantsTools && !m.tools) {
      delete payload.tools;
      delete payload.tool_choice;
      delete payload.parallel_tool_calls;
    }
    // GPT-6 family (e.g. gpt-6-luna on Puter): Chat Completions only does tool calls with reasoning_effort "none".
    if (payload.tools && /(^|\/)gpt-6/i.test(m.model) && payload.reasoning_effort == null) payload.reasoning_effort = "none";
    if (stream) payload.stream_options = { include_usage: false, ...(body.stream_options ?? {}) };
    const headers: Record<string, string> = { "Content-Type": "application/json", Accept: stream ? "text/event-stream" : "application/json" };
    if (m.key) headers.Authorization = `Bearer ${m.key}`;
    let r: Response;
    try {
      r = await fetch(`${m.base_url}/chat/completions`, {
        method: "POST",
        headers,
        body: JSON.stringify(payload),
        signal: AbortSignal.timeout(stream ? 150_000 : 90_000),
      });
    } catch (e) {
      console.log(`engine ${m.id} unreachable: ${String(e).slice(0, 160)}`);
      lastStatus = 504;
      continue;
    }
    if (!r.ok) {
      const t = (await r.text()).slice(0, 300);
      console.log(`engine ${m.id} -> ${r.status}: ${t}`);
      lastStatus = r.status;
      // A broken request (400) from the phone fails everywhere; only bail early when every engine would agree.
      continue;
    }
    if (stream && (r.headers.get("content-type") ?? "").includes("text/event-stream") && r.body) {
      return new Response(scrubStream(r.body), {
        status: 200,
        headers: { ...cors, "Content-Type": "text/event-stream; charset=utf-8", "Cache-Control": "no-cache" },
      });
    }
    let out: any;
    try {
      out = await r.json();
    } catch (_) {
      console.log(`engine ${m.id} sent non-JSON`);
      continue;
    }
    if (out?.error || !Array.isArray(out?.choices) || out.choices.length === 0) {
      console.log(`engine ${m.id} empty/error: ${JSON.stringify(out?.error ?? {}).slice(0, 200)}`);
      continue;
    }
    scrub(out);
    if (stream) {
      // The engine ignored stream=true: hand the phone a tiny one-chunk stream instead.
      const c = out.choices[0] ?? {};
      const chunk = {
        id: out.id ?? "mx",
        object: "chat.completion.chunk",
        created: out.created ?? Math.floor(Date.now() / 1000),
        model: PUBLIC_NAME,
        choices: [{ index: 0, delta: { role: "assistant", content: c.message?.content ?? "", tool_calls: c.message?.tool_calls }, finish_reason: c.finish_reason ?? "stop" }],
      };
      return new Response(`data: ${JSON.stringify(chunk)}\n\ndata: [DONE]\n\n`, {
        headers: { ...cors, "Content-Type": "text/event-stream; charset=utf-8" },
      });
    }
    return json(out);
  }
  if (lastStatus === 429) return fail("MAGIN X cloud is very busy. Try again in a minute.", 429, "rate_limit");
  return fail("MAGIN X cloud couldn't answer right now. Try again in a moment.", 503);
});
