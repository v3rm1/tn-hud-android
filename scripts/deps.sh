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
6163cdd7e635d01bf9f0329f9b4e7f67bb46454497c235e82d129fee470183a7 $M/org/jetbrains/kotlin/kotlin-stdlib/2.5.0/kotlin-stdlib-2.5.0.jar
ab765c9368e133d98b6de21f90c629248733b1a844147d0631321e4a79d8ca75 $M/org/jetbrains/kotlin/kotlin-reflect/2.5.0/kotlin-reflect-2.5.0.jar
d1d75aa01dffbb4d1c520e67e4c4e7f5f6174718e7cb4632412503f2f0e604fa $M/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.11.0/kotlinx-coroutines-core-jvm-1.11.0.jar
c2cb206d27017c7d1bf5ff179787397543d13748dbabb0d7237e1585e0b29044 $M/org/jetbrains/kotlinx/kotlinx-coroutines-android/1.11.0/kotlinx-coroutines-android-1.11.0.jar
96d3dd843dc2911de01cdabcd50064cb9e860353102a0a78c96fd833d396fc7d $M/com/google/code/gson/gson/2.15.0/gson-2.15.0.jar
d1a875b6087d9eacbc9bc08a8e516f3a4165184ab65b0a31cb4dfc22f086650b $G/com/google/ai/edge/litertlm/litertlm-android/0.21.0/litertlm-android-0.21.0.aar
c78466c9da615542e4cc81e785f3f89392f464bd9093e94f8e2d66f6be8a96a8 $G/com/google/ai/edge/litert/litert/2.5.0/litert-2.5.0.aar
9556fb717c5b250be58ec49ddfc7f8e50b987ebc085ccaa11ee0a05b57a77cd6 $G/com/google/ai/edge/litert/litert-gpu/2.5.0/litert-gpu-2.5.0.aar
b5a217cee7724ea42a382965a9b22a330b988d62cb97abe1b1af50e54370c322 $G/androidx/autofill/autofill/1.3.0/autofill-1.3.0.aar
1b6a1ae2e088c7821256c71e1e5df7b0d0b1e4ed397bede779bfe116754895ac $G/com/android/tools/r8/9.6.3/r8-9.6.3.jar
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
