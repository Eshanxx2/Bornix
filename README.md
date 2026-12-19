# Bornix বোর্নিক্স

**Bornix** is an original, privacy-first Android keyboard for Bangla + English typing, built for Eshan.

## Features (v1.3.0)

### Typing & layouts
- 🇬🇧 English QWERTY with Shift / Caps Lock (long-press Shift)
- 🇧🇩 Bangla **phonetic** typing (Avro-style): `ami` → আমি, `kemon acho` → কেমন আছো, with composing preview
- 🇧🇩 Bangla **Probhat** fixed layout (Shift for ধ, ঠ, ফ, ঊ, ঈ …)
- Layout cards on the home screen: English, Avro (অভ্র phonetic), Probhat, Jatiyo, Bangla alphabetical (বর্ণক্রম), Arabic — tap to make a layout active; 🌐 key or long-press space cycles layouts
- One-tap language toggle (বাংলা ↔ EN), numbers & symbols pages (?123)
- **Double-space দাঁড়ি** — double-tap space in Bangla to insert "।"
- **One-hand mode** — shrink and shift the keyboard to either side
- **Voice typing** — dictate instead of typing (only when you tap the mic)

### Emoji, stickers & media
- 😊 Emoji page (~2,977 emojis incl. skin-tone variants, generated from Unicode ranges; search included) with **categories**, **skin-tone** variants, and emoji **remix** (pick two emojis, insert the combined pair; recents saved)
- **Sticker + GIF maker** — Bangla text + emoji + colors -> PNG sticker / animated GIF, save & share
- **Draw pad** — sketch on the keyboard and send it as an image
- 📋 Clipboard panel with history + pin (long-press to pin), including **image clipboard**
- 💾 Clipboard backup export/import (JSON file outside app storage, survives uninstall)

### Tools
- **Calculator** built into the keyboard
- **Search shortcuts** — search the web for selected/typed text without leaving the app you're in (only when you tap search)
- **Text repeater** — repeat a word or message many times
- **Quick messages** — save your own ready-made replies and insert them in one tap
- **AI reply** — generate a reply suggestion using **your own Gemini API key** (see Privacy)

### Themes & settings
- **26 themes**, plus a **custom photo theme** using your own picture as the keyboard background
- **Snowfall** effect over the keys
- Accent colors with visible selected mark, adjustable keyboard height, optional number row
- Haptic feedback toggle, key popup preview, key-sound and auto-cap toggles
- Sectioned settings (Typing & Input, Haptics & Sound, Layout & Keys, Voice & Tools, Languages, About) with bottom pill navigation

## Privacy
Bornix uses the `INTERNET` permission for only two things:

1. Checking the owner's remote switch (`switch.json` in this repo) — a tiny public JSON file.
2. Actions **you** start yourself: a search shortcut, an AI reply request, or voice typing. Nothing is sent unless you tap for it.

Your Gemini API key for AI reply is **stored locally on your phone only** — it is never uploaded anywhere except directly to Google's API when you request an AI reply. Nothing you type is collected. `VIBRATE` is for haptics. No ads, no tracking, no account.

## Remote switch
The owner can disable installed copies by editing `switch.json` in this repo and setting `"enabled": false` (optionally with a `"message"`). The app checks on open and when the keyboard appears (throttled, background, fail-open when offline using the last known state).

- Optional unsend recovery (default OFF, notification access, local only)

## Phase 2 (planned, not in v1.3.0)
- Full handwriting recognition
- AI reply without your own Gemini key is **not** included — bring your own key

## Build
Requires JDK 17 + Android SDK 34.

```bash
gradle assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

GitHub Actions (`.github/workflows/build-apk.yml`) builds `Bornix.apk` on every push to `main` and uploads it as a workflow artifact.

## Signing
Release builds use a permanent release keystore (`keystore/bornix-release.p12` in this repo); its passwords come only from environment variables / GitHub Actions secrets, never from code. Because the signing key never changes, every new version installs over the previous one without uninstalling.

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
