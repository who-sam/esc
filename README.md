# esc — escape from hell

An Android app for quitting. esc keeps it off the phone, keeps the filter from being switched off on
impulse, and helps you ride out urges. The off switch is a code held by a friend.

Focus features (app locks, focus sessions, schedules) used to live here. They are moving to a
separate app, coming separately; the last combined version is tagged `combined-1.1.2`.

## Features

- **Protection**
  - Closes blocked sites and searches as you type: Chrome's address bar, search boxes inside pages,
    and search boxes in other apps (YouTube, X, the Google app...), with your own blocked words on top.
    Catches disguised spellings (look-alike digits, stretched or split-up words), Arabic spelling
    variants, and ambiguous words only in context. Built-in browsers inside other apps are checked
    against the blocked sites.
  - Family DNS filter (CleanBrowsing or Cloudflare Family) for every app and browser.
  - Chrome is the only browser: other browsers, hidden spaces and app clones are closed on sight.
    Chrome's Incognito and custom secure-DNS pages are blocked.
  - Extra locks, optional: close every browser (Chrome and the Google app too), close app stores
    (Google Play, other stores and the "install this app?" prompt), and close social media (X,
    Instagram, TikTok, Snapchat, Facebook, Reddit, Telegram and similar apps, plus their sites in
    Chrome; WhatsApp, Messenger and Discord stay open). Each can be switched on any time; while protection is on it stays on.
  - Anti-tamper while protection is on: esc's accessibility page, App info, the uninstall dialog,
    device-admin deactivation, Date & time, developer options, Private DNS, VPN, factory reset,
    users and private-space setup are backed out of, and the power-menu safe-mode prompt is dismissed.
  - Optional device owner (`adb shell dpm set-device-owner app.esc.hell/.core.receiver.EscDeviceAdminReceiver`)
    turns off safe mode, factory reset, USB debugging and sideloading, and enforces the DNS filter.
- **The off switch**: a 20-character friend code (only its hash is kept), or a 7-day wait. A finished
  wait opens the off switch for 48 hours, then the wait starts over.
- **Streak**: days clean, best streak and slips; moving the clock doesn't change it.
- **Urge help**: an "I'm having an urge" screen with your why-note, reachable from Home and from
  every "page closed" notice, without unlocking esc.
- **Progress**: 7-day pages closed, urges ridden out and bypass attempts stopped.
- **Privacy**: opening esc asks for the phone's own unlock (fingerprint, face or screen lock).
  On by default; switch it off in Settings.
- Direct Boot aware: state lives in device-protected storage, so protection resumes after a reboot
  before the first unlock.

## Build & Install

Requires **JDK 17 or 21** and **Android SDK Platform 35 + Build-Tools 35.0.0**.

```bash
export ANDROID_HOME=/path/to/Android/Sdk
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

*(Note: `gradle.properties` sets `org.gradle.java.home=/home/whosam/.toolchains/jdk21` for local Gradle 8.9 compatibility on machines where the system default JDK is 27. Adjust or remove that line if building on another host.)*
