# larpVIT campus corrections

[Chennai preview](https://larpvit-map.sirmedrid.workers.dev/) • [version manifest](https://larpvit-map.sirmedrid.workers.dev/maps/chennai/manifest.json)

The Android and desktop previews open the correction form in a browser using a selected map pin. Reports stay separate from VTOP. No user account or location permission is needed. Public map files are served as Worker assets. D1 holds reports and R2 holds private images. Nothing here edits the Vellore map.

## Review reports

On the original PC run `npm run review` from this directory. It launches the default browser with a 15-minute ES256 reviewer token. The page clears the URL fragment and keeps the token in memory. Use the page's Refresh button. Reloading the browser or letting the link expire requires another launch. Keep links and screenshots of the launching URL private.

Select Pending, Reviewing, Resolved or Dismissed. A change moves the report to that queue immediately. Opening the photo loads it only for the reviewer. A correction still needs a separate map edit, validation and deployment. The API rejects concurrent status changes if the previous state no longer matches.

Keep the ignored .dev.vars.reviewer private key backed up securely outside Git. It grants moderation rights. Only the public verification key goes to Cloudflare. To rotate, generate a new ES256 pair in a secure location, replace REVIEW_KEY with the public JWK string and replace the local private JWK. Never publish the private key or .dev.vars files. A clean checkout alone cannot open the queue.

## Build and test

Use Node 24 and npm ci. Run npm run build from this directory with the Android project present, then npm test. To verify the real Android parser, run the following from android with JDK 17.

    ./gradlew.bat :core:test --tests "*ChennaiPreviewTest"

For a local test database and bucket, run these commands from map-service.

    npx wrangler d1 migrations apply larpvit-reports --local
    npx wrangler dev --local --ip 127.0.0.1 --port 8792 --var LOCAL_TEST:yes
    node smoke-local.js

The last command runs in a separate terminal and creates a synthetic photo report. Local testing skips the challenge and reviewer check only on loopback with the explicit flag. Never proxy this port or deploy that flag.

## Deployment

Use the existing larpvit-map Worker, larpvit-reports database, larpvit-private-reports bucket and managed Turnstile widget. Keep bucket public access disabled. The first deployment used an ignored JSON secrets file with TURNSTILE_SITE, TURNSTILE_SECRET and REVIEW_KEY. Subsequent normal deployments preserve the existing secrets.

    npx wrangler d1 migrations apply larpvit-reports --remote
    npx wrangler deploy --dry-run
    npx wrangler deploy
    node smoke-live.js

Review changed screens at desktop and mobile widths before release. The live smoke test checks the anonymous denial, authenticated queue read, challenge rejection and hashes of all published map files. It submits no accepted reports.

## Privacy and limits

The browser sends the selected location and form fields only on submission. Turnstile and the hosting provider process network requests. The Worker rate limits by request IP at the edge (10 attempts per minute per location). The reports table contains no IP, student identity, VTOP credentials or live GPS. Limit descriptions to 1,000 characters. The browser re-encodes pictures as JPEG, then the Worker drops metadata segments and trailing data. The server accepts baseline JPEG under 1 MB and up to 2048 pixels per side. Reviewer images are untrusted and must remain private. Daily cleanup runs at 03:17 UTC for up to 500 reports older than 90 days. Monitor the queue, errors and R2 usage for backlog and costs.

## Map provenance

Source geometry © OpenStreetMap contributors, [ODbL 1.0](https://www.openstreetmap.org/copyright), extracted 14 December 2026 around way 336095563. source.geojson is the filtered starting data. The JSON uses WGS84. The GLB is in metres relative to 80.15643 E, 12.84303 N, with east along X, up along Y and south along Z. Elevations use 3.4 metres per level and provisional defaults for 14 missing counts. AB2 has approximate repeated panels inspired by the [official rear view](https://chennai.vit.ac.in/wp-content/uploads/2026/02/Ab2-Back.webp). No photographic textures are included. Ground truth is incomplete. There is no route graph.

For the next map release create a new version directory and update the manifest, map page and test paths together. Never silently replace published versioned geometry. The GLB is an earlier design draft. Both native builds use the newer VIT3 structures, which add approximate window bays, cladding and lighting. Three OSM nodes in v2 add the MGR statue, Main Gate 1 and faculty parking.



## Native preview builds

The Android map opens offline with version 1. Check for updates downloads the signed manifest and fetches changed files only. The local files must pass signature, SHA-256 and parser checks before the app switches the active version. If the network or validation fails, the existing map remains available. Vellore stays bundled. The standalone Android variant uses its own app ID, debug signing, blank schedule and one launcher entry. Use it for testing only.

From android with JDK 17 and an Android emulator available, run the following commands.

    ./gradlew.bat :app:assembleGithubDebug -PchennaiPreview
    ./gradlew.bat :app:connectedGithubDebugAndroidTest -PchennaiPreview
    ./gradlew.bat :core:test :app:testGithubDebugUnitTest :app:assemblePlayDebug

The desktop build copies the Android meshes and the four Vellore scenery batches at build time. The Windows preview has an isolated app ID and opens a campus switcher without loading a student account. Build it from desktop.

    node --test tests/*.test.cjs
    npm run tauri -- build --no-bundle --config src-tauri/map-preview.json

The standard desktop build uses the signed-in campus. Desktop updates still ship with desktop releases. The browser preview is 2D. The app and browser form send no personal VTOP fields.

## Publishing a native correction

Run npm run native to generate the Android base from immutable v2 and chennai-v3.js. Do not replace published files in place. Prepare corrections in the data generator, increment the integer version, and point the browser, review page and desktop packaging to the corresponding new dataset. Sign with the existing ignored .dev.vars.map-signing.pem, which must remain private and backed up. Do not run --init again with an existing installation. It expects a matching pinned signing.der public key in the app. Verify hashes, test the app offline and online, inspect both themes, then deploy the Worker and run smoke-live.js. A new signing key requires a new app build.

The active native release is v3. Both apps bundle it. It has 54 places and 29 building models. Reference for current hostel names, vendor locations and AB4 levels was [VITCosm](https://github.com/ultranova33/vit_chennai_osm_3D). The F Block and Amul footprints are reconstructed approximations. The new path is illustrative. Two peripheral residential roads are excluded. Use node export-glb.js output.glb for a model export. Its signed manifest is at /maps/chennai/native/manifest.json. The older /maps/chennai/manifest.json belongs to the separate GLB draft.
