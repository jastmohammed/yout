# YouTube Clean

A lightweight, AMOLED-black Android YouTube client (`arm64-v8a`) powered by Kotlin `WebView` and a native **Rust** ad-blocking engine (`adblock-rust` via JNI). Built for speed, minimal RAM/APK footprint, and uninterrupted playback.

[![Build & Release APK](https://github.com/jastmohammed/yout/actions/workflows/build.yml/badge.svg)](https://github.com/jastmohammed/yout/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-red.svg)](LICENSE)

## Features

* **Hybrid Ad Blocking (Rust + JS):** Native `adblock-rust` filtering over JNI paired with an O(1) Kotlin fast-path allow/block list, early JSON ad-pruning (`adPlacements`, `playerAds`, `adSlots`), instant `ad_break` JSON interception, and automatic playback-position recovery to eliminate pre-roll black screens and mid-roll resets.
* **True AMOLED Black UI:** Pure `#000000` theme with rounded thumbnails and automatic removal of "Open App" / install banners and promotional shelves.
* **Edge-Docked Control Panel:** Minimal draggable side tab flush on the right edge (automatically hidden in fullscreen) providing instant toggles without reloading:
  * **Volume Boost (100% - 400%):** Real-time Web Audio API `GainNode` with dynamic range compression to prevent clipping.
  * **Hide Shorts:** Toggle Shorts shelves, feed items, and the Shorts navigation tab on/off.
  * **SponsorBlock:** Automatically skips sponsor, self-promo, and interaction segments.
  * **Return YouTube Dislike:** Displays dislike counts directly on the dislike button.
* **Background Playback & Media Controls:** Continues playing with the screen off or when switching apps - including automatic transition from fullscreen mode - backed by an Android `MediaSession` notification with play/pause, `-10s` / `+10s`, live progress bar, seek support, video thumbnail artwork, and Bluetooth headset controls.
* **Deep Links:** Directly handles `youtube.com`, `m.youtube.com`, and `youtu.be` links.
* **Lightweight Footprint:** Targets `arm64-v8a` with zero heavy media/Python/FFmpeg dependencies (~3-5 MB APK).

## Installation

1. Download the latest `YouTubeClean-v*-arm64-v8a.apk` from the [Releases](https://github.com/jastmohammed/yout/releases) page.
2. Install the APK on any Android 7.0+ (`arm64-v8a`) device.
3. Grant the notification permission when prompted to enable background media controls.

## Architecture

```text
app/
|-- src/main/java/com/example/youtube/
|   |-- MainActivity.kt        # WebView host, O(1) fast-path filter, JS enhancements, AMOLED control panel
|   |-- BackgroundWebView.kt   # Prevents WebView suspension when backgrounded
|   |-- PlaybackService.kt     # Foreground MediaSession service with seek, duration & artwork
|   \-- AdblockEngine.kt       # JNI bridge to native Rust engine
\-- src/main/assets/
    \-- yt_filters.txt         # Filter list loaded into adblock-rust
adblock_jni/                   # Rust crate wrapping adblock-rust for aarch64-linux-android
```

## Building from Source

### Prerequisites
* JDK 17
* Android SDK & NDK (`27.2.12479018`)
* Rust toolchain with `aarch64-linux-android` target and `cargo-ndk`

### Build Steps

```bash
# 1. Compile the Rust JNI ad-blocker for arm64-v8a
cd adblock_jni
cargo ndk -t arm64-v8a -o ../app/src/main/jniLibs build --release
cd ..

# 2. Build the signed Release APK
./gradlew :app:assembleRelease
```

The APK will be generated in `app/build/outputs/apk/release/`.

## Disclaimer

This project is an independent, open-source client wrapper intended for personal and educational use. It is not affiliated with, endorsed by, or associated with YouTube or Google LLC.

## License

Released under the [MIT License](LICENSE).