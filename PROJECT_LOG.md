# Marmarotay — Project Log (append-only)

## Rules for anyone (human or AI) using this file
- **Append only.** Never edit or delete an existing entry or section. If something below turns out wrong or outdated, append a new entry that corrects it and says which entry it corrects.
- **Add one entry per change or decision**, at the very bottom of the file, in this format:
  ```
  ### YYYY-MM-DD — Short title
  - **Problem / goal:**
  - **Change:** (files + what changed)
  - **Kept on purpose / avoided:**
  - **Verification:** (build, test, manual check, or "not verified" and why)
  - **Remaining risk / follow-up:**
  ```
- **Read this whole file before working on the project.** It records what was done, what was avoided, and why.
- Dates are absolute (YYYY-MM-DD).

---

## Core information (snapshot as of 2026-10-28)

### What the app is
Marmarotay is an Android app for rail commuters, mainly the Istanbul Marmaray line, with more cities and lines in `AppData`. Main features:
- **Journeys:** start/target station, GPS + geofence tracking, arrival alarm, station voice announcements.
- **Saved journeys and fare usage.**
- **IMDAT:** fall detection during a journey, then a 30 s countdown, then a call to 112 and a push alert to emergency contacts.
- **Aile Takibi:** family group with optional station sharing.
- **Pro subscription** through Google Play Billing, linked to the Avar ID backend.
- **Games:** quiz, memory, daily challenge.
- **Chat sync** with a bot, an automation builder (Compose), and a home-screen widget.

### Project layout: where to look
- **Android app:** a single `:app` module. Code is in `app/src/main/java/com/avtgelt/marmaroty/`, resources in `app/src/main/res/`. The package/namespace is `com.avtgelt.marmaroty`.
- **UI:** XML Views + ViewBinding/DataBinding. Only the Automation screens (`ui/automation/`, `ui/theme/`) use Jetpack Compose.
- **Not part of the build (ignore them):**
  - root `ui/main/MainActivity.kt`: a stray old copy
  - root `hp/`: source PNGs, already copied into `res/drawable`
  - root `*.mp4`: copies of `res/raw`
  - `index.html`: the privacy policy
  - `marmarotay_app_map.html`: a screen map
  - `hs_err_*.log` / `replay_*.log`: JVM crash dumps
- **Package `com.avtgelt.marmaroty`, root level:** `MainActivity.kt` is a 0-byte file. `JourneyAdapter`, `SavedJourneyAdapter` and `DeviceAdapter` are UI adapters.
- **Secrets are kept out of git** (the `.gitignore` covers them): `app/google-services.json`, `local.properties` (`MARMAROTAY_KEY`, `CHAT_BASE_URL`), `app/egdmte` (probably keystore material), `app/release/`. Never commit them.
- **Git remote:** `https://github.com/egdmte/marmaroty.git`, branch `main`.

### Build facts
- AGP 8.7.0, Kotlin 2.1.0, Java 17, minSdk 24, `compileSdk 34`, targetSdk 35, versionCode 20 / versionName 3.3.
- `gradle.properties` points `org.gradle.java.home` at Android Studio's bundled JBR, so `./gradlew` works from the shell without JAVA_HOME.
- **The build is currently broken and was already broken before 2026-10-28.** With compileSdk 34, `:app:checkDebugAarMetadata` fails because lifecycle-runtime-compose / lifecycle-viewmodel-compose 2.9.0 need compileSdk 35. With compileSdk 35, Kotlin fails in `ui/journey/CreateJourneyActivity.kt:41` (`ActivityResultLauncher<Intent?>` vs `<Intent>`) and `ui/main/MainActivity.kt:97-98` (`onNewIntent(intent: Intent?)`, which SDK 35 makes non-null).
- The release build type is signed with the **debug** key (`signingConfigs.getByName("debug")`).
- `proguard-rules.pro` keeps `com.avtgelt.marmaroty.**` whole, so app code is not obfuscated.
- The MongoDB driver dependency is unused. Station audio ships twice (`station_N.ogg` and a named `.wav` per station). The release AAB is about 27 MB.

### Architecture: non-UI code (keep it through any redesign)
- **`data/`:** `AppData` (cities, lines, stops), `FareCalculator`, plus these repositories:
  - `AvarIdRepository`: tokens in SharedPreferences `avar_id_prefs`
  - `BillingRepository`: caches the plan in `billing_prefs/current_plan`, and a blank plan means "free"
  - `FamilyRepository`, `EmergencyContactRepository`, `DeviceRepository`: backend `https://api.avartech.net/api/...`
  - `GameRepository`, `ReportRepository`, `SyncManager`: Firestore
  - `data/local/`: Room (`AppDatabase`, `JourneyDao`, `JourneyLog`)
  - `data/automation/`
- **`service/`:**
  - `JourneyService`: foreground location service that tracks the route, handles arrival and runs fall detection
  - `GeofenceBroadcastReceiver`
  - `MyFirebaseMessagingService`
- **Other:** `billing/BillingClientWrapper` (Play Billing v8), `widget/JourneyWidget`, and `util/` (FallDetector, ShakeDetector, VoiceManager, CryptoManager, InsetsExt).
- **Login:**
  - Avar ID login happens in `ui/auth/WebLoginActivity`, a WebView on `avartech.net/marmarotay/panel/giris.html` with the JS bridge `AndroidAuth.onLoginSuccess`. `LoginActivity` only launches it.
  - Firebase Auth is a separate, legacy login. `LoginViewModel` (Firebase/Google) is no longer called anywhere.
- **SharedPreferences files** shared between screens and the service: `app_prefs` (main one), `journey_state`, `journey_prefs`, `billing_prefs`, `family_prefs`, `report_prefs`, `saved_journeys`. Keep the key names if screens are rebuilt.

### Navigation
- `MainActivity` hosts `nav_graph.xml` with a custom 4-tab bottom bar: Tools / (icon `auto_ic_ns`, but it opens Games) / Home / Profile.
- The emergency setup flow is a chain of fragments in `nav_graph.xml`, started from `MainFragment` and `ProfileFragment`.
- **Orphan screens that nothing opens:** `AutomationActivity`, `FamilyLiveActivity`, `PrivacyVaultSetupActivity`, `SecurityBlockActivity`, `WelcomeActivity`.

### Dependency traps for the planned "delete every screen" redesign
- **Screens that hold business logic, which must move into `data/` before deleting:**
  - `ui/settings/AccountActivity`: account export, import and delete calls
  - `SettingsActivity`, `ChatSyncActivity`, `ChatManagementActivity`: chat-sync API with the `x-marmarotay-key` header
  - `ui/main/PrivacyVaultSetupActivity`: writes to Firestore
- **Non-UI code that opens screens by class:**
  - `JourneyService` opens `AlarmActivity` (full-screen intent) and `FallAlertActivity` (direct startActivity)
  - `MyFirebaseMessagingService` opens `CreateJourneyActivity` with extras `PREFILL_START`, `PREFILL_TARGET`, `PREFILL_LINE_ID`, `PREFILL_CITY_ID`
  - `JourneyWidget` opens `MainActivity`
  - `SecurityBlockActivity` and `WelcomeActivity` open `MainActivity`
- **Manifest deep links and shortcuts:** `marmaroty://create_journey` on MainActivity, `marmarotay://callback` on LoginActivity, and `res/xml/shortcuts.xml`.
- There are 33+ uncommitted modified files plus untracked folders (`data/automation/`, `ui/automation/`, `ui/theme/`, `FamilyLiveActivity`). Commit or branch before deleting anything.

### Known open issues (from the 2026-10-28 inspection; not fixed unless a later entry says so)
- **Security:**
  - static `MARMAROTAY_KEY` shipped inside the APK
  - the WebView `AndroidAuth` bridge is exposed to all frames
  - tokens, blood group and medical notes sit in plain SharedPreferences, with `allowBackup=true` and empty backup rules
  - `FamilyRepository` logs raw responses (PII), and the FCM token gets logged
  - `JourneyWidget` is exported (required) and accepts a spoofable custom update action; display-only, low risk
- **Broken features:**
  - The Games tab checks for a Firebase login, but the Login button only does Avar ID, so games never unlock. Leaderboards, station reports, Chat Sync, shake feedback and the FCM Firestore token save are affected the same way.
  - The local `firestore.rules` has no rules for `quiz_scores`, `memory_scores`, `daily_results`, `daily_streak` or `station_reports`.
  - `FallAlertActivity` is opened directly from the service, so Android 10+ may block it when the app is in the background or the screen is locked. `AlarmActivity` correctly uses a full-screen intent.
- **Design system:** about 619 hard-coded hex colors against about 58 color resources. Material 2 themes are mixed with Material 3 widgets. There are 3 font families (haskoy, inter/inter_tight, space_grotesk). The app is dark-only (forced in `BaseActivity`).
- **Strings:** TR is the default (`values/` and `values-tr/` have 651 strings), `values-en/` has 636.

### Open-sourceable candidates
- The station dataset with `FareCalculator` (the tariff is marked as an example), `VoiceManager` with the audio (only if the recordings are owned), and `FallDetector`/`ShakeDetector`.
- Good first issues: unit tests, de-duplicating the audio, color tokens, the missing EN strings.
- Keep the Avar ID, billing, emergency and family clients private.

### User working rules (from CLAUDE.md, summarized)
- Finish jobs completely.
- Reuse the existing pages' designs, and ask where a component lives if unsure.
- Don't start a design job without the source asset files (.png/.gif etc.); ask for them first.
- Run a security audit of every change, and re-check for design issues.
- Be conversational and precise: name the user-facing component and the concrete cause.

---

## Change log

### 2026-10-28 — Full app inspection (no code changes)
- **What:** Read the whole codebase. Mapped screens, navigation, the data layer, security, build setup and the dependencies that matter for the redesign. All of it is recorded in "Core information" above.
- **Files changed:** none.
- **Verification:** reading and grep only.

### 2026-10-28 — Security patch: fake fall alert from other apps
- **Problem:** `JourneyService` registered an exported `ACTION_TEST_FALL` receiver (`RECEIVER_EXPORTED` on API 33+, implicitly exported below that). While a journey was active, any installed app could broadcast it. That fired `FallAlertActivity`, which after its countdown calls 112 and pushes an IMDAT alert to every emergency contact.
- **Change:** `service/JourneyService.kt` now registers the receiver only when `BuildConfig.DEBUG`, so release builds never register it. Added an `isTestReceiverRegistered` flag so `onDestroy` only unregisters when it was registered. Added the `com.avtgelt.marmaroty.BuildConfig` import.
- **Kept on purpose:** debug builds still accept `adb shell am broadcast -a com.avtgelt.marmaroty.ACTION_TEST_FALL` for testing. Nothing in the app itself sends this broadcast (checked with grep).
- **Remaining risk:** a debug APK handed to testers is still exposed.

### 2026-10-28 — Security patch: forged geofence arrivals
- **Problem:** `GeofenceBroadcastReceiver` was `android:exported="true"` with no permission, so any app could forge geofence events and trigger arrival handling/alarm.
- **Change:** `AndroidManifest.xml` now has `exported="false"` on that receiver, with an XML comment explaining why. Geofence delivery still works, because Play services uses the app's own explicit PendingIntent (`JourneyService.geofencePendingIntent`).
- **Verification:** the merged release manifest (`app/build/intermediates/merged_manifest/release/...`) shows `exported="false"`.

### 2026-10-28 — Build check (no lasting changes)
- **What:** Ran `./gradlew :app:compileDebugKotlin :app:compileReleaseKotlin :app:processReleaseMainManifest`. compileSdk 34 fails at `checkDebugAarMetadata`, as already described in Build facts. To get past that I set `compileSdk = 35` temporarily, then restored it to 34 right after; `app/build.gradle.kts` is back to the user's version.
- **Result:** with SDK 35, the only Kotlin errors are in `CreateJourneyActivity.kt:41` and `MainActivity.kt:97-98`, both older code. `JourneyService.kt` compiled with no errors.
- **Decision:** the user said they will give instructions before the build is fixed. Do **not** bump compileSdk or fix those files until they ask.

### 2026-10-28 — Created this log
- **What:** Created `PROJECT_LOG.md` (append-only) at the user's request, so future chats and agents can see what was done, avoided and emphasized. Added a pointer to it in `CLAUDE.md`.


### 2026-10-28 — Log pointer added to AGENTS.md too
- **Problem / goal:** Other AI tools (e.g. Codex) read `AGENTS.md`, not `CLAUDE.md`, so they would never find this log.
- **Change:** Appended to `AGENTS.md` the same "read PROJECT_LOG.md first, append-only" paragraph that was added to `CLAUDE.md`. Also moved the entry template into the rules section at the top, so new entries go at the very bottom of the file. That was done before this log had any later entries.
- **Kept on purpose / avoided:** Didn't touch the other instructions in either file.
- **Verification:** Read both files after the change.
- **Remaining risk / follow-up:** None.

### 2026-10-28 — Build fixed: compileSdk 35
- **Problem / goal:** The project didn't build (see "Build facts" and the 2026-10-28 build-check entry). The user asked for the inspection's problems to be fixed, which supersedes that entry's "don't fix the build yet" decision.
- **Change:**
  - `app/build.gradle.kts`: `compileSdk = 34` changed to `35`, with a comment explaining why. targetSdk stays 35.
  - `ui/journey/CreateJourneyActivity.kt:41`: `ActivityResultLauncher<Intent?>` changed to `<Intent>`.
  - `ui/main/MainActivity.kt:97`: `onNewIntent(intent: Intent?)` changed to `(intent: Intent)`, matching the SDK 35 signature.
- **Kept on purpose / avoided:** targetSdk unchanged, because raising it changes runtime behavior and needs device testing. compileSdk only changes which APIs the compiler sees.
- **Verification:** `./gradlew :app:compileDebugKotlin` passes.
- **Remaining risk / follow-up:** Check Play's current target-API deadline; it may now need targetSdk 36.

### 2026-10-28 — Fall alert now reaches the lock screen
- **Problem / goal:** `JourneyService` opened `FallAlertActivity` with a bare `startActivity()`. Android 10+ blocks that while the app is in the background, so a phone in a pocket with the screen off would never show the alert. Countdown, 112 call and IMDAT push would not run either.
- **Change:**
  - `service/JourneyService.kt`: new `launchFallAlert()` posts a full-screen-intent notification on `CHANNEL_ALERTS_ID` (IMPORTANCE_HIGH) with ID `FALL_ALERT_NOTIFICATION_ID = 5` (IDs 1-4 were already in use), then still tries `startActivity()` for the foreground case. It copies the pattern of `triggerArrivalAlert()`, and reuses the existing strings `fall_alert_detected` / `fall_alert_warning_desc`.
  - `ui/emergency/FallAlertActivity.kt` `onDestroy()`: cancels that notification.
  - Double launch is still prevented by `isActivityVisible` + `launchMode="singleInstance"`.
- **Kept on purpose / avoided:** No changes to the countdown, call or push logic.
- **Verification:** Compiles. Not tested on a device.
- **Remaining risk / follow-up:**
  - On Android 14+, `USE_FULL_SCREEN_INTENT` is only auto-granted to calling/alarm apps. Otherwise the user has to allow it in system settings, and nothing in the app asks for it yet (no `canUseFullScreenIntent()` check). The redesigned emergency setup should add that step.
  - `values-en` has no copies of the two strings, so it falls back to the default `values/` (English).

### 2026-10-28 — Stopped logging family data and the FCM token
- **Problem / goal:** `FamilyRepository` printed raw `/family` responses (names, avatars, live stations of other people) to logcat, including in release builds. `MyFirebaseMessagingService.onNewToken` printed the push token.
- **Change:**
  - `data/FamilyRepository.kt`: new private `bodyForLog()` returns the raw body only when `BuildConfig.DEBUG`, otherwise `<N chars, hidden in release>`. Used in all 4 body-logging lines of `getStatus()`.
  - `service/MyFirebaseMessagingService.kt`: the log line no longer includes the token.
- **Kept on purpose / avoided:** `EmergencyContactRepository.errorMessage()` still logs the server's `error`/`detail` text. Those are server error messages, not personal data, and commit 7094665 surfaced them on purpose.
- **Verification:** Compiled in the final build of this batch (see that entry).

### 2026-10-28 — Tokens and medical data kept out of Google backups
- **Problem / goal:** `allowBackup="true"` with empty backup rules meant everything was backed up to Google and copied by device transfer. That included the Avar ID access/refresh tokens and the blood group and medical notes.
- **Change:**
  - **New `data/MedicalInfoStore.kt`:** blood group + notes now live in their own prefs file, `medical_prefs`. On first access it moves any old `user_blood_group` / `user_medical_notes` values out of `app_prefs` and deletes them there. It won't overwrite newer values already in `medical_prefs`.
  - `ui/emergency/EmergencyMedicalInfoFragment.kt` saves through `MedicalInfoStore`. `ui/emergency/EmergencyCompleteFragment.kt` reads `MedicalInfoStore.hasInfo()`.
  - `res/xml/backup_rules.xml` (API ≤30) and `res/xml/data_extraction_rules.xml` (API 31+, cloud backup and device transfer) now exclude `avar_id_prefs.xml`, `medical_prefs.xml`, `billing_prefs.xml` and `journey_state.xml`. Everything else is still backed up.
- **Kept on purpose / avoided:**
  - `app_prefs` stays backed up, so users keep their settings on a new phone; that's why the medical data was moved out instead of excluding the whole file.
  - No EncryptedSharedPreferences: androidx security-crypto is deprecated.
- **Verification:** Compiled in the final build of this batch. Backup behavior was not tested on a device; that can be done with `adb shell bmgr backupnow com.avtgelt.marmaroty`.
- **Remaining risk / follow-up:**
  - Medical info and tokens are still plain text on the device itself (protected only by the app sandbox).
  - Nothing clears `medical_prefs` on logout or account deletion; nothing cleared these keys before either. The redesigned account/delete flow should call a clear on it.
  - The redesign must use `MedicalInfoStore` and not write these keys to `app_prefs` again.

### 2026-10-28 — Login WebView hardened (partial fix)
- **Problem / goal:** `WebLoginActivity` exposes the `AndroidAuth` JS bridge via `addJavascriptInterface`, so any page or frame loaded in the WebView could call `onLoginSuccess` and plant an attacker's session. Plain-http pages on the trusted host also stayed inside the WebView.
- **Change:** `ui/auth/WebLoginActivity.kt`:
  - New `isTrustedUrl()`: requires `https` and a host in `TRUSTED_HOSTS`.
  - `onLoginSuccess` ignores the call unless the WebView's current top-level URL passes `isTrustedUrl()`.
  - `shouldOverrideUrlLoading` now uses the same check, so `http://avartech.net` opens in the external browser.
  - Set `allowFileAccess=false`, `allowContentAccess=false` and `MIXED_CONTENT_NEVER_ALLOW`.
- **Kept on purpose / avoided:** The bridge name and the `onLoginSuccess(token, refreshToken, userJson)` signature are unchanged, so the current web login page keeps working without any change on the web side.
- **Verification:** Compiles, and the release build passes. Login was not tested on a device.
- **Remaining risk / follow-up:** An iframe inside the trusted top-level page can still reach the bridge. The full fix is `WebViewCompat.addWebMessageListener(webView, "AndroidAuth", setOf("https://avartech.net", "https://www.avartech.net"))`, and the web page has to switch from `AndroidAuth.onLoginSuccess(a,b,c)` to `AndroidAuth.postMessage(JSON.stringify({...}))`. That needs a change on the website side.

### 2026-10-28 — Removed dead code and unused dependencies
- **Change:**
  - **Deleted (all were tracked in git, so `git checkout` restores them):**
    - `app/src/main/java/com/avtgelt/marmaroty/MainActivity.kt` (0 bytes)
    - root `ui/main/MainActivity.kt` (stray copy), plus the now-empty `ui/` folder
    - `remote/WeatherService.kt`, plus the empty `remote/` folder
    - `util/ScreenshotDetector.kt`
    - `util/SecurityUtils.kt`

    Each was referenced only by itself.
  - **Removed dependencies:** `org.mongodb:mongodb-driver-kotlin-coroutine` (from `app/build.gradle.kts` and `gradle/libs.versions.toml`), `org.slf4j:slf4j-android`, `com.squareup.retrofit2:retrofit` and `converter-gson`. Retrofit was used only by WeatherService.
  - `app/proguard-rules.pro`: removed the MongoDB/BSON/Reactor rules and the Retrofit rules. Kept `-dontwarn javax.annotation.**` and the OkHttp rules, because OkHttp comes in transitively through Firebase/gRPC.
- **Kept on purpose / avoided:**
  - Gson stays: `JourneyRepository` and `AutomationRepository` use it.
  - `LoginViewModel` and `FirebaseAuthManager` stay until the Firebase-vs-Avar-ID decision for games is made.
  - The orphan screens (`AutomationActivity`, `FamilyLiveActivity`, `PrivacyVaultSetupActivity`, `SecurityBlockActivity`, `WelcomeActivity`) stay; the redesign will decide their fate.
- **Verification:** `./gradlew :app:compileDebugKotlin :app:assembleRelease` passes, including R8.

### 2026-10-28 — CORRECTION to the inspection: station audio is NOT duplicated
- **Corrects:** the "Build facts" bullet in "Core information" that says station audio ships twice.
- **Facts:** `util/VoiceManager.kt` plays `station_<order>.ogg` (1-43) for line `marmaray_halkali_gebze`. For every other line it looks up a file named after the stop id or the slugified stop name, which is where the `.wav` files come from (Ankara Başkentray/YHT stops such as `ankara_gar`, `sincan`, `eryaman_yht`). Prefix files: `intro_voc`, `siradaki_voc`, `son_voc`, `end_voc`, `basl_voc`, `siradaki_ankara`, `bu_ankara`, `baslangic_ankara`. Both sets are in use, so **no audio was deleted.**
- **Optional:** converting the WAVs to OGG/Opus would save a few MB, but it's a lossy re-encode of the user's recordings. Not done.

### 2026-10-28 — CORRECTION to the inspection: what makes the APK big
- **Corrects:** the "Build facts" claim that removing Mongo + the duplicate audio would save ~20-30 MB.
- **Facts:** After removing Mongo, the release APK is 28.5 MB. Uncompressed content: about 37 MB of dex (`classes*.dex`), 10.9 MB of media in `res/raw`, 2.5 MB of other resources and 1.9 MB of `resources.arsc`. The dex is big because `proguard-rules.pro` keeps `com.google.android.gms.**`, `com.google.firebase.**`, `androidx.**` (public), `kotlinx.coroutines.**` and all of `com.avtgelt.marmaroty.**`, which stops R8 from shrinking or obfuscating them.
- **Decision:** I did not narrow these keep rules. Removing them can cause runtime crashes (reflection, Gson models, Room, Firebase) that only show up on a device. Do it later, together with device testing, ideally after the redesign has removed the old screens.

### 2026-10-28 — Fall alert notification expires after 10 minutes
- **Change:** `service/JourneyService.kt` `launchFallAlert()` now calls `.setTimeoutAfter(FALL_ALERT_TIMEOUT_MS)` (10 min, a new private constant in the companion).
- **Why:** If Android 14+ refuses the full-screen launch, the alert is only a notification. Without a timeout it could stay there for hours, and tapping it would start a 112 countdown long after the fall.
- **Verification:** `./gradlew :app:compileDebugKotlin` passes.

### 2026-10-28 — Open problems that need the user's decision (not fixed)
These are the issues left after this batch. Each needs a product or backend decision, or something outside this repo:
1. **Games / leaderboards / station reports / Chat Sync / shake feedback depend on a Firebase login that the app no longer creates.** Options:
   - (a) the backend mints Firebase custom tokens for Avar ID users (`signInWithCustomToken`)
   - (b) move these features to the Avar backend
   - (c) bring back Google sign-in through Firebase

   Decide this before redesigning the Games screen. The local `firestore.rules` also needs rules for `quiz_scores`, `memory_scores`, `daily_results`, `daily_streak` and `station_reports`, and must then be deployed.
2. **Static `MARMAROTAY_KEY` in the APK** (the `x-marmarotay-key` header in the chat-sync calls). The backend has to accept the user's Avar ID bearer token instead; the app alone can't fix this.
3. **Full WebView bridge fix:** needs the web page to switch to `postMessage` (see the WebView entry above).
4. **The release build type is signed with the debug key.** Needs the user's real upload keystore setup; never commit it.
5. **Narrowing the proguard keep rules** (APK size, obfuscation): needs device testing.
6. **USE_FULL_SCREEN_INTENT on Android 14+:** the redesigned emergency setup should check `NotificationManager.canUseFullScreenIntent()` and send the user to `Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT`.
7. **targetSdk:** check Play's current target-API requirement.

### 2026-10-28 — Baseline commit before the redesign
- **Change:** Created branch `redesign` from `main` (main is untouched and still at `7094665`). Committed `210b0c2` "Baseline before redesign: pending work, security fixes, project log": 73 files. It contains all the user's previously uncommitted work (automation builder, FamilyLiveActivity, Compose theme, nav/header assets, stage-6 emergency changes) plus every fix logged above.
- **Kept on purpose / avoided:**
  - Not committed (left untracked): root `*.mp4` (copies of `res/raw`), `hp/` (source PNGs already in `res/drawable`), `marmarotay_app_map.html`. None of them are part of the build.
  - Secrets stay gitignored: `app/google-services.json`, `local.properties`, `app/egdmte`, `app/release/`. The diff was scanned for key/password patterns first, and nothing was found.
  - Not pushed.
- **Verification:** `git status` is clean apart from the untracked files listed above.
- **Next:** In the redesign, start by moving the logic out of `AccountActivity`, `SettingsActivity`, `ChatSyncActivity`, `ChatManagementActivity` and `PrivacyVaultSetupActivity` into `data/`, then build the screens one by one from the user's Figma file, screenshots and asset-name guide.
- **Note:** This entry was appended after the commit, so it shows up as an uncommitted change to `PROJECT_LOG.md` until the next commit.

### 2026-10-28 — Redesign screen 1: Intro welcome (Figma 475:40)
- **Source:** Figma "Best Designs" file `qDNsmcrSjnfUvMtRq9ycmy`, node `475:40` ("introduction1", 393x852), plus the user's screenshot. User specs: background #060606, title 20px #FFF, body 14px #DFDFDF, legal text Haskoy Regular 12px #909090, button 351x48 pill, "background radial blur pulses".
- **New files:**
  - `res/drawable/bg_intro_glow.xml`: exact vector conversion of the Figma ellipse SVG (526x515, radial #D9D9D9 → transparent #737373, fillAlpha 0.55). The circle is drawn at r=263 and squashed with group `scaleY=0.979087`, because VectorDrawable gradients are circular only. Used for both glows.
  - `res/layout/activity_intro.xml`:
    - FrameLayout with two glow ImageViews. The top one sits at the top-start with translation (-167, -139)dp; the bottom one is anchored bottom-start with translation (81, 257)dp, i.e. its top is 258dp above the bottom edge.
    - A ConstraintLayout holds the content. The title top is a guideline at 40.14% of the full screen height (342/852). The body text top is 33dp below the title top. Body and legal text widths are 82.44% of the screen (324/393).
    - The legal text sits 22dp above the button. The button is 89.31% of the width (351/393), 48dp tall, `cornerRadius=24dp` (pill).
  - `ui/onboarding/IntroActivity.kt` (extends BaseActivity for locale/shake handling):
    - Edge-to-edge, with no top padding (the Figma frame includes the status bar).
    - Button bottom margin = max(31dp, nav bar inset + 12dp).
    - Glow pulse: ObjectAnimator keyframes taken from Figma motion data (2.5s loop, alpha 0.2→0.35→0.2, cubic-bezier(0.5,0,0.5,1)). Ellipse 1 rises at 18.536% / peaks 58.656% / back 98.456%; Ellipse 2 at 9.68% / 49.8% / 89.6%. Started in onStart, cancelled in onStop.
    - The button disables itself on the first tap (no double start), calls `OnboardingStore.completeIntro()`, then starts MainActivity with CLEAR_TASK.
  - `data/OnboardingStore.kt`: `app_prefs` keys `intro_completed` (Boolean) and `terms_accepted_at` (epoch ms).
  - `util/FontSpans.kt`: `FontSpan` (a real-font span that also works below API 28) and `Context.textWithBoldFont(stringRes, fontRes)`, which turns `<b>` in a string resource into Haskoy SemiBold. Reuse both on later screens.
- **Changed files:**
  - `res/values/colors.xml`: new redesign tokens `ds_background #060606`, `ds_text_primary #FFFFFF`, `ds_text_secondary #DFDFDF`, `ds_text_tertiary #909090`, `ds_button_primary #FFFFFF`, `ds_on_button_primary #000000`. New screens should use `ds_*` tokens, not hex values. Don't redefine them in values-night.
  - Strings `intro_welcome_title/body/legal/continue` in `values/` (EN), `values-en/` and `values-tr/`.
  - `AndroidManifest.xml`: `IntroActivity` registered, `exported=false`.
  - `ui/main/MainActivity.kt`: on first run (`!isIntroCompleted`) it starts IntroActivity and finishes before inflating anything.
- **Kept on purpose / avoided:**
  - Reused the project font family (`@font/haskoy_*`) and the MaterialButton + ConstraintLayout conventions of the existing screens.
  - Figma's two empty trailing paragraphs in the body text were ignored; they are export artifacts.
  - Figma says "taktirde"; the string uses the correct Turkish spelling "takdirde". The user was told.
  - The user wrote "15px radius, pill shaped", but Figma (52px radius on 48px height) and the screenshot are a full pill, so the button is a full pill. The user was asked to confirm.
  - "Gizlilik Politikamız" and "Kullanım Koşulları" are not links. The app has no URL for either (`privacy_policy_text` / `terms_of_use` strings exist but are unused), so they render SemiBold as in Figma and the user was asked for the URLs.
- **Behavior notes:**
  - **Existing users see this screen once after updating,** because `intro_completed` didn't exist before.
  - A deep link or widget tap on the very first run lands on the intro and loses that intent.
  - The old `WelcomeActivity` (orphan, uses `is_first_run`) is untouched; delete it with the rest of the old screens.
- **Security check:** No new exported components or network calls. The stored data is just a flag and a timestamp in `app_prefs`, which is fine to back up.
- **Verification:** `./gradlew :app:assembleDebug` passes. Not yet checked on a device. The user offered wireless debugging, and the result will be appended as a new entry.
- **Open (user decision):** What comes after "Devam et"? It currently goes straight to MainActivity, until the next intro screens are designed.

### 2026-10-28 — Intro welcome: first on-device check + 2 fixes
- **Device:** the user's Infinix X6871 (Android 15 / API 35, 1080x2436 @ 480dpi = 360x812dp, 3-button navigation), over wireless adb. The debug build was installed with `install -r` over the existing sideloaded 3.3 install (installer=null), so app data was kept.
- **Confirmed OK on the device:**
  - IntroActivity opens on first run with no crash.
  - Button 48dp tall, 321dp wide (= 351/393 of 360dp), 12dp above the nav bar.
  - Title top at about 41% of the height; glow centers where Figma has them.
  - Legal-line bold uses real SemiBold; transparent status bar with light icons; background pixel = #060606.
  - The pulse runs: the top-glow pixel went 30→28 and the bottom-glow pixel 17→18 between two frames 1.2s apart.
- **Mismatch 1:** The legal text wrapped to 3 lines (Figma: 2). The text boxes were percentage widths (324/393), so on a 360dp phone they shrank to 297dp while the font stayed 12sp. **Fix:** in `activity_intro.xml`, body and legal text are now `0dp` + `layout_constraintWidth_max="324dp"` + `marginHorizontal="18dp"`. That's Figma's fixed 324dp, which only shrinks on screens narrower than 360dp. The button keeps its proportional width, as the user asked.
- **Mismatch 2:** a gray #111111 band behind the 3-button navigation. That's Android's nav-bar contrast scrim from the default `enableEdgeToEdge()`, and it cut off the bottom glow. **Fix:** in `IntroActivity`, `enableEdgeToEdge(SystemBarStyle.dark(TRANSPARENT), SystemBarStyle.dark(TRANSPARENT))` plus `window.isNavigationBarContrastEnforced = false` (API 29+).
- **Lesson for later screens:** don't size text containers by screen percentage; use the Figma width as a max. Every redesigned full-bleed screen needs the transparent-bars setup above.
- **Verification:** `./gradlew :app:assembleDebug` passes. The re-check on the phone is pending: adb lost the phone right after the first screenshots (it still answers ping, so wireless debugging most likely switched off).

### 2026-10-28 — Intro welcome: verified on device after fixes
- **Device:** same Infinix X6871, now over USB (the wireless connection had dropped; the user says USB had been connected before). `font_scale` = 1.0.
- **Re-check of the 2 fixes from the previous entry:**
  - The legal text is 2 lines and breaks at "…takdirde Gizlilik / Politikamız’ı ve…", like Figma.
  - The nav-bar scrim is gone; the bottom glow runs under the 3-button navigation.
- **Flow test:**
  - Tapping "Devam et" lands on MainActivity.
  - A cold relaunch (`am start -S`) goes straight to MainActivity; the intro is not shown again.
  - `run-as` read of `shared_prefs/app_prefs.xml` shows `intro_completed=true` and `terms_accepted_at=1793193141560`.
  - No entries in the crash log buffer.
- **Note:** the user's phone now has the intro marked as completed. To see the intro again, clear that key (e.g. via `run-as` on the debug build) or clear the app data; clearing data also removes the login.
- **Still open (user):** privacy policy and terms URLs (to make the two bold phrases tappable), confirmation of the pill vs 15px radius, and which screen comes after "Devam et".

### 2026-10-28 — Redesign screen 2: Intro device sync (Figma 475:89) + intro restructured into pages
- **Source:** Figma node `475:89` ("introduction2") and the user's screenshot. Asset: `vid_onboarding2_sync_loopseamless.mp4` from the user's Downloads.
- **Asset naming convention (from the user):** `vid_<where>_<what>_<flags>`. `vid` = video; `onboarding2` = intro page 2; `sync` = the sync animation; `loopseamless` = loops seamlessly. Expect more files named this way; the user will provide a guide.
- **Video facts** (read from the MP4 header; Windows can't show them): H.264 (`avc1`), 504x390 = exactly 2x Figma's "syncanimation" group 617:63 (252x195), 30fps, 181 frames = 6.03s, no audio. It is the Figma sync animation (two phones, moving shapes), so it replaces that group: those shapes are NOT rebuilt in code.
- **Structure change:**
  - `IntroActivity` is now a host (`activity_intro.xml` = a `FragmentContainerView` on `ds_background`) for two pages:
    - `IntroWelcomeFragment` (page 1; its layout moved from activity_intro.xml to `fragment_intro_welcome.xml`)
    - `IntroSyncFragment` (page 2, `fragment_intro_sync.xml`)
  - Shared helpers live in `ui/onboarding/IntroUi.kt`: `pulseGlow(view, duration, min, max, riseStart, peak, fallEnd)` and `applyIntroInsets(content, bottomButton)`.
  - Pages switch with a fade and go on the back stack, so Back on page 2 returns to page 1.
- **Flow:**
  - Welcome "Devam et" → `OnboardingStore.acceptTerms()` (stores `terms_accepted_at`). If already logged in to Avar ID (`AvarIdRepository.getSavedUser() != null`), `finishIntro()` runs; otherwise the sync page opens.
  - Sync "Devam et" → `WebLoginActivity`. RESULT_OK → `finishIntro()`; cancelled → stay on the sync page with the buttons re-enabled.
  - Sync "Sonra" → `finishIntro()` (sets `intro_completed`, opens MainActivity with CLEAR_TASK).
  - If terms are accepted but the intro isn't complete (app closed on page 2), the next launch opens page 2 directly.
  - Every button disables itself (and its sibling) on tap, so a double tap can't run two actions.
  - `OnboardingStore` API is now: `isIntroCompleted`, `hasAcceptedTerms`, `acceptTerms()`, `completeIntro()`. `completeIntro()` no longer writes the timestamp.
- **Sync page layout:**
  - Title guideline at 13.62% (116/852). The video `PlayerView` is 252x195dp, 76dp below the title top.
  - Body 14sp `ds_text_body #C8C8C8` (new token), 80dp below the video, max 324dp wide.
  - Note 12sp #909090, max 350dp wide, 19dp above "Sonra".
  - "Sonra": `ds_button_secondary #292929` / `ds_on_button_secondary #C9C9C9` (new tokens), 10dp above "Devam et".
  - Bottom glow: same `bg_intro_glow`, translation (-50, 257)dp. Pulse per Figma motion data: 6s loop, 0.2→0.27 (peak 20.75%, rise from 4.033%, back down by 37.333%), then it rests.
  - ExoPlayer is created in onStart and released in onStop. `REPEAT_MODE_ONE` (gapless), muted, decorative (`importantForAccessibility=noHideDescendants`).
- **FOUND BUG (affects the whole app):** The theme sets `fontFamily` (AppCompat attr) to the Haskoy family, whose default is Regular. AppCompat lets that theme value override a TextView's `android:fontFamily`, so `android:fontFamily="@font/haskoy_semibold"` silently rendered as Regular.
  - **Proof on the device:** the title stroke measured 5px (Regular-like); after the fix it measures 7px, and the title width is 108.7dp vs Figma's 108.5dp.
  - MaterialButtons were not affected: "Devam et" measured 57.7-58dp wide in every build vs Figma's 57.5dp.
  - **Rule for the redesign:** put BOTH `android:fontFamily` and `app:fontFamily` (same value) on every text view and button.
  - The existing old screens that use only `android:fontFamily="@font/haskoy_bold"` etc. are most likely rendering in Regular too. Not fixed there; they will be replaced.
- **Video background:** The video was exported on pure #000000; the page is #060606, which showed as a darker box. **Workaround:** `IntroSyncFragment.liftVideoBlackToBackground()` sets a ColorMatrix layer paint on the PlayerView's TextureView that maps 0→6 and keeps 255→255; every other colour moves by under 6/255. **Verified:** the gap between the phones is now #060606 (the page is #060606, a corner pixel is #070707). Remove the workaround if the video is re-exported on #060606; the user was asked.
- **Verification on device** (Infinix X6871, USB): all of the above measured from screenshots.
  - The welcome → home skip works for a logged-in user.
  - Sync "Devam et" opened WebLoginActivity; Back returned to the sync page.
  - No crashes.
  - Test setup: `intro_completed` and/or `terms_accepted_at` were removed from `app_prefs.xml` via `run-as` to reopen the intro.
  - **Left on the phone:** `intro_completed` removed and terms accepted, so the app opens on the sync page until "Sonra" or a login.
- **Security check:**
  - New code makes no network calls itself; login goes through the existing, hardened `WebLoginActivity`.
  - Nothing exported. Only a flag and a timestamp are stored.
  - The video is a local raw resource.
- **Open (user):** the policy/terms URLs, pill vs 15px radius, a re-export of the sync video on #060606, and the next screen after the intro.

### 2026-10-28 — Committed intro screens 1 + 2
- **Change:** Committed on branch `redesign`, in the commit that contains this entry: "Redesign: intro welcome + device sync pages". Find it with `git log --oneline -- PROJECT_LOG.md`.
- **Contents:** everything from the "Redesign screen 1", "Intro welcome" device-check and "Redesign screen 2" entries above:
  - IntroActivity + IntroWelcomeFragment + IntroSyncFragment, IntroUi.kt, OnboardingStore, FontSpans
  - bg_intro_glow, the three intro layouts, the sync video in res/raw
  - ds_* colour tokens, intro strings (TR/EN), manifest entry, the MainActivity first-run redirect
- **Process change:** the log entry is now appended *before* committing, so the log ships in the same commit and the working tree is clean afterwards. The 2026-10-28 baseline-commit entry was appended after its commit instead, which is why it stayed uncommitted until now.
- **Kept on purpose / avoided:** Not pushed. Root `*.mp4`, `hp/` and `marmarotay_app_map.html` are still left untracked. Secret scan of the diff came back clean.
