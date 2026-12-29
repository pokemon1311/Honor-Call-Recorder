# Security & Privacy Policy

## Privacy by Design

- **Zero Network Access:** `Honor Call Recorder` does **not** declare `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE`. No recordings, call logs, contacts, or analytics ever leave your device.
- **Local-Only Storage:** All recordings are stored locally in `/storage/emulated/0/Sounds/CallRecord/` and `android:allowBackup="false"` is enforced in the manifest.
- **Minimal Privileges:** Shizuku (`uid=2000`) is used exclusively for invoking Android's privileged audio capture APIs (`VOICE_CALL` / internal audio capture) without root or bootloader unlock.

## Reporting a Vulnerability

If you discover a security or privacy issue in this repository, please open a private security advisory on GitHub or report it responsibly before public disclosure.
