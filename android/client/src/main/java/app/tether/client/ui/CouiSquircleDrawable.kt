package app.tether.client.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Drawable backed by the exact COUI-Kit G2 superellipse squircle contour
 * (`|x|^p + |y|^p = r^p`, default `p = 2.5f`), matching `com.itos.coui.shape.CouiShape`.
 */
internal class CouiSquircleDrawable(
    color: Int,
    private val radiusPx: Float,
    private val strokeColor: Int? = null,
    private val strokeWidthPx: Float = 0f,
    private val cornerWeight: Float = 2.5f,
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }
    private val strokePaint = strokeColor?.takeIf { strokeWidthPx > 0f }?.let { stroke ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = stroke
            strokeWidth = strokeWidthPx
        }
    }
    private val path = Path()
    private var lastW = -1
    private var lastH = -1

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val w = bounds.width()
        val h = bounds.height()
        if (w == lastW && h == lastH) return
        lastW = w
        lastH = h
        rebuildPath(bounds.left.toFloat(), bounds.top.toFloat(), w.toFloat(), h.toFloat())
    }

    private fun rebuildPath(left: Float, top: Float, width: Float, height: Float) {
        path.reset()
        if (width <= 0f || height <= 0f) return
        val inset = if (strokePaint != null) strokeWidthPx / 2f else 0f
        val l = left + inset
        val t = top + inset
        val w = (width - inset * 2f).coerceAtLeast(0f)
        val h = (height - inset * 2f).coerceAtLeast(0f)
        val r = radiusPx.coerceIn(0f, min(w, h) / 2f)
        if (r <= 0f) {
            path.addRect(l, t, l + w, t + h, Path.Direction.CW)
            return
        }
        val p = cornerWeight.coerceAtLeast(2f).toDouble()
        val diagonal = 0.5.pow(1.0 / p)
        val steps = ceil(sqrt(r * (p - 1.0) * diagonal / (4.0 * 0.05))).toInt().coerceIn(4, 24)
        val xs = FloatArray(steps + 1)
        val ys = FloatArray(steps + 1)
        for (i in 0..steps) {
            val a = diagonal * i / steps
            val b = (1.0 - a.pow(p)).pow(1.0 / p)
            xs[i] = (a * r).toFloat()
            ys[i] = (b * r).toFloat()
        }

        // Top edge start
        path.moveTo(l + r, t)
        path.lineTo(l + w - r, t)
        // Top-right corner
        val cxTr = l + w - r
        val cyTr = t + r
        for (i in 1..steps) path.lineTo(cxTr + xs[i], cyTr - ys[i])
        for (i in steps - 1 downTo 0) path.lineTo(cxTr + ys[i], cyTr - xs[i])
        // Right edge
        path.lineTo(l + w, t + h - r)
        // Bottom-right corner
        val cxBr = l + w - r
        val cyBr = t + h - r
        for (i in 1..steps) path.lineTo(cxBr + ys[i], cyBr + xs[i])
        for (i in steps - 1 downTo 0) path.lineTo(cxBr + xs[i], cyBr + ys[i])
        // Bottom edge
        path.lineTo(l + r, t + h)
        // Bottom-left corner
        val cxBl = l + r
        val cyBl = t + h - r
        for (i in 1..steps) path.lineTo(cxBl - xs[i], cyBl + ys[i])
        for (i in steps - 1 downTo 0) path.lineTo(cxBl - ys[i], cyBl + xs[i])
        // Left edge
        path.lineTo(l, t + r)
        // Top-left corner
        val cxTl = l + r
        val cyTl = t + r
        for (i in 1..steps) path.lineTo(cxTl - ys[i], cyTl - xs[i])
        for (i in steps - 1 downTo 0) path.lineTo(cxTl - xs[i], cyTl - ys[i])
        path.close()
    }

    override fun draw(canvas: Canvas) {
        if (path.isEmpty) return
        canvas.drawPath(path, fillPaint)
        strokePaint?.let { canvas.drawPath(path, it) }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint?.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint?.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
