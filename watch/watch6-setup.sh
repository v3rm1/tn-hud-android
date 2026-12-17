#!/usr/bin/env bash
# Galaxy Watch 6 one-shot ADB setup:
#   1. Installs TN-HUD Null (timeless WFF watch face) and TN-HUD Deck (companion hub).
#   2. Tightens Wear OS animations to 0.5x for snappy Cyberdeck feel.
#   3. Optional --debloat disables Samsung Watch bloatware (preserves Health, Clock, Weather, Wallet).
#
# Usage:
#   adb connect <watch-ip>:<port>
#   watch/watch6-setup.sh              # install APKs + 0.5x animations
#   watch/watch6-setup.sh --debloat    # also disable Bixby / Global Goals / Samsung bloat
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SERIAL="${ADB_SERIAL:-}"
ADB=(adb)
[[ -n "$SERIAL" ]] && ADB+=( -s "$SERIAL" )

echo "== Checking Watch 6 ADB connection"
"${ADB[@]}" get-state >/dev/null

if [[ -f "$ROOT/dist/TN-HUD-Watch.apk" ]]; then
    echo "== Installing TN-HUD Null (watch face)"
    "${ADB[@]}" install -r "$ROOT/dist/TN-HUD-Watch.apk"
else
    echo "WARN: dist/TN-HUD-Watch.apk missing (run ./build.sh watch)"
fi

if [[ -f "$ROOT/dist/TN-HUD-WatchApp.apk" ]]; then
    echo "== Installing TN-HUD Deck (companion hub)"
    "${ADB[@]}" install -r "$ROOT/dist/TN-HUD-WatchApp.apk"
else
    echo "WARN: dist/TN-HUD-WatchApp.apk missing (run ./build.sh watchapp)"
fi

echo "== Setting snappy 0.5x animations"
"${ADB[@]}" shell settings put global window_animation_scale 0.5
"${ADB[@]}" shell settings put global transition_animation_scale 0.5
"${ADB[@]}" shell settings put global animator_duration_scale 0.5

if [[ "${1:-}" == "--debloat" ]]; then
    echo "== Disabling Samsung Watch bloatware (reversible via pm enable)"
    PKGS=(
        com.samsung.android.bixby.agent
        com.samsung.android.bixby.wakeup
        com.samsung.sree
        com.samsung.android.watch.worldclock
        com.samsung.android.wearable.music
        com.samsung.android.app.reminder
        com.samsung.android.messaging
        com.microsoft.office.outlook
    )
    for pk in "${PKGS[@]}"; do
        "${ADB[@]}" shell pm disable-user --user 0 "$pk" 2>/dev/null || true
    done
fi

echo "== Done! Tip: Watch Settings -> Advanced features -> Customize buttons -> Home double press -> TN-HUD Deck"
