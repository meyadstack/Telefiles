# Telefiles — Telegram-Backed Cloud Storage (Web + Android)

Multi-user personal cloud storage powered by Telegram MTProto (GramJS), Node.js/Express, SQLite, React + GSAP, and a native Kotlin Jetpack Compose Android app.

## Features

- **Telegram Phone & QR Code Sign-In**: Authenticate via Telegram phone number (OTP + optional 2FA password) **or** scan a Telegram login QR code (`Settings → Devices → Link Desktop Device`) on both Web and Android.
- **Private Telegram Channel Storage & Official File Limits**: Automatically creates (or reconnects to) a private `Telefiles Cloud` channel per account, keeping Saved Messages clean. Uploads preserve original quality (`forceDocument: true`) while enforcing Telegram's exact per-file limits client-side and server-side: **2 GB (2,000 MiB)** standard / **4 GB (4,000 MiB)** automatically detected for Telegram Premium accounts.
- **Multi-File & Whole-Folder Uploads**: Upload multiple files at once or upload entire nested folders (via folder picker or drag-and-drop on Web; `OpenMultipleDocuments` + `OpenDocumentTree` on Android) with automatic nested subfolder reconstruction and live progress.
- **Folder-Wise Gallery & Lightbox**: Browse photos and videos organized by folder albums (adaptive 1/2/3/4-tile cover mosaics), media type filters, instant WebP thumbnails, full-screen Lightbox (`←`/`→`/`Esc` on web, pinch-to-zoom on Android), and 4 KB-aligned HTTP `Range` (`206 Partial Content`) streaming.
- **Public Share Links**: Generate expiring or permanent public share links (`/s/:token`) for any file or folder, share via clipboard or Android's native Share Sheet, track download counts, and revoke links anytime.
- **Android Auto-Upload for New Pictures**: Native background photo backup powered by WorkManager `ContentUri` triggers and a foreground `MediaStore` observer — automatically uploads new pictures to `Camera Uploads` (or any chosen folder) as soon as they arrive.
- **Smooth GSAP Web Animations**: GPU-composited `transform`/`opacity`/`scaleX` GSAP transitions across auth steps, folder/gallery items, modals, and upload trays, respecting `prefers-reduced-motion`.
- **Multi-User Security**: AES-256-GCM encrypted Telegram sessions and `HttpOnly` signed session cookies, strictly isolating every account's drive. Includes an optional **Local Sandbox** mode for instant local testing.

## Quick Start

### 1. Configure Telegram API Credentials
1. Visit [https://my.telegram.org/apps](https://my.telegram.org/apps) and create an application to obtain your `api_id` and `api_hash`.
2. Copy `.env.example` to `.env` and fill in `TELEGRAM_API_ID` and `TELEGRAM_API_HASH` — or save them directly from the in-app **Server Telegram API Credentials** form on the sign-in screen.

```bash
cp .env.example .env
```

### 2. Run Locally (Web + Backend)
```bash
pnpm install
pnpm dev
```
- Web app: `http://localhost:5173`
- Backend API: `http://localhost:3001`

### 3. Production Build
```bash
pnpm build
pnpm start
```

### 4. Android App (Kotlin / Jetpack Compose APK)
Download the pre-built **`Telefiles-v1.0.0.apk`** from the **GitHub Releases** tab, or build locally from `android/`:

```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

In the Android app, tap **Server** on the sign-in screen to point it to your Telefiles backend (`http://10.0.2.2:3001` for Android Emulator, or `http://<your-computer-lan-ip>:3001` on the same Wi-Fi).
