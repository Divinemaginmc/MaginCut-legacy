#!/usr/bin/env python3
"""ABSOLUTION film → 9:16 / 60 fps mobile cut for the in-app player.

Inputs (all in WORK, default /home/user/work):
  fixed24.mkv      1280x582 active picture (letterbox removed), 24 fps, glitch shot already
                   replaced (143–150 s is the hand-twitch shot time-stretched) and trimmed to 290 s
  mci0.mkv/mci1.mkv  motion-interpolated 60 fps of fixed24 (0–150 s, 150 s–end)
  film1080.mp4     original film (audio source)
  Cinzel.ttf       title font

Stages:
  analyze  → path.npz   per-24fps-frame cut flags, motion, auto-reframe window (centre, width)
  compose  → absolution_film_916.mp4  720x1280 @ 60 fps, H.264 Main (phone-friendly), AAC
  haptics  → haptics.txt  "<ms> <kind>" cues from audio transients for the in-app player

Auto-reframe: per-shot saliency (motion + colour distinctiveness + emissive glow) picks a
crop window that keeps the action; wide shots/titles widen the window (band shrinks and the
blurred fill grows) so nothing important — or any title text — is cut. Hybrid 60 fps: MCI
frames for calm/medium motion, the clean source frame for very fast motion / flashes / cuts
(MCI warps blocks there), so the picture never "glitches".
"""
import os, subprocess, sys, math
import numpy as np
from PIL import Image, ImageFilter, ImageDraw, ImageFont, ImageEnhance

WORK = os.environ.get("WORK", "/home/user/work")
FF = __import__("imageio_ffmpeg").get_ffmpeg_exe()
SW, SH = 1280, 582          # source active picture
OW, OH = 720, 1280          # output 9:16
FPS_IN, FPS_OUT = 24, 60
DUR = 290.0
AW, AH = 320, 146           # analysis size

# Big centred titles → widen to keep the whole title (s, e)
# (start, end, window width as fraction of the source width)
TITLES = [
    (0.3, 3.9, 0.82),      # THE OVERWORLD WAS AT PEACE
    (12.4, 15.6, 0.56),    # A HERO ROSE
    (21.4, 24.6, 0.66),    # ALLIES ANSWERED THE CALL
    (34.4, 37.6, 0.70),    # EVEN THE DEEP DARK ...
    (46.4, 49.6, 0.66),    # THEN THE SKY WENT DARK
    (52.3, 55.7, 0.96),    # HEROBRINE
    (57.8, 60.8, 0.96),    # ENTITY 303
    (62.2, 65.8, 0.98),    # THE BATTLE BEGINS
    (131.4, 136.0, 0.66),  # THEY THOUGHT IT WAS OVER
    (148.3, 150.2, 0.78),  # BUT A TRUE HERO NEVER STAYS DOWN
    (150.8, 155.8, 1.0),   # TRAIN YOUR AURA
    (281.6, 290.5, 1.0),   # ABSOLUTION end card
]
# Broken (oversized) caption: hide band and re-typeset
CAPTION_FIX = (194.9, 199.1, "THE NEW BATTLE BEGINS")
CAP_ROWS = (402, 492)       # source rows of the oversized caption (incl. glow)
W_MIN = 0.365               # 4:5-ish window (467 px of 1280)
W_MAX = 0.60
W_TITLE = 0.68
MOTION_T = 20.0             # pair MAD above which MCI is replaced by the clean frame


def reader(path, w, h, ss=None, t=None, fmt="rgb24"):
    cmd = [FF, "-v", "error"]
    if ss is not None:
        cmd += ["-ss", str(ss)]
    cmd += ["-i", path]
    if t is not None:
        cmd += ["-t", str(t)]
    vf = [] if (w, h) == (SW, SH) else [f"scale={w}:{h}:flags=area"]
    if vf:
        cmd += ["-vf", ",".join(vf)]
    cmd += ["-f", "rawvideo", "-pix_fmt", fmt, "-"]
    p = subprocess.Popen(cmd, stdout=subprocess.PIPE, bufsize=10 ** 8)
    ch = 3 if fmt == "rgb24" else 1
    n = w * h * ch
    while True:
        b = p.stdout.read(n)
        if len(b) < n:
            break
        yield np.frombuffer(b, np.uint8).reshape(h, w, ch) if ch == 3 else np.frombuffer(b, np.uint8).reshape(h, w)
    p.wait()


def smoothstep(x):
    x = min(1.0, max(0.0, x))
    return x * x * (3 - 2 * x)


def title_k(t, ease=0.45):
    """→ (blend 0..1, required width) for caption/title moments."""
    best = (0.0, W_MIN)
    for s, e, w in TITLES:
        k = smoothstep((t - (s - ease)) / ease) * smoothstep(((e + ease) - t) / ease)
        if k > best[0]:
            best = (k, w)
    return best


# ───────────────────────────── analyze ─────────────────────────────
def analyze():
    Gs, D1, TEMP, DIST, BRI = [], [], [], [], []
    prev, prev2 = None, None
    for f in reader(os.path.join(WORK, "fixed24.mkv"), AW, AH):
        A = f.astype(np.float32)
        G = A.mean(-1)
        sm = G[::2, ::2]
        D1.append(0.0 if prev is None else float(np.abs(sm - prev[::2, ::2]).mean()))
        TEMP.append(np.zeros(AW, np.float32) if prev2 is None else np.abs(G - prev2).sum(0))
        med = np.median(A.reshape(-1, 3), axis=0)
        DIST.append((np.abs(A - med).sum(-1) * (A.max(-1) - A.min(-1) + 20) / 120.0).sum(0))
        BRI.append(((A.max(-1) > 230).astype(np.float32) * 60).sum(0) + AH)
        prev2, prev = prev, G
    N = len(D1)
    d1 = np.array(D1, np.float32)
    temporal, distinct, bright = np.stack(TEMP), np.stack(DIST), np.stack(BRI)
    print("frames", N)
    cut = np.zeros(N, bool)
    for i in range(1, N):
        lo, hi = max(1, i - 6), min(N, i + 7)
        loc = np.median(d1[lo:hi])
        if d1[i] > 22 and d1[i] > 2.5 * max(loc, 4):
            cut[i] = True
    pm = np.zeros(N, np.float32)
    for i in range(N - 1):
        d = d1[i + 1]
        if d < 0.8 and i + 2 < N:
            d = d1[i + 2]
        pm[i] = d
    for i in np.where(cut)[0]:
        temporal[i:i + 2] = 0
    def norm(c):
        return c / (c.mean(1, keepdims=True) + 1e-3)
    P = 0.5 * norm(temporal) + 0.35 * norm(distinct) + 0.15 * norm(bright)
    k = np.ones(15) / 15
    P = np.stack([np.convolve(p, k, mode="same") for p in P])
    xs = (np.arange(AW) + 0.5) / AW
    prior = np.exp(-((xs - 0.5) / 0.42) ** 2)
    # shots
    starts = [0] + [i for i in range(1, N) if cut[i]] + [N]
    C = np.zeros(N, np.float32)
    Wd = np.zeros(N, np.float32)
    for a, b in zip(starts[:-1], starts[1:]):
        prof = P[a:b].mean(0) * prior
        prof = np.maximum(prof - np.percentile(prof, 30), 0) + 1e-6
        cdf = np.cumsum(prof) / prof.sum()
        x10, x90 = xs[np.searchsorted(cdf, 0.12)], xs[min(AW - 1, np.searchsorted(cdf, 0.88))]
        w = float(np.clip((x90 - x10) * 1.1, W_MIN, W_MAX))
        cs = float(np.clip((x10 + x90) / 2, w / 2, 1 - w / 2))
        # per-frame centroid, smoothed
        cf = np.array([(P[i] * prior * xs).sum() / (P[i] * prior).sum() for i in range(a, b)])
        c = 0.6 * cs + 0.4 * cf
        if b - a > 8:
            sig = 10
            kk = np.exp(-0.5 * (np.arange(-30, 31) / sig) ** 2); kk /= kk.sum()
            pad = np.pad(c, 30, mode="edge")
            c = np.convolve(pad, kk, mode="same")[30:-30]
        else:
            c = np.full(b - a, cs)
        c = np.clip(c, cs - 0.12, cs + 0.12)
        c = np.clip(c, w / 2, 1 - w / 2)
        C[a:b] = c
        Wd[a:b] = w
    np.savez(os.path.join(WORK, "path.npz"), cut=cut, pm=pm, C=C, W=Wd, d1=d1)
    print("shots", len(starts) - 1, "fast-pairs", int((pm > MOTION_T).sum()), "of", N)


# ───────────────────────────── compose ─────────────────────────────
def font(sz):
    f = ImageFont.truetype(os.path.join(WORK, "Cinzel.ttf"), sz)
    try:
        f.set_variation_by_name("Bold")
    except Exception:
        pass
    return f


def caption_layer(text):
    """Gold Cinzel caption with glow, sized to fit the 9:16 width."""
    sz = 60
    while True:
        f = font(sz)
        bb = f.getbbox(text)
        if bb[2] - bb[0] <= OW * 0.86 or sz <= 20:
            break
        sz -= 2
    tw, th = bb[2] - bb[0], bb[3] - bb[1]
    L = Image.new("RGBA", (OW, th + 80), (0, 0, 0, 0))
    d = ImageDraw.Draw(L)
    x, y = (OW - tw) // 2 - bb[0], 40 - bb[1]
    glow = Image.new("RGBA", L.size, (0, 0, 0, 0))
    ImageDraw.Draw(glow).text((x, y), text, font=f, fill=(255, 150, 40, 255))
    glow = glow.filter(ImageFilter.GaussianBlur(10))
    L = Image.alpha_composite(L, glow)
    d = ImageDraw.Draw(L)
    d.text((x, y), text, font=f, fill=(255, 226, 150, 255))
    return L


def compose(preview_t=None):
    pz = np.load(os.path.join(WORK, "path.npz"))
    cut, pm, C, Wd = pz["cut"], pz["pm"], pz["C"], pz["W"]
    N = len(C)
    NOUT = int(round(min(DUR, N / FPS_IN) * FPS_OUT))
    # streams
    src = reader(os.path.join(WORK, "fixed24.mkv"), SW, SH)
    def mci_stream():
        n = 0
        last = None
        for seg, cnt in (("mci0.mkv", int(150 * FPS_OUT)), ("mci1.mkv", 10 ** 9)):
            k = 0
            for f in reader(os.path.join(WORK, seg), SW, SH):
                if k >= cnt:
                    break
                last = f
                k += 1
                yield f
            while k < cnt and seg == "mci0.mkv":
                k += 1
                yield last
        while True:
            yield last
    mci = mci_stream()
    cur_i, cur_f = -1, None
    buf = {}

    def src_frame(i):
        nonlocal cur_i, cur_f
        if preview_t is not None:
            return next(src)
        i = min(i, N - 1)
        while cur_i < i:
            prev = cur_f
            cur_f = next(src)
            cur_i += 1
            buf[cur_i] = cur_f
            buf.pop(cur_i - 3, None)
        return buf[i]

    cap = caption_layer(CAPTION_FIX[2])
    # UI gradients (top/bottom) for legibility of Skip button etc.
    grad = np.zeros((OH, OW, 4), np.uint8)
    yy = np.arange(OH)
    a = np.clip(1 - yy / 220, 0, 1) ** 2 * 120 + np.clip((yy - (OH - 260)) / 260, 0, 1) ** 2 * 140
    grad[..., 3] = a[:, None].astype(np.uint8)
    grad = Image.fromarray(grad, "RGBA")
    masks = {}

    def band_mask(bh):
        if bh not in masks:
            m = np.ones(bh, np.float32)
            fe = min(44, bh // 6)
            r = np.linspace(0, 1, fe)
            m[:fe] = r * r * (3 - 2 * r)
            m[-fe:] = m[:fe][::-1]
            masks[bh] = Image.fromarray(np.repeat((m * 255).astype(np.uint8)[:, None], OW, 1), "L")
        return masks[bh]

    if preview_t is not None:
        class _E:
            class stdin:
                @staticmethod
                def write(b):
                    Image.frombytes("RGB", (OW, OH), b).save(os.path.join(WORK, f"pv_{preview_t:06.1f}.jpg"), quality=88)
                @staticmethod
                def close(): pass
            @staticmethod
            def wait(): pass
        enc = _E
    else:
      enc = subprocess.Popen([
        FF, "-y", "-v", "error",
        "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{OW}x{OH}", "-r", str(FPS_OUT), "-i", "-",
        "-i", os.path.join(WORK, "film1080.mp4"),
        "-map", "0:v", "-map", "1:a",
        "-af", f"atrim=0:{NOUT / FPS_OUT:.3f},afade=t=out:st={NOUT / FPS_OUT - 3.5:.3f}:d=3.5",
        "-c:v", "libx264", "-preset", "slow", "-profile:v", "main", "-level", "4.0",
        "-crf", "22", "-maxrate", "3200k", "-bufsize", "6400k", "-g", "120", "-bf", "2",
        "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "128k", "-ar", "48000",
        "-movflags", "+faststart", "-shortest",
        os.path.join(WORK, "absolution_film_916.mp4")], stdin=subprocess.PIPE)

    used_mci = 0
    krange = range(NOUT) if preview_t is None else [int(round(preview_t * FPS_OUT))]
    for k in krange:
        t = k / FPS_OUT
        m = next(mci)
        x = t * FPS_IN
        i0 = int(math.floor(x + 1e-6))
        fr = x - i0
        i1 = min(i0 + 1, N - 1)
        exact = fr < 1e-3 or fr > 1 - 1e-3
        fast = pm[min(i0, N - 1)] > MOTION_T or cut[i1] or exact
        if fast or m is None:
            ii = i0 if fr < 0.5 else i1
            frame = src_frame(ii)
        else:
            frame = m
            used_mci += 1
            src_frame(i0)
        # path at t
        if cut[i1]:
            ii = i0 if fr < 0.5 else i1
            c, w = float(C[ii]), float(Wd[ii])
        else:
            c = float(C[i0] + (C[i1] - C[i0]) * fr)
            w = float(Wd[i0] + (Wd[i1] - Wd[i0]) * fr)
        tk, tw = title_k(t)
        if tk > 0:
            w = w + (max(w, tw) - w) * tk
            c = c + (0.5 - c) * tk
        c = min(max(c, w / 2), 1 - w / 2)
        img = Image.fromarray(np.ascontiguousarray(frame))
        cs, ce, ctext = CAPTION_FIX
        cap_a = smoothstep((t - cs) / 0.25) * smoothstep((ce - t) / 0.25)
        if cap_a > 0:
            y0, y1 = CAP_ROWS
            strip = img.crop((0, y0 - 24, SW, y1 + 24))
            bl = strip.filter(ImageFilter.GaussianBlur(14))
            bl = ImageEnhance.Brightness(bl).enhance(0.30)
            hh = strip.size[1]
            mm = np.ones(hh, np.float32)
            r = np.linspace(0, 1, 24)
            mm[:24] = r; mm[-24:] = r[::-1]
            mm *= min(1.0, cap_a * 1.6)
            mk = Image.fromarray(np.repeat((mm * 255).astype(np.uint8)[:, None], SW, 1), "L")
            img.paste(Image.composite(bl, strip, mk), (0, y0 - 24))
        # background fill
        bw = SH * OW / OH
        bx = min(max(c * SW - bw / 2, 0), SW - bw)
        bg = img.resize((36, 64), Image.BOX, box=(bx, 0, bx + bw, SH))
        bg = bg.filter(ImageFilter.GaussianBlur(4)).resize((180, 320), Image.BICUBIC)
        bg = bg.filter(ImageFilter.GaussianBlur(6)).resize((OW, OH), Image.BICUBIC)
        bg = ImageEnhance.Brightness(bg).enhance(0.55)
        bg = ImageEnhance.Color(bg).enhance(1.25)
        # band
        cw = w * SW
        x0 = c * SW - cw / 2
        bh = int(round(OW * SH / cw / 2)) * 2
        band = img.resize((OW, bh), Image.LANCZOS, box=(x0, 0, x0 + cw, SH))
        band = band.filter(ImageFilter.UnsharpMask(radius=1.2, percent=60, threshold=2))
        yb = (OH - bh) // 2
        canvas = bg.copy()
        canvas.paste(band, (0, yb), band_mask(bh))
        canvas = canvas.convert("RGBA")
        if cap_a > 0:
            capa = cap.copy()
            al = np.array(capa.getchannel("A"), np.float32) * cap_a
            capa.putalpha(Image.fromarray(al.astype(np.uint8)))
            ycap = yb + int((CAP_ROWS[0] + CAP_ROWS[1]) / 2 / SH * bh) - capa.size[1] // 2
            canvas.alpha_composite(capa, (0, ycap))
        canvas.alpha_composite(grad)
        out = canvas.convert("RGB")
        # final fade to black
        fo = smoothstep((t - (NOUT / FPS_OUT - 1.6)) / 1.5)
        if fo > 0:
            out = ImageEnhance.Brightness(out).enhance(1 - fo)
        enc.stdin.write(out.tobytes())
        if k % 600 == 0:
            print(f"compose {k}/{NOUT} t={t:.1f} mci={used_mci}", flush=True)
    enc.stdin.close()
    enc.wait()
    print("done", NOUT, "mci share", used_mci / NOUT)


# ───────────────────────────── haptics ─────────────────────────────
def haptics():
    raw = subprocess.run([FF, "-v", "error", "-i", os.path.join(WORK, "absolution_film_916.mp4"),
                          "-ac", "1", "-ar", "4000", "-f", "s16le", "-"], capture_output=True).stdout
    a = np.frombuffer(raw, np.int16).astype(np.float32) / 32768
    hop = 40  # 10 ms
    n = len(a) // hop
    e = np.sqrt((a[:n * hop].reshape(n, hop) ** 2).mean(1) + 1e-9)
    db = 20 * np.log10(e)
    onset = np.maximum(db[1:] - np.maximum.accumulate(db[:-1])[-1:] * 0 - db[:-1], 0)
    onset = np.concatenate([[0], onset])
    # candidate transients, then keep only the strongest, well spaced (a buzz should mean a big hit)
    cand = [(db[i], i * 10) for i in range(1, n) if onset[i] > 9 and db[i] > -18]
    cand.sort(reverse=True)
    picked = []
    for loud, ms in cand:
        if all(abs(ms - p) >= 900 for _, p in picked):
            picked.append((loud, ms))
        if len(picked) >= 90:
            break
    picked.sort(key=lambda x: x[1])
    ranks = sorted(l for l, _ in picked)
    boom_cut = ranks[int(len(ranks) * 0.72)] if ranks else 0
    cues = [(ms, "boom" if loud >= boom_cut else "hit") for loud, ms in picked]
    with open(os.path.join(WORK, "haptics.txt"), "w") as f:
        for ms, kd in cues:
            f.write(f"{ms} {kd}\n")
    print("cues", len(cues))


def preview():
    """preview t1,t2,... → WORK/pv_<t>.jpg using source frames only (framing check)."""
    global reader
    ts = [float(x) for x in sys.argv[2].split(",")]
    real = reader
    for t in ts:
        os.environ["PV_T"] = str(t)
        i = int(t * FPS_IN)
        def fake(path, w, h, ss=None, t_=None, fmt="rgb24", _i=i):
            if path.endswith("fixed24.mkv"):
                f = next(real(path, w, h, ss=_i / FPS_IN))
                while True:
                    yield f
            else:
                while True:
                    yield None
        reader = fake
        compose(preview_t=t)
    reader = real


if __name__ == "__main__":
    {"analyze": analyze, "compose": compose, "haptics": haptics, "preview": preview}[sys.argv[1]]()
