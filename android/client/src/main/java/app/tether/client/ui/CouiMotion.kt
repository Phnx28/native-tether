package app.tether.client.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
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
    private val velocities = WeakHashMap<View, MutableMap<String, Float>>()

    fun cancel(view: View, key: String) {
        running[view]?.remove(key)?.cancel()
        velocities[view]?.remove(key)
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
        initialVelocity: Float = 0f,
    ) {
        val startVelocity = if (running[view]?.containsKey(key) == true) {
            velocities[view]?.get(key) ?: initialVelocity
        } else {
            initialVelocity
        }
        cancel(view, key)
        if (!ValueAnimator.areAnimatorsEnabled() ||
            (abs(to - from) < 0.001f && abs(startVelocity) < 0.02f)
        ) {
            onUpdate(to)
            onEnd?.invoke()
            return
        }
        var value = from
        var velocity = startVelocity
        var lastMs = 0L
        var cancelled = false
        var settled = false
        val c = 2f * spec.dampingRatio * sqrt(spec.stiffness)
        val k = spec.stiffness
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = Long.MAX_VALUE

        fun removeIfCurrent() {
            val animators = running[view] ?: return
            if (animators[key] === anim) {
                animators.remove(key)
                velocities[view]?.remove(key)
            }
        }

        fun settle() {
            if (cancelled || settled) return
            settled = true
            value = to
            velocity = 0f
            removeIfCurrent()
            onUpdate(to)
            onEnd?.invoke()
        }

        anim.addUpdateListener { va ->
            if (cancelled || settled) return@addUpdateListener
            val now = va.currentPlayTime
            val dt = if (lastMs == 0L) 1f / 60f else ((now - lastMs).coerceIn(1L, 32L) / 1000f)
            lastMs = now
            val accel = -k * (value - to) - c * velocity
            velocity += accel * dt
            value += velocity * dt
            if (abs(value - to) < 0.002f && abs(velocity) < 0.02f) {
                settle()
                va.cancel()
            } else {
                velocities.getOrPut(view) { mutableMapOf() }[key] = velocity
                onUpdate(value)
            }
        }
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: android.animation.Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: android.animation.Animator) {
                removeIfCurrent()
                if (!cancelled) settle()
            }
        })
        running.getOrPut(view) { mutableMapOf() }[key] = anim
        velocities.getOrPut(view) { mutableMapOf() }[key] = velocity
        anim.start()
    }

    fun springScale(view: View, target: Float, spec: SpringSpec) {
        spring(view, "scale", view.scaleX, target, spec, onUpdate = {
            view.scaleX = it
            view.scaleY = it
        })
    }

    fun springTranslationY(
        view: View,
        target: Float,
        spec: SpringSpec = SHEET_SOFT,
        onEnd: (() -> Unit)? = null,
        initialVelocity: Float = 0f,
    ) {
        spring(view, "translationY", view.translationY, target, spec, { view.translationY = it }, onEnd, initialVelocity)
    }

    fun springTranslationX(
        view: View,
        target: Float,
        spec: SpringSpec = INDICATOR,
        onEnd: (() -> Unit)? = null,
        initialVelocity: Float = 0f,
    ) {
        spring(view, "translationX", view.translationX, target, spec, { view.translationX = it }, onEnd, initialVelocity)
    }

    /**
     * Attaches Iris press-scale physics without consuming click events.
     * Automatically selects compact vs wide springs when `width / height > 2`.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachIrisPress(view: View, pressedScale: Float = 0.94f) {
        var pressed = false
        view.setOnTouchListener { v, ev ->
            val wide = v.height > 0 && v.width.toFloat() / v.height.toFloat() > 2f
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pressed = true
                    val scale = if (wide) pressedScale.coerceAtLeast(0.96f) else pressedScale
                    springScale(v, scale, if (wide) WIDE_PRESS else COMPACT_PRESS)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (pressed && (ev.x < 0 || ev.y < 0 || ev.x > v.width || ev.y > v.height)) {
                        pressed = false
                        springScale(v, 1f, if (wide) WIDE_RELEASE else COMPACT_RELEASE)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    pressed = false
                    springScale(v, 1f, if (wide) WIDE_RELEASE else COMPACT_RELEASE)
                }
            }
            false
        }
    }

    /**
     * Attaches Iris Liquid Glass press + subtle rubber-band drag translation (ratio `0.05`,
     * max stretch `28dp`, touch-slop dead zone) without consuming clicks.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachIrisGlassDrag(view: View, pressedScale: Float = 0.95f) {
        val density = view.resources.displayMetrics.density
        val maxStretchPx = 28f * density
        val followRatio = 0.05f
        val releaseSpec = SpringSpec(0.35f, 223.80f)
        val touchSlop = ViewConfiguration.get(view.context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var downTranslationX = 0f
        var downTranslationY = 0f
        var dragX: Boolean? = null
        var tracker: VelocityTracker? = null
        view.setOnTouchListener { v, ev ->
            val wide = v.height > 0 && v.width.toFloat() / v.height.toFloat() > 2f
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancel(v, "translationX")
                    cancel(v, "translationY")
                    downX = ev.rawX
                    downY = ev.rawY
                    downTranslationX = v.translationX
                    downTranslationY = v.translationY
                    dragX = null
                    tracker?.recycle()
                    tracker = VelocityTracker.obtain().apply { addMovement(ev) }
                    val scale = if (wide) pressedScale.coerceAtLeast(0.96f) else pressedScale
                    springScale(v, scale, if (wide) WIDE_PRESS else COMPACT_PRESS)
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(ev)
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (dragX == null && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragX = abs(dx) >= abs(dy)
                    }
                    when (dragX) {
                        true -> v.translationX = (downTranslationX + dx * followRatio)
                            .coerceIn(-maxStretchPx, maxStretchPx)
                        false -> v.translationY = (downTranslationY + dy * followRatio)
                            .coerceIn(-maxStretchPx, maxStretchPx)
                        null -> Unit
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    tracker?.addMovement(ev)
                    var vx = 0f
                    var vy = 0f
                    if (ev.actionMasked == MotionEvent.ACTION_UP) {
                        tracker?.computeCurrentVelocity(1000)
                        vx = tracker?.xVelocity ?: 0f
                        vy = tracker?.yVelocity ?: 0f
                    }
                    tracker?.recycle()
                    tracker = null
                    val axis = dragX
                    dragX = null
                    springScale(v, 1f, if (wide) WIDE_RELEASE else COMPACT_RELEASE)
                    springTranslationX(
                        v,
                        0f,
                        releaseSpec,
                        initialVelocity = if (axis == false) 0f else vx * followRatio,
                    )
                    springTranslationY(
                        v,
                        0f,
                        releaseSpec,
                        initialVelocity = if (axis == true) 0f else vy * followRatio,
                    )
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
