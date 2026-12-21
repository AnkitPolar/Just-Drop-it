#!/usr/bin/env bash
set -euo pipefail
export HOME="$(mktemp -d)"
export DISPLAY=:91
Xvfb "$DISPLAY" -screen 0 1600x900x24 -nolisten tcp &
display_pid=$!
trap 'kill "$display_pid" 2>/dev/null || true' EXIT
for attempt in {1..30}; do
    if xwininfo -root >/dev/null 2>&1; then break; fi
    sleep 0.2
done
"$1" &
app_pid=$!
trap 'kill "$app_pid" "$display_pid" 2>/dev/null || true' EXIT
for attempt in {1..35}; do
    kill -0 "$app_pid"
    if curl -sf --max-time 2 http://127.0.0.1:8000/api/device | grep -Eq '"type"[[:space:]]*:[[:space:]]*"pc"'; then
        if xwininfo -root -tree | grep '"Just Drop it"'; then
            echo "Just Drop it window and local device service ready"
            exit 0
        fi
    fi
    sleep 1
done
echo 'Just Drop it did not open a window and start its local server' >&2
exit 1
