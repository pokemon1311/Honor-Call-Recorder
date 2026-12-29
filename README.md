# Honor Call Recorder (MagicOS)

[![License: MIT](https://img.shields.io/badge/License-MIT-007DFF.svg)](LICENSE)
[![Android 10–17](https://img.shields.io/badge/Android-10--17%20%7C%20MagicOS%207--11-007DFF.svg)](#requirements)
[![Offline](https://img.shields.io/badge/Network-100%25%20Offline%20(No%20Internet)-1DB954.svg)](SECURITY.md)
[![No Root](https://img.shields.io/badge/Root-Not%20Required%20(Shizuku)-5856D6.svg)](#quick-setup)

A native-feeling, open-source call recorder crafted specifically for **HONOR MagicOS** smartphones — including **EEA / Global (`C431`)** devices where built-in call recording is hidden by regional SIM/network restrictions.

<p align="center">
  <img src="docs/screenshots/screenshot_incall.jpg" width="260" alt="Native Honor In-Call Floating Pill" />
  &nbsp;&nbsp;
  <img src="docs/screenshots/screenshot_calllog.png" width="260" alt="Native Honor Call Log Recording Sync" />
</p>
<p align="center">
  <img src="docs/screenshots/screenshot_home.jpg" width="260" alt="Honor Call Recorder Light Mode" />
  &nbsp;&nbsp;
  <img src="docs/screenshots/screenshot_dark.jpg" width="260" alt="Honor Call Recorder Dark Mode" />
</p>

---

## Key Features

- **Crystal-Clear Native Line Audio (No Root):** Uses **Shizuku** (`uid=2000` / `CAPTURE_AUDIO_OUTPUT`) to capture GSM modem audio (`VOICE_CALL`) and internal VoIP audio cleanly — no room noise, no announcement voice, works even with Bluetooth headsets.
- **Native Honor Call Log & Sound Recorder Sync:** Saves recordings directly to `/Sounds/CallRecord/` using Honor's exact `ContactName@+Number_yyyyMMddHHmmss.m4a` naming scheme so recordings automatically appear inside the stock **Honor Phone Call Log** and **Honor Sound Recorder**.
- **GSM + App Calls (VoIP):** Automatic or manual recording for standard phone calls plus per-app toggles for **WhatsApp, Viber, Telegram, Messenger, Instagram, and Signal**.
- **Date Strip & Calendar Picker:** Scrollable horizontal date bar + built-in **Calendar Date Picker** with daily grouping so you can jump straight to any day's calls.
- **Live Honor / Huawei Contact Lookup:** Automatically resolves caller names directly from Honor/Huawei Contacts and Call Log.
- **Honor MagicOS Visual Identity:** Material 3 Light & Dark themes, floating draggable in-call capsule with live timer, built-in audio player, search, and filters.
- **100% Offline & Private:** Zero `INTERNET` permission. Nothing ever leaves your device.

## Supported Languages

Automatically adapts to your phone's system language:
- **English** (default)
- **Hrvatski / Srpski / Bosanski**
- **Deutsch**
- **Русский**
- **Español**
- **Français**
- **简体中文**

## Requirements

1. **HONOR smartphone running MagicOS** (Android 10–17 / MagicOS 7–11).
2. **[Shizuku](https://github.com/RikkaApps/Shizuku/releases)** installed and started via **Wireless Debugging** (or USB ADB) — required once per reboot to enable `VOICE_CALL` / internal audio capture without root.

## Quick Setup

1. Install **Shizuku** and start it via *Developer Options → Wireless Debugging* (takes 3 seconds, no PC required).
2. Download and install the latest signed APK from [**Releases**](../../releases).
3. Open **Call Recorder** and tap **Grant Shizuku permission → Allow all the time**.
4. Grant the requested permissions (Microphone, Phone, Contacts, Call Log, All Files Access for `Sounds/CallRecord`, Display over other apps, and Accessibility Service).
5. *(Recommended on MagicOS)* Open **Settings → Battery → App launch → Call Recorder**, turn off *Manage automatically*, and keep *Auto-launch*, *Secondary launch*, and *Run in background* enabled.

## Building from Source

```bash
./gradlew :app:assembleDebug
```

To build a signed release APK, create a local `signing.properties` (excluded by `.gitignore`) with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`, then run:

```bash
./gradlew :app:assembleRelease
```

## Legal Notice

Call recording laws vary by country and jurisdiction. You are solely responsible for complying with local laws and notifying call participants where required.

## License

MIT License — see [LICENSE](LICENSE).
