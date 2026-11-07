# f3tch teaser

Two cuts, both 20s:

- `vertical.html` — **1080x1920**, composed for 9:16. This is the one for
  Instagram and TikTok.
- `scene.html` — 1920x1080, composed for 16:9.

The vertical cut is not a crop of the landscape one. A letterboxed 16:9 film
wastes half a phone screen on black bars, and the overlay — the shot the
whole thing exists for — ends up too small to read. Everything is laid out
again for the taller frame.

## The overlay scene

Drawn to match what the app actually renders, from a device screenshot: the
real home screen blurred behind it, the gold-edged panel, the search pill,
the Quick actions row, gold section labels, real app icons and right-aligned
timestamps. It opens on the zero state, the query types in, and the results
replace it — which is the actual journey rather than a montage of states.

## Voiceover

Recorded with ElevenLabs, voice **Daniel** (`onwK4e9ZLuTAKqWW03F9`), model
`eleven_multilingual_v2`, stability 0.5, similarity 0.75, speaker boost on,
speed 0.95.

## The lines as recorded

| Start | Length | Line |
|-------|--------|------|
| 0.55 | 2.82s | "Everything you own is on this phone." |
| 7.00 | 4.02s | "Apps, files, people. Before you finish typing." |
| 11.60 | 3.24s | "Your device. Your Drive. Your mail." |
| 15.50 | 1.91s | "And it never leaves the phone." |
| 18.10 | 1.85s | "Fetch. One search." |

13.8s of speech in a 20s cut, with real gaps. Three things worth knowing if
you re-record it:

**"f3tch" is written "Fetch" for the engine.** Given the digit it reads
"eff-three-tee-see-aitch", which is not the brand name.

**A line was cut.** The first script had "One box, over anything." at 6.4s.
The overlay scene runs 6.0–11.3s and that line plus the next needed 6.1s of
the 5.3s available, so keeping both meant talking over the one shot that
actually shows the product. The panel now opens in silence.

**The first script ran 23s of speech into a 20s film.** Written copy reads
much faster in the head than it speaks. Budget roughly 2.5 words per second
and leave a third of the running time empty.

## How the audio is assembled

The score is ducked under the voice by a real sidechain compressor
(`sidechaincompress`, threshold 0.03, ratio 8, 15ms attack, 450ms release),
not a static volume cut — the bed only steps back while someone is actually
speaking, and comes back up in the gaps. Then `loudnorm` to −14 LUFS with a
−1 dBTP ceiling, the usual target for social.

To re-record and re-mux, put the lines in `vo/1.mp3` … `vo/6.mp3` and run
`./build.sh --with-vo`.

## Music licensing

The score is synthesised from scratch — sine tones and filtered noise through
ffmpeg, no samples, no library track — so there is nothing to clear and
nothing to attribute. A low A-minor drone, a swell into the logo, chord stabs,
and ticks keyed to the typing and the cards. If you swap in a licensed track,
keep the hits at 3.0s, 15.0s and 18.0s; the edit is cut to them.

## Credentials

Nothing in this directory contains an API key and nothing should. The build
script reads `ELEVENLABS_API_KEY` from the environment:

```sh
export ELEVENLABS_API_KEY=...   # never commit this
./build.sh --with-vo
```
