# Authore - Hakkan Parbej Shah 

# f3tch 

A system-wide search overlay for Android. One bubble, one search box, and
everything on the device behind it: apps, shortcuts, files, contacts, call
history, system settings, optionally the content of apps you choose, and
optionally Google Drive and Gmail — with a web search as the last resort.

**Status:** working, not finished. See [docs/ROADMAP.md](docs/ROADMAP.md) for
what is deliberately not built yet and what the next moves are.

---

## What it does

| Source | What is indexed | Permission | Delta sync |
|---|---|---|---|
| Installed apps | Label, package, camel-case splits, initials | none | on package broadcast |
| App shortcuts | Shortcut labels | *see note* | full rescan (cheap) |
| System actions | ~30 settings screens + synonyms | none | n/a (static) |
| Files | Name, path, type, size | media/storage | `MediaStore` generation |
| Contacts | Name, numbers, addresses | `READ_CONTACTS` | `CONTACT_LAST_UPDATED_TIMESTAMP` |
| Call history | One row per correspondent | `READ_CALL_LOG` | `DATE >` cursor |
| In-app content | On-screen text in apps you pick | accessibility | push, as you browse |
| Google Drive | File metadata only | OAuth | `changes.list` page token |
| Gmail | Subject, sender, date (+ optional preview) | OAuth | `history.list` historyId |
| Web | nothing — a hand-off row | none | n/a |

> **App shortcuts note:** `LauncherApps.getShortcuts` is only granted to the
> *active home app*. f3tch is not a launcher, so on most devices this source
> returns nothing and says so in settings rather than appearing broken.

## How the search feels instant

Three waves per keystroke, each shown as it lands:

1. **Instant (same frame).** Apps and system actions matched synchronously
   against pre-normalised terms held in RAM. No coroutine hop, no I/O.
2. **Local index (+40ms).** AppSearch over everything, re-ranked client-side.
3. **Remote (+260ms, ≥3 chars).** Anything needing the network.

The pipeline is a single `flatMapLatest`, so a new keystroke cancels every
in-flight phase of the previous one.

Latency is also bought at startup: the overlay service opens the AppSearch
session and loads the app list when it starts, and the panel window stays
attached (parked at 1×1) between uses so reopening reuses the live Compose
composition rather than recomposing.

## Ranking

Two stages, because neither alone is sufficient:

- **In the index** — an advanced ranking expression blends relevance, a static
  per-document prior (source weight + log recency decay, packed into
  AppSearch's integer document score at write time) and AppSearch's own usage
  counters. This decides *which page* f3tch reads, which matters because it
  only reads one or two.
- **Client-side** ([`Scorer`](core/index/src/main/kotlin/com/f3tch/core/index/ranking/Scorer.kt))
  — match-kind ordering (exact > prefix > word-prefix > substring > initials >
  subsequence > typo), per-user interaction frecency, and exactness bonuses.
  None of these can be expressed in the index.

Then [`ResultMerger`](core/search/src/main/kotlin/com/f3tch/core/search/ResultMerger.kt)
handles the set-level concerns: dedupe on *what tapping a result does*,
per-category caps so one chatty source cannot fill the panel, and the web row
pinned last whatever it scored.

## Liquid glass, done natively

The panel is genuinely translucent over the app underneath, using the
platform's own compositor blur (`FLAG_BLUR_BEHIND` + `blurBehindRadius`, API
31+). That costs f3tch nothing per frame.

Blur availability is *queried, not assumed* — API level, device support, and
battery saver all gate it, and it is re-queried through
`addCrossWindowBlurEnabledListener`. When blur is off the panel goes
near-opaque and raises its dim, because translucency without blur is just
unreadable text over someone else's content.

Depth comes from a hairline border, a 1px specular arc on the top edge, and a
real elevation shadow. There are no decorative gradients anywhere; the only
gradient in the codebase is confined to that 1px stroke.

## Size and startup

Measured on the release build, not estimated.

```
universal APK   15.3 MB
arm64-v8a        5.7 MB   <- what a modern phone installs
armeabi-v7a      4.5 MB
x86_64           5.9 MB   (emulators)
```

The interesting part is *where* the weight is:

| | uncompressed | in-APK |
|---|---|---|
| native libs | 13.01 MB | 13.01 MB |
| DEX (all code) | 3.90 MB | **1.93 MB** |
| resources + assets | 0.40 MB | 0.25 MB |

**85% of a universal APK is native code**, and almost all of it is
`libicing.so` — the search engine behind AppSearch's local storage — shipped
once per ABI. So the single biggest size win is ABI splitting, which takes the
arm64 APK from 15.3 MB to 5.7 MB without removing anything. For Play,
`bundleRelease` does the same thing server-side.

That 3.4 MB of Icing is the price of an **app-private** index.
`appsearch-platform-storage` would drop the native library entirely on API
31+ by using the system AppSearch service instead — but it moves the index
into a system-managed store, which is the wrong trade for an app whose whole
privacy position is that the index is app-private and wipeable. Local storage
is the deliberate choice.

The code itself is already tight: R8 repackages most classes to single-letter
names, and `material-icons-extended` — usually a size complaint — contributes
**zero retained classes** after shrinking.

### Startup

- **Baseline and startup profiles** are checked in
  (`app/src/main/baseline-prof.txt`), so the cold-start and overlay-open paths
  are AOT-compiled at install and laid out contiguously in the DEX. They are
  hand-authored; generating them from a Macrobenchmark run is roadmap item 1.1
  and would be strictly better.
- **Nothing blocking in `Application.onCreate`.** Scheduling work needs a
  preference read, so it is dispatched rather than run inline.
- **The network and auth graph is off the startup path.** `SourceRegistry` has
  to hold instances of every source, so Dagger was constructing an
  `OkHttpClient` — and with it the interceptor chain, the OAuth manager, the
  token store and an Android Keystore handle — simply because the app was
  opened. `GoogleApi` now takes a `dagger.Lazy<OkHttpClient>`, so none of it
  is built until a cloud sync runs.
- **Compose stability is verified, not assumed.** Build with
  `-PcomposeMetrics` to regenerate the compiler reports. Every composable on
  the search path is skippable, and the only remaining unstable parameter is
  `ImageBitmap?`, which is a framework type. `SearchResults`, `ResultSection`
  and `SearchResult` use `ImmutableList` rather than `List` so stability is
  provable instead of promised — `List` is unstable to Compose because the
  runtime cannot prove the instance is not an `ArrayList` someone still holds.

## Battery

- Contacts, call log and media are **content-URI triggered** with a 30s settle
  delay — nothing wakes up on a day nothing changed, and importing 200
  contacts fires one sync rather than 200.
- Periodic work is the reconciliation floor (deletions, missed broadcasts),
  not the mechanism. Four hours on the default profile.
- Every interval and constraint derives from a **user-visible battery
  profile** (Responsive / Balanced / Frugal). Nothing is hard-coded, so "why
  is this using battery" has an answer the user can act on.
- The accessibility service is throttled three ways, cheapest first: the
  framework's own `notificationTimeout`, a per-package cooldown, and a
  screen-off/locked gate — and Android is told to send events for allowlisted
  packages only, so non-allowlisted apps never reach the process.
- AppSearch is flushed once per sync pass and only when something changed. An
  fsync for nothing is pure battery cost.
- A per-host circuit breaker stops retrying a dead API, which is a battery
  measure as much as a politeness one.

## API rate limits

Four layers, because each catches what the others miss:

1. **Self-imposed token buckets** per host, well under Google's documented
   ceilings — quotas are per *project*, so a few heavy users would otherwise
   exhaust them for everyone.
2. **A persistent daily budget** in Room. A bug that retries once a second
   stays inside a 2/s limit while making 86,400 calls; the budget bounds that.
3. **Server override.** A 429, or a 403 whose body says `rateLimitExceeded`,
   drains the bucket for the `Retry-After` the server asked for.
4. **Circuit breaker** per host, with a single half-open probe.

Plus the things that reduce calls rather than throttling them: `fields` masks
on every request (roughly an order of magnitude less data), delta cursors, and
bounded initial windows (180 days of mail, 5,000 Drive files).

## Privacy

The design position: f3tch holds an index of nearly everything personal on the
device, so the only defensible architecture is one where that index never
leaves it and is trivial to destroy.

- **Nothing is uploaded.** There is no analytics SDK, no crash reporter, no
  telemetry endpoint. The only outbound requests are to Google's APIs for the
  accounts the user connected.
- **Index wiped per source.** Each source owns an AppSearch namespace, so
  "switch this off" is a single cheap call that actually deletes the data
  rather than hiding it. Disconnecting Google deletes the Drive and Gmail
  index.
- **Gmail defaults to `gmail.metadata`**, under which Google refuses to return
  message bodies at all. Indexing previews needs `gmail.readonly` and is an
  explicit, labelled opt-in.
- **Drive is `drive.metadata.readonly`.** File contents are never downloaded.
- **OAuth tokens** are AES-GCM encrypted with a hardware-backed Android
  Keystore key; disconnecting deletes the key, so any copy of the preferences
  file taken while connected becomes undecryptable.
- **Backup and device transfer are disabled** for f3tch's data. It is all
  re-derivable, and copying it would move indexed personal content off the
  device it was encrypted on.
- **In-app indexing** has its own [threat model](docs/PRIVACY.md).

## Architecture

15 Gradle modules, wired by convention plugins in `build-logic/`.

```
:app ──────────────── Application, MainActivity, nav, DI wiring
:feature:overlay ──── bubble, glass panel, QS tile, foreground service
:feature:search ───── SearchController, SearchSurface, result launching
:feature:settings ──── account connect, in-app indexing disclosure + audit
:core:search ──────── staged pipeline, merging, zero state
:sources ──────────── apps, shortcuts, actions, files, contacts, calls,
                      accessibility, Drive, Gmail, web
:sync ─────────────── WorkManager workers, scheduling, sync policy
:core:index ───────── AppSearch schema, GenericDocument mapping, ranking
:core:auth ────────── AppAuth OAuth, Keystore-encrypted token store
:core:network ─────── OkHttp chain: auth, quota, rate limit, circuit breaker
:core:database ────── Room: cursors, interactions, quota ledger, audit log
:core:datastore ───── settings
:core:designsystem ── theme, glass surfaces, components, icon loading
:core:common ──────── normalisation, fuzzy matching, token bucket, backoff
:core:model ───────── domain types
```

Two decisions worth knowing before reading the code:

- **One AppSearch document type**, written through `GenericDocument` rather
  than `@Document` classes. Keeps the build pure-KSP (the AppSearch processor
  is javac-only and would force kapt), lets one `SearchSpec` span every source,
  and keeps the ranking-relevant knobs under direct control. The cost is a
  hand-written mapping layer.
- **AGP 9 ships built-in Kotlin support**, so `org.jetbrains.kotlin.android`
  must never be applied; `CommonExtension` is also no longer generic. Both
  surprises are documented in `build-logic/`.

## Build

```bash
# Debug
./gradlew :app:assembleDebug

# Release: R8 + resource shrinking. Falls back to debug signing when
# keystore.properties is absent, so the optimised build is still installable.
./gradlew :app:assembleRelease

# Tests
./gradlew testDebugUnitTest
```

Toolchain: Gradle 9.6, AGP 9.5.1, Kotlin 2.3.21 (AGP's bundled version), KSP
2.3.13, Hilt 2.60.1, compileSdk 37, targetSdk 36, minSdk 26.

Google OAuth needs a client id — see [docs/SETUP.md](docs/SETUP.md). Without
one the app builds and every local source works; the cloud sources say they
need configuring.

## Licence

Not yet chosen. 


