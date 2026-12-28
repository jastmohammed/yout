package com.example.youtube

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.webkit.*
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var webView: BackgroundWebView
    private lateinit var progressBar: ProgressBar
    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var volumePanel: LinearLayout
    private lateinit var volumeToggleBtn: TextView
    private lateinit var volumeLabel: TextView
    private lateinit var volumeSeekBar: SeekBar
    private lateinit var volumeReset: TextView

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var currentVolumePercent = 100

    private val emptyResponse by lazy {
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

    inner class AndroidBridge {
        @JavascriptInterface
        fun fetchJson(urlStr: String, callbackId: String) {
            thread {
                val responseText = try {
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                        setRequestProperty("User-Agent", "Mozilla/5.0")
                    }
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.bufferedReader().use { it.readText() }
                    } else ""
                } catch (_: Exception) {
                    ""
                }
                val b64 = Base64.encodeToString(responseText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                webView.post {
                    webView.evaluateJavascript("window.__ytBridgeResolve && window.__ytBridgeResolve('$callbackId', '$b64');", null)
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        volumePanel = findViewById(R.id.volumePanel)
        volumeToggleBtn = findViewById(R.id.volumeToggleBtn)
        volumeLabel = findViewById(R.id.volumeLabel)
        volumeSeekBar = findViewById(R.id.volumeSeekBar)
        volumeReset = findViewById(R.id.volumeReset)

        thread {
            val rules = assets.open("yt_filters.txt").bufferedReader().use { it.readText() }
            AdblockEngine.initEngine(rules)
        }

        setupVolumeMasterUi()
        setupWebView()
        setupBackNavigation()

        val initialUrl = extractYouTubeUrl(intent) ?: "https://m.youtube.com"
        webView.loadUrl(initialUrl)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractYouTubeUrl(intent)?.let { webView.loadUrl(it) }
    }

    override fun onResume() {
        super.onResume()
        stopService(Intent(this, PlaybackService::class.java))
    }

    override fun onPause() {
        super.onPause()
        // لا نوقف الـ WebView لنسمح بالتشغيل في الخلفية
        try {
            val svc = Intent(this, PlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc)
            } else {
                startService(svc)
            }
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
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

    private fun setupVolumeMasterUi() {
        volumeToggleBtn.setOnClickListener {
            volumePanel.visibility = if (volumePanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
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
    }

    private fun applyVolumeBoost(percent: Int) {
        currentVolumePercent = percent
        volumeLabel.text = "Volume: $percent%"
        webView.evaluateJavascript("window.__setVolumeBoost && window.__setVolumeBoost($percent);", null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(Color.BLACK)
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportZoom(false)
        }

        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString() ?: return null
                if (!url.startsWith("http")) return null

                val accept = request.requestHeaders["Accept"] ?: ""
                val reqType = when {
                    accept.contains("text/css") -> "stylesheet"
                    accept.contains("image/") -> "image"
                    url.contains(".js") -> "script"
                    else -> "xmlhttprequest"
                }

                if (AdblockEngine.shouldBlock(url, "https://m.youtube.com", reqType)) {
                    return emptyResponse
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectEnhancements()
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
                fullscreenContainer.addView(view)
                fullscreenContainer.visibility = View.VISIBLE
                webView.visibility = View.GONE
                volumeToggleBtn.visibility = View.GONE
                volumePanel.visibility = View.GONE
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                hideSystemBars()
            }

            override fun onHideCustomView() {
                fullscreenContainer.removeView(customView)
                fullscreenContainer.visibility = View.GONE
                webView.visibility = View.VISIBLE
                volumeToggleBtn.visibility = View.VISIBLE
                customView = null
                customViewCallback?.onCustomViewHidden()
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                showSystemBars()
            }
        }
    }

    private fun injectEnhancements() {
        val script = """
            (function() {
                if (window.__ytCleanInjected) return;
                window.__ytCleanInjected = true;

                // 1. Background Play: منع يوتيوب من معرفة أن الصفحة في الخلفية
                try {
                    Object.defineProperty(document, 'hidden', { get: () => false, configurable: true });
                    Object.defineProperty(document, 'visibilityState', { get: () => 'visible', configurable: true });
                    const blockVis = (e) => e.stopImmediatePropagation();
                    document.addEventListener('visibilitychange', blockVis, true);
                    window.addEventListener('visibilitychange', blockVis, true);
                } catch(e) {}

                // 2. AMOLED UI + Ad Cleaner CSS
                const style = document.createElement('style');
                style.textContent = `
                    html, body, ytm-app, ytm-mobile-topbar-renderer, ytm-pivot-bar-renderer {
                        background-color: #000000 !important;
                    }
                    ytm-promoted-sparkles-web-renderer,
                    ytm-ad-slot-renderer,
                    .ad-showing .video-ads,
                    ytm-mealbar-promo-renderer,
                    .mobile-topbar-header-endpoint[href*="play.google.com"] {
                        display: none !important;
                    }
                    ytm-thumbnail-cover, .media-item-thumbnail-container {
                        border-radius: 12px !important;
                        overflow: hidden !important;
                    }
                    .ryd-count {
                        margin-inline-start: 6px !important;
                        font-size: 13px !important;
                        font-weight: 500 !important;
                        color: inherit !important;
                    }
                    #yt-clean-toast {
                        position: fixed;
                        bottom: 80px;
                        left: 50%;
                        transform: translateX(-50%);
                        background: rgba(20,20,20,0.92);
                        color: #fff;
                        padding: 8px 16px;
                        border-radius: 20px;
                        font-size: 13px;
                        z-index: 999999;
                        border: 1px solid #ff0033;
                        pointer-events: none;
                        transition: opacity 0.3s;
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
                    window.__toastTimer = setTimeout(() => { t.style.opacity = '0'; }, 2200);
                }

                // 3. جسر طلبات الشبكة الآمن (يتجاوز قيود CSP/CORS)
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

                // 4. Volume Master (Web Audio GainNode + Compressor)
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

                // 5. SponsorBlock + Return YouTube Dislike
                let activeVideoId = null;
                let sponsorSegments = [];
                let currentDislikes = null;

                function formatNum(n) {
                    if (n >= 1e6) return (n / 1e6).toFixed(1).replace(/\.0$/, '') + 'M';
                    if (n >= 1e3) return (n / 1e3).toFixed(1).replace(/\.0$/, '') + 'K';
                    return String(n);
                }

                function renderDislikes() {
                    if (currentDislikes === null) return;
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

                function onVideoChanged(vid) {
                    activeVideoId = vid;
                    sponsorSegments = [];
                    currentDislikes = null;

                    // جلب فقرات SponsorBlock
                    const sbUrl = 'https://sponsor.ajay.app/api/skipSegments?videoID=' + vid +
                        '&categories=%5B%22sponsor%22%2C%22selfpromo%22%2C%22interaction%22%5D';
                    nativeFetchJson(sbUrl, (data) => {
                        if (activeVideoId === vid && Array.isArray(data)) {
                            sponsorSegments = data;
                        }
                    });

                    // جلب عدد Dislikes
                    const rydUrl = 'https://returnyoutubedislikeapi.com/votes?videoId=' + vid;
                    nativeFetchJson(rydUrl, (data) => {
                        if (activeVideoId === vid && data && typeof data.dislikes === 'number') {
                            currentDislikes = data.dislikes;
                            renderDislikes();
                        }
                    });
                }

                // مراقب خفيف للتنقل، الإعلانات، SponsorBlock، والـ Dislikes
                setInterval(() => {
                    const params = new URLSearchParams(location.search);
                    const vid = params.get('v');
                    if (vid && vid !== activeVideoId) {
                        onVideoChanged(vid);
                    }

                    const video = document.querySelector('video');
                    if (video) {
                        if (currentBoost > 100) attachAudioBoost(video);

                        // تخطي إعلان الفيديو إن وجد
                        const adShowing = document.querySelector('.ad-showing');
                        if (adShowing && isFinite(video.duration)) {
                            video.muted = true;
                            video.currentTime = video.duration;
                        }
                        const skipBtn = document.querySelector('.ytp-ad-skip-button, .ytp-skip-ad-button');
                        if (skipBtn) skipBtn.click();

                        // تخطي فقرات SponsorBlock
                        if (sponsorSegments.length && !video.paused) {
                            const t = video.currentTime;
                            for (const seg of sponsorSegments) {
                                const [start, end] = seg.segment || [];
                                if (t >= start && t < end - 0.5) {
                                    video.currentTime = end;
                                    showToast('تم تخطي إعلان الراعي (SponsorBlock)');
                                    break;
                                }
                            }
                        }
                    }

                    if (currentDislikes !== null) renderDislikes();
                }, 600);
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
                if (volumePanel.visibility == View.VISIBLE) {
                    volumePanel.visibility = View.GONE
                } else if (customView != null) {
                    webView.webChromeClient?.onHideCustomView()
                } else if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }
}