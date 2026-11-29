#!/usr/bin/env bash
# Render tones/tidal/breach.tidal to "TN-HUD Breach.ogg": boots SuperCollider with SuperDirt (recording to a
# file), plays the pattern with Tidal for 12 bars (22.5 s), stops, trims to one loop and encodes Opus.
#
# Needs (one-time): SuperCollider with the SuperDirt quark, GHC + cabal with the tidal library, ffmpeg.
#   brew install --cask supercollider
#   brew install ghcup && ghcup install ghc && ghcup install cabal && cabal update && cabal install --lib tidal
#   echo 'Quarks.install("SuperDirt", "v1.7.3"); 0.exit;' > /tmp/q.scd && sclang /tmp/q.scd
# Cello samples (optional but the point): VSCO-2 Community Edition (CC0), cello spiccato and sustain .wav files
# copied into tones/tidal/samples/cellospicc and tones/tidal/samples/cellosus, named so they sort low to high
# with one note per file; render.sh tells SuperDirt to treat them as pitched (note shifts the base note, C4).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
out="$here/../TN-HUD Breach"
wav="$(mktemp -d)/breach.wav"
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
};
SC
"$SCLANG" "$here/.boot.scd" > "$here/.sclang.log" 2>&1 &
scpid=$!
for i in $(seq 1 60); do grep -q READY "$here/.sclang.log" && break; sleep 1; done

ghci -v0 <<HS
:set -XOverloadedStrings
import Sound.Tidal.Context
tidal <- startTidal (superdirtTarget {oLatency = 0.2}) (defaultConfig {cVerbose = False})
let { p = streamReplace tidal ; d1 = p 1 ; hush = streamHush tidal ; setcps = asap . cps ; asap = once }
resetCycles tidal
:script $here/breach.tidal
import Control.Concurrent
threadDelay 23500000
hush
threadDelay 3000000
HS

kill "$scpid" 2>/dev/null || true
sleep 2
# one clean loop: 22.5 s from the first sound, 12 ms fades, mono, Opus
ffmpeg -y -loglevel error -i "$wav" -af "silenceremove=start_periods=1:start_threshold=-50dB,atrim=0:22.5,afade=t=in:d=0.012,afade=t=out:st=22.488:d=0.012,loudnorm=I=-14:TP=-1" \
    -ac 1 -c:a libopus -b:a 128k -metadata title="TN-HUD Breach" -metadata artist=TN-HUD "$out.ogg"
rm -f "$here/.boot.scd"
echo "$out.ogg"
