# MAGIN X: sets up the Linux bridge inside Termux. Run by MAGIN X through Termux's RUN_COMMAND.
#   $1 = mx-bridge.js (base64)   $2 = bridge.json (settings + secret)   $3 = watchdog.sh (base64)
# Prints "[mx] ..." progress lines; the last line is "MX_OK <node version>" or "MX_FAIL <reason>".
export DEBIAN_FRONTEND=noninteractive
MX="$HOME/.maginx"
mkdir -p "$MX" "$HOME/maginx" || { echo "MX_FAIL no-storage"; exit 1; }
say() { echo "[mx] $*"; }
APT_OPTS="-o Dpkg::Options::=--force-confnew -o Dpkg::Options::=--force-confdef"
if ! command -v node >/dev/null 2>&1; then
  say "Installing Node.js (first time only, 1-3 minutes)..."
  yes | pkg update -y $APT_OPTS >"$MX/setup.log" 2>&1 || say "pkg update had warnings (continuing)"
  if ! yes | pkg install -y $APT_OPTS nodejs-lts >>"$MX/setup.log" 2>&1; then
    yes | pkg install -y $APT_OPTS nodejs >>"$MX/setup.log" 2>&1 || { tail -n 15 "$MX/setup.log"; echo "MX_FAIL node-install"; exit 1; }
  fi
fi
command -v git >/dev/null 2>&1 || { say "Installing git..."; yes | pkg install -y $APT_OPTS git >>"$MX/setup.log" 2>&1 || say "git not installed (optional)"; }
command -v python3 >/dev/null 2>&1 || { say "Installing Python (for pip MCP servers)..."; yes | pkg install -y $APT_OPTS python >>"$MX/setup.log" 2>&1 || say "python not installed (optional)"; }
printf '%s' "$1" | base64 -d > "$MX/mx-bridge.js.new" || { echo "MX_FAIL bridge-write"; exit 1; }
mv -f "$MX/mx-bridge.js.new" "$MX/mx-bridge.js"
if [ -n "${3:-}" ]; then printf '%s' "$3" | base64 -d > "$MX/watchdog.sh" || { echo "MX_FAIL watchdog-write"; exit 1; }; fi
umask 077
printf '%s' "$2" > "$MX/bridge.json"
chmod 600 "$MX/bridge.json" "$MX/mx-bridge.js" "$MX/watchdog.sh" 2>/dev/null
node --check "$MX/mx-bridge.js" || { echo "MX_FAIL bridge-broken"; exit 1; }
echo "MX_OK $(node -v)"
