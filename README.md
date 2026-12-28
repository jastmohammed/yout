<div align="center">

# YouTube Clean

**A lightweight, pure AMOLED-black YouTube client for Android.**  
Powered by Kotlin WebView and a native Rust ad-blocking engine over JNI.

<p>
  <a href="https://github.com/jastmohammed/yout/releases/latest">
    <img src="https://img.shields.io/github/v/release/jastmohammed/yout?style=for-the-badge&color=ff0033&label=Download" alt="Latest Release" />
  </a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20(arm64)-181818?style=for-the-badge&logo=android&logoColor=3DDC84" alt="Android" />
  <img src="https://img.shields.io/badge/Kotlin%20%2B%20Rust-JNI-181818?style=for-the-badge&logo=rust&logoColor=orange" alt="Kotlin + Rust" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-181818?style=for-the-badge" alt="MIT License" />
  </a>
</p>

<p>
  <a href="https://github.com/jastmohammed/yout/releases/latest"><strong>Download APK</strong></a>
  &nbsp;&middot;&nbsp;
  <a href="#features">Features</a>
  &nbsp;&middot;&nbsp;
  <a href="#installation">Installation</a>
  &nbsp;&middot;&nbsp;
  <a href="#building-from-source">Build from Source</a>
</p>

</div>

---

## Features

| Feature | Description |
| :--- | :--- |
| **Native Rust Ad-Blocker** | Powered by `adblock-rust` over JNI with an `O(1)` fast-path filter, early JSON ad-pruning, and automatic playback-position recovery to prevent black screens and mid-roll resets. |
| **True AMOLED Black UI** | Pure `#000000` interface with rounded thumbnails and automatic removal of "Open App" prompts and promotional banners. |
| **Background Playback** | Keeps playing with the screen off or while switching apps — including seamless exit from fullscreen mode. |
| **Full Media Controls** | Native Android `MediaSession` notification with play/pause, `-10s` / `+10s`, live seek bar, duration, video artwork, and Bluetooth controls. |
| **Edge-Docked Control Panel** | Minimal draggable side tab flush on the right edge (auto-hidden in fullscreen) with instant toggles — no page reload required. |
| **Volume Boost** | Real-time Web Audio API amplifier (`100%` to `400%`) with dynamic compression to prevent distortion. |
| **SponsorBlock & Dislikes** | Automatically skips sponsor, self-promo, and interaction segments, and restores the dislike counter. |
| **Hide Shorts** | One-tap toggle to remove Shorts shelves, feed cards, and the Shorts navigation tab. |
| **Deep Link Support** | Opens `youtube.com`, `m.youtube.com`, and `youtu.be` links directly. |

---

## Installation

1. Go to the [**Latest Release**](https://github.com/jastmohammed/yout/releases/latest) page and download the `.apk` file.
2. Install it on any Android 7.0+ (`arm64-v8a`) device.
3. Allow notifications when prompted to enable background playback controls.

---

<details>
<summary><strong>Project Architecture</strong></summary>

```text
app/
├── src/main/java/com/example/youtube/
│   ├── MainActivity.kt        # WebView host, fast-path filter, JS enhancements, edge control panel
│   ├── BackgroundWebView.kt   # Prevents WebView suspension in background
│   ├── PlaybackService.kt     # Foreground MediaSession service (seek, duration, artwork)
│   └── AdblockEngine.kt       # JNI bridge to adblock-rust
└── src/main/assets/
    └── yt_filters.txt         # Filter rules loaded into Rust engine
adblock_jni/                   # Native Rust crate compiled for aarch64-linux-android
```

</details>

<details>
<summary><strong>Building from Source</strong></summary>

### Prerequisites
- JDK 17
- Android SDK & NDK (`27.2.12479018`)
- Rust toolchain with `aarch64-linux-android` target and `cargo-ndk`

### Build Steps
```bash
# 1. Build the native Rust ad-blocking library (arm64-v8a)
cd adblock_jni
cargo ndk -t arm64-v8a -o ../app/src/main/jniLibs build --release
cd ..

# 2. Build the Release APK
./gradlew :app:assembleRelease
```

The generated APK will be in `app/build/outputs/apk/release/`.

</details>

---

<div align="center">
  <sub>Independent open-source client for personal and educational use. Not affiliated with YouTube or Google LLC.</sub><br/>
  <sub>Released under the <a href="LICENSE">MIT License</a>.</sub>
</div>