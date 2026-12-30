# Security & Privacy Policy

## Two Auditable Build Flavors (`offline` vs `standard`)

To eliminate any ambiguity around network permissions in a call-recording application, **Honor Call Recorder** is compiled in two distinct Gradle product flavors from the same open-source codebase:

1. **`offline` (`HonorCallRecorder-vX.Y.Z-offline.apk`) — Zero Network Permissions:**
   - Declares **neither** `android.permission.INTERNET` **nor** `android.permission.REQUEST_INSTALL_PACKAGES`.
   - Excludes the network updater class at compile time (`BuildConfig.HAS_UPDATER = false`).
   - Enforced by the Android OS kernel to have **zero** network socket access.

2. **`standard` (`HonorCallRecorder-vX.Y.Z-standard.apk`) — Verified GitHub Releases Updater:**
   - Includes `android.permission.INTERNET` and `android.permission.REQUEST_INSTALL_PACKAGES` **exclusively** for the manual *"Check for updates"* action in Settings (`https://api.github.com/repos/pokemon1311/Honor-Call-Recorder/releases/latest`).
   - **Mandatory HTTPS & SHA-256 Verification:** Refuses non-HTTPS redirects, strictly filters official flavor-matching APK assets, and verifies the downloaded APK's **SHA-256 hash** against the release's `SHA256SUMS.txt` / GitHub asset digest before invoking Android's `PackageInstaller` (which additionally enforces signing certificate continuity). Mismatched or unverified files are immediately deleted and rejected with a `SecurityException`.
   - Performs **zero** background network polling, analytics, crash reporting, or data uploads.

## Privacy Guarantees (Both Flavors)

- **100% On-Device Audio & Metadata:** Recordings are stored strictly on your device in `/storage/emulated/0/Sounds/CallRecord/` with `android:allowBackup="false"` enforced in `AndroidManifest.xml`.
- **Zero PII in Logs:** Phone numbers, contact names, and VoIP notification text are stripped from all `logcat` statements.
- **Banking-Safe VoIP Detection:** VoIP calls (WhatsApp, Viber, Telegram, Messenger, Instagram, Signal) are detected via `NotificationListenerService` + `AudioManager.MODE_IN_COMMUNICATION` (with a 45-second polling timeout) instead of `AccessibilityService`, avoiding screen-reading permissions and banking-app blocks.
- **Minimal Privileged Scope:** Shizuku (`uid=2000` / `com.android.shell`) is optional and used exclusively to access Android's native call/playback audio sinks (`VOICE_CALL` and `AudioPlaybackCapture`) without root.
- **Secret Hygiene:** Keystores (`*.jks`, `*.keystore`), `signing.properties`, `local.properties`, and internal review handoff notes are excluded from version control via `.gitignore`.

## Verifying Release Checksums

Download the APK and `SHA256SUMS.txt` from the [latest GitHub Release](../../releases/latest) and run:

```bash
# Linux / macOS
sha256sum -c SHA256SUMS.txt

# Windows PowerShell
Get-FileHash .\HonorCallRecorder-v1.3.7-standard.apk -Algorithm SHA256
Get-Content .\SHA256SUMS.txt
```

## Reporting a Vulnerability

If you discover a security or privacy vulnerability, please report it via GitHub's private security advisory feature on this repository so it can be resolved responsibly before public disclosure.
