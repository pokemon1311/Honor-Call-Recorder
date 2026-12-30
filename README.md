# Honor Call Recorder (MagicOS & EMUI)

[![License: MIT](https://img.shields.io/badge/License-MIT-007DFF.svg)](LICENSE)
[![Release: v1.3.7](https://img.shields.io/badge/Release-v1.3.7-00A8E8.svg)](../../releases/latest)
[![Android 10–17](https://img.shields.io/badge/Android-10--17%20%7C%20MagicOS%207--11%20%7C%20EMUI-007DFF.svg)](#requirements)
[![Flavors](https://img.shields.io/badge/Builds-Offline%20(0%20Internet)%20%26%20Standard-1DB954.svg)](#choose-your-apk-standard-vs-offline)
[![Banking Safe](https://img.shields.io/badge/VoIP-Banking%20Safe%20(No%20Accessibility)-5856D6.svg)](#what-makes-it-native-grade)

An open-source, system-grade call recorder built for **HONOR MagicOS** and **Huawei EMUI** smartphones — especially **EEA / Global (`C431`)** models where stock call recording is hidden by regional SIM/MCC policies.

Designed around **"Works Immediately, HD Later"**: regular calls record out-of-the-box after a guided 4-step setup, while an interactive in-app MagicOS walkthrough unlocks **crystal-clear native modem (`VOICE_CALL`) and internal VoIP audio** via Shizuku — **without root or bootloader unlock**.

<p align="center">
  <img src="docs/screenshots/screenshot_incall.jpg" width="260" alt="Native Honor In-Call Floating Pill" />
  &nbsp;&nbsp;
  <img src="docs/screenshots/screenshot_home.jpg" width="260" alt="Honor Call Recorder Light Mode" />
  &nbsp;&nbsp;
  <img src="docs/screenshots/screenshot_dark.jpg" width="260" alt="Honor Call Recorder Dark Mode" />
</p>

---

## Choose Your APK (`standard` vs `offline`)

Every release ships **two signed APKs** compiled from the exact same source tree alongside `SHA256SUMS.txt` (see [SECURITY.md](SECURITY.md) for the full security model):

| Variant | File in Releases | Network Permissions | Best For |
| :--- | :--- | :--- | :--- |
| **Standard** *(Online Updater)* | `HonorCallRecorder-vX.Y.Z-standard.apk` | `INTERNET`, `REQUEST_INSTALL_PACKAGES` *(manual GitHub Release check + SHA-256 verification only)* | Most users — includes a 1-tap **"Check for updates"** button in Settings (ideal on devices without Play Store). |
| **Offline** *(Air-Gapped)* | `HonorCallRecorder-vX.Y.Z-offline.apk` | **None (`0` network permissions, `0` network classes)** | Maximum privacy / strict zero-network threat models. Updates are installed manually or via Obtainium. |

> Both variants share the same `com.honor.callrecorder` package ID and release signing certificate, and neither performs any background network activity, analytics, or telemetry.

---

## What Makes It Native-Grade

### 1. Native Line & Internal Audio (No Root)
- **GSM Modem Line Capture (`VOICE_CALL`):** Runs an isolated privileged audio service through **Shizuku (`uid=2000` / `com.android.shell`)** to record both sides directly from the cellular audio path — crystal-clear over earpiece, speaker, or Bluetooth headset, with no room echo or call-recording announcement tone.
- **`RINGING` Pre-Warming:** Binds the Shizuku user service as soon as an incoming call starts ringing so recording begins within milliseconds of answering (no clipped first 2–3 seconds).
- **Voice Clarity & Noise Reduction (DSP):** Optional on-device processing during recording — 115 Hz rumble filter, gentle noise gate for background hiss during pauses, automatic leveling of quiet callers, hardware `NoiseSuppressor` / `AutomaticGainControl`, and a soft-knee limiter that prevents clipping when both sides talk at once.
- **Internal VoIP Audio (`.wav`) + Automatic `.m4a` Fallback:** Captures internal app playback mixed with microphone audio on Android 10–17 (with multi-signature reflection fallbacks across Android 10–13, 14, and 15–17). Works immediately via standard microphone fallback even before Shizuku is configured.

### 2. Stock Honor / Huawei Call Log & Sound Recorder Integration
- **Exact `@` Filename Protocol:** Saves directly to `/storage/emulated/0/Sounds/CallRecord/` using Honor's native `ContactName@+Number_yyyyMMddHHmmss.m4a` convention so recordings appear automatically inside the stock **Honor Phone Call Log** and **Sound Recorder**.
- **3-Tier Contact Name Resolution (MagicOS & EMUI Compatible):**
  1. Hierarchical national/international number matching (`10 → 6` digits after stripping `00` and trunk `0`, aligning `079...` / `061...` contacts with `+41...` / `+387...` caller IDs).
  2. `CallLog` cached name harvesting.
  3. Deduplicated per-number `ContactsContract.PhoneLookup` fallback — resolves contact names reliably even on Chinese EMUI/HarmonyOS builds that restrict unfiltered bulk contact queries.

### 3. Banking-Safe WhatsApp, Viber & VoIP Auto-Recording
- Automatically detects calls and caller names across **WhatsApp, Viber, Telegram, Messenger, Instagram, and Signal** using `NotificationListenerService` + `AudioManager.MODE_IN_COMMUNICATION` (with a 45-second battery-safe polling timeout).
- **Zero `AccessibilityService` Required:** Never triggers security blocks in banking, government ID, or payment apps.

### 4. Non-Technical Onboarding & Android 13–17 "Restricted Settings" Guide
- **4-Step Linear Setup Wizard:** Single primary button per screen that chains runtime dialogs, requests battery exemption via a 1-tap system prompt, and deep-links straight to `package:com.honor.callrecorder` toggles (no hunting through 150-app lists).
- **Visual Restricted Settings Helper:** Guides sideload users on Android 13–17 past the greyed-out *"Restricted setting"* notification toggle in two taps (`App Info → ⋮ → Allow restricted settings`).
- **In-App 3-Slide MagicOS Shizuku Guide:** Interactive step-by-step slides with exact MagicOS menu paths and direct shortcuts to *About Phone* and *Developer Options*.

### 5. Archive-Ready Player & Management (Tested on 2,350+ Recordings)
- **Instant Async Loading:** Single bulk `MediaStore` duration query + cached metadata loads 2,000+ recordings smoothly without main-thread freezes.
- **Recordings First Layout:** Settings stay neatly tucked behind the top-bar tuning icon by default so search, horizontal date chips, the **Calendar Date Picker**, and recent calls are immediately visible.
- **Sticky Bottom Mini-Player:** Clear circular Play/Pause buttons on every card open a persistent bottom dock with smooth scrubbing, **`-10s` / `+10s`** skip buttons, pitch-preserved **`1x` / `1.5x` / `2x`** playback speed, a live **Clear Voice** EQ, and a **`+6 dB` / `+12 dB`** loudness boost (works on older recordings too).
- **Multi-Select & 5-Second Undo Delete:** Long-press any recording to enter multi-select mode (with 1-tap **"Select day"**, batch sharing, and batch deletion). Deleting hides items immediately and shows a **5-second crash-safe Undo Snackbar** before physical deletion — preventing accidental loss without annoying confirmation pop-ups.
- **At-a-Glance Visual Badges:** Color-coded **`GSM`** vs **`WhatsApp` / `Viber` / `Telegram`** badges paired with **`HD`** (modem/internal) vs **`MIC`** (standard mic) quality tags.

---

## Supported Languages

Automatically follows your device language across 9 Android locale configurations:
- **English** (default)
- **Hrvatski / Bosanski / Srpski**
- **Deutsch**
- **Русский**
- **Español**
- **Français**
- **简体中文**

---

## Installation & Quick Setup

1. Download **`HonorCallRecorder-v1.3.7-standard.apk`** (with GitHub updater) or **`HonorCallRecorder-v1.3.7-offline.apk`** (zero network permissions) from [**Releases**](../../releases/latest).
   - *(Optional)* Verify integrity against `SHA256SUMS.txt`:
     ```bash
     sha256sum -c SHA256SUMS.txt
     ```
2. Open **Call Recorder** and walk through the **4-Step Setup Wizard** (*Allow basic permissions → Allow background battery → Toggle `Sounds/CallRecord` & floating pill → Optional VoIP notification access*).
   - **Sideload tip (Android 13–17):** If the VoIP Notification Access toggle is greyed out (*"Restricted setting"*), tap **"1. Unlock Restricted Settings"** right inside Step 4 → tap **`⋮`** in the top-right corner of App Info → **"Allow restricted settings"**. *(Installing/updating via [Obtainium](https://github.com/ImranR98/Obtainium) avoids Android's Restricted Settings lock automatically.)*
3. **Calls already record immediately!** Whenever you want direct HD modem caller audio, tap **"Want crystal-clear caller audio? (2 min setup)"** on the home screen and follow the 3-slide MagicOS Shizuku guide (*Wireless Debugging → 6-digit pairing code → Start*).
4. *(Recommended on MagicOS / EMUI)* In **Settings → Battery → App launch → Call Recorder**, disable *Manage automatically* and leave *Auto-launch*, *Secondary launch*, and *Run in background* enabled.

---

## Architecture & Reliability Highlights

- **Deterministic `CallSession` State Machine:** Sealed session states (`Idle`, `Gsm`, `Voip`, `Manual`) prevent duplicate `OFFHOOK` events (call waiting) from interrupting active GSM recordings and cleanly hand over from VoIP to incoming GSM calls.
- **Android 14–17 Foreground Service Safety:** All background FGS launches wrap `ForegroundServiceStartNotAllowedException` / `SecurityException` with `microphone|specialUse` fallback handling.
- **Privacy-Clean Logging:** Zero phone numbers, contact names, or notification contents are ever written to `logcat`.
- **JVM Unit Test Suite:** Automated tests cover Honor `@` filename formatting, Unicode/emoji code-point-safe contact sanitization, trunk-`0` vs international phone matching, SemVer pre-release comparison, SHA-256 checksum parsing, and audio source fallback order.

---

## Building & Testing from Source

Requires **JDK 17+** (compatible up to Java 25 with Gradle 9.2+):

```bash
# Run JVM unit tests for both product flavors
./gradlew testStandardDebugUnitTest testOfflineDebugUnitTest

# Build debug APKs
./gradlew assembleStandardDebug assembleOfflineDebug
```

To produce signed release APKs, create a local `signing.properties` in the repository root (gitignored) containing `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`, then run:

```bash
./gradlew assembleStandardRelease assembleOfflineRelease
```

---

## Legal Notice

Call recording regulations vary by country and state. You are solely responsible for complying with applicable laws and informing call participants where required.

## License

MIT License — see [LICENSE](LICENSE).
