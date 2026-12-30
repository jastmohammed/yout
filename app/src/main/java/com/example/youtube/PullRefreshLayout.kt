package com.example.youtube

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.abs

class PullRefreshLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var targetWebView: WebView? = null
    var indicatorView: TextView? = null
    var onRefreshTriggered: (() -> Unit)? = null
    var canTrigger: (() -> Boolean)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val triggerPx = 82f * resources.displayMetrics.density
    private val maxPullPx = 128f * resources.displayMetrics.density

    private var downX = 0f
    private var downY = 0f
    private var pulling = false
    private var refreshing = false
    private var currentPull = 0f

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (refreshing || canTrigger?.invoke() == false) return false
        val wv = targetWebView ?: return false

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                pulling = false
                currentPull = 0f
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (ev.pointerCount > 1) return false
                val dy = ev.y - downY
                val dx = ev.x - downX
                if (dy > touchSlop * 2f && dy > abs(dx) * 1.6f && !wv.canScrollVertically(-1)) {
                    val isWatch = wv.url?.contains("/watch") == true
                    if (isWatch && downY < height * 0.36f) return false
                    pulling = true
                    indicatorView?.apply {
                        animate().cancel()
                        visibility = VISIBLE
                        alpha = 0f
                        translationY = -height.toFloat().coerceAtLeast(60f)
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pulling = false
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!pulling) return super.onTouchEvent(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dy = (ev.y - downY).coerceAtLeast(0f)
                currentPull = (dy * 0.48f).coerceAtMost(maxPullPx)
                val ratio = (currentPull / triggerPx).coerceIn(0f, 1f)
                indicatorView?.apply {
                    visibility = VISIBLE
                    alpha = ratio
                    translationY = currentPull * 0.55f
                    text = if (currentPull >= triggerPx) "Release to refresh" else "Pull to refresh"
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pulling = false
                if (ev.actionMasked == MotionEvent.ACTION_UP && currentPull >= triggerPx) {
                    refreshing = true
                    indicatorView?.apply {
                        text = "Refreshing..."
                        animate().translationY(triggerPx * 0.45f).alpha(1f).setDuration(140).start()
                    }
                    onRefreshTriggered?.invoke()
                } else {
                    resetIndicator()
                }
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    fun finishRefreshing() {
        if (!refreshing && indicatorView?.visibility != VISIBLE) return
        refreshing = false
        resetIndicator()
    }

    private fun resetIndicator() {
        indicatorView?.let { ind ->
            ind.animate()
                .translationY(-48f)
                .alpha(0f)
                .setDuration(180)
                .withEndAction {
                    ind.visibility = GONE
                    ind.translationY = 0f
                }
                .start()
        }
    }
}