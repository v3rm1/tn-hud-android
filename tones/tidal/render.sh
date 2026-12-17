#!/usr/bin/env bash
# Render TidalCycles Cyberpunk 2077 tones (tones/tidal/*.tidal) to Opus .ogg in tones/.
# Usage:
#   tones/tidal/render.sh                       # renders breach.tidal -> "TN-HUD Breach.ogg"
#   tones/tidal/render.sh tones/tidal/blackwall.tidal
#   tones/tidal/render.sh --all                 # renders breach, blackwall, netrunner, shard
#   OUT=... SECS=... TITLE=... tones/tidal/render.sh custom.tidal
#
# Needs (one-time): SuperCollider with the SuperDirt quark, GHC + cabal with the tidal library, ffmpeg.
#   brew install --cask supercollider
#   brew install ghcup && ghcup install ghc && ghcup install cabal && cabal update && cabal install --lib tidal
#   echo 'Quarks.install("SuperDirt", "v1.7.3"); 0.exit;' > /tmp/q.scd && sclang /tmp/q.scd
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"

if [[ "${1:-}" == "--all" ]]; then
    for f in breach blackwall netrunner shard; do
        "$0" "$here/$f.tidal"
    done
    exit 0
fi

pat="${1:-$here/breach.tidal}"
base="$(basename "$pat" .tidal)"

case "$base" in
    breach)    def_name="TN-HUD Breach";    def_secs="22.5";  def_ms="23500"; def_wait="55" ;;
    blackwall) def_name="TN-HUD Blackwall"; def_secs="24.83"; def_ms="25800"; def_wait="58" ;;
    netrunner) def_name="TN-HUD Netrunner"; def_secs="23.61"; def_ms="24600"; def_wait="56" ;;
    shard)     def_name="TN-HUD Shard";     def_secs="1.2";   def_ms="2000";  def_wait="12" ;;
    *)         def_name="TN-HUD $base";     def_secs="22.5";  def_ms="23500"; def_wait="55" ;;
esac

out="${OUT:-$here/../$def_name}"
secs="${SECS:-$def_secs}"
title="${TITLE:-$def_name}"
ms="${MS:-$def_ms}"
stop_wait="${STOP_WAIT:-$def_wait}"
fade_out_st="$(awk -v s="$secs" 'BEGIN { v = s - 0.012; if (v < 0) v = 0; printf "%.3f", v }')"
wav="$(mktemp -d)/${base}.wav"
SCLANG="${SCLANG:-/Applications/SuperCollider.app/Contents/MacOS/sclang}"

cat > "$here/.boot.scd" <<SC
s.options.numBuffers = 4096; s.options.memSize = 65536;
s.waitForBoot {
    ~dirt = SuperDirt(2, s);
    ~dirt.loadSoundFiles;
    ~dirt.loadSoundFiles("$here/samples/*");
    s.sync;
    ~dirt.start(57120, [0]);
    s.sync;
    s.record("$wav", numChannels: 2);
    "READY".postln;
    fork { ${stop_wait}.wait; s.stopRecording; 2.wait; "DONE".postln; s.quit; 1.wait; 0.exit };
};
SC
"$SCLANG" "$here/.boot.scd" > "$here/.sclang.log" 2>&1 &
scpid=$!
for i in $(seq 1 60); do grep -q READY "$here/.sclang.log" && break; sleep 1; done

export PATH="$HOME/.ghcup/bin:$HOME/.cabal/bin:$PATH"
ghci -v0 <<HS
:set -XOverloadedStrings
import Sound.Tidal.Context
import Control.Concurrent (threadDelay)
tidal <- startTidal (superdirtTarget {oLatency = 0.2, oAddress = "127.0.0.1", oPort = 57120}) (defaultConfig {cVerbose = False, cFrameTimespan = 1/20})
:{
let p = streamReplace tidal
    d1 = p 1
    hush = streamHush tidal
    once = streamOnce tidal
    setcps = once . cps
:}
streamResetCycles tidal
:script $pat
threadDelay ${ms}000
hush
threadDelay 2000000
HS

for i in $(seq 1 70); do grep -q DONE "$here/.sclang.log" && break; sleep 1; done
kill "$scpid" 2>/dev/null || true
sleep 1
# trim to exact loop length from first sound, 12 ms fades, mono, Opus
ffmpeg -y -loglevel error -i "$wav" -af "silenceremove=start_periods=1:start_threshold=-50dB,atrim=0:${secs},afade=t=in:d=0.012,afade=t=out:st=${fade_out_st}:d=0.012,loudnorm=I=-14:TP=-1" \
    -ac 1 -c:a libopus -b:a 128k -metadata title="$title" -metadata artist=TN-HUD "$out.ogg"
rm -f "$here/.boot.scd"
if [[ -d "$here/../../app/assets/tones" ]]; then
    cp "$out.ogg" "$here/../../app/assets/tones/"
fi
echo "$out.ogg"
