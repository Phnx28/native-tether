package app.tether.client.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.tether.client.R
import kotlin.math.abs
import kotlin.math.pow

/**
 * Shared ColorOS 17 (COUI 17) design primitives & custom specular glass drawables,
 * calibrated against live Oppo Find X9 Pro Phone / Contacts / Messages captures.
 */
internal object Coui {
    const val CARD_RADIUS = 20
    const val SHEET_RADIUS = 32
    const val PILL_RADIUS = 28
    const val COMPOSE_RADIUS = 24
    const val COMPOSE_HEIGHT = 50
    const val SEARCH_HEIGHT = 46
    const val NAV_HEIGHT = 60
    const val NAV_MARGIN_H = 18
    const val NAV_MARGIN_B = 10
    const val HEADER_BTN_SIZE = 42
    const val DIAL_KEY_HEIGHT = 58
    const val CALL_END_SIZE = 70
    const val CALL_CONTROL_SIZE = 64
    const val CALL_AVATAR_SIZE = 90
    const val CALL_LOG_HEIGHT = 72
    const val CONTACT_ROW_HEIGHT = 62
    const val CONV_ROW_HEIGHT = 76
}

/**
 * One colour layer of a ColorOS 17 glass material, blended onto the blurred backdrop with [blendMode].
 * Recipe constants ported from Iris UI Kit (Apache-2.0, Markus-Q/ColorOS-17-Jetpack-Compose),
 * measured on ColorOS 17.0.1 / Android 17.
 */
internal data class GlassLayer(val color: Int, val blendMode: BlendMode)

/**
 * Pure-View ColorOS 17 glass recipe: Gaussian blur ([blurDp], converted from 480 dpi px where 3 px = 1 dp)
 * followed by hue-preserving BlendModeColorFilter layers (Overlay / ColorDodge / Luminosity / SrcOver).
 */
internal data class GlassMaterial(
    val blurDp: Float,
    val layers: List<GlassLayer>,
    val sampleOutside: Boolean = false,
) {
    /** Exact composited fallback colour over an opaque [background] for API < 31 / cold first frame. */
    fun over(background: Int): Int {
        var r = Color.red(background) / 255f
        var g = Color.green(background) / 255f
        var b = Color.blue(background) / 255f
        for (layer in layers) {
            val out = blendRgb(layer.color, layer.blendMode, r, g, b)
            r = out[0]; g = out[1]; b = out[2]
        }
        return Color.rgb(
            (r.coerceIn(0f, 1f) * 255f).toInt(),
            (g.coerceIn(0f, 1f) * 255f).toInt(),
            (b.coerceIn(0f, 1f) * 255f).toInt(),
        )
    }

    /** Builds the public Android 12+ RenderEffect chain (returns null on API < 31 or Robolectric). */
    fun buildRenderEffect(density: Float, snapshotScale: Float = 1f): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return runCatching {
            val sigma = (blurDp * density * snapshotScale).coerceAtLeast(0.5f)
            var effect: RenderEffect = RenderEffect.createBlurEffect(sigma, sigma, Shader.TileMode.MIRROR)
            for (layer in layers) {
                val cf = RenderEffect.createColorFilterEffect(BlendModeColorFilter(layer.color, layer.blendMode))
                effect = RenderEffect.createChainEffect(cf, effect)
            }
            effect
        }.getOrNull()
    }
}

private fun blendRgb(src: Int, mode: BlendMode, dr: Float, dg: Float, db: Float): FloatArray {
    val a = Color.alpha(src) / 255f
    val s = floatArrayOf(Color.red(src) / 255f, Color.green(src) / 255f, Color.blue(src) / 255f)
    val d = floatArrayOf(dr, dg, db)
    val x = FloatArray(3)
    when (mode) {
        BlendMode.OVERLAY -> for (i in 0..2) x[i] = if (d[i] < 0.5f) 2f * s[i] * d[i] else 1f - 2f * (1f - s[i]) * (1f - d[i])
        BlendMode.COLOR_DODGE -> for (i in 0..2) x[i] = if (d[i] <= 0f) 0f else if (s[i] >= 1f) 1f else minOf(1f, d[i] / (1f - s[i]))
        BlendMode.LUMINOSITY -> {
            val sl = 0.3f * s[0] + 0.59f * s[1] + 0.11f * s[2]
            val dl = 0.3f * d[0] + 0.59f * d[1] + 0.11f * d[2]
            val c = floatArrayOf(d[0] + sl - dl, d[1] + sl - dl, d[2] + sl - dl)
            val mn = minOf(c[0], c[1], c[2])
            val mx = maxOf(c[0], c[1], c[2])
            for (i in 0..2) {
                x[i] = when {
                    mn < 0f -> sl + (c[i] - sl) * sl / (sl - mn)
                    mx > 1f -> sl + (c[i] - sl) * (1f - sl) / (mx - sl)
                    else -> c[i]
                }
            }
        }
        else -> for (i in 0..2) x[i] = s[i]
    }
    return floatArrayOf(
        d[0] * (1f - a) + x[0] * a,
        d[1] * (1f - a) + x[1] * a,
        d[2] * (1f - a) + x[2] * a,
    )
}

/** Measured ColorOS 17 glass material catalog (Iris UI Kit, Apache-2.0). */
internal object GlassMaterials {
    private fun px480(v: Float): Float = v / 3f

    /** Floating bottom navigation pill: keeps the hue of scrolling photos and rows beneath it. */
    fun bottomBar(dark: Boolean) = if (dark) {
        GlassMaterial(px480(25f), listOf(GlassLayer(0x80666666.toInt(), BlendMode.OVERLAY), GlassLayer(0xB3262626.toInt(), BlendMode.LUMINOSITY)))
    } else {
        GlassMaterial(px480(25f), listOf(GlassLayer(0xB3666666.toInt(), BlendMode.COLOR_DODGE), GlassLayer(0x99F5F5F5.toInt(), BlendMode.LUMINOSITY)))
    }

    /** Toolbar circular buttons and top controls. */
    fun topBar(dark: Boolean, blur: Boolean = true) = if (dark) {
        GlassMaterial(if (blur) px480(20f) else 0f, listOf(GlassLayer(0xCC262626.toInt(), BlendMode.SRC_OVER), GlassLayer(0xB37F7F7F.toInt(), BlendMode.OVERLAY)))
    } else {
        GlassMaterial(if (blur) px480(20f) else 0f, listOf(GlassLayer(0x66333333.toInt(), BlendMode.COLOR_DODGE), GlassLayer(0x99F5F5F5.toInt(), BlendMode.LUMINOSITY)))
    }

    /** Segmented top pill toggle ("All | Missed"). */
    fun segmentButton(dark: Boolean) = if (dark) {
        GlassMaterial(px480(25f), listOf(GlassLayer(0x7F7F7F7F.toInt(), BlendMode.OVERLAY), GlassLayer(0x99262626.toInt(), BlendMode.LUMINOSITY)))
    } else {
        GlassMaterial(px480(25f), listOf(GlassLayer(0x7F333333.toInt(), BlendMode.COLOR_DODGE), GlassLayer(0x99EFEFEF.toInt(), BlendMode.LUMINOSITY)))
    }

    /** Dialpad bottom sheet (system blur radius 400 — strongest glass blur in ColorOS 17). */
    fun bottomSheet(dark: Boolean) = if (dark) {
        GlassMaterial(px480(400f / 6f), listOf(GlassLayer(0xA4515151.toInt(), BlendMode.SRC_OVER), GlassLayer(0xB30F0F0F.toInt(), BlendMode.OVERLAY)), sampleOutside = true)
    } else {
        GlassMaterial(px480(400f / 6f), listOf(GlassLayer(0xDCC8C8C8.toInt(), BlendMode.SRC_OVER), GlassLayer(0x376E6E6E.toInt(), BlendMode.COLOR_DODGE)), sampleOutside = true)
    }
}

/**
 * Multi-layer soft ColorOS 17 inner rim light (ported from Iris UI Kit's ButtonRim.kt, Apache-2.0):
 * four concentric clipped strokes that glow softly along the top and bottom arcs and vanish at
 * the sides — avoiding the harsh uniform 1px wireframe look.
 */
class CouiRimDrawable(
    private val cornerRadiiPx: FloatArray,
    private val fillColor: Int = Color.TRANSPARENT,
    private val fillColors: IntArray? = null,
    private val topStrength: Float = 0.17f,
    private val bottomStrength: Float = 0.28f,
    private val rimReachPx: Float = 36f,
    private val layerStepPx: Float = 3f,
    private val oval: Boolean = false,
    private val rimColor: Int = Color.WHITE,
    private val hairlineStrokePx: Float = 0f,
    private val hairlineColors: IntArray? = null,
) : Drawable() {
    private val layers = 4
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaints = List(layers) { i ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (i + 1) * layerStepPx
        }
    }
    private val hairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = hairlineStrokePx
    }
    private val path = Path()
    private val rect = RectF()
    private var lastW = -1
    private var lastH = -1

    private fun share(peak: Float): Int =
        ((1f - (1f - peak.coerceIn(0f, 0.99f)).pow(1f / layers)) * 255f).toInt().coerceIn(0, 255)

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width()
        val h = b.height()
        if (w <= 0 || h <= 0) return
        if (w != lastW || h != lastH) {
            lastW = w
            lastH = h
            rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
            path.reset()
            if (oval) path.addOval(rect, Path.Direction.CW)
            else path.addRoundRect(rect, cornerRadiiPx, Path.Direction.CW)
            if (fillColors != null) {
                fillPaint.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, fillColors, null, Shader.TileMode.CLAMP)
            } else {
                fillPaint.shader = null
                fillPaint.color = fillColor
            }
            val reach = (rimReachPx / h.toFloat()).coerceIn(0.05f, 0.5f)
            val topA = share(topStrength)
            val botA = share(bottomStrength)
            val topFull = withAlpha(rimColor, topA)
            val topMid = withAlpha(rimColor, (topA * 0.45f).toInt())
            val botFull = withAlpha(rimColor, botA)
            val botMid = withAlpha(rimColor, (botA * 0.45f).toInt())
            val clear = withAlpha(rimColor, 0)
            val rimShader = LinearGradient(
                0f, rect.top, 0f, rect.bottom,
                intArrayOf(topFull, topMid, clear, clear, botMid, botFull),
                floatArrayOf(0f, reach * 0.4f, reach, 1f - reach, 1f - reach * 0.4f, 1f),
                Shader.TileMode.CLAMP,
            )
            strokePaints.forEach { it.shader = rimShader }
            if (hairlineStrokePx > 0f && hairlineColors != null) {
                hairlinePaint.shader = LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    hairlineColors,
                    floatArrayOf(0f, 0.25f, 0.72f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
        }
        val saved = canvas.save()
        canvas.clipPath(path)
        if (fillColors != null || Color.alpha(fillColor) > 0) canvas.drawPath(path, fillPaint)
        if (topStrength > 0f || bottomStrength > 0f) strokePaints.forEach { canvas.drawPath(path, it) }
        if (hairlineStrokePx > 0f && hairlineColors != null) canvas.drawPath(path, hairlinePaint)
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaints.forEach { it.alpha = alpha }
        hairlinePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaints.forEach { it.colorFilter = colorFilter }
        hairlinePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Drawable")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Authentic ColorOS 17 directional glass drawable: vertical translucent gradient fill
 * plus a luminous top-heavy specular rim gradient stroke.
 */
class GlassDrawable(
    private val fillColors: IntArray,
    private val cornerRadiiPx: FloatArray,
    private val rimColors: IntArray,
    private val rimPositions: FloatArray = floatArrayOf(0f, 0.25f, 0.72f, 1f),
    private val strokePx: Float = 2f,
    private val oval: Boolean = false,
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
    }
    private val path = Path()
    private val rect = RectF()
    private var lastW = -1
    private var lastH = -1

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width()
        val h = b.height()
        if (w <= 0 || h <= 0) return
        val half = strokePx / 2f
        rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half)
        if (w != lastW || h != lastH) {
            lastW = w
            lastH = h
            fillPaint.shader = LinearGradient(
                0f, rect.top, 0f, rect.bottom,
                fillColors, null, Shader.TileMode.CLAMP,
            )
            strokePaint.shader = LinearGradient(
                0f, rect.top, 0f, rect.bottom,
                rimColors, rimPositions, Shader.TileMode.CLAMP,
            )
            path.reset()
            if (oval) path.addOval(rect, Path.Direction.CW)
            else path.addRoundRect(rect, cornerRadiiPx, Path.Direction.CW)
        }
        canvas.drawPath(path, fillPaint)
        if (strokePx > 0f) canvas.drawPath(path, strokePaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Drawable")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private fun uniformRadii(r: Float) = floatArrayOf(r, r, r, r, r, r, r, r)
private fun topRadii(r: Float) = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)

/** Real ColorOS 17 night/day detection from resources. */
internal fun Context.isNightMode(): Boolean = !resources.getBoolean(R.bool.light_bars)

/** Oppo's muted pastel avatar circle colors sampled from ColorOS 17 Phone & Contacts. */
private val OPPO_PASTEL_AVATARS = intArrayOf(
    0xFF4A90D9.toInt(), // soft sky blue (Amir Rahimi)
    0xFFC97A63.toInt(), // soft terracotta (Ahmad Mahdavi)
    0xFF8C8FE6.toInt(), // soft periwinkle (Mohammad Kordi)
    0xFFC99758.toInt(), // soft amber (Ali Rasoulabadi)
    0xFF56A87E.toInt(), // soft sage green
    0xFF8A75C9.toInt(), // soft lavender
    0xFF5FA3A8.toInt(), // soft teal
    0xFFC47B9A.toInt(), // soft rose
)

fun couiPastelAvatarColor(name: String): Int =
    OPPO_PASTEL_AVATARS[abs(name.hashCode()) % OPPO_PASTEL_AVATARS.size]

/**
 * Transparent rim-only overlay drawn over the live bottomSheet RenderEffect backdrop
 * (calibrated to Iris UI Kit's GlassDefaults.bottomSheet: soft top arc light, zero harsh border).
 */
fun Context.couiGlassSheetDrawable(radiusDp: Int = Coui.SHEET_RADIUS): Drawable {
    val r = dp(radiusDp).toFloat()
    val d = resources.displayMetrics.density
    val dark = isNightMode()
    return CouiRimDrawable(
        cornerRadiiPx = topRadii(r),
        fillColor = Color.TRANSPARENT,
        topStrength = if (dark) 0.14f else 0.34f,
        bottomStrength = 0f,
        rimReachPx = 14f * d,
        layerStepPx = 1.1f * d,
        hairlineStrokePx = 0.7f * d,
        hairlineColors = if (dark) {
            intArrayOf(0x28FFFFFF, 0x0AFFFFFF, 0x00FFFFFF, 0x00FFFFFF)
        } else {
            intArrayOf(0x66FFFFFF, 0x18000000, 0x00000000, 0x00000000)
        },
    )
}

/**
 * Transparent rim-only overlay drawn over the live bottomBar RenderEffect backdrop
 * (calibrated to Iris UI Kit's GlassDefaults.bottomBar: faint top light, stronger bottom bounce light).
 */
fun Context.couiGlassNavDrawable(radiusDp: Int = Coui.NAV_HEIGHT / 2): Drawable {
    val r = dp(radiusDp).toFloat()
    val d = resources.displayMetrics.density
    val dark = isNightMode()
    return CouiRimDrawable(
        cornerRadiiPx = uniformRadii(r),
        fillColor = Color.TRANSPARENT,
        topStrength = if (dark) 0.08f else 0.26f,
        bottomStrength = if (dark) 0.16f else 0.34f,
        rimReachPx = 13.3f * d,
        layerStepPx = 1.2f * d,
        hairlineStrokePx = 0.7f * d,
        hairlineColors = if (dark) {
            intArrayOf(0x26FFFFFF, 0x0CFFFFFF, 0x0CFFFFFF, 0x2EFFFFFF)
        } else {
            intArrayOf(0x70FFFFFF, 0x14000000, 0x14000000, 0x33FFFFFF)
        },
    )
}

/** Circular glass header button / pill drawable calibrated to Iris topBar / segmentButton with soft ButtonRim. */
fun Context.couiGlassPillDrawable(radiusDp: Int = 22, oval: Boolean = false, bright: Boolean = false): Drawable {
    val r = dp(radiusDp).toFloat()
    val d = resources.displayMetrics.density
    val dark = isNightMode()
    val bg = col(R.color.background)
    val base = if (bright) {
        if (dark) 0xCC3C3C40.toInt() else 0xF2FFFFFF.toInt()
    } else {
        GlassMaterials.topBar(dark).over(bg)
    }
    val fill = if (bright) {
        if (dark) intArrayOf(0xCC444449.toInt(), 0xB8323236.toInt())
        else intArrayOf(0xF5FFFFFF.toInt(), 0xE6F2F3F5.toInt())
    } else {
        val alpha = if (dark) 0xCC else 0xE0
        val topTint = Color.argb(alpha, (Color.red(base) + 14).coerceAtMost(255), (Color.green(base) + 14).coerceAtMost(255), (Color.blue(base) + 14).coerceAtMost(255))
        val botTint = Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base))
        intArrayOf(topTint, botTint)
    }
    return CouiRimDrawable(
        cornerRadiiPx = uniformRadii(r),
        fillColors = fill,
        topStrength = if (dark) 0.11f else 0.30f,
        bottomStrength = if (dark) 0.18f else 0.36f,
        rimReachPx = 12f * d,
        layerStepPx = 1.0f * d,
        oval = oval,
        hairlineStrokePx = 0.65f * d,
        hairlineColors = if (dark) {
            intArrayOf(0x22FFFFFF, 0x08FFFFFF, 0x08FFFFFF, 0x1EFFFFFF)
        } else {
            intArrayOf(0x66FFFFFF, 0x10000000, 0x10000000, 0x22000000)
        },
    )
}

/** Glossy Oppo Phone green Call pill with vertical depth & soft inner top/bottom light. */
fun Context.couiGreenCallDrawable(radiusDp: Int = 29): Drawable {
    val r = dp(radiusDp).toFloat()
    val d = resources.displayMetrics.density
    return CouiRimDrawable(
        cornerRadiiPx = uniformRadii(r),
        fillColors = intArrayOf(0xFF39E24D.toInt(), 0xFF21C834.toInt(), 0xFF16B228.toInt()),
        topStrength = 0.28f,
        bottomStrength = 0.16f,
        rimReachPx = 14f * d,
        layerStepPx = 1.1f * d,
        hairlineStrokePx = 0.7f * d,
        hairlineColors = intArrayOf(0x50FFFFFF, 0x16FFFFFF, 0x08FFFFFF, 0x20FFFFFF),
    )
}

/** Oppo's extracted tabular number typeface, falling back gracefully on older runtimes/Robolectric. */
fun Context.couiNumberFont(medium: Boolean = false): Typeface {
    val resId = if (medium) R.font.oplus_sans_number_medium else R.font.oplus_sans_number_regular
    return runCatching { resources.getFont(resId) }.getOrNull()
        ?: if (medium) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
}

/** Rounded COUI card drawable with subtle hairline border matching ColorOS 17 surfaces. */
fun Context.couiSurface(colorId: Int, radiusDp: Int = Coui.CARD_RADIUS, strokeId: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(col(colorId))
        cornerRadius = dp(radiusDp).toFloat()
        strokeId?.let { setStroke(1, col(it)) }
    }

/** Circular glass action button matching ColorOS 17 Phone/Contacts/Messages top-right icons. */
fun Context.couiCircleIcon(
    iconId: Int,
    description: String,
    tintId: Int = R.color.text,
    @Suppress("UNUSED_PARAMETER") bgId: Int = R.color.pill_bg,
    sizeDp: Int = Coui.HEADER_BTN_SIZE,
    iconSizeDp: Int = 20,
    onClick: () -> Unit,
): ButtonFrame = ButtonFrame(this).apply {
    val mask = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
    val fill = couiGlassPillDrawable(sizeDp / 2, oval = true)
    background = RippleDrawable(rippleColor(tintId), fill, mask)
    addView(ImageView(context).apply {
        setImageDrawable(icon(iconId, tintId, iconSizeDp))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, FrameLayout.LayoutParams(dp(iconSizeDp), dp(iconSizeDp), Gravity.CENTER))
    contentDescription = description
    isClickable = true
    isFocusable = true
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply { marginStart = dp(10) }
    setOnClickListener { onClick() }
}

/** ColorOS 17 segmented top glass pill switcher (e.g. Oppo Phone's "All | Missed"). */
fun Context.couiSegmented(
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    setPadding(dp(3), dp(3), dp(3), dp(3))
    background = couiGlassPillDrawable(22)
    for ((key, title) in options) {
        val active = key == selected
        addView(ButtonView(context).apply {
            text = title
            textSize = 14f
            maxLines = 1
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSelected = active
            setTypeface(typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(col(if (active) R.color.text else R.color.muted))
            setPadding(dp(16), dp(6), dp(16), dp(6))
            minHeight = dp(36)
            minimumHeight = dp(36)
            background = if (active) {
                couiGlassPillDrawable(18, bright = true)
            } else {
                RippleDrawable(
                    rippleColor(R.color.text),
                    null,
                    GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(Color.WHITE) },
                )
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { onSelect(key) }
        }, LinearLayout.LayoutParams(-2, dp(36)))
    }
}

/**
 * Pill-shaped ColorOS 17 glass dialpad key: vertical sheen, luminous top rim stroke,
 * tabular OplusSans digit, spaced subtitle, and bounded tactile ripple.
 */
fun Context.couiDialKey(
    digit: String,
    letters: String?,
    heightDp: Int = Coui.DIAL_KEY_HEIGHT,
    translucent: Boolean = false,
    onLong: (() -> Unit)? = null,
    onClick: () -> Unit,
): ButtonFrame = ButtonFrame(this).apply {
    val fgColor = if (translucent) Color.WHITE else col(R.color.text)
    val subColor = if (translucent) Color.argb(0x99, 0xFF, 0xFF, 0xFF) else col(R.color.muted)
    val radius = dp(heightDp / 2).toFloat()
    val d = resources.displayMetrics.density
    val dark = translucent || isNightMode()
    val fill = CouiRimDrawable(
        cornerRadiiPx = uniformRadii(radius),
        fillColors = if (dark) {
            intArrayOf(0x2CFFFFFF, 0x18FFFFFF)
        } else {
            intArrayOf(0xE6FFFFFF.toInt(), 0xD2EFEFF2.toInt())
        },
        topStrength = if (dark) 0.09f else 0.30f,
        bottomStrength = if (dark) 0.15f else 0.36f,
        rimReachPx = 14f * d,
        layerStepPx = 1.1f * d,
        hairlineStrokePx = 0.6f * d,
        hairlineColors = if (dark) {
            intArrayOf(0x22FFFFFF, 0x07FFFFFF, 0x07FFFFFF, 0x1AFFFFFF)
        } else {
            intArrayOf(0x66FFFFFF, 0x10000000, 0x0A000000, 0x1A000000)
        },
    )
    val mask = GradientDrawable().apply { cornerRadius = radius; setColor(Color.WHITE) }
    val rippleTint = ColorStateList.valueOf(fgColor).withAlpha(0x30)
    background = RippleDrawable(rippleTint, fill, mask)
    val inner = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        addView(TextView(context).apply {
            text = digit
            textSize = if (letters == null || letters.isEmpty()) 28f else 26f
            typeface = couiNumberFont(medium = false)
            setTextColor(fgColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            includeFontPadding = false
        })
        if (!letters.isNullOrEmpty()) {
            addView(TextView(context).apply {
                text = letters
                textSize = 10f
                letterSpacing = 0.14f
                setTextColor(subColor)
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                includeFontPadding = false
            })
        }
    }
    addView(inner, FrameLayout.LayoutParams(-1, -1))
    contentDescription = if (letters.isNullOrEmpty()) digit else "$digit, $letters"
    isClickable = true
    isFocusable = true
    setOnClickListener {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        onClick()
    }
    onLong?.let { l ->
        setOnLongClickListener {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            l()
            true
        }
    }
}

/**
 * Right-side A–Z fast index rail modeled after ColorOS 17's COUITouchSearchView.
 */
fun Context.couiAzRail(
    letters: List<String>,
    bubble: TextView,
    onPick: (String) -> Unit,
): LinearLayout {
    val rail = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(2), dp(2), dp(2), dp(2))
    }
    val items = if (letters.isEmpty()) emptyList() else letters
    for (ch in items) {
        rail.addView(TextView(this).apply {
            text = ch
            textSize = if (items.size > 20) 9f else 10f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(col(R.color.muted))
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            includeFontPadding = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(18), 0, 1f))
    }
    val hide = Runnable { bubble.animate().alpha(0f).setDuration(180).withEndAction { bubble.visibility = View.GONE }.start() }
    var last = ""
    rail.setOnTouchListener { v, e ->
        if (items.isEmpty()) return@setOnTouchListener false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val frac = (e.y / v.height.coerceAtLeast(1)).coerceIn(0f, 0.9999f)
                val ch = items[(frac * items.size).toInt().coerceIn(0, items.lastIndex)]
                if (ch != last) {
                    last = ch
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    bubble.removeCallbacks(hide)
                    bubble.text = ch
                    bubble.visibility = View.VISIBLE
                    bubble.alpha = 1f
                    onPick(ch)
                }
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                last = ""
                bubble.removeCallbacks(hide)
                bubble.postDelayed(hide, 350)
                true
            }
            else -> false
        }
    }
    return rail
}

/** Floating circular letter preview shown in the center of the screen while scrubbing the A–Z rail. */
fun Context.couiAzBubble(): TextView = TextView(this).apply {
    textSize = 34f
    typeface = couiNumberFont(medium = true)
    setTextColor(col(R.color.on_accent))
    gravity = Gravity.CENTER
    textAlignment = View.TEXT_ALIGNMENT_CENTER
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(col(R.color.accent))
    }
    elevation = dp(10).toFloat()
    visibility = View.GONE
    alpha = 0f
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

/** ColorOS 17 InCallUI atmospheric background: pure OLED ground with a subtle tinted radial glow. */
fun Context.couiIncallBackground(ringing: Boolean = false, ended: Boolean = false): GradientDrawable {
    val glow = when {
        ended -> Color.argb(0x2E, 0xEB, 0x3B, 0x2F)
        ringing -> Color.argb(0x36, 0x00, 0xBD, 0x13)
        else -> Color.argb(0x26, 0x1A, 0x8C, 0xFF)
    }
    return GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(glow, col(R.color.incall_bg), col(R.color.incall_bg)),
    )
}

/** ColorOS 17 InCallUI circular control button (exact Phone_17.9.0.apk enabled/disabled colors). */
fun Context.couiIncallAction(
    iconId: Int,
    text: String,
    checked: Boolean? = null,
    solidColorId: Int? = null,
    sizeDp: Int = Coui.CALL_CONTROL_SIZE,
    onClick: () -> Unit,
): LinearLayout {
    val fill = when {
        solidColorId != null -> col(solidColorId)
        checked == true -> col(R.color.incall_btn_on)
        else -> col(R.color.incall_btn_off)
    }
    val fgColor = when {
        solidColorId != null -> Color.WHITE
        checked == true -> col(R.color.incall_btn_on_icon)
        else -> Color.WHITE
    }
    val circle = ButtonFrame(this).apply {
        val fillShape = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill) }
        val mask = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
        background = RippleDrawable(ColorStateList.valueOf(fgColor).withAlpha(0x33), fillShape, mask)
        addView(ImageView(context).apply {
            setImageDrawable(getDrawable(iconId)?.mutate()?.apply { setTint(fgColor) })
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
        contentDescription = text
        isClickable = true
        isFocusable = true
        if (checked != null) isSelected = checked
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }
    return LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        isClickable = true
        setOnClickListener { circle.performClick() }
        addView(circle, LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)))
        addView(TextView(context).apply {
            this.text = text
            textSize = 12f
            setTextColor(Color.argb(0xCC, 0xFF, 0xFF, 0xFF))
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            maxLines = 2
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(7) })
    }
}
