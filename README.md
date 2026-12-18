# Bornix বোর্নিক্স

**Bornix** is an original, privacy-first, fully offline Android keyboard for Bangla + English typing, built for Eshan.

## Features (v1.1.1)
- 🇬🇧 English QWERTY with Shift / Caps Lock (long-press Shift)
- 🇧🇩 Bangla **phonetic** typing (Avro-style): `ami` → আমি, `kemon acho` → কেমন আছো, with composing preview
- 🇧🇩 Bangla **Probhat** fixed layout (Shift for ধ, ঠ, ফ, ঊ, ঈ …)
- One-tap language toggle (বাংলা ↔ EN)
- Numbers & symbols pages (?123)
- 📋 Clipboard panel with history + pin (long-press to pin)
- 😊 Emoji page — 184 glossy emojis (Noto Color Emoji artwork), scrollable, 8 per row
- 💾 Clipboard backup export/import (JSON file outside app storage, survives uninstall)
- Haptic feedback toggle, key popup preview
- Layout cards on the home screen: English, Avro (অভ্র phonetic), Probhat, Jatiyo, Bangla alphabetical (বর্ণক্রম), Arabic — tap to make a layout active; 🌐 key or long-press space cycles layouts
- Themes: Bornix Colorful (multi-color keys), Classic Dark, AMOLED black, Classic Light; accent colors with visible selected mark, adjustable keyboard height, optional number row
- Sectioned settings (Typing & Input, Haptics & Sound, Layout & Keys, Voice & Tools, Languages, About) with auto-cap and key-sound toggles, bottom pill navigation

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

## Clipboard backup
In the Bornix app: **ক্লিপবোর্ড ব্যাকআপ সেভ করো (Export)** saves pinned + clipboard history to a
`bornix-clipboard-backup.json` file you choose (e.g. Downloads). After reinstalling Bornix,
**ব্যাকআপ থেকে ফিরিয়ে আনো (Import)** restores it. The file lives outside app storage, so it
survives uninstalling Bornix.

## License / originality
All code in this repository is original work written for Bornix. It was inspired only by the general feature idea of a Bangla+English privacy keyboard; no third-party keyboard code, name, or branding were copied.

Emoji artwork: **Noto Color Emoji** by Google, licensed under the SIL Open Font License 1.1
(https://scripts.sil.org/OFL). Rendered PNGs are packed in `app/emoji-assets.zip.b64` and
unpacked into assets at build time. No Apple emoji artwork is used.
