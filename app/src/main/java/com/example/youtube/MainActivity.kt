package com.example.youtube

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.MotionEvent
import android.view.View
import android.webkit.*
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    companion object {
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
        private val EMPTY_BYTES = ByteArray(0)
        private val EMPTY_AD_BREAK_BYTES = """{"adPlacements":[],"playerAds":[],"adSlots":[]}""".toByteArray(Charsets.UTF_8)
        private val CORS_HEADERS = mapOf("Access-Control-Allow-Origin" to "*")
        private val JSON_HEADERS = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Content-Type" to "application/json; charset=utf-8"
        )
    }

    private lateinit var rootContainer: FrameLayout
    private lateinit var webView: BackgroundWebView
    private lateinit var progressBar: ProgressBar
    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var controlBackdrop: View
    private lateinit var controlPanel: LinearLayout
    private lateinit var controlToggleBtn: ImageView
    private lateinit var btnClosePanel: ImageView
    private lateinit var volumeLabel: TextView
    private lateinit var volumeSeekBar: SeekBar
    private lateinit var volumeReset: TextView
    private lateinit var switchHideShorts: SwitchCompat
    private lateinit var switchSponsorBlock: SwitchCompat
    private lateinit var switchDislikes: SwitchCompat

    private val prefs by lazy { getSharedPreferences("yt_clean_prefs", Context.MODE_PRIVATE) }
    private val adblockReady = AtomicBoolean(false)

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var currentVolumePercent = 100
    private var hideShorts = false
    private var sponsorBlockEnabled = true
    private var dislikesEnabled = true

    @Volatile private var isVideoPlaying = false
    @Volatile private var hasActiveVideo = false
    @Volatile private var currentVideoId: String? = null
    @Volatile private var currentVideoTitle = "YouTube"
    @Volatile private var currentVideoChannel = "Background playback"
    @Volatile private var currentPositionMs = 0L
    @Volatile private var currentDurationMs = 0L
    @Volatile private var currentPlaybackSpeed = 1.0f

    private fun newEmptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", 200, "OK", CORS_HEADERS, ByteArrayInputStream(EMPTY_BYTES))

    private fun emptyAdBreakJsonResponse(): WebResourceResponse =
        WebResourceResponse("application/json", "utf-8", 200, "OK", JSON_HEADERS, ByteArrayInputStream(EMPTY_AD_BREAK_BYTES))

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

            val isBackgrounded = !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
            if (isBackgrounded && hasActiveVideo) {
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

        @Suppress("DEPRECATION")
        window.statusBarColor = Color.BLACK
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.BLACK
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
        setupControlPanelUi()
        setupPlaybackBus()
        setupWebView()
        setupBackNavigation()

        val initialUrl = extractYouTubeUrl(intent) ?: "https://m.youtube.com"
        webView.loadUrl(initialUrl)
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        controlBackdrop = findViewById(R.id.controlBackdrop)
        controlPanel = findViewById(R.id.controlPanel)
        controlToggleBtn = findViewById(R.id.controlToggleBtn)
        btnClosePanel = findViewById(R.id.btnClosePanel)
        volumeLabel = findViewById(R.id.volumeLabel)
        volumeSeekBar = findViewById(R.id.volumeSeekBar)
        volumeReset = findViewById(R.id.volumeReset)
        switchHideShorts = findViewById(R.id.switchHideShorts)
        switchSponsorBlock = findViewById(R.id.switchSponsorBlock)
        switchDislikes = findViewById(R.id.switchDislikes)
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
        hideShorts = prefs.getBoolean("hide_shorts", false)
        sponsorBlockEnabled = prefs.getBoolean("sponsorblock", true)
        dislikesEnabled = prefs.getBoolean("dislikes", true)

        switchHideShorts.isChecked = hideShorts
        switchSponsorBlock.isChecked = sponsorBlockEnabled
        switchDislikes.isChecked = dislikesEnabled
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
        ViewCompat.requestApplyInsets(rootContainer)
    }

    override fun onPause() {
        super.onPause()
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

    override fun onDestroy() {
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

        // سحب عمودي سلس على طرف الشاشة اليمين، والنقر يفتح الإعدادات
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

        switchDislikes.setOnCheckedChangeListener { _, isChecked ->
            dislikesEnabled = isChecked
            prefs.edit().putBoolean("dislikes", isChecked).apply()
            pushSettingsToWebView()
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
        val js = "window.__applyYtSettings && window.__applyYtSettings($hideShorts, $sponsorBlockEnabled, $dislikesEnabled);"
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
                rootContainer.setPadding(0, 0, 0, 0)
                fullscreenContainer.addView(view)
                fullscreenContainer.visibility = View.VISIBLE
                webView.visibility = View.INVISIBLE
                setPanelVisible(false)
                controlToggleBtn.animate().cancel()
                controlToggleBtn.visibility = View.GONE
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
        webView.visibility = View.VISIBLE
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        controlToggleBtn.animate().cancel()
        controlToggleBtn.translationX = 0f
        controlToggleBtn.alpha = 0.85f
        controlToggleBtn.visibility = View.VISIBLE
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
        val script = """
            (function() {
                if (window.__ytCleanInjected) {
                    if (window.__applyYtSettings) window.__applyYtSettings($hideShorts, $sponsorBlockEnabled, $dislikesEnabled);
                    return;
                }
                window.__ytCleanInjected = true;
                window.__userWantedPause = false;
                window.__forcePlayUntil = 0;

                let cfgHideShorts = $hideShorts;
                let cfgSponsorBlock = $sponsorBlockEnabled;
                let cfgDislikes = $dislikesEnabled;
                let lastUserTouchTs = 0;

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

                // 2. AMOLED UI + Shorts Toggle CSS
                const style = document.createElement('style');
                style.textContent = `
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
                        background: rgba(18,18,18,0.94);
                        color: #fff;
                        padding: 7px 14px;
                        border-radius: 20px;
                        font-size: 12.5px;
                        z-index: 999999;
                        border: 1px solid #ff0033;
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

                // 3. Network Bridge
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

                // 4. Volume Boost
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

                // 5. UI & Shorts Cleaner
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

                window.__applyYtSettings = function(hideShortsVal, sbVal, dislikesVal) {
                    cfgHideShorts = !!hideShortsVal;
                    cfgSponsorBlock = !!sbVal;
                    cfgDislikes = !!dislikesVal;
                    document.documentElement.classList.toggle('yt-hide-shorts', cfgHideShorts);
                    cleanUiAndShorts();
                    if (!cfgDislikes) {
                        document.querySelectorAll('.ryd-count').forEach(el => el.remove());
                    } else {
                        renderDislikes();
                    }
                };

                // 6. SponsorBlock + Dislikes + Ad Recovery + Media Progress Sync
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
                        video.playbackRate = 1;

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
                                    showToast('Skipped sponsor');
                                    break;
                                }
                            }
                        }
                    });

                    video.addEventListener('play', () => {
                        window.__userWantedPause = false;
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
                        syncMediaNotification(video);
                    });

                    video.addEventListener('seeked', () => syncMediaNotification(video));
                    video.addEventListener('durationchange', () => syncMediaNotification(video));
                    video.addEventListener('ratechange', () => syncMediaNotification(video));
                    video.addEventListener('loadedmetadata', () => {
                        handleAdProtection(video);
                        syncMediaNotification(video);
                    });
                }

                function onVideoChanged(vid) {
                    activeVideoId = vid;
                    sponsorSegments = [];
                    currentDislikes = null;
                    lastGoodTime = 0;
                    savedResumeTime = 0;
                    inAdState = false;
                    window.__userWantedPause = false;

                    if (cfgSponsorBlock) {
                        const sbUrl = 'https://sponsor.ajay.app/api/skipSegments?videoID=' + vid +
                            '&categories=%5B%22sponsor%22%2C%22selfpromo%22%2C%22interaction%22%5D';
                        nativeFetchJson(sbUrl, (data) => {
                            if (activeVideoId === vid && Array.isArray(data)) sponsorSegments = data;
                        });
                    }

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
                        if (cfgDislikes && currentDislikes !== null) renderDislikes();
                    }, 600);
                });
                observer.observe(document.body || document.documentElement, { childList: true, subtree: true });

                window.addEventListener('yt-navigate-finish', checkNavigationAndVideo);
                window.addEventListener('popstate', checkNavigationAndVideo);

                window.__applyYtSettings(cfgHideShorts, cfgSponsorBlock, cfgDislikes);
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