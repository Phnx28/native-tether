package app.tether.client.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * Lightweight horizontal swipe-gesture helper for ListView rows.
 * Only claims the gesture once horizontal drag clearly exceeds vertical drag, so vertical scrolling
 * and normal taps keep working identically.
 */
@SuppressLint("ClickableViewAccessibility")
fun View.attachRowSwipe(
    onSwipeRight: (() -> Unit)? = null,
    onSwipeLeft: (() -> Unit)? = null,
) {
    if (onSwipeRight == null && onSwipeLeft == null) return
    val slop = ViewConfiguration.get(context).scaledTouchSlop
    val threshold = (context.resources.displayMetrics.density * 88f)
    var downX = 0f
    var downY = 0f
    var swiping = false

    setOnTouchListener { v, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                swiping = false
                false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (!swiping && abs(dx) > slop && abs(dx) > abs(dy) * 1.4f) {
                    swiping = true
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (swiping) {
                    val allowed = (dx > 0 && onSwipeRight != null) || (dx < 0 && onSwipeLeft != null)
                    v.translationX = if (allowed) dx.coerceIn(-threshold * 1.3f, threshold * 1.3f) else dx * 0.15f
                    true
                } else false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!swiping) return@setOnTouchListener false
                val dx = ev.rawX - downX
                v.parent?.requestDisallowInterceptTouchEvent(false)
                v.animate().translationX(0f).setDuration(140).start()
                swiping = false
                if (ev.actionMasked == MotionEvent.ACTION_UP) {
                    if (dx >= threshold && onSwipeRight != null) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        onSwipeRight()
                    } else if (dx <= -threshold && onSwipeLeft != null) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        onSwipeLeft()
                    }
                }
                true
            }
            else -> false
        }
    }
}
