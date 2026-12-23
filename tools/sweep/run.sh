#!/usr/bin/env bash
# Opens every Activity in the manifest on the JVM (Robolectric, no phone) with an empty intent and with odd share and
# view intents, through create, start, resume, pause, stop and destroy. Exit 1 when any of them throws.
#   tools/sweep/run.sh        (needs JDK 17+, mvn, and the network for Robolectric's jars on the first run)
# Known artefact: UnlockAct fails under Robolectric's shadows (listed in KNOWN below and ignored).
set -euo pipefail
cd "$(dirname "$0")/../.."
B=build/sweep; mkdir -p "$B/jars" "$B/classes" "$B/test"
AJ=${ANDROID_JAR:-${ANDROID_HOME:-$HOME/Library/Android/sdk}/platforms/android-37.2/android.jar}
[ -f "$AJ" ] || { echo "sweep: no android.jar at $AJ (set ANDROID_JAR)" >&2; exit 2; }
scripts/deps.sh >/dev/null
[ -n "$(find "$B/jars" -name '*.jar' 2>/dev/null | head -1)" ] || mvn -q -f tools/sweep/pom.xml dependency:copy-dependencies -DoutputDirectory="$PWD/$B/jars"
for a in "$B"/jars/*.aar; do [ -f "$a" ] && unzip -p "$a" classes.jar > "${a%.aar}.jar" 2>/dev/null || true; done     # androidx.test's monitor is an aar
JARS=$(find "$B/jars" -name '*.jar' | tr '\n' ':')
javac -nowarn -proc:none -cp "$AJ:build/deps/classes" -d "$B/classes" $(find app/src -name '*.java') 2>&1 | grep -v '^Note' || true
javac -nowarn -proc:none -cp "$B/classes:$AJ:build/deps/classes:$JARS" -d "$B/test" tools/sweep/Sweep.java
java ${SWEEP_JAVA_OPTS:-} -Dsweep.out="$B/sweep.txt" -cp "$B/test:$B/classes:build/deps/classes:$JARS$AJ" org.junit.runner.JUnitCore sweep.Sweep > "$B/junit.txt" 2>&1 || true
head -1 "$B/sweep.txt"
KNOWN='^UnlockAct '
if grep -v '^[0-9]* ok' "$B/sweep.txt" | grep -v -E "$KNOWN" | grep -q .; then grep -v '^[0-9]* ok' "$B/sweep.txt" | grep -v -E "$KNOWN"; exit 1; fi
echo "sweep: ok"
