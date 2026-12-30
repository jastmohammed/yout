package com.example.youtube

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    companion object {
        private const val GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/jastmohammed/yout/releases/latest"

        private val FAST_ALLOW_HOSTS = hashSetOf(
            "i.ytimg.com",
            "i9.ytimg.com",
            "fonts.gstatic.com",
            "fonts.googleapis.com",
            "lh3.googleusercontent.com",
            "accounts.google.com",
            "ssl.gstatic.com",
            "www.gstatic.com"
        )
        private val FAST_BLOCK_HOSTS = hashSetOf(
            "adservice.google.com",
            "googleads.g.doubleclick.net",
            "pagead2.googlesyndication.com",
            "tpc.googlesyndication.com",
            "www.googleadservices.com"
        )
        private val PRESET_ACCENTS = listOf(
            "#FF0033",
            "#FF2E93",
            "#9D4EDD",
            "#00D4FF",
            "#00E676",
            "#FFB300",
            "#FFFFFF"
        )
        private data class ThemeDef(val id: String, val label: String, val defaultAccent: String)
        private val THEMES = listOf(
            ThemeDef("amoled", "AMOLED", "#FF0033"),
            ThemeDef("goth", "Goth Glass", "#FFFFFF"),
            ThemeDef("midnight", "Midnight", "#38BDF8"),
            ThemeDef("crimson", "Crimson", "#FF1744"),
            ThemeDef("neon", "Neon Glass", "#00D4FF"),
            ThemeDef("terminal", "Terminal", "#00FF66"),
            ThemeDef("mocha", "Mocha", "#CBA6F7")
        )
        private val QUALITY_OPTIONS = listOf(
            "auto" to "Auto",
            "large" to "480p",
            "hd720" to "720p",
            "hd1080" to "1080p",
            "hd1440" to "1440p",
            "hd2160" to "4K"
        )
        private val SPEED_OPTIONS = listOf(1.0f, 1.25f, 1.5f, 2.0f)
        private val SLEEP_OPTIONS = listOf(
            0 to "Off",
            15 to "15m",
            30 to "30m",
            60 to "60m",
            -1 to "End"
        )
        private val EMPTY_BYTES = ByteArray(0)
        private val EMPTY_AD_BREAK_BYTES = """{"adPlacements":[],"playerAds":[],"adSlots":[]}""".toByteArray(Charsets.UTF_8)
        private val CORS_HEADERS = mapOf("Access-Control-Allow-Origin" to "*")
        private val JSON_HEADERS = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Content-Type" to "application/json; charset=utf-8"
        )
    }

    private lateinit var rootContainer: FrameLayout
    private lateinit var pullRefreshLayout: PullRefreshLayout
    private lateinit var refreshIndicator: TextView
    private lateinit var webView: BackgroundWebView
    private lateinit var progressBar: ProgressBar
    private lateinit var fullscreenContainer: GestureFullscreenLayout
    private lateinit var gestureHud: TextView
    private lateinit var controlBackdrop: View
    private lateinit var controlPanel: LinearLayout
    private lateinit var controlToggleBtn: ImageView
    private lateinit var btnClosePanel: ImageView
    private lateinit var volumeLabel: TextView
    private lateinit var volumeSeekBar: SeekBar
    private lateinit var volumeReset: TextView
    private lateinit var qualityRow: LinearLayout
    private lateinit var speedRow: LinearLayout
    private lateinit var sleepLabel: TextView
    private lateinit var sleepRow: LinearLayout
    private lateinit var switchNonstop: SwitchCompat
    private lateinit var switchGestures: SwitchCompat
    private lateinit var switchDisableAmbient: SwitchCompat
    private lateinit var switchFocusMode: SwitchCompat
    private lateinit var switchHideShorts: SwitchCompat
    private lateinit var switchSponsorBlock: SwitchCompat
    private lateinit var switchSkipIntroOutro: SwitchCompat
    private lateinit var switchDislikes: SwitchCompat
    private lateinit var themeRow: LinearLayout
    private lateinit var accentRow: LinearLayout
    private lateinit var btnCheckUpdates: TextView

    private val prefs by lazy { getSharedPreferences("yt_clean_prefs", Context.MODE_PRIVATE) }
    private val adblockReady = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var currentVolumePercent = 100
    private var selectedSpeed = 1.0f
    private var loopEnabled = false

    // Sleep timer state (default OFF)
    private var sleepMode = 0
    private var sleepEndElapsedMs = 0L

    // Persistent settings
    private var preferredQuality = "hd1080" // Default 1080p
    private var nonstopEnabled = true
    private var fullscreenGesturesEnabled = true
    private var disableAmbientEnabled = true
    private var focusModeEnabled = false
    private var hideShorts = false
    private var sponsorBlockEnabled = true
    private var skipIntroOutroEnabled = false
    private var dislikesEnabled = true
    private var themeMode = "amoled"
    private var accentColorHex = "#FF0033"

    @Volatile private var isVideoPlaying = false
    @Volatile private var hasActiveVideo = false
    @Volatile private var currentVideoId: String? = null
    @Volatile private var currentVideoTitle = "YouTube"
    @Volatile private var currentVideoChannel = "Background playback"
    @Volatile private var currentPositionMs = 0L
    @Volatile private var currentDurationMs = 0L
    @Volatile private var currentPlaybackSpeed = 1.0f

    private val hudHideRunnable = Runnable {
        gestureHud.animate().alpha(0f).setDuration(180).withEndAction {
            gestureHud.visibility = View.GONE
        }.start()
    }

    private val refreshTimeoutRunnable = Runnable {
        pullRefreshLayout.finishRefreshing()
    }

    private val sleepTickRunnable = object : Runnable {
        override fun run() {
            if (sleepMode <= 0) return
            val remainingMs = sleepEndElapsedMs - SystemClock.elapsedRealtime()
            if (remainingMs <= 0L) {
                triggerSleepPause()
            } else {
                val totalSec = (remainingMs / 1000L).toInt()
                val min = totalSec / 60
                val sec = totalSec % 60
                sleepLabel.text = String.format("Sleep Timer (%02d:%02d)", min, sec)
                mainHandler.postDelayed(this, 1000L)
            }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun getAppVersionName(): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            info.versionName ?: "0.3.0"
        } catch (_: Throwable) {
            "0.3.0"
        }
    }

    private fun isRemoteVersionNewer(remoteRaw: String, localRaw: String): Boolean {
        val remoteParts = remoteRaw.trim().removePrefix("v").removePrefix("V")
            .substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val localParts = localRaw.trim().removePrefix("v").removePrefix("V")
            .substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }

    private fun checkForUpdates(manual: Boolean) {
        if (manual) {
            Toast.makeText(this, "Checking GitHub for updates...", Toast.LENGTH_SHORT).show()
        }
        thread {
            try {
                val conn = (URL(GITHUB_LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "YouTubeClean-Android")
                }
                if (conn.responseCode !in 200..299) {
                    if (manual) {
                        runOnUiThread {
                            Toast.makeText(this, "Couldn't reach GitHub right now", Toast.LENGTH_SHORT).show()
                        }
                    }
                    return@thread
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "").trim()
                val title = json.optString("name", tag).ifBlank { tag }
                val notes = json.optString("body", "").trim()
                val pageUrl = json.optString("html_url", "https://github.com/jastmohammed/yout/releases/latest")

                var apkUrl: String? = null
                val assetsArr = json.optJSONArray("assets")
                if (assetsArr != null) {
                    for (i in 0 until assetsArr.length()) {
                        val a = assetsArr.optJSONObject(i) ?: continue
                        val name = a.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                            break
                        }
                    }
                }

                val currentVer = getAppVersionName()
                val hasUpdate = tag.isNotBlank() && isRemoteVersionNewer(tag, currentVer)

                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (hasUpdate) {
                        val summary = if (notes.length > 420) notes.take(420) + "..." else notes
                        val msg = buildString {
                            append("Current: v").append(currentVer).append("\n")
                            append("Latest: ").append(tag).append("\n")
                            if (summary.isNotBlank()) {
                                append("\n").append(summary)
                            }
                        }
                        val targetUrl = apkUrl ?: pageUrl
                        AlertDialog.Builder(this)
                            .setTitle("Update Available: $title")
                            .setMessage(msg)
                            .setPositiveButton("Download APK") { _, _ ->
                                try {
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                } catch (_: Throwable) {}
                            }
                            .setNeutralButton("Release Page") { _, _ ->
                                try {
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(pageUrl)))
                                } catch (_: Throwable) {}
                            }
                            .setNegativeButton("Later", null)
                            .show()
                    } else if (manual) {
                        Toast.makeText(this, "You're up to date (v$currentVer)", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Throwable) {
                if (manual) {
                    runOnUiThread {
                        Toast.makeText(this, "Update check failed (offline?)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun newEmptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", 200, "OK", CORS_HEADERS, ByteArrayInputStream(EMPTY_BYTES))

    private fun emptyAdBreakJsonResponse(): WebResourceResponse =
        WebResourceResponse("application/json", "utf-8", 200, "OK", JSON_HEADERS, ByteArrayInputStream(EMPTY_AD_BREAK_BYTES))

    private fun updateKeepScreenOn(keepOn: Boolean) {
        runOnUiThread {
            if (keepOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                webView.keepScreenOn = true
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                webView.keepScreenOn = false
            }
        }
    }

    private fun setSleepTimerMode(mode: Int) {
        mainHandler.removeCallbacks(sleepTickRunnable)
        sleepMode = mode
        when {
            mode == 0 -> {
                sleepEndElapsedMs = 0L
                sleepLabel.text = "Sleep Timer (Off)"
            }
            mode == -1 -> {
                sleepEndElapsedMs = 0L
                sleepLabel.text = "Sleep Timer (End of video)"
            }
            else -> {
                sleepEndElapsedMs = SystemClock.elapsedRealtime() + mode * 60_000L
                sleepLabel.text = String.format("Sleep Timer (%02d:00)", mode)
                mainHandler.postDelayed(sleepTickRunnable, 1000L)
            }
        }
        rebuildSleepRow()
        webView.evaluateJavascript("window.__setSleepEndMode && window.__setSleepEndMode(${mode == -1});", null)
    }

    private fun triggerSleepPause() {
        mainHandler.removeCallbacks(sleepTickRunnable)
        sleepMode = 0
        sleepEndElapsedMs = 0L
        sleepLabel.text = "Sleep Timer (Off)"
        rebuildSleepRow()
        webView.evaluateJavascript(
            "(() => { window.__sleepEndMode = false; window.__userWantedPause = true; const v = document.querySelector('video'); if (v) v.pause(); if (window.__showYtToast) window.__showYtToast('Sleep timer: playback paused'); })()",
            null
        )
        updateKeepScreenOn(false)
    }

    inner class AndroidBridge {
        @JavascriptInterface
        fun fetchJson(urlStr: String, callbackId: String) {
            thread {
                val responseText = try {
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 4000
                        readTimeout = 4000
                        setRequestProperty("User-Agent", "Mozilla/5.0")
                    }
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.bufferedReader().use { it.readText() }
                    } else ""
                } catch (_: Throwable) {
                    ""
                }
                val b64 = Base64.encodeToString(responseText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                webView.post {
                    webView.evaluateJavascript("window.__ytBridgeResolve && window.__ytBridgeResolve('$callbackId', '$b64');", null)
                }
            }
        }

        @JavascriptInterface
        fun onSleepEndTriggered() {
            runOnUiThread {
                mainHandler.removeCallbacks(sleepTickRunnable)
                sleepMode = 0
                sleepEndElapsedMs = 0L
                sleepLabel.text = "Sleep Timer (Off)"
                rebuildSleepRow()
                updateKeepScreenOn(false)
            }
        }

        @JavascriptInterface
        fun updateMediaState(
            videoId: String?,
            title: String?,
            channel: String?,
            playing: Boolean,
            active: Boolean,
            positionMs: Long,
            durationMs: Long,
            speed: Float
        ) {
            currentVideoId = videoId?.takeIf { it.isNotBlank() }
            if (!title.isNullOrBlank()) currentVideoTitle = title
            if (!channel.isNullOrBlank()) currentVideoChannel = channel
            isVideoPlaying = playing
            hasActiveVideo = active
            if (positionMs >= 0L) currentPositionMs = positionMs
            if (durationMs >= 0L) currentDurationMs = durationMs
            if (speed > 0f) currentPlaybackSpeed = speed

            val isForeground = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
            if (isForeground) {
                updateKeepScreenOn(playing || customView != null)
            } else if (hasActiveVideo) {
                startOrUpdatePlaybackService()
            }
        }

        @JavascriptInterface
        fun updatePosition(positionMs: Long, durationMs: Long) {
            if (positionMs >= 0L) currentPositionMs = positionMs
            if (durationMs > 0L) currentDurationMs = durationMs
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        setContentView(R.layout.activity_main)

        bindViews()
        setupSystemBarInsets()
        loadSavedSettings()

        thread(priority = Thread.MAX_PRIORITY) {
            try {
                val rules = assets.open("yt_filters.txt").bufferedReader().use { it.readText() }
                AdblockEngine.initEngine(rules)
                adblockReady.set(true)
            } catch (_: Throwable) {}
        }

        requestNotificationPermissionIfNeeded()
        setupPullToRefresh()
        setupFullscreenGestures()
        setupControlPanelUi()
        applyNativeThemeUi()
        setupPlaybackBus()
        setupWebView()
        setupBackNavigation()

        val initialUrl = extractYouTubeUrl(intent) ?: "https://m.youtube.com"
        webView.loadUrl(initialUrl)

        mainHandler.postDelayed({ checkForUpdates(manual = false) }, 3500L)
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        pullRefreshLayout = findViewById(R.id.pullRefreshLayout)
        refreshIndicator = findViewById(R.id.refreshIndicator)
        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        gestureHud = findViewById(R.id.gestureHud)
        controlBackdrop = findViewById(R.id.controlBackdrop)
        controlPanel = findViewById(R.id.controlPanel)
        controlToggleBtn = findViewById(R.id.controlToggleBtn)
        btnClosePanel = findViewById(R.id.btnClosePanel)
        volumeLabel = findViewById(R.id.volumeLabel)
        volumeSeekBar = findViewById(R.id.volumeSeekBar)
        volumeReset = findViewById(R.id.volumeReset)
        qualityRow = findViewById(R.id.qualityRow)
        speedRow = findViewById(R.id.speedRow)
        sleepLabel = findViewById(R.id.sleepLabel)
        sleepRow = findViewById(R.id.sleepRow)
        switchNonstop = findViewById(R.id.switchNonstop)
        switchGestures = findViewById(R.id.switchGestures)
        switchDisableAmbient = findViewById(R.id.switchDisableAmbient)
        switchFocusMode = findViewById(R.id.switchFocusMode)
        switchHideShorts = findViewById(R.id.switchHideShorts)
        switchSponsorBlock = findViewById(R.id.switchSponsorBlock)
        switchSkipIntroOutro = findViewById(R.id.switchSkipIntroOutro)
        switchDislikes = findViewById(R.id.switchDislikes)
        themeRow = findViewById(R.id.themeRow)
        accentRow = findViewById(R.id.accentRow)
        btnCheckUpdates = findViewById(R.id.btnCheckUpdates)
    }

    private fun setupPullToRefresh() {
        pullRefreshLayout.targetWebView = webView
        pullRefreshLayout.indicatorView = refreshIndicator
        pullRefreshLayout.canTrigger = {
            customView == null && controlPanel.visibility != View.VISIBLE
        }
        pullRefreshLayout.onRefreshTriggered = {
            webView.reload()
            mainHandler.removeCallbacks(refreshTimeoutRunnable)
            mainHandler.postDelayed(refreshTimeoutRunnable, 2800L)
        }
    }

    private fun setupSystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { v, insets ->
            if (customView != null) {
                v.setPadding(0, 0, 0, 0)
            } else {
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            }
            insets
        }
    }

    private fun loadSavedSettings() {
        preferredQuality = prefs.getString("preferred_quality", "hd1080") ?: "hd1080"
        nonstopEnabled = prefs.getBoolean("nonstop_enabled", true)
        fullscreenGesturesEnabled = prefs.getBoolean("fullscreen_gestures", true)
        disableAmbientEnabled = prefs.getBoolean("disable_ambient", true)
        focusModeEnabled = prefs.getBoolean("focus_mode", false)
        hideShorts = prefs.getBoolean("hide_shorts", false)
        sponsorBlockEnabled = prefs.getBoolean("sponsorblock", true)
        skipIntroOutroEnabled = prefs.getBoolean("skip_intro_outro", false)
        dislikesEnabled = prefs.getBoolean("dislikes", true)
        themeMode = prefs.getString("theme_mode", "amoled") ?: "amoled"
        accentColorHex = prefs.getString("accent_color", "#FF0033") ?: "#FF0033"

        switchNonstop.isChecked = nonstopEnabled
        switchGestures.isChecked = fullscreenGesturesEnabled
        switchDisableAmbient.isChecked = disableAmbientEnabled
        switchFocusMode.isChecked = focusModeEnabled
        switchHideShorts.isChecked = hideShorts
        switchSponsorBlock.isChecked = sponsorBlockEnabled
        switchSkipIntroOutro.isChecked = skipIntroOutroEnabled
        switchDislikes.isChecked = dislikesEnabled

        btnCheckUpdates.text = "v${getAppVersionName()}  •  Check for Updates"
    }

    private fun setupFullscreenGestures() {
        fullscreenContainer.hostWindow = window
        fullscreenContainer.gesturesEnabled = fullscreenGesturesEnabled
        fullscreenContainer.onHudUpdate = { text ->
            mainHandler.removeCallbacks(hudHideRunnable)
            gestureHud.animate().cancel()
            gestureHud.text = text
            gestureHud.alpha = 1f
            gestureHud.visibility = View.VISIBLE
        }
        fullscreenContainer.onHudHide = {
            mainHandler.removeCallbacks(hudHideRunnable)
            mainHandler.postDelayed(hudHideRunnable, 650L)
        }
    }

    private fun safeParseColor(hex: String): Int =
        try { Color.parseColor(hex) } catch (_: Throwable) { Color.parseColor("#FF0033") }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun tintSwitch(sw: SwitchCompat, accentColor: Int) {
        val thumbColors = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(accentColor, Color.parseColor("#B0B0B0"))
        )
        val trackColors = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(withAlpha(accentColor, 115), Color.parseColor("#333333"))
        )
        sw.thumbTintList = thumbColors
        sw.trackTintList = trackColors
    }

    private fun makeChipDrawable(active: Boolean, accentInt: Int): GradientDrawable {
        val corner = if (themeMode == "terminal") dp(3).toFloat() else dp(9).toFloat()
        return GradientDrawable().apply {
            cornerRadius = corner
            if (active) {
                setColor(withAlpha(accentInt, 56))
                setStroke(dp(1), accentInt)
            } else {
                setColor(Color.parseColor("#14FFFFFF"))
                setStroke(dp(1), Color.parseColor("#2AFFFFFF"))
            }
        }
    }

    private fun applyNativeThemeUi() {
        val accentInt = safeParseColor(accentColorHex)

        val (sysBarColor, panelBg, panelStroke, panelRadiusDp) = when (themeMode) {
            "goth" -> arrayOf(Color.BLACK, Color.parseColor("#CC141418"), Color.parseColor("#66FFFFFF"), 18)
            "midnight" -> arrayOf(Color.parseColor("#040812"), Color.parseColor("#D40B162C"), Color.parseColor("#5538BDF8"), 18)
            "crimson" -> arrayOf(Color.parseColor("#120206"), Color.parseColor("#D41D060C"), Color.parseColor("#66FF4D6D"), 18)
            "neon" -> arrayOf(Color.BLACK, Color.parseColor("#CC0A0A10"), withAlpha(accentInt, 175), 18)
            "terminal" -> arrayOf(Color.BLACK, Color.parseColor("#F0040604"), withAlpha(accentInt, 190), 4)
            "mocha" -> arrayOf(Color.parseColor("#181825"), Color.parseColor("#EE1E1E2E"), Color.parseColor("#55CBA6F7"), 16)
            else -> arrayOf(Color.BLACK, Color.parseColor("#EE0E0E0E"), Color.parseColor("#2EFFFFFF"), 16)
        }

        val barInt = sysBarColor as Int
        val bgInt = panelBg as Int
        val strokeInt = panelStroke as Int
        val radPx = dp(panelRadiusDp as Int).toFloat()

        @Suppress("DEPRECATION")
        window.statusBarColor = barInt
        @Suppress("DEPRECATION")
        window.navigationBarColor = barInt
        rootContainer.setBackgroundColor(barInt)
        webView.setBackgroundColor(barInt)

        controlPanel.background = GradientDrawable().apply {
            cornerRadius = radPx
            setColor(bgInt)
            setStroke(dp(1), strokeInt)
        }

        val tabRad = if (themeMode == "terminal") dp(4).toFloat() else dp(14).toFloat()
        val tabShape = GradientDrawable().apply {
            cornerRadii = floatArrayOf(tabRad, tabRad, 0f, 0f, 0f, 0f, tabRad, tabRad)
            setColor(bgInt)
            setStroke(dp(1), strokeInt)
        }
        val tabLayer = LayerDrawable(arrayOf(tabShape))
        tabLayer.setLayerInset(0, 0, 0, -dp(2), 0)
        controlToggleBtn.background = tabLayer

        val hudBg = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#D80F0F14"))
            setStroke(dp(1), withAlpha(accentInt, 170))
        }
        gestureHud.background = hudBg
        refreshIndicator.background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#E0101014"))
            setStroke(dp(1), withAlpha(accentInt, 175))
        }
        btnCheckUpdates.background = makeChipDrawable(false, accentInt)

        progressBar.progressTintList = ColorStateList.valueOf(accentInt)
        volumeSeekBar.progressTintList = ColorStateList.valueOf(accentInt)
        volumeSeekBar.thumbTintList = ColorStateList.valueOf(accentInt)
        volumeReset.setTextColor(accentInt)

        tintSwitch(switchNonstop, accentInt)
        tintSwitch(switchGestures, accentInt)
        tintSwitch(switchDisableAmbient, accentInt)
        tintSwitch(switchFocusMode, accentInt)
        tintSwitch(switchHideShorts, accentInt)
        tintSwitch(switchSponsorBlock, accentInt)
        tintSwitch(switchSkipIntroOutro, accentInt)
        tintSwitch(switchDislikes, accentInt)

        rebuildQualityRow()
        rebuildSpeedRow()
        rebuildSleepRow()
        rebuildThemeRow()
        rebuildAccentSwatches()
    }

    private fun rebuildQualityRow() {
        qualityRow.removeAllViews()
        val accentInt = safeParseColor(accentColorHex)

        QUALITY_OPTIONS.forEachIndexed { idx, (key, label) ->
            val active = (preferredQuality == key)
            val tv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(28), 1f).apply {
                    if (idx < QUALITY_OPTIONS.lastIndex) marginEnd = dp(4)
                }
                text = label
                gravity = Gravity.CENTER
                textSize = 10.5f
                setTextColor(if (active) Color.WHITE else Color.parseColor("#CCCCCC"))
                background = makeChipDrawable(active, accentInt)
                setOnClickListener {
                    preferredQuality = key
                    prefs.edit().putString("preferred_quality", key).apply()
                    rebuildQualityRow()
                    webView.evaluateJavascript("window.__setPreferredQuality && window.__setPreferredQuality('$key', true);", null)
                }
            }
            qualityRow.addView(tv)
        }
    }

    private fun rebuildSpeedRow() {
        speedRow.removeAllViews()
        val accentInt = safeParseColor(accentColorHex)

        for (spd in SPEED_OPTIONS) {
            val active = abs(selectedSpeed - spd) < 0.01f
            val label = if (spd == 1.0f) "1x" else if (spd == 2.0f) "2x" else "${spd}x"
            val tv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(29), 1f).apply { marginEnd = dp(5) }
                text = label
                gravity = Gravity.CENTER
                textSize = 11.5f
                setTextColor(if (active) Color.WHITE else Color.parseColor("#CCCCCC"))
                background = makeChipDrawable(active, accentInt)
                setOnClickListener {
                    selectedSpeed = spd
                    rebuildSpeedRow()
                    webView.evaluateJavascript("window.__setPlaybackSpeed && window.__setPlaybackSpeed($spd);", null)
                }
            }
            speedRow.addView(tv)
        }

        val loopBtn = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(29), 1.15f)
            text = "Loop"
            gravity = Gravity.CENTER
            textSize = 11.5f
            setTextColor(if (loopEnabled) Color.WHITE else Color.parseColor("#CCCCCC"))
            background = makeChipDrawable(loopEnabled, accentInt)
            setOnClickListener {
                loopEnabled = !loopEnabled
                rebuildSpeedRow()
                webView.evaluateJavascript("window.__setLoopVideo && window.__setLoopVideo($loopEnabled);", null)
            }
        }
        speedRow.addView(loopBtn)
    }

    private fun rebuildSleepRow() {
        sleepRow.removeAllViews()
        val accentInt = safeParseColor(accentColorHex)

        SLEEP_OPTIONS.forEachIndexed { idx, (modeVal, label) ->
            val active = (sleepMode == modeVal)
            val tv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(29), 1f).apply {
                    if (idx < SLEEP_OPTIONS.lastIndex) marginEnd = dp(5)
                }
                text = label
                gravity = Gravity.CENTER
                textSize = 11.5f
                setTextColor(if (active) Color.WHITE else Color.parseColor("#CCCCCC"))
                background = makeChipDrawable(active, accentInt)
                setOnClickListener { setSleepTimerMode(modeVal) }
            }
            sleepRow.addView(tv)
        }
    }

    private fun rebuildThemeRow() {
        themeRow.removeAllViews()
        val accentInt = safeParseColor(accentColorHex)

        THEMES.forEachIndexed { idx, def ->
            val active = (themeMode == def.id)
            val tv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(30)
                ).apply {
                    if (idx < THEMES.lastIndex) marginEnd = dp(6)
                }
                setPadding(dp(11), 0, dp(11), 0)
                text = def.label
                gravity = Gravity.CENTER
                textSize = 11.5f
                setTextColor(if (active) Color.WHITE else Color.parseColor("#C8C8C8"))
                background = makeChipDrawable(active, accentInt)
                setOnClickListener {
                    if (themeMode != def.id) {
                        themeMode = def.id
                        accentColorHex = def.defaultAccent
                        prefs.edit()
                            .putString("theme_mode", themeMode)
                            .putString("accent_color", accentColorHex)
                            .apply()
                        applyNativeThemeUi()
                        pushSettingsToWebView()
                    }
                }
            }
            themeRow.addView(tv)
        }
    }

    private fun rebuildAccentSwatches() {
        accentRow.removeAllViews()
        val size = dp(24)
        val marginEnd = dp(8)

        for (hex in PRESET_ACCENTS) {
            val isSelected = accentColorHex.equals(hex, ignoreCase = true)
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    this.marginEnd = marginEnd
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(safeParseColor(hex))
                    setStroke(
                        if (isSelected) dp(2) else dp(1),
                        if (isSelected) Color.WHITE else Color.parseColor("#44FFFFFF")
                    )
                }
                setOnClickListener { selectAccentColor(hex) }
            }
            accentRow.addView(dot)
        }

        val isCustom = PRESET_ACCENTS.none { it.equals(accentColorHex, ignoreCase = true) }
        val customBtn = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
            text = "+"
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (isCustom) safeParseColor(accentColorHex) else Color.parseColor("#2A2A2A"))
                setStroke(
                    if (isCustom) dp(2) else dp(1),
                    if (isCustom) Color.WHITE else Color.parseColor("#66FFFFFF")
                )
            }
            setOnClickListener { showCustomColorDialog() }
        }
        accentRow.addView(customBtn)
    }

    private fun selectAccentColor(hex: String) {
        accentColorHex = hex.uppercase()
        prefs.edit().putString("accent_color", accentColorHex).apply()
        applyNativeThemeUi()
        pushSettingsToWebView()
    }

    private fun showCustomColorDialog() {
        val initial = safeParseColor(accentColorHex)
        var r = Color.red(initial)
        var g = Color.green(initial)
        var b = Color.blue(initial)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
            setBackgroundColor(Color.parseColor("#141414"))
        }

        val preview = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42)
            ).apply { bottomMargin = dp(12) }
            gravity = Gravity.CENTER
            textSize = 13f
        }

        fun refreshPreview() {
            val c = Color.rgb(r, g, b)
            val hex = String.format("#%02X%02X%02X", r, g, b)
            val luma = (0.299 * r + 0.587 * g + 0.114 * b)
            preview.text = hex
            preview.setTextColor(if (luma > 150) Color.BLACK else Color.WHITE)
            preview.background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(c)
                setStroke(dp(1), Color.parseColor("#44FFFFFF"))
            }
        }

        fun addSlider(label: String, initVal: Int, tint: Int, onChange: (Int) -> Unit) {
            val tv = TextView(this).apply {
                text = "$label: $initVal"
                setTextColor(Color.parseColor("#DCDCDC"))
                textSize = 12f
            }
            val sb = SeekBar(this).apply {
                max = 255
                progress = initVal
                progressTintList = ColorStateList.valueOf(tint)
                thumbTintList = ColorStateList.valueOf(tint)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        tv.text = "$label: $progress"
                        onChange(progress)
                        refreshPreview()
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
            }
            container.addView(tv)
            container.addView(sb)
        }

        container.addView(preview)
        addSlider("Red", r, Color.parseColor("#FF4455")) { r = it }
        addSlider("Green", g, Color.parseColor("#00E676")) { g = it }
        addSlider("Blue", b, Color.parseColor("#00B0FF")) { b = it }
        refreshPreview()

        AlertDialog.Builder(this)
            .setTitle("Custom Accent Color")
            .setView(container)
            .setPositiveButton("Apply") { _, _ ->
                selectAccentColor(String.format("#%02X%02X%02X", r, g, b))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
    }

    private fun flushCookiesAsync() {
        thread {
            try { CookieManager.getInstance().flush() } catch (_: Throwable) {}
        }
    }

    private fun dispatchPlaybackCommand(cmd: String) {
        runOnUiThread {
            val js = when {
                cmd == "play" -> "(() => { window.__userWantedPause = false; const v = document.querySelector('video'); if (v) v.play().catch(()=>{}); })()"
                cmd == "pause" -> "(() => { window.__userWantedPause = true; const v = document.querySelector('video'); if (v) v.pause(); })()"
                cmd == "rew" -> "(() => { const v = document.querySelector('video'); if (v) v.currentTime = Math.max(0, v.currentTime - 10); })()"
                cmd == "ff" -> "(() => { const v = document.querySelector('video'); if (v && isFinite(v.duration)) v.currentTime = Math.min(v.duration, v.currentTime + 10); })()"
                cmd.startsWith("seek:") -> {
                    val ms = cmd.removePrefix("seek:").toLongOrNull() ?: 0L
                    val sec = ms / 1000.0
                    "(() => { const v = document.querySelector('video'); if (v && isFinite(v.duration)) v.currentTime = Math.min(v.duration, Math.max(0, $sec)); })()"
                }
                else -> null
            }
            if (js != null) webView.evaluateJavascript(js, null)
        }
    }

    private fun setupPlaybackBus() {
        PlaybackBus.onCommand = { cmd -> dispatchPlaybackCommand(cmd) }
    }

    private fun startOrUpdatePlaybackService() {
        try {
            val svc = Intent(this, PlaybackService::class.java).apply {
                action = PlaybackService.ACTION_UPDATE
                putExtra(PlaybackService.EXTRA_VIDEO_ID, currentVideoId.orEmpty())
                putExtra(PlaybackService.EXTRA_TITLE, currentVideoTitle)
                putExtra(PlaybackService.EXTRA_ARTIST, currentVideoChannel)
                putExtra(PlaybackService.EXTRA_PLAYING, isVideoPlaying)
                putExtra(PlaybackService.EXTRA_POSITION_MS, currentPositionMs)
                putExtra(PlaybackService.EXTRA_DURATION_MS, currentDurationMs)
                putExtra(PlaybackService.EXTRA_SPEED, currentPlaybackSpeed)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc)
            } else {
                startService(svc)
            }
        } catch (_: Throwable) {}
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractYouTubeUrl(intent)?.let { webView.loadUrl(it) }
    }

    override fun onResume() {
        super.onResume()
        stopService(Intent(this, PlaybackService::class.java))
        webView.resumeTimers()
        updateKeepScreenOn(isVideoPlaying || customView != null)
        ViewCompat.requestApplyInsets(rootContainer)
    }

    override fun onPause() {
        super.onPause()
        updateKeepScreenOn(false)
        flushCookiesAsync()

        if (customView != null && (hasActiveVideo || isVideoPlaying)) {
            val shouldKeepPlaying = isVideoPlaying
            exitFullscreen(keepPlaying = shouldKeepPlaying)
            if (shouldKeepPlaying) {
                webView.postDelayed({
                    webView.evaluateJavascript(
                        "(() => { window.__userWantedPause = false; const v = document.querySelector('video'); if (v && v.paused) v.play().catch(()=>{}); })()",
                        null
                    )
                }, 220)
                webView.postDelayed({
                    webView.evaluateJavascript(
                        "(() => { if (!window.__userWantedPause) { const v = document.querySelector('video'); if (v && v.paused) v.play().catch(()=>{}); } })()",
                        null
                    )
                }, 650)
            }
        }

        if (hasActiveVideo || isVideoPlaying) {
            startOrUpdatePlaybackService()
            webView.evaluateJavascript("window.__syncMediaNow && window.__syncMediaNow();", null)
        }
    }

    override fun onStop() {
        super.onStop()
        flushCookiesAsync()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        flushCookiesAsync()
        PlaybackBus.onCommand = null
        stopService(Intent(this, PlaybackService::class.java))
        super.onDestroy()
    }

    private fun extractYouTubeUrl(intent: Intent?): String? {
        val raw = intent?.dataString ?: return null
        return when {
            raw.contains("youtu.be/") -> {
                val id = raw.substringAfter("youtu.be/").substringBefore("?").substringBefore("&")
                "https://m.youtube.com/watch?v=$id"
            }
            raw.contains("youtube.com") -> {
                raw.replace("www.youtube.com", "m.youtube.com")
                    .replace("http://", "https://")
            }
            else -> null
        }
    }

    private fun setPanelVisible(visible: Boolean) {
        controlToggleBtn.animate().cancel()
        if (visible) {
            controlBackdrop.visibility = View.VISIBLE
            controlPanel.visibility = View.VISIBLE
            controlPanel.alpha = 0f
            controlPanel.scaleX = 0.94f
            controlPanel.scaleY = 0.94f
            controlPanel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140).start()

            val slideOut = if (controlToggleBtn.width > 0) controlToggleBtn.width.toFloat() else 80f
            controlToggleBtn.animate()
                .translationX(slideOut)
                .alpha(0f)
                .setDuration(110)
                .withEndAction { controlToggleBtn.visibility = View.GONE }
                .start()
        } else {
            controlBackdrop.visibility = View.GONE
            controlPanel.visibility = View.GONE
            if (customView == null) {
                controlToggleBtn.visibility = View.VISIBLE
                controlToggleBtn.animate()
                    .translationX(0f)
                    .alpha(0.85f)
                    .setDuration(140)
                    .start()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupControlPanelUi() {
        var downRawY = 0f
        var startTransY = 0f
        var isDragging = false

        controlToggleBtn.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawY = event.rawY
                    startTransY = v.translationY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - downRawY
                    if (abs(dy) > 14f) isDragging = true
                    if (isDragging) {
                        val maxUp = -(rootContainer.height * 0.60f)
                        val maxDown = 60f
                        v.translationY = (startTransY + dy).coerceIn(maxUp, maxDown)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        setPanelVisible(controlPanel.visibility != View.VISIBLE)
                    }
                    true
                }
                else -> false
            }
        }

        controlBackdrop.setOnClickListener { setPanelVisible(false) }
        btnClosePanel.setOnClickListener { setPanelVisible(false) }

        volumeReset.setOnClickListener {
            volumeSeekBar.progress = 0
            applyVolumeBoost(100)
        }

        volumeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                applyVolumeBoost(100 + progress)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        switchNonstop.setOnCheckedChangeListener { _, isChecked ->
            nonstopEnabled = isChecked
            prefs.edit().putBoolean("nonstop_enabled", isChecked).apply()
            pushSettingsToWebView()
        }

        switchGestures.setOnCheckedChangeListener { _, isChecked ->
            fullscreenGesturesEnabled = isChecked
            fullscreenContainer.gesturesEnabled = isChecked
            prefs.edit().putBoolean("fullscreen_gestures", isChecked).apply()
        }

        switchDisableAmbient.setOnCheckedChangeListener { _, isChecked ->
            disableAmbientEnabled = isChecked
            prefs.edit().putBoolean("disable_ambient", isChecked).apply()
            pushSettingsToWebView()
        }

        switchFocusMode.setOnCheckedChangeListener { _, isChecked ->
            focusModeEnabled = isChecked
            prefs.edit().putBoolean("focus_mode", isChecked).apply()
            pushSettingsToWebView()
        }

        switchHideShorts.setOnCheckedChangeListener { _, isChecked ->
            hideShorts = isChecked
            prefs.edit().putBoolean("hide_shorts", isChecked).apply()
            pushSettingsToWebView()
        }

        switchSponsorBlock.setOnCheckedChangeListener { _, isChecked ->
            sponsorBlockEnabled = isChecked
            prefs.edit().putBoolean("sponsorblock", isChecked).apply()
            pushSettingsToWebView()
        }

        switchSkipIntroOutro.setOnCheckedChangeListener { _, isChecked ->
            skipIntroOutroEnabled = isChecked
            prefs.edit().putBoolean("skip_intro_outro", isChecked).apply()
            pushSettingsToWebView()
        }

        switchDislikes.setOnCheckedChangeListener { _, isChecked ->
            dislikesEnabled = isChecked
            prefs.edit().putBoolean("dislikes", isChecked).apply()
            pushSettingsToWebView()
        }

        btnCheckUpdates.setOnClickListener {
            setPanelVisible(false)
            checkForUpdates(manual = true)
        }
    }

    private fun extractVideoIdFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return when {
            url.contains("v=") -> url.substringAfter("v=").substringBefore("&").substringBefore("#")
            url.contains("/shorts/") -> url.substringAfter("/shorts/").substringBefore("?").substringBefore("/")
            else -> null
        }?.takeIf { it.length >= 6 }
    }

    private fun pushSettingsToWebView() {
        val safeTheme = themeMode.replace("'", "")
        val safeAccent = accentColorHex.replace("'", "")
        val safeQuality = preferredQuality.replace("'", "")
        val js = "window.__applyYtSettings && window.__applyYtSettings(" +
            "$hideShorts, $sponsorBlockEnabled, $skipIntroOutroEnabled, $dislikesEnabled, " +
            "$nonstopEnabled, $focusModeEnabled, $disableAmbientEnabled, '$safeTheme', '$safeAccent', '$safeQuality');"
        webView.evaluateJavascript(js, null)
    }

    private fun applyVolumeBoost(percent: Int) {
        currentVolumePercent = percent
        volumeLabel.text = "Volume Boost  $percent%"
        webView.evaluateJavascript("window.__setVolumeBoost && window.__setVolumeBoost($percent);", null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(Color.BLACK)
        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportZoom(false)
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            val cleanUa = (userAgentString ?: "")
                .replace("; wv", "")
                .replace("Version/4.0 ", "")
            if (cleanUa.isNotBlank()) userAgentString = cleanUa
        }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val uri = request?.url ?: return null
                val scheme = uri.scheme ?: return null
                if (scheme != "https" && scheme != "http") return null

                val host = uri.host ?: return null

                if (host.endsWith("googlevideo.com") ||
                    host.endsWith("ggpht.com") ||
                    FAST_ALLOW_HOSTS.contains(host)
                ) {
                    return null
                }

                val path = uri.path ?: ""
                if (path.startsWith("/s/player/") ||
                    path.startsWith("/s/desktop/") ||
                    path.startsWith("/youtubei/v1/next") ||
                    path.startsWith("/youtubei/v1/browse") ||
                    path.startsWith("/youtubei/v1/search") ||
                    path.startsWith("/youtubei/v1/guide") ||
                    (path.startsWith("/youtubei/v1/player") && !path.contains("ad_break"))
                ) {
                    return null
                }

                if (path.contains("ad_break") || path.contains("get_midroll_info")) {
                    return emptyAdBreakJsonResponse()
                }

                if (FAST_BLOCK_HOSTS.contains(host) ||
                    host.endsWith("doubleclick.net") ||
                    host.endsWith("googlesyndication.com") ||
                    host.endsWith("googleadservices.com") ||
                    path.startsWith("/pagead/") ||
                    path.startsWith("/api/stats/ads") ||
                    path.startsWith("/ptracking")
                ) {
                    return newEmptyResponse()
                }

                if (adblockReady.get()) {
                    val url = uri.toString()
                    val accept = request.requestHeaders["Accept"] ?: ""
                    val reqType = when {
                        accept.contains("text/css") -> "stylesheet"
                        accept.contains("image/") -> "image"
                        path.endsWith(".js") -> "script"
                        else -> "xmlhttprequest"
                    }
                    if (AdblockEngine.shouldBlock(url, "https://m.youtube.com", reqType)) {
                        return newEmptyResponse()
                    }
                }

                return null
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                extractVideoIdFromUrl(url)?.let { currentVideoId = it }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (url?.contains("youtube.com") == true) injectEarlyAdPruner()
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                if (url?.contains("youtube.com") == true) injectEarlyAdPruner()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                mainHandler.removeCallbacks(refreshTimeoutRunnable)
                pullRefreshLayout.finishRefreshing()
                if (url?.contains("youtube.com") == true) {
                    injectEarlyAdPruner()
                    injectMainEnhancements()
                }
                flushCookiesAsync()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
                progressBar.progress = newProgress
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                pullRefreshLayout.finishRefreshing()
                rootContainer.setPadding(0, 0, 0, 0)
                fullscreenContainer.addView(view)
                fullscreenContainer.visibility = View.VISIBLE
                webView.visibility = View.INVISIBLE
                setPanelVisible(false)
                controlToggleBtn.animate().cancel()
                controlToggleBtn.visibility = View.GONE
                updateKeepScreenOn(true)
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                hideSystemBars()
            }

            override fun onHideCustomView() {
                exitFullscreen(keepPlaying = false)
            }
        }
    }

    private fun exitFullscreen(keepPlaying: Boolean = false) {
        if (keepPlaying) {
            webView.evaluateJavascript(
                "window.__userWantedPause = false; window.__forcePlayUntil = Date.now() + 3000;",
                null
            )
        }
        customView?.let { fullscreenContainer.removeView(it) }
        fullscreenContainer.visibility = View.GONE
        gestureHud.visibility = View.GONE
        webView.visibility = View.VISIBLE
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        controlToggleBtn.animate().cancel()
        controlToggleBtn.translationX = 0f
        controlToggleBtn.alpha = 0.85f
        controlToggleBtn.visibility = View.VISIBLE
        updateKeepScreenOn(isVideoPlaying)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        showSystemBars()
        ViewCompat.requestApplyInsets(rootContainer)
    }

    private fun injectEarlyAdPruner() {
        val pruner = """
            (function() {
                if (window.__ytAdPrunerInstalled) return;
                window.__ytAdPrunerInstalled = true;

                function stripAds(obj) {
                    if (!obj || typeof obj !== 'object') return obj;
                    try {
                        if ('adPlacements' in obj) obj.adPlacements = [];
                        if ('playerAds' in obj) obj.playerAds = [];
                        if ('adSlots' in obj) obj.adSlots = [];
                        if ('adBreakHeartbeatParams' in obj) delete obj.adBreakHeartbeatParams;

                        if (obj.playerResponse && typeof obj.playerResponse === 'object') {
                            const pr = obj.playerResponse;
                            if ('adPlacements' in pr) pr.adPlacements = [];
                            if ('playerAds' in pr) pr.playerAds = [];
                            if ('adSlots' in pr) pr.adSlots = [];
                            if ('adBreakHeartbeatParams' in pr) delete pr.adBreakHeartbeatParams;
                        }
                    } catch(e) {}
                    return obj;
                }

                if (window.ytInitialPlayerResponse) stripAds(window.ytInitialPlayerResponse);

                const origJson = Response.prototype.json;
                Response.prototype.json = function() {
                    return origJson.apply(this, arguments).then(stripAds);
                };

                const origParse = JSON.parse;
                JSON.parse = function(text, reviver) {
                    const res = origParse.call(this, text, reviver);
                    if (typeof text === 'string' &&
                        text.indexOf('adPlacements') === -1 &&
                        text.indexOf('playerAds') === -1 &&
                        text.indexOf('adSlots') === -1) {
                        return res;
                    }
                    return stripAds(res);
                };
            })();
        """.trimIndent()
        webView.evaluateJavascript(pruner, null)
    }

    private fun injectMainEnhancements() {
        val safeTheme = themeMode.replace("'", "")
        val safeAccent = accentColorHex.replace("'", "")
        val safeQuality = preferredQuality.replace("'", "")
        val sleepEndInit = (sleepMode == -1)

        val script = """
            (function() {
                if (window.__ytCleanInjected) {
                    if (window.__applyYtSettings) {
                        window.__applyYtSettings($hideShorts, $sponsorBlockEnabled, $skipIntroOutroEnabled, $dislikesEnabled, $nonstopEnabled, $focusModeEnabled, $disableAmbientEnabled, '$safeTheme', '$safeAccent', '$safeQuality');
                    }
                    return;
                }
                window.__ytCleanInjected = true;
                window.__userWantedPause = false;
                window.__forcePlayUntil = 0;
                window.__sleepEndMode = $sleepEndInit;

                let cfgHideShorts = $hideShorts;
                let cfgSponsorBlock = $sponsorBlockEnabled;
                let cfgSkipIntroOutro = $skipIntroOutroEnabled;
                let cfgDislikes = $dislikesEnabled;
                let cfgNonstop = $nonstopEnabled;
                let cfgFocusMode = $focusModeEnabled;
                let cfgDisableAmbient = $disableAmbientEnabled;
                let cfgTheme = '$safeTheme';
                let cfgAccent = '$safeAccent';
                let cfgPreferredQuality = '$safeQuality';
                let cfgPlaybackSpeed = $selectedSpeed;
                let cfgLoopVideo = $loopEnabled;
                let lastUserTouchTs = 0;
                let sleepHoldUntil = 0;

                document.addEventListener('pointerdown', () => { lastUserTouchTs = Date.now(); }, { capture: true, passive: true });
                document.addEventListener('touchstart', () => { lastUserTouchTs = Date.now(); }, { capture: true, passive: true });

                // 1. Background Play Guard
                try {
                    Object.defineProperty(document, 'hidden', { get: () => false, configurable: true });
                    Object.defineProperty(document, 'visibilityState', { get: () => 'visible', configurable: true });
                    Object.defineProperty(document, 'webkitHidden', { get: () => false, configurable: true });
                    Object.defineProperty(document, 'webkitVisibilityState', { get: () => 'visible', configurable: true });
                    const stopEvt = (e) => e.stopImmediatePropagation();
                    document.addEventListener('visibilitychange', stopEvt, true);
                    document.addEventListener('webkitvisibilitychange', stopEvt, true);
                    window.addEventListener('visibilitychange', stopEvt, true);
                } catch(e) {}

                // 2. All 7 Themes + Accent + Focus Mode + Ambient Disable CSS
                const style = document.createElement('style');
                style.textContent = `
                    :root {
                        --yt-accent: #FF0033;
                    }
                    html, body, ytm-app, ytm-mobile-topbar-renderer, ytm-pivot-bar-renderer, .page-container {
                        background-color: #000000 !important;
                    }
                    ytm-promoted-sparkles-web-renderer,
                    ytm-promoted-sparkles-text-search-renderer,
                    ytm-ad-slot-renderer,
                    ytm-in-feed-ad-layout-renderer,
                    ytm-companion-slot,
                    ytm-mealbar-promo-renderer,
                    ytm-upsell-dialog-renderer,
                    ytm-app-banner,
                    #app-install-banner,
                    .open-app-button,
                    .ytm-open-app-button,
                    .mobile-topbar-header-endpoint[href*="play.google.com"],
                    a[href*="play.google.com/store/apps/details?id=com.google.android.youtube"],
                    a[href^="intent://"],
                    .ad-showing .video-ads {
                        display: none !important;
                    }
                    ytm-thumbnail-cover, .media-item-thumbnail-container {
                        border-radius: 12px !important;
                        overflow: hidden !important;
                    }
                    ytm-mobile-topbar-renderer {
                        border-bottom: 1px solid #161616 !important;
                    }
                    ytm-pivot-bar-renderer {
                        border-top: 1px solid #161616 !important;
                    }
                    .ryd-count {
                        margin-inline-start: 6px !important;
                        font-size: 13px !important;
                        font-weight: 500 !important;
                        color: inherit !important;
                    }

                    /* Custom Accent Overrides */
                    .ytp-play-progress,
                    .ytp-scrubber-button,
                    .ytp-swatch-background-color,
                    .progress-bar-played,
                    .progress-bar-playhead-dot,
                    .ytProgressBarLineProgressBarPlayed,
                    .ytPlayerProgressBarPlayed,
                    .ytThumbnailOverlayProgressBarHostWatchedProgressBarSegment,
                    ytm-thumbnail-overlay-resume-playback-renderer .thumbnail-overlay-resume-playback-progress,
                    .yt-spec-icon-badge-shape__badge,
                    .badge-style-type-live-now,
                    .badge-style-type-live-now-alternate,
                    .ytm-badge-and-byline-item-byline[data-style="BADGE_STYLE_TYPE_LIVE_NOW"] {
                        background-color: var(--yt-accent) !important;
                        background: var(--yt-accent) !important;
                    }
                    ytm-home-logo svg path[fill="#FF0000"],
                    ytm-home-logo svg path[fill="#f00"],
                    ytm-home-logo svg path[fill="#FF0033"],
                    ytm-mobile-topbar-renderer svg path[fill="#FF0000"],
                    ytm-mobile-topbar-renderer svg path[fill="#FF0033"],
                    ytm-mobile-topbar-renderer svg path[fill="#f00"],
                    svg path[fill="#FF0000"],
                    svg path[fill="#FF0033"] {
                        fill: var(--yt-accent) !important;
                    }

                    /* Disable Ambient Mode */
                    html.yt-no-ambient #cinematics,
                    html.yt-no-ambient #cinematics-container,
                    html.yt-no-ambient ytm-cinematic-container-renderer,
                    html.yt-no-ambient .ytm-cinematic-container-renderer,
                    html.yt-no-ambient .cinematic-container,
                    html.yt-no-ambient canvas[class*="cinematic"] {
                        display: none !important;
                        opacity: 0 !important;
                        visibility: hidden !important;
                    }

                    /* Focus Mode */
                    html.yt-focus-mode ytm-comments-entry-point-header-renderer,
                    html.yt-focus-mode ytm-comment-teaser-renderer,
                    html.yt-focus-mode ytm-comment-section-renderer,
                    html.yt-focus-mode ytm-item-section-renderer[section-identifier="comment-item-section"],
                    html.yt-focus-mode ytm-item-section-renderer[section-identifier="related-items"],
                    html.yt-focus-mode ytm-watch-next-secondary-results-renderer,
                    html.yt-focus-mode ytm-single-column-watch-next-results-renderer ytm-item-section-renderer:has(ytm-video-with-context-renderer),
                    html.yt-focus-mode ytm-single-column-watch-next-results-renderer ytm-item-section-renderer:has(ytm-compact-video-renderer),
                    html.yt-focus-mode ytm-single-column-watch-next-results-renderer ytm-item-section-renderer:has(ytm-comments-entry-point-header-renderer) {
                        display: none !important;
                    }

                    /* Theme: Goth Glass */
                    html.yt-theme-goth,
                    html.yt-theme-goth body,
                    html.yt-theme-goth ytm-app,
                    html.yt-theme-goth .page-container {
                        background: radial-gradient(circle at 18% 0%, #17171c 0%, #050507 42%, #000000 100%) !important;
                        color: #FFFFFF !important;
                    }
                    html.yt-theme-goth ytm-mobile-topbar-renderer,
                    html.yt-theme-goth ytm-pivot-bar-renderer {
                        background: rgba(14, 14, 18, 0.58) !important;
                        backdrop-filter: blur(22px) saturate(160%) !important;
                        -webkit-backdrop-filter: blur(22px) saturate(160%) !important;
                        border-color: rgba(255, 255, 255, 0.18) !important;
                        box-shadow: 0 6px 24px rgba(0, 0, 0, 0.65), inset 0 1px 0 rgba(255, 255, 255, 0.10) !important;
                    }
                    html.yt-theme-goth ytm-feed-filter-chip-bar-renderer {
                        background: rgba(10, 10, 13, 0.48) !important;
                        backdrop-filter: blur(18px) !important;
                        -webkit-backdrop-filter: blur(18px) !important;
                        border-bottom: 1px solid rgba(255, 255, 255, 0.10) !important;
                    }
                    html.yt-theme-goth .chip-container,
                    html.yt-theme-goth .yt-spec-button-shape-next--tonal,
                    html.yt-theme-goth ytm-slim-video-action-bar-renderer .yt-spec-button-shape-next,
                    html.yt-theme-goth ytm-comment-teaser-renderer {
                        background: rgba(255, 255, 255, 0.08) !important;
                        backdrop-filter: blur(14px) !important;
                        -webkit-backdrop-filter: blur(14px) !important;
                        border: 1px solid rgba(255, 255, 255, 0.18) !important;
                        color: #FFFFFF !important;
                    }
                    html.yt-theme-goth .chip-container[aria-selected="true"],
                    html.yt-theme-goth .chip-container.selected,
                    html.yt-theme-goth .yt-spec-button-shape-next--filled {
                        background: #FFFFFF !important;
                        color: #000000 !important;
                        border-color: #FFFFFF !important;
                    }
                    html.yt-theme-goth ytm-thumbnail-cover,
                    html.yt-theme-goth .media-item-thumbnail-container {
                        border: 1px solid rgba(255, 255, 255, 0.15) !important;
                    }

                    /* Theme: Frosted Midnight */
                    html.yt-theme-midnight,
                    html.yt-theme-midnight body,
                    html.yt-theme-midnight ytm-app,
                    html.yt-theme-midnight .page-container {
                        background: radial-gradient(circle at 20% 0%, #0f1d38 0%, #040812 52%, #02040a 100%) !important;
                        color: #E2EEFF !important;
                    }
                    html.yt-theme-midnight ytm-mobile-topbar-renderer,
                    html.yt-theme-midnight ytm-pivot-bar-renderer {
                        background: rgba(8, 18, 38, 0.62) !important;
                        backdrop-filter: blur(22px) saturate(165%) !important;
                        -webkit-backdrop-filter: blur(22px) saturate(165%) !important;
                        border-color: rgba(56, 189, 248, 0.22) !important;
                    }
                    html.yt-theme-midnight ytm-feed-filter-chip-bar-renderer {
                        background: rgba(6, 14, 30, 0.52) !important;
                        backdrop-filter: blur(18px) !important;
                        -webkit-backdrop-filter: blur(18px) !important;
                    }
                    html.yt-theme-midnight .chip-container,
                    html.yt-theme-midnight .yt-spec-button-shape-next--tonal,
                    html.yt-theme-midnight ytm-slim-video-action-bar-renderer .yt-spec-button-shape-next,
                    html.yt-theme-midnight ytm-comment-teaser-renderer {
                        background: rgba(56, 189, 248, 0.10) !important;
                        border: 1px solid rgba(125, 211, 252, 0.22) !important;
                        color: #E0F2FE !important;
                    }
                    html.yt-theme-midnight .chip-container[aria-selected="true"],
                    html.yt-theme-midnight .chip-container.selected {
                        background: var(--yt-accent) !important;
                        color: #030712 !important;
                        border-color: var(--yt-accent) !important;
                    }
                    html.yt-theme-midnight ytm-thumbnail-cover,
                    html.yt-theme-midnight .media-item-thumbnail-container {
                        border: 1px solid rgba(56, 189, 248, 0.18) !important;
                    }

                    /* Theme: Crimson Velvet */
                    html.yt-theme-crimson,
                    html.yt-theme-crimson body,
                    html.yt-theme-crimson ytm-app,
                    html.yt-theme-crimson .page-container {
                        background: radial-gradient(circle at 22% 0%, #2a0610 0%, #120206 48%, #070002 100%) !important;
                        color: #FFF0F3 !important;
                    }
                    html.yt-theme-crimson ytm-mobile-topbar-renderer,
                    html.yt-theme-crimson ytm-pivot-bar-renderer {
                        background: rgba(28, 5, 11, 0.64) !important;
                        backdrop-filter: blur(22px) saturate(160%) !important;
                        -webkit-backdrop-filter: blur(22px) saturate(160%) !important;
                        border-color: rgba(255, 77, 109, 0.24) !important;
                    }
                    html.yt-theme-crimson ytm-feed-filter-chip-bar-renderer {
                        background: rgba(20, 3, 8, 0.54) !important;
                        backdrop-filter: blur(18px) !important;
                        -webkit-backdrop-filter: blur(18px) !important;
                    }
                    html.yt-theme-crimson .chip-container,
                    html.yt-theme-crimson .yt-spec-button-shape-next--tonal,
                    html.yt-theme-crimson ytm-slim-video-action-bar-renderer .yt-spec-button-shape-next,
                    html.yt-theme-crimson ytm-comment-teaser-renderer {
                        background: rgba(255, 23, 68, 0.12) !important;
                        border: 1px solid rgba(255, 77, 109, 0.26) !important;
                        color: #FFE4E9 !important;
                    }
                    html.yt-theme-crimson .chip-container[aria-selected="true"],
                    html.yt-theme-crimson .chip-container.selected {
                        background: var(--yt-accent) !important;
                        color: #FFFFFF !important;
                        border-color: var(--yt-accent) !important;
                    }
                    html.yt-theme-crimson ytm-thumbnail-cover,
                    html.yt-theme-crimson .media-item-thumbnail-container {
                        border: 1px solid rgba(255, 77, 109, 0.22) !important;
                    }

                    /* Theme: Neon Glass */
                    html.yt-theme-neon,
                    html.yt-theme-neon body,
                    html.yt-theme-neon ytm-app,
                    html.yt-theme-neon .page-container {
                        background: #000000 !important;
                        color: #FFFFFF !important;
                    }
                    html.yt-theme-neon ytm-mobile-topbar-renderer,
                    html.yt-theme-neon ytm-pivot-bar-renderer {
                        background: rgba(8, 8, 12, 0.72) !important;
                        backdrop-filter: blur(20px) !important;
                        -webkit-backdrop-filter: blur(20px) !important;
                        border-color: color-mix(in srgb, var(--yt-accent) 48%, transparent) !important;
                        box-shadow: 0 0 18px color-mix(in srgb, var(--yt-accent) 20%, transparent) !important;
                    }
                    html.yt-theme-neon .chip-container,
                    html.yt-theme-neon .yt-spec-button-shape-next--tonal,
                    html.yt-theme-neon ytm-slim-video-action-bar-renderer .yt-spec-button-shape-next,
                    html.yt-theme-neon ytm-comment-teaser-renderer {
                        background: color-mix(in srgb, var(--yt-accent) 10%, rgba(12, 12, 16, 0.75)) !important;
                        border: 1px solid color-mix(in srgb, var(--yt-accent) 52%, transparent) !important;
                        box-shadow: 0 0 10px color-mix(in srgb, var(--yt-accent) 18%, transparent) !important;
                        color: #FFFFFF !important;
                    }
                    html.yt-theme-neon .chip-container[aria-selected="true"],
                    html.yt-theme-neon .chip-container.selected {
                        background: var(--yt-accent) !important;
                        color: #000000 !important;
                        box-shadow: 0 0 14px var(--yt-accent) !important;
                    }
                    html.yt-theme-neon ytm-thumbnail-cover,
                    html.yt-theme-neon .media-item-thumbnail-container {
                        border: 1px solid color-mix(in srgb, var(--yt-accent) 38%, transparent) !important;
                    }

                    /* Theme: Terminal / Mono */
                    html.yt-theme-terminal,
                    html.yt-theme-terminal body,
                    html.yt-theme-terminal ytm-app,
                    html.yt-theme-terminal .page-container {
                        background: #000000 !important;
                        font-family: "Courier New", ui-monospace, SFMono-Regular, Menlo, monospace !important;
                    }
                    html.yt-theme-terminal * {
                        font-family: "Courier New", ui-monospace, SFMono-Regular, Menlo, monospace !important;
                    }
                    html.yt-theme-terminal ytm-thumbnail-cover,
                    html.yt-theme-terminal .media-item-thumbnail-container,
                    html.yt-theme-terminal .chip-container,
                    html.yt-theme-terminal .yt-spec-button-shape-next {
                        border-radius: 3px !important;
                        border: 1px solid color-mix(in srgb, var(--yt-accent) 45%, transparent) !important;
                    }
                    html.yt-theme-terminal ytm-mobile-topbar-renderer,
                    html.yt-theme-terminal ytm-pivot-bar-renderer {
                        background: #020402 !important;
                        border-color: color-mix(in srgb, var(--yt-accent) 55%, transparent) !important;
                    }
                    html.yt-theme-terminal .chip-container[aria-selected="true"],
                    html.yt-theme-terminal .chip-container.selected {
                        background: var(--yt-accent) !important;
                        color: #000000 !important;
                    }

                    /* Theme: Catppuccin Mocha */
                    html.yt-theme-mocha,
                    html.yt-theme-mocha body,
                    html.yt-theme-mocha ytm-app,
                    html.yt-theme-mocha .page-container {
                        background: #1E1E2E !important;
                        color: #CDD6F4 !important;
                    }
                    html.yt-theme-mocha ytm-mobile-topbar-renderer,
                    html.yt-theme-mocha ytm-pivot-bar-renderer,
                    html.yt-theme-mocha ytm-feed-filter-chip-bar-renderer {
                        background: rgba(24, 24, 37, 0.92) !important;
                        border-color: #313244 !important;
                    }
                    html.yt-theme-mocha .chip-container,
                    html.yt-theme-mocha .yt-spec-button-shape-next--tonal,
                    html.yt-theme-mocha ytm-slim-video-action-bar-renderer .yt-spec-button-shape-next,
                    html.yt-theme-mocha ytm-comment-teaser-renderer {
                        background: #313244 !important;
                        border: 1px solid #45475A !important;
                        color: #CDD6F4 !important;
                    }
                    html.yt-theme-mocha .chip-container[aria-selected="true"],
                    html.yt-theme-mocha .chip-container.selected {
                        background: var(--yt-accent) !important;
                        color: #11111B !important;
                        border-color: var(--yt-accent) !important;
                    }
                    html.yt-theme-mocha .media-item-headline,
                    html.yt-theme-mocha h2.slim-video-information-title,
                    html.yt-theme-mocha .slim-video-information-title span {
                        color: #CDD6F4 !important;
                    }
                    html.yt-theme-mocha .media-item-metadata,
                    html.yt-theme-mocha .ytm-badge-and-byline-item-byline {
                        color: #A6ADC8 !important;
                    }

                    html.yt-hide-shorts ytm-reel-shelf-renderer,
                    html.yt-hide-shorts ytm-rich-section-renderer:has(ytm-reel-shelf-renderer),
                    html.yt-hide-shorts grid-shelf-view-model:has(a[href*="/shorts/"]),
                    html.yt-hide-shorts ytm-pivot-bar-item-renderer:has(.pivot-shorts),
                    html.yt-hide-shorts ytm-video-with-context-renderer:has(a[href*="/shorts/"]),
                    html.yt-hide-shorts ytm-compact-video-renderer:has(a[href*="/shorts/"]),
                    html.yt-hide-shorts .yt-shorts-hidden-js {
                        display: none !important;
                    }
                    #yt-clean-toast {
                        position: fixed;
                        bottom: 84px;
                        left: 50%;
                        transform: translateX(-50%);
                        background: rgba(18,18,18,0.92);
                        backdrop-filter: blur(12px);
                        -webkit-backdrop-filter: blur(12px);
                        color: #fff;
                        padding: 7px 14px;
                        border-radius: 20px;
                        font-size: 12.5px;
                        z-index: 999999;
                        border: 1px solid var(--yt-accent);
                        pointer-events: none;
                        opacity: 0;
                        transition: opacity 0.25s;
                    }
                `;
                document.head.appendChild(style);

                function showToast(msg) {
                    let t = document.getElementById('yt-clean-toast');
                    if (!t) {
                        t = document.createElement('div');
                        t.id = 'yt-clean-toast';
                        document.body.appendChild(t);
                    }
                    t.textContent = msg;
                    t.style.opacity = '1';
                    clearTimeout(window.__toastTimer);
                    window.__toastTimer = setTimeout(() => { t.style.opacity = '0'; }, 2000);
                }
                window.__showYtToast = showToast;

                // 3. Preferred Quality (Default 1080p, once per video so manual changes stay respected)
                const QUALITY_RANK = ['highres', 'hd2160', 'hd1440', 'hd1080', 'hd720', 'large', 'medium', 'small', 'tiny'];
                const QUALITY_LABELS = {
                    auto: 'Auto',
                    hd2160: '4K',
                    hd1440: '1440p',
                    hd1080: '1080p',
                    hd720: '720p',
                    large: '480p',
                    medium: '360p',
                    small: '240p',
                    tiny: '144p'
                };
                let qualityAppliedVid = null;

                function applyPreferredQuality(forceToast) {
                    if (!cfgPreferredQuality || cfgPreferredQuality === 'auto') {
                        if (forceToast) showToast('Quality: Auto');
                        return true;
                    }
                    const player = document.getElementById('movie_player') || document.querySelector('.html5-video-player');
                    if (!player || typeof player.getAvailableQualityLevels !== 'function') return false;

                    const levels = (player.getAvailableQualityLevels() || []).filter(q => q && q !== 'auto');
                    if (!levels.length) return false;

                    const targetIdx = QUALITY_RANK.indexOf(cfgPreferredQuality);
                    let chosen = null;
                    if (levels.includes(cfgPreferredQuality)) {
                        chosen = cfgPreferredQuality;
                    } else if (targetIdx >= 0) {
                        for (let i = targetIdx + 1; i < QUALITY_RANK.length; i++) {
                            if (levels.includes(QUALITY_RANK[i])) {
                                chosen = QUALITY_RANK[i];
                                break;
                            }
                        }
                    }
                    if (!chosen) chosen = levels[0];

                    try {
                        if (typeof player.setPlaybackQualityRange === 'function') {
                            player.setPlaybackQualityRange(chosen, chosen);
                        }
                        if (typeof player.setPlaybackQuality === 'function') {
                            player.setPlaybackQuality(chosen);
                        }
                        qualityAppliedVid = activeVideoId;
                        if (forceToast) showToast('Quality: ' + (QUALITY_LABELS[chosen] || chosen));
                        return true;
                    } catch(e) {
                        return false;
                    }
                }

                function scheduleQualityApply(vid) {
                    if (!vid || cfgPreferredQuality === 'auto') return;
                    let tries = 0;
                    const attempt = () => {
                        if (activeVideoId !== vid || qualityAppliedVid === vid) return;
                        if (applyPreferredQuality(false)) return;
                        if (++tries < 8) setTimeout(attempt, 650);
                    };
                    setTimeout(attempt, 450);
                }

                window.__setPreferredQuality = function(q, userTriggered) {
                    cfgPreferredQuality = q || 'auto';
                    qualityAppliedVid = null;
                    if (userTriggered) {
                        if (!applyPreferredQuality(true) && activeVideoId) {
                            scheduleQualityApply(activeVideoId);
                            showToast('Preferred Quality: ' + (QUALITY_LABELS[cfgPreferredQuality] || cfgPreferredQuality));
                        }
                    }
                };

                // 4. YouTube Nonstop
                const nonstopRegex = /continue watching|video paused|still there|still watching|متابعة المشاهدة|هل ما زلت تشاهد|تم إيقاف الفيديو مؤقت/i;

                function checkNonstopPopup() {
                    if (!cfgNonstop) return false;
                    try { window._lact = Date.now(); } catch(e) {}

                    const dialogs = document.querySelectorAll(
                        'ytm-confirm-dialog-renderer, yt-confirm-dialog-renderer, tp-yt-paper-dialog, [role="dialog"], .dialog-container'
                    );
                    for (const dlg of dialogs) {
                        const st = window.getComputedStyle(dlg);
                        if (st.display === 'none' || st.visibility === 'hidden') continue;
                        const txt = (dlg.textContent || '').trim();
                        if (nonstopRegex.test(txt)) {
                            const btns = dlg.querySelectorAll('button, [role="button"]');
                            for (const b of btns) {
                                const bt = ((b.textContent || '') + ' ' + (b.getAttribute('aria-label') || '')).trim();
                                if (/yes|continue|ok|نعم|متابعة|استمرار|موافق/i.test(bt) || btns.length === 1) {
                                    b.click();
                                    break;
                                }
                            }
                            dlg.style.display = 'none';
                            const v = document.querySelector('video');
                            if (v && v.paused && !window.__userWantedPause && !v.ended) {
                                v.play().catch(() => {});
                            }
                            showToast('Nonstop: continued playback');
                            return true;
                        }
                    }
                    return false;
                }

                setInterval(() => {
                    if (!cfgNonstop) return;
                    const v = document.querySelector('video');
                    if (v && !v.paused) {
                        try { window._lact = Date.now(); } catch(e) {}
                    }
                    checkNonstopPopup();
                }, 35000);

                // 5. Network Bridge
                const pending = {};
                let cbSeq = 0;
                window.__ytBridgeResolve = function(id, b64) {
                    const cb = pending[id];
                    delete pending[id];
                    if (cb) {
                        try {
                            const txt = b64 ? atob(b64) : '';
                            cb(txt ? JSON.parse(txt) : null);
                        } catch(e) { cb(null); }
                    }
                };
                function nativeFetchJson(url, cb) {
                    const id = 'cb_' + (++cbSeq);
                    pending[id] = cb;
                    AndroidBridge.fetchJson(url, id);
                }

                // 6. Volume Boost + Speed + Loop + Sleep End
                let audioCtx = null, gainNode = null, currentBoost = $currentVolumePercent;
                const hookedVideos = new WeakSet();

                function attachAudioBoost(video) {
                    if (!video || hookedVideos.has(video)) return;
                    if (currentBoost <= 100 && !audioCtx) return;
                    try {
                        if (!audioCtx) {
                            const AC = window.AudioContext || window.webkitAudioContext;
                            audioCtx = new AC();
                            gainNode = audioCtx.createGain();
                            const comp = audioCtx.createDynamicsCompressor();
                            comp.threshold.value = -12;
                            comp.knee.value = 30;
                            comp.ratio.value = 12;
                            gainNode.connect(comp);
                            comp.connect(audioCtx.destination);
                        }
                        if (audioCtx.state === 'suspended') audioCtx.resume();
                        const src = audioCtx.createMediaElementSource(video);
                        src.connect(gainNode);
                        hookedVideos.add(video);
                        gainNode.gain.value = currentBoost / 100.0;
                    } catch(e) {}
                }

                window.__setVolumeBoost = function(percent) {
                    currentBoost = percent;
                    const v = document.querySelector('video');
                    if (v) attachAudioBoost(v);
                    if (gainNode) {
                        if (audioCtx && audioCtx.state === 'suspended') audioCtx.resume();
                        gainNode.gain.value = percent / 100.0;
                    }
                };

                window.__setPlaybackSpeed = function(rate) {
                    cfgPlaybackSpeed = rate;
                    const v = document.querySelector('video');
                    if (v && !isAdShowing()) v.playbackRate = rate;
                    showToast('Speed: ' + rate + 'x');
                };

                window.__setLoopVideo = function(enabled) {
                    cfgLoopVideo = !!enabled;
                    const v = document.querySelector('video');
                    if (v) v.loop = cfgLoopVideo;
                    showToast(cfgLoopVideo ? 'Loop: ON' : 'Loop: OFF');
                };

                window.__setSleepEndMode = function(enabled) {
                    window.__sleepEndMode = !!enabled;
                };

                // 7. UI, Shorts, Themes & Settings
                function cleanUiAndShorts() {
                    const headerBtns = document.querySelectorAll('ytm-mobile-topbar-renderer a, ytm-mobile-topbar-renderer button');
                    for (const el of headerBtns) {
                        if (el.dataset.ytChecked) continue;
                        el.dataset.ytChecked = '1';
                        const txt = ((el.textContent || '') + ' ' + (el.getAttribute('aria-label') || '')).trim();
                        if (/open app|get app|use app|افتح التطبيق|فتح التطبيق|استخدام التطبيق/i.test(txt)) {
                            el.style.display = 'none';
                        }
                    }

                    const shortsTabs = document.querySelectorAll('ytm-pivot-bar-item-renderer');
                    for (const tab of shortsTabs) {
                        const isShorts = tab.querySelector('.pivot-shorts') || /shorts/i.test(tab.textContent || '');
                        if (isShorts) tab.classList.toggle('yt-shorts-hidden-js', cfgHideShorts);
                    }
                }

                const THEME_CLASSES = [
                    'yt-theme-goth',
                    'yt-theme-midnight',
                    'yt-theme-crimson',
                    'yt-theme-neon',
                    'yt-theme-terminal',
                    'yt-theme-mocha'
                ];

                function fetchSponsorSegments(vid) {
                    if (!vid || !cfgSponsorBlock) {
                        sponsorSegments = [];
                        return;
                    }
                    const cats = cfgSkipIntroOutro
                        ? '["sponsor","selfpromo","interaction","intro","outro"]'
                        : '["sponsor","selfpromo","interaction"]';
                    const sbUrl = 'https://sponsor.ajay.app/api/skipSegments?videoID=' + vid +
                        '&categories=' + encodeURIComponent(cats);
                    nativeFetchJson(sbUrl, (data) => {
                        if (activeVideoId === vid && Array.isArray(data)) sponsorSegments = data;
                    });
                }

                window.__applyYtSettings = function(hideShortsVal, sbVal, skipIoVal, dislikesVal, nonstopVal, focusVal, noAmbientVal, themeVal, accentVal, qualityVal) {
                    const sbChanged = (cfgSponsorBlock !== !!sbVal) || (cfgSkipIntroOutro !== !!skipIoVal);
                    cfgHideShorts = !!hideShortsVal;
                    cfgSponsorBlock = !!sbVal;
                    cfgSkipIntroOutro = !!skipIoVal;
                    cfgDislikes = !!dislikesVal;
                    cfgNonstop = !!nonstopVal;
                    cfgFocusMode = !!focusVal;
                    cfgDisableAmbient = !!noAmbientVal;
                    if (typeof themeVal === 'string') cfgTheme = themeVal;
                    if (typeof accentVal === 'string' && accentVal) cfgAccent = accentVal;
                    if (typeof qualityVal === 'string' && qualityVal) cfgPreferredQuality = qualityVal;

                    const root = document.documentElement;
                    root.classList.toggle('yt-hide-shorts', cfgHideShorts);
                    root.classList.toggle('yt-focus-mode', cfgFocusMode);
                    root.classList.toggle('yt-no-ambient', cfgDisableAmbient);
                    THEME_CLASSES.forEach(c => root.classList.remove(c));
                    if (cfgTheme && cfgTheme !== 'amoled') {
                        root.classList.add('yt-theme-' + cfgTheme);
                    }
                    root.style.setProperty('--yt-accent', cfgAccent);

                    cleanUiAndShorts();
                    if (sbChanged && activeVideoId) fetchSponsorSegments(activeVideoId);
                    if (cfgNonstop) checkNonstopPopup();
                    if (!cfgDislikes) {
                        document.querySelectorAll('.ryd-count').forEach(el => el.remove());
                    } else {
                        renderDislikes();
                    }
                };

                // 8. SponsorBlock + Dislikes + Ad Recovery + Media Progress Sync
                let activeVideoId = null;
                let sponsorSegments = [];
                let currentDislikes = null;

                let lastGoodTime = 0;
                let savedResumeTime = 0;
                let inAdState = false;
                let wasMutedBeforeAd = false;
                let lastAdExitTs = 0;
                let lastPosSyncTs = 0;
                const boundVideos = new WeakSet();

                function formatNum(n) {
                    if (n >= 1e6) return (n / 1e6).toFixed(1).replace(/\.0$/, '') + 'M';
                    if (n >= 1e3) return (n / 1e3).toFixed(1).replace(/\.0$/, '') + 'K';
                    return String(n);
                }

                function renderDislikes() {
                    if (!cfgDislikes || currentDislikes === null) return;
                    const btn = document.querySelector(
                        'dislike-button-view-model button, ' +
                        'button[aria-label*="dislike" i], ' +
                        'button[aria-label*="لم يعجبني"], ' +
                        'button[aria-label*="عدم الإعجاب"]'
                    );
                    if (!btn) return;
                    let span = btn.querySelector('.ryd-count');
                    if (!span) {
                        span = document.createElement('span');
                        span.className = 'ryd-count';
                        btn.appendChild(span);
                    }
                    const txt = formatNum(currentDislikes);
                    if (span.textContent !== txt) span.textContent = txt;
                }

                function isAdShowing() {
                    return !!document.querySelector('.ad-showing, .ad-interrupting');
                }

                function syncMediaNotification(video) {
                    try {
                        const titleEl = document.querySelector('h2.slim-video-information-title, .slim-video-information-title span, h1.title');
                        const chanEl = document.querySelector('.slim-owner-channel-name, ytm-slim-owner-renderer .yt-core-attributed-string');
                        const title = (titleEl && titleEl.textContent.trim()) || document.title.replace(/\s*-\s*YouTube\s*$/i, '') || 'YouTube';
                        const channel = (chanEl && chanEl.textContent.trim()) || 'YouTube';
                        const playing = !!(video && !video.paused && !video.ended);
                        const active = !!(video && activeVideoId);
                        const posMs = (video && isFinite(video.currentTime)) ? Math.floor(video.currentTime * 1000) : 0;
                        const durMs = (video && isFinite(video.duration) && video.duration > 0) ? Math.floor(video.duration * 1000) : 0;
                        const speed = (video && isFinite(video.playbackRate) && video.playbackRate > 0) ? video.playbackRate : 1.0;
                        AndroidBridge.updateMediaState(activeVideoId || '', title, channel, playing, active, posMs, durMs, speed);
                    } catch(e) {}
                }

                window.__syncMediaNow = function() {
                    syncMediaNotification(document.querySelector('video'));
                };

                function handleAdProtection(video) {
                    if (!video) return;
                    const adNow = isAdShowing();

                    if (adNow) {
                        if (!inAdState) {
                            inAdState = true;
                            savedResumeTime = lastGoodTime;
                            wasMutedBeforeAd = video.muted;
                            video.muted = true;
                        }
                        const skipBtn = document.querySelector('.ytp-ad-skip-button, .ytp-skip-ad-button, .ytp-ad-skip-button-modern');
                        if (skipBtn) skipBtn.click();
                        if (video.playbackRate < 16) video.playbackRate = 16;
                        if (video.paused) video.play().catch(() => {});
                    } else if (inAdState) {
                        inAdState = false;
                        lastAdExitTs = Date.now();
                        video.muted = wasMutedBeforeAd;
                        video.playbackRate = cfgPlaybackSpeed;

                        const restoreIfReset = () => {
                            if (savedResumeTime > 5 && video.currentTime < 3 && !isAdShowing()) {
                                video.currentTime = savedResumeTime;
                                video.play().catch(() => {});
                            }
                        };
                        restoreIfReset();
                        setTimeout(restoreIfReset, 350);
                        setTimeout(restoreIfReset, 900);
                    } else if (savedResumeTime > 5 && (Date.now() - lastAdExitTs) < 2500 && video.currentTime < 2) {
                        video.currentTime = savedResumeTime;
                        savedResumeTime = 0;
                    }
                }

                function bindVideoElement(video) {
                    if (!video || boundVideos.has(video)) return;
                    boundVideos.add(video);
                    video.loop = cfgLoopVideo;

                    video.addEventListener('timeupdate', () => {
                        if (currentBoost > 100) attachAudioBoost(video);
                        handleAdProtection(video);

                        const now = Date.now();
                        if (now - lastPosSyncTs >= 2500 && !isAdShowing()) {
                            lastPosSyncTs = now;
                            const posMs = isFinite(video.currentTime) ? Math.floor(video.currentTime * 1000) : 0;
                            const durMs = (isFinite(video.duration) && video.duration > 0) ? Math.floor(video.duration * 1000) : 0;
                            AndroidBridge.updatePosition(posMs, durMs);
                        }

                        if (!isAdShowing() && !video.paused && video.currentTime > 1.5) {
                            lastGoodTime = video.currentTime;
                        }

                        if (cfgSponsorBlock && sponsorSegments.length && !video.paused && !isAdShowing()) {
                            const t = video.currentTime;
                            for (const seg of sponsorSegments) {
                                const [start, end] = seg.segment || [];
                                if (t >= start && t < end - 0.5) {
                                    video.currentTime = end;
                                    showToast('Skipped ' + (seg.category || 'sponsor'));
                                    break;
                                }
                            }
                        }
                    });

                    video.addEventListener('play', () => {
                        if (Date.now() < sleepHoldUntil && (Date.now() - lastUserTouchTs) > 900) {
                            video.pause();
                            return;
                        }
                        window.__userWantedPause = false;
                        if (!isAdShowing() && Math.abs(video.playbackRate - cfgPlaybackSpeed) > 0.01) {
                            video.playbackRate = cfgPlaybackSpeed;
                        }
                        video.loop = cfgLoopVideo;
                        if (activeVideoId && qualityAppliedVid !== activeVideoId) {
                            scheduleQualityApply(activeVideoId);
                        }
                        syncMediaNotification(video);
                    });

                    video.addEventListener('pause', () => {
                        if ((Date.now() - lastUserTouchTs) < 900) {
                            window.__userWantedPause = true;
                        }
                        if (Date.now() < window.__forcePlayUntil && !window.__userWantedPause && !video.ended) {
                            setTimeout(() => {
                                if (!window.__userWantedPause && !video.ended && video.paused) {
                                    video.play().catch(() => {});
                                }
                            }, 150);
                            return;
                        }
                        if (cfgNonstop && !window.__userWantedPause && !video.ended && Date.now() >= sleepHoldUntil) {
                            setTimeout(() => { checkNonstopPopup(); }, 350);
                        }
                        syncMediaNotification(video);
                    });

                    video.addEventListener('ended', () => {
                        if (window.__sleepEndMode) {
                            window.__sleepEndMode = false;
                            window.__userWantedPause = true;
                            sleepHoldUntil = Date.now() + 8000;
                            video.loop = false;
                            video.pause();
                            const cancelAuto = document.querySelector('.ytp-autonav-endscreen-upnext-cancel-button, button[aria-label*="cancel" i], button[aria-label*="إلغاء"]');
                            if (cancelAuto) cancelAuto.click();
                            showToast('Sleep timer: stopped at video end');
                            AndroidBridge.onSleepEndTriggered();
                        }
                        syncMediaNotification(video);
                    });

                    video.addEventListener('seeked', () => syncMediaNotification(video));
                    video.addEventListener('durationchange', () => syncMediaNotification(video));
                    video.addEventListener('ratechange', () => syncMediaNotification(video));
                    video.addEventListener('loadedmetadata', () => {
                        video.loop = cfgLoopVideo;
                        if (!isAdShowing()) video.playbackRate = cfgPlaybackSpeed;
                        if (activeVideoId && qualityAppliedVid !== activeVideoId) {
                            scheduleQualityApply(activeVideoId);
                        }
                        handleAdProtection(video);
                        syncMediaNotification(video);
                    });
                }

                function onVideoChanged(vid) {
                    activeVideoId = vid;
                    qualityAppliedVid = null;
                    sponsorSegments = [];
                    currentDislikes = null;
                    lastGoodTime = 0;
                    savedResumeTime = 0;
                    inAdState = false;
                    window.__userWantedPause = false;

                    scheduleQualityApply(vid);
                    fetchSponsorSegments(vid);

                    if (cfgDislikes) {
                        const rydUrl = 'https://returnyoutubedislikeapi.com/votes?videoId=' + vid;
                        nativeFetchJson(rydUrl, (data) => {
                            if (activeVideoId === vid && data && typeof data.dislikes === 'number') {
                                currentDislikes = data.dislikes;
                                renderDislikes();
                            }
                        });
                    }

                    setTimeout(() => syncMediaNotification(document.querySelector('video')), 700);
                }

                function checkNavigationAndVideo() {
                    const params = new URLSearchParams(location.search);
                    const vid = params.get('v') || (location.pathname.startsWith('/shorts/') ? location.pathname.split('/')[2] : null);
                    if (vid && vid !== activeVideoId) {
                        onVideoChanged(vid);
                    } else if (!vid && activeVideoId) {
                        activeVideoId = null;
                        qualityAppliedVid = null;
                        syncMediaNotification(document.querySelector('video'));
                    }

                    const video = document.querySelector('video');
                    if (video) {
                        bindVideoElement(video);
                        handleAdProtection(video);
                    }
                }

                let mutTimer = null;
                const observer = new MutationObserver(() => {
                    if (mutTimer) return;
                    mutTimer = setTimeout(() => {
                        mutTimer = null;
                        checkNavigationAndVideo();
                        cleanUiAndShorts();
                        if (cfgNonstop) checkNonstopPopup();
                        if (cfgDislikes && currentDislikes !== null) renderDislikes();
                    }, 600);
                });
                observer.observe(document.body || document.documentElement, { childList: true, subtree: true });

                window.addEventListener('yt-navigate-finish', checkNavigationAndVideo);
                window.addEventListener('popstate', checkNavigationAndVideo);

                window.__applyYtSettings(cfgHideShorts, cfgSponsorBlock, cfgSkipIntroOutro, cfgDislikes, cfgNonstop, cfgFocusMode, cfgDisableAmbient, cfgTheme, cfgAccent, cfgPreferredQuality);
                checkNavigationAndVideo();
            })();
        """.trimIndent()

        webView.evaluateJavascript(script, null)
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun showSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView)
            .show(WindowInsetsCompat.Type.systemBars())
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (controlPanel.visibility == View.VISIBLE) {
                    setPanelVisible(false)
                } else if (customView != null) {
                    exitFullscreen(keepPlaying = false)
                } else if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }
}