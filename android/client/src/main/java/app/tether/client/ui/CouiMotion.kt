package app.tether.client.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Pure-View ColorOS 17 / Iris motion physics and haptic helpers (zero Compose, zero extra deps).
 *
 * Spring constants match Iris `TouchMotion.kt` and `IrisMotion.kt` exactly:
 * - Compact press/release: bounce 0/0.6, 250/500 ms -> (1.0, 631.65) / (0.4, 157.91)
 * - Wide press/release (aspect > 2): bounce 0/0.5, 300/500 ms -> (1.0, 438.65) / (0.5, 157.91)
 * - Generic press: (0.58, 650)
 * - Sheet soft: (0.86, 380)
 * - Indicator: (0.72, 520)
 */
object CouiMotion {
    data class SpringSpec(val dampingRatio: Float, val stiffness: Float)

    val COMPACT_PRESS = SpringSpec(1.0f, 631.65f)
    val COMPACT_RELEASE = SpringSpec(0.4f, 157.91f)
    val WIDE_PRESS = SpringSpec(1.0f, 438.65f)
    val WIDE_RELEASE = SpringSpec(0.5f, 157.91f)
    val GENERIC_PRESS = SpringSpec(0.58f, 650f)
    val SHEET_SOFT = SpringSpec(0.86f, 380f)
    val INDICATOR = SpringSpec(0.72f, 520f)

    private val running = WeakHashMap<View, MutableMap<String, ValueAnimator>>()

    fun cancel(view: View, key: String) {
        running[view]?.remove(key)?.cancel()
    }

    /** Springs an arbitrary float property on [view] using semi-implicit Euler integration. */
    fun spring(
        view: View,
        key: String,
        from: Float,
        to: Float,
        spec: SpringSpec,
        onUpdate: (Float) -> Unit,
        onEnd: (() -> Unit)? = null,
    ) {
        cancel(view, key)
        if (!ValueAnimator.areAnimatorsEnabled() || abs(to - from) < 0.001f) {
            onUpdate(to)
            onEnd?.invoke()
            return
        }
        var value = from
        var velocity = 0f
        var lastMs = 0L
        val c = 2f * spec.dampingRatio * sqrt(spec.stiffness)
        val k = spec.stiffness

        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1_200L
            addUpdateListener { va ->
                val now = va.currentPlayTime
                val dt = if (lastMs == 0L) 1f / 60f else ((now - lastMs).coerceIn(1L, 32L) / 1000f)
                lastMs = now
                val accel = -k * (value - to) - c * velocity
                velocity += accel * dt
                value += velocity * dt
                if (abs(value - to) < 0.002f && abs(velocity) < 0.02f) {
                    value = to
                    onUpdate(to)
                    running[view]?.remove(key)
                    va.cancel()
                    onEnd?.invoke()
                } else {
                    onUpdate(value)
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    running[view]?.remove(key)
                }
            })
        }
        running.getOrPut(view) { mutableMapOf() }[key] = anim
        anim.start()
    }

    fun springScale(view: View, target: Float, spec: SpringSpec) {
        spring(view, "scaleX", view.scaleX, target, spec, { view.scaleX = it })
        spring(view, "scaleY", view.scaleY, target, spec, { view.scaleY = it })
    }

    fun springTranslationY(view: View, target: Float, spec: SpringSpec = SHEET_SOFT, onEnd: (() -> Unit)? = null) {
        spring(view, "translationY", view.translationY, target, spec, { view.translationY = it }, onEnd)
    }

    fun springTranslationX(view: View, target: Float, spec: SpringSpec = INDICATOR, onEnd: (() -> Unit)? = null) {
        spring(view, "translationX", view.translationX, target, spec, { view.translationX = it }, onEnd)
    }

    /**
     * Attaches Iris press-scale physics without consuming click events.
     * Automatically selects compact vs wide springs when `width / height > 2`.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachIrisPress(view: View, pressedScale: Float = 0.94f) {
        view.setOnTouchListener { v, ev ->
            val wide = v.height > 0 && v.width.toFloat() / v.height.toFloat() > 2f
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val scale = if (wide) pressedScale.coerceAtLeast(0.96f) else pressedScale
                    springScale(v, scale, if (wide) WIDE_PRESS else COMPACT_PRESS)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    springScale(v, 1f, if (wide) WIDE_RELEASE else COMPACT_RELEASE)
                }
            }
            false
        }
    }

    /**
     * Attaches Iris Liquid Glass press + subtle rubber-band drag translation (ratio `0.05`,
     * max stretch `28dp`, dead zone `5px`) without consuming clicks.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachIrisGlassDrag(view: View, pressedScale: Float = 0.95f) {
        val density = view.resources.displayMetrics.density
        val maxStretchPx = 28f * density
        val followSpec = SpringSpec(0.85f, 1754.60f)
        val releaseSpec = SpringSpec(0.35f, 223.80f)
        var downX = 0f
        var downY = 0f
        view.setOnTouchListener { v, ev ->
            val wide = v.height > 0 && v.width.toFloat() / v.height.toFloat() > 2f
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    val scale = if (wide) pressedScale.coerceAtLeast(0.96f) else pressedScale
                    springScale(v, scale, if (wide) WIDE_PRESS else COMPACT_PRESS)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dx) > 5f || abs(dy) > 5f) {
                        val tx = (dx * 0.05f).coerceIn(-maxStretchPx, maxStretchPx)
                        val ty = (dy * 0.05f).coerceIn(-maxStretchPx, maxStretchPx)
                        springTranslationX(v, tx, followSpec)
                        springTranslationY(v, ty, followSpec)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    springScale(v, 1f, if (wide) WIDE_RELEASE else COMPACT_RELEASE)
                    springTranslationX(v, 0f, releaseSpec)
                    springTranslationY(v, 0f, releaseSpec)
                }
            }
            false
        }
    }
}

/** ColorOS-aware haptic feedback matching Iris `Haptics.kt` with clean Android API fallbacks. */
object CouiHaptics {
    private const val OPLUS_GRANULAR_SHORT_VIBRATE = 302
    private const val OPLUS_EDGE_LIST_VIBRATE = 307

    private val isOplusDevice: Boolean by lazy {
        val m = Build.MANUFACTURER.orEmpty().lowercase()
        m.contains("oppo") || m.contains("oneplus") || m.contains("realme")
    }

    fun toggle(view: View, on: Boolean) {
        val code = when {
            isOplusDevice -> OPLUS_GRANULAR_SHORT_VIBRATE
            Build.VERSION.SDK_INT >= 34 -> if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
            else -> HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(code)
    }

    fun confirm(view: View) {
        val code = if (isOplusDevice) OPLUS_GRANULAR_SHORT_VIBRATE else HapticFeedbackConstants.KEYBOARD_TAP
        view.performHapticFeedback(code)
    }

    fun tick(view: View) {
        val code = when {
            isOplusDevice -> OPLUS_EDGE_LIST_VIBRATE
            Build.VERSION.SDK_INT >= 34 -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            else -> HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(code)
    }
}
