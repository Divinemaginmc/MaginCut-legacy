# MAGIN X watchdog: keeps the Linux bridge running in Termux and restarts it within seconds when it stops (Android
# killed it, a pkg upgrade replaced Node, a crash...). Writes why it stopped into ~/.maginx/bridge.log.
# Started by ~/.maginx/autostart.sh (paste mode) or termux-start.sh (GitHub / F-Droid Termux). Stop it by deleting
# ~/.maginx/mx-bridge.js or with: pkill -f '[.]maginx/watchdog[.]sh'
MX="$HOME/.maginx"
LOG="$MX/bridge.log"
fast=0
stamp() { date -u +%Y-%m-%dT%H:%M:%SZ; }
while [ -f "$MX/mx-bridge.js" ]; do
  [ -f "$LOG" ] && [ "$(wc -c < "$LOG")" -gt 1000000 ] && mv -f "$LOG" "$LOG.1"
  t0=$(date +%s)
  node "$MX/mx-bridge.js" < /dev/null >> "$LOG" 2>&1
  code=$?
  case "$code" in
    3) echo "$(stamp) [mx-watchdog] another bridge is already running, so this watchdog stops" >> "$LOG"; exit 0 ;;
    137) why="killed by Android (signal 9). To stop this: Developer options -> Disable child process restrictions" ;;
    143) why="terminated (signal 15)" ;;
    0) why="it shut down" ;;
    *) why="exit code $code (see the lines above)" ;;
  esac
  if [ $(( $(date +%s) - t0 )) -lt 10 ]; then fast=$((fast + 1)); else fast=0; fi
  if [ "$fast" -ge 5 ]; then
    echo "$(stamp) [mx-watchdog] bridge stopped: $why. It keeps failing, so waiting 30 s" >> "$LOG"; sleep 30
  else
    echo "$(stamp) [mx-watchdog] bridge stopped: $why. Restarting" >> "$LOG"; sleep 2
  fi
done
