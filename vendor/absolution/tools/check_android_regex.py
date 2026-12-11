#!/usr/bin/env python3
"""
Compiles every regex literal in the Kotlin sources with ICU, the engine Android's java.util.regex uses.

Desktop JVM unit tests accept patterns that crash on a phone. One example is an unescaped closing brace:
Regex("\\{(\\w+)}") passes on the JVM but throws PatternSyntaxException on Android. That bug crashed
MAGIN X v-1:4 on every message, so this check runs in CI before the APK is built.

Usage: python3 tools/check_android_regex.py [src dirs...]   (needs: pip install pyicu-wheels)
Exit code 1 when a pattern does not compile under ICU.
"""
import os
import re
import sys

import icu

CALLS = {"Regex", "rx", "rxs", "toRegex", "compile"}


def scan_literals(src):
    """Yields (start, end, value) for Kotlin string literals; templates ($x, ${...}) become 'a'."""
    i, n = 0, len(src)

    def template(j, buf):
        if src[j + 1] == "{":
            d, k = 1, j + 2
            while d:
                d += {"{": 1, "}": -1}.get(src[k], 0)
                k += 1
            buf.append("a")
            return k
        k = j + 1
        while k < n and (src[k].isalnum() or src[k] == "_"):
            k += 1
        buf.append("a")
        return k

    while i < n:
        c = src[i]
        if src.startswith("//", i):
            j = src.find("\n", i)
            i = n if j < 0 else j
            continue
        if src.startswith("/*", i):
            j = src.find("*/", i + 2)
            i = n if j < 0 else j + 2
            continue
        if c == "'":
            j = i + 1
            while j < n and src[j] != "'":
                j += 2 if src[j] == "\\" else 1
            i = j + 1
            continue
        if src.startswith('"""', i):
            j, buf = i + 3, []
            while j < n and not (src.startswith('"""', j) and not src.startswith('""""', j)):
                if src[j] == "$" and j + 1 < n and (src[j + 1] == "{" or src[j + 1].isalpha() or src[j + 1] == "_"):
                    j = template(j, buf)
                    continue
                buf.append(src[j])
                j += 1
            yield i, j + 3, "".join(buf)
            i = j + 3
            continue
        if c == '"':
            j, buf = i + 1, []
            while j < n and src[j] != '"':
                ch = src[j]
                if ch == "\\":
                    e = src[j + 1]
                    if e == "u":
                        buf.append(chr(int(src[j + 2:j + 6], 16)))
                        j += 6
                        continue
                    buf.append({"n": "\n", "t": "\t", "r": "\r", "b": "\b", "0": "\0"}.get(e, e))
                    j += 2
                    continue
                if ch == "$" and (src[j + 1] == "{" or src[j + 1].isalpha() or src[j + 1] == "_"):
                    j = template(j, buf)
                    continue
                buf.append(ch)
                j += 1
            yield i, j + 1, "".join(buf)
            i = j + 1
            continue
        i += 1


def check_file(path):
    src = open(path, encoding="utf-8").read()
    lits = list(scan_literals(src))
    # Source with literal contents blanked, so parentheses inside strings don't confuse the call lookup.
    masked = list(src)
    for s, e, _ in lits:
        for k in range(s, e):
            if masked[k] != "\n":
                masked[k] = " "
    masked = "".join(masked)
    # Join "a" + "b" literal chains; a chain glued to a variable (x + "..." or "..." + x) is only a fragment.
    chains = []
    for s, e, v in lits:
        if chains and re.fullmatch(r"\s*\+\s*", src[chains[-1][1]:s]):
            chains[-1] = (chains[-1][0], e, chains[-1][2] + v)
        else:
            chains.append((s, e, v))
    errors = []
    for s, e, v in chains:
        before, after = masked[max(0, s - 40):s], masked[e:e + 40]
        if re.search(r"\+\s*$", before) or re.match(r"\s*\+", after):
            continue
        depth, k, call, first_arg = 0, s - 1, "", True
        while k >= 0:
            ch = masked[k]
            if ch == ")":
                depth += 1
            elif ch == "(":
                if depth == 0:
                    m = re.search(r"([A-Za-z_]\w*)\s*$", masked[max(0, k - 60):k])
                    call = m.group(1) if m else ""
                    break
                depth -= 1
            elif ch == "," and depth == 0:
                first_arg = False
            k -= 1
        is_regex = (call in CALLS and (first_arg or call == "rx")) or re.match(r"\s*\.toRegex\(", masked[e:e + 20])
        if not is_regex:
            continue
        try:
            icu.RegexPattern.compile(v, 0)
        except Exception as ex:  # noqa: BLE001
            errors.append((src.count("\n", 0, s) + 1, v, ex))
    return errors


def main(dirs):
    bad = 0
    for root in dirs:
        for dp, _, files in os.walk(root):
            for f in files:
                if f.endswith(".kt"):
                    p = os.path.join(dp, f)
                    for line, v, ex in check_file(p):
                        bad += 1
                        print(f"::error file={p},line={line}::Regex does not compile on Android (ICU): {v[:200]!r} ({ex.args[0] if ex.args else ex})")
    print(f"Android regex check: {bad} problem(s)")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:] or ["app/src/main/java", "maginx/src/main/java"]))
