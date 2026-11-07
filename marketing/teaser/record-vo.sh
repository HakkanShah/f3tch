#!/usr/bin/env bash
# Re-records the voiceover and remixes it under the score.
# Needs ELEVENLABS_API_KEY in the environment. Never hard-code a key here.
set -euo pipefail
cd "$(dirname "$0")"
: "${ELEVENLABS_API_KEY:?set ELEVENLABS_API_KEY first}"
VOICE="${ELEVENLABS_VOICE:-onwK4e9ZLuTAKqWW03F9}"   # Daniel
mkdir -p vo

say() { # index text
  curl -sS -m 90 -o "vo/$1.mp3" -X POST \
    "https://api.elevenlabs.io/v1/text-to-speech/$VOICE" \
    -H "xi-api-key: $ELEVENLABS_API_KEY" -H "Content-Type: application/json" \
    -d "$(python3 -c "
import json,sys
print(json.dumps({'text':sys.argv[1],'model_id':'eleven_multilingual_v2',
 'voice_settings':{'stability':0.5,'similarity_boost':0.75,'style':0.0,
                   'use_speaker_boost':True,'speed':0.95}}))" "$2")"
}

# 'f3tch' is spelled 'Fetch': given the digit the engine says
# "eff-three-tee-see-aitch", which is not the brand name.
say 1 "Everything you own is on this phone."
say 3 "Apps, files, people. Before you finish typing."
say 4 "Your device. Your Drive. Your mail."
say 5 "And it never leaves the phone."
say 6 "Fetch. One search."

ffmpeg -y -loglevel error \
  -i vo/1.mp3 -i vo/3.mp3 -i vo/4.mp3 -i vo/5.mp3 -i vo/6.mp3 \
  -filter_complex "\
[0:a]aresample=48000,adelay=550|550[a];\
[1:a]aresample=48000,adelay=7000|7000[b];\
[2:a]aresample=48000,adelay=11600|11600[c];\
[3:a]aresample=48000,adelay=15500|15500[d];\
[4:a]aresample=48000,adelay=18100|18100[e];\
[a][b][c][d][e]amix=inputs=5:normalize=0:dropout_transition=0,\
highpass=f=90,atrim=0:20,asetpts=N/SR/TB,aformat=channel_layouts=stereo[o]" \
  -map "[o]" -ar 48000 -ac 2 vo_track.wav

# A real sidechain, not a static cut: the bed steps back only while someone
# is speaking and comes back up in the gaps.
ffmpeg -y -loglevel error -i track_norm.wav -i vo_track.wav \
  -filter_complex "\
[1:a]asplit=2[vo][sc];\
[0:a][sc]sidechaincompress=threshold=0.03:ratio=8:attack=15:release=450:makeup=1[duck];\
[duck]volume=0.80[bedlow];\
[bedlow][vo]amix=inputs=2:normalize=0,\
loudnorm=I=-14:TP=-1.0:LRA=11,alimiter=limit=0.97:level=disabled,\
atrim=0:20,asetpts=N/SR/TB[out]" \
  -map "[out]" -ar 48000 -ac 2 mix_vo.wav
