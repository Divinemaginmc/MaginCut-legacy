#!/usr/bin/env bash
# Local check: Kotlin for the JVM-only parts of MAGIN X (plugins/, linux/ pure files, ai/Risk.kt) + tools/kt/*Test.kt, then the Node tests (bridge, cloud API, Cloudflare helper).
# Downloads Kotlin 2.4.21 (npm: kotlin-compiler) and a Java runtime (PyPI: jdk4py) into ~/.kt the first time.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
KT="$HOME/.kt"; mkdir -p "$KT"; cd "$KT"
if [ ! -x "$KT/package/bin/kotlinc" ]; then npm pack kotlin-compiler@2.4.21 -q >/dev/null && tar xzf kotlin-compiler-2.4.21.tgz && rm -f kotlin-compiler-2.4.21.tgz; fi
if [ ! -x "$KT/jdk/jdk4py/java-runtime/bin/java" ]; then pip download --no-deps jdk4py -d . -q && python3 -m zipfile -e jdk4py-*.whl jdk && chmod +x jdk/jdk4py/java-runtime/bin/* && find jdk -name jspawnhelper -exec chmod +x {} \; && rm -f jdk4py-*.whl; fi
export JAVA_HOME="$KT/jdk/jdk4py/java-runtime"; export PATH="$JAVA_HOME/bin:$PATH"
M="$ROOT/maginx/src/main/java/com/absolute/maginx"
OUT="$KT/out"; rm -rf "$OUT"; mkdir -p "$OUT"
SRC=("$M"/plugins/*.kt "$M/ai/Risk.kt" "$M/linux/LinuxRules.kt" "$M/linux/Linux.kt" "$M/linux/LinuxServer.kt" "$M/linux/Codespaces.kt" "$M/termux/TermuxTools.kt" "$M/termux/TermuxRun.kt" "$M/termux/PhoneSetup.kt" "$ROOT"/tools/kt/stubs/*.kt "$ROOT"/tools/kt/*Test.kt "$ROOT"/tools/kt/TermuxToolsCheck.kt "$ROOT/maginx/src/test/java/com/absolute/maginx/LinuxTest.kt" "$ROOT/maginx/src/test/java/com/absolute/maginx/TermuxToolsTest.kt")
"$KT/package/bin/kotlinc" -nowarn -jvm-target 17 -d "$OUT" "${SRC[@]}" 2>&1 | grep -v "^warning:" || true
[ -f "$OUT/LinuxCheckTestKt.class" ] || { echo "COMPILE FAILED"; exit 1; }
cd "$ROOT" && JAVA_OPTS="-Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8" "$KT/package/bin/kotlin" -cp "$OUT" LinuxCheckTestKt
JAVA_OPTS="-Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8" "$KT/package/bin/kotlin" -cp "$OUT" TermuxToolsCheckKt
# The cloud Linux ships its own copy of the bridge; it must be the same file the phone installs.
cmp -s maginx/src/main/assets/linux/mx-bridge.js apps-site/linux/mx-bridge.js || { echo "apps-site/linux/mx-bridge.js is out of date: cp maginx/src/main/assets/linux/mx-bridge.js apps-site/linux/"; exit 1; }
cmp -s maginx/src/main/assets/linux/watchdog.sh apps-site/linux/watchdog.sh || { echo "apps-site/linux/watchdog.sh is out of date: cp maginx/src/main/assets/linux/watchdog.sh apps-site/linux/"; exit 1; }
node tools/linux_bridge_test.js
node tools/linux_bridge_cloud_test.js
node tools/linux_cloud_api_test.js
node tools/linux_termux_paste_test.js
node tools/phone_mcp_test.js
node tools/cloudflare_helper_test.mjs
