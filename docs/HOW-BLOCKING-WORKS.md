# How esc's blocking works

esc protects the phone with several layers. Each one covers what the others can't, and none of them
is perfect alone. This page explains what each layer does, how it works, and where its limits are.

| Layer | What it does | Needs |
|---|---|---|
| [Family DNS filter](#1-the-family-dns-filter) | Blocks the sites for every app and browser | Private DNS (Android 9+) |
| [The guard](#2-the-guard) | Closes blocked pages and searches as you type | esc's accessibility service |
| [The word filter](#3-the-word-filter) | Decides what counts as blocked | (part of the guard) |
| [Chrome's own settings](#4-chromes-own-settings) | SafeSearch, no Incognito, no private DNS of its own | Full lockdown |
| [One browser only](#5-one-browser-only) | Other browsers and hidden spaces close | (part of the guard) |
| [Extra locks](#6-extra-locks-and-the-hard-stop) | Close every browser, app stores or social media | Optional |
| [Network watch](#7-network-watch) | Closes Chrome when the filter is off or a VPN is up | (part of the guard) |
| [Anti-tamper](#8-anti-tamper) | Backs out of the settings that would switch esc off | (part of the guard) |
| [Uninstall protection](#9-uninstall-protection-esc-lock) | esc can't be removed | esc lock (device admin) |
| [Full lockdown](#10-full-lockdown) | No safe mode, factory reset, VPN or sideloading | esc lock as device owner, set once from a computer |
| [The off switch](#11-the-off-switch-and-loosening) | Only your friend can turn it off quickly | Friend code |
| [Staying on](#12-staying-on) | Notices when the guard stops and brings it back | Watchdog |

Everything below applies **while protection is on**. With protection off, esc doesn't block
anything.

---

## 1. The family DNS filter

Every time an app opens a website, the phone first asks a DNS server for the site's address. esc
points Android's **Private DNS** setting at a free family filter (CleanBrowsing or Cloudflare
Family). The filter refuses to give out the addresses of blocked sites, so they don't load, in
any app or browser.

- **Setup:** esc shows the exact host name to paste into Settings → Network → Private DNS. With
  [full lockdown](#10-full-lockdown), esc lock sets it by itself and Android locks the setting.
- **It's the main wall.** The guard catches searches and anything the filter misses.
- **Can't:** work through a VPN or proxy that sends traffic around it, or on the rare Wi-Fi network
  that blocks Private DNS. That's why esc [watches the network](#7-network-watch). Phones older
  than Android 9 have no Private DNS, so the guard and Chrome's settings do the work there.

## 2. The guard

The guard is esc's **accessibility service**. Android lets it see what's on screen and press Back
or Home. esc uses that to close what shouldn't be open. It only looks when the screen changes, and
checks less often when nothing on screen needs watching.

When it finds something, it **closes it**:
- **Back** closes the page and keeps you in the app, when Back reaches that page.
- **Home** leaves the app, when Back wouldn't (split screen, a second display, or the same page
  coming back again and again).
- In split screen it only closes the window that has the problem.

Then esc shows a short **notice** saying what it closed and why, with a button to
[urge help](../README.md#when-an-urge-hits). It counts what it closed, but never saves what it read.

What the guard checks:

- **Chrome's address bar**, as you type. A blocked search or site is cleared and closed before you
  press Enter.
- **Search boxes inside web pages** (a site's own search), as you type.
- **Search boxes in other apps** (YouTube, X, the Google app and so on). A blocked search is cleared
  and closed. A field that isn't a search (a message, a note) is never wiped: at most a notice
  shows. Messages, the phone app, contacts and Settings are left alone entirely. Long text (over 160
  characters) is treated as a message, not a search.
- **Built-in browsers in other apps** (a link opened inside a chat or social app): blocked sites,
  and search-result pages whose title shows what was searched, are closed.
- Everything in the sections below: other browsers, extra locks, the network, and anti-tamper.

**Can't:** see pages inside apps that have no address bar or search box, or work while Android has
it switched off (esc [notices that](#12-staying-on)). It can't stop a reset started with the phone's
hardware keys; [full lockdown](#10-full-lockdown) closes that.

## 3. The word filter

The guard asks the word filter whether a search or address is blocked. It works in layers, cheapest
first:

1. **Sites.** Known blocked sites (and any of their subdomains), and site names that contain an
   unambiguous blocked fragment.
2. **Words**, matched as whole words, so ordinary words that happen to contain a blocked word don't
   trigger. Each word is also tried:
   - with look-alike digits and symbols undone (0 for o, 1 for i, 3 for e, @ for a…),
   - with stretched letters squeezed (repeated letters),
   - with Arabic spelling variants unified (أ إ آ → ا, ة → ه, ى → ي), diacritics and prefixes removed,
   - glued to its neighbour, for a word split in two or typed letter by letter.
3. **Pairs.** Some words are ordinary alone and only count next to a word about photos, videos or
   people.
4. **Phrases**, and **your own words** from the Protection tab.

**Searching for help to quit is never blocked**, as long as the search doesn't also ask for photos,
videos or people. Site names are still blocked inside a help search.

The lists are stored encoded in the app, so the source code stays clean to read.

## 4. Chrome's own settings

With [full lockdown](#10-full-lockdown), esc lock sets Chrome's managed policies:

- Chrome's own SafeSites filter on, Google SafeSearch forced, YouTube Restricted Mode on.
- **Incognito off.**
- Chrome's own secure DNS off, so it uses the phone's family filter.
- No proxy.
- The blocked sites added to Chrome's own block list.

With or without full lockdown, the guard also closes Chrome's Incognito tab and its "use secure
DNS" page, in any language.

## 5. One browser only

**Chrome is the only browser allowed.** It's the one the guard can read and the one with the policies
above. Any other browser closes as soon as it opens. esc recognises browsers three ways:

- apps that open web links,
- a list of known browsers (also ones in a work profile or private space, which the link check can't
  see),
- package names that look like a browser.

**Hidden spaces and app clones** (Secure Folder, Second space, Island, Parallel Space and similar)
close too, because a browser could hide inside them. With full lockdown, other browsers are hidden
from the phone entirely.

**Can't:** close browsers built into other apps; the guard [checks their pages](#2-the-guard)
instead.

## 6. Extra locks and the hard stop

Optional. Switching one **on** is instant. Switching one **off** needs your friend's code, a one-time
code or a 24-hour wait.

- **Close every browser.** Chrome and Google search close too, so no browser opens at all. Gemini
  stays open: it runs inside the Google app, and esc tells its screens apart from Google search.
- **Close app stores.** Google Play, other stores, and Android's "install this app?" prompt, so
  nothing new can be installed. esc's own update from a file stays possible with a friend's code.
- **Close social media.** You choose which apps close. Each one closes as an app, and its sites close
  in Chrome and in built-in browsers. WhatsApp, Messenger and Discord stay open. Keeping one open
  again counts as loosening.
- **Hard stop.** All three locks on for 1, 3, 12 or 24 hours. It can only be made longer, never
  ended early, not even with the friend code.

**Can't:** remove anything from the phone. They close an app when it opens.

## 7. Network watch

The DNS filter only works if nothing goes around it. esc watches for that:

- **The family DNS is off** for more than a minute (time to log in to a hotel or café Wi-Fi), or
- **a VPN is up** for more than a few seconds (any VPN, also one that leaves esc out), or
- **a proxy is set**.

While any of these lasts, **Chrome and the Google app close** with a notice that says how to fix it.
With full lockdown, the DNS filter going off makes esc lock set it again. Each change is written to
the protection log on the Progress tab.

## 8. Anti-tamper

The guard backs out of every screen that could switch esc off or weaken it:

- esc's **accessibility page** and shortcuts, esc's **App info** (force stop, uninstall, storage),
  the **uninstall** prompt, and switching off **uninstall protection**,
- **pausing or limiting esc** in Digital Wellbeing or the permission settings,
- **developer options**, **Private DNS**, **VPN** (and its "connection request" dialog), proxy
  settings, **Date & time**, **factory reset**, **multiple users** and **private space**,
  Advanced Protection, and the per-app language picker for Chrome or esc,
- the **"Allow USB debugging?"** prompts, and the **safe-mode** prompt on the power menu, also on
  the lock screen.

esc lock's pages are guarded the same way.

**Any language.** Where Android gives screens fixed IDs, esc uses those, which are the same in every
language. Elsewhere it uses a phrase book: English plus the phone's own translations, which esc
learns from the system. Right after the phone's language changes, while it's still learning, esc
plays safe and closes any Settings page that mentions esc.

**Repairs stay open.** A page that fixes a failing check stays usable, for example Private DNS while
the filter is already off.

## 9. Uninstall protection (esc lock)

**esc lock** is a small companion app with no screens. esc installs it during setup. It's the phone's
**device admin**, so:

- it can't be uninstalled while protection is on,
- if someone asks to switch it off, or esc is uninstalled, it locks the screen.

It's a separate app because some banking apps refuse to start while one app is both an accessibility
service and a device admin. esc and esc lock check each other's identity before they talk.

## 10. Full lockdown

Optional and set once from a computer: esc lock becomes the phone's **device owner**, the strongest
control Android gives an app. While protection is on, it:

- turns off **safe mode**, **factory reset** (from Settings), **network reset**, adding **users**,
  **work or private profiles**, changing the **language**, and installing **downloaded apps**,
- locks the **VPN** and **Private DNS** settings, and sets the family DNS itself,
- keeps the **clock automatic**, so changing the time can't shorten a wait,
- keeps esc and esc lock **installed**,
- **hides other browsers** and sets [Chrome's policies](#4-chromes-own-settings),
- turns off **USB debugging** (release builds), so a computer can't switch protection off.

Android only allows a device owner when no accounts are signed in, so it means signing out for a few
minutes. See [DEVELOPMENT.md](DEVELOPMENT.md#full-lockdown-device-owner).

## 11. The off switch and loosening

- **Turning protection off** needs the 20-character **friend code**. esc keeps only a scrambled copy,
  so it can't show the code or get it back.
- **Without the code:** a **7-day wait**. It counts only time with the phone on, so changing the
  clock or switching the phone off doesn't shorten it. After 7 days there are 48 hours to switch
  protection off, then the wait starts over. You can cancel it at any time. When you start it, esc
  **tells your friend** by itself, and keeps trying until the message goes out.
- **Loosening** (removing a blocked word, changing the DNS provider, switching an extra lock off,
  keeping a social app open) needs the friend code, a **one-time code**, or a **24-hour wait**.
  Tightening is always instant.
- **Wrong codes:** after a few, code entry locks for 30 seconds, doubling with each further
  mistake up to 15 minutes. Moving the clock doesn't skip it.

**Messages to your friend** go out by text message, or on WhatsApp. On WhatsApp the guard sends the
message and then deletes it on your side ("Delete for me"), so it can't be read back or deleted for
everyone later.

## 12. Staying on

- **The guard alert.** If Android switches the guard off (after an update, or to save battery), esc
  shows an alert that stays until the guard is back on. Tapping it opens the switch.
- **The watchdog** runs every 15 minutes in the background, checks the guard and the network, and
  re-applies full lockdown when needed.
- **The protection log.** Any time the guard was silent for more than 10 minutes while the phone was
  on is recorded as a gap, and the home screen says so.
- **After a reboot,** protection resumes before the phone is first unlocked: esc keeps its state in
  storage that's available right after start-up.

## What esc can't do

No app can make a phone completely locked down, and esc doesn't claim to:

- It can't see inside apps that have no address bar or search box, or block content an app downloads
  without opening a page.
- Without full lockdown, safe mode and factory reset started with the hardware keys stay possible.
- Another phone, tablet or computer isn't covered.

esc's job is to make the impulsive moment hard, and to put your friend and your own reasons between
you and the slip. The rest is you, one day at a time.
