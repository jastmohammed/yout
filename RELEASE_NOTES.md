## What's New in v0.2.0

### Ad-Blocking & Playback Stability
* **Eliminated Pre-roll Black Screen & Mid-roll Resets:** Added an early JSON ad-pruner (`Response.json` / `JSON.parse` / `ytInitialPlayerResponse`), instant clean JSON responses for `/player/ad_break` requests, and automatic playback-position recovery if an ad attempts to reset the video to `0:00`.
* **Background Playback from Fullscreen:** Leaving the app or turning off the screen while in fullscreen now exits fullscreen cleanly and hands playback off to `BackgroundWebView` without stopping audio.

### Media Controls & Notifications
* **Full MediaSession Notification:** Added a lockscreen and notification media player featuring play/pause, `-10s` / `+10s`, video thumbnail artwork, Bluetooth headset controls, live elapsed time & total duration, and interactive seek bar support.

### UI & Controls
* **Edge-Docked Control Tab:** Replaced the floating button with a slim, draggable edge tab docked flush to the right side of the screen (automatically hidden during fullscreen playback).
* **AMOLED Quick Control Panel:** Redesigned dark control panel with simplified English labels, persistent **Hide Shorts**, **SponsorBlock**, and **Dislike Count** switches, plus **Volume Boost (100%-400%)**.
* **UI Cleanup & Android 15/16 Edge-to-Edge Fix:** Removed "Open App" / install banners and applied proper `WindowInsets` padding to prevent header overlap with the status bar.

### Performance & CI/CD
* **Faster Page & Video Loading:** Added `O(1)` host fast-path filtering to bypass JNI calls for safe media/API traffic, optimized `JSON.parse` pruning, throttled DOM observers, and added notification bitmap recycling.
* **Automated Releases:** Added GitHub Actions workflow to compile `adblock-rust` (`arm64-v8a`) and publish signed Release APKs automatically on version tags.

---
**Requirements:** Android 7.0+ (`arm64-v8a`)