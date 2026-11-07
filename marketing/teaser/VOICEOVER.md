# f3tch teaser — voiceover script

Timed to `f3tch-teaser-1080p.mp4` (20s, 30fps). **Not recorded**: this build
environment has no text-to-speech engine of any kind, so the video ships with
score and sound design only. The cut is written to work silent — every line
below is already on screen as type — so a voiceover is an addition, not a
dependency.

Read warm, unhurried, slightly low. Roughly 95 words per minute. Leave the
pauses; the picture is doing work in them.

| In | Out | Line |
|----|-----|------|
| 0.8 | 2.6 | "Everything you own is on this phone. Almost none of it is findable." |
| 3.4 | 5.6 | *(silence — let the mark land)* |
| 6.4 | 8.0 | "One box, over whatever you're doing." |
| 8.4 | 10.8 | "Apps. Files. People. Before you finish typing." |
| 11.6 | 14.2 | "It looks everywhere at once — your device, your Drive, your mail." |
| 15.2 | 17.6 | "And it never leaves the phone." |
| 18.4 | 19.8 | "f3tch. Everything on this device, one search." |

## If you want it spoken

Any of these will take the table above directly:

- **ElevenLabs** — "Adam" or "Daniel" at stability 45, similarity 75.
- **Play.ht**, **Azure Neural TTS** (`en-GB-RyanNeural`), **Google WaveNet**.
- Or record it yourself; at 20 seconds a phone mic in a quiet room with a
  duvet behind you is genuinely fine.

Drop the resulting `vo.wav` next to the video and mux:

```sh
ffmpeg -i f3tch-teaser-1080p.mp4 -i vo.wav \
  -filter_complex "[0:a]volume=0.45[bed];[bed][1:a]amix=inputs=2:normalize=0,\
loudnorm=I=-14:TP=-1.0" \
  -c:v copy -c:a aac -b:a 192k f3tch-teaser-vo.mp4
```

The `volume=0.45` ducks the score under the voice. Without it the bed and the
voice fight over the same low-mid range and both lose.

## Music licensing

The score is synthesised from scratch by `build.sh` — sine tones, filtered
noise, no samples and no library track — so there is nothing to clear and
nothing to attribute. It is deliberately plain: a low A-minor drone, a swell
into the logo, and ticks keyed to the typing and the cards. If you replace it
with a licensed track, keep the hits at 3.0s, 15.0s and 18.0s; the cut is
edited to them.

## Rebuilding

`./build.sh` regenerates frames and re-encodes. `track_norm.wav` is not in the
repository (it is a 4MB render of a deterministic synth chain); regenerate it
with the cue list in the project history, or substitute your own track.
