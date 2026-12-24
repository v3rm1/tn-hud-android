#!/usr/bin/env bash
# The checks, in two stages:
#   plain  SGP4 / pass prediction, astronomy, NOAA feed parsing and the pure Ask parsers: no Android needed
#   app    every other test in the app's package, compiled with the whole app against the platform jar (API 37.2) and run on
#          plain Java, so only Java code may run; skipped when no SDK is found
# A new app/test/XTest.java in the app's package joins the app stage by itself.
# Reference values were cross-checked against python sgp4 / skyfield and PyEphem.
set -euo pipefail
cd "$(dirname "$0")"
PKG=com.tokyonight.hud.live
SRC=app/src/com/tokyonight/hud/live
PLAIN_SRC="Sgp4 Sat Astro SpaceWx RagIndex RagLearn AskSuggest ShareVerbs RoutineLearn"
PLAIN_FEEDS="SatTest AstroV20 SwTest FcTest"                          # no package; the whole output is of interest
PLAIN_ASK="RagTest RoutineLearnTest ShareVerbsTest AskSuggestTest"   # in the app's package; the last line says it all

# Android's regex engine (ICU) rejects a quantified boundary (\b? \b* \B+) that Java accepts: a crash at class load on the phone only
if grep -nE '\\\\[bB][?*+{]' $SRC/*.java; then echo "FAIL: quantified \\b or \\B in a regex (ICU rejects it)"; exit 1; fi

app_tests=()
for f in $(grep -l "^package $PKG;" app/test/*Test.java); do
  t=$(basename "$f" .java)
  case " $PLAIN_ASK " in *" $t "*) ;; *) app_tests+=("$t") ;; esac
done

# --- plain
rm -rf build/test && mkdir -p build/test
javac -nowarn -d build/test $(printf "$SRC/%s.java " $PLAIN_SRC) $(printf 'app/test/%s.java ' $PLAIN_FEEDS $PLAIN_ASK)
for t in $PLAIN_FEEDS; do echo "== $t"; java -cp build/test "$t"; done
for t in $PLAIN_ASK; do echo "== $t"; java -cp build/test "$PKG.$t" | tail -1; done

# --- app
AJ=${ANDROID_JAR:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}/platforms/android-37.2/android.jar}
if [ ! -f "$AJ" ]; then echo "== app tests skipped (no android-37.2 jar: set ANDROID_JAR)"; exit 0; fi
rm -rf build/mtest && mkdir -p build/mtest
scripts/deps.sh build/deps
javac -nowarn -source 8 -target 8 -bootclasspath "$AJ" -classpath build/deps/classes -d build/mtest \
  $(find app/src -name '*.java') $(printf 'app/test/%s.java ' "${app_tests[@]}")
for t in "${app_tests[@]}"; do echo "== $t"; java -cp "build/mtest:build/deps/classes:$AJ" "$PKG.$t"; done
