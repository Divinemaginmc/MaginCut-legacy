"""Image-engine comparison (CI only). Same prompt through every engine MAGIN X can use, results stored as git
blobs (no branch changes) so they can be fetched with `gh api repos/OWNER/REPO/git/blobs/SHA`."""
import base64, json, os, sys, time, urllib.parse, urllib.request

RAW = "goku punching saitama the best"
RICH = ("Epic anime fight scene: Son Goku from Dragon Ball (spiky black hair, orange gi with dark blue undershirt, "
        "blue wristbands and belt, Kamehameha energy glowing around his fist) lands a massive punch on Saitama from "
        "One Punch Man (completely bald shiny head, no hair at all, simple round face with a shocked expression, "
        "yellow jumpsuit, white cape, red gloves and red boots). Explosive impact shockwave at the fist, flying rocks "
        "and debris, crackling blue energy aura, ruined rocky canyon battlefield, dramatic low camera angle, speed "
        "lines, cinematic lighting, highly detailed official anime key visual, vibrant colors, sharp clean lineart")
KEY = os.environ.get("POLLINATIONS_API_KEY", "")
REPO = os.environ["GITHUB_REPOSITORY"]
TOK = os.environ["GH_TOKEN"]
UA = {"User-Agent": "MAGIN-X/1.5 (compare)"}
out = []


def http(url, data=None, headers=None, timeout=150):
    h = dict(UA); h.update(headers or {})
    req = urllib.request.Request(url, data=data, headers=h, method="POST" if data is not None else "GET")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, r.headers, r.read()
    except urllib.error.HTTPError as e:
        return e.code, e.headers, e.read()


def blob(name, data, note):
    st, _, b = http(f"https://api.github.com/repos/{REPO}/git/blobs",
                    json.dumps({"content": base64.b64encode(data).decode(), "encoding": "base64"}).encode(),
                    {"Authorization": f"Bearer {TOK}", "Accept": "application/vnd.github+json", "Content-Type": "application/json"})
    sha = json.loads(b).get("sha") if st == 201 else f"upload-failed-{st}"
    print(f"::notice title={name}::{sha} {len(data)}B {note}")
    out.append((name, sha, note))


def fail(name, why):
    print(f"::warning title={name}::{str(why)[:300]}")


def poll(name, prompt, w, h, model="flux", key=""):
    url = (f"https://gen.pollinations.ai/image/{urllib.parse.quote(prompt)}" if key else
           f"https://image.pollinations.ai/prompt/{urllib.parse.quote(prompt)}") + \
          f"?model={model}&width={w}&height={h}&seed=42&nologo=true&enhance=false"
    t = time.time()
    st, hd, b = http(url, headers={"Authorization": f"Bearer {key}"} if key else None)
    if st == 200 and (hd.get("Content-Type") or "").startswith("image"):
        blob(name, b, f"{time.time()-t:.1f}s {w}x{h}")
    else:
        fail(name, f"{st} {b[:200]!r}")


def mai(name, model, prompt, size):
    t = time.time()
    st, _, b = http("https://gen.pollinations.ai/v1/images/generations",
                    json.dumps({"model": model, "prompt": prompt, "size": size, "response_format": "b64_json", "n": 1}).encode(),
                    {"Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}, 180)
    try:
        d = json.loads(b)["data"][0]
        img = base64.b64decode(d["b64_json"]) if d.get("b64_json") else http(d["url"])[2]
        blob(name, img, f"{time.time()-t:.1f}s {size}")
    except Exception as e:
        fail(name, f"{st} {e} {b[:200]!r}")


class Mcp:
    def __init__(self, url):
        self.url, self.sid, self.id = url, None, 0

    def rpc(self, method, params=None, notify=False):
        h = {"Content-Type": "application/json", "Accept": "application/json, text/event-stream", "MCP-Protocol-Version": "2025-06-18"}
        if self.sid: h["Mcp-Session-Id"] = self.sid
        msg = {"jsonrpc": "2.0", "method": method}
        if params is not None: msg["params"] = params
        if not notify:
            self.id += 1; msg["id"] = self.id
        st, hd, b = http(self.url, json.dumps(msg).encode(), h, 180)
        self.sid = hd.get("Mcp-Session-Id") or self.sid
        if notify: return None
        txt = b.decode("utf-8", "replace")
        if "event-stream" in (hd.get("Content-Type") or ""):
            for line in txt.split("\n"):
                if line.startswith("data:"):
                    j = json.loads(line[5:])
                    if j.get("id") == self.id: return j
        return json.loads(txt)


def aicreate(tool, args, name):
    try:
        m = Mcp("https://aicreate.com/api/mcp")
        m.rpc("initialize", {"protocolVersion": "2025-06-18", "capabilities": {}, "clientInfo": {"name": "MAGIN X", "version": "1.5"}})
        m.rpc("notifications/initialized", notify=True)
        tools = m.rpc("tools/list", {})["result"]["tools"]
        for t in tools:
            if t["name"] in ("generate_image", "create_sticker", "edit_photo"):
                print(f"::notice title=schema {t['name']}::" + json.dumps({"d": t.get("description", "")[:600], "s": t.get("inputSchema")})[:3000])
        t0 = time.time()
        r = m.rpc("tools/call", {"name": tool, "arguments": args})
        res = r.get("result", {})
        imgs = [c for c in res.get("content", []) if c.get("type") == "image"]
        txt = " ".join(c.get("text", "") for c in res.get("content", []) if c.get("type") == "text")
        if imgs:
            blob(name, base64.b64decode(imgs[0]["data"]), f"{time.time()-t0:.1f}s {txt[:160]}")
        else:
            fail(name, json.dumps(r)[:400])
    except Exception as e:
        fail(name, e)


NOTICES = []


def blob(name, data, note):  # noqa: F811  (one summary notice at the end: GitHub keeps only 10 per step)
    st, _, b = http(f"https://api.github.com/repos/{REPO}/git/blobs",
                    json.dumps({"content": base64.b64encode(data).decode(), "encoding": "base64"}).encode(),
                    {"Authorization": f"Bearer {TOK}", "Accept": "application/vnd.github+json", "Content-Type": "application/json"})
    sha = json.loads(b).get("sha") if st == 201 else f"upload-failed-{st}"
    NOTICES.append(f"{name}={sha} ({len(data)}B {note[:40]})")


def fail(name, why):  # noqa: F811
    NOTICES.append(f"{name}=FAIL {str(why)[:150]}")


for path in ("/account/balance", "/account/profile"):
    st, _, b = http("https://gen.pollinations.ai" + path, headers={"Authorization": f"Bearer {KEY}"})
    NOTICES.append(f"{path} {st} {b[:160]!r}")
if KEY:
    for m in ("tongyi-mai/z-image-turbo", "black-forest-labs/flux.2-klein-4b", "black-forest-labs/flux.1-schnell",
              "microsoft/mai-image-2.7-flash", "microsoft/mai-image-2.7", "microsoft/mai-image-2.6-flash", "black-forest-labs/flux.1.1-pro"):
        mai(m.split("/")[-1], m, RICH, "1344x768")
poll("pollinations-free-rich", RICH, 1344, 768)
for k in range(0, len(NOTICES), 3):
    print("::notice title=results " + str(k) + "::" + " || ".join(NOTICES[k:k + 3]))
