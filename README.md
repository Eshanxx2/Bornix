# Bornix বোর্নিক্স

**Bornix** is an original, privacy-first, fully offline Android keyboard for Bangla + English typing, built for Eshan.

## Features (v1.0.0)
- 🇬🇧 English QWERTY with Shift / Caps Lock (long-press Shift)
- 🇧🇩 Bangla **phonetic** typing (Avro-style): `ami` → আমি, `kemon acho` → কেমন আছো, with composing preview
- 🇧🇩 Bangla **Probhat** fixed layout (Shift for ধ, ঠ, ফ, ঊ, ঈ …)
- One-tap language toggle (বাংলা ↔ EN)
- Numbers & symbols pages (?123)
- 📋 Clipboard panel with history + pin (long-press to pin)
- 😊 Emoji page
- Haptic feedback toggle, key popup preview
- Dark / light theme, accent colors, adjustable keyboard height
- Settings screen with enable/choose-keyboard steps

## Privacy
Bornix requests **no INTERNET permission** — only `VIBRATE` for haptics. Nothing you type leaves your phone. No ads, no tracking, no account.

## Build
Requires JDK 17 + Android SDK 34.

```bash
gradle assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

GitHub Actions (`.github/workflows/build-apk.yml`) builds `Bornix.apk` on every push to `main` and uploads it as a workflow artifact.

## Install
1. Install `Bornix.apk`
2. Open Bornix → **Enable** → turn on Bornix Keyboard
3. **Choose keyboard** → select Bornix

## License / originality
All code in this repository is original work written for Bornix. It was inspired only by the general feature idea of a Bangla+English privacy keyboard; no third-party keyboard code, assets, name, or branding were copied.
