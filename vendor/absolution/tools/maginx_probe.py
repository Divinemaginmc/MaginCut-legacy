#!/usr/bin/env python3
"""Health check for the free services MAGIN X plugins depend on. Runs in CI (never fails the build) and prints
one GitHub annotation per service, so a broken provider shows up in the build summary.

Checks: live web search (DuckDuckGo HTML), weather (Open-Meteo), currency (ExchangeRate-API open endpoint),
crypto (CoinGecko), dictionary (Free Dictionary API), anime (Jikan), books (Open Library) and photo edits
(gen.pollinations.ai /v1/images/edits with POLLINATIONS_API_KEY).
Usage: python3 tools/maginx_probe.py
"""
import base64, glob, json, os, re, sys, time, urllib.error, urllib.parse, urllib.request, uuid

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"


def env_key():
    k = os.environ.get("POLLINATIONS_API_KEY", "").strip()
    if k:
        return k
    for name in (".env", ".env.example"):
        p = os.path.join(ROOT, name)
        if os.path.exists(p):
            for line in open(p, encoding="utf-8"):
                if line.startswith("POLLINATIONS_API_KEY="):
                    return line.split("=", 1)[1].strip()
    return ""


def get(url, timeout=15, ua="MAGIN-X-CI/1.2"):
    req = urllib.request.Request(url, headers={"User-Agent": ua, "Accept-Language": "en-US,en;q=0.9"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read().decode("utf-8", "replace")


def note(ok, title, msg):
    level = "notice" if ok else "warning"
    msg = msg.replace("\n", " ")[:300]
    print(f"::{level} title=MAGIN X plugin {title}::{'OK' if ok else 'FAIL'} {msg}")


def check(title, fn):
    t = time.time()
    try:
        ok, msg = fn()
    except Exception as e:  # noqa: BLE001
        ok, msg = False, f"{type(e).__name__}: {e}"
    note(ok, title, f"{msg} ({time.time() - t:.1f}s)")


def ddg():
    html = get("https://html.duckduckgo.com/html/?q=" + urllib.parse.quote("solo leveling season 2") + "&kl=wt-wt", ua=UA)
    n = len(re.findall(r'class="result__a"', html))
    return n > 0, f"{n} results"


def weather():
    g = json.loads(get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=Tokyo"))["results"][0]
    o = json.loads(get(f"https://api.open-meteo.com/v1/forecast?latitude={g['latitude']}&longitude={g['longitude']}&current=temperature_2m,weather_code&timezone=auto"))
    return "current" in o, f"Tokyo {o['current']['temperature_2m']}C"


def currency():
    o = json.loads(get("https://open.er-api.com/v6/latest/USD"))
    return o.get("result") == "success", f"1 USD = {o['rates'].get('JPY')} JPY, {o['rates'].get('KES')} KES"


def crypto():
    o = json.loads(get("https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd"))
    return "bitcoin" in o, f"BTC ${o['bitcoin']['usd']}"


def dictionary():
    o = json.loads(get("https://api.dictionaryapi.dev/api/v2/entries/en/serendipity"))
    return bool(o and o[0].get("meanings")), o[0]["meanings"][0]["definitions"][0]["definition"][:80]


def anime():
    o = json.loads(get("https://api.jikan.moe/v4/anime?limit=1&q=" + urllib.parse.quote("Solo Leveling")))
    a = o["data"][0]
    return True, f"{a['title']} score {a.get('score')}"


def books():
    o = json.loads(get("https://openlibrary.org/search.json?author=" + urllib.parse.quote("Haruki Murakami") + "&limit=2&fields=title"))
    return o.get("numFound", 0) > 0, f"{o.get('numFound')} books"


def photo_edit():
    key = env_key()
    if not key:
        return False, "no POLLINATIONS_API_KEY"
    imgs = sorted(glob.glob(os.path.join(ROOT, "maginx/src/main/assets/tpl/*.jpg")))
    if not imgs:
        return False, "no sample image"
    data = open(imgs[0], "rb").read()
    results = []
    for model in ("microsoft/mai-image-2.7-flash", "microsoft/mai-image-2.6-flash"):
        boundary = uuid.uuid4().hex
        parts = []
        for k, v in (("model", model), ("prompt", "Redraw this picture as a pencil sketch."), ("size", "1024x1024"), ("response_format", "b64_json")):
            parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode())
        parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="image"; filename="in.jpg"\r\nContent-Type: image/jpeg\r\n\r\n'.encode() + data + b"\r\n")
        parts.append(f"--{boundary}--\r\n".encode())
        req = urllib.request.Request(
            "https://gen.pollinations.ai/v1/images/edits", data=b"".join(parts), method="POST",
            headers={"Authorization": "Bearer " + key, "Content-Type": f"multipart/form-data; boundary={boundary}", "User-Agent": "MAGIN-X-CI/1.2"},
        )
        try:
            with urllib.request.urlopen(req, timeout=120) as r:
                o = json.loads(r.read())
            d = (o.get("data") or [{}])[0]
            size = len(base64.b64decode(d["b64_json"])) if d.get("b64_json") else (1 if d.get("url") else 0)
            if size > 0:
                return True, f"{model} returned {size} bytes"
            results.append(f"{model}: empty")
        except urllib.error.HTTPError as e:
            results.append(f"{model}: HTTP {e.code} {e.read()[:160]!r}")
        except Exception as e:  # noqa: BLE001
            results.append(f"{model}: {e}")
    return False, " | ".join(results)


def env_value(name):
    v = os.environ.get(name, "").strip()
    if v:
        return v
    for fn in (".env", ".env.example"):
        p = os.path.join(ROOT, fn)
        if os.path.exists(p):
            for line in open(p, encoding="utf-8"):
                if line.startswith(name + "="):
                    return line.split("=", 1)[1].strip()
    return ""


def post_json(url, body, headers=None, timeout=60):
    h = {"Content-Type": "application/json", "Accept": "application/json", "User-Agent": "MAGIN-X-CI/1.3"}
    h.update(headers or {})
    req = urllib.request.Request(url, data=json.dumps(body).encode(), method="POST", headers=h)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")


def nim_call(model, body, key, budget=110):
    """POST to NVIDIA NIM; follows the 202 + NVCF-REQID polling flow; drops fields NIM calls extra_forbidden."""
    t0, dropped = time.time(), []
    url = f"https://ai.api.nvidia.com/v1/genai/black-forest-labs/{model}"
    h = {"Authorization": "Bearer " + key, "Accept": "application/json", "Content-Type": "application/json", "User-Agent": "MAGIN-X-CI/1.3",
         # Without this NVCF holds the socket open while the job waits in the GPU queue; with it we get 202 fast.
         "NVCF-POLL-SECONDS": "5"}
    for _ in range(4):
        req = urllib.request.Request(url, data=json.dumps(body).encode(), method="POST", headers=h)
        try:
            with urllib.request.urlopen(req, timeout=40) as r:
                code, text, rid = r.status, r.read().decode("utf-8", "replace"), r.headers.get("NVCF-REQID", "")
        except urllib.error.HTTPError as e:
            code, text, rid = e.code, e.read().decode("utf-8", "replace"), ""
        while code == 202 and rid and time.time() - t0 < budget:
            time.sleep(2)
            sreq = urllib.request.Request(f"https://api.nvcf.nvidia.com/v2/nvcf/pexec/status/{rid}", headers=h)
            try:
                with urllib.request.urlopen(sreq, timeout=30) as r:
                    code, text = r.status, r.read().decode("utf-8", "replace")
                    rid = r.headers.get("NVCF-REQID", rid)
            except urllib.error.HTTPError as e:
                code, text = e.code, e.read().decode("utf-8", "replace")
        if code != 422:
            break
        try:
            extra = [str(d["loc"][-1]) for d in json.loads(text).get("detail", []) if d.get("type") == "extra_forbidden"]
        except Exception:  # noqa: BLE001
            extra = []
        extra = [k for k in extra if k in body and k != "prompt"]
        if not extra:
            break
        for k in extra:
            body.pop(k, None)
            dropped.append(k)
    return code, text, (f" (dropped {','.join(dropped)})" if dropped else "")


def flux_hd():
    """FLUX.1 on NVIDIA NIM (the engine behind the maginx-image edge function)."""
    key = env_value("NVIDIA_API_KEY")
    if not key:
        return False, "no NVIDIA_API_KEY"
    out = []
    prompt = "a red fox in a snowy forest, golden hour, detailed"
    for model, body in (("flux.1-schnell", {"prompt": prompt, "width": 1024, "height": 1024, "steps": 4}),
                        ("flux.1-dev", {"prompt": prompt, "width": 1024, "height": 1024, "mode": "base", "cfg_scale": 3.5, "steps": 20})):
        t = time.time()
        try:
            code, text, note = nim_call(model, body, key)
        except Exception as e:  # noqa: BLE001
            out.append(f"{model} {type(e).__name__} after {time.time() - t:.0f}s")
            continue
        if code == 200:
            try:
                o = json.loads(text)
                b = (o.get("artifacts") or [{}])[0].get("base64", "")
                out.append(f"{model} OK {len(base64.b64decode(b))} bytes in {time.time() - t:.1f}s{note}")
            except Exception as e:  # noqa: BLE001
                out.append(f"{model} bad JSON {e}")
            continue
        out.append(f"{model} HTTP {code} {text[:220]}{note}")
    if not any(" OK " in x for x in out):
        # Tell "key/network broken" apart from "FLUX queue stuck": one tiny chat call on the same key.
        t = time.time()
        try:
            req = urllib.request.Request("https://integrate.api.nvidia.com/v1/chat/completions", method="POST",
                                         data=json.dumps({"model": "meta/llama-3.1-8b-instruct", "max_tokens": 2,
                                                          "messages": [{"role": "user", "content": "hi"}]}).encode(),
                                         headers={"Authorization": "Bearer " + key, "Content-Type": "application/json",
                                                  "Accept": "application/json", "User-Agent": "MAGIN-X-CI/1.3"})
            with urllib.request.urlopen(req, timeout=25) as r:
                out.append(f"key check: chat HTTP {r.status} in {time.time() - t:.1f}s")
        except urllib.error.HTTPError as e:
            out.append(f"key check: chat HTTP {e.code} {e.read()[:160].decode(errors='ignore')}")
        except Exception as e:  # noqa: BLE001
            out.append(f"key check: {type(e).__name__} after {time.time() - t:.0f}s")
    return any(" OK " in x for x in out), " | ".join(out)


def cloud():
    """Supabase: account + HD edge functions are deployed and reject unauthenticated calls."""
    url, key = env_value("SUPABASE_URL").rstrip("/"), env_value("SUPABASE_ANON_KEY")
    if not url or not key:
        return False, "no SUPABASE_URL / SUPABASE_ANON_KEY"
    h = {"apikey": key}
    a = post_json(url + "/functions/v1/maginx-auth", {"id_token": ""}, h, timeout=30)
    i = post_json(url + "/functions/v1/maginx-image", {"token": "", "prompt": "test"}, h, timeout=30)
    hb = post_json(url + "/rest/v1/rpc/mx_me", {"p_tok": "mxs_probe"}, h, timeout=30)
    ok = a[0] == 400 and i[0] == 403 and ("Sign in" in i[1] or "install" in i[1].lower()) and hb[0] == 200 and "signed_out" in hb[1]
    return ok, f"auth fn {a[0]} {a[1][:80]} | image fn {i[0]} {i[1][:80]} | rpc {hb[0]} {hb[1][:60]}"


def providers():
    """Free chat/image providers added 4 Dec: Kilo (both doors), Pollinations MAI text-to-image, AI Horde (anonymous)."""
    out, ok_all = [], True
    msg = {"model": "kilo-auto/free", "messages": [{"role": "user", "content": "Reply with the word OK."}], "max_tokens": 16}
    kh = {"HTTP-Referer": "https://kilocode.ai", "X-Title": "Kilo Code"}
    for name, url in (("kilo", "https://api.kilo.ai/api/openrouter/chat/completions"),
                      ("kilo-gateway", "https://api.kilo.ai/api/gateway/chat/completions")):
        try:
            st, body = post_json(url, msg, kh, timeout=45)
            good = st == 200 and "choices" in body
            out.append(f"{name} {st}" + ("" if good else f" {body[:90]}"))
        except Exception as e:  # noqa: BLE001
            good = False
            out.append(f"{name} {type(e).__name__}")
        ok_all &= good
    key = env_key()
    if key:
        try:
            st, body = post_json("https://gen.pollinations.ai/v1/images/generations",
                                 {"model": "microsoft/mai-image-2.7-flash", "prompt": "a red apple on a table", "size": "1024x1024",
                                  "response_format": "b64_json", "n": 1}, {"Authorization": "Bearer " + key}, timeout=120)
            good = st == 200 and "b64_json" in body
            out.append(f"mai t2i {st}" + ("" if good else f" {body[:90]}"))
        except Exception as e:  # noqa: BLE001
            good = False
            out.append(f"mai t2i {type(e).__name__}")
        ok_all &= good
    try:
        h = {"apikey": "0000000000", "Client-Agent": "MAGIN-X:1.2:github.com/Divinemaginmc/Absolution-", "User-Agent": "MAGIN-X-CI/1.3"}
        st, body = post_json("https://aihorde.net/api/v2/generate/async",
                             {"prompt": "a red apple on a table", "params": {"width": 576, "height": 576, "steps": 25, "n": 1},
                              "nsfw": False, "censor_nsfw": True, "r2": True}, h, timeout=30)
        jid = json.loads(body).get("id", "") if st in (200, 202) else ""
        if jid:
            time.sleep(3)
            req = urllib.request.Request(f"https://aihorde.net/api/v2/generate/check/{jid}", headers=h)
            with urllib.request.urlopen(req, timeout=20) as r:
                c = json.loads(r.read())
            urllib.request.urlopen(urllib.request.Request(f"https://aihorde.net/api/v2/generate/status/{jid}", headers=h, method="DELETE"), timeout=20).close()
            good = bool(c.get("is_possible", True)) and not c.get("faulted")
            out.append(f"horde accepted (queue {c.get('queue_position')}, wait {c.get('wait_time')}s)")
        else:
            good = False
            out.append(f"horde {st} {body[:90]}")
    except urllib.error.HTTPError as e:
        good = False
        out.append(f"horde HTTP {e.code} {e.url.rsplit('/', 2)[-2]} {e.read()[:120]!r}")
    except Exception as e:  # noqa: BLE001
        good = False
        out.append(f"horde {type(e).__name__} {e}")
    ok_all &= good
    return ok_all, " | ".join(out)


def keyed():
    """Optional keyed providers: Cloudflare Workers AI (chat + FLUX), Hugging Face router, OpenRouter :free."""
    out, ok_all, ran = [], True, False
    ask = [{"role": "user", "content": "Reply with the word OK."}]

    def chat(name, url, key, models, extra=None):
        nonlocal ok_all
        res = []
        for m in models:
            body = {"model": m, "messages": ask, "max_tokens": 32}
            st, txt = post_json(url, body, {"Authorization": "Bearer " + key, **(extra or {})}, timeout=60)
            good = st == 200 and "choices" in txt
            res.append(f"{m.split('/')[-1]} {st}" + ("" if good else f" {txt[:70]}"))
            if good:
                break
        else:
            ok_all = False
        out.append(f"{name}: " + ", ".join(res))

    cft, cfa = env_value("CLOUDFLARE_API_TOKEN"), env_value("CLOUDFLARE_ACCOUNT_ID")
    if cft and cfa and "DEFAULT_VALUE" not in cft:
        ran = True
        base = f"https://api.cloudflare.com/client/v4/accounts/{cfa}/ai"
        chat("cloudflare", base + "/v1/chat/completions", cft,
             ["@cf/openai/gpt-oss-120b", "@cf/meta/llama-3.3-70b-instruct-fp8-fast"])
        st, txt = post_json(base + "/run/@cf/black-forest-labs/flux-1-schnell", {"prompt": "a red apple", "steps": 4},
                            {"Authorization": "Bearer " + cft}, timeout=90)
        good = st == 200 and '"image"' in txt
        ok_all &= good
        out.append(f"cf flux {st}" + ("" if good else f" {txt[:90]}"))
    hf = env_value("HF_TOKEN")
    if hf and "DEFAULT_VALUE" not in hf:
        ran = True
        chat("huggingface", "https://router.huggingface.co/v1/chat/completions", hf,
             ["openai/gpt-oss-120b", "meta-llama/Llama-3.3-70B-Instruct"])
    ork = env_value("OPENROUTER_API_KEY")
    if ork and "DEFAULT_VALUE" not in ork:
        ran = True
        chat("openrouter", "https://openrouter.ai/api/v1/chat/completions", ork,
             ["google/gemma-4-31b-it:free", "nvidia/nemotron-3-ultra-550b-a55b:free"])
    if not ran:
        return True, "no optional keys set"
    return ok_all, " | ".join(out)


# ---- app plugins (stand-ins for the ChatGPT developer apps) -----------------------------------------------

def reader():
    direct = get("https://en.wikipedia.org/wiki/Psychology", ua=UA)
    jina = ""
    try:
        jina = get("https://r.jina.ai/https://example.com", timeout=25)
    except Exception as e:  # noqa: BLE001
        jina = f"jina {type(e).__name__}"
    return len(direct) > 10000, f"direct {len(direct)//1024} KB, jina {len(jina)} chars"


def github_repo():
    o = json.loads(get("https://api.github.com/repos/facebook/react"))
    t = json.loads(get(f"https://api.github.com/repos/facebook/react/git/trees/{o['default_branch']}?recursive=1"))
    return "stargazers_count" in o, f"react {o['stargazers_count']} stars, {len(t.get('tree', []))} paths"


def pagespeed():
    o = json.loads(get("https://www.googleapis.com/pagespeedonline/v5/runPagespeed?url=" + urllib.parse.quote("https://example.com") +
                       "&strategy=mobile&category=PERFORMANCE&category=SEO", timeout=70))
    c = o["lighthouseResult"]["categories"]
    return True, f"example.com perf {c['performance']['score']} seo {c['seo']['score']}"


def rdap():
    o = json.loads(get("https://rdap.org/domain/vercel.app"))
    try:
        get("https://rdap.org/domain/maginx-surely-free-" + uuid.uuid4().hex[:8] + ".com")
        free = "200?"
    except urllib.error.HTTPError as e:
        free = str(e.code)
    return bool(o.get("events")), f"vercel.app {len(o.get('events', []))} events, random .com -> {free}"


def appstore():
    o = json.loads(get("https://itunes.apple.com/search?entity=software&limit=1&country=us&term=Duolingo"))
    a = o["results"][0]
    return True, f"{a['trackName']} {a.get('averageUserRating', 0):.1f} from {a.get('userRatingCount')}"


def iconify():
    o = json.loads(get("https://api.iconify.design/search?limit=3&prefix=fluent&query=settings"))
    return bool(o.get("icons")), ", ".join(o.get("icons", []))


def isgd():
    o = json.loads(get("https://is.gd/create.php?format=json&url=" + urllib.parse.quote("https://absolution-app.vercel.app/")))
    return bool(o.get("shorturl")), o.get("shorturl") or str(o)


STATUS_PAGES = ["status.openai.com", "status.anthropic.com", "discordstatus.com", "www.githubstatus.com", "www.redditstatus.com",
                "www.cloudflarestatus.com", "www.vercel-status.com", "status.dropbox.com", "www.notion-status.com", "status.zoom.us",
                "status.figma.com", "status.supabase.com", "status.epicgames.com", "status.npmjs.org", "status.digitalocean.com",
                "status.twilio.com", "linearstatus.com"]


def status_pages():
    good, bad = [], []
    for b in STATUS_PAGES:
        try:
            o = json.loads(get(f"https://{b}/api/v2/summary.json", timeout=10))
            good.append(b) if "status" in o else bad.append(b)
        except Exception as e:  # noqa: BLE001
            bad.append(f"{b}({getattr(e, 'code', type(e).__name__)})")
    return not bad, f"{len(good)}/{len(STATUS_PAGES)} ok; failing: {', '.join(bad) or 'none'}"


def mcsrv():
    o = json.loads(get("https://api.mcsrvstat.us/3/mc.hypixel.net"))
    return "online" in o, f"hypixel online={o.get('online')} players={o.get('players', {}).get('online')}"


def sportsdb():
    k = "https://www.thesportsdb.com/api/v1/json/123"
    t = json.loads(get(f"{k}/searchteams.php?t=Arsenal"))["teams"][0]
    last = (json.loads(get(f"{k}/eventslast.php?id={t['idTeam']}")) or {}).get("results") or []
    nxt = (json.loads(get(f"{k}/eventsnext.php?id={t['idTeam']}")) or {}).get("events") or []
    return True, f"{t['strTeam']} last={len(last)} next={len(nxt)}"


def hf_trending():
    o = json.loads(get("https://huggingface.co/api/models?sort=trendingScore&direction=-1&limit=3"))
    return bool(o), ", ".join(m["id"] for m in o)



def app_plugins():
    """All app-plugin sources in ONE annotation (GitHub caps annotations per step)."""
    parts, ok_all = [], True
    for name, fn in (("reader", reader), ("github", github_repo), ("rdap", rdap), ("appstore", appstore), ("iconify", iconify),
                     ("is.gd", isgd), ("status", status_pages), ("minecraft", mcsrv), ("sports", sportsdb),
                     ("hf", hf_trending), ("pagespeed", pagespeed)):
        try:
            ok, msg = fn()
        except Exception as e:  # noqa: BLE001
            ok, msg = False, f"{type(e).__name__}: {e}"
        ok_all = ok_all and ok
        parts.append(f"{name} {'ok' if ok else 'FAIL'}: {msg[:110]}")
    print("::notice title=MAGIN X app plugins detail::" + " || ".join(parts).replace("\n", " ")[:3900])
    return ok_all, "; ".join(p.split(":")[0] for p in parts)


# ---------------------------------------------------------------- wave 2 (MoreTools.kt): same URLs + fields the app reads
def _j(url, **kw):
    return json.loads(get(url, timeout=12, ua="MAGIN-X/1.3 (Android app; free plugins; absolution-app.vercel.app)", **kw))


def _post(url, data, ctype):
    req = urllib.request.Request(url, data=data, headers={"Content-Type": ctype, "User-Agent": "MAGIN-X/1.3 (Android app; free plugins)"})
    with urllib.request.urlopen(req, timeout=12) as r:
        return json.loads(r.read().decode("utf-8", "replace"))


def _head_ok(url):
    req = urllib.request.Request(url, headers={"User-Agent": "MAGIN-X/1.3"})
    with urllib.request.urlopen(req, timeout=12) as r:
        return r.status == 200 and r.headers.get("Content-Type", "").startswith("image"), r.headers.get("Content-Type", "")


MORE = {
    "pokemon": lambda: (lambda o: (o["types"][0]["type"]["name"] != "", o["name"] + " " + o["types"][0]["type"]["name"]))(_j("https://pokeapi.co/api/v2/pokemon/gengar")),
    "trivia": lambda: (lambda o: (len(o["results"]) == 5, f"{len(o['results'])} q"))(_j("https://opentdb.com/api.php?amount=5&type=multiple&encode=url3986&category=31")),
    "jokes": lambda: (lambda o: (not o.get("error") and len(o.get("jokes", [])) > 0, f"{len(o.get('jokes', []))} jokes"))(_j("https://v2.jokeapi.dev/joke/Programming?safe-mode&amount=3")),
    "quotes": lambda: (lambda a: (bool(a and a[0].get("q")) and "Too many" not in a[0]["q"], a[0]["q"][:40]))(_j("https://zenquotes.io/api/today")),
    "giveaways": lambda: (lambda a: (len(a) > 0, a[0]["title"][:40]))(_j("https://www.gamerpower.com/api/giveaways?type=game&sort-by=popularity")),
    "freetogame": lambda: (lambda a: (len(a) > 0, a[0]["title"]))(_j("https://www.freetogame.com/api/games?sort-by=popularity&category=shooter")),
    "cheapshark": lambda: (lambda a: (len(a) > 0, a[0]["external"] + " $" + a[0]["cheapest"]))(_j("https://www.cheapshark.com/api/1.0/games?limit=5&title=Hollow%20Knight")),
    "lichess": lambda: (lambda o: ("puzzle" in o, "daily puzzle " + o["puzzle"]["id"]))(_j("https://lichess.org/api/puzzle/daily")),
    "chess.com": lambda: (lambda o: ("chess_blitz" in o or "chess_rapid" in o, "hikaru stats"))(_j("https://api.chess.com/pub/player/hikaru/stats")),
    "dnd": lambda: (lambda o: (o["count"] > 0, f"{o['count']} spells"))(_j("https://www.dnd5eapi.co/api/2014/spells?name=fireball")),
    "memegen": lambda: (lambda a: (len(a) > 50, f"{len(a)} templates"))(_j("https://api.memegen.link/templates/")),
    "anilist": lambda: (lambda o: (len(o["data"]["Page"]["media"]) > 0, o["data"]["Page"]["media"][0]["title"]["romaji"][:40]))(
        _post("https://graphql.anilist.co", json.dumps({"query": "query{Page(perPage:3){media(type:ANIME,sort:TRENDING_DESC){title{romaji}}}}"}).encode(), "application/json")),
    "tvmaze": lambda: (lambda o: (o["name"] != "", o["name"] + " " + str(o.get("status"))))(_j("https://api.tvmaze.com/singlesearch/shows?q=The%20Boys&embed%5B%5D=nextepisode&embed%5B%5D=previousepisode")),
    "itunes": lambda: (lambda o: (o["resultCount"] > 0, f"{o['resultCount']} albums"))(_j("https://itunes.apple.com/search?media=music&entity=album&limit=25&term=taylor+swift")),
    "noembed": lambda: (lambda o: (bool(o.get("title")), o.get("title", "")[:40]))(_j("https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DdQw4w9WgXcQ")),
    "gutenberg opds": lambda: (lambda t: (t.count("/ebooks/") > 2 and "<entry>" in t, f"{t.count('<entry>')} entries"))(get("https://www.gutenberg.org/ebooks/search.opds/?query=pride+and+prejudice")),
    "arxiv": lambda: (lambda t: ("<entry>" in t, f"{t.count('<entry>')} papers"))(get("https://export.arxiv.org/api/query?max_results=5&sortBy=submittedDate&search_query=all:large+AND+all:language+AND+all:models", timeout=15)),
    "crossref": lambda: (lambda o: (bool(o["message"]["title"]), o["message"]["title"][0][:40]))(_j("https://api.crossref.org/works/10.1038/nature14539")),
    "apod": lambda: _apod(),
    "launches": lambda: (lambda o: (len(o["results"]) > 0, o["results"][0]["name"][:40]))(_j("https://ll.thespacedevs.com/2.2.0/launch/upcoming/?limit=5&mode=list")),
    "mathjs": lambda: (lambda t: (t.strip() != "", t.strip()[:30]))(get("https://api.mathjs.org/v4/?precision=14&expr=" + urllib.parse.quote("2^64 / 7"))),
    "languagetool": lambda: (lambda o: (len(o["matches"]) > 0, f"{len(o['matches'])} issues"))(
        _post("https://api.languagetool.org/v2/check", urllib.parse.urlencode({"text": "me and him goes to the store yesterday", "language": "auto"}).encode(), "application/x-www-form-urlencoded")),
    "mymemory": lambda: (lambda o: (bool(o["responseData"]["translatedText"]), o["responseData"]["translatedText"][:30]))(_j("https://api.mymemory.translated.net/get?q=good%20morning&langpair=en%7Cja")),
    "datamuse": lambda: (lambda a: (len(a) > 5, f"{len(a)} rhymes"))(_j("https://api.datamuse.com/words?rel_rhy=fire&max=60&md=s")),
    "worldbank pop": lambda: (lambda a: (a[1][0]["value"] > 1e8, f"Japan {a[1][0]['value']:,} ({a[1][0]['date']})"))(_j("https://api.worldbank.org/v2/country/JPN/indicator/SP.POP.TOTL?format=json&mrnev=1")),
    "flagcdn": lambda: _head_ok("https://flagcdn.com/w320/jp.png"),
    "apod page": lambda: (lambda t, m: ("Explanation:" in t and m is not None, (m.group(1).strip()[:40] if m else f"{len(t)} chars: " + re.sub(r"\s+", " ", t)[:110])))(
        *(lambda t: (t, re.search(r"<title>\s*APOD:\s*[^<]*?\d\s*[-\u2013\u2014]\s*([^<]+?)\s*</title>", t, re.I) or re.search(r"</center>\s*<center>\s*<b>\s*([^<]{2,200}?)\s*</b>", t, re.I) or re.search(r"<meta[^>]+property=[\"']og:title[\"'][^>]*content=[\"']([^\"']+)", t, re.I)))(get("https://apod.nasa.gov/apod/astropix.html", ua=UA))),
    "geocode+sun": lambda: (lambda g: (lambda o: ("sunrise" in o["daily"], g["name"] + " " + o["daily"]["sunrise"][0]))(
        _j(f"https://api.open-meteo.com/v1/forecast?latitude={g['latitude']}&longitude={g['longitude']}&daily=sunrise,sunset,daylight_duration&timezone=auto&forecast_days=2")))(
        _j("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=Tokyo")["results"][0]),
    "usgs": lambda: (lambda o: (len(o["features"]) > 0, f"{len(o['features'])} quakes"))(_j("https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/4.5_week.geojson")),
    "nominatim": lambda: (lambda a: (len(a) > 0, a[0]["display_name"][:40]))(_j("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=3&q=Eiffel%20Tower")),
    "osrm": lambda: (lambda o: (o["code"] == "Ok", f"{o['routes'][0]['distance'] / 1000:.0f} km"))(_j("https://router.project-osrm.org/route/v1/driving/135.5023,34.6937;139.6917,35.6895?overview=false")),
    "mealdb": lambda: (lambda o: (bool(o.get("meals")), o["meals"][0]["strMeal"] if o.get("meals") else "none"))(_j("https://www.themealdb.com/api/json/v1/1/search.php?s=teriyaki")),
    "cocktaildb": lambda: (lambda o: (bool(o.get("drinks")), o["drinks"][0]["strDrink"] if o.get("drinks") else "none"))(_j("https://www.thecocktaildb.com/api/json/v1/1/search.php?s=mojito")),
    "openfoodfacts": lambda: (lambda o: (len(o.get("hits", [])) > 0, o["hits"][0].get("product_name", "?")[:30] if o.get("hits") else "none"))(
        _j("https://search.openfoodfacts.org/search?q=nutella&page_size=3&fields=product_name,brands,nutriments,nutriscore_grade")),
    "wger": lambda: (lambda o: (len(o["results"]) > 0, f"{len(o['results'])} exercises"))(_j("https://wger.de/api/v2/exerciseinfo/?language=2&limit=60&category=11")),
    "alquran": lambda: (lambda o: (len(o["data"]) == 2, o["data"][0]["surah"]["englishName"]))(_j("https://api.alquran.cloud/v1/ayah/2:255/editions/quran-uthmani,en.sahih")),
    "alquran surah": lambda: (lambda o: (len(o["data"][0]["ayahs"]) == 4, o["data"][0]["englishName"]))(_j("https://api.alquran.cloud/v1/surah/112/editions/quran-uthmani,en.sahih")),
    "bible": lambda: (lambda o: (bool(o.get("text")), o.get("reference", "")))(_j("https://bible-api.com/" + urllib.parse.quote_plus("John 3:16"))),
    "bible psalm": lambda: (lambda o: (len(o.get("verses", [])) > 3, o.get("reference", "")))(_j("https://bible-api.com/" + urllib.parse.quote_plus("Psalm 23"))),
    "aladhan": lambda: (lambda o: (bool(o["data"]["timings"]["Fajr"]), "Fajr " + o["data"]["timings"]["Fajr"]))(
        _j("https://api.aladhan.com/v1/timingsByAddress/" + time.strftime("%d-%m-%Y") + "?address=Istanbul")),
    "cloudflare dns": lambda: (lambda o: (len(o.get("Answer", [])) > 0, f"{len(o.get('Answer', []))} MX"))(
        json.loads(_dns())),
    "geojs": lambda: (lambda o: (bool(o.get("country")), o.get("country", "")))(_j("https://get.geojs.io/v1/ip/geo/8.8.8.8.json")),
    "shodan internetdb": lambda: (lambda o: ("ports" in o, f"ports {o.get('ports')}"))(_j("https://internetdb.shodan.io/8.8.8.8")),
    "mempool": lambda: (lambda o: (o["fastestFee"] > 0, f"{o['fastestFee']} sat/vB"))(_j("https://mempool.space/api/v1/fees/recommended")),
    "qrserver": lambda: _head_ok("https://api.qrserver.com/v1/create-qr-code/?size=480x480&margin=12&data=https%3A%2F%2Fabsolution-app.vercel.app"),
    "quickchart": lambda: _head_ok("https://quickchart.io/chart?w=640&h=400&bkg=white&c=" + urllib.parse.quote("{type:'bar',data:{labels:['Jan','Feb'],datasets:[{label:'Sales',data:[10,14]}]}}")),
    "dicebear": lambda: _head_ok("https://api.dicebear.com/9.x/bottts/png?size=256&seed=Magin"),
    "memegen image": lambda: _head_ok("https://api.memegen.link/images/drake/old_way/new_way.png"),
}


def _apod():
    """Like the app: NASA API with DEMO_KEY first, NASA's own page when the shared key is rate-limited."""
    try:
        o = _j("https://api.nasa.gov/planetary/apod?api_key=DEMO_KEY&thumbs=true")
        return bool(o.get("url")), "api: " + o.get("title", "")[:40]
    except Exception as e:  # noqa: BLE001
        t = get("https://apod.nasa.gov/apod/astropix.html", ua=UA)
        return "Explanation:" in t, f"api {type(e).__name__}, page fallback ok"


def _dns():
    req = urllib.request.Request("https://cloudflare-dns.com/dns-query?name=gmail.com&type=MX", headers={"Accept": "application/dns-json", "User-Agent": "MAGIN-X/1.3"})
    with urllib.request.urlopen(req, timeout=12) as r:
        return r.read().decode()


def more_plugins():
    """Wave-2 plugins in ONE annotation (two if long), checked in parallel."""
    from concurrent.futures import ThreadPoolExecutor

    def one(item):
        name, fn = item
        t = time.time()
        try:
            ok, msg = fn()
        except Exception as e:  # noqa: BLE001
            ok, msg = False, f"{type(e).__name__}: {e}"
        return name, bool(ok), f"{str(msg)[:60]} {time.time() - t:.1f}s"

    with ThreadPoolExecutor(12) as ex:
        res = list(ex.map(one, MORE.items()))
    bad = [r for r in res if not r[1]]
    detail = " || ".join(f"{n} {'ok' if ok else 'FAIL'}: {m}" for n, ok, m in res).replace("\n", " ")
    print("::notice title=MAGIN X more plugins detail::" + detail[:3900])
    if len(detail) > 3900:
        print("::notice title=MAGIN X more plugins detail 2::" + detail[3900:7800])
    return not bad, f"{len(res) - len(bad)}/{len(res)} live" + (f"; FAIL: {' | '.join(n + ' ' + m[:70] for n, _, m in bad)}" if bad else "")


def _is_image(b):
    return len(b) > 2000 and (b[:3] == b"\xff\xd8\xff" or b[:8] == b"\x89PNG\r\n\x1a\n" or b[:4] == b"RIFF")


def images():
    """Every text-to-image engine the app races (ImageGen.generate), called the way the app calls it."""
    prompt = "a red fox sitting in fresh snow at golden hour, detailed illustration"
    out = []

    def aicreate():
        h = {"Content-Type": "application/json", "Accept": "application/json, text/event-stream", "User-Agent": "MAGIN-X-CI/1.4"}

        def rpc(body, sid=None):
            hh = dict(h)
            if sid:
                hh["Mcp-Session-Id"] = sid
            req = urllib.request.Request("https://aicreate.com/api/mcp", data=json.dumps(body).encode(), method="POST", headers=hh)
            with urllib.request.urlopen(req, timeout=90) as r:
                raw = r.read().decode("utf-8", "replace")
                sid2 = r.headers.get("Mcp-Session-Id") or sid
            if raw.lstrip().startswith("{"):
                return json.loads(raw), sid2
            for line in raw.splitlines():
                if line.startswith("data:") and line[5:].strip().startswith("{"):
                    o = json.loads(line[5:].strip())
                    if "result" in o or "error" in o:
                        return o, sid2
            return {}, sid2

        _, sid = rpc({"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2025-03-26", "capabilities": {}, "clientInfo": {"name": "maginx-ci", "version": "1"}}})
        try:
            rpc({"jsonrpc": "2.0", "method": "notifications/initialized"}, sid)
        except Exception:  # noqa: BLE001
            pass
        o, _ = rpc({"jsonrpc": "2.0", "id": 2, "method": "tools/call", "params": {"name": "generate_image", "arguments": {"prompt": prompt, "width": 1024, "height": 1024}}}, sid)
        for c in (o.get("result") or {}).get("content") or []:
            if c.get("type") == "image" and c.get("data"):
                return len(base64.b64decode(c["data"]))
        raise RuntimeError(str(o)[:120])

    def gen(model):
        key = env_key()
        if not key:
            raise RuntimeError("no key")
        code, text = post_json("https://gen.pollinations.ai/v1/images/generations",
                               {"model": model, "prompt": prompt, "size": "1024x1024", "response_format": "b64_json", "n": 1},
                               {"Authorization": "Bearer " + key}, timeout=95)
        if code != 200:
            raise RuntimeError(f"HTTP {code} {text[:90]}")
        d = (json.loads(text).get("data") or [{}])[0]
        if d.get("b64_json"):
            return len(base64.b64decode(d["b64_json"]))
        raise RuntimeError("no image")

    def hf():
        base = "https://black-forest-labs-flux-1-schnell.hf.space"
        code, text = post_json(base + "/gradio_api/call/infer", {"data": [prompt, 0, True, 1024, 1024, 4]}, timeout=60)
        if code != 200:
            raise RuntimeError(f"HTTP {code} {text[:80]}")
        eid = json.loads(text).get("event_id")
        ev = get(f"{base}/gradio_api/call/infer/{eid}", timeout=95)
        done = ev.rsplit("event: complete", 1)
        if len(done) < 2:
            raise RuntimeError(ev[-100:])
        url = json.loads(done[1].split("data:", 1)[1].split("\n", 1)[0].strip())[0]["url"]
        with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "MAGIN-X-CI/1.4"}), timeout=60) as r:
            return len(r.read())

    def public():
        url = "https://image.pollinations.ai/prompt/" + urllib.parse.quote(prompt) + "?model=flux&width=1024&height=1024&seed=7&nologo=true"
        with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "MAGIN-X/1.1 (Android)"}), timeout=95) as r:
            b = r.read()
        if not _is_image(b):
            raise RuntimeError(f"not an image ({len(b)} bytes)")
        return len(b)

    from concurrent.futures import ThreadPoolExecutor
    tests = [("aicreate", aicreate), ("flux.2-klein", lambda: gen("black-forest-labs/flux.2-klein-4b")),
             ("z-image", lambda: gen("tongyi-mai/z-image-turbo")), ("mai-flash", lambda: gen("microsoft/mai-image-2.7-flash")),
             ("hf-space", hf), ("pollinations", public)]

    def one(t):
        name, fn = t
        start = time.time()
        try:
            n = fn()
            return name, True, f"{n // 1024} KB {time.time() - start:.1f}s"
        except urllib.error.HTTPError as e:
            return name, False, f"HTTP {e.code} {time.time() - start:.0f}s"
        except Exception as e:  # noqa: BLE001
            return name, False, f"{type(e).__name__}: {str(e)[:80]} {time.time() - start:.0f}s"

    with ThreadPoolExecutor(6) as ex:
        res = list(ex.map(one, tests))
    res.sort(key=lambda r: not r[1])
    out = [f"{n} {'ok' if ok else 'FAIL'} {m}" for n, ok, m in res]
    good = sum(1 for _, ok, _ in res if ok)
    return good > 0, f"{good}/{len(res)} engines drew: " + " | ".join(out)


def web_photos():
    """The keyless photo engines behind [[web: …]] codes (ai/WebImages.kt), called the way the app calls them."""
    q = "eiffel tower at night"
    browser = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"

    def fetch_img(url):
        req = urllib.request.Request(url, headers={"User-Agent": browser, "Accept": "image/*"})
        with urllib.request.urlopen(req, timeout=12) as r:
            b = r.read(8_000_000)
        if not _is_image(b):
            raise RuntimeError(f"not an image ({len(b)} bytes)")
        return len(b)

    def ddg_img():
        html = get("https://duckduckgo.com/?q=" + urllib.parse.quote(q) + "&iax=images&ia=images", ua=browser)
        m = re.search(r"vqd=[\"']?([0-9]+-[0-9A-Za-z_-]+)", html)
        if not m:
            raise RuntimeError("no vqd token")
        req = urllib.request.Request("https://duckduckgo.com/i.js?l=wt-wt&o=json&q=" + urllib.parse.quote(q) + "&vqd=" + urllib.parse.quote(m.group(1)) + "&f=,,,,,&p=1",
                                     headers={"User-Agent": browser, "Referer": "https://duckduckgo.com/", "Accept": "application/json"})
        with urllib.request.urlopen(req, timeout=12) as r:
            res = json.loads(r.read().decode()).get("results") or []
        for o in res[:5]:
            for u in (o.get("image"), o.get("thumbnail")):
                try:
                    return fetch_img(u.replace("http://", "https://"))
                except Exception:  # noqa: BLE001
                    continue
        raise RuntimeError(f"{len(res)} results, none loaded")

    def openverse():
        res = json.loads(get("https://api.openverse.org/v1/images/?q=" + urllib.parse.quote(q) + "&page_size=6&mature=false")).get("results") or []
        for o in res[:4]:
            for u in (o.get("url"), o.get("thumbnail")):
                try:
                    return fetch_img(u)
                except Exception:  # noqa: BLE001
                    continue
        raise RuntimeError(f"{len(res)} results, none loaded")

    def commons():
        url = ("https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=6&gsrsearch="
               + urllib.parse.quote(q + " filetype:bitmap") + "&prop=imageinfo&iiprop=url&iiurlwidth=1024")
        pages = (json.loads(get(url, ua="MAGIN-X/1.5 (Android; https://absolution-app.vercel.app)")).get("query") or {}).get("pages") or {}
        for p in pages.values():
            info = (p.get("imageinfo") or [{}])[0]
            try:
                return fetch_img(info.get("thumburl") or info.get("url"))
            except Exception:  # noqa: BLE001
                continue
        raise RuntimeError(f"{len(pages)} results, none loaded")

    res = []
    for name, fn in (("duckduckgo", ddg_img), ("openverse", openverse), ("commons", commons)):
        t = time.time()
        try:
            res.append((name, True, f"{fn() // 1024} KB {time.time() - t:.1f}s"))
        except urllib.error.HTTPError as e:
            res.append((name, False, f"HTTP {e.code}"))
        except Exception as e:  # noqa: BLE001
            res.append((name, False, f"{type(e).__name__}: {str(e)[:60]}"))
    good = sum(1 for _, ok, _ in res if ok)
    res.sort(key=lambda r: not r[1])
    return good > 0, f"{good}/3 photo engines: " + " | ".join(f"{n} {'ok' if ok else 'FAIL'} {m}" for n, ok, m in res)


if __name__ == "__main__":
    only = set(sys.argv[1:])  # e.g. "FLUX HD" to run one probe
    # Wave-2 and app plugins first: GitHub keeps only the first ~10 annotations of a step.
    for title, fn in (("images", images), ("web photos", web_photos), ("more plugins", more_plugins), ("app plugins", app_plugins), ("web search", ddg), ("weather", weather), ("currency", currency), ("crypto", crypto),
                      ("dictionary", dictionary), ("anime", anime), ("books", books), ("photo edit", photo_edit), ("FLUX HD", flux_hd),
                      ("cloud", cloud), ("providers", providers), ("keyed", keyed),
                      ):
        if not only or title in only:
            check(title, fn)
