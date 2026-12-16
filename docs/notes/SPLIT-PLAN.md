# Plan: split esc into two apps

Status: **done 2026-12-09.** Steps 0–8 implemented, step 9 device-tested on a Pixel 10a with protection on. Extra locks (every browser, app stores, social media) were added on top.

## Goal

esc becomes a quitting app only. Everything about focus (app locks, focus sessions, schedules,
the master PIN, PIN/friction/strict block screens) leaves it. That work goes into a second app,
built later.

| | **esc** (this repo, now) | **focus app** (later) |
|---|---|---|
| Package | `app.esc.hell` (unchanged, so 1.1.2 installs upgrade in place) | new package, e.g. `app.esc.focus` |
| Signing | same `release.jks` | same key (lets them share code/updates later) |
| Version | 2.0.0 (versionCode 5) | 0.1.0 |
| Features | protection (DNS, Chrome filter, other browsers, anti-tamper, device owner), streak, urge help, why-note, friend code / 7-day exit | app locks, focus sessions, schedules, PIN / friction / strict overlays, split-screen detection |

Decisions already made:
- **Opening esc:** the master PIN is dropped. Opening esc asks for the **phone's own unlock**
  (fingerprint / face / PIN) when the phone has a secure lock screen. A Settings switch turns this
  on or off; it is on by default. The friend code still guards turning protection off.
- Focus code is **not deleted from history**. Tag the current commit before removing anything.

## Step 0: keep the focus code

```sh
git tag combined-1.1.2 2ac19c4      # last version with both halves
git push origin combined-1.1.2
```

The focus app starts from this tag later.

## Step 1: delete the focus-only files

- `ui/screens/FocusTabScreen.kt`
- `ui/screens/AppsTabScreen.kt`
- `ui/screens/SchedulesTabScreen.kt`
- `ui/screens/AppPicker.kt`
- `domain/LockPolicyEngine.kt`, and `test/.../LockPolicyEngineTest.kt`

## Step 2: models and storage (`model/EscModels.kt`, `data/EscStorage.kt`)

1. Remove `StrictnessMode`, `FocusSession`, `BlockSchedule`, `AppLockRule`, `BlockSource` and
   `BlockDecision`.
2. `EscUiState` loses these fields: `isPinConfigured`, `activeSession`, `schedules`,
   `appLockRules`, `antiTamperEnabled`, `pinGraceMinutes`, `showSystemApps`,
   `isProtectionEnabled`, `totalSessionsCompleted`.
3. `EscUiState` gains `requireDeviceUnlock: Boolean = true`.
4. `DailyStat` keeps `urgesResisted` and `contentBlockedCount`, and gains `tamperBlockedCount`
   (Settings / safe mode / other-browser stops). Remove `blockedCount`,
   `splitScreenBlockedCount`, `focusMinutesCompleted`, `walkAwayCount` and `frictionUnlockCount`.
5. Storage: delete the getters and setters for the removed state.
6. **Migration:** add `KEY_SCHEMA = 2`. On first load with a lower schema, remove these prefs
   keys: PIN hash, PIN lockout, pin grace, show system apps, anti-tamper, protection-enabled,
   active session, app rules, schedules, schedules-seeded and total sessions.
   - Leave every protection key **unchanged**: friend-code hash, code lockout, protection JSON,
     hidden packages and onboarding-done. Then an upgrade keeps protection running with no gap.
   - A focus session or schedule that is running during the upgrade simply ends. That's
     acceptable.

## Step 3: repository (`data/EscRepository.kt`)

1. Remove the master PIN (`setMasterPin`, `checkMasterPin`, `_pinLockout`, `PinCheck` is still
   used by the friend code, so keep that type).
2. Remove the PIN / friction unlock grants and `currentlyPinUnlockedPackage`.
3. Remove the focus sessions (`startFocusSession`, `checkAndCompleteExpiredSession`,
   `cancelActiveSessionEarly`), the app locks, schedules and `evaluatePackage`.
4. Remove `isStrictLockCurrentlyEnforced` and `isPackageStrictLockedNow`.
5. Remove `setAntiTamperEnabled`, `setPinGraceMinutes` and `setShowSystemApps`.
6. `isAntiTamperActiveNow()` becomes `protection.active`. It keeps the
   `beginSystemSettingsVisit` grace, which only covers screens esc itself opens during setup.
7. `hasAnyEnforcement()` becomes `protection.active`.
8. `onWallClockChanged()` keeps only the protection shift (exit timer and streak).
9. `skipNextPinGateUntilMs` becomes `skipNextUnlockUntilMs`, which the phone-unlock gate uses
   after esc opens system settings.
10. Add `recordTamperBlocked()` and `setRequireDeviceUnlock(Boolean)`.

## Step 4: accessibility service (`service/EscAccessibilityService.kt`)

1. `evaluate()`:
   - When protection is off, return at once. The service then does no work.
   - When it is on, run `checkTamper` and then `checkProtection`.
   - Delete everything after them: `analyzeWindows`, the decisions, `handleMultiWindow`,
     `recordBlockDebounced`, the launcher-visible PIN logic and `physicalDisplaySize`.
2. Remove the `onVerifyPin`, `onFrictionCompleted` and `onGoHome` listener methods. Keep
   `onOpenUrgeHelp` and `onDismissNotice`.
3. `checkTamper` currently builds a `BlockDecision(strictness = STRICT)` to show its overlay.
   Switch it to `showProtectionNotice(...)`, like `checkProtection` does, and call
   `recordTamperBlocked()`.
4. `domain/MultiWindowDetector.kt`: keep `captureSnapshots`, `WindowSnapshot` and the `TYPE_*`
   constants. Delete `analyzeWindows`, the split-screen / PiP logic and
   `DEFAULT_SYSTEM_EXCLUDED_PACKAGES`, unless they are still used. Trim
   `MultiWindowDetectorTest` to match.
5. Remove the IME and launcher package sets if nothing uses them any more.
6. `res/values/strings.xml`: change `accessibility_service_description` to
   "Keeps blocked sites closed in Chrome, keeps other browsers closed, and stops protection from being switched
   off in Settings while it's on." This text is shown on the system accessibility page.

## Step 5: overlays

1. `service/BlockOverlayManager.kt`:
   - `OverlayPayload` drops `strictness` and `remainingMs/totalMs`.
   - Only the notice layout stays (`OverlayAlertKind.NOTICE`, `CONTENT_BLOCKED`). Remove
     `STANDARD_BLOCK`.
   - Drop the `pinLockout` constructor parameter.
2. `ui/overlay/BlockOverlayScreen.kt`:
   - Keep `NoticeOverlayScreen`, which has the "Ride it out" button.
   - Delete `BlockOverlayScreen`, `StrictBody`, `PinBody`, `FrictionBody`, `PromiseStage` and
     `ReasonOption`.
   - Rename the file to `NoticeOverlayScreen.kt`.

## Step 6: UI

### Navigation (`ui/screens/EscShellScreen.kt`)

- `EscTab` becomes **Home · Progress**. Settings stays behind the gear.
- Remove the installed-apps loading (`InstalledAppsProvider.loadInstalledApps`).
- Keep `InstalledAppsProvider.getAppLabelByPackage` for the "X is off" notice and delete the
  rest of that file.

### Home (`ProtectTabScreen.kt`, renamed `HomeScreen.kt`)

- Keep the content: streak hero, why-note, protection card, setup flow, exit/wait, words, DNS,
  device owner and private space.
- Add a large **"I'm having an urge"** button near the top. It opens `UrgeScreen`; today it is
  only reachable from notices.

### Progress (`StatsTabScreen.kt`, renamed `ProgressScreen.kt`)

- Current streak, best streak, slips and the clean-since date.
- 7-day bars of pages closed and urges ridden out.
- Tiles: urges ridden out, pages closed, bypass attempts stopped (`tamperBlockedCount`).
- Remove the blocked / focused / walked-away / split-screen / sessions tiles.

### Settings (`SettingsTabScreen.kt`)

1. Remove the "Security" section (PIN grace, Change master PIN) and the standalone "Anti-tamper"
   switch, which now follows protection.
2. Add, under a "Privacy" section, **"Ask for phone unlock to open esc"** (`EscSwitch`, on by
   default). Disabled with a note when the phone has no secure lock screen.
3. Keep Guard, OEM background, Updates and Appearance.

### Onboarding (`ui/onboarding/SetupGateScreen.kt`, renamed `OnboardingScreen.kt`)

1. The steps become: Welcome, then Guard (accessibility), then Reliability (battery / OEM).
   Remove the PIN step.
2. New welcome copy is quitting only, e.g. "Quit for real. esc keeps it off
   this phone, and only a friend's code can turn that off."
3. The last step ends on Home, where protection setup starts.
4. Delete `CreatePinStep`, `VerifyPinPad` and `PinGateScreen`.
5. Keep `lockoutMessage` / `rememberLockoutRemaining`, because the friend-code entry uses them.
   Move them to `ui/theme/EscComponents.kt` or a small `CodeEntry.kt`.
6. `ProtectTabScreen` imports `lockoutMessage` / `rememberLockoutRemaining` from
   `ui.onboarding`; update those imports. `PinPad` (in `EscComponents.kt`) isn't used by the
   friend-code UI, so delete it with the PIN screens.

## Step 7: phone-unlock gate (`MainActivity.kt`)

- Screens: `URGE, ONBOARDING, UNLOCK, MAIN`. `GATE` (the PIN) becomes `UNLOCK`.
- `UNLOCK` is shown when all of these are true:
  - `requireDeviceUnlock` is on;
  - `KeyguardManager.isDeviceSecure`;
  - the app isn't already unlocked this time in the foreground;
  - `now > skipNextUnlockUntilMs`.
- `UNLOCK` shows the wordmark and an "Unlock" button. It starts the prompt automatically on
  resume.
- Prompt:
  - **API 30+:** framework `android.hardware.biometrics.BiometricPrompt` with
    `setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)`. No new dependency, and it
    works with `ComponentActivity`.
  - **API 26–29:** `KeyguardManager.createConfirmDeviceCredentialIntent(...)` through
    `rememberLauncherForActivityResult`.
- Re-lock when the app goes to the background (`ON_STOP`), as the PIN gate does today.
- **The Urge screen never needs unlocking.** Opening esc from a "Ride it out" notice goes
  straight to `UrgeScreen`; this already happens because `urgeOpen` is checked first, so keep
  that order.

## Step 8: other code

1. `core/receiver/BootReceiver.kt`: remove `checkAndCompleteExpiredSession` and the strict log.
   Keep `syncLockdown()`.
2. `core/crypto/SecurityUtils.kt`: remove the PIN helpers (`sanitizePin`, `verifyPin`,
   `hashPin` if present). Keep the friend code and `verifySecret`. Update `SecurityUtilsTest`
   to match.
3. `ui/theme/EscIcons.kt`: remove the icons only the deleted tabs used.
4. Manifest:
   - Keep `QUERY_ALL_PACKAGES`; browser detection and hidden-space apps need it.
   - Keep `BIND_DEVICE_ADMIN`, the boot receiver and `REQUEST_INSTALL_PACKAGES`.
   - Change `device_admin_description` to "Keeps esc from being uninstalled while protection is
     on."
5. Change `app_tagline` to something quit-focused, or remove it if unused.
6. `README.md`: rewrite the intro as a quitting app and remove the focus features. Mention the
   focus app as "coming separately".
7. `app/build.gradle.kts`: versionCode 5, versionName "2.0.0".

## Step 9: verify (with the phone connected, user present)

1. Run `./gradlew testDebugUnitTest`. ProtectionTest, SecurityUtilsTest and the trimmed
   MultiWindowDetectorTest must pass.
2. Release build: `./gradlew assembleRelease -x lintVitalAnalyzeRelease -x lintVitalReportRelease -x lintVitalRelease`.
3. **Upgrade test first.** The phone has 1.1.2 at onboarding; protection is off there, so this
   is safe.
   1. Install 2.0.0 over it with `adb install -r`.
   2. Check that it opens, onboarding no longer asks for a PIN, and the old prefs are migrated.
4. Turn protection on with a throwaway friend code, then check that:
   - Chrome blocks a blocked search.
   - A second browser gets closed.
   - Settings › Accessibility › esc is blocked.
   - The power-menu safe mode prompt is dismissed.
   - The phone-unlock gate appears, and the Urge screen opens without unlocking.
5. Turn protection off with the code.
6. Build `~/esc-2.0.0.apk` for the friend. It installs over their 1.1.2 because it has the same
   key and a higher versionCode.
7. Commit, as "Make esc quitting only; focus features move to a separate app", and push. Only
   do this after the user OKs it.

## Later: the focus app

Start from the `combined-1.1.2` tag. Recommended layout:
- The same repo, with a Gradle module `:focus` (package `app.esc.focus`) next to `:app`.
- A shared `:core` module for the theme and components, the overlay host, `SecurityUtils`,
  `SelfUpdater` and `OemBackgroundHelper`.
- Make that extraction the first task of the focus work, not part of this split.

Both apps can share the accessibility-service approach, but each needs its own service, because
Android asks the user to enable each app's service separately.
