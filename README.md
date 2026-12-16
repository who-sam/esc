# esc — escape from hell

An Android app for quitting. esc keeps it off the phone, keeps the filter from being switched off on
impulse, and helps you ride out urges. The off switch is a code held by a friend.

Focus features (app locks, focus sessions, schedules) used to live here. They are moving to a
separate app, coming separately; the last combined version is tagged `combined-1.1.2`.

## Features

- **Setup in one place**: one guided wizard covers your reasons, a pledge, the permissions
  checklist (live, ticks itself as each switch turns on), the family DNS filter, extra locks, the
  friend code (with optional one-time backup codes), optional full lockdown, a summary of what turns
  on, and a test drive. Protection only starts once the guard, uninstall protection and a secure
  screen lock are all on.
- **Home**: your streak with a growing plant and a ring that fills toward the next milestone (hours
  and minutes before day one), an "I'm having an urge" button, a one-line protection status, today's
  optional pledge and evening check-in, your reasons, and the hard stop. A banner says when protection
  was off for a while.
- **Protection tab**: a live health check (guard, uninstall protection, screen lock, DNS filter,
  other browsers, battery, notifications, debugging, VPN and more), with a fix button on each
  problem and a plain account of what each layer does and can't do.
  - Closes blocked sites and searches as you type: Chrome's address bar, search boxes inside pages,
    and search boxes in other apps, with your own blocked words on top. Catches disguised spellings
    (look-alike digits, stretched or split-up words), Arabic spelling variants, and ambiguous words
    only in context. Searches for help to quit stay open. Built-in browsers inside other apps are
    checked too.
  - Family DNS filter (CleanBrowsing or Cloudflare Family) for every app and browser. While
    protection is on, Chrome closes when the filter has been off for a minute or a VPN is up, with a
    notice that says how to fix it.
  - Chrome is the only browser: other browsers, hidden spaces and app clones are closed on sight.
    Chrome's Incognito and custom secure-DNS pages are blocked, in any language.
  - Extra locks, optional: close every browser (Chrome and Google search too; Gemini stays open), close app stores
    (Google Play, other stores and the "install this app?" prompt), and close social media (X,
    Instagram, TikTok, Snapchat, Facebook, Reddit, Telegram and similar apps, plus their sites in
    Chrome; WhatsApp, Messenger and Discord stay open). Under "Choose apps" each platform (app and
    sites together) can be kept open; keeping one open while protection is on needs the friend code,
    a one-time code or a 24-hour wait, and the hard stop closes them all anyway.
  - **Hard stop**: every extra lock on for 1, 3, 12 or 24 hours. It can only be extended, never ended
    early, not even with the friend code.
  - **Loosening takes a pause**: removing blocked words, changing the DNS provider or switching an
    extra lock off needs the friend code, a one-time code, or a 24-hour wait.
  - Anti-tamper while protection is on: esc's accessibility page and App info (recognised by view ID
    in any language), the uninstall dialog, device-admin deactivation, Date & time, developer options,
    Private DNS, VPN and its consent dialog, factory reset, users and private-space setup, the
    accessibility shortcut editor, Digital Wellbeing and permission pages that mention esc, Advanced
    Protection, per-app language for Chrome or esc, and the "Allow debugging?" prompts are backed out
    of, and the safe-mode prompt is dismissed, also on the lock screen. While the phone's language is
    new and esc is still learning its wording, any Settings page that mentions esc is closed. Pages
    that repair a failing check (Private DNS while the filter is off, for example) stay open.
  - Uninstall protection is held by **esc lock** (`app.esc.hell.lock`), a small companion app with
    no screens that esc carries and installs from setup. It is the device admin, so it can't be
    removed while protection is on, and it locks the screen if esc is uninstalled or someone asks
    to switch it off. esc's guard protects esc lock's pages like its own.
  - Optional full lockdown (esc lock as device owner, `adb shell dpm set-device-owner app.esc.hell.lock/.LockAdminReceiver`)
    turns off safe mode, factory reset, USB debugging (release builds only), sideloading, network
    reset and language changes, keeps the clock automatic, keeps esc and esc lock installed, hides
    other browsers and sets the DNS filter itself.
    Android only accepts a device owner when no accounts are signed in (Settings → Passwords &
    accounts). On Android 17, switching an app off with `pm disable-user` no longer hides its
    account, so remove every account first and sign back in afterwards. Right after the last one
    is removed, `dpm` can still report "already some accounts" for up to a minute; retry.
- **The off switch**: a 20-character friend code (only its hash is kept), or a 7-day wait that also
  needs 7 days of phone-on time, so moving the clock or switching the phone off doesn't shorten it.
  A finished wait opens the off switch for 48 hours, then the wait starts over.
- **Urge help**, reachable from Home, every "page closed" notice, a Quick Settings tile, a home-screen
  widget and a launcher shortcut, without unlocking esc: your reasons, a guided minute of breathing,
  a 15-minute "ride it out" timer (with a "Did it pass?" follow-up if you leave), call your friend,
  and a few things to do instead. You can note what helped.
- **Slips**: a calm reflection (when, what led to it, a note) that keeps your lifetime clean time
  and shows what has helped before. Nothing is saved until you choose to.
- **Milestones**: a celebration at 1, 3, 7, 14, 30, 60, 90, 180 and 365 days, then every year.
- **Progress**: a month calendar of clean days, the milestone track, a 7-day chart (pages closed,
  urges, bypass attempts stopped), all-time totals, what helps you most, patterns worked out on the
  phone, a protection log with any gaps, and a plain-text weekly summary to share.
- **Check-ins and reminders**: an optional morning pledge and evening check-in (mood, urges, a note).
  Reminders and an ongoing status notification are off until you switch them on. The alert when
  protection is paused is always on, backed by a watchdog job.
- **Messages to the friend**: the friend code, one-time codes, and a heads-up when the 7-day wait
  starts (sent automatically, retried until it goes out). Choose text message or WhatsApp next to
  the friend's number (locked while protection is on). A text message is sent in the background;
  on WhatsApp the guard sends it and then deletes it on this side ("Delete for me"), so it can't be
  deleted for everyone later.
- **Privacy**: esc has no internet permission; everything stays on the phone except the messages to
  the friend above. esc lock has one only
  because Android checks, from inside the app setting it, that the family DNS server answers
  before a device owner may force it; esc lock itself sends nothing. Opening esc asks for
  the phone's own unlock (fingerprint, face or screen lock), on by default. Updating esc from a file
  needs the friend code or a one-time code while protection is on.
- Light and dark themes, TalkBack labels, large-font layouts and reduced motion throughout.
- Direct Boot aware: state lives in device-protected storage, so protection resumes after a reboot
  before the first unlock.

## Build & Install

Requires **JDK 17 or 21** and **Android SDK Platform 35 + Build-Tools 35.0.0**.

For a phone you rely on, install the **release** build. Release builds switch USB debugging off
under full lockdown. Debug builds leave it on so esc can still be developed on the phone, and with
debugging on, a computer that has been allowed to connect can switch protection off.

```bash
export ANDROID_HOME=/path/to/Android/Sdk
./gradlew testDebugUnitTest assembleRelease
adb install -r -i com.android.vending app/build/outputs/apk/release/app-release.apk
adb install -r -i com.android.vending lock/build/outputs/apk/release/lock-release.apk   # or from esc's setup
```

esc is two apps. Some banking apps also refuse to start while **one** app is both an accessibility
service and an active device admin, so esc (the app and its guard) and esc lock (`lock/`, the
device admin and device owner) are separate. They are signed with the same key, talk through a
ContentProvider each that answers only the other (package name and signing key are checked), and
share one contract file, `shared/link/app/esc/link/LockProtocol.kt`. esc carries esc lock's APK
in its assets, so setup can install it with one tap.

Always install with `-i com.android.vending`. Some banking apps (InstaPay, for one) close
themselves at start while an accessibility service from an app that wasn't installed by Google
Play is switched on. The flag records esc as a Play install, so they accept esc's guard. Only adb
can set it: updating esc from a file inside esc records esc as its own installer again, and the
banking apps stop opening until esc is reinstalled with the flag. The Protection tab shows a
"Banking apps" row with the command when this is the case. `./gradlew installDebug` and
`installRelease` pass the flag for you.

The release build is signed with the key in `keystore.properties` + `release.jks` (kept out of
version control). Without them it falls back to the debug key, which anyone with this source tree
has, so create a real key before relying on it. Keep a backup: updates must be signed with the same
key.

For development only:

```bash
./gradlew assembleDebug
adb install -r -i com.android.vending app/build/outputs/apk/debug/app-debug.apk
```

Screenshot tests (Robolectric + Roborazzi) are opt-in. Render every screen in light and dark into
`app/build/outputs/roborazzi/` with:

```bash
./gradlew recordRoborazziDebug --tests 'app.esc.hell.screenshots.*'
```

*(Note: `gradle.properties` sets `org.gradle.java.home=/home/whosam/.toolchains/jdk21` for local Gradle 8.9 compatibility on machines where the system default JDK is 27. Adjust or remove that line if building on another host.)*
