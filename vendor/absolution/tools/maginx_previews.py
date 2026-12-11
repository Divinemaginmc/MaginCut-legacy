#!/usr/bin/env python3
"""Pre-renders MAGIN X image-template previews into maginx/src/main/assets/tpl/<id>.jpg.

Reads the templates from maginx/.../ai/Templates.kt (one T(...) call per line),
renders only the missing ones, one at a time (the free endpoint allows ~1 request at a time), and stops at a time
budget so CI never hangs. Free public endpoint first; POLLINATIONS_API_KEY only as a fallback.
Usage: python3 tools/maginx_previews.py [--budget SECONDS]
"""
import os, re, sys, time, urllib.parse, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
KT = os.path.join(ROOT, "maginx/src/main/java/com/absolute/maginx/ai/Templates.kt")
OUT = os.path.join(ROOT, "maginx/src/main/assets/tpl")
RX = re.compile(r'T\("([a-z0-9_]+)", "([^"]+)", "[^"]*", Cat\.\w+, "([^"]+)"\)')
# Photo templates: P("id", "name", "emoji", "edit instruction", "preview prompt") -> preview from the last value.
RXP = re.compile(r'P\("([a-z0-9_]+)", "([^"]+)", "[^"]*", "([^"]+)", "([^"]+)"\)')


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


def fetch(url, key, timeout=75):
    req = urllib.request.Request(url, headers={"User-Agent": "MAGIN-X-CI/1.1"})
    if key:
        req.add_header("Authorization", "Bearer " + key)
    with urllib.request.urlopen(req, timeout=timeout) as r:
        if not r.headers.get("Content-Type", "").startswith("image"):
            return None
        data = r.read()
        return data if len(data) > 2000 else None


def main():
    budget = 900
    if "--budget" in sys.argv:
        budget = int(sys.argv[sys.argv.index("--budget") + 1])
    os.makedirs(OUT, exist_ok=True)
    src = open(KT, encoding="utf-8").read()
    templates = RX.findall(src) + [(i, n, prev) for (i, n, _edit, prev) in RXP.findall(src)]
    key = env_key()
    todo = [t for t in templates if not os.path.exists(os.path.join(OUT, t[0] + ".jpg"))]
    print(f"{len(templates)} templates, {len(todo)} previews missing")
    start, made, anon_fail = time.time(), 0, 0
    for i, (tid, name, prompt) in enumerate(todo):
        if time.time() - start > budget:
            print("time budget reached, the rest will be rendered next build")
            break
        q = urllib.parse.quote(prompt)
        params = f"model=flux&width=384&height=480&seed={100 + i}&nologo=true"
        sources = []
        if anon_fail < 3:
            sources.append((f"https://image.pollinations.ai/prompt/{q}?{params}", ""))
        if key:
            sources.append((f"https://gen.pollinations.ai/image/{q}?{params}", key))
        data = None
        for url, k in sources:
            try:
                data = fetch(url, k)
            except Exception as e:  # noqa: BLE001
                print(f"  {tid}: {'key' if k else 'free'} failed: {e}")
                data = None
            if data:
                break
            if not k:
                anon_fail += 1
        if data:
            anon_fail = 0 if anon_fail < 3 else anon_fail
            with open(os.path.join(OUT, tid + ".jpg"), "wb") as f:
                f.write(data)
            made += 1
            print(f"  ok {tid} ({len(data) // 1024} KB)")
    print(f"rendered {made} previews")


if __name__ == "__main__":
    main()
