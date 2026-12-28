# YouTube Clean (Rust-Powered WebView Client)

![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)
![Core](https://img.shields.io/badge/Adblock-Rust%20%28adblock--rust%29-orange?logo=rust&logoColor=white)
![Architecture](https://img.shields.io/badge/ABI-arm64--v8a-blue)

A lightweight, fast Android WebView client for YouTube powered by Brave's **`adblock-rust`** engine via JNI, featuring a pure AMOLED dark UI and built-in quality-of-life enhancements with minimal RAM overhead.

---

## ✨ Features

- **Native Rust Adblocking (`adblock-rust`):** Intercepts and blocks ad/tracker network requests at native speed via JNI, backed by a lightweight custom YouTube filter list (`yt_filters.txt`).
- **Player & UI Ad Cleaner:** Automatically skips or hides any remaining in-player ads and promotional banners.
- **AMOLED Dark Theme:** Pure `#000000` black interface with rounded video thumbnails and a clean, distraction-free layout.
- **Background Playback:** Continues playing audio seamlessly when switching apps or turning off the screen via a lightweight media foreground service.
- **SponsorBlock:** Automatically skips sponsor segments, self-promotions, and interaction reminders with a subtle toast notification.
- **Return YouTube Dislike:** Fetches and displays the dislike count directly beside the dislike button.
- **Volume Master (up to 400%):** Floating audio booster powered by Web Audio `GainNode` and `DynamicsCompressor` to boost quiet videos without harsh clipping.
- **Deep Links Support:** Opens `youtube.com`, `m.youtube.com`, and `youtu.be` links directly inside the app.
- **Immersive Fullscreen:** Automatic landscape rotation and system bar hiding during fullscreen video playback.

---

## 🏗️ Architecture

The app uses a lightweight two-layer approach for speed and low memory usage:

1. **Network Layer (Rust + JNI):** `adblock_jni` compiles `adblock-rust` into a native `.so` library (`libadblock_jni.so`), called from `WebViewClient.shouldInterceptRequest`.
2. **UI & Enhancement Layer (Kotlin + JS/CSS):** Handles fullscreen transitions, background playback (`BackgroundWebView` + `PlaybackService`), AMOLED styling, SponsorBlock, Return YouTube Dislike, and Volume Master.

---

## 📥 Installation

1. Download the latest APK from the **[Releases](../../releases)** page.
2. Install the APK on your Android device (**`arm64-v8a`** required).
3. *(Optional)* To open YouTube links directly in this app:
   - Go to **App Info → Open by default** and enable `youtube.com` and `youtu.be`.

---

## 🛠️ Building from Source

### Prerequisites
- Android Studio + Android SDK & **NDK (Side by side)**
- **Rust** (`rustup` & `cargo`) + `cargo-ndk`

### Steps

1. **Install Android target & `cargo-ndk`:**
   ```bash
   rustup target add aarch64-linux-android
   cargo install cargo-ndk
