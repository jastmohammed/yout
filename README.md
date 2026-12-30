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
| **Native Rust Ad-Blocker** | Powered by `adblock-rust` over JNI with an `O(1)` fast-path filter, early JSON ad-pruning, and automatic playback-position recovery. |
| **7 Themes & Custom Accent** | Pure **AMOLED**, **Goth Glass** (Liquid Glass), **Frosted Midnight**, **Crimson Velvet**, **Neon Glass**, **Terminal**, and **Catppuccin Mocha**, plus a custom RGB accent color picker. |
| **Background & Nonstop Play** | Keeps playing with the screen off via native `MediaSession` controls (seek, duration, artwork) and bypasses `"Are you still there?"` popups automatically. |
| **Preferred Quality** | Defaults to `1080p` with quick switches (`Auto` to `4K`) while still respecting manual quality changes per video. |
| **Fullscreen Gestures & Awake** | Vertical swipe gestures on left/right edges for brightness and volume, plus automatic screen keep-awake during playback. |
| **Speed, Loop & Sleep Timer** | Instant `1x`–`2x` speed buttons, single-tap video loop, and a live sleep timer (`15m / 30m / 60m / End of video`). |
| **SponsorBlock & Dislikes** | Skips sponsor, self-promo, and interaction segments (with optional intro/outro skipping) and restores the dislike counter. |
| **Focus Mode & Hide Shorts** | One-tap toggles to hide comments/recommendations, Shorts shelves, and GPU-heavy Ambient Mode. |
| **Volume Boost & Pull-to-Refresh** | Real-time Web Audio API amplifier (`100%`–`400%`) with distortion limiter, plus native pull-to-refresh. |
| **In-App Updater & Deep Links** | Checks GitHub Releases automatically for new versions and opens `youtube.com` / `youtu.be` links directly. |

---

## Installation

1. Go to the [**Latest Release**](https://github.com/jastmohammed/yout/releases/latest) page and download the `.apk` file.
2. Install it on any Android 7.0+ (`arm64-v8a`) device.
3. Allow notifications when prompted to enable background playback controls.

> **Upgrading from beta (`0.2.x` / debug builds):** Uninstall the old beta once before installing `v1.0.0`. All future releases are signed with the same permanent release key so updates preserve your login session automatically.

---

<details>
<summary><strong>Project Architecture</strong></summary>

```text
app/
├── src/main/java/com/example/youtube/
│   ├── MainActivity.kt             # WebView host, fast-path filter, themes, JS bridge, controls
│   ├── BackgroundWebView.kt        # Prevents WebView suspension in background
│   ├── PlaybackService.kt          # Foreground MediaSession service (seek, duration, artwork)
│   ├── GestureFullscreenLayout.kt  # Fullscreen swipe gestures for brightness and volume
│   ├── PullRefreshLayout.kt        # Lightweight native pull-to-refresh wrapper
│   └── AdblockEngine.kt            # JNI bridge to adblock-rust
└── src/main/assets/
    └── yt_filters.txt              # Filter rules loaded into Rust engine
adblock_jni/                        # Native Rust crate compiled for aarch64-linux-android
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