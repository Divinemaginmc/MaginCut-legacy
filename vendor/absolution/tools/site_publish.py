#!/usr/bin/env python3
"""Publish the latest APKs, the trailer and the site art to the Absolution website.

Runs at the end of build-apk.yml. Auth = the job's GitHub OIDC token (needs `id-token: write`),
verified by the `site-publish` edge function, which hands out signed upload URLs for the public
`absolution-media` bucket and writes the public catalog the website reads (site_catalog()).

Files over 45 MB (the free plan caps one file at 50 MB) are stored as 40 MB parts; the website joins
them in the browser. Never fails the build: every problem becomes a ::warning:: annotation.
"""
import glob
import hashlib
import json
import os
import re
import subprocess
import sys
import time
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RUN = os.environ.get("RUN_NUMBER", "0")
PART = 40_000_000
TRAILER_V = "1"
APK_MIME = "application/vnd.android.package-archive"


def note(level, title, msg):
    print(f"::{level} title={title}::{msg}", flush=True)


def env_value(key):
    for name in (".env", ".env.example"):
        p = os.path.join(ROOT, name)
        if os.path.exists(p):
            for line in open(p, encoding="utf-8", errors="ignore"):
                if line.startswith(key + "="):
                    v = line.split("=", 1)[1].strip()
                    if v:
                        return v
    return ""


SUPABASE_URL = env_value("SUPABASE_URL").rstrip("/")
ANON = env_value("SUPABASE_ANON_KEY")
FN = f"{SUPABASE_URL}/functions/v1/site-publish"


def oidc():
    u, t = os.environ.get("ACTIONS_ID_TOKEN_REQUEST_URL"), os.environ.get("ACTIONS_ID_TOKEN_REQUEST_TOKEN")
    if not u or not t:
        return ""
    req = urllib.request.Request(u + "&audience=absolution-site", headers={"Authorization": "bearer " + t})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.loads(r.read())["value"]


TOKEN = ""
TOKEN_AT = 0.0


def fresh_token():
    """GitHub OIDC tokens live ~5 minutes and the trailer encode takes longer: re-mint before each call."""
    global TOKEN, TOKEN_AT
    if TOKEN and time.time() - TOKEN_AT > 120:
        try:
            TOKEN, TOKEN_AT = oidc() or TOKEN, time.time()
        except Exception:  # noqa: BLE001
            pass
    return TOKEN


def call(body):
    fresh_token()
    req = urllib.request.Request(FN, data=json.dumps(body).encode(), method="POST",
                                 headers={"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.loads(r.read())
    except urllib.error.HTTPError as e:
        return {"ok": False, "error": f"HTTP {e.code} {e.read()[:300].decode(errors='ignore')}"}


def upload_bytes(path, data, mime):
    s = call({"action": "sign", "path": path})
    if not s.get("ok"):
        raise RuntimeError(f"sign {path}: {s}")
    for attempt in range(3):
        req = urllib.request.Request(s["url"], data=data, method="PUT",
                                     headers={"Content-Type": mime, "x-upsert": "true", "cache-control": "max-age=31536000"})
        try:
            with urllib.request.urlopen(req, timeout=600) as r:
                r.read()
            return s["public"]
        except Exception as e:  # noqa: BLE001
            if attempt == 2:
                raise RuntimeError(f"upload {path}: {e}")
            time.sleep(5)


def upload_file(prefix, file_path, mime, nice_name):
    """Returns (parts list, sha256, size). One part when it fits in 45 MB."""
    size = os.path.getsize(file_path)
    sha = hashlib.sha256()
    parts = []
    with open(file_path, "rb") as f:
        if size <= 45_000_000:
            data = f.read()
            sha.update(data)
            url = upload_bytes(f"{prefix}/{nice_name}", data, mime)
            parts.append({"url": url, "size": size})
        else:
            i = 0
            while True:
                data = f.read(PART)
                if not data:
                    break
                sha.update(data)
                url = upload_bytes(f"{prefix}/{nice_name}.part{i}", data, "application/octet-stream")
                parts.append({"url": url, "size": len(data)})
                i += 1
    return parts, sha.hexdigest(), size


def catalog():
    try:
        req = urllib.request.Request(f"{SUPABASE_URL}/rest/v1/rpc/site_catalog", data=b"{}", method="POST",
                                     headers={"apikey": ANON, "Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=30) as r:
            return {i["slug"]: i for i in json.loads(r.read()).get("items", [])}
    except Exception as e:  # noqa: BLE001
        note("warning", "Website", f"catalog read failed: {e}")
        return {}


def gradle_label():
    s = open(os.path.join(ROOT, "maginx", "build.gradle.kts"), encoding="utf-8").read()
    m = re.search(r'MX_LABEL",\s*"\\"([^"\\]+)\\""', s)
    v = re.search(r'versionName\s*=\s*"([^"]+)"', s)
    return (m.group(1) if m else "MAGIN X"), (v.group(1) if v else "")


def publish_apps():
    date = time.strftime("%Y-%m-%d", time.gmtime())
    apps = []
    abs_apk = os.path.join(ROOT, f"Absolution-build-{RUN}.apk")
    if os.path.exists(abs_apk):
        major, minor = os.environ.get("ABS_MAJOR", "2"), os.environ.get("ABS_MINOR", "0")
        apps.append(("absolution", 10, abs_apk, f"Absolution-v{major}.{minor}.apk",
                     {"name": "Absolution", "version": f"v-{major}:{minor}", "min_android": "7.0"}))
    mx_apk = os.path.join(ROOT, f"MAGINX-build-{RUN}.apk")
    if os.path.exists(mx_apk):
        label, ver = gradle_label()
        apps.append(("maginx", 20, mx_apk, f"MAGIN-X-v{ver or RUN}.apk",
                     {"name": "MAGIN X", "version": label.replace("MAGIN X ", ""), "min_android": "7.0"}))
    for slug, sort, path, nice, meta in apps:
        try:
            parts, sha, size = upload_file(f"apk/{slug}/{RUN}", path, APK_MIME, nice)
            data = dict(meta, build=int(RUN), size=size, sha256=sha, date=date, file_name=nice, parts=parts)
            r = call({"action": "item", "slug": slug, "kind": "app", "sort": sort, "data": data})
            if not r.get("ok"):
                raise RuntimeError(r)
            note("notice", "Website", f"{meta['name']} {meta['version']} (build {RUN}, {size // 1_000_000} MB, {len(parts)} part(s)) is live on the site")
        except Exception as e:  # noqa: BLE001
            note("warning", "Website", f"{slug}: {e}")


def publish_art(cat):
    files = sorted(glob.glob(os.path.join(ROOT, "site", "media", "*")))
    if not files:
        return
    out, sig = {}, hashlib.sha256()
    for f in files:
        sig.update(open(f, "rb").read())
    sig = sig.hexdigest()[:12]
    if cat.get("art", {}).get("data", {}).get("sig") == sig:
        return
    try:
        for f in files:
            name = os.path.basename(f)
            mime = "image/png" if name.endswith(".png") else "image/webp" if name.endswith(".webp") else "image/jpeg"
            out[name] = upload_bytes(f"site/art/{sig}/{name}", open(f, "rb").read(), mime)
        r = call({"action": "item", "slug": "art", "kind": "media", "sort": 900, "data": {"sig": sig, "files": out}})
        if not r.get("ok"):
            raise RuntimeError(r)
        note("notice", "Website", f"{len(out)} art files published")
    except Exception as e:  # noqa: BLE001
        note("warning", "Website", f"art: {e}")


def ffmpeg_exe():
    import shutil
    if shutil.which("ffmpeg"):
        return shutil.which("ffmpeg")
    try:
        import imageio_ffmpeg  # type: ignore
    except ImportError:
        import importlib
        import site
        subprocess.run([sys.executable, "-m", "pip", "install", "-q", "--user", "--break-system-packages", "imageio-ffmpeg"], check=False)
        site.addsitedir(site.getusersitepackages())
        importlib.invalidate_caches()
        import imageio_ffmpeg  # type: ignore
    return imageio_ffmpeg.get_ffmpeg_exe()


def publish_trailer(cat):
    if cat.get("trailer", {}).get("data", {}).get("v") == TRAILER_V:
        return
    work = "/tmp/site-trailer"
    os.makedirs(work, exist_ok=True)
    film = os.path.join(work, "film.mp4")
    try:
        subprocess.run(["gh", "release", "download", "absolution-film-v2", "--pattern", "absolution_film_916.mp4",
                        "--output", film, "--clobber"], check=True, cwd=ROOT)
        ff = ffmpeg_exe()
        info = subprocess.run([ff, "-hide_banner", "-i", film], capture_output=True, text=True).stderr
        m = re.search(r"Duration: (\d+):(\d+):([\d.]+)", info)
        dur = int(m.group(1)) * 3600 + int(m.group(2)) * 60 + float(m.group(3)) if m else 120.0
        wh = re.search(r"Video:.*?(\d{3,5})x(\d{3,5})", info)
        sw, sh = (int(wh.group(1)), int(wh.group(2))) if wh else (1080, 1920)
        portrait = sh >= sw
        scale = "scale=720:-2" if portrait else "scale=1280:-2"

        # Poster + loop start: the most detailed frame (biggest JPEG) among 12 samples.
        best, best_t = 0, dur * 0.3
        for i in range(12):
            t = dur * (0.08 + 0.07 * i)
            p = os.path.join(work, f"s{i}.jpg")
            subprocess.run([ff, "-y", "-loglevel", "error", "-ss", f"{t:.2f}", "-i", film, "-frames:v", "1",
                            "-vf", scale, "-q:v", "3", p], check=False)
            if os.path.exists(p) and os.path.getsize(p) > best:
                best, best_t = os.path.getsize(p), t
        poster = os.path.join(work, "poster.jpg")
        subprocess.run([ff, "-y", "-loglevel", "error", "-ss", f"{best_t:.2f}", "-i", film, "-frames:v", "1",
                        "-vf", scale, "-q:v", "2", poster], check=True)

        loop = os.path.join(work, "loop.mp4")
        subprocess.run([ff, "-y", "-loglevel", "error", "-ss", f"{max(0, best_t - 3):.2f}", "-t", "7", "-i", film, "-an",
                        "-vf", "scale=480:-2" if portrait else "scale=854:-2", "-c:v", "libx264", "-preset", "slow",
                        "-crf", "30", "-pix_fmt", "yuv420p", "-movflags", "+faststart", loop], check=True)

        out = os.path.join(work, "trailer.mp4")
        budget = 44_000_000
        kbps = int(min(4500, max(500, budget * 8 / dur / 1000 - 140)))
        for _ in range(3):
            subprocess.run([ff, "-y", "-loglevel", "error", "-i", film, "-vf", scale, "-c:v", "libx264", "-preset", "slow",
                            "-crf", "22", "-maxrate", f"{kbps}k", "-bufsize", f"{kbps * 2}k", "-pix_fmt", "yuv420p",
                            "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart", out], check=True)
            if os.path.getsize(out) <= 48_000_000:
                break
            kbps = int(kbps * 0.75)

        prefix = f"site/trailer/v{TRAILER_V}"
        t_url = upload_bytes(f"{prefix}/absolution-trailer.mp4", open(out, "rb").read(), "video/mp4")
        p_url = upload_bytes(f"{prefix}/poster.jpg", open(poster, "rb").read(), "image/jpeg")
        l_url = upload_bytes(f"{prefix}/loop.mp4", open(loop, "rb").read(), "video/mp4")
        data = {"v": TRAILER_V, "title": "ABSOLUTION", "url": t_url, "poster": p_url, "loop": l_url,
                "duration": round(dur, 1), "size": os.path.getsize(out), "portrait": portrait}
        r = call({"action": "item", "slug": "trailer", "kind": "media", "sort": 1, "data": data})
        if not r.get("ok"):
            raise RuntimeError(r)
        note("notice", "Website", f"Trailer published ({dur:.0f}s, {os.path.getsize(out) // 1_000_000} MB, {kbps} kbps)")
    except Exception as e:  # noqa: BLE001
        note("warning", "Website", f"trailer: {e}")


def sync_image_keys():
    def real(k):
        v = env_value(k)
        return "" if not v or v.endswith("_DEFAULT_VALUE") else v
    cf_acc = real("CLOUDFLARE_ACCOUNT_ID")
    cf_tok = real("CLOUDFLARE_API_TOKEN")
    nv_key = real("NVIDIA_API_KEY")
    if not (cf_tok or nv_key):
        return
    r = call({"action": "image_keys", "cf_account": cf_acc, "cf_token": cf_tok, "nv_key": nv_key})
    if r.get("ok"):
        synced = [name for name, val in (("Cloudflare", cf_tok), ("NVIDIA", nv_key)) if val]
        note("notice", "MAGIN X image proxy", "Synced server-side keys: " + ", ".join(synced))
    else:
        note("warning", "MAGIN X image proxy", f"key sync skipped: {r}")


def main():
    global TOKEN, TOKEN_AT
    if not SUPABASE_URL or not ANON:
        note("warning", "Website", "no Supabase URL/key in .env - skipped")
        return
    try:
        TOKEN = oidc()
        TOKEN_AT = time.time()
    except Exception as e:  # noqa: BLE001
        TOKEN = ""
        note("warning", "Website", f"OIDC token failed: {e}")
    if not TOKEN:
        note("warning", "Website", "no GitHub OIDC token (needs permissions: id-token: write) - skipped")
        return
    sync_image_keys()
    if "--keys-only" in sys.argv:
        return
    cat = catalog()
    if "--trailer" in sys.argv:  # site-media.yml: only (re)build the trailer
        if "--force" in sys.argv:
            cat.pop("trailer", None)
        publish_trailer(cat)
        return
    publish_art(cat)
    publish_trailer(cat)
    publish_apps()


if __name__ == "__main__":
    main()
