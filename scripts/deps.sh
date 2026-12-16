#!/usr/bin/env bash
# The app's outside libraries for Ask's on-device model (LiteRT-LM on the graphics chip), fetched once into build/deps and
# checked against the SHA-256 pinned here:
#   build/deps/classes/        their classes (no META-INF, no module-info), for javac's classpath and d8
#   build/deps/lib/arm64-v8a/  liblitertlm_jni.so, libLiteRt.so and libLiteRtClGlAccelerator.so (the GPU), packed into the APK
#   build/deps/r8.jar          D8, pinned: LiteRT-LM's classes are Java 25 (class version 69), which an older d8 can't read
# Usage: scripts/deps.sh [deps dir]   (prints nothing when everything is already there)
set -euo pipefail
cd "$(dirname "$0")/.."
D=${1:-build/deps}
M=https://repo1.maven.org/maven2
G=https://dl.google.com/android/maven2
# sha256  url
ARTS="
ccb14ff83fabcb11458b798dbc9824748ccdffeec79c9aba789e6ed1cda86b1c $M/org/jetbrains/kotlin/kotlin-stdlib/2.4.0/kotlin-stdlib-2.4.0.jar
f0d8e8908624eb4478bb131e9f887366680d2e239741195e548fa5c906963b90 $M/org/jetbrains/kotlin/kotlin-reflect/2.4.0/kotlin-reflect-2.4.0.jar
d1d75aa01dffbb4d1c520e67e4c4e7f5f6174718e7cb4632412503f2f0e604fa $M/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.11.0/kotlinx-coroutines-core-jvm-1.11.0.jar
c2cb206d27017c7d1bf5ff179787397543d13748dbabb0d7237e1585e0b29044 $M/org/jetbrains/kotlinx/kotlinx-coroutines-android/1.11.0/kotlinx-coroutines-android-1.11.0.jar
2cbd119bf1961c28788310963dc80ba65f58cdeec1dd139c8bdb1240faa2c36f $M/com/google/code/gson/gson/2.14.0/gson-2.14.0.jar
39aadcadd85b1e3b21059b283b91f27bd61e0c27554ef224f97378523f927c6d $G/com/google/ai/edge/litertlm/litertlm-android/0.20.1/litertlm-android-0.20.1.aar
0d49ab9546289cba4fd3124fcb4fdec000b782735e666bed4941968e26e73373 $G/com/google/ai/edge/litert/litert/2.4.1/litert-2.4.1.aar
6364a5376c5e5634730dd3b937fc15826e3942ef5ceb7587be2a8b4b06fe6481 $G/com/google/ai/edge/litert/litert-gpu/2.4.1/litert-gpu-2.4.1.aar
67ceb8267c274557c35758ebbe44890a203a5579bd2b084df34d70763c72f80f $G/androidx/autofill/autofill/1.1.0/autofill-1.1.0.aar
6a738aa0058427e9d0382ff1a3dc55f9e464eed0ee2d8b3207817c3ab6b0fe94 $G/com/android/tools/r8/9.5.36/r8-9.5.36.jar
"
STAMP="$D/.done-$(echo "$ARTS" | (sha256sum 2>/dev/null || shasum -a 256) | cut -c1-16)"
[ -f "$STAMP" ] && exit 0
rm -rf "$D" && mkdir -p "$D/dl" "$D/classes" "$D/lib/arm64-v8a"
sha() { (sha256sum "$1" 2>/dev/null || shasum -a 256 "$1") | cut -c1-64; }
echo "$ARTS" | while read -r want url; do
  [ -n "$url" ] || continue
  f="$D/dl/${url##*/}"
  if ! curl -sSfL -A "tn-hud-build/1.0" --retry 5 --retry-delay 2 --retry-all-errors -o "$f" "$url"; then
    alt="${url/$M/https://maven-central.storage-download.googleapis.com/maven2}"
    [ "$alt" != "$url" ] && curl -sSfL -A "tn-hud-build/1.0" --retry 5 --retry-delay 2 --retry-all-errors -o "$f" "$alt" || exit 22
  fi
  got=$(sha "$f")
  [ "$got" = "$want" ] || { echo "deps: ${url##*/}: SHA-256 $got, expected $want" >&2; exit 1; }
  case "$f" in
    */r8-*.jar) cp "$f" "$D/r8.jar" ;;
    *.jar) (cd "$D/classes" && unzip -q -o "../dl/${f##*/}" -x 'META-INF/*' 'module-info.class' >/dev/null) ;;
    *.aar)
      t="$D/dl/${f##*/}.x"; mkdir -p "$t"; (cd "$t" && unzip -q -o "../${f##*/}")
      [ -f "$t/classes.jar" ] && [[ "$f" == *litertlm* || "$f" == *autofill* ]] && (cd "$D/classes" && unzip -q -o "../dl/${f##*/}.x/classes.jar" -x 'META-INF/*' 'module-info.class' >/dev/null)
      for so in "$t"/jni/arm64-v8a/*.so; do
        case "${so##*/}" in liblitertlm_jni.so|libLiteRt.so|libLiteRtClGlAccelerator.so) cp "$so" "$D/lib/arm64-v8a/" ;; esac
      done ;;
  esac
done
[ -f "$D/lib/arm64-v8a/liblitertlm_jni.so" ] && [ -f "$D/lib/arm64-v8a/libLiteRt.so" ] && [ -f "$D/lib/arm64-v8a/libLiteRtClGlAccelerator.so" ] && [ -f "$D/r8.jar" ] || { echo "deps: native libraries missing" >&2; exit 1; }
rm -rf "$D/dl"
touch "$STAMP"
