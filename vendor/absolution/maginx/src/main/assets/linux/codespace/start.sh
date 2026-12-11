#!/usr/bin/env bash
# MAGIN X: starts the Linux bridge in this codespace (devcontainer postStartCommand).
# It opens a free Cloudflare quick tunnel and writes its address to the "maginx-state" branch, where MAGIN X reads it.
set -u
cd "$(dirname "$0")/.." || exit 1
REPO_DIR="$(pwd)"
BIN="$HOME/.local/bin"
mkdir -p "$BIN" "$HOME/.maginx" "$REPO_DIR/work"
if ! command -v cloudflared >/dev/null 2>&1 && [ ! -x "$BIN/cloudflared" ]; then
  case "$(uname -m)" in aarch64|arm64) ARCH=arm64 ;; *) ARCH=amd64 ;; esac
  curl -fsSL -o "$BIN/cloudflared" "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-$ARCH" && chmod +x "$BIN/cloudflared"
fi
TUNNEL="$(command -v cloudflared || echo "$BIN/cloudflared")"
TOKEN="${GITHUB_TOKEN:-}"
[ -z "$TOKEN" ] && command -v gh >/dev/null 2>&1 && TOKEN="$(gh auth token 2>/dev/null || true)"
REPO="${GITHUB_REPOSITORY:-}"
[ -z "$REPO" ] && REPO="$(git -C "$REPO_DIR" config --get remote.origin.url | sed -E 's#(git@github.com:|https://github.com/)##; s#\.git$##')"
node -e '
const fs = require("fs");
const c = JSON.parse(fs.readFileSync(".maginx/config.json", "utf8"));
const conf = { port: 8765, host: "127.0.0.1", secret: c.secret, root: process.argv[1] + "/work", tunnel: process.argv[2],
  report: { repo: process.argv[3], branch: "maginx-state", path: "url.json", pair: c.pair || "" } };
fs.writeFileSync(process.env.HOME + "/.maginx/bridge.json", JSON.stringify(conf), { mode: 0o600 });
' "$REPO_DIR" "$TUNNEL" "$REPO"
pkill -f "^node .*mx-bridge[.]js" >/dev/null 2>&1 && sleep 1
GITHUB_TOKEN="$TOKEN" setsid nohup node "$REPO_DIR/.maginx/mx-bridge.js" > "$HOME/.maginx/bridge.log" 2>&1 < /dev/null &
echo "MAGIN X bridge started (log: ~/.maginx/bridge.log)"
