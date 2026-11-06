# Where f3tch should go next

Ordered by value per unit of work, with the reasoning. Everything in tier 1 is
something I would do before calling the app finished; tier 4 is where the
interesting but speculative ideas live.

**First, the honest gaps.** The code builds, the 111 unit tests pass, and the
release APK installs — but nothing here has been run on a physical device or
emulator yet. The latency numbers in the README are *reasoned from where the
work happens*, not measured. Item 1.1 exists because that distinction matters.

---

## Tier 1 — before this is finishable

### 1.1 Measure the thing the whole design is about
**Why:** every performance claim f3tch makes is currently an argument. A
`:benchmark` module with Macrobenchmark would turn three of them into numbers:
overlay-open to first frame, keystroke to first row rendered, and frame
timing while the bubble is dragged. Without it, a regression in the staged
pipeline is invisible until someone notices the box feels slow.

**Effort:** a day. Needs a managed device (`gradle managedDevices`) or a
connected phone.

**Do specifically:** `StartupTimingMetric` for the trampoline path,
`FrameTimingMetric` over a scripted type-and-scroll, and a custom
`TraceSectionMetric` around a `beginSection("f3tch.search.phase1")` added to
each wave of the pipeline. Assert on P90, not the mean — jank lives in the tail.

### 1.2 Baseline and startup profiles
**Why:** this is the single largest free latency win available, typically
20–30% off first frame, and f3tch's cold path (service start → AppSearch
session → first composition) is exactly the shape that benefits. The
`profileinstaller` dependency is already in place; the profile is not.

**Effort:** half a day once 1.1 exists, since the generator reuses the same
macrobenchmark harness.

### 1.3 `FLAG_SECURE` on the panel — *now implemented, see note*
**Why:** the overlay renders Gmail subjects and in-app text on top of whatever
app the user is in. Any screenshot, screen recording or screen-share captures
it. This is the one privacy hole that a user cannot reason about, because the
leak happens outside f3tch.

**Status:** implemented as an on-by-default setting. Left here because the
*reasoning* belongs in the roadmap even though the fix landed.

### 1.4 Accessibility of f3tch itself
**Why:** f3tch uses the accessibility API and is not itself well tested with
TalkBack, which is an uncomfortable asymmetry. The result list needs proper
`contentDescription`s that read as a row rather than as a title and a subtitle,
live-region announcements when a wave of results lands (otherwise a screen
reader user never learns the list changed), and a layout that survives the
largest font scale.

**Effort:** a day, and it will find real bugs in the compact overlay layout.

### 1.5 Respect reduced-motion
**Why:** `Settings.Global.ANIMATOR_DURATION_SCALE` at 0 means the user has
asked for no animation, usually for vestibular reasons. The springs currently
ignore it. Read it once and collapse to instant transitions.

**Effort:** an hour.

### 1.6 Work profile support
**Why:** `LauncherApps.getActivityList` is already called with
`Process.myUserHandle()`, which silently excludes work-profile apps. On a
managed device that is a large fraction of what the user wants to find, and
the omission looks like a bug rather than a limitation.

**Effort:** half a day. Enumerate `UserManager.getUserProfiles()`, carry the
`UserHandle` through `LaunchAction.LaunchApp` (the field is already there), and
badge the icon.

---

## Tier 2 — the features that would make people prefer it

### 2.1 Per-prefix learning
**Why:** the highest-value ranking signal in a launcher is not relevance, it
is *what this user picks after typing this prefix*. Two taps of "ch" → Chrome
should pin Chrome to the top of "ch" forever, even though "Chase" scores
higher textually. The `InteractionEntity` table already exists; this needs a
`(prefix, resultKey) → count` table and a term in `Scorer`.

**The trap to avoid:** storing full queries turns the ranking table into a
searchable history of everything the user has ever looked for. Store only
prefixes up to ~4 characters, which captures the muscle-memory case without
retaining intent.

**Effort:** two days including the eviction policy.

### 2.2 Semantic search over the index
**Why:** the gap between "what the file is called" and "what the file is
about" is where every on-device search feels dumb. `tenancy_agreement_v3.pdf`
should be findable by "lease". AppSearch 1.1 already supports this —
`SCHEMA_EMBEDDING_PROPERTY_CONFIG`, `EmbeddingVector`, and embedding search in
`SearchSpec` are in the dependency f3tch already ships.

**What is missing:** an on-device embedding model. MediaPipe's text embedder
(~30MB) works everywhere; Gemini Nano via ML Kit GenAI is free on supported
devices but covers a fraction of the install base. Likely answer: optional
download, embeddings computed in the maintenance worker while charging, with
hybrid retrieval (keyword OR embedding, then merge) so it degrades to today's
behaviour when absent.

**Effort:** a week. The highest-ceiling item on this list.

### 2.3 Calendar
**Why:** cheap, high value, and conspicuously missing. `CalendarContract` is a
ContentResolver source like contacts, supports a timestamp delta, and "what
was that meeting called" is a thing people search constantly.

**Effort:** half a day. Mostly a copy of `ContactsSource`'s shape.

### 2.4 Any `DocumentsProvider`, via SAF
**Why:** this is the cleverest available move for cloud coverage. Dropbox,
OneDrive, Box, Proton Drive and Nextcloud all ship `DocumentsProvider`s.
Indexing a user-granted tree through `DocumentsContract` gets all of them with
**no OAuth, no API keys, no per-service connector and no rate limits** — the
user picks a folder once with `ACTION_OPEN_DOCUMENT_TREE` and the permission
persists.

**Effort:** two days. Worth more than any single additional first-party
connector.

### 2.5 Inline answers
**Why:** a launcher search box is where people type "47*1.2" and "32 c to f".
Answering inline, locally, with a copy action, is a small amount of code for a
disproportionate amount of perceived intelligence. Unit conversion, currency
(cached rates), arithmetic, timezone arithmetic.

**Effort:** two days. No network required except currency.

### 2.6 Invocation that is not a bubble
**Why:** a persistent floating bubble is divisive, and it is the thing most
likely to make someone uninstall. Alternatives, all additive:
- register as the **digital assistant** so long-press-home / the gesture opens
  f3tch (the manifest already has the `ASSIST` filter; the role is not claimed);
- an **edge swipe** from the screen side, which needs a 1dp-wide invisible
  overlay strip rather than a visible bubble;
- a **home-screen widget** that opens the panel directly.

**Effort:** a day each, independently shippable.

---

## Tier 3 — robustness and trust

### 3.1 Dependency-rule tests
**Why:** `docs/PRIVACY.md` claims the accessibility module has no network
dependency "structurally". That should be a failing test, not a sentence. A
small Gradle verification task walking the resolved configuration and
asserting `:sources`' accessibility package cannot reach OkHttp would make the
claim enforceable.

### 3.2 Screenshot tests for the glass surfaces
**Why:** the glass look is drawn by hand in a `drawWithCache` block, across
light/dark and blurred/solid variants. That is four states per surface, none
of which any current test covers, and a one-character change to an alpha is
invisible in review. Roborazzi runs on the JVM, so it fits the existing
test setup.

### 3.3 Instrumented tests for the parts the JVM cannot reach
**Why:** the AppSearch round trip (schema creation, put, query, ranking
expression validity) and the Room migration path are both currently unverified.
The ranking expression in particular is a *string* evaluated by the index —
a typo in it fails at runtime, on device, silently falling back.

### 3.4 Index corruption recovery
**Why:** AppSearch can fail to open, and the current code treats that as a
hard failure. Since every document is re-derivable, the right behaviour is to
delete the database directory and re-index, with a one-line note in settings.

### 3.5 Multi-account Google
**Why:** work and personal accounts are the normal case for the people who
would most want Drive and Gmail search. The token store currently holds one
credential; it needs to be keyed by account, and results need an account badge.

---

## Tier 4 — speculative, and the ones I would not do

### 4.1 SMS and RCS indexing
Technically easy (`Telephony.Sms`), and genuinely useful. But `READ_SMS` is a
Play Console restricted permission granted almost exclusively to default SMS
handlers, and an app that requests it without qualifying gets removed. Viable
only as a sideloaded/F-Droid build, which is a product decision rather than an
engineering one.

### 4.2 Deep links into third-party app screens
`LaunchAction.ReopenInApp` currently opens the app and copies the matched text
to the clipboard, which is honest but unsatisfying. Doing better means either
per-app URI knowledge (unmaintainable across app updates) or replaying the
accessibility node path that was originally observed (extremely fragile, and
it would mean storing a path into another app's UI). Leaving it honest is
probably correct.

### 4.3 OCR over screenshots
Every screenshot is a searchable document, and ML Kit's on-device text
recognition is free. Tempting, and it is also a large new category of
sensitive content indexed by default-looking behaviour. If built: opt-in, its
own namespace, its own TTL, and the same redaction pipeline as in-app content.

### 4.4 Cross-device search
A "search my other phone" feature is a natural extension and the exact moment
f3tch would stop being an app whose index never leaves the device. Not worth
the architectural concession.

---

## Shipping blockers, for whoever takes this to Play

These are policy, not code, and each has bitten real apps:

1. **`QUERY_ALL_PACKAGES`** needs a declared permission use. "App discovery /
   launcher" is an accepted one, but the declaration has to be filed.
2. **Accessibility API use** requires a prominent in-app disclosure *and* a
   demonstration video, and Play rejects accessibility services used for
   anything they consider outside accessibility. f3tch's use is a legitimate
   borderline case and should expect scrutiny; `docs/PRIVACY.md` is written
   partly to be that disclosure.
3. **`FOREGROUND_SERVICE_SPECIAL_USE`** requires a justification in the Play
   Console that matches the manifest `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` string.
4. **Google API verification.** `gmail.readonly` is a *restricted* scope
   requiring a security assessment (annual, and expensive).
   `gmail.metadata` and `drive.metadata.readonly` are *sensitive* scopes
   requiring verification but not an assessment — which is a second, practical
   reason the metadata default is the right one.
5. **Data safety form.** "No data collected, no data shared" is accurate and
   unusual; it is worth stating precisely.
