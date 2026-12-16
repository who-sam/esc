# esc improvement pass: work-package plan

## Ground truth from the code
I skimmed the code read-only. These facts correct some of the research inputs:
- **Device-owner restrictions already in `LockdownController.restrictions()` / `apply()`:** ADD_USER, ADD_MANAGED_PROFILE, CONFIG_VPN, CONFIG_DATE_TIME, CONFIG_PRIVATE_DNS, INSTALL_UNKNOWN_SOURCES(_GLOBALLY), USER_SWITCH, private profile, SAFE_BOOT, FACTORY_RESET, DEBUGGING_FEATURES (release builds only), `setUninstallBlocked` and `setUserControlDisabledPackages`.
  - Still missing: DISALLOW_NETWORK_RESET, DISALLOW_CONFIG_LOCALE, `setPermittedAccessibilityServices`, auto-time-required, and a DNS result check with retry.
  - Leave DISALLOW_APPS_CONTROL out. It is far too broad because it covers every app, and `setUserControlDisabledPackages` already does the job.
- **Notifications:** `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED` and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` are already in the manifest, but no notification code exists. There is no WorkManager, Glance or INTERNET dependency. **Rule: add no new dependencies.** Use JobScheduler/AlarmManager, a RemoteViews AppWidgetProvider and TileService. They are all in the platform.
- **Storage:** `EscStorage.saveDailyStats` keeps only 30 days. A calendar, lifetime totals or patterns need new, additive storage.
- **Work in progress:** the uncommitted diff touches EscDeviceAdminReceiver, TamperGuardDetector, PhraseBookProvider, EscAccessibilityService, device_admin_policies.xml and TamperGuardDetectorTest. Each owning package must build on top of that diff and must not revert it. The Roborazzi harness is also uncommitted and working.
- **Live phone:** protection is active. All storage changes must be additive. Never remove or rename existing prefs keys. The schema bump is additive only (KEY_SCHEMA 2→3, new keys only).

## Global rules for every package
- **Neutral wording** everywhere: code, comments, UI and reports. Use "blocked sites", "the habit", "urges", "pages closed". New domain lists stay base64 via `d()`, as they are today.
- **Out of scope:** no focus features (app locks, sessions, schedules). No server, accounts or INTERNET permission. No commits, no git history changes, no adb or phone.
- **Only edit files you own.** If you need something from a file you don't own, write it in your report as a request. Don't edit the file. Deleted files belong to the package that replaces them.
- **Strings:** keep UI text in Kotlin for this pass. Full localization is deferred, see below. Exceptions:
  - Use locale-aware date and weekday formatting through `util/Format.kt`.
  - Use `TextStyle(textDirection = TextDirection.Content)` for user-typed text (why-notes, reasons, journal, words).
  - Use one vocabulary:
    - "Guard" = accessibility service
    - "Uninstall protection" = device admin
    - "Full lockdown" = device owner
    - "Protection" = the whole system
    - "Extra locks"
    - "Friend code"
    - "7-day wait"
  - Use periods, not em dashes, in UI text.
- **New tightening behaviour on the live phone defaults OFF, or becomes an opt-in toggle**, unless the user approves it (see "User decisions").

---

## STAGE 1 (run first; S1-A and S1-B can run in parallel)

### S1-A: Design system
**Owns:** `ui/theme/EscTheme.kt`, `ui/theme/EscComponents.kt`, `ui/theme/EscIcons.kt`, `ui/theme/CodeEntry.kt`, and new `ui/theme/EscTokens.kt`, `ui/theme/EscDialogs.kt`, `ui/theme/EscCharts.kt`, `ui/theme/GrowthArt.kt`.

**Goals:**
1. **Tokens.** `EscSpacing` (xs 4, s 8, m 12, l 16, xl 24, xxl 32), `EscShapes` (small 12, medium 18, large 24), and `EscMotion` (standard 220 ms, emphasized 350 ms; respects the animator duration scale, with a `reducedMotion` composition local). Wire the full Material Typography and Shapes so stock dialogs and sheets pick up brand styles.
2. **Palette.**
   - Keep the calm monochrome look.
   - Add one warm "growth" accent, plus a muted variant, used only for rewards: streak art, milestones, ring, heatmap.
   - Add an amber "attention" role between ok and alert.
   - Fix contrast: inkFaint is decoration and disabled-only. Any informational text uses inkMuted, ≥4.5:1 in both palettes.
3. **New components:**
   - `EscConfirmDialog`, `EscBottomSheet`, `EscCheckboxRow` (toggleable, Role.Checkbox).
   - `EscSwitchRow`: the whole row is toggleable with Role.Switch, and the switch is non-interactive.
   - `InputBox` (moved here from HomeScreen).
   - `StepScaffold`: title as heading, "Step n of m · Label", animated slide between steps, primary/secondary slots, and a `disabledReason` caption.
   - `StatusDot` / `HealthRow`: icon + word + color, never color alone, plus a stateDescription and mergeDescendants.
   - `HealthHero`: a large shield with an animated state for OK / ATTENTION / OFF.
   - `ProgressRing`, `CalendarHeatmap` (a month grid with semantics), `FriendCodeDisplay`, `BulletList`.
   - `GrowthArt(days)`: a Canvas sprout with stages at 1/3/7/14/30/60/90/180/365 days, a static fallback when motion is reduced, and a contentDescription.
4. **Accessibility in existing components:**
   - Buttons allow 2 lines and grow in height.
   - ListRow titles wrap.
   - All touch targets are ≥48 dp: IconAction, Banner action, segmented control (switch to `selectable`).
   - `heading()` on ScreenHeader and SectionLabel.
   - Semantics on TickDial and WeekBars, with an empty state for WeekBars and taps to show values.
5. **Keep existing public signatures source-compatible.** Old call sites must still compile, so add rather than rename. Mark anything deprecated with `@Deprecated` and leave it in place.

**Acceptance:**
- Compiles.
- The existing screenshot tests still render.
- Every new component has a `@Preview`.
- No color-only state anywhere in the theme.

### S1-B: Data, models, health and contracts
**Owns:**
- `model/EscModels.kt`, `data/EscStorage.kt`, `data/EscRepository.kt`, `core/platform/SystemHelpers.kt`, `core/crypto/SecurityUtils.kt`.
- New: `domain/ProtectionHealth.kt`, `domain/Milestones.kt`, `domain/Patterns.kt`, `core/platform/DeviceHealthProbe.kt`, `ui/state/DeviceHealthState.kt`, `util/Format.kt`, `core/notify/EscNotifications.kt` (stub contract only; ownership passes to S2-8).
- New tests: `ModelsTest.kt`, `RepositoryLogicTest.kt`.
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, `build.gradle.kts`: frozen. No new deps.

**Goals (all storage additive, backwards compatible):**
1. **Models.**
   - `SlipEntry(atMs, triggers: Set<SlipTrigger>, note)`. SlipTrigger values: BORED, TIRED, ALONE, STRESSED, LATE_NIGHT, OTHER.
   - `CheckIn(dateIso, pledgedAtMs, mood 1..5?, urges?, note)`.
   - `UrgeEntry(atMs, helped: UrgeTool?)`. UrgeTool values: BREATHING, RIDE_IT_OUT, CALL_FRIEND, REASONS, SWAP.
   - `TamperEvent(atMs, kind: TamperKind, detail)`, with neutral detail text. TamperKind values: SETTINGS_PAGE, APP_INFO, SAFE_MODE, OTHER_BROWSER, ADMIN_DEACTIVATION, GUARD_GAP, DNS_OFF, VPN, ADB_ON, DATA_CLEARED.
   - `ProtectionGap(startMs, endMs)`.
   - `ReminderPrefs(morningPledge=false, morningHour=8, eveningCheckIn=false, eveningHour=21, ongoingStatus=false)`.
   - `ProtectionState` gets: `panicUntilMs`, `friendPhone`, `reasons: List<String>`, `oneTimeCodesLeft`, `looseWindowUntilMs`, and `effectiveBlockAllBrowsers/AppStores/SocialMedia(now)`, where any lock counts as on while panic is active.
   - `EscUiState` gets: slips, checkIns, urgeLog, tamperEvents (cap 300), gaps (cap 50), reminders, `lastCelebratedMilestoneDays`, lifetime counters, and `dailyStats` kept 400 days.
2. **Repository API (the contract stage 2 codes against):**
   - Friend codes:
     - `suspend checkFriendCodeAsync(input): PinCheck` runs PBKDF2 on Dispatchers.Default.
     - `generateOneTimeCodes(count=10): List<String>` stores only salted hashes. It is allowed at activation, or after the master code.
     - `suspend redeemOneTimeCode(input): PinCheck` burns the code and sets `looseWindowUntilMs = now + 15 min`.
     - `hasLooseWindow(now)`.
   - Panic and logging:
     - `startPanicLockdown(durationMs)` accepts 1/3/12/24 h. It only extends and can never be shortened.
     - `recordSlip(triggers, note)` keeps the old `recordSlip()`.
     - `pledgeToday()`, `saveCheckIn(...)`.
     - `recordUrge(helped)`. The old `recordUrgeResisted()` delegates to it.
     - `recordTamperEvent(kind, detail)` must be thread-safe and cheap, because the service calls it off the main thread.
     - `heartbeat(now)` persists lastAlive at most once per 60 s. When the gap is longer than 10 min while protection is active, it appends a ProtectionGap and a GUARD_GAP event.
   - Clock: `tickMonotonic()` accumulates elapsedRealtime deltas and rebases on BOOT_COUNT changes. `ProtectionState.isExitReady` uses both wall clock and monotonic time **behind a flag** (see decision D6). Persist the code lockout with `commit()`.
   - Setters: `setFriendPhone`, `setReasons`, `setReminderPrefs`, `markMilestoneCelebrated`.
   - `setDnsFilter` / `setCustomWords` (removing words) while active: behaviour per decision D5. The API takes `authorized: Boolean`.
3. **Health.**
   - `DeviceHealthProbe.probe(context, state): DeviceHealth` checks:
     - guard on
     - admin on, plus `hasGrantedPolicy(FORCE_LOCK)`
     - device owner
     - DNS filter host matches
     - battery unrestricted
     - notifications allowed
     - secure screen lock
     - adb / adb_wifi off
     - VPN active
     - accessibility shortcut targets include esc (where readable)
     - the hibernation exemption
   - `ProtectionHealth.from(health, state): List<HealthCheck(item, status OK|ATTENTION|FAIL|OPTIONAL, title, detail, fix: HealthFix?)>` and `verdict` FULLY_PROTECTED / ATTENTION(n) / OFF.
   - `@Composable rememberDeviceHealth(resumeTick)` recomputes on resume and on SCREEN_ON.
   - This replaces the 3 duplicate `remember(resumeTick)` blocks. The "Other browsers" row must be computed, not hard-coded true. The safe-mode / device-owner row is OPTIONAL, not FAIL.
   - SystemHelpers adds: `isAdbEnabled()`, `isNotificationPermissionGranted()`, `isVpnActive()`, `openNotificationSettings()`, `openAutoRevokeSettings()`, `requestForceLockRegrantIntent()`, `isPrivateDnsHost()`.
4. **Other new domain files.**
   - `Milestones.kt`: `nextMilestone(days)`, `progressToNext`, `stageFor(days)`.
   - `Patterns.kt`: on-device patterns ("most urges after 23:00", "top trigger") with a minimum of 3 entries, plus clean days this month.
   - `Format.kt`: `formatLongDuration`, `formatDate`, `formatCodeForDisplay`, all using Locale.getDefault().
5. **`EscNotifications` stub.** Declare `ensureChannels(ctx)`, `showStatus(ctx, state)`, `postGuardAlert(ctx, kind)`, `postReminder(ctx, type)`, `showPanicCountdown(ctx, untilMs)` and `cancel...` as no-op bodies so that stage-2 callers compile.

**Acceptance:**
- Unit tests cover:
  - one-time codes are hashed, burned and counted
  - panic only extends
  - effective locks
  - gap detection
  - monotonic + wall exit
  - migration from a schema-2 prefs map keeps every protection key
  - milestone math
  - patterns
- `./gradlew testDebugUnitTest` passes.

---

## STAGE 2 (all parallel, after stage 1)

### S2-1: Shell, navigation, cold start
**Owns:** `MainActivity.kt`, `ui/screens/EscShellScreen.kt` (moves to `ui/shell/EscShell.kt`), `EscApplication.kt`, `res/values{,-night}/themes.xml`, `res/values{,-night}/colors.xml`.

**Goals:**
- **Routes:** URGE (no unlock gate), SETUP (full-screen, from S2-4), UNLOCK, MAIN.
  - Moment routes: SLIP_REFLECT, MILESTONE (S2-6), CHECK_IN.
  - Handle intent extras `open_urge`, `open_checkin`, `open_health` (used by notifications, tile, widget and shortcut).
- **MAIN tabs:** Home / Protection / Progress, with Settings reached from the top-bar icon.
  - Use a SaveableStateHolder and fade-through.
  - NavItem uses `selectable(Role.Tab)` and null icon descriptions.
- **Top-bar pill:** PROTECTED / NEEDS ATTENTION / OFF from `ProtectionHealth.verdict`. Tapping it opens the Protection tab. Give it a role and a stateDescription.
- **Theme flash fix:**
  - Read the theme synchronously before setContent.
  - Call `enableEdgeToEdge` once and set the window background once.
  - Add a SplashScreen via the platform API on 31+ in themes.xml only. No dependency.
- **Milestone trigger:** show MILESTONE once when `stageFor(days) > lastCelebratedMilestoneDays`.

**Contract:** the screens it calls, with signatures fixed here:
- `HomeTab(repo, state, health, onOpenUrge, onOpenProtection, onOpenSetup, onOpenCheckIn, onSlip)`
- `ProtectionTab(repo, state, health, onOpenSetup)`
- `ProgressTab(repo, state)`
- `SettingsScreen(repo, state, health, onBack)`
- `SetupFlow(repo, state, health, onFinished, onExit)`
- `UrgeFlow(repo, state, onClose)`
- `SlipReflectScreen(repo, onDone)`
- `MilestoneScreen(days, onDone)`
- `CheckInSheet(repo, state, onDone)`

### S2-2: Home tab
**Owns:** new `ui/home/*`. Deletes `ui/screens/HomeScreen.kt` at the end. S2-3 and S2-4 may *read* its HEAD version to port code.

**Goals:**
- **Calm Home:**
  1. Hero: GrowthArt + ProgressRing to the next milestone, "23 days clean · 7 days to 30", best streak, lifetime clean days. The number is capped and does not scale at large font sizes. Merged semantics.
  2. The "I'm having an urge" button.
  3. A compact health card: verdict + "See details", which goes to the Protection tab.
  4. A Today card: pledge done/pending, check-in pending. Optional; skipping is harmless.
  5. Rotating why-note / reasons card.
  6. An "I need a hard stop" entry that opens the panic sheet. The sheet is owned by S2-3, as `PanicSheet`, exposed from `ui/protection`.
  7. "I slipped" as a tertiary text button, which goes to SLIP_REFLECT.
- **No-protection state:** a welcoming card that leads to setup, not "0 DAYS CLEAN".
- **Gap banner:** "Protection was off for 2 h yesterday" from `gaps`.

**Acceptance:**
- No status lists, sheets or setup on Home.
- Every file under 300 lines.
- TalkBack reads the hero as one node.

### S2-3: Protection tab
**Owns:** new `ui/protection/*`: ProtectionTab, HealthChecklist, ExtraLocksCard, PanicSheet, WordsSheet, DnsCard, DeviceOwnerSheet, FriendCodeCard, OneTimeCodesSheet, TurnOffCard + ExitSheet, HowEscProtectsSheet.

**Goals:**
- **Health checklist:** a HealthHero plus the checklist. Every row has a live state and a Fix action, using the probe's `HealthFix` intents. Rows include:
  - DNS fix: reopen the Private DNS steps with copy-hostname, and fix the wording ("phone-wide setting").
  - Force-lock re-grant.
  - Notifications.
  - Hibernation.
  - adb-on warning.
  - Device owner as OPTIONAL with an "Optional upgrade" label. This merges the "Close the last hole" card.
- **Extra locks:** use `EscSwitchRow`. "Locked while protection is on" shows inside the row. One `ExtraLockConfirmDialog` is driven by an enum.
- **Panic switch:** 1/3/12/24 h. The confirm text says it can't be ended early. A live countdown is shown, and `EscNotifications.showPanicCountdown` is called.
- **Words sheet:**
  - scrolls, chips in a FlowRow
  - the IME Done action adds a word
  - duplicate feedback
  - a lock icon while active
  - corrected scope text: "address bar and search boxes in apps"
- **Device-owner sheet:** copyable command, "Nothing is erased" banner, and a live success state.
- **Friend code:**
  - Replace the code (gated by the current code).
  - One-time codes: generate, show remaining, share the sheet via ACTION_SEND.
  - Redeem a one-time code to open a 15-minute window for loosening actions (D5).
- **Turn off:** a quiet collapsed row.
  - Code input auto-hyphenates every 5 characters, shows a counter, and runs `checkFriendCodeAsync` with the button disabled while it runs.
  - The 7-day wait needs a typed sentence (paste blocked) and shows a TickDial countdown.
  - "Cancel the wait" comes first.
  - Offer "Tell my friend" (prefilled `smsto:` or share intent) when the wait starts.
- **"How esc protects you" sheet:** each layer gets what it does, what it can't do, and its live status.

**Acceptance:**
- Every disabled button shows its reason.
- No feature is reachable only after entering the code, except replacing the code.

### S2-4: Unified setup wizard
**Owns:** new `ui/setup/*`, `ui/onboarding/UnlockScreen.kt`. Deletes `ui/onboarding/OnboardingScreen.kt`.

**Goals:** one wizard replaces onboarding plus the setup inside Home. It uses `StepScaffold` with "Step n of m" and saves its step across process death.

**Steps:**
1. Welcome + "Everything stays on your phone".
2. Your why: why-note plus optional extra reasons, and an optional friend phone number.
3. Pledge: a typed pledge or a simple Canvas signature, with a haptic.
4. **Live permissions checklist.** Rows turn green on return, with a check-mark pop:
   - guard, with the "greyed out?" help
   - uninstall protection
   - battery + the phone-maker step
   - notifications
   - secure screen lock (D2)
   - USB debugging off (warning)
   - hibernation exemption
5. DNS.
6. Extra locks (optional, all default off).
7. Friend code: shown once with Copy/Share.
   - The friend reads back the last 4 characters to confirm.
   - Warn that it can't be recovered.
   - Optionally generate one-time codes.
8. Optional device-owner explainer (skippable).
9. Confirm → activate.
10. Test drive: "Open a blocked site in Chrome now".
11. Done → Home.

**Existing users:** already-onboarded users with protection on never see the wizard again. `setupOpen` only ever comes from the shell route.

UnlockScreen gets a visual polish only.

**Acceptance:**
- No permission is asked for twice.
- Skipping the guard is impossible past step 4, with a stated reason.

### S2-5: Progress tab
**Owns:** new `ui/progress/*`. Deletes `ui/screens/ProgressScreen.kt`.

**Goals:**
- **Calendar and milestones:** a month CalendarHeatmap (clean days filled, slip days marked softly) and a milestone track.
- **Numbers:**
  - "Clean days this month 27/30", lifetime totals.
  - A 7-day chart in the new accent with an empty state ("Nothing closed this week").
  - 3 equal stat tiles with wrapping labels, and no duplicate streak card.
- **Insights and timeline:** "What works for you" (UrgeTool counts) and "Patterns" (from `Patterns.kt`, shown after 3 or more entries). A tamper timeline from `tamperEvents` and `gaps`, with neutral lines such as "Today 23:14 · App info for esc closed".
- **Sharing:** a weekly report / progress card rendered to a bitmap and shared through ACTION_SEND with neutral text. Use FileProvider? No: share text plus an image through MediaStore-free `ACTION_SEND` with a cache-dir content URI. That requires a manifest provider, so S2-5 asks S2-8 for it. **Fallback: share text only.**
- Locale weekday labels.

### S2-6: Urge, slip and moments
**Owns:** `ui/screens/UrgeScreen.kt` (moves to `ui/urge/*`), new `ui/moments/*` (SlipReflectScreen, MilestoneScreen, CheckInSheet), `ui/overlay/NoticeOverlayScreen.kt`, `service/BlockOverlayManager.kt`.

**Urge flow:**
- **Breathing:** a 60 s guided step. The circle grows and shrinks in 4-4-6 time, with optional haptics, and respects reduced motion.
- **Ride it out:** a timer with a "Did it pass?" prompt. Not a notification; it is shown in-screen. When the screen is left, `EscNotifications.postReminder(RIDE_OUT)` fires at 15 min.
- **Call my friend:** ACTION_DIAL, shown only if a phone number is set.
- **Reasons:** rotating reasons.
- **Swap actions:** tappable, and the step that helped is logged through `recordUrge(helped)`.
- **"I need a hard stop":** opens the panic sheet from S2-3.
- The "It passed" button shows its countdown inside the button.
- Consistent units and labels.

**Moments:**
- **SlipReflect:** a calm screen with no reset banner. Optional trigger chips, time of day and a note. It shows lifetime and month totals that stay intact.
- **Milestone:** a one-time celebration with a haptic.
- **CheckIn:** mood 1-5, urges, a one-line note.

**Notice overlay:**
- No tap-anywhere dismissal; ignore taps for the first 700 ms.
- Full-width OK button.
- Add context: "Still clean for 12 days".

### S2-7: Settings
**Owns:** `ui/screens/SettingsTabScreen.kt` (moves to `ui/settings/*`), `core/platform/SelfUpdater.kt`, `core/platform/OemBackgroundHelper.kt`.

**Goals:**
- **Sections:** Privacy, Reminders, Appearance, Updates, About.
  - Guard rows move to the Protection tab.
  - Reminders: morning pledge, evening check-in, an ongoing status notification. All default off. They call `setReminderPrefs`, which S2-8 schedules.
  - Appearance: keep System as the default.
  - Updates: collapsed into a row that opens a sheet. The self-update friend gate depends on D4.
  - About / How esc works: the privacy promise and a no-internet note.
- Use a snackbar instead of the top banner.
- Fix the `adminOverride` flicker.

### S2-8: Background and system surfaces
**Owns:** `AndroidManifest.xml`, `core/receiver/BootReceiver.kt`, `core/notify/EscNotifications.kt` (takes it over from the S1-B stub), new `core/notify/ReminderScheduler.kt`, `core/watchdog/GuardWatchdogJob.kt` (JobService), `core/surface/UrgeTileService.kt`, `core/surface/EscWidgetProvider.kt` (RemoteViews), `res/layout/widget_*.xml`, `res/xml/widget_info.xml`, `res/xml/shortcuts.xml`, `res/drawable/ic_stat_*.xml`, `res/values/strings.xml` (for shortcut and tile labels), and a FileProvider entry + `res/xml/file_paths.xml` for S2-5.

**Goals:**
1. **Notifications:**
   - Channels: status (low), alerts (high), reminders, panic.
   - An ongoing "Protected · 12 days" notification with an "I'm having an urge" action. Opt-in, see D7.
   - A high-priority "esc's protection is paused, tap to turn it back on" alert when the guard is off while active.
2. **GuardWatchdogJob:** a periodic job (15 min) plus a check on BOOT_COMPLETED / LOCKED_BOOT_COMPLETED / MY_PACKAGE_REPLACED. It:
   - verifies the guard
   - calls `heartbeat` and `tickMonotonic`
   - posts an alert and records a GUARD_GAP event
   - checks DNS / adb / VPN and records events, alert only
3. **Reminders:** morning and evening, scheduled through AlarmManager inexact alarms. **No SCHEDULE_EXACT_ALARM.**
4. **Quick access:**
   - Quick Settings tile "Urge help", a 2×1 widget (streak + Urge button) and a static shortcut "I'm having an urge".
   - All three open MainActivity with `open_urge`, with no unlock gate.

**Acceptance:**
- No new permissions beyond those already declared.
- The manifest diff is reviewed in the report.

### S2-9: Accessibility service hardening
**Owns:** `service/EscAccessibilityService.kt`, `domain/MultiWindowDetector.kt`, `res/xml/accessibility_service_config.xml`.

**Goals (from the core audit):**
1. **Safe mode on the lock screen:** run the System UI / android safe-mode check *before* the locked/screen-off early return.
2. **Tamper debounce:** always perform BACK/HOME. Debounce only the notice, vibration and stats, with separate timestamps per category, including the content paths.
3. **Background thread:** do tree walks on a HandlerThread and post only `performGlobalAction` to the main thread.
   - Fetch windows once per evaluation.
   - Rescan Chrome page text only when the URL text or window changes, or on STATE_CHANGED.
   - Watchdog runs at 1 s while a monitored package or browser is in front, otherwise 5 s.
   - Move `syncLockdown` to an executor.
4. **All displays:** use `getWindowsOnAllDisplays()` on API 30+.
5. **Split-screen:** if the offending window isn't focused, press HOME instead of BACK.
6. **Effective locks:** use `effective*` locks, so the panic switch is enforced.
7. **Logging:** call `recordTamperEvent(kind, detail)` and `heartbeat()` per tick (it is throttled in the repository).
8. **DNS-off and VPN:** close Chrome and show a notice if the family DNS is off or a VPN is active, per D3. Otherwise only log the event.
9. **Pass new inputs to S2-10:** view IDs, package name, and the `isStale` flag.

**Contract with S2-10:** `TamperGuardDetector.evaluateScreen(pkg, texts, viewIds: Map<String,String>, phrases, stale: Boolean)`, and `ContentFilter.check` signatures unchanged.

### S2-10: Detection rules
**Owns:** `domain/TamperGuardDetector.kt`, `domain/PhraseBook.kt`, `core/platform/PhraseBookProvider.kt`, `domain/ContentFilter.kt`, `domain/SocialMedia.kt`, `test/.../TamperGuardDetectorTest.kt`, `test/.../ProtectionTest.kt`.

**Goals:**
- **App info / app storage for esc:** detect by view ID (`entity_header_title` == "esc", the package name), so detection doesn't depend on language.
- **Fail closed while stale:** expose `PhraseBookProvider.isStale`. While stale, a monitored Settings page that mentions esc counts as tamper.
- **New guarded pages and packages:**
  - Advanced Protection page.
  - `com.android.vpndialogs`.
  - The accessibility "Edit shortcuts" page when it mentions esc.
  - Wellbeing and permission-controller pages that mention esc.
  - The per-app language page for Chrome / esc.
  - The System UI "Allow USB debugging?" dialog.

  All of these follow D3.
- **Translations:** add "Deactivate & uninstall" to TRANSLATION_SOURCES.
- **Chrome secure-DNS without language:** an editable field with an `https://` hint inside Chrome settings.
- **Faster rescan:** use `getIdentifier` first; skip the rescan for unrelated package broadcasts. The broadcast filter is exposed as `PhraseBookProvider.isSourcePackage(pkg)` for S2-9.
- **ContentFilter:**
  - Fix the recovery-word loophole: the pair layer is never skipped when a subject is present.
  - Precompile the regex.
  - Full check for in-app titles in the form "<query> - <engine>".
- **Tests:**
  - unknown-language page
  - view-ID App info
  - recovery-word cases
  - the new pages

### S2-11: Device policy
**Owns:** `core/policy/LockdownController.kt`, `core/receiver/EscDeviceAdminReceiver.kt`, `res/xml/device_admin_policies.xml`.

**Goals:**
- **Admin receiver:**
  - Minimal cold path in `onDisableRequested`: read one boolean straight from device-protected prefs, without building the repository.
  - Override `onDisabled` to record ADMIN_DEACTIVATION, post an alert and request re-activation.
- **DNS:** check the `setGlobalPrivateDnsModeSpecifiedHost` result and retry on `NetworkCallback.onAvailable`. Expose `lastDnsApplyResult` for the health row.
- **Restrictions:** add DISALLOW_NETWORK_RESET, DISALLOW_CONFIG_LOCALE, `setPermittedAccessibilityServices(esc + system)` and auto-time-required, **each behind its own flag that defaults OFF** (D1). `release()` lifts all of them.
- **Threading:** move `apply` / `hideOtherBrowsers` onto the existing `io` executor.

---

## Integration step (orchestrator, after stage 2; owns `test/.../screenshots/ScreenshotTest.kt`)
- Fix cross-package compile errors.
- Update the screenshot test for the new routes:
  - Home on/off, Protection, health with gaps, setup steps 1/4/7, urge breathing, slip reflect, milestone, progress with heatmap, settings, panic sheet, notice.
  - Each in light, dark and font scale 2.0.
- Grep all changed files for non-neutral wording.
- Run the full test suite.

## Commands
Run from `/home/whosam/workspace/escape/escape`. JDK 21 comes from gradle.properties.

- Compile check: `./gradlew :app:compileDebugKotlin`
- Unit tests: `./gradlew testDebugUnitTest`
- Build: `./gradlew testDebugUnitTest assembleDebug`
- Screenshots: `./gradlew recordRoborazziDebug --tests 'app.esc.hell.screenshots.*'`, output in `app/build/outputs/roborazzi/`

Parallel agents share one tree:
- Only one Gradle run at a time; serialize with the Gradle lock.
- Compile errors in files you don't own are expected until integration. Report them; don't fix them.

## User decisions needed (each changes the live phone; default shown)
- **D1 (S2-11): new device-owner restrictions, default OFF.**
  - Network reset.
  - Locale change. This blocks changing the phone language, but it closes the phrase-book trick.
  - Permitted accessibility services. Other apps' accessibility services can't be turned on.
  - Auto-time required.
- **D2 (S2-4/S1-B): require a secure screen lock to start protection, default OFF.** Without one, lockNow adds no friction. It applies only to new activations.
- **D3 (S2-9/S2-10): new fail-closed guard rules, default "alert/log only" until approved.**
  - Close Chrome while DNS is off or a VPN is up. The risk is captive portals.
  - Back out of the VPN consent dialog, Advanced Protection, Edit-shortcuts, per-app language, Wellbeing pause and USB-debug dialogs.
  - Stale-phrase-book fail-closed.
  - View-ID App info blocking may also block App info pages the user needs for other reasons. It is scoped to esc's own page.
- **D4 (S2-7): self-update requires the friend code while protection is on, default OFF.** The user updates the live phone this way.
- **D5 (S1-B/S2-3): loosening needs the friend code, a one-time code or a 24 h delay** while protection is on (DNS provider change, removing blocked words). Default: on for new installs, ask for the live phone.
- **D6 (S1-B): the 7-day wait also needs 7 days of monotonic time, default OFF.** Time while the phone is powered off wouldn't count, so the wait can run longer.
- **D7 (S2-8): ongoing status notification and reminders, default OFF.** The guard-paused alert is always ON, because it only informs.
- **D8: force-lock re-grant prompt.** Running ACTION_ADD_DEVICE_ADMIN again on the test phone shows a system dialog. It isn't irreversible, but the user should expect it.
- **D9 (S1-B): "data was cleared" locked state, default OFF.** If prefs are wiped while the admin or guard is still active, it enters a locked state that only the 7-day wait ends.
- The panic switch is user-started each time and can't be undone during its timer. The confirm screen must state this plainly.

## Deferred (with reason)
- **Full strings.xml extraction + Arabic translation + RTL unlock:** it touches every UI file and would collide with parallel packages. Do it as a single-owner pass afterwards. For now, Content text direction and locale dates only.
- **Auto-SMS through SEND_SMS:** a new sensitive permission. The prefilled `smsto:` or share intent covers the need.
- **TOTP friend seed:** a weaker threat model than hashed one-time codes.
- **Personal photo in urge help:** needs photo-picker storage and handling. Low value for the cost now.
- **Glance widget:** would add a dependency. A RemoteViews widget is used instead.
- **AdvancedProtectionManager API watch, Wellbeing "pause app" behaviour, app-storage page text:** these need checks on the device first. Only the detection rules are included (D3).
- **WebView browsers that don't register for links (full in-app check beyond page titles):** medium value, high false-positive risk. Revisit after S2-10.
- **Dark as the default theme:** would change existing users' look. Keep System.
- **Hardware-key safe boot:** can't be blocked without device owner. Covered by GUARD_GAP and ADMIN_DEACTIVATION logging.
- **Focus features of any kind:** out of scope by rule.

## USER DECISIONS (FINAL, 2026-12-10) — these override the defaults above
- Correction: esc is currently UNINSTALLED from the phone. There is NO live state. User chose "start clean": storage does NOT need backward compatibility or migration tests. Keep the code simple; you may restructure prefs keys freely (bump schema, clear old).
- D1 device-owner restrictions: ON (when protection active + device owner): DISALLOW_NETWORK_RESET, DISALLOW_CONFIG_LOCALE, auto-time required. NOT wanted: setPermittedAccessibilityServices (leave out). No flags needed for the chosen ones; apply them like the existing restrictions, lifted by release().
- D2 secure screen lock required to START protection: YES (new activations; setup wizard step enforces it with a clear reason + button to open lock-screen settings).
- D3 guard rules: ALL YES — close Chrome while family DNS is off or a VPN is up (show a notice explaining how to fix; allow a short grace for captive portals is NOT required but nice: e.g. only act after the DNS has been off for >60s); back out of VPN consent dialog, "Allow USB debugging?" dialog, accessibility "Edit shortcuts" page mentioning esc, Digital Wellbeing / permission-controller pages mentioning esc, Advanced Protection page, per-app language for Chrome/esc; fail-closed while phrase book is stale; view-ID App-info detection for esc.
- D4 self-update from file needs the friend code while protection is on: YES.
- D5 loosening (remove blocked words, change DNS provider, switch off extra locks where currently allowed) needs friend code OR one-time code OR a 24 h delay: YES.
- D6 7-day wait also requires 7 days of monotonic (phone-on) time: YES.
- D7 reminders + ongoing status notification: default OFF (user opt-in in Settings). Guard-paused alert: always ON.
- D9 "data cleared" locked state: OFF (not requested).
- Old files: since compat isn't needed, obsolete code paths may be removed outright.
