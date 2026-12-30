package com.example.youtube

import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.Window
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

class GestureFullscreenLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var gesturesEnabled: Boolean = true
    var hostWindow: Window? = null
    var onHudUpdate: ((String) -> Unit)? = null
    var onHudHide: (() -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var downX = 0f
    private var downY = 0f
    private var startY = 0f
    private var tracking = false
    private var mode = 0 // 0=none, 1=brightness, 2=volume
    private var startBrightness = 0.5f
    private var startVolume = 0f
    private var maxVolume = 15

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!gesturesEnabled || width == 0 || height == 0) return false

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                mode = 0
                // تجنّب حواف النظام العلوية وشريط التقديم السفلي
                tracking = (downY > height * 0.14f && downY < height * 0.82f)
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking || ev.pointerCount > 1) return false
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dy) > touchSlop * 1.4f && abs(dy) > abs(dx) * 1.35f) {
                    mode = if (downX < width * 0.5f) 1 else 2
                    startY = ev.y
                    if (mode == 1) {
                        val lp = hostWindow?.attributes
                        startBrightness = if (lp != null && lp.screenBrightness >= 0f) {
                            lp.screenBrightness
                        } else {
                            try {
                                Settings.System.getInt(
                                    context.contentResolver,
                                    Settings.System.SCREEN_BRIGHTNESS,
                                    128
                                ) / 255f
                            } catch (_: Throwable) {
                                0.5f
                            }
                        }
                    } else {
                        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracking = false
                mode = 0
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (mode == 0) return super.onTouchEvent(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val delta = (startY - ev.y) / (height * 0.60f)
                if (mode == 1) {
                    val b = (startBrightness + delta).coerceIn(0.02f, 1.0f)
                    hostWindow?.let { w ->
                        val lp = w.attributes
                        lp.screenBrightness = b
                        w.attributes = lp
                    }
                    onHudUpdate?.invoke("Brightness  ${(b * 100f).roundToInt()}%")
                } else if (mode == 2) {
                    val v = (startVolume + delta * maxVolume).coerceIn(0f, maxVolume.toFloat())
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, v.roundToInt(), 0)
                    val pct = ((v / maxVolume) * 100f).roundToInt()
                    onHudUpdate?.invoke("Volume  $pct%")
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mode = 0
                tracking = false
                onHudHide?.invoke()
                return true
            }
        }
        return super.onTouchEvent(ev)
    }
}