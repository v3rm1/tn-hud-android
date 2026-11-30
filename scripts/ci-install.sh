#!/usr/bin/env bash
# Wait for the CI build of a commit, then install the nightly APKs on the phone over adb.
#
#   scripts/ci-install.sh [commit]        (default: HEAD; run it right after `git push origin main`)
#
# Installs each of TN-HUD Live, Icons and Link whose versionCode in the commit's manifest is newer than the one on the
# phone (or that isn't installed). The phone is found over USB first, then over wireless debugging (adb mdns,
# tls-connect). Afterwards it checks that TN-HUD's pull-down service is up (not left "crashed" by the update), starts
# Shizuku's server if it isn't running (it dies whenever debugging disconnects), and checks the swipe watcher.
# Exit status: 0 when everything was installed and verified, 1 otherwise. Output is a short report.
set -u
cd "$(dirname "$0")/.."

REPO=v3rm1/tn-hud-android
NIGHTLY=https://github.com/$REPO/releases/download/nightly
SHA=$(git rev-parse "${1:-HEAD}")
TMP=$(mktemp -d "${TMPDIR:-/tmp}/tnhud-ci.XXXXXX")
trap 'rm -rf "$TMP"' EXIT

say() { printf '%s\n' "$*"; }
fail() { say "FAIL: $*"; exit 1; }

# ---- 1. CI run for this commit
say "commit ${SHA:0:7}: waiting for CI"
st=none
for _ in $(seq 1 90); do                       # up to 30 minutes
  st=$(curl -s "https://api.github.com/repos/$REPO/actions/runs?per_page=20" | python3 -c '
import sys, json
runs = json.loads(sys.stdin.read(), strict=False).get("workflow_runs", [])
r = [x for x in runs if x.get("head_sha") == sys.argv[1]]
print((r[0]["status"] + " " + str(r[0]["conclusion"])) if r else "none")' "$SHA" 2>/dev/null || echo none)
  [ "${st%% *}" = completed ] && break
  sleep 20
done
say "CI: $st"
[ "$st" = "completed success" ] || fail "CI did not succeed"

# ---- 2. the phone
pick_device() {
  local usb
  usb=$(adb devices | awk 'NR > 1 && $2 == "device" && $1 !~ /:/ {print $1; exit}')
  if [ -n "$usb" ]; then echo "$usb"; return; fi
  local ep
  ep=$(adb mdns services 2>/dev/null | awk '/_adb-tls-connect/ {print $NF; exit}')
  if [ -n "$ep" ]; then adb connect "$ep" >/dev/null 2>&1; echo "$ep"; return; fi
  adb devices | awk 'NR > 1 && $2 == "device" {print $1; exit}'    # already connected over Wi-Fi
}
DEV=""
for _ in 1 2 3 4 5 6; do                       # wireless debugging's port changes and mDNS can miss it once or twice
  DEV=$(pick_device)
  [ -n "$DEV" ] && break
  sleep 4
done
[ -n "$DEV" ] || fail "no phone on adb (plug in USB, or turn on Wireless debugging on a network without client isolation)"
A() { adb -s "$DEV" "$@"; }
say "device: $DEV"

# ---- 3. install what is newer
want_ver() { git show "$SHA:$1" 2>/dev/null | grep -o 'android:versionCode="[0-9]*"' | head -1 | grep -o '[0-9]*'; }
have_ver() { A shell dumpsys package "$1" 2>/dev/null | grep -o 'versionCode=[0-9]*' | head -1 | grep -o '[0-9]*'; }

ok=1
for row in "Live com.tokyonight.hud.live app/AndroidManifest.xml" \
           "Icons com.tokyonight.hud.icons icons/AndroidManifest.xml" \
           "Link com.tokyonight.hud.link link/AndroidManifest.xml"; do
  set -- $row; name=$1 pkg=$2 man=$3
  want=$(want_ver "$man"); have=$(have_ver "$pkg")
  [ -n "$want" ] || continue
  if [ -n "$have" ] && [ "$have" -ge "$want" ]; then say "$name: $have, up to date"; continue; fi
  got=""
  for _ in 1 2 3 4 5 6; do                     # the release asset can lag the CI run by a little
    curl -sfL -o "$TMP/$name.apk" "$NIGHTLY/TN-HUD-$name.apk" && A install -r "$TMP/$name.apk" >/dev/null 2>&1
    got=$(have_ver "$pkg")
    [ -n "$got" ] && [ "$got" -ge "$want" ] && break
    sleep 20
  done
  if [ -n "$got" ] && [ "$got" -ge "$want" ]; then say "$name: ${have:-none} -> $got"; else say "$name: install failed (wanted $want, have ${got:-none})"; ok=0; fi
done

# ---- 4. after the update: service, Shizuku, swipe watcher
sleep 8
crashed=$(A shell dumpsys accessibility | grep -m1 "Crashed services" | grep -c tokyonight)
bound=$(A shell dumpsys accessibility | grep -c "com.tokyonight.hud.live/.*ShadeService\|com.tokyonight.hud.live.ShadeService")
if [ "$crashed" = 0 ] && [ "$bound" -gt 0 ]; then say "pull-down service: up"; else say "pull-down service: DOWN (crashed=$crashed)"; ok=0; fi

if [ -z "$(A shell pidof shizuku_server | tr -d '\r')" ]; then
  P=$(A shell pm path moe.shizuku.privileged.api | sed 's/package://;s/base.apk//' | tr -d '\r')
  if [ -n "$P" ]; then A shell "${P}lib/arm64/libshizuku.so" >/dev/null 2>&1; say "shizuku: restarted"; sleep 15; else say "shizuku: not installed"; fi
else say "shizuku: running"; fi

sw=""
for _ in 1 2 3 4; do
  sw=$(A shell ps -A -o NAME,ARGS | grep -m1 "getevent -l" | awk '{print $NF}' | tr -d '\r')
  [ -n "$sw" ] && break
  sleep 5
done
if [ -n "$sw" ]; then say "swipe watcher: $sw"; else say "swipe watcher: not running (tkSwipe off, or Shizuku not granted)"; fi

[ "$ok" = 1 ] && say "done" || exit 1
