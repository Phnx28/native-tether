package app.tether.client.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.widget.FrameLayout

/**
 * Pure-View ColorOS 17 / Iris 5-layer progressive edge blur (Iris `ProgressiveBlur.kt`).
 *
 * Uses public `RenderEffect.createBlurEffect` (API 31+) with max sigma `26/3 = 8.67dp`,
 * 5 stepped bands (`maxBlur * k / 5`) masked via `DST_IN` vertical gradients, and a fading
 * tint scrim (`alpha 0.4 -> 0`). Gracefully degrades to the tint gradient below API 31.
 */
class CouiProgressiveBlurView(
    ctx: Context,
    private val tintColor: Int,
    private val topToBottom: Boolean = true,
    private val maxBlurDp: Float = 26f / 3f,
) : FrameLayout(ctx) {

    private val density = resources.displayMetrics.density
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bands: List<BandView>

    init {
        setWillNotDraw(false)
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        bands = if (Build.VERSION.SDK_INT >= 31) {
            (1..LAYERS).map { k ->
                val sigma = (maxBlurDp * density * k / LAYERS).coerceAtLeast(0.5f)
                val fullUntil = 1f - k.toFloat() / LAYERS
                val goneFrom = 1f - (k - 1).toFloat() / LAYERS
                BandView(ctx, fullUntil, goneFrom, topToBottom).apply {
                    setRenderEffect(RenderEffect.createBlurEffect(sigma, sigma, Shader.TileMode.CLAMP))
                }.also { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
            }
        } else {
            emptyList()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val rgb = tintColor and 0x00FFFFFF
        val start = ((0.4f * 255f).toInt() shl 24) or rgb
        val end = rgb
        tintPaint.shader = if (topToBottom) {
            LinearGradient(0f, 0f, 0f, h.toFloat(), start, end, Shader.TileMode.CLAMP)
        } else {
            LinearGradient(0f, h.toFloat(), 0f, 0f, start, end, Shader.TileMode.CLAMP)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (width > 0 && height > 0) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tintPaint)
        }
    }

    override fun onTouchEvent(event: android.view.MotionEvent?): Boolean = false

    private class BandView(
        ctx: Context,
        private val fullUntil: Float,
        private val goneFrom: Float,
        private val topToBottom: Boolean,
    ) : View(ctx) {
        private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }

        init {
            setLayerType(LAYER_TYPE_HARDWARE, null)
            isClickable = false
            isFocusable = false
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w <= 0 || h <= 0) return
            val y0 = if (topToBottom) 0f else h.toFloat()
            val y1 = if (topToBottom) h.toFloat() else 0f
            val opaque = context.getColor(android.R.color.black)
            val clear = context.getColor(android.R.color.transparent)
            maskPaint.shader = LinearGradient(
                0f,
                y0,
                0f,
                y1,
                intArrayOf(opaque, opaque, clear, clear),
                floatArrayOf(0f, fullUntil.coerceIn(0f, 1f), goneFrom.coerceIn(0f, 1f), 1f),
                Shader.TileMode.CLAMP,
            )
        }

        override fun draw(canvas: Canvas) {
            val saved = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
            super.draw(canvas)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), maskPaint)
            canvas.restoreToCount(saved)
        }
    }

    companion object {
        const val LAYERS = 5
    }
}
