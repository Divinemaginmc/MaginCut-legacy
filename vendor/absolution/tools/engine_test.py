#!/usr/bin/env python3
"""Tests every AI engine MAGIN X uses, the same way the app calls it (same URLs, models, headers, streaming), plus the
keyless candidates from the owner's 5 Dec "setup" list. Prints compact GitHub annotations (one per group) so the
results can be read from the run's check annotations.

Groups: TEXT (each chat gateway x model, streamed), VISION (vision models with a small red image), TOOLS (tool calling on
the first working model of each gateway), IMAGE (every image engine), SEARCH (web search sources), CAND (candidates:
G4F public proxies, Tavily keyless, Context.dev, Hugging Face Spaces via the Gradio API).
Usage: python3 tools/engine_test.py
"""
import base64, json, os, struct, sys, time, urllib.error, urllib.parse, urllib.request, zlib
from concurrent.futures import ThreadPoolExecutor

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
UA = "MAGIN-X/1.6 (Android)"


def env(name):
    v = os.environ.get(name, "").strip()
    if not v:
        for f in (".env", ".env.example"):
            p = os.path.join(ROOT, f)
            if os.path.exists(p):
                for line in open(p, encoding="utf-8"):
                    if line.startswith(name + "="):
                        v = line.split("=", 1)[1].strip()
                        break
            if v:
                break
    return "" if (not v or "DEFAULT_VALUE" in v) else v


def http(url, body=None, headers=None, timeout=60, method=None):
    data = None if body is None else (body if isinstance(body, bytes) else json.dumps(body).encode())
    h = {"User-Agent": UA, "Accept": "application/json, text/event-stream"}
    if body is not None and not isinstance(body, bytes):
        h["Content-Type"] = "application/json"
    h.update(headers or {})
    req = urllib.request.Request(url, data=data, headers=h, method=method or ("POST" if data is not None else "GET"))
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, r.headers.get("Content-Type", ""), r.read(), dict(r.headers)
    except urllib.error.HTTPError as e:
        try:
            raw = e.read()
        except Exception:  # noqa: BLE001
            raw = b""
        return e.code, e.headers.get("Content-Type", "") if e.headers else "", raw, dict(e.headers or {})


def short(b, n=110):
    if isinstance(b, bytes):
        b = b.decode("utf-8", "replace")
    return " ".join(str(b).split())[:n]


def red_png(size=64):
    raw = b"".join(b"\x00" + b"\xdd\x22\x22" * size for _ in range(size))
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


RED = "data:image/png;base64," + base64.b64encode(red_png()).decode()


def parse_chat(ctype, raw):
    """Streamed (SSE) or plain JSON chat completion -> (text, tool_calls, error)."""
    txt = raw.decode("utf-8", "replace")
    if "event-stream" in ctype or txt.lstrip().startswith("data:"):
        out, calls = [], 0
        for line in txt.splitlines():
            line = line.strip()
            if not line.startswith("data:"):
                continue
            d = line[5:].strip()
            if d == "[DONE]":
                break
            try:
                j = json.loads(d)
            except Exception:  # noqa: BLE001
                continue
            if "error" in j:
                return "", 0, short(json.dumps(j["error"]))
            for c in j.get("choices") or []:
                delta = c.get("delta") or c.get("message") or {}
                out.append(delta.get("content") or "")
                calls += len(delta.get("tool_calls") or [])
        return "".join(out), calls, ""
    try:
        j = json.loads(txt)
    except Exception:  # noqa: BLE001
        return "", 0, "not JSON: " + short(txt)
    if "error" in j:
        return "", 0, short(json.dumps(j["error"]))
    ch = (j.get("choices") or [{}])[0]
    m = ch.get("message") or {}
    return (m.get("content") or ""), len(m.get("tool_calls") or []), ""


def chat(url, model, headers, messages, max_tokens=None, extra=None, timeout=75):
    body = {"model": model, "messages": messages, "stream": True, "temperature": 0.2}
    if max_tokens:
        body["max_tokens"] = max_tokens
    body.update(extra or {})
    t = time.time()
    try:
        st, ct, raw, _ = http(url, body, headers, timeout)
    except Exception as e:  # noqa: BLE001
        return False, f"{type(e).__name__} {short(str(e), 60)}", time.time() - t, ""
    dt = time.time() - t
    if st != 200:
        return False, f"HTTP {st} {short(raw, 90)}", dt, ""
    text, calls, err = parse_chat(ct, raw)
    if err:
        return False, "error " + err, dt, ""
    if not text.strip() and not calls:
        return False, "empty reply", dt, ""
    return True, short(text, 30) if text.strip() else f"{calls} tool call(s)", dt, text


# ---- the app's chat gateways (keep in sync with maginx/.../ai/ChatEngine.kt) -------------------------------------
CF_ACC = env("CLOUDFLARE_ACCOUNT_ID")
KILO_H = {"HTTP-Referer": "https://kilocode.ai", "X-Title": "Kilo Code"}
GATEWAYS = [
    # id, url, key env (or None), anonymous bearer, models, deep, vision, extra headers, openRouterStyle, maxTokens
    ("gemini", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", "GEMINI_API_KEY", None,
     ["gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-4-hydrogen"], [], ["gemini-3.8-flash", "gemini-3.5-flash-lite"], {}, False, None),
    ("grexlabs", "https://api.grexlabs.in/v1/chat/completions", None, "anonymous",
     ["auto:free"], ["nvidia/nemotron-3-ultra-550b-a55b:free"], [], {}, False, None),
    ("runcrate", "https://api.runcrate.ai/v1/chat/completions", "RUNCRATE_API_KEY", None,
     ["deepseek-ai/DeepSeek-V4.1-Flash", "zai-org/GLM-5.3-Flash"], ["zai-org/GLM-5.3", "Qwen/Qwen3.8-Flash", "openai/gpt-oss-120b"],
     ["deepseek-ai/DeepSeek-V4.1-Flash", "zai-org/GLM-5.3-Flash"], {}, False, None),
    ("groq", "https://api.groq.com/openai/v1/chat/completions", "GROQ_API_KEY", None,
     ["openai/gpt-oss-120b", "openai/gpt-oss-20b"], [], [], {}, False, None),
    ("cloudflare", f"https://api.cloudflare.com/client/v4/accounts/{CF_ACC}/ai/v1/chat/completions", "CLOUDFLARE_API_TOKEN", None,
     ["@cf/openai/gpt-oss-120b", "@cf/meta/llama-3.3-70b-instruct-fp8-fast"], ["@cf/qwen/qwq-32b"], ["@cf/meta/llama-4-scout-17b-16e-instruct"], {}, False, 2048),
    ("huggingface", "https://router.huggingface.co/v1/chat/completions", "HF_TOKEN", None,
     ["openai/gpt-oss-120b", "meta-llama/Llama-3.3-70B-Instruct"], ["deepseek-ai/DeepSeek-R1"], ["meta-llama/Llama-4-Scout-17B-16E-Instruct"], {}, False, 2048),
    ("openrouter", "https://openrouter.ai/api/v1/chat/completions", "OPENROUTER_API_KEY", None,
     ["google/gemma-4-31b-it:free", "nvidia/nemotron-3-ultra-550b-a55b:free"], [], [], {}, True, None),
    ("kilo", "https://api.kilo.ai/api/openrouter/chat/completions", None, None,
     ["kilo-auto/free", "nvidia/nemotron-3.5-lightning:free"], ["nvidia/nemotron-3-ultra-550b-a55b:free"],
     ["nvidia/nemotron-3.5-super-vl:free", "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free"], KILO_H, True, None),
    ("llm7", "https://api.llm7.io/v1/chat/completions", None, "unused", ["fast", "default"], [], ["default"], {}, False, None),
    ("plugsky", "https://api.plugsky.com/v1/chat/completions", "PLUGSKY_API_KEY", None, ["plugsky-lite", "plugsky-micro"], [], ["plugsky-lite"], {}, False, 2000),
    ("kilogw", "https://api.kilo.ai/api/gateway/chat/completions", None, None, ["kilo-auto/free"], [], [], KILO_H, True, None),
    ("pollinations", "https://text.pollinations.ai/openai/chat/completions", None, None, ["openai-fast", "openai"], [], [], {}, False, None),
]

ASK = [{"role": "system", "content": "Reply with the single word OK."}, {"role": "user", "content": "ping"}]
TOOL = [{"type": "function", "function": {"name": "get_time", "description": "Get the current time in a city",
                                          "parameters": {"type": "object", "properties": {"city": {"type": "string"}}, "required": ["city"]}}}]


def headers_for(key_env, bearer, extra):
    h = dict(extra)
    if key_env:
        k = env(key_env)
        if not k:
            return None
        h["Authorization"] = "Bearer " + k
    elif bearer:
        h["Authorization"] = "Bearer " + bearer
    return h


def try_twice(fn):
    r = fn()
    if not r[0]:
        time.sleep(4)
        r2 = fn()
        if r2[0]:
            return r2[0], r2[1] + " (2nd try)", r2[2], r2[3]
    return r


def test_gateway(g):
    gid, url, key_env, bearer, models, deep, vision, extra, ors, mt = g
    h = headers_for(key_env, bearer, extra)
    res = {"id": gid, "text": {}, "deep": {}, "vision": {}, "tools": ""}
    if h is None:
        res["skip"] = f"no {key_env}"
        return res
    ex = {"reasoning": {"enabled": False}} if ors else {}
    for m in models:
        ok, msg, dt, _ = try_twice(lambda: chat(url, m, h, ASK, mt, ex))
        res["text"][m] = (ok, f"{msg} {dt:.1f}s")
    for m in deep:
        ok, msg, dt, _ = try_twice(lambda: chat(url, m, h, ASK, mt, {}, timeout=110))
        res["deep"][m] = (ok, f"{msg} {dt:.1f}s")
    for m in vision:
        msgs = [{"role": "user", "content": [{"type": "text", "text": "What single colour fills this image? Answer with one word."},
                                              {"type": "image_url", "image_url": {"url": RED}}]}]
        ok, msg, dt, text = try_twice(lambda: chat(url, m, h, msgs, mt, ex))
        good = ok and "red" in text.lower()
        res["vision"][m] = (good, f"{msg} {dt:.1f}s" + ("" if good or not ok else " (wrong colour)"))
    first = next((m for m, (ok, _) in res["text"].items() if ok), None)
    if first:
        msgs = [{"role": "user", "content": "What time is it in Nairobi? Use the tool."}]
        ok, msg, dt, _ = chat(url, first, h, msgs, mt, dict(ex, tools=TOOL, tool_choice="auto"))
        res["tools"] = f"{first.split('/')[-1]} {'ok' if ok else 'FAIL'} {msg} {dt:.1f}s"
    return res


# ---- image engines -----------------------------------------------------------------------------------------------
def is_image(raw):
    return raw[:3] == b"\xff\xd8\xff" or raw[:8] == b"\x89PNG\r\n\x1a\n" or raw[:4] == b"RIFF"


def img_pollinations_public():
    p = urllib.parse.quote("a red apple on a wooden table, photo")
    t = time.time()
    st, ct, raw, _ = http(f"https://image.pollinations.ai/prompt/{p}?model=flux&width=512&height=512&seed=7&nologo=true", timeout=90)
    return st == 200 and ct.startswith("image") and len(raw) > 2000, f"HTTP {st} {ct} {len(raw)}B {time.time() - t:.1f}s"


def img_gen(model):
    def f():
        key = env("POLLINATIONS_API_KEY")
        if not key:
            return False, "no POLLINATIONS_API_KEY"
        t = time.time()
        st, _, raw, _ = http("https://gen.pollinations.ai/v1/images/generations",
                             {"model": model, "prompt": "a red apple on a wooden table", "size": "1024x1024", "response_format": "b64_json", "n": 1},
                             {"Authorization": "Bearer " + key}, 120)
        ok = st == 200 and b"b64_json" in raw
        return ok, f"HTTP {st} {'' if ok else short(raw, 90)} {time.time() - t:.1f}s"
    return f


def img_cloudflare():
    tok = env("CLOUDFLARE_API_TOKEN")
    if not tok or not CF_ACC:
        return False, "no Cloudflare token/account"
    t = time.time()
    st, _, raw, _ = http(f"https://api.cloudflare.com/client/v4/accounts/{CF_ACC}/ai/run/@cf/black-forest-labs/flux-1-schnell",
                         {"prompt": "a red apple", "steps": 6}, {"Authorization": "Bearer " + tok}, 90)
    ok = st == 200 and b'"image"' in raw
    return ok, f"HTTP {st} {'' if ok else short(raw, 90)} {time.time() - t:.1f}s"


def mcp_call(url, tool, args, timeout=100):
    h = {"Accept": "application/json, text/event-stream"}
    st, ct, raw, hd = http(url, {"jsonrpc": "2.0", "id": 1, "method": "initialize",
                                 "params": {"protocolVersion": "2025-06-18", "capabilities": {}, "clientInfo": {"name": "maginx-test", "version": "1"}}}, h, 30)
    if st != 200:
        return None, f"init HTTP {st} {short(raw, 80)}"
    sid = next((v for k, v in hd.items() if k.lower() == "mcp-session-id"), None)
    if sid:
        h["Mcp-Session-Id"] = sid
    http(url, {"jsonrpc": "2.0", "method": "notifications/initialized"}, h, 20)
    st, ct, raw, _ = http(url, {"jsonrpc": "2.0", "id": 2, "method": "tools/call", "params": {"name": tool, "arguments": args}}, h, timeout)
    txt = raw.decode("utf-8", "replace")
    for line in txt.splitlines():
        if line.startswith("data:"):
            try:
                j = json.loads(line[5:])
                if j.get("id") == 2:
                    return j, f"HTTP {st}"
            except Exception:  # noqa: BLE001
                pass
    try:
        return json.loads(txt), f"HTTP {st}"
    except Exception:  # noqa: BLE001
        return None, f"HTTP {st} {short(txt, 80)}"


def img_aicreate():
    t = time.time()
    j, msg = mcp_call("https://aicreate.com/api/mcp", "generate_image", {"prompt": "a red apple on a wooden table", "width": 768, "height": 768})
    content = ((j or {}).get("result") or {}).get("content") or []
    imgs = [c for c in content if c.get("type") == "image" and len(c.get("data", "")) > 2000]
    err = ((j or {}).get("result") or {}).get("isError") or (j or {}).get("error")
    return bool(imgs) and not err, f"{msg} {len(imgs)} image(s) {'' if imgs else short(json.dumps(j)[:200], 100)} {time.time() - t:.1f}s"


def img_horde():
    h = {"apikey": "0000000000", "Client-Agent": "MAGIN-X:1.2:github.com/Divinemaginmc/Absolution-"}
    t = time.time()
    st, _, raw, _ = http("https://aihorde.net/api/v2/generate/async",
                         {"prompt": "a red apple on a table", "params": {"width": 576, "height": 576, "steps": 25, "n": 1, "cfg_scale": 7, "sampler_name": "k_euler_a"},
                          "nsfw": False, "censor_nsfw": True, "r2": True, "shared": False}, h, 30)
    if st not in (200, 202):
        return False, f"submit HTTP {st} {short(raw, 90)}"
    jid = json.loads(raw).get("id", "")
    done = False
    deadline = time.time() + 150
    c = {}
    while time.time() < deadline:
        time.sleep(5)
        st, _, raw, _ = http(f"https://aihorde.net/api/v2/generate/check/{jid}", headers=h, timeout=20)
        if st == 200:
            c = json.loads(raw)
            if c.get("faulted") or not c.get("is_possible", True):
                break
            if c.get("done"):
                done = True
                break
    if not done:
        http(f"https://aihorde.net/api/v2/generate/status/{jid}", headers=h, timeout=20, method="DELETE")
        return False, f"not done in 150 s (queue {c.get('queue_position')}, wait {c.get('wait_time')}s)"
    return True, f"done in {time.time() - t:.0f}s"


def img_hd_cloud():
    url, key = env("SUPABASE_URL").rstrip("/"), env("SUPABASE_ANON_KEY")
    st, _, raw, _ = http(url + "/functions/v1/maginx-image", {"token": "", "prompt": "test"}, {"apikey": key}, 30)
    nv = env("NVIDIA_API_KEY")
    nst = "no key"
    if nv:
        s2, _, r2, _ = http("https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.1-schnell", {"prompt": "a red apple", "width": 768, "height": 768, "steps": 4},
                            {"Authorization": "Bearer " + nv}, 60)
        nst = f"nvidia flux HTTP {s2} {short(r2, 60)}"
    return False, f"maginx-image (signed out) HTTP {st} {short(raw, 60)} | {nst}"


def gradio_space(sub, api, data, timeout=150):
    """Public Hugging Face Space through the Gradio HTTP API (/gradio_api/call/<api>), anonymously."""
    def f():
        base = f"https://{sub}.hf.space"
        t = time.time()
        st, _, raw, _ = http(f"{base}/gradio_api/call/{api}", {"data": data}, {}, 30)
        if st != 200:
            return False, f"call HTTP {st} {short(raw, 90)}"
        eid = json.loads(raw).get("event_id")
        st, _, raw, _ = http(f"{base}/gradio_api/call/{api}/{eid}", headers={"Accept": "text/event-stream"}, timeout=timeout)
        txt = raw.decode("utf-8", "replace")
        ok = "event: complete" in txt and ("url" in txt or "path" in txt)
        last = [l for l in txt.splitlines() if l.startswith("data:")][-1:] or [txt]
        return ok, f"{'complete' if ok else 'FAIL'} {short(last[0], 120)} {time.time() - t:.1f}s"
    return f


# ---- search -----------------------------------------------------------------------------------------------------
def s_ddg_html():
    st, _, raw, _ = http("https://html.duckduckgo.com/html/?q=kenya+capital&kl=wt-wt", headers={"User-Agent": "Mozilla/5.0 (Linux; Android 14) Chrome/131 Mobile"}, timeout=20)
    n = raw.count(b"result__a")
    return st == 200 and n > 0, f"HTTP {st} {n} results"


def s_ddg_instant():
    st, _, raw, _ = http("https://api.duckduckgo.com/?q=nairobi&format=json&no_html=1&skip_disambig=1", timeout=20)
    j = json.loads(raw or b"{}") if st == 200 else {}
    return st == 200 and bool(j.get("AbstractText") or j.get("RelatedTopics")), f"HTTP {st} {short(j.get('AbstractText', ''), 50)}"


def s_wiki():
    st, _, raw, _ = http("https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&utf8=1&srlimit=4&srsearch=nairobi", timeout=20)
    n = len((json.loads(raw).get("query") or {}).get("search") or []) if st == 200 else 0
    return st == 200 and n > 0, f"HTTP {st} {n} results"


def s_tavily_keyless():
    st, _, raw, _ = http("https://api.tavily.com/search", {"query": "capital of Kenya", "max_results": 3}, {"X-Tavily-Access-Mode": "keyless"}, 30)
    n = len(json.loads(raw).get("results") or []) if st == 200 else 0
    return st == 200 and n > 0, f"HTTP {st} {n} results {'' if n else short(raw, 100)}"


def s_context_dev():
    outs = []
    for url, body in (("https://api.context.dev/v1/web/search", {"query": "capital of Kenya"}),
                      ("https://context.dev/v1/web/search", {"query": "capital of Kenya"})):
        st, _, raw, _ = http(url, body, {}, 30)
        outs.append(f"{url.split('//')[1].split('/')[0]} HTTP {st} {short(raw, 70)}")
        if st == 200 and b"http" in raw:
            return True, " | ".join(outs)
    return False, " | ".join(outs)


# ---- candidates from the owner's setup list ----------------------------------------------------------------------
def g4f(provider):
    def f():
        outs = []
        for host in ("https://g4f.space/api", "https://g4f.dev/api"):
            base = f"{host}/{provider}"
            st, _, raw, _ = http(base + "/models", timeout=25)
            models = []
            if st == 200:
                try:
                    j = json.loads(raw)
                    arr = j.get("data") if isinstance(j, dict) else j
                    models = [m.get("id") if isinstance(m, dict) else m for m in (arr or [])][:40]
                except Exception:  # noqa: BLE001
                    pass
            pref = [m for m in models if m and any(k in m.lower() for k in ("gpt-oss-120b", "llama-3.3-70b", "openai", "qwen", "deepseek", "gemma", "mistral"))]
            tryl = (pref or models)[:3] or ["openai"]
            for m in tryl:
                ok, msg, dt, _ = chat(base + "/chat/completions", m, {"Authorization": "Bearer none"}, ASK, 64, timeout=60)
                outs.append(f"{host.split('//')[1]} {m} {'OK' if ok else 'FAIL'} {msg} {dt:.1f}s")
                if ok:
                    # vision on the same route
                    msgs = [{"role": "user", "content": [{"type": "text", "text": "What single colour fills this image? One word."},
                                                          {"type": "image_url", "image_url": {"url": RED}}]}]
                    vok, vmsg, _, vtext = chat(base + "/chat/completions", m, {"Authorization": "Bearer none"}, msgs, 64, timeout=60)
                    outs.append(f"vision {'OK' if vok and 'red' in vtext.lower() else 'no'} {vmsg}")
                    return True, f"models {len(models)}: " + " | ".join(outs)
            outs.append(f"{host.split('//')[1]} models HTTP {st} n={len(models)}")
        return False, " | ".join(outs)
    return f


def run(name, fn):
    t = time.time()
    try:
        ok, msg = fn()
    except Exception as e:  # noqa: BLE001
        ok, msg = False, f"{type(e).__name__}: {short(str(e), 80)}"
    return name, bool(ok), f"{msg}".replace("\n", " ")[:330] + f" [{time.time() - t:.0f}s total]"


def emit(title, lines):
    body = " || ".join(lines).replace("\n", " ").replace("%", "%25")
    for i in range(0, len(body), 3900):
        print(f"::notice title=ENGINE {title}{'' if i == 0 else f' ({i // 3900 + 1})'}::{body[i:i + 3900]}")
    with open(os.environ.get("GITHUB_STEP_SUMMARY", os.devnull), "a", encoding="utf-8") as s:
        s.write(f"### {title}\n" + "\n".join(f"- {l}" for l in lines) + "\n")


if __name__ == "__main__" and "r2" not in sys.argv:
    only = set(sys.argv[1:])
    with ThreadPoolExecutor(16) as ex:
        gw = ex.map(test_gateway, GATEWAYS) if not only or "text" in only else []
        imgs = [("pollinations public flux", img_pollinations_public), ("aicreate mcp", img_aicreate), ("cloudflare flux", img_cloudflare),
                ("horde", img_horde), ("hd cloud", img_hd_cloud)] + [(f"gen {m}", img_gen(m)) for m in
               ("microsoft/mai-image-2.7", "black-forest-labs/flux.2-klein-4b", "tongyi-mai/z-image-turbo", "microsoft/mai-image-2.7-flash")]
        img_f = [ex.submit(run, n, f) for n, f in imgs] if not only or "image" in only else []
        srch = [("ddg html", s_ddg_html), ("ddg instant", s_ddg_instant), ("wikipedia", s_wiki)]
        s_f = [ex.submit(run, n, f) for n, f in srch] if not only or "search" in only else []
        cands = [(f"g4f {p}", g4f(p)) for p in ("pollinations", "groq", "ollama", "nvidia", "auto")] + [
            ("tavily keyless", s_tavily_keyless), ("context.dev", s_context_dev),
            ("hf flux-schnell space", gradio_space("black-forest-labs-flux-1-schnell", "infer", ["a red apple on a wooden table", 0, True, 512, 512, 4])),
        ]
        c_f = [ex.submit(run, n, f) for n, f in cands] if not only or "cand" in only else []
        text, vis, tools = [], [], []
        for r in gw:
            if r.get("skip"):
                text.append(f"{r['id']} SKIP {r['skip']}")
                continue
            parts = [f"{m.split('/')[-1]} {'OK' if ok else 'FAIL'} {msg}" for m, (ok, msg) in r["text"].items()]
            parts += [f"deep {m.split('/')[-1]} {'OK' if ok else 'FAIL'} {msg}" for m, (ok, msg) in r["deep"].items()]
            alive = any(ok for ok, _ in r["text"].values())
            text.append(f"{r['id']} {'ALIVE' if alive else 'DEAD'}: " + "; ".join(parts))
            for m, (ok, msg) in r["vision"].items():
                vis.append(f"{r['id']} {m.split('/')[-1]} {'OK' if ok else 'FAIL'} {msg}")
            if r["tools"]:
                tools.append(f"{r['id']} {r['tools']}")
        if text:
            emit("TEXT", text)
            emit("VISION", vis or ["none"])
            emit("TOOLS", tools or ["none"])
        for title, fs in (("IMAGE", img_f), ("SEARCH", s_f), ("CAND", c_f)):
            if fs:
                emit(title, [f"{n} {'OK' if ok else 'FAIL'} {m}" for n, ok, m in (f.result() for f in fs)])


# ---- round 2 (python3 tools/engine_test.py r2): retests + replacements for dead vision engines --------------------
def r2():
    out = []
    def vis(name, url, model, h, ex=None):
        msgs = [{"role": "user", "content": [{"type": "text", "text": "What single colour fills this image? Answer with one word."},
                                              {"type": "image_url", "image_url": {"url": RED}}]}]
        ok, msg, dt, text = try_twice(lambda: chat(url, model, h, msgs, None, ex or {}))
        return f"vision {name} {model} {'OK' if ok and 'red' in text.lower() else 'FAIL'} {msg} {dt:.1f}s"
    jobs = [
        lambda: vis("groq", "https://api.groq.com/openai/v1/chat/completions", "meta-llama/llama-4-scout-17b-16e-instruct", headers_for("GROQ_API_KEY", None, {})),
        lambda: vis("openrouter", "https://openrouter.ai/api/v1/chat/completions", "google/gemma-4-31b-it:free", headers_for("OPENROUTER_API_KEY", None, {}), {"reasoning": {"enabled": False}}),
        lambda: vis("pollinations", "https://text.pollinations.ai/openai/chat/completions", "openai-fast", {}),
        lambda: vis("pollinations", "https://text.pollinations.ai/openai/chat/completions", "openai", {}),
        lambda: vis("grexlabs", "https://api.grexlabs.in/v1/chat/completions", "auto:free", {"Authorization": "Bearer anonymous"}),
        lambda: vis("kilogw", "https://api.kilo.ai/api/gateway/chat/completions", "kilo-auto/free", KILO_H, {"reasoning": {"enabled": False}}),
        lambda: "llm7 retest " + " ".join(str(x) for x in try_twice(lambda: chat("https://api.llm7.io/v1/chat/completions", "fast", {"Authorization": "Bearer unused"}, ASK))[:2]),
        lambda: "tavily sample " + short(http("https://api.tavily.com/search", {"query": "latest Kenya news", "max_results": 2, "include_answer": True}, {"X-Tavily-Access-Mode": "keyless"}, 30)[2], 600),
        lambda: "context.dev sample " + short(http("https://api.context.dev/v1/web/search", {"query": "latest Kenya news"}, {}, 30)[2], 600),
        lambda: "hf space sample " + run("flux", gradio_space("black-forest-labs-flux-1-schnell", "infer", ["a cat astronaut, photo", 0, True, 1024, 1024, 4]))[2],
    ]
    key = env("POLLINATIONS_API_KEY")
    png = red_png(256)
    for model in ("microsoft/mai-image-2.7-flash", "microsoft/mai-image-2.6-flash", "microsoft/mai-image-2.7"):
        def edit(model=model):
            bnd = "----mx" + str(int(time.time()))
            parts = []
            for k, v in (("model", model), ("prompt", "make it blue"), ("size", "1024x1024"), ("response_format", "b64_json")):
                parts.append(f"--{bnd}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode())
            parts.append(f"--{bnd}\r\nContent-Disposition: form-data; name=\"image\"; filename=\"a.png\"\r\nContent-Type: image/png\r\n\r\n".encode() + png + b"\r\n")
            parts.append(f"--{bnd}--\r\n".encode())
            st, _, raw, _ = http("https://gen.pollinations.ai/v1/images/edits", b"".join(parts),
                                 {"Authorization": "Bearer " + key, "Content-Type": f"multipart/form-data; boundary={bnd}"}, 120)
            return f"edit {model} {'OK' if st == 200 and b'b64_json' in raw else 'FAIL'} HTTP {st} {short(raw, 80) if st != 200 else ''}"
        jobs.append(edit)
    with ThreadPoolExecutor(12) as ex:
        for f in [ex.submit(j) for j in jobs]:
            try:
                out.append(f.result())
            except Exception as e:  # noqa: BLE001
                out.append(f"{type(e).__name__} {e}")
    emit("R2", out)


if __name__ == "__main__" and "r2" in sys.argv:
    r2()
