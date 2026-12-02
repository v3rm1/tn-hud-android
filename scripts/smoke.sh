#!/usr/bin/env bash
# Smoke test on the phone: opens every TN-HUD screen over adb, takes a screenshot of each and checks for crashes.
#
#   scripts/smoke.sh [out-dir]
#
# Screens: home (start and the app list), settings (and its Places page), search (a conversion typed into the app
# list), insights (each page), paths, the dialler (keypad and recent calls), the switcher, and the screen saver
# when it is the chosen one. After each one it checks that the process is alive and reads Android's crash buffer for
# com.tokyonight.hud.live. Screenshots land in out-dir (default: $TMPDIR/tnhud-smoke); they show personal data, so
# keep them out of the repository. Exit code 1 when anything crashed or a screen did not open. Insights and paths
# are exported only to holders of DUMP (the adb shell has it; apps can't get it).
set -u
PKG=com.tokyonight.hud.live
OUT=${1:-${TMPDIR:-/tmp}/tnhud-smoke}
mkdir -p "$OUT"

pick_device() {
  local usb ep
  usb=$(adb devices | awk 'NR > 1 && $2 == "device" && $1 !~ /:/ {print $1; exit}')
  if [ -n "$usb" ]; then echo "$usb"; return; fi
  ep=$(adb mdns services 2>/dev/null | awk '/_adb-tls-connect/ {print $NF; exit}')
  if [ -n "$ep" ]; then adb connect "$ep" >/dev/null 2>&1; echo "$ep"; return; fi
  adb devices | awk 'NR > 1 && $2 == "device" {print $1; exit}'
}
DEV=$(pick_device)
[ -n "$DEV" ] || { echo "FAIL: no phone over USB or wireless debugging"; exit 1; }
A() { adb -s "$DEV" "$@"; }
echo "device: $DEV"

A shell input keyevent KEYCODE_WAKEUP >/dev/null
A logcat -b crash -c 2>/dev/null
fails=0
shot() {                               # name, then the command that opens the screen
  local name=$1; shift
  local said
  said=$("$@" 2>&1)
  if printf '%s' "$said" | grep -qE "Error|Exception|Permission Denial|its current task has been brought to the front"; then
    echo "FAIL  $name (did not open)"; printf '%s\n' "$said" | grep -E "Error|Exception|Denial|brought to the front" | head -2 | sed 's/^/      /'
    fails=$((fails + 1)); return
  fi
  sleep 2.5
  A exec-out screencap -p > "$OUT/$name.png" 2>/dev/null
  local pid crash
  pid=$(A shell pidof $PKG | tr -d '\r')
  crash=$(A logcat -b crash -d 2>/dev/null | grep -A6 "Process: $PKG" | head -8)
  if [ -z "$pid" ] || [ -n "$crash" ]; then
    echo "FAIL  $name"; [ -n "$crash" ] && printf '%s\n' "$crash" | sed 's/^/      /'
    fails=$((fails + 1)); A logcat -b crash -c 2>/dev/null
  else
    echo "ok    $name"
  fi
}

shot home         A shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n $PKG/.HudLauncher
shot app-list     A shell input swipe 900 1500 150 1500 250
shot settings     A shell am start -W -n $PKG/.SetWallpaper
shot places       A shell "am start -W -n $PKG/.SetWallpaper --es group 'Places & weather'"
A shell input keyevent KEYCODE_HOME >/dev/null
shot search-open  A shell input swipe 540 2000 540 600 250
shot search-row   A shell input text "10%skm%sin%smi"
A shell input keyevent KEYCODE_BACK >/dev/null; A shell input keyevent KEYCODE_HOME >/dev/null
for p in 0 1 2 3 4 5; do
  shot insights-$p A shell am start -W -n $PKG/.InsightAct --ei page $p
done
shot paths        A shell am start -W -n $PKG/.TracksAct
shot dialler      A shell am start -W -n $PKG/.DialerAct
shot recent-calls A shell am start -W -n $PKG/.DialerAct --activity-single-top --es tab recent
shot switcher     A shell am start -W -n $PKG/.SwitcherAct
A shell input keyevent KEYCODE_BACK >/dev/null; A shell input keyevent KEYCODE_HOME >/dev/null   # the switcher is an overlay: back closes it
if A shell settings get secure screensaver_components | grep -q "$PKG/.HudDream"; then   # only when it is the chosen screen saver
  shot screen-saver A shell cmd dreams start-dreaming
  A shell cmd dreams stop-dreaming >/dev/null 2>&1; A shell input keyevent KEYCODE_WAKEUP >/dev/null
else
  echo "skip  screen-saver (not the chosen screen saver)"
fi

echo "screenshots: $OUT"
if [ "$fails" -gt 0 ]; then echo "FAILED: $fails screen(s)"; exit 1; fi
echo "all screens opened"
