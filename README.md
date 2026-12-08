# Telefiles v2.0 — 100% Serverless Telegram Cloud Storage (Web + Kotlin Android)

Direct-to-Telegram personal cloud drive with **zero custom backend server**. Both the Web (PC) app and the native Kotlin Android app connect directly to Telegram MTProto, syncing folders, files, and folder-wise galleries automatically via your private `Telefiles Cloud` Telegram channel.

## Features

- **Zero Backend Server**:
  - **Web (PC)** connects directly from the browser to Telegram via GramJS over WebSockets (`wss://`).
  - **Android (Kotlin)** connects natively to Telegram via **TDLib (`com.github.tdlibx:td:1.8.56`)**.
  - Folders and file metadata sync automatically across PC & Mobile via a pinned `telefiles-index.json` manifest inside your private `Telefiles Cloud` Telegram channel.
- **Bidirectional PC ↔ Mobile QR Login**:
  - **Mobile logged in → Sign in on PC**: Unauthenticated PC shows a Telegram login QR (`tg://login?token=...`); tap **Scan PC QR** in Telefiles Mobile's built-in CameraX QR scanner to authorize PC instantly.
  - **PC logged in → Sign in on Mobile**: Click **Link Mobile via QR Code** on PC to show a pairing QR; tap **Scan QR Code from PC** on Mobile to auto-configure API credentials & request login while PC displays the incoming 5-digit Telegram code in real time.
- **Official Telegram Per-File Limits**: Automatically enforces **2 GB (2,000 MiB)** standard and **4 GB (4,000 MiB)** for Telegram Premium accounts (auto-detected via `isPremium`).
- **Multi-File & Whole-Folder Uploads**: Upload multiple files or entire nested folders (preserving subfolder hierarchy) on both Web (`webkitdirectory` + drag-and-drop) and Android (`OpenMultipleDocuments` + `OpenDocumentTree`).
- **Folder-Wise Gallery, Lightbox & Downloads**: Adaptive 1/2/3/4 cover mosaics, Photos/Videos filters, pinch-to-zoom / keyboard Lightbox, and direct downloads to browser or Android `Downloads/Telefiles/`.
- **Serverless Sharing**: Native OS Share Sheet (actual file via `FileProvider` on Android, Web Share API on PC) and direct forwarding to any Telegram chat/contact.
- **Android Auto-Upload for New Pictures**: WorkManager `ContentUri` + live `MediaStore` observer automatically backs up new camera photos straight to Telegram (`Camera Uploads` or any chosen folder).
- **In-App Update Checker (Android)**: Settings → **Check for Updates** checks GitHub Releases, downloads the latest `.apk`, and launches Android's Package Installer in-place via `FileProvider`.
- **Smooth GSAP Web Animations**: GPU-composited transitions honoring `prefers-reduced-motion`.

## Quick Start

### Web (PC) — Pure Static App
```bash
pnpm install
pnpm dev
```
Open `http://localhost:5173`. Enter your Telegram `api_id` and `api_hash` from [my.telegram.org/apps](https://my.telegram.org/apps) once (stored only in your browser), then log in via QR Code or Phone Number.

### Android App (Kotlin + TDLib APK)
Download **`Telefiles-v2.0.0.apk`** from **GitHub Releases**, or build locally:
```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
No backend server setup required — open the app and tap **Scan QR Code from PC** or sign in with your Telegram phone number.
