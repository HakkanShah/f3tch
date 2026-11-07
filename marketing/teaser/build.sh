#!/usr/bin/env bash
# Rebuilds the teaser from scratch. Needs node + playwright + ffmpeg.
#
# Frames are rendered by seeking a deterministic render(t) in scene.html and
# reading the canvas out per frame, rather than by screen-recording: a
# recording is at the mercy of whatever else the machine is doing, and a
# dropped frame in a 20 second cut is visible.
set -euo pipefail
cd "$(dirname "$0")"
node shoot.js

AUDIO=track_norm.wav
OUT=f3tch-teaser-1080p.mp4

if [ "${1:-}" = "--with-vo" ]; then
  : "${ELEVENLABS_API_KEY:?set ELEVENLABS_API_KEY first; never hard-code it}"
  echo "re-recording voiceover..." >&2
  ./record-vo.sh
  AUDIO=mix_vo.wav
  OUT=f3tch-teaser-1080p-vo.mp4
fi

ffmpeg -y -framerate 30 -i frames/%04d.jpg -i "$AUDIO" \
  -c:v libx264 -preset slow -crf 17 -pix_fmt yuv420p -movflags +faststart \
  -c:a aac -b:a 192k -shortest "$OUT"

# 9:16 for social. A 16:9 teaser for a phone app is mostly watched on a phone.
ffmpeg -y -i "$OUT" \
  -vf "scale=1080:-2,pad=1080:1920:0:(1920-ih)/2:color=black" \
  -c:v libx264 -preset slow -crf 18 -pix_fmt yuv420p -movflags +faststart \
  -c:a copy "${OUT%.mp4}-vertical.mp4"
