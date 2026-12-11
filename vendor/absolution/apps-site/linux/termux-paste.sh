# MAGIN X: sets up the Linux bridge in Termux when MAGIN X can't send Termux commands itself (the Google Play build of
# Termux has no RUN_COMMAND). The user pastes one line from MAGIN X → Settings → Linux into Termux:
#   curl -fsSL 'https://maginx-apps.vercel.app/api/linux?get=termux-paste.sh' | bash -s <secret>
#   $1 = the bridge key MAGIN X made on this phone (hex, 32+ chars)   $2 = where to download mx-bridge.js (optional)
# Afterwards the bridge starts by itself whenever Termux opens (~/.maginx/autostart.sh, sourced from the shell start
# files). Running the line again updates the bridge and is safe.
set -u
SECRET="${1:-}"
BASE="${2:-https://maginx-apps.vercel.app/api/linux?get=}"
MX="$HOME/.maginx"
PORT=8765
say() { printf '\033[1;35m[MAGIN X]\033[0m %s\n' "$*"; }
fail() { printf '\033[1;31m[MAGIN X] %s\033[0m\n' "$*"; exit 1; }

case "$SECRET" in
  *[!0-9a-f]*|"") fail "This line is incomplete. Copy it again from MAGIN X → Settings → Linux." ;;
esac
[ "${#SECRET}" -ge 32 ] || fail "This line is incomplete. Copy it again from MAGIN X → Settings → Linux."

mkdir -p "$MX" "$HOME/maginx" || fail "Termux can't write to its home folder."
export DEBIAN_FRONTEND=noninteractive
APT_OPTS="-o Dpkg::Options::=--force-confnew -o Dpkg::Options::=--force-confdef"

if ! command -v node >/dev/null 2>&1; then
  say "Installing Node.js (first time only, 1-4 minutes)..."
  yes | pkg update -y $APT_OPTS >"$MX/setup.log" 2>&1 || say "pkg update had warnings (continuing)"
  if ! yes | pkg install -y $APT_OPTS nodejs-lts >>"$MX/setup.log" 2>&1; then
    yes | pkg install -y $APT_OPTS nodejs >>"$MX/setup.log" 2>&1 || { tail -n 15 "$MX/setup.log"; fail "Node.js didn't install (log above)."; }
  fi
fi
command -v git >/dev/null 2>&1 || { say "Installing git..."; yes | pkg install -y $APT_OPTS git >>"$MX/setup.log" 2>&1 || say "git not installed (optional)"; }
command -v python3 >/dev/null 2>&1 || { say "Installing Python (for pip plugins)..."; yes | pkg install -y $APT_OPTS python >>"$MX/setup.log" 2>&1 || say "python not installed (optional)"; }

say "Downloading the MAGIN X bridge..."
curl -fsSL "${BASE}mx-bridge.js" -o "$MX/mx-bridge.new.js" || fail "Couldn't download the bridge. Check the internet and paste the line again."
node --check "$MX/mx-bridge.new.js" >/dev/null 2>&1 || fail "The downloaded bridge is broken. Paste the line again in a minute."
mv -f "$MX/mx-bridge.new.js" "$MX/mx-bridge.js"
curl -fsSL "${BASE}watchdog.sh" -o "$MX/watchdog.new.sh" || fail "Couldn't download the watchdog. Check the internet and paste the line again."
bash -n "$MX/watchdog.new.sh" || fail "The downloaded watchdog is broken. Paste the line again in a minute."
mv -f "$MX/watchdog.new.sh" "$MX/watchdog.sh"

umask 077
printf '{"port":%s,"host":"127.0.0.1","secret":"%s","root":"%s"}' "$PORT" "$SECRET" "$HOME/maginx" > "$MX/bridge.json"
chmod 600 "$MX/bridge.json" "$MX/mx-bridge.js" "$MX/watchdog.sh" 2>/dev/null

# Starts the watchdog (which runs the bridge and restarts it if it stops) unless the bridge already answers or a
# watchdog is already on it. Sourced by every new Termux session.
cat > "$MX/autostart.sh" <<'EOF'
# MAGIN X Linux bridge: starts with Termux (made by termux-paste.sh; delete this file to stop it).
if [ -f "$HOME/.maginx/mx-bridge.js" ] && ! curl -fs -m 2 -o /dev/null http://127.0.0.1:8765/ 2>/dev/null \
   && ! pgrep -f '[.]maginx/watchdog[.]sh' >/dev/null 2>&1; then
  command -v termux-wake-lock >/dev/null 2>&1 && termux-wake-lock >/dev/null 2>&1
  (nohup bash "$HOME/.maginx/watchdog.sh" < /dev/null > /dev/null 2>&1 &) >/dev/null 2>&1
  printf '\033[1;35m[MAGIN X]\033[0m Linux bridge started. You can go back to MAGIN X.\n'
fi
EOF
LINE='[ -f "$HOME/.maginx/autostart.sh" ] && . "$HOME/.maginx/autostart.sh" # MAGIN X'
# bash reads ~/.bash_profile (or else ~/.profile) for login shells and ~/.bashrc otherwise: hook all that apply.
for f in "$HOME/.bashrc" "$HOME/.profile" "$HOME/.bash_profile"; do
  if [ "$f" = "$HOME/.bash_profile" ] && [ ! -f "$f" ]; then continue; fi
  grep -qF '# MAGIN X' "$f" 2>/dev/null || printf '\n%s\n' "$LINE" >> "$f"
done

# (Re)start now so a new bridge version or key takes effect: old watchdogs first, or they'd restart the old bridge.
pkill -f '[.]maginx/watchdog[.]sh' >/dev/null 2>&1
pkill -f "^node .*mx-bridge[.]js" >/dev/null 2>&1 && sleep 1
. "$MX/autostart.sh" >/dev/null
i=0
while [ $i -lt 20 ]; do
  if curl -fs -m 2 -o /dev/null "http://127.0.0.1:$PORT/"; then
    say "Done ✓ $(node -v) is ready. Go back to MAGIN X and tap Check."
    say "Keep Termux in the background (don't type exit). If Android stops it, just open Termux again."
    exit 0
  fi
  sleep 1; i=$((i+1))
done
tail -n 15 "$MX/bridge.log" 2>/dev/null
fail "The bridge didn't start (log above). Paste the line again, or tell MAGIN X what it says."
