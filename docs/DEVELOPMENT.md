# Building and developing esc

This page is for building esc yourself. To just use it, see the [README](../README.md).

## Requirements

- **JDK 17 or 21**
- **Android SDK Platform 35 + Build-Tools 35.0.0**

`gradle.properties` sets `org.gradle.java.home=/home/whosam/.toolchains/jdk21` for local Gradle 8.9
compatibility on a machine whose default JDK is 27. Adjust or remove that line on another machine.

## Build and install

For a phone you rely on, install the **release** build. Release builds switch USB debugging off
under full lockdown. Debug builds leave it on so esc can still be developed on the phone, and with
debugging on, a computer that has been allowed to connect can switch protection off.

```bash
export ANDROID_HOME=/path/to/Android/Sdk
./gradlew testDebugUnitTest assembleRelease
adb install -r -i com.android.vending app/build/outputs/apk/release/app-release.apk
adb install -r -i com.android.vending lock/build/outputs/apk/release/lock-release.apk   # or from esc's setup
```

For development only:

```bash
./gradlew assembleDebug
adb install -r -i com.android.vending app/build/outputs/apk/debug/app-debug.apk
```

### Why `-i com.android.vending`

Some banking apps (InstaPay, for one) close themselves at start while an accessibility service
from an app that wasn't installed by Google Play is switched on. The flag records esc as a Play
install, so they accept esc's guard. Only adb can set it: updating esc from a file inside esc
records esc as its own installer again, and those banking apps stop opening until esc is
reinstalled with the flag. The Protection tab shows a "Banking apps" row with the command when
this is the case. `./gradlew installDebug` and `installRelease` pass the flag for you.

### Signing

The release build is signed with the key in `keystore.properties` + `release.jks` (kept out of
version control). Without them it falls back to the debug key, which anyone with this source tree
has, so create a real key before relying on it. Keep a backup: updates must be signed with the same
key.

## Two apps

esc is two apps. Some banking apps refuse to start while **one** app is both an accessibility
service and an active device admin, so esc (the app and its guard) and esc lock (`lock/`, the
device admin and device owner) are separate. They are signed with the same key, talk through a
ContentProvider each that answers only the other (package name and signing key are checked), and
share one contract file, `shared/link/app/esc/link/LockProtocol.kt`. esc carries esc lock's APK
in its assets, so setup can install it with one tap.

esc lock has the internet permission only because Android checks, from inside the app setting it,
that the family DNS server answers before a device owner may force it. esc lock itself sends
nothing.

## Full lockdown (device owner)

```bash
adb shell dpm set-device-owner app.esc.hell.lock/.LockAdminReceiver
```

Android only accepts a device owner when no accounts are signed in (Settings → Passwords &
accounts). On Android 17, switching an app off with `pm disable-user` no longer hides its account,
so remove every account first and sign back in afterwards. Right after the last one is removed,
`dpm` can still report "already some accounts" for up to a minute; retry.

## How the pieces work

- **The guard** (`service/EscAccessibilityService.kt`, `service/GuardEvaluator.kt`) closes blocked
  pages and searches, other browsers, the extra locks' apps, and Settings pages that would switch
  esc off (recognised by view ID in any language, with a phrase book learned per language).
- **The filter** (`domain/ContentFilter.kt`): its word, site and phrase lists are stored
  base64-encoded and decoded with `d()`. Add new entries the same way.
- **Messages to the friend** (`core/friend/FriendMessenger.kt`, `service/WhatsAppSender.kt`): text
  messages go out through `SmsManager`. On WhatsApp the guard opens the chat, sends, waits for the
  tick, then does "Delete for me", with a cover over the screen and WhatsApp kept closed during its
  "Undo". Debug builds can send a test message:
  `adb shell am broadcast -a app.esc.hell.DEBUG_FRIEND_SEND -p app.esc.hell --es text . [--es channel WHATSAPP|SMS]`.
- **State** lives in device-protected storage, so protection resumes after a reboot before the first
  unlock.

## Tests

```bash
./gradlew testDebugUnitTest
```

Screenshot tests (Robolectric + Roborazzi) are opt-in. Render every screen in light and dark into
`app/build/outputs/roborazzi/` with:

```bash
./gradlew recordRoborazziDebug --tests 'app.esc.hell.screenshots.*'
```

## Notes

Planning notes and the progress log are in [docs/notes/](notes/).

## History

Focus features (app locks, focus sessions, schedules) used to live here and are moving to a separate
app. The last combined version is tagged `combined-1.1.2`.
