import pathlib
import re
import shutil

gradle_kts = pathlib.Path("app/build.gradle.kts").read_text(encoding="utf-8")
m_pkg = re.search(r'namespace\s*=\s*"([^"]+)"', gradle_kts)
app_pkg = m_pkg.group(1).strip() if m_pkg else "com.example"

java_dir = pathlib.Path("app/src/main/java/org/ppsspp/ppsspp")
used_strings = set()
used_drawables = set()

if java_dir.exists():
    for jf in sorted(java_dir.glob("*.java")):
        text = jf.read_text(encoding="utf-8", errors="ignore")
        text = text.replace("org.ppsspp.ppsspp.R", f"{app_pkg}.R")
        text = text.replace("org.ppsspp.ppsspp.BuildConfig", f"{app_pkg}.BuildConfig")
        text = re.sub(r'BuildConfig\.FLAVOR\.startsWith\([^)]*\)', 'false', text)
        text = text.replace('BuildConfig.FLAVOR', '"release"')
        needs_r = bool(re.search(r'(?<![\w.])R\.', text)) and f"import {app_pkg}.R;" not in text
        needs_bc = bool(re.search(r'(?<![\w.])BuildConfig\.', text)) and f"import {app_pkg}.BuildConfig;" not in text
        if needs_r or needs_bc:
            imports = []
            if needs_r:
                imports.append(f"import {app_pkg}.R;")
            if needs_bc:
                imports.append(f"import {app_pkg}.BuildConfig;")
            text = re.sub(
                r'(package\s+org\.ppsspp\.ppsspp\s*;)',
                r'\1\n' + "\n".join(imports),
                text,
                count=1
            )
        jf.write_text(text, encoding="utf-8")
        used_strings.update(re.findall(r'\bR\.string\.([A-Za-z0-9_]+)', text))
        used_drawables.update(re.findall(r'\bR\.drawable\.([A-Za-z0-9_]+)', text))

src_res = pathlib.Path("ppsspp_tmp/src/android/res")
dst_res = pathlib.Path("app/src/main/res")
if src_res.exists() and used_drawables:
    for dname in sorted(used_drawables):
        for candidate in src_res.glob(f"drawable*/{dname}.*"):
            target_dir = dst_res / candidate.parent.name
            target_dir.mkdir(parents=True, exist_ok=True)
            target = target_dir / candidate.name
            if not target.exists():
                shutil.copy2(candidate, target)

print("PPSSPP patching script completed successfully.")
