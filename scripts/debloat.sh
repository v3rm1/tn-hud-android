#!/usr/bin/env bash
# Switch off, back on, or check the packages in app/assets/debloat.txt for user 0, over adb.
#
#   scripts/debloat.sh status     which are off, which are on, which aren't on this phone
#   scripts/debloat.sh apply      pm disable-user each one that is on
#   scripts/debloat.sh undo       pm enable each one (everything back as it was)
#
# Disabling for user 0 leaves the system partition, bootloader and Knox untouched (Play Integrity is unaffected) and
# survives reboots. Set ANDROID_SERIAL to pick a phone when more than one is on adb. TN-HUD checks the same list
# through Shizuku and switches off again whatever a One UI update turned back on.
set -u
cd "$(dirname "$0")/.."
LIST=app/assets/debloat.txt
mode=${1:-status}
pkgs=$(sed 's/#.*//' "$LIST" | awk 'NF {print $1}')
all=$(adb shell pm list packages --user 0 | tr -d '\r' | sed 's/^package://')
off=$(adb shell pm list packages -d --user 0 | tr -d '\r' | sed 's/^package://')
has() { printf '%s\n' "$2" | grep -qx "$1"; }
n_off=0 n_on=0 n_none=0
for p in $pkgs; do
  if ! has "$p" "$all"; then n_none=$((n_none + 1)); [ "$mode" = status ] && echo "absent  $p"; continue; fi
  case $mode in
    apply)  if has "$p" "$off"; then n_off=$((n_off + 1)); else adb shell pm disable-user --user 0 "$p" | tr -d '\r'; n_on=$((n_on + 1)); fi ;;
    undo)   adb shell pm enable --user 0 "$p" | tr -d '\r'; n_on=$((n_on + 1)) ;;
    status) if has "$p" "$off"; then n_off=$((n_off + 1)); echo "off     $p"; else n_on=$((n_on + 1)); echo "ON      $p"; fi ;;
    *) echo "usage: $0 status|apply|undo"; exit 2 ;;
  esac
done
case $mode in
  apply)  echo "switched off $n_on, already off $n_off, absent $n_none" ;;
  undo)   echo "switched on $n_on, absent $n_none" ;;
  status) echo "off $n_off, on $n_on, absent $n_none" ;;
esac
