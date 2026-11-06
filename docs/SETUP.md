# Setup

f3tch builds and runs with no configuration. Every on-device source works out
of the box. Only Google Drive and Gmail need a one-off OAuth setup, because
they need a client id tied to *your* signing certificate — there is no way to
ship a working one in the repository.

## 1. SDK location

```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties
```

## 2. Google OAuth client id (only for Drive / Gmail)

1. Create a project at <https://console.cloud.google.com/>.
2. Enable the **Google Drive API** and the **Gmail API**.
3. Configure the OAuth consent screen. While it is in *Testing*, add your own
   account under **Test users** — an unverified app can only be used by users
   on that list.
4. Create credentials → **OAuth client ID** → **Android**, with:
   - Package name: `com.f3tch` (or `com.f3tch.debug` for a debug build —
     the debug build type appends `.debug`, so a client id for `com.f3tch`
     will **not** work with it)
   - SHA-1 of the signing certificate:
     ```bash
     # debug
     keytool -list -v -alias androiddebugkey \
       -keystore ~/.android/debug.keystore -storepass android -keypass android \
       | grep SHA1
     ```
5. Put the client id in an untracked `secrets.properties` at the repo root:
   ```properties
   GOOGLE_OAUTH_CLIENT_ID=000000000000-xxxxxxxxxxxxxxxx.apps.googleusercontent.com
   ```

The build derives the redirect scheme from the client id
(`com.googleusercontent.apps.<number>`), which is what Google's installed-app
flow expects. `CI` can supply the same value as a `GOOGLE_OAUTH_CLIENT_ID`
environment variable instead.

### Scopes requested

f3tch uses incremental authorisation: it asks only for what the sources you
switched on actually need.

| Source | Scope | Why that one |
|---|---|---|
| Drive | `drive.metadata.readonly` | Names and types only. File contents are never downloaded. |
| Gmail (default) | `gmail.metadata` | Google will not return message bodies under this scope at all. |
| Gmail (previews on) | `gmail.readonly` | Needed to read the server-side snippet. Opt-in. |
| — | `userinfo.email` | To show which account is connected. |

There is **no client secret**. f3tch is a public client: anything shipped in
the APK is extractable, so a secret would be theatre. PKCE is what binds the
authorisation code to the app instance.

## 3. Release signing (optional)

Without `keystore.properties`, release builds are signed with the debug key so
the R8-optimised build is still installable for testing. To sign properly:

```properties
# keystore.properties — untracked
storeFile=/absolute/path/to/upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

## 4. Turning things on, on-device

Three permissions cannot be requested with a dialog and have to be granted in
Settings. f3tch links to each from the relevant screen:

| What | Where | Needed for |
|---|---|---|
| Display over other apps | Settings → Apps → f3tch | the bubble and panel |
| Accessibility → f3tch | Settings → Accessibility | in-app content indexing |
| Notifications | prompted on first launch (API 33+) | the overlay's ongoing notification |

Everything else (contacts, call log, media) is a normal runtime permission,
requested when you switch that source on.

## Verifying a release build

```bash
./gradlew :app:assembleRelease
$ANDROID_HOME/build-tools/37.0.0/apksigner verify --print-certs \
  app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

A debug-signed release build reports `CN=Android Debug`. That is expected when
no keystore is configured, and such a build must not be distributed.
