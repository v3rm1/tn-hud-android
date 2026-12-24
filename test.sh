#!/usr/bin/env bash
# Pure-Java checks (no Android needed): SGP4 / pass prediction, astronomy, NOAA feed parsing.
# Reference values were cross-checked against python sgp4 / skyfield and PyEphem.
set -euo pipefail
cd "$(dirname "$0")"
# Android's regex engine (ICU) rejects a quantified boundary (\b? \b* \B+) that Java accepts: a crash at class load on the phone only
if grep -nE '\\\\[bB][?*+{]' app/src/com/tokyonight/hud/live/*.java; then echo "FAIL: quantified \\b or \\B in a regex (ICU rejects it)"; exit 1; fi
rm -rf build/test && mkdir -p build/test
S=app/src/com/tokyonight/hud/live
javac -nowarn -d build/test $S/Sgp4.java $S/Sat.java $S/Astro.java $S/SpaceWx.java $S/RagIndex.java $S/RagLearn.java $S/AskSuggest.java $S/ShareVerbs.java $S/RoutineLearn.java $(ls app/test/*.java | grep -v 'MomentsTest\|LayoutTest\|PeopleTest\|DayTest\|PrefsTest\|ShoppingTest\|TypeScaleTest\|AskRouteTest\|WatchTest\|HouseTest\|LegibilityTest\|VoiceShareTest\|DayMathTest\|RagSrcTest\|KbTest\|KbFactsTest\|TransitDestTest\|CanvasA11yTest\|HygieneTest\|LinkCardTest\|SmartTest\|ReplayTest\|ChordTest\|SituTest\|AccessTest\|WhyTest\|SlotsTest\|PageWatchTest\|PcBusTest\|ContractTest\|DemoTest')
for t in SatTest AstroV20 SwTest FcTest; do echo "== $t"; java -cp build/test $t; done
echo "== RagTest"; java -cp build/test com.tokyonight.hud.live.RagTest | tail -1
echo "== RoutineLearnTest"; java -cp build/test com.tokyonight.hud.live.RoutineLearnTest | tail -1
echo "== ShareVerbsTest"; java -cp build/test com.tokyonight.hud.live.ShareVerbsTest | tail -1
echo "== AskSuggestTest"; java -cp build/test com.tokyonight.hud.live.AskSuggestTest | tail -1
# the text parsers (flights, parcels, navigation, app-ops) and tile kinds: compiled against the platform jar (API 37.2),
# run on plain Java (only Java code runs); skipped when no SDK is found
AJ=${ANDROID_JAR:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}/platforms/android-37.2/android.jar}
if [ -f "$AJ" ]; then
  rm -rf build/mtest && mkdir -p build/mtest
  scripts/deps.sh build/deps
  javac -nowarn -source 8 -target 8 -bootclasspath "$AJ" -classpath build/deps/classes -d build/mtest $(find app/src -name '*.java') app/test/MomentsTest.java app/test/LayoutTest.java app/test/PeopleTest.java app/test/DayTest.java app/test/PrefsTest.java app/test/ShoppingTest.java app/test/TypeScaleTest.java app/test/AskRouteTest.java app/test/WatchTest.java app/test/HouseTest.java app/test/LegibilityTest.java app/test/VoiceShareTest.java app/test/DayMathTest.java app/test/RagSrcTest.java app/test/KbTest.java app/test/KbFactsTest.java app/test/TransitDestTest.java app/test/CanvasA11yTest.java app/test/HygieneTest.java app/test/LinkCardTest.java app/test/SmartTest.java app/test/ReplayTest.java app/test/ChordTest.java app/test/SituTest.java app/test/AccessTest.java app/test/WhyTest.java app/test/SlotsTest.java app/test/PageWatchTest.java app/test/PcBusTest.java app/test/ContractTest.java app/test/DemoTest.java
  echo "== MomentsTest"; java -cp "build/mtest:build/deps/classes:$AJ" com.tokyonight.hud.live.MomentsTest
  for t in LayoutTest PeopleTest DayTest PrefsTest ShoppingTest TypeScaleTest AskRouteTest WatchTest HouseTest LegibilityTest VoiceShareTest DayMathTest RagSrcTest KbTest KbFactsTest TransitDestTest CanvasA11yTest HygieneTest LinkCardTest SmartTest ReplayTest ChordTest SituTest AccessTest WhyTest SlotsTest PageWatchTest PcBusTest ContractTest DemoTest; do echo "== $t"; java -cp "build/mtest:build/deps/classes:$AJ" com.tokyonight.hud.live.$t; done
else echo "== MomentsTest skipped (no android-37.2 jar: set ANDROID_JAR)"; fi
