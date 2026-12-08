# esc — escape from hell

Minimalist, split-screen-proof Android productivity & habit-breaking app blocker inspired by e-ink/brutalist monochrome design.

## Core Features

- **Unbreakable Split-Screen & Multi-Window Defense**:
  - Uses `AccessibilityService.windows` (`FLAG_RETRIEVE_INTERACTIVE_WINDOWS`) across Stock Android, Samsung One UI, Xiaomi HyperOS/MIUI, and ColorOS to inspect **every** visible window simultaneously (focused or unfocused).
  - Detects `TYPE_SPLIT_SCREEN_DIVIDER`, multi-pane layouts, floating pop-up windows, flexible windows, and Picture-in-Picture (`< 85%` width or `< 82%` height).
  - Never relies on an `Activity` for the lock screen; always renders a full-physical-screen, unresizable `WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY` (`FLAG_SECURE`, `FLAG_LAYOUT_IN_SCREEN`, `FLAG_LAYOUT_NO_LIMITS`) while immediately collapsing split-screen / floating windows back to Home (`GLOBAL_ACTION_HOME` + `CATEGORY_HOME`).
  - `esc` itself declares `android:resizeableActivity="false"`.
- **3 Strictness Protocols** (strictest active rule always wins: `STRICT > FRICTION > PIN`):
  - **STRICT (Unbreakable)**: Zero way into blocked apps until the Focus Session or Schedule ends. Also locks down `esc`'s own cancel/disable/anti-tamper controls while active.
  - **FRICTION**: Brutalist `"NEW CHOICE / For what?"` reflection prompt + 30-second radial cooldown + manual commitment phrase typing (clipboard paste rejected) -> grants **5 minutes** before automatic re-lock.
  - **PIN**: Salted SHA-256 Master PIN with monochrome editorial keypad and configurable grace timeout.
- **Blocking Modes**:
  - **FOCUS**: Interactive 60-tick radial dial timer (`5m–180m`).
  - **APPS**: Searchable per-app locks (`PIN` / `FRICTION` cycle per app).
  - **SCHEDULES**: Recurring days-of-week & time-of-day blocks with full overnight support (e.g., `23:00–07:00`).
  - **STATS**: 7-day vertical-line analytics chart, Escape Rate radial gauge, and split-screen interception counter.
- **Anti-Tamper & Direct Boot**:
  - Persists rules, PIN hash, and active timers in Device-Protected Storage (`directBootAware="true"`) so enforcement resumes immediately upon reboot before first unlock.
  - Blocks Accessibility deactivation, Device Admin removal, Force Stop, and Uninstall screens targeting `esc` while Anti-Tamper or any `STRICT` lock is active.

## Build & Install

Requires **JDK 17 or 21** and **Android SDK Platform 35 + Build-Tools 35.0.0**.

```bash
export ANDROID_HOME=/path/to/Android/Sdk
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

*(Note: `gradle.properties` sets `org.gradle.java.home=/home/whosam/.toolchains/jdk21` for local Gradle 8.9 compatibility on machines where the system default JDK is 27. Adjust or remove that line if building on another host.)*
