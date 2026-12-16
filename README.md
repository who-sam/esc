# esc

**An Android app that helps you quit, and makes it hard to undo on a bad day.**

esc closes blocked sites and searches all over your phone, stops you from switching it off on
impulse, and gives the off switch to a friend you trust. When an urge hits, it's one tap away from
something that helps.

**[⬇ Download the latest version](https://github.com/who-sam/esc/releases/latest)** · free · Android 8 or newer

<p align="center">
  <img src="docs/screenshots/home.png" width="22%" alt="Home: your streak and the urge button">
  <img src="docs/screenshots/urge.png" width="22%" alt="Urge help: your reasons and things that help">
  <img src="docs/screenshots/protection.png" width="22%" alt="Protection: every check at a glance">
  <img src="docs/screenshots/progress.png" width="22%" alt="Progress: a calendar of clean days and milestones">
</p>

---

## What esc does

- 🛡️ **Closes blocked sites and searches** in Chrome, in search boxes inside pages, and in other
  apps' search boxes, as you type. It catches disguised spellings too. Add your own words if you like.
- 🌐 **Filters the whole phone** with a free family DNS filter, so every app and browser is covered.
- 🔒 **Can't be switched off on impulse.** While protection is on, esc backs out of the settings
  that would turn it off, and it can't be uninstalled.
- 🤝 **Your friend holds the off switch.** Turning protection off needs a code that only your friend
  has. Without it, there's a 7-day wait, and esc tells your friend when you start it.
- 🌱 **Helps with urges**: your reasons, a minute of breathing, a 15-minute "ride it out" timer, a
  call to your friend, and ideas for what to do instead.
- 📈 **Tracks your progress**: your streak (with a plant that grows), milestones, a calendar of clean
  days, and what has helped you most.

Want to know exactly how each part works? Read **[How esc's blocking works](docs/HOW-BLOCKING-WORKS.md)**.

## Install

1. On the phone, open the **[latest release](https://github.com/who-sam/esc/releases/latest)** and
   download **`esc-….apk`**.
2. Open the downloaded file. Android asks once to allow installs from your browser or file app:
   allow it, then tap **Install**.
3. Open esc and follow the setup. Have your friend nearby or on the phone for one step.

You don't need to download **esc lock** separately: esc installs it for you during setup. The file
is on the release page too, in case you want it.

### Updating

Download the new `esc-….apk` and open it. It installs over the old version and keeps your
protection, friend code and streak.

If protection is on and app installs are locked, update from inside esc instead:
**Settings → Update esc**, enter a one-time code from your friend, then pick the file.

## Setting up

The setup walks you through everything, one step at a time:

1. **Your why.** Write down why you're quitting. esc shows it to you when an urge hits. Add your
   friend's phone number here, and choose how esc messages them: **WhatsApp** or **text message**.
2. **A pledge.** Sign or type a short promise to yourself.
3. **Permissions.** Turn on esc's guard, uninstall protection and a screen lock. The checklist ticks
   itself as each one turns on.
4. **The DNS filter.** esc shows you exactly what to paste into Android's Private DNS setting.
5. **Extra locks** (optional), see below.
6. **The friend code.** esc makes a code and sends it to your friend. Ask them to read back the last
   4 characters, so you know they have it. You can also make 10 one-time codes for small changes.
7. **Test drive.** Try it out and see esc step in.

## Your friend

Pick someone you trust: a friend, a brother, a mentor. They don't need to install anything.

- **The friend code** is the off switch. esc never shows it again and only keeps a scrambled copy,
  so only your friend can give it back to you.
- **One-time codes** let your friend approve a small change (like removing a blocked word) for 15
  minutes, without giving you the main code.
- **Messages go straight to your friend.** esc sends the codes, and a heads-up as soon as you start
  the 7-day wait, by itself. On WhatsApp, esc then deletes the message on your side, so you can't
  read the codes later or delete the message for everyone. A text message can't be unsent.
- **Lost the code?** Start the 7-day wait instead. It only counts time while the phone is on, so
  changing the clock or switching the phone off doesn't make it shorter. After the wait you have 48
  hours to turn protection off, then the wait starts over. You can cancel it at any time.

## Extra locks

Optional, and you can switch them on at any time:

- **Close every browser.** Chrome and Google search close too. Gemini stays open.
- **Close app stores.** Google Play, other stores, and installing downloaded apps.
- **Close social media.** You choose which apps (and their websites) close. WhatsApp, Messenger and
  Discord stay open.
- **Hard stop:** every lock on for 1 to 24 hours. It can't be ended early, not even with the friend
  code.

Switching a lock off, removing a blocked word or changing the DNS filter needs your friend's code, a
one-time code, or a 24-hour wait. Turning things *on* is always instant.

## When an urge hits

Tap **I'm having an urge** on the home screen, the notice esc shows when it closes a page, the
"Urge help" Quick Settings tile, or the home-screen widget. No unlock needed. You'll see your reasons, a short
breathing exercise, a 15-minute timer to ride it out, and a button to call your friend.

If you slip, esc doesn't punish you. It asks what led to it, keeps your total clean time, and shows
what has helped you before.

## Full lockdown (optional, needs a computer)

For the strongest protection, esc lock can become the phone's *device owner*. Then safe mode,
factory reset, USB debugging, installing downloaded apps and changing the DNS filter are switched
off while protection is on, and other browsers are hidden.

It needs a computer once, with `adb`, and a phone with **no accounts signed in** for that moment
(you sign back in afterwards). The Protection tab explains the steps. Details for the computer side
are in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md#full-lockdown-device-owner).

## Your privacy

- esc has **no internet permission**. Your streak, notes, reasons and check-ins never leave the phone.
- The only thing esc sends is your messages to your friend, by text message or through WhatsApp
  itself, and only to the number you gave.
- No account, no ads, no tracking.
- Opening esc asks for your phone's own unlock (fingerprint, face or screen lock).

## Questions

**My banking app (InstaPay, for example) closes when I open it.**
Some banking apps close while an accessibility service from an app that wasn't installed from Google
Play is on. The fix needs a computer once: reinstall esc with
`adb install -r -i com.android.vending esc-….apk`. The Protection tab shows a "Banking apps" row with
the exact command when this applies.

**esc says "esc's protection is paused".**
Android switched esc's guard off, often after an update or to save battery. Tap the alert and switch
the guard back on. The Protection tab lists anything else that needs fixing, each with a fix button.

**Will esc slow my phone down or drain the battery?**
No. It only looks at the screen when something changes, and checks less often when nothing needs
watching.

**Does it work in Arabic?**
Yes. Blocking catches Arabic spellings too, and esc protects its settings in any phone language.
The app's own screens are in English for now.

---

esc is free and open source. How each layer works: [docs/HOW-BLOCKING-WORKS.md](docs/HOW-BLOCKING-WORKS.md).
Building it yourself? See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).
