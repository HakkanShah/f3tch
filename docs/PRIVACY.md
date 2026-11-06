# Privacy and threat model

f3tch builds an index of nearly everything personal on a phone. That is the
product, and it is also the risk, so this document states plainly what is
collected, where it goes, and what an attacker gets in each scenario.

## What is stored, and where

| Data | Store | Encrypted | Lifetime |
|---|---|---|---|
| App / shortcut / action labels | AppSearch | at rest by the OS | until source disabled |
| File names, paths, sizes | AppSearch | at rest by the OS | until source disabled |
| Contact names, numbers, addresses | AppSearch | at rest by the OS | until source disabled |
| Call history (one row per correspondent) | AppSearch | at rest by the OS | until source disabled |
| In-app screen text | AppSearch | at rest by the OS | **24–72h TTL** |
| Drive file metadata | AppSearch | at rest by the OS | until disconnected |
| Gmail headers (+ optional preview) | AppSearch | at rest by the OS | until disconnected |
| OAuth access + refresh tokens | DataStore | **AES-GCM, Keystore key** | until disconnected |
| Sync cursors, counts, quota ledger | Room | at rest by the OS | until wiped |
| Interaction counts (what you opened) | Room | at rest by the OS | 180 days |
| Accessibility audit log | Room | at rest by the OS | 14 days |

"At rest by the OS" means Android's file-based encryption, which protects data
when the device is off or locked-after-boot, and nothing more.

**File contents and message bodies are never stored.** f3tch indexes names,
headers and metadata. The one exception is the Gmail preview snippet, which is
opt-in and labelled as such.

## What leaves the device

Nothing, except requests to Google's APIs for accounts the user connected.

There is no analytics SDK, no crash reporter, no telemetry, no remote config,
and no "anonymised usage statistics". The accessibility module has **no
network dependency in its module graph at all** — that is a structural
guarantee rather than a promise, and a dependency-rule test would catch a
regression.

The web fallback makes no request either: it is a local row that hands the
finished query to the user's chosen engine when they tap it. There is no
search-suggestion API forwarding keystrokes to a third party.

## In-app content indexing

This is the feature that needs the most justification, because an
accessibility service can read the contents of every window on the device.
f3tch uses it because Android offers no narrower API for "let me find that
message again", and gives back as much of that power as it can:

1. **Three independent switches** must all be on — the feature toggle, the
   source toggle, and at least one allowlisted package. A fresh install with
   the service enabled indexes nothing.
2. **Allowlist, not blocklist.** `AccessibilityServiceInfo.packageNames` is set
   to exactly the chosen packages, so Android does not dispatch events for any
   other app. Non-allowlisted apps are not filtered out in f3tch's process;
   they never reach it.
3. **Input is never read.** Editable and password subtrees are not entered at
   all, so text being typed is never visited. This is what separates the
   feature from a keylogger, and it is enforced at the node level before any
   text is extracted.
4. **Credential redaction.** Long digit runs (card and account numbers),
   verification codes in a verification context, and anything containing
   credential vocabulary are dropped. A residual-digit scrub runs on text that
   passes. See
   [`ContentRedactor`](../sources/src/main/kotlin/com/f3tch/sources/accessibility/ContentRedactor.kt)
   and its tests, which assert on the concrete strings that must not survive.
5. **Automatic expiry.** Every document carries a TTL from the battery profile
   (24–72 hours), enforced by AppSearch rather than by a sweeper being correct.
6. **No snippets in the overlay.** In-app documents are `CONFIDENTIAL`, so
   their text is never rendered in the floating panel — which can be visible
   over another app and in screenshots.
7. **An audit log.** Every pass records package, time, nodes visited,
   documents kept and fields dropped, shown verbatim in settings. The claims
   above are checkable rather than merely asserted.

### What this does *not* protect against

Stated honestly:

- An allowlisted app showing something sensitive that does not match any
  redaction rule will have it indexed for up to the TTL.
- A user who allowlists their banking app is choosing to index it. The default
  allowlist is empty and the screen says what the permission can do.
- The redactor is heuristic. It is tuned to over-redact (the tests include
  cases asserting it does *not* over-redact too far), but it is pattern
  matching, not comprehension.

## Attacker scenarios

**Lost device, locked, powered off.** File-based encryption applies. The
Keystore key is hardware-backed and non-exportable, so the OAuth tokens are
not recoverable from a disk image.

**Lost device, unlocked.** Everything indexed is readable, as it would be
through the apps it came from. f3tch adds aggregation, which is a real
increase in exposure: one search box reaching mail, files and messages at
once. This is the principal residual risk and the reason sources are opt-in
and individually wipeable.

**Malicious app on the device.** f3tch's AppSearch schema is created with
`setSchemaTypeDisplayedBySystem(false)` and is not shared with any package, so
the index is not readable by other apps or by system search. No content
provider is exported.

**Backup exfiltration.** Cloud backup and device-to-device transfer are
disabled for f3tch's data.

**Revoked Google access.** A failed refresh clears the stored credentials, and
disconnecting deletes the Drive and Gmail index along with the Keystore key.

## Permissions, and why each is requested

| Permission | Why | Declined behaviour |
|---|---|---|
| `SYSTEM_ALERT_WINDOW` | the bubble and panel | in-app search still works |
| `FOREGROUND_SERVICE_SPECIAL_USE` | keeps the overlay alive across apps | overlay unavailable |
| `QUERY_ALL_PACKAGES` | enumerating launchable apps *is* the feature | falls back to `<queries>` |
| `READ_CONTACTS` | contact search | source reports why it is idle |
| `READ_CALL_LOG` | call history search | source reports why it is idle |
| `READ_MEDIA_*` | file search | source reports why it is idle |
| `POST_NOTIFICATIONS` | the overlay's required ongoing notification | overlay cannot start |
| `INTERNET` | Drive and Gmail only | local sources unaffected |

Deliberately **not** requested: `REQUEST_INSTALL_PACKAGES`, `READ_SMS`,
`READ_PHONE_STATE`, any location permission, and write access to any provider.
f3tch is strictly read-only against every source.
