# larpVIT for Android

Kotlin + Jetpack Compose, min SDK 26.

## Modules

| Module | What's in it |
|---|---|
| `core/` | Plain JVM, no Android: `VtopClient` (login, session reuse, downloads, the guard, per-stage timings), `CaptchaSolver`, Jsoup `Parsers`, `Feeds` (home page feeds and records) and `CoursePages` (materials, upload pages), `search/Fuzzy`, `scan/` (page finding, filters, a JPEG-only PDF writer), `SlotTimes`. `./gradlew :core:test` runs on a laptop. |
| `design/` | Riso components: ink pairs, `Overprint`, `Halftone`, `InkButton`, `InkCard`, `Seal` (the app mark), `Grain`, motion, and `Printing` (list entrances, the first-sync sheet, the pull drum, loading plates, haptics). Fonts and licences in [`design/FONTS.md`](design/FONTS.md). |
| `app/` | `data/`: `Repo` (sign-in, sync, sign-out), `Vault` (Keystore AES-256-GCM), `Snapshot` and `HomeFeeds` (encrypted cache), `CampusStore`, `MaterialsStore`, `FileStore` (downloads), `Uploads`, `Schedule` (week, now/next, the 75% maths). `ui/`: sign-in, the four tabs, screens above them (`Nav`, shared-element transitions), the account sheet. |

## Writes

The guard in `VtopClient` blocks every write endpoint unless the request carries a
`WritePermit`, and only the consent-taking methods (`openUpload`, `upload`,
`submitUploadOtp`, `applyLeave`, each needing a `UserConsent` from a confirm button)
make one. Background sync never has one. Payments, password changes and registration
are blocked whatever the permit. `WriteFlowTest` checks this against a mock VTOP.

## Build and install

Needs JDK 17 and the Android SDK (platform 36). Create `local.properties` with
`sdk.dir=...` on a new machine.

There are two builds. `github` is the APK on GitHub releases: it updates itself and may
ask to run unrestricted in the background. `play` is the Google Play one: Play does the
updates, it asks for nothing Play restricts, and its sign-in screen has "Look around
with sample data" for Play's reviewers. Their differences live in `app/src/github` and
`app/src/play`.

```bash
./gradlew assembleGithubDebug
```

```bash
adb install -r app/build/outputs/apk/github/debug/app-github-debug.apk
```

The sample data is made up and nothing in it talks to VTOP: a pretend VTOP answers inside
the app (`DemoVtop`). On an emulator, `adb shell run-as me.larpvit.app.dev touch files/demo`
and restart the app turns it on in any build; signing out turns it off.

To sign in, the build needs the captcha model and the slot table in
`core/src/main/resources/me/larpvit/vtop/` (both gitignored); see
[`../docs/05-captcha-solver.md`](../docs/05-captcha-solver.md).

## Tests

```bash
./gradlew :core:test :app:testGithubDebugUnitTest
```

Login flow against a scripted mock VTOP, the parsers against fixtures, the
attendance rule exhaustively, and (when the model is present) bit-for-bit parity
between the Kotlin and Python captcha solvers.

## How the riso pieces map to Compose

| Web | Compose |
|---|---|
| `mix-blend-mode: multiply` | `graphicsLayer { blendMode = BlendMode.Multiply }`, or `BlendMode.Multiply` in draw calls |
| Halftone text | `TextStyle(brush = ShaderBrush(ImageShader(dotTile, Repeated, Repeated)))` |
| Register animation | `Animatable<DpOffset>` springing into place (`RisoMotion.register()`) |
| Paper grain | A seeded noise tile drawn over the root at 20% alpha, multiply |
| `prefers-reduced-motion` | `rememberMotionEnabled()` reads the system animator scale |
