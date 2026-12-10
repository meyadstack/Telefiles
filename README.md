# Telefiles — Serverless Telegram Cloud Storage for Android

**Telefiles** is a native **Kotlin + Jetpack Compose** Android cloud drive backed directly by your own Telegram account via **TDLib** — with **zero custom backend server**.

All files are stored uncompressed inside your private `Telefiles Cloud` Telegram channel, with nested folders and metadata synced via a pinned `telefiles-index.json` manifest.

## Features (v2.6.0)

- **Mobile Data vs. Wi-Fi-Only Backup Toggle**: Control whether backups run over **Wi-Fi only** (default — automatically pauses on cellular and resumes the instant Wi-Fi connects via Android `UNMETERED` constraints) or **Wi-Fi & mobile data** from **Settings → Device folder backup** (also visible as a quick pill in **Auto-upload**).

- **In-App Video Player (Media3 ExoPlayer) & Video Thumbnails**: Tap any backed-up video in **Gallery** or **Files** to play it right inside Telefiles with native transport controls, seek scrubbing, instant cached playback (or live download progress), automatic pause when swiping pages or backgrounding, and real video frame thumbnails across folders and albums.

- **Device Storage Pie Chart (Telefiles vs. Telegram) & Cache Cleaner**: Visualize how much on-device storage **Telefiles** (cache & downloaded media vs. app & session DB) and **Telegram** (app & data vs. cache, via Android Usage Access) use on your phone with an animated donut pie chart, phone storage bar, and one-tap **Clear Telefiles cache** that frees local cache without touching your session or cloud files.

- **Automatic Photos & Videos Backup (Same Folders)**: Both **Device Folder Backup** and **Auto-Upload** now automatically detect, observe, and back up **both photos and videos** into the exact same folder (`Camera`, `Marriage Picture`, etc.) — never creating separate video folders.

- **Uninterrupted Background Backups & Transfers (Foreground Service)**: Folder backups, uploads, downloads, and auto-uploads run in a dedicated Android `dataSync` Foreground Service with partial wake lock, Wi-Fi lock, live progress & Cancel button in the notification bar, and periodic cloud index checkpoints every 10 files — so transfers keep running at full speed when you switch apps or lock your phone.

- **Multi-Select for Photos, Files & Folders**: Long-press any folder, album, photo, or file to enter selection mode, select all, and batch **Move**, **Hide / Unhide**, **Download**, **Share** (multi-item Android share sheet), or **Delete** (with optional local device removal).
- **Biometric App Lock & True Hidden Folders Vault**: Lock the entire app with fingerprint, face unlock, or device PIN via AndroidX `BiometricPrompt`, and hide private folders completely from **Files**, **Gallery**, **Search**, **Category Filters**, and storage counts — accessible strictly inside **Settings → Hidden folders** after biometric unlock, auto-relocking when you leave the app.
- **File Category Filter Pills**: Filter your Files tab instantly by **All**, **Photos**, **Videos**, **Documents**, **Audio**, **Archives**, and **Other** with live tabular counts and folder breadcrumbs.
- **New Adaptive Telefiles App Icon & Crisp Theme Typography**: Redesigned obsidian-and-cobalt folder vault launcher icon (with Material You monochrome support) and theme-safe typography across Light, Dark, and System modes.

- **100% Serverless (Direct MTProto via TDLib)**: Connects natively from Android to Telegram (`com.github.tdlibx:td:1.8.56`) with zero intermediary server.
- **Smooth Motion & Light/Dark/System Themes**: Fluid directional folder & tab transitions, animated Light/Dark color themes, spring press feedback, image crossfades, and hierarchical Back button navigation inside folders.
- **Swipeable Photo Lightbox**: Scroll/swipe seamlessly left and right between photos with pinch-to-zoom, double-tap zoom, and instant thumbnail-to-HD crossfades.
- **Chronological Date & Time Sorting**: All images and media are sorted newest-first by capture date & time (EXIF / MediaStore / filename timestamps) with date section headers in Gallery.
- **Smart Device Folder Backup (Exact Folder Names)**: Scans your phone's picture folders to detect which pictures aren't backed up yet; approve any folder (e.g. `Camera`, `Screenshots`, `WhatsApp Images`) to back up unbacked-up pictures under the exact same folder name.
- **Official Telegram Per-File Limits**: Enforces **2 GB (2,000 MiB)** standard and **4 GB (4,000 MiB)** automatically for Telegram Premium accounts.
- **Live Notification Bar Progress**: Background uploads, downloads, auto-upload backups, and in-app updates display real-time progress and completion status in the Android notification bar.
- **Multi-File & Whole-Folder Uploads**: Upload multiple files or an entire folder tree while preserving nested subfolders.
- **EXIF-Corrected Folder Gallery & Pinch-to-Zoom Lightbox**: Portrait and landscape photos render upright with adaptive album cover mosaics, Photos/Videos filters, Share, Download, and Delete actions.
- **Smart Delete Option**: Deleting any file prompts with an optional **"Also remove from this device"** checkbox to remove the matching local copy from your phone Gallery or Downloads as well.
- **Auto-Upload New Pictures**: Background `WorkManager` + `MediaStore` observer automatically backs up new camera photos to your chosen folder.
- **In-App Self-Updater (Upgrade-Safe)**: Settings → **Check for Updates** fetches public GitHub Releases directly (no token needed), downloads the latest APK, and installs in-place while preserving your Telegram session and files.

## Download & Install

Grab the latest **`Telefiles-v2.6.0.apk`** from [GitHub Releases](https://github.com/meyadstack/Telefiles/releases/latest).

## Build from Source

```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
