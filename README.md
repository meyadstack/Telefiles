# Telefiles — Serverless Telegram Cloud Storage for Android

**Telefiles** is a native **Kotlin + Jetpack Compose** Android cloud drive backed directly by your own Telegram account via **TDLib** — with **zero custom backend server**.

All files are stored uncompressed inside your private `Telefiles Cloud` Telegram channel, with nested folders and metadata synced via a pinned `telefiles-index.json` manifest.

## Features (v2.1.0)

- **100% Serverless (Direct MTProto via TDLib)**: Connects natively from Android to Telegram (`com.github.tdlibx:td:1.8.56`) with zero intermediary server.
- **Modern UI with Light, Dark & System Themes**: Dedicated **Files**, **Gallery**, and **Settings** tabs, quick top-bar Light/Dark toggle, and high-contrast inputs so everything you type is clearly visible.
- **Official Telegram Per-File Limits**: Enforces **2 GB (2,000 MiB)** standard and **4 GB (4,000 MiB)** automatically for Telegram Premium accounts.
- **Live Notification Bar Progress**: Background uploads, downloads, auto-upload backups, and in-app updates display real-time progress and completion status in the Android notification bar.
- **Multi-File & Whole-Folder Uploads**: Upload multiple files or an entire folder tree while preserving nested subfolders.
- **EXIF-Corrected Folder Gallery & Pinch-to-Zoom Lightbox**: Portrait and landscape photos render upright with adaptive album cover mosaics, Photos/Videos filters, Share, Download, and Delete actions.
- **Smart Delete Option**: Deleting any file prompts with an optional **"Also remove from this device"** checkbox to remove the matching local copy from your phone Gallery or Downloads as well.
- **Auto-Upload New Pictures**: Background `WorkManager` + `MediaStore` observer automatically backs up new camera photos to your chosen folder.
- **In-App Self-Updater (Upgrade-Safe)**: Settings → **Check for Updates** fetches public GitHub Releases directly (no token needed), downloads the latest APK, and installs in-place while preserving your Telegram session and files.

## Download & Install

Grab the latest **`Telefiles-v2.1.0.apk`** from [GitHub Releases](https://github.com/meyadstack/Telefiles/releases/latest).

## Build from Source

```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
