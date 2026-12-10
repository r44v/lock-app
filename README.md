# Lock

**Block distracting apps with a physical NFC tag.**

Lock turns any NFC tag into a physical switch for your focus: tap it to block your distracting apps, tap it again to unblock them. No willpower negotiation with a "disable blocking" button. Unlocking requires the physical tag, so leaving your tag in another room means leaving your distractions there too.

<p>
  <a href="https://play.google.com/store/apps/details?id=com.nathanb.lock">
    <img alt="Get it on Google Play" src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" height="60">
  </a>
</p>

[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
![Platform](https://img.shields.io/badge/platform-Android%2013%2B-brightgreen)
![Kotlin](https://img.shields.io/badge/Kotlin-100%25-purple)

## Download

Lock is available in two ways:

- **Google Play** (recommended): automatic updates, signed by Google Play App Signing.
- **GitHub Releases**: the APK attached to each [release](https://github.com/NathanLenias/lock-app/releases), signed with my own key. No automatic updates: check the releases page (or use a tool like [Obtainium](https://github.com/ImranR98/Obtainium)) to get new versions.

**Pick one source and stick with it.** The two builds are signed with different keys, so Android will refuse to install one over the other. Switching sources means uninstalling first, which deletes your sessions, paired tags and settings (export a backup from Settings before you do).

## Features

- **NFC toggle**: pair one or more NFC tags; scanning a paired tag locks or unlocks your phone's distracting apps, even when the app isn't running
- **Profiles**: different app lists for different contexts (Work, Sleep, Focus...), including temporary and no-escape session types
- **Manual mode**: no tag? Lock and unlock from the app, with timed sessions
- **Session stats**: history, streaks, weekly charts and total focused time
- **Safety valves**: emergency unlocks (limited), a 5-hour session timeout, and uninstalling always restores access
- **Private by design**: no account, no network calls, everything stays on your device; JSON backup/export included
- **Localized**: French, English, German. Light and dark themes.

## How it works

1. An [Accessibility Service](https://developer.android.com/guide/topics/ui/accessibility/service) watches for app launches while a session is active
2. When a blocked app opens, Lock bounces you back to the home screen and shows a gentle overlay
3. Lock/unlock state is toggled by scanning a paired NFC tag (Reader Mode in the foreground, NDEF intent routing from the background; pairing writes an [AAR](https://developer.android.com/develop/connectivity/nfc/nfc#aar) to the tag so Android launches Lock automatically)

No device-admin tricks, no VPN, no root. The blocklist, sessions and settings live in a local Room database and DataStore.

## Tech stack

- 100% Kotlin, single-activity Jetpack Compose (Material 3, custom design system)
- Room + DataStore, Kotlin Coroutines/Flow
- No third-party runtime dependencies beyond AndroidX

## Building from source

```bash
git clone https://github.com/NathanLenias/lock-app.git
cd lock-app
```

**Fonts (required):** Lock uses the [Satoshi](https://www.fontshare.com/fonts/satoshi) typeface, which is free but not redistributable, so the font files are not in this repo. Download Satoshi from Fontshare and drop these five files into `app/src/main/res/font/`:

```
satoshi_light.otf
satoshi_regular.otf
satoshi_medium.otf
satoshi_bold.otf
satoshi_black.otf
```

Then build and install:

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

NFC features need a physical device with NFC hardware (min SDK 33 / Android 13).

## Personal fork additions

This fork installs as `com.nathanb.lock.raav` with the launcher label **Lock (dev)**, so it runs next to the official app. The Kotlin package stays `com.nathanb.lock`. NFC tags paired in the fork carry the fork's id, so they open the fork; tags paired in the official app keep opening the official app.

### Start a lock from another app

Other apps (Tasker, Home Assistant, adb) can **start** a lock with a broadcast. Switch it on first in **Settings > Automation > Other apps can start a lock** (off by default).

| | |
|---|---|
| Action | `com.nathanb.lock.raav.action.LOCK` |
| Package | `com.nathanb.lock.raav` |
| Extra `profile_id` (long, optional) | Start this profile |
| Extra `profile_name` (string, optional) | Start the profile with this name (not case sensitive) |

Without an extra, the default profile starts. Examples:

```bash
# Default profile
adb shell am broadcast -a com.nathanb.lock.raav.action.LOCK -p com.nathanb.lock.raav

# A profile by name
adb shell am broadcast -a com.nathanb.lock.raav.action.LOCK -p com.nathanb.lock.raav --es profile_name "Work"
```

`am broadcast` prints the result: `result=-1` and `data="STARTED"` when a lock started, otherwise `result=0` with the reason (`DISABLED`, `ALREADY_LOCKED`, `NO_PROFILE`, `NOTHING_TO_BLOCK`, `NO_ESCAPE_REFUSED`). In Tasker, use **Send Intent** with the action and package above and target **Broadcast Receiver**.

**Security trade-off.** The receiver has no permission, because Tasker and adb cannot hold a custom one. So any app on the phone can send the action once you switch it on. The guards limit what such an app can do:

- It only **starts** a lock. It can never end, pause or change one; a running session always wins.
- It cannot start a **no-escape** profile, so you can always end the lock with your tag, an emergency unlock or the safety timeout.
- It is off until you switch it on.

The worst case is an unwanted lock that you end with your tag.

### Usage limits

In **Settings > Automation > Usage limits**, pick one or more apps and a time per day (for example YouTube, 60 minutes). When the apps of a limit have been in front for that long in total, the default profile starts, with these apps added to it.

- **Daily total.** Switching to another app pauses the count; it never resets it. The count starts again at local midnight.
- **Shared time.** The apps of one limit share the time. Time two of them are on screen together (split screen) counts once.
- **Once a day.** Each limit starts a lock once a day. If you end that lock with your tag, the limit leaves you alone until midnight.
- **Permission.** Needs *Usage access* (`PACKAGE_USAGE_STATS`); the Automation screen links to the system page. It also needs the Lock accessibility service, like all blocking.
- **Battery.** No polling. The accessibility service already sees each app change. Only while a limited app is in front does one timer wait, until the moment the time can run out. The daily total comes from Android's usage history, so it stays right after a restart of Lock or the phone.

Test it quickly with a 5-minute limit on an app, or by hand:

```bash
# Grant usage access without the settings screen
adb shell appops set com.nathanb.lock.raav GET_USAGE_STATS allow
# Watch the watcher (debug builds log the next check)
adb logcat -s UsageLimitWatcher BackgroundLock
```

## Support

Lock is free, without ads or tracking. If it helps you focus, you can [support me on Ko-fi](https://ko-fi.com/nathanpmdev) ☕

## Related projects

- [Foqos](https://github.com/awaseem/foqos): a great NFC-based app blocker for iOS

## License

[MIT](LICENSE)
