#!/usr/bin/env bash
# Build TN-HUD Live (and optionally the icon pack) without Gradle:
#   javac -> d8 (or dx) -> aapt -> zipalign -> apksigner
#
#   ./build.sh            # wallpaper app  -> dist/TN-HUD-Live.apk
#   ./build.sh icons      # icon pack      -> dist/TN-HUD-Icons.apk
#   ./build.sh link       # notification companion -> dist/TN-HUD-Link.apk
#   ./build.sh watch      # Wear OS WFF watchface  -> dist/TN-HUD-Watch.apk
#   ./build.sh watchapp   # Wear OS companion hub  -> dist/TN-HUD-WatchApp.apk
#   ./build.sh all
#
# Environment (defaults in brackets):
#   ANDROID_HOME   Android SDK root            [$ANDROID_SDK_ROOT or ~/Library/Android/sdk or ~/Android/Sdk]
#   BUILD_TOOLS    build-tools version         [newest installed]
#   ANDROID_JAR    compile platform jar        [$ANDROID_HOME/platforms/android-37.2/android.jar]
#   KEYSTORE       signing keystore            [keystore/tn-hud.jks]
#   KS_PASS        keystore password           [prompted by apksigner if unset]
#   KEY_ALIAS      key alias                   [tnhud]
#
# Compiled against the newest stable platform (Android 17, API 37.2) with build-tools 37; minSdk 26, targetSdk 37.
# Older code still reaches some newer APIs by reflection, from when the build used API 23; new code calls them directly
# behind a Build.VERSION.SDK_INT check.
set -euo pipefail
cd "$(dirname "$0")"
ROOT=$PWD

SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
if [ -z "$SDK" ]; then
  for d in "$HOME/Library/Android/sdk" "$HOME/Android/Sdk" /usr/lib/android-sdk; do [ -d "$d" ] && SDK=$d && break; done
fi
[ -n "$SDK" ] || { echo "Set ANDROID_HOME to your Android SDK"; exit 1; }

BT=""
if [ -d "$SDK/build-tools" ]; then
  V=${BUILD_TOOLS:-$(ls "$SDK/build-tools" | sort -V | tail -1)}
  BT="$SDK/build-tools/$V"
fi
tool() {   # prefer build-tools, fall back to PATH (Debian packages: aapt, zipalign, apksigner, dalvik-exchange)
  if [ -n "$BT" ] && [ -x "$BT/$1" ]; then echo "$BT/$1"; elif command -v "$1" >/dev/null; then command -v "$1"; else echo ""; fi
}
AAPT=$(tool aapt); ZIPALIGN=$(tool zipalign); APKSIGNER=$(tool apksigner); D8=$(tool d8); DX=$(tool dx)
[ -z "$DX" ] && DX=$(command -v dalvik-exchange || true)
AJ=${ANDROID_JAR:-$SDK/platforms/android-37.2/android.jar}
for t in AAPT ZIPALIGN APKSIGNER; do [ -n "${!t}" ] || { echo "missing $t (install Android SDK build-tools)"; exit 1; }; done
[ -f "$AJ" ] || { echo "missing $AJ (sdkmanager \"platforms;android-37.2\" or set ANDROID_JAR)"; exit 1; }

KEYSTORE=${KEYSTORE:-$ROOT/keystore/tn-hud.jks}
KEY_ALIAS=${KEY_ALIAS:-tnhud}
mkdir -p dist build

sign() {   # $1 unsigned, $2 out
  "$ZIPALIGN" -f 4 "$1" build/aligned.apk
  [ -f "$KEYSTORE" ] || { echo "no keystore at $KEYSTORE (see README: Signing)"; exit 1; }
  if [ -n "${KS_PASS:-}" ]; then
    "$APKSIGNER" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --ks-pass "pass:$KS_PASS" --out "$2" build/aligned.apk
  else
    "$APKSIGNER" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --out "$2" build/aligned.apk
  fi
  "$APKSIGNER" verify "$2" && echo "built $2"
}

build_app() {
  rm -rf build/classes build/dex && mkdir -p build/classes build/dex
  scripts/deps.sh build/deps                                   # LiteRT-LM (Ask's model) and the Kotlin libraries it needs
  javac -nowarn -source 8 -target 8 -bootclasspath "$AJ" -classpath build/deps/classes -d build/classes $(find app/src -name '*.java')
  # the app's classes and the libraries' in one dex set, by the pinned D8 (more than one dex file when they don't fit in
  # one; API 26+ loads them all)
  find build/classes build/deps/classes -name '*.class' > build/classes.txt
  java -cp build/deps/r8.jar com.android.tools.r8.D8 --release --min-api 26 --lib "$AJ" --output build/dex @build/classes.txt
  rm -f build/app.apk
  rm -rf build/assets && mkdir -p build/assets/frame
  cp -R app/assets/. build/assets/
  cp icons/res/drawable-nodpi/iconback.png icons/res/drawable-nodpi/iconmask.png icons/res/drawable-nodpi/iconupon.png build/assets/frame/   # launcher icon frames, single source
  "$AAPT" package -f -M app/AndroidManifest.xml -S app/res -A build/assets -I "$AJ" -F build/app.apk -0 ttf
  (cd build/dex && "$AAPT" add ../app.apk classes*.dex >/dev/null)
  (cd build/deps && "$AAPT" add ../app.apk lib/arm64-v8a/*.so >/dev/null)   # LiteRT-LM's native libraries (arm64 only)
  sign build/app.apk dist/TN-HUD-Live.apk
}

build_icons() {
  rm -f build/icons.apk
  "$AAPT" package -f -M icons/AndroidManifest.xml -S icons/res -A icons/assets -I "$AJ" -F build/icons.apk
  sign build/icons.apk dist/TN-HUD-Icons.apk
}

build_link() {
  rm -rf build/lclasses build/ldex && mkdir -p build/lclasses build/ldex
  javac -nowarn -source 8 -target 8 -bootclasspath "$AJ" -d build/lclasses $(find link/src -name '*.java')
  if [ -n "$D8" ]; then "$D8" --min-api 26 --lib "$AJ" --output build/ldex $(find build/lclasses -name '*.class')
  else "$DX" --dex --output=build/ldex/classes.dex build/lclasses; fi
  rm -f build/link.apk
  "$AAPT" package -f -M link/AndroidManifest.xml -S link/res -I "$AJ" -F build/link.apk
  (cd build/ldex && "$AAPT" add ../link.apk classes.dex >/dev/null)
  sign build/link.apk dist/TN-HUD-Link.apk
}

build_watch() {
  rm -f build/watch.apk
  "$AAPT" package -f -M watch/AndroidManifest.xml -S watch/res -I "$AJ" -F build/watch.apk
  sign build/watch.apk dist/TN-HUD-Watch.apk
}

build_watchapp() {
  rm -rf build/wclasses build/wdex && mkdir -p build/wclasses build/wdex
  javac -nowarn -source 8 -target 8 -bootclasspath "$AJ" -d build/wclasses $(find watch-app/src -name '*.java')
  if [ -n "$D8" ]; then "$D8" --min-api 30 --lib "$AJ" --output build/wdex $(find build/wclasses -name '*.class')
  else "$DX" --dex --output=build/wdex/classes.dex build/wclasses; fi
  rm -f build/watchapp.apk
  "$AAPT" package -f -M watch-app/AndroidManifest.xml -I "$AJ" -F build/watchapp.apk
  (cd build/wdex && "$AAPT" add ../watchapp.apk classes.dex >/dev/null)
  sign build/watchapp.apk dist/TN-HUD-WatchApp.apk
}

case "${1:-app}" in
  app) build_app ;;
  icons) build_icons ;;
  link) build_link ;;
  watch) build_watch ;;
  watchapp) build_watchapp ;;
  all) build_app; build_icons; build_link; build_watch; build_watchapp ;;
  *) echo "usage: $0 [app|icons|link|watch|watchapp|all]"; exit 1 ;;
esac
