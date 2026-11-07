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
ffmpeg -y -framerate 30 -i frames/%04d.jpg -i track_norm.wav \
  -c:v libx264 -preset slow -crf 17 -pix_fmt yuv420p -movflags +faststart \
  -c:a aac -b:a 192k -shortest f3tch-teaser-1080p.mp4
