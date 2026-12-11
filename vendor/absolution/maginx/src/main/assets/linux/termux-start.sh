# MAGIN X: (re)starts the Linux bridge inside Termux. Runs as a Termux background task that lives as long as the
# watchdog, which restarts the bridge within seconds whenever it stops (see watchdog.sh).
MX="$HOME/.maginx"
[ -f "$MX/mx-bridge.js" ] || { echo "MX_FAIL not-set-up"; exit 1; }
pkill -f '[.]maginx/watchdog[.]sh' >/dev/null 2>&1
pkill -f "^node .*mx-bridge[.]js" >/dev/null 2>&1 && sleep 1
command -v termux-wake-lock >/dev/null 2>&1 && termux-wake-lock >/dev/null 2>&1
[ -f "$MX/watchdog.sh" ] && exec bash "$MX/watchdog.sh"
[ -f "$MX/bridge.log" ] && [ "$(wc -c < "$MX/bridge.log")" -gt 1000000 ] && mv -f "$MX/bridge.log" "$MX/bridge.log.1"
exec node "$MX/mx-bridge.js" >> "$MX/bridge.log" 2>&1
