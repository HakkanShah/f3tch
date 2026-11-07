# f3tch — working agreements

## Commits
- **Never add `Co-Authored-By: Claude` or any Claude/AI attribution line** to commit
  messages or PR descriptions. Commits are authored by the repository owner.
- Conventional-commit style subjects (`feat:`, `fix:`, `perf:`, `refactor:`, `build:`,
  `docs:`). Imperative mood, no trailing period.
- Push phase by phase on the working branch; keep each commit independently buildable.
- Author identity is `HakkanShah <hakkanparbej@gmail.com>`, set in `.git/config`.
  Verify with `git log --format='%an <%ae>'` before pushing — a global git config of
  `Claude <noreply@anthropic.com>` will otherwise silently win.

## Deliverables
- After **every** functional change, build the APK and hand it over for testing.
  `./gradlew :app:assembleRelease` is the one to ship (R8 + resource shrinking, and it
  falls back to debug signing when `keystore.properties` is absent, so it installs).
- State what changed and what is testable in this build.

## Performance is a feature, not a pass at the end
- The overlay has a hard frame budget. Nothing blocking on the touch/keystroke path.
- No allocation in `onDraw`/measure, no `Dispatchers.*` called inline (inject them),
  immutable Compose inputs only, `key`-ed lazy lists.
- Every search is cancellable and cancelled on the next keystroke.
- Background work is WorkManager + content-URI triggers. No polling, no wakelocks.

## UI/UX
- **Liquid glass, done natively.** Real backdrop blur via
  `WindowManager.LayoutParams.FLAG_BLUR_BEHIND` / `setBlurBehindRadius` and
  `setBackgroundBlurRadius` (API 31+), with an honest opaque-scrim fallback below that
  and whenever the system reports blur unsupported or battery saver is on.
- **No decorative gradients.** No purple/blue "AI" washes, no glow, no neon. Colour
  comes from Material 3 dynamic colour (the user's wallpaper) over a neutral grey
  ramp, with exactly one accent.
- Depth comes from: a hairline border, a top-edge specular highlight, and real
  elevation shadows. Not from gradient fills.
- Motion: springs, not easing curves with made-up durations. Nothing bouncy.
- Type scale and spacing on a 4dp grid. Generous hit targets (48dp).
