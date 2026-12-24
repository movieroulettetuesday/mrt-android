# MRT Android: environment, commands, decisions

_Box: Debian 13 (trixie) x86_64, 8 vCPU, 16 GB RAM. All Android tooling, builds, emulator, keystore and checkouts stay on this box. Nothing goes to Matthew's Mac or any other registered machine._

## Paths
| What | Where |
|---|---|
| Workspace | `/workspace/mrt-android/` (PARITY.md, backend-options.md, NOTES.md, the canonical copies) |
| iOS reference (read-only clone, `main` @ `b673df1`; `origin/fix/notification-tap-main-thread` @ `78d72a7` = iOS 1.0.1, fetched only) | `/workspace/mrt-android/ios-ref`. Never commit to it, never push from it; only `git fetch`. |
| Android repo (local clone) | `/workspace/mrt-android/repo` → https://github.com/movieroulettetuesday/mrt-android (**public**) |
| JDK 17 (Temurin 17.0.21+9 since the Oct 23 reinstall) | `/opt/jdk17` (`JAVA_HOME`) |
| JDK 21 for Robolectric tests | Gradle toolchain, auto-provisioned (foojay) into `~/.gradle/jdks` (Temurin 21.0.12.1) |
| Android SDK | `ANDROID_HOME=/opt/android-sdk` (owned by box) |
| Gradle (used only to create the wrapper) | `/opt/gradle-9.8.2`. Builds use `./gradlew` (wrapper 9.8.2). |
| AVDs | `~/.android/avd/mrt-api36`, `mrt-api37` (unusable, see KVM) |

**After a box restore** (it can wipe `/opt`): run `/workspace/mrt-android/scripts/install-toolchain.sh` (box-only, outside the repo, idempotent). It installs the latest Temurin 17 (checksum-verified) at `/opt/jdk17` and the cmdline-tools + the SDK packages below at `/opt/android-sdk`, and accepts licenses. Emulator and system images are skipped unless `--with-emulator` (KVM is broken here); `/opt/gradle-9.8.2` only with `--with-gradle` (the wrapper is enough for builds). The Gradle JDK 21 for Robolectric lives in `~/.gradle/jdks` and survives restores. `scripts/test-counts.sh` sums the JUnit XML (passed/failed/skipped). Last run Oct 23, 2026: Temurin 17.0.21+9, cmdline-tools 23.0.0, platform-tools 37.0.1, platforms 36 + 37.0, build-tools 36.0.0/36.1.0/37.0.0; emulator, system images, AVDs and `/opt/gradle-9.8.2` not restored.

SDK packages: cmdline-tools 23.0.0 (latest), platform-tools 37.0.1, platforms android-36 (compile/target) and android-37.0, build-tools 36.0.0 / 36.1.0 / 37.0.0, emulator 37.2.12, system images android-36 and android-37.0 google_apis x86_64.

## Toolchain versions (gradle/libs.versions.toml)
AGP 9.4.1 (built-in Kotlin), Kotlin 2.4.21, Compose BOM 2026.06.01 (Compose UI 1.11.4, Material3 1.4.0), activity-compose 1.13.0, navigation-compose 2.9.8, lifecycle 2.10.0, core-ktx 1.18.0, kotlinx-serialization 1.12.0, coroutines 1.11.0, JUnit 4.13.2, Robolectric 4.17 (SDK 36), androidx.test core 1.7.0 / ext-junit 1.3.0.
**Why some versions aren't the newest:** Compose 1.12+, navigation 2.10+, lifecycle 2.11+ and core 1.19+ all require compileSdk 37. Matthew set compileSdk/targetSdk to **36**, so they are pinned one step back (commented in the catalog). Bump all of them together when moving to compileSdk 37.

## KVM / emulator result
- `/dev/kvm` exists (`crw-rw---- root:103`); user `box` isn't in group 103. Without changing any system config, access works with `sudo setpriv --groups=1000,998,103 …`, and `emulator -accel-check` says "KVM (version 12) is installed and usable".
- **Actually running a VM fails:** the API 37 and API 36 AVDs both hung with 0 CPU time after "Starting QEMU main loop". A direct `KVM_CREATE_VCPU` ioctl test segfaulted, and the host kernel logged `kernel BUG at arch/x86/kvm/x86.c:702` / `kvm_spurious_fault` (four oopses in total). Nested virtualization on this box is broken. **Do not retry the emulator here.**
- Plan: Robolectric for unit and Compose UI tests (including a native-graphics screenshot test). Device testing needs a real phone, a working-KVM host, or Firebase Test Lab / Play pre-launch reports later.

## Commands
```sh
cd /workspace/mrt-android/repo
export JAVA_HOME=/opt/jdk17 ANDROID_HOME=/opt/android-sdk
./gradlew testDebugUnitTest lintDebug assembleDebug        # the gate for every merge
./gradlew assembleRelease / bundleRelease                  # unsigned unless the MRT_UPLOAD_* env vars are set
scripts/scan-secrets.sh                                    # working tree; the pre-push hook also scans the pushed range
scripts/test-scan-secrets.sh                               # scanner self-test (12 cases)
scripts/sync-bundled-catalog.sh                            # refresh assets/movies.json from the iOS repo
scripts/sync-docs.sh                                       # copy the canonical docs from /workspace/mrt-android into the repo
```
Reports: `app/build/reports/lint-results-debug.txt`, `app/build/reports/tests/testDebugUnitTest/`, screenshot `app/build/outputs/screenshots/roulette-wheel.png`.

## Workflow
Branch per change (`setup/…`, `feature/…`, `fix/…`) → gate (tests + lint 0 errors + assemble) → `git merge --ff-only` into main → push (the pre-push hook runs the secret scan) → delete the branch. Repo-local git identity: `movieroulettetuesday` / `342172652+movieroulettetuesday@users.noreply.github.com`. `core.hooksPath=.githooks` (set by `scripts/install-hooks.sh`).

## Decisions
- **Package / applicationId `com.movieroulettetuesday.app`.** It is the same as the iOS bundle id (`com.movieroulettetuesday.app`) and the CloudKit/App Group naming, and it is permanent on Play. The Kotlin namespace is the same.
- **Versioning:** `versionName` is semantic MAJOR.MINOR.PATCH (starts at 1.0.0). `versionCode` is an integer, +1 for every build uploaded to Play, never reused (starts at 1; Play max is 2,100,000,000). The catalog cache is keyed by versionCode, like iOS uses CFBundleVersion.
- minSdk 26, targetSdk 36, compileSdk 37.1 (needed by Compose BOM 2026.11.01 / Material3 1.5.0).
- The single activity is Compose; tabs match iOS (Roulette, Episodes, Movies, Stats). The tab icon avoids dice (Matthew asked iOS to drop dice imagery).
- The manifest removes `com.google.android.gms.permission.AD_ID` (`tools:node="remove"`; verified absent in merged debug and release manifests). `usesCleartextTraffic=false` plus a network security config with cleartext off. Backups are off (`allowBackup=false`).
- Release signing comes only from `MRT_UPLOAD_KEYSTORE`, `MRT_UPLOAD_KEYSTORE_PASSWORD`, `MRT_UPLOAD_KEY_ALIAS` and `MRT_UPLOAD_KEY_PASSWORD`. When any is missing, the release build is unsigned (logged). Upload key lives at `/home/box/mrt-secrets/play-upload/` (outside git); passwords in env. **Backup plan still TBD** — tracked on the go-live checklist.
- The repo is public. Never commit keystores, passwords, `local.properties`, `google-services.json` or `.env`; both `.gitignore` and the scanner enforce this.
- Robolectric runs SDK 36 on JDK 21 (an Android 15+ runtime requirement) with `--add-exports java.base/jdk.internal.access`. The app itself compiles for Java 17.
- Under Robolectric the app is offline and bundled-only (`MrtApplication.isUnderTest`), like iOS's `bundledOnly`.
- Backend: see `backend-options.md` (recommendation: CloudKit bridge; ship 1.0 read-only/without voting until approved). No backend has been built.

## Shared contract and the spin sound (feature/shared-contract)
- `repo/shared/` is a pinned copy of `/workspace/mrt-shared/{data,test-vectors}` with `shared/SHA256SUMS`. Refresh with `scripts/sync-shared.sh` (reads `MRT_SHARED_DIR`, default `/workspace/mrt-shared`), then rerun the tests. `:app:verifySharedContract` fails the build when a pinned file doesn't match its hash, or when the external mrt-shared checkout exists and differs (so there is one source). The mrt-shared files are declared task inputs (never skipped as up-to-date), and a file added or removed in mrt-shared also fails the check. Unit tests declare `shared/` as an input, so a re-sync always re-runs them.
- Vectors: `shared/` pins the mrt-shared **iOS 1.0.1** set (`test-vectors/` from `a0dffcc`, bundled catalog from `b673df1`); `expected` is the iOS output and Android implements it. The iOS main `b673df1` set is archived in mrt-shared `ios-main-b673df1/` and not synced. Regenerate with `tools/vector-gen/gen.sh` (needs `libncurses6` for the Linux Swift toolchain).
- `:app:generateSharedContract` turns `shared/data/*.json` into `SharedContract.kt` (`SharedPalette`, `SharedShow`, `SharedSpinTrack`), so constants are never hand-copied.
- `wheel-spin.m4a` (Matthew's recording) is **committed** at `app/src/main/assets/wheel-spin.m4a` (Matthew approved it for this public repo on Oct 21, 2026, 7:55 PM ET). It is byte-identical to the iOS original. `:app:verifySpinSound` runs before every compile and fails the build unless its sha256 is `f9b6db796152c10493ee5c434fc4ef5f68ceaddc5f25a0b40e2491f623a666fd` (mrt-shared ASSETS.md), because spin timing (`shared/data/spin-sound-track.json`: 289 onsets, stopTime 6.204 s, brake 0.09 s, leading 0.3 s already trimmed in the file) is only valid for that file. The build no longer needs an iOS checkout.
- `ball-drop.m4a` (1.3 Wheel A) is **committed** at `app/src/main/res/raw/ball_drop.m4a`. Since the 1.3 re-cut (versionCode 9) it is Candidate 3, "drop and longer rattle, synced", which Matthew picked on Dec 24, 2026 (48,192 bytes, AAC-LC mono 44.1 kHz, 1.850 s). It is cut from "Ruletti / Roulette, a few rolls, close sound" by YleArkisto / Yle (https://freesound.org/people/YleArkisto/sounds/280200/), licensed CC BY 4.0; the credit is on Settings › Credits & About, in a Sounds section with links to the Freesound page and the license. It replaced the synthesized clip (Matthew picked "A, stretched to the design", iOS PR #84, 35,696 bytes, sha256 `30174e0f…f2ea`). `:app:verifyBallDropSound` fails the build unless its sha256 is `146e1501763602b5b2769902119a2263891a3886209fdd61ba551a8b5250ccf6`. The shared onsets JSON still records the old clip's sha256; it is kept unchanged because `shared/` must match mrt-shared, and only its timing is used (same 1.850 s length, drop synced to the 700 ms first strike, clip start 4.20 s). The onsets are pinned in `shared/data/ball-drop-onsets.json` (`scripts/sync-shared.sh`) and generated into `SharedBallDropOnsets`; `roulette/BallDropCue.kt` and `roulette/BallDropPlayer.kt` read them. Not wired to the wheel until `ball-path.json` lands.
- Vector tests: `./gradlew :app:testDebugUnitTest --tests '*VectorsTest*'`. Seeded cases use `SwiftCompatRandom`, which lives in test sources only (D1, answers Q18); production spins use `Random.Default`.
- D11 / Q2: a broken feed throws `malformed` (one of the vector's `acceptable` outcomes) and a well-formed feed with 0 episodes is also a failed refresh, so a bad download never replaces the cached episode list.
- `/workspace/mrt-shared/answers-from-ios.md` (MRT App, Oct 21) overrides SPEC.md where they differ; Android follows it (see PARITY “Shared contract”).

## Community (Option A, feature/community)
- Off unless the build has `MRT_CLOUDKIT_API_TOKEN` (env at build time → `BuildConfig`). Token only → polls/ratings are readable, voting is off ("Voting isn’t available in this version of the app."). Token + `MRT_RELAY_URL` (https only) → full read/write. Neither value is ever committed; see `KEYS_SETUP.md`. Unit tests always run with community off (`MrtApplication.community == null`) unless a test injects a fake.
- Reads: CloudKit Web Services `POST https://api.apple-cloudkit.com/database/1/iCloud.com.movieroulettetuesday.app/production/public/records/query?ckAPIToken=…` (`filterBy pollId|movieId EQUALS`, `resultsLimit 200`, `continuationMarker` paging, cap 2000; "Did not find record type" = no records yet).
- Writes: relay `POST {MRT_RELAY_URL}/v1/vote {pollId, option, voterKey}`, `/v1/rating {movieId, halfStars, voterKey}`, `/v1/suggestion {title, category, note, creditName, appVersion}`; replies in the CloudKit `records/modify` shape. `voterKey = sha256(installId + pollId)` / `sha256(installId + "rating:" + movieId)`, so record names are exactly iOS's formula with the install id in place of the iCloud user record name. The install id (random UUID, prefs key `community.installId`) never leaves the device.
- Local state uses the iOS keys and JSON (`community.votedPolls`, `community.listenerHalfStars`); bundled `assets/polls.json` is a copy of the iOS file.
- Jackpot averages (iOS 56606a6): a bulk `IN` read of listener ratings after the catalog loads and after each feed fetch (5-minute throttle) is cached as `community.listenerRatingsSnapshot` (`{"version":1,"updatedAt":<epoch s>,"movies":{id:{count,average,histogram}}}`). `RatingWeightedSelector` (the default jackpot since the iOS 1.0.1 rules) reads it through `MrtApplication.listenerAverages`.
- Tests: `community/*Test.kt` (cloudkit.json + pollTally/ratingAggregate vectors, a local `HttpServer` mock of `records/query` and the relay, service flows, Compose UI).

## Go-live needs from Matthew
No one-off reminders (Matthew, Oct 26). The five open asks live on the shared go-live checklist:
`/workspace/mrt-release/release-checklist.md` → **Needs from Matthew (Android go-live)**
(CloudKit token + S2S key, Cloudflare account, upload-key backup, privacy wording, $25 Play account). Detail: `KEYS_SETUP.md`, `PRIVACY_NOTES.md`.

## 1.1 features (on `main`)

Matthew approved the App Actions plan on 2026-11-11, 5:25 PM ET (`/workspace/mrt-android/plans/1.1-app-actions-parity-plan.md`). The 1.2 work is on `main` (taste model through Letterboxd, PRs #22–#28, final catalog #29). `versionName` 1.2 / `versionCode` 7 was released December 5, 2026 as `v1.2-android`. The 1.3 work (PRs #40–#54) is on `main`; `versionName` 1.3 / `versionCode` 8 is the 1.3 bump, planned for January 4, 2027 as a signed GitHub release APK and not published (1 is the held 1.0.0 AAB; 2 is 1.0.2; 3 is 1.1; 4 is 1.1.1; 5 was the first unpublished 1.2 APK; 6 was 1.2 after the If you like this subtitle change; 7 is 1.2).

- **Search** (PR #8): Movies and Episodes by title, year, episode number (S4E39, 4x39, "season 4 episode 39"), genre, or streaming service.
- **Natural-language search** (PR #10, validation aligned in PR #12): on supported devices with Gemini Nano (on-device), a question in Movies or Episodes becomes removable filter chips, and a question about the other list switches lists. Regular search still works when Nano isn't available.
- **House Rules** (PR #13): explains the wheel, Pick for Me, Search, your lists, shortcuts, and the Spin of the Day widget.
- **Wheel polish** (PR #7): Spin and Stop hit area is at least 48 dp on a small wheel; the result sheet scrolls only when the content does not fit.
- **Catalog** (PR #9): bundled `movies.json` has 184 movies.

- **Deep links** (`DeepLink`, `ActionCoordinator`): `mrt://spin`, `mrt://movie/<id>`, `mrt://episode/<guid>`, `mrt://latest`, `mrt://watchlist`, `mrt://watchlist/add/<id>`, `mrt://watched/<id>`, `mrt://wtw/<id>`, `mrt://movie/<id>/provider/<name>`, `mrt://suggest`, `mrt://find?title=&year=`. Latest Episode opens the in-app episode page (Matthew, 5:25 PM ET). Watchlist mutations go through `PersonalRatings.setStatus` and never invent a rating. Provider open reuses `ProviderLaunch`.
- **Shortcuts:** static entries in `res/xml/shortcuts.xml` (Spin, Latest Episode, Watchlist, Pick a movie for me) with BII `OPEN_APP_FEATURE` / `GET_THING` where it fits. Dynamic shortcuts (`MrtShortcuts`) hold up to 3 recent movies. Spin phrases stay on Spin (“What should we watch” dropped, Nov 17); Pick for Me's Assistant synonyms are `@array/shortcut_suggest_features` (“Pick for me”, “Pick a movie for me”, “What should I watch”). House Rules (`roulette/HouseRules.kt`) lists every shortcut and synonym; `HouseRulesTest` keeps it in step with `shortcuts.xml`.
- **TTS:** `ActionSpeaker` speaks after the screen is shown; skips when TalkBack is already reading; notification fallback on `channel_action_results`. Under test, `MrtApplication.speak` records to `spoken` and does not start TTS.
- **AppSearch:** `CatalogDocuments` + `CatalogIndexer`. Public catalog only (movie id/title/year/genre, episode guid/title/season). Never ratings, watchlist, or spin history. Platform storage on API 31+ via reflection; Play-services storage is intentionally not a dependency. Failures are swallowed. Skipped under `isUnderTest`.
- **Pick for Me** (was “What should I watch?”, PR #13): Roulette-tab button (`WatchSuggester`, `PickForMe.kt`, `WatchSuggestionCard`). The app picks the candidates and writes the reason; the model returns only `{"pick":N,"vibe":"…"}`. Production uses `MlKitSuggestionModel` (typed ML Kit GenAI Prompt API beta5 / Gemini Nano), set in `MrtApplication.onCreate` only when not under test. Default under test is `UnavailableSuggestionModel`, so existing Roulette screenshots stay unchanged. The button is hidden when the model is `Unavailable`, and shows that it isn't ready yet while the model downloads (`Downloadable` / `Downloading`). A shortcut when unavailable offers Spin and does not spin automatically. On-device only; compact prompt, no URLs, no raw `movies.json`, no personal-ratings file. Tests use `FakeSuggestionModel`.
- **App Functions:** optional sources in `app/src/appfunctions/` are **not compiled** by the default build. `BuildConfig.APP_FUNCTIONS_ENABLED` is always `false`. `-Pmrt.appFunctions=true` (or `MRT_APP_FUNCTIONS=true`) throws a clear Gradle error because the Jetpack library needs compileSdk 37, and this project stays on compileSdk 36. The flag-off APK has no `androidx.appfunctions` dependency. EAP application drafted at `/workspace/mrt-android/plans/app-functions-eap-application.md`; **not submitted**. As of 2026-11-11 the official form (`https://goo.gle/eap-af`) is at capacity.
- **Host Rating** (Karl/Rachael): dropped for good on 2026-11-10 (Matthew). It stays hidden behind its flag and will not be ported. Recorded in PARITY.md.
- Gate after PR #13 merged (2026-11-19): 514 tests, 506 passed, 0 failed, 8 skipped; `lintDebug` / `lintRelease` 0 errors; `:app:verifySharedContract` passed. Logs under `/workspace/mrt-android/release/pick-for-me/`.

