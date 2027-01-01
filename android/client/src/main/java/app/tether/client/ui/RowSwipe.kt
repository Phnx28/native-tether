package app.tether.client.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.AdapterView
import kotlin.math.abs

/**
 * Lightweight horizontal swipe-gesture helper for ListView rows.
 * Consumes the row touch stream so non-clickable rows keep receiving moves. Swiping starts only
 * after horizontal drag clearly exceeds vertical drag; un-swiped taps are forwarded to the row or list.
 */
@SuppressLint("ClickableViewAccessibility")
fun View.attachRowSwipe(
    onSwipeRight: (() -> Unit)? = null,
    onSwipeLeft: (() -> Unit)? = null,
) {
    if (onSwipeRight == null && onSwipeLeft == null) return
    val configuration = ViewConfiguration.get(context)
    val slop = configuration.scaledTouchSlop
    val minFlingVelocity = configuration.scaledMinimumFlingVelocity.toFloat()
    val maxFlingVelocity = configuration.scaledMaximumFlingVelocity.toFloat()
    val threshold = (context.resources.displayMetrics.density * 88f)
    var downX = 0f
    var downY = 0f
    var downTranslationX = 0f
    var swiping = false
    var tracker: VelocityTracker? = null

    fun forwardClick(v: View) {
        if (v.performClick()) return
        val list = v.parent as? AdapterView<*> ?: return
        val position = list.getPositionForView(v)
        if (position != AdapterView.INVALID_POSITION) {
            list.performItemClick(v, position, list.getItemIdAtPosition(position))
        }
    }

    setOnTouchListener { v, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.animate().cancel()
                v.cancelLongPress()
                downX = ev.rawX
                downY = ev.rawY
                downTranslationX = v.translationX
                swiping = false
                v.isPressed = true
                tracker?.recycle()
                tracker = VelocityTracker.obtain().apply { addMovement(ev) }
                true
            }
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(ev)
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (!swiping && abs(dx) > slop && abs(dx) > abs(dy) * 1.4f) {
                    swiping = true
                    v.isPressed = false
                    v.cancelLongPress()
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (swiping) {
                    val allowed = (dx > 0 && onSwipeRight != null) || (dx < 0 && onSwipeLeft != null)
                    val dragX = downTranslationX + dx
                    v.translationX = if (allowed) {
                        dragX.coerceIn(-threshold * 1.3f, threshold * 1.3f)
                    } else {
                        downTranslationX + dx * 0.15f
                    }
                }
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracker?.addMovement(ev)
                val dx = ev.rawX - downX
                var velocityX = 0f
                if (swiping && ev.actionMasked == MotionEvent.ACTION_UP) {
                    tracker?.computeCurrentVelocity(1000, maxFlingVelocity)
                    velocityX = tracker?.xVelocity ?: 0f
                }
                tracker?.recycle()
                tracker = null
                v.parent?.requestDisallowInterceptTouchEvent(false)
                v.isPressed = false
                v.cancelLongPress()
                v.animate().translationX(0f).setDuration(140).start()
                val wasSwiping = swiping
                swiping = false
                if (ev.actionMasked == MotionEvent.ACTION_UP) {
                    if (!wasSwiping) {
                        forwardClick(v)
                    } else {
                        val right = onSwipeRight != null &&
                            (dx >= threshold || (velocityX >= minFlingVelocity && dx > 0f))
                        val left = onSwipeLeft != null &&
                            (dx <= -threshold || (velocityX <= -minFlingVelocity && dx < 0f))
                        if (right) {
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            onSwipeRight?.invoke()
                        } else if (left) {
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            onSwipeLeft?.invoke()
                        }
                    }
                }
                true
            }
            else -> false
        }
    }
}
