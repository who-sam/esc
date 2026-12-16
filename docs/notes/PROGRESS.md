# Improvement pass: progress (updated 2026-12-17)

All work below is merged into `main` (esc 3.1.1, versionCode 8; esc lock 1.0.0), released on GitHub as v3.1.1.

## 1. The reboot gap (done)

**What happened:** right after a reboot, esc's guard (the accessibility service) started slowly. During that window, device admin was deactivated and esc was uninstalled. The phone is in English, so the cause was the guard's startup delay, not missing translations.

**Fixes:**
- **Screen lock on deactivation.** If deactivation is requested while protection is on, `EscDeviceAdminReceiver.onDisableRequested` calls `lockNow()`. This needs the new `force-lock` admin policy, so the device admin must be activated fresh.
- **Language-independent warning marker.** The deactivate confirmation shows esc's own warning text, and the guard backs out of that dialog in any language.
- **Older translations used while new ones load.** If Settings' translated text is being rebuilt, esc keeps using the previous saved set instead of falling back to English only.
- **Immediate check.** The guard checks the screen as soon as it connects.

**The real fix is device owner.** Agreed plan:
1. Disable WhatsApp for about a minute (`pm disable-user com.whatsapp`, then `pm enable`). Chats aren't touched.
2. Sign out of Google, run `dpm set-device-owner`, then sign back in.

## 2. Big improvement pass (built and reviewed)

The plan and the user's final decisions are in `docs/notes/IMPROVEMENT-PLAN.md`, in the "USER DECISIONS (FINAL)" section.

**Decisions:**
- **Device owner adds:** blocks on network reset and language change, and automatic time is required. Other apps' accessibility services are NOT blocked.
- **Guard:**
  - Closes Chrome if the family DNS has been off for more than 60 seconds or a VPN is on.
  - Backs out of the VPN permission dialog, the USB-debugging dialog, the accessibility shortcut page, Digital Wellbeing pages and the Advanced Protection page.
  - Blocks when unsure while its translations are loading.
  - Detects esc's App info page by screen element, so it works in any language.
- **Loosening** (removing words, changing the DNS provider) needs the friend code, a one-time code (which opens a 15-minute window) or a 24-hour wait.
- **Updating esc from a file** needs the friend code while protection is on.
- **A secure screen lock** is required to start protection.
- **The 7-day wait** also needs 7 days of phone-on time.
- **Reminders and the ongoing notification** are off by default. The "guard paused" alert is always on.
- **Clean start:** no compatibility with old stored data.

**Built:**
- **Design system:** spacing, shape and motion tokens, a warm growth accent and an amber attention color, contrast fixes, GrowthArt, ProgressRing, CalendarHeatmap, HealthHero, StepScaffold, dialogs and sheets, and accessibility fixes (48dp touch targets, headings, TalkBack semantics, large-font layouts).
- **Data:** slips with triggers, check-ins, an urge log, a tamper-event log, protection-gap detection, milestones, patterns, one-time codes, the hard stop (panic), loosening requests, monotonic time, and a device health probe feeding a protection-health verdict.
- **Shell:** Home / Protection / Progress tabs, Settings from the top bar, a status pill (Protected / Needs attention / Off), and a fix for the theme flash at start.
- **Home:** growth art in a progress ring, the urge button, a one-line health status, the Today card (pledge and check-in), reasons, and a banner when protection had a gap.
- **Protection tab:** a live health checklist with Fix actions, the hard stop (1 to 24 hours, can't be ended early), extra locks, the blocked-words sheet, the DNS card, the full-lockdown sheet, friend code and one-time codes, loosening, turn off, and "How esc protects you".
- **Setup:** an 11-step wizard (why, pledge, live permissions checklist, DNS, locks, friend code with read-back, lockdown explainer, test drive).
- **Urge help:** breathing (4-4-6), ride it out with a 15-minute follow-up, call my friend, reasons, swap activities. Plus slip reflection, milestone celebration and check-in screens, and a calmer notice overlay.
- **Progress:** calendar, milestones, stats, what works for you, patterns, the tamper timeline, and text sharing.
- **Settings:** privacy, reminders, appearance, updates (gated by the friend code), about.
- **Background:** notification channels, the "guard paused" alert, a watchdog job every 15 minutes, reminders on inexact alarms, a Quick Settings tile, a widget and an app shortcut.
- **Protection engine:** screen scans off the main thread, all displays, split-screen handling, use of the hard-stop locks, tamper and heartbeat logging, the new pages, detection by screen element, a fix for a loophole in the recovery-word rule, and precompiled patterns.
- **Device policy:** the new restrictions, DNS retry, and a minimal cold path in the admin receiver.

**Status at stop:**
- `testDebugUnitTest`: 127 tests pass (after the review fixes).
- `assembleDebug` and `assembleRelease` (R8) pass.
- 73 screenshot tests produce 144 PNGs. Render them with `./gradlew recordRoborazziDebug --tests 'app.esc.hell.screenshots.*'`; they land in `app/build/outputs/roborazzi/`.

## 2b. Protection review fixes (done, unit-tested)

- Full lockdown: copy and the health list now say when a debug build leaves USB debugging on; debugging on under full lockdown is a FAIL. README installs the release build. The family DNS going off re-applies full lockdown (NetworkGuard and the watchdog).
- Proxy: a Wi-Fi or global proxy closes Chrome like a VPN, is logged and alerted, shows on the health list; the proxy fields in Wi-Fi settings are closed; Chrome policy ProxyMode=direct.
- Updates: the system installer's update prompt for esc is closed while protection is on unless the friend code opened the loose window (D4 outside esc too). With app stores closed, any update prompt is.
- VPN: any VPN counts, also a split tunnel that leaves esc out.
- Alerts: esc's notification page only stays open right after esc opened it to switch notifications on (not after a share). System UI's notification controls for esc are closed. A muted "Protection alerts" channel shows on the health list and the log.
- Typed text outside Chrome: only search boxes are cleared and closed; other fields get a notice only; Messages, phone, contacts and Settings are never checked; the user's own words match whole words there.
- Android 8: no Private DNS, so the DNS rule doesn't close Chrome, health shows it as optional, and setup lets you continue.
- Gap log: a normal power-off (one boot) is not a gap; two or more boots still are. A clock change while esc wasn't running is compensated at the next start (same boot).
- The status notification shows right after the notification permission is granted.

## 2c. Review pass (done)
Four reviewers (visual/UX, bypass attacker, logic, copy) found 48 issues. Skeptics confirmed 34 and every confirmed issue is fixed, including:
- the debug-build install advice (it keeps USB debugging on)
- the HTTP proxy and split-tunnel VPN gaps
- the system "update this app" prompt getting around the friend-code rule for updates
- Chrome staying closed on Android 8
- false "guard was off" gaps after the phone was switched off
- the typed-text check no longer touches messages or the dialer
- the copy button on the full-lockdown sheet, the DNS item shown twice, code counters, the large-font hero number, and wording fixes

The final gate passed: debug and release builds, 127 tests, 144 screenshots.

Device check on 2026-12-10: the release build is installed on the Pixel 10a. Welcome, the "why" step and the urge screen work, and there are no esc crashes. Protection is NOT set up yet.

## 2d. After the review (2026-12-11 to 12)
- **Islamic reminders:** Qur'an verses, dhikr and a faith setting (off by default).
- **Glass widgets:** six home-screen widgets (status, verse, dhikr counter, this week, protection, quick actions) that act in place without opening esc.
- **Android 17:** fixed the USB-debugging and app-pause checks.
- **Banking apps:** InstaPay closes itself when (1) esc wasn't installed by Google Play, or (2) one app is both the accessibility service and a device admin.
  - (1) Install with `adb install -r -i com.android.vending` (Gradle's install tasks do it).
  - (2) Device admin and device owner moved to the companion app **esc lock** (`app.esc.hell.lock`, module `lock/`). esc carries its APK in its assets and installs it from setup or the Protection tab.
- **Updating from 2.0:** schema 3 keeps 1.x/2.0 data stored in the same keys and formats (protection on, friend code, streak, locks, DNS). It drops only the old focus-era keys, so an update no longer switches protection off.

## 2e. Device owner (2026-12-12)
esc lock (debug build) is device owner on the Pixel 10a. `pm disable-user` didn't hide accounts on Android 17, so every account was removed, then `dpm set-device-owner` was retried until Android's account check caught up (about a minute). InstaPay starts normally with esc lock as device owner. With protection off, only Android's default profile restrictions are active.

## 2f. Gemini and messages to the friend (2026-12-16)
- "Close every browser" no longer closes Gemini: it runs inside the Google app, and the guard now lets the Google app's Gemini screens through (Google search still closes).
- Messages to the friend (friend code, one-time codes, the 7-day wait heads-up) are sent by esc itself. The channel is chosen next to the friend's number (text message or WhatsApp), and is locked while protection is on once chosen. Text messages go out in the background (`SEND_SMS`). On WhatsApp the guard (`service/WhatsAppSender.kt`) opens the chat, sends, waits for the tick, then does "Delete for me", with a cover over the screen and WhatsApp kept closed during its "Undo". If WhatsApp fails, it falls back to a text message. The wait heads-up is sent when the wait starts and retried until it goes out.
- Device-tested on the Pixel 10a with "." to the friend: WhatsApp (sent and deleted on this side) and text message (sent). Debug builds take `adb shell am broadcast -a app.esc.hell.DEBUG_FRIEND_SEND -p app.esc.hell --es text . [--es channel WHATSAPP|SMS]`.

## 2g. Release and docs (2026-12-17)
- GitHub release v3.1.0 with `esc-3.1.0.apk` and `esc-lock-1.0.0.apk` (release key), public.
- README rewritten for people using esc, with screenshots in `docs/screenshots/`. `docs/HOW-BLOCKING-WORKS.md` explains each layer; build details are in `docs/DEVELOPMENT.md`; planning notes moved to `docs/notes/`.
- `improve/redesign-hardening` merged into `main`.

## 3. Next steps
1. On the test phone: Protection → Your friend → choose WhatsApp (locks once saved while protection is on).
2. Make new one-time codes: the old ones are still readable in a quoted WhatsApp reply.
3. The phone runs debug builds (USB debugging stays on). Moving it to release builds means giving up device owner in esc (protection off), reinstalling both apps, and setting device owner again with no accounts.
4. The breathing screen's screenshot test (`MomentsShots.b_urgeBreathe`) hangs under Robolectric; the full screenshot run doesn't finish until it's fixed.
5. Deferred: strings.xml extraction and an Arabic translation.
