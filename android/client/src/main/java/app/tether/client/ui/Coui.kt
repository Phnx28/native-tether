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
    const val DIALOG_RADIUS = 18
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
    const val CONV_ROW_HEIGHT = 80
    const val CONV_AVATAR_SIZE = 36
    const val CONV_ROW_INSET = 8
    const val CONV_ROW_RADIUS = 12
    const val CONV_NAME_TEXT_SP = 16f
    const val CONV_SECONDARY_TEXT_SP = 14f
    const val MESSAGE_LIST_TOP_PADDING = 8
    const val MESSAGE_LIST_BOTTOM_PADDING = 70
    const val BUBBLE_SNAP_DP = 10
    const val BUBBLE_PAD_V_DP = 12
    const val BUBBLE_PAD_H_DP = 16
    const val BUBBLE_MAX_HEIGHT_DP = 441
    const val ANIM_SHEET_MS = 150L
    const val ANIM_DIALOG_ENTER_MS = 250L
    const val ANIM_DIALOG_EXIT_MS = 150L
    const val ANIM_BUBBLE_MS = 600L
    /** Exact ColorOS 17 Phone/Telecom cubic bezier easing curve (style.md §9.1). */
    val EASE_PATH: android.view.animation.PathInterpolator by lazy {
        android.view.animation.PathInterpolator(0.3f, 0f, 0.1f, 1f)
    }
}

/** Exact AppBarBlurParams defaults observed in Messages, Manager, and Contacts (style.md §7.2–7.3). */
internal data class CouiBlurParams(
    val startBlurRadius: Float = 30f,
    val endBlurRadius: Float = 0f,
    val gradientBlurSpeed: Float = 3f,
    val normalBlurRadiusPx: Float = 50f,
    val normalBackgroundAlphaFraction: Float = 0.8f,
    val normalDarkAlpha: Float = 0.6f,
) {
    /** Exact fraction-to-alpha calculation from Messages/Manager AppBarBlurHelper (style.md §7.3). */
    fun normalAlpha(dark: Boolean): Int {
        val f = (if (dark) normalDarkAlpha else normalBackgroundAlphaFraction).coerceIn(0f, 1f)
        return (255f * f).toInt().coerceIn(0, 255)
    }

    /** Exact gradient blur scaling factor from Messages/Contacts (style.md §7.4). */
    fun blurFactor(fraction: Float): Float = 1f - fraction.coerceIn(0f, 1f)
}

/**
 * One colour layer of a ColorOS 17 glass material, blended onto the blurred backdrop with [blendMode].
 * Recipe constants ported from Iris UI Kit (Apache-2.0, Markus-Q/ColorOS-17-Jetpack-Compose),
 * measured on ColorOS 17.0.1 / Android 17.
 */
internal data class GlassLayer(val color: Int, val blendMode: BlendMode)

private fun packArgb(alpha: Int, red: Int, green: Int, blue: Int): Int =
    (alpha shl 24) or (red shl 16) or (green shl 8) or blue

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
        return packArgb(
            255,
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

    /** Messages popup-list default tints; the solid background-top layer is added by couiPopupMenu. */
    fun popup(dark: Boolean) = if (dark) {
        GlassMaterial(px480(20f), listOf(GlassLayer(0x99262626.toInt(), BlendMode.SRC_OVER)))
    } else {
        GlassMaterial(px480(20f), listOf(GlassLayer(0xBFEEEEEE.toInt(), BlendMode.SRC_OVER), GlassLayer(0x99CDCDCD.toInt(), BlendMode.SRC_OVER)))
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
    private val rimColor: Int,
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
        packArgb(alpha, Color.red(color), Color.green(color), Color.blue(color))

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
    R.color.avatar_sky_blue, // soft sky blue (Amir Rahimi)
    R.color.avatar_terracotta, // soft terracotta (Ahmad Mahdavi)
    R.color.avatar_periwinkle, // soft periwinkle (Mohammad Kordi)
    R.color.avatar_amber, // soft amber (Ali Rasoulabadi)
    R.color.avatar_sage, // soft sage green
    R.color.avatar_lavender, // soft lavender
    R.color.avatar_teal, // soft teal
    R.color.avatar_rose, // soft rose
)

fun Context.couiPastelAvatarColor(name: String): Int =
    getColor(OPPO_PASTEL_AVATARS[abs(name.hashCode()) % OPPO_PASTEL_AVATARS.size])

/**
 * Transparent rim-only overlay drawn over the live bottomSheet RenderEffect backdrop
 * (calibrated to Iris UI Kit's GlassDefaults.bottomSheet: soft top arc light, zero harsh border).
 */
fun Context.couiGlassSheetDrawable(radiusDp: Int = Coui.SHEET_RADIUS): Drawable {
    val r = dp(radiusDp).toFloat()
    val d = resources.displayMetrics.density
    val dark = isNightMode()
    return CouiRimDrawable(
        rimColor = col(R.color.mask_white),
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
        rimColor = col(R.color.mask_white),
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
        val topTint = packArgb(alpha, (Color.red(base) + 14).coerceAtMost(255), (Color.green(base) + 14).coerceAtMost(255), (Color.blue(base) + 14).coerceAtMost(255))
        val botTint = packArgb(alpha, Color.red(base), Color.green(base), Color.blue(base))
        intArrayOf(topTint, botTint)
    }
    return CouiRimDrawable(
        rimColor = col(R.color.mask_white),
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
        rimColor = col(R.color.mask_white),
        cornerRadiiPx = uniformRadii(r),
        fillColors = intArrayOf(col(R.color.call_gradient_start), col(R.color.call_gradient_middle), col(R.color.call_gradient_end)),
        topStrength = 0.28f,
        bottomStrength = 0.16f,
        rimReachPx = 14f * d,
        layerStepPx = 1.1f * d,
        hairlineStrokePx = 0.7f * d,
        hairlineColors = intArrayOf(0x50FFFFFF, 0x16FFFFFF, 0x08FFFFFF, 0x20FFFFFF),
    )
}

/** Be Vietnam Pro (SIL OFL 1.1) number typeface, falling back gracefully on older runtimes/Robolectric. */
fun Context.couiNumberFont(medium: Boolean = false): Typeface {
    val resId = if (medium) R.font.bevietnampro_medium else R.font.bevietnampro_regular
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
    val mask = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(context.getColor(R.color.mask_white)) }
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
                    GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(context.getColor(R.color.mask_white)) },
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
    val fgColor = if (translucent) col(R.color.on_accent) else col(R.color.text)
    val subColor = if (translucent) col(R.color.dial_key_text_secondary) else col(R.color.muted)
    val radius = dp(heightDp / 2).toFloat()
    val d = resources.displayMetrics.density
    val dark = translucent || isNightMode()
    val fill = CouiRimDrawable(
        rimColor = context.getColor(R.color.mask_white),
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
    val mask = GradientDrawable().apply { cornerRadius = radius; setColor(context.getColor(R.color.mask_white)) }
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

/**
 * ColorOS 17 InCallUI ambient VFX shader ported from com.android.incallui ob.c.<init>
 * (VFXIncomingCall v1.3.2, style.md §2.4): dual top-center circular glow layers, five-stop
 * tone curve, vertical gradient, and Jimenez 2014 interleaved gradient noise dither.
 */
private class CouiIncallVfxDrawable(
    private val circleColor: FloatArray,
    private val topColor: FloatArray,
    private val bottomColor: FloatArray,
    private val fallback: Drawable,
) : Drawable() {
    private val shader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching {
            android.graphics.RuntimeShader(INCALL_VFX_AGSL).apply {
                setFloatUniform("_backgroundTopColor", topColor)
                setFloatUniform("_backgroundBottomColor", bottomColor)
                setFloatUniform("_circleColor", circleColor)
                setFloatUniform("_circleRadius", 1.0f, 0.35f, 1.0f)
                setFloatUniform("_opacity", 0.21f, 0.0f, 1.0f, 1.0f)
                setFloatUniform("_dither", 0.5f, 255.0f)
                setFloatUniform("_resolution", 1080f, 1920f)
            }
        }.getOrNull()
    } else null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
            this.shader = shader
        }
    }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        fallback.bounds = bounds
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && bounds.width() > 0 && bounds.height() > 0) {
            shader.setFloatUniform("_resolution", bounds.width().toFloat(), bounds.height().toFloat())
        }
    }

    override fun draw(canvas: Canvas) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
            canvas.drawRect(bounds, paint)
        } else {
            fallback.draw(canvas)
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; fallback.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; fallback.colorFilter = colorFilter }

    @Deprecated("Deprecated in Drawable")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    companion object {
        private val INCALL_VFX_AGSL = """
            uniform vec2 _resolution;
            uniform vec2 _dither;
            uniform vec4 _opacity;
            uniform vec3 _circleColor;
            uniform vec3 _circleRadius;
            uniform vec4 _backgroundTopColor;
            uniform vec4 _backgroundBottomColor;

            float fiveGradient(float x, float c0, float c1, float c2, float c3, float c4, float k0, float k1, float k2, float k3, float k4) {
                float g0 = smoothstep(k0, k1, x);
                float g1 = smoothstep(k1, k2, x);
                float g2 = smoothstep(k2, k3, x);
                float g3 = smoothstep(k3, k4, x);
                float o0 = mix(c0, c1, g0);
                float o1 = mix(c1, c2, g1);
                float o2 = mix(c2, c3, g2);
                float o3 = mix(c3, c4, g3);
                float s0 = step(x, k1);
                float s1 = step(x, k2);
                float s2 = step(x, k3);
                return o0 * s0 + o1 * (s1 - s0) + o2 * (s2 - s1) + o3 * (1.0 - s2);
            }
            vec4 circle(vec2 uv, vec2 pos, float rad, vec3 color) {
                float d = length(pos - uv);
                float t = clamp(smoothstep(rad * 0.1, rad, d), 0.0, 1.0);
                return vec4(color, 1.0 - t);
            }
            float interleavedGradientNoise(highp vec2 w) {
                const vec3 m = vec3(0.06711056, 0.00583715, 52.9829189);
                return fract(m.z * fract(dot(w, m.xy)));
            }
            vec4 Dither_InterleavedGradientNoise(vec2 fragcoord, vec4 rgba, const highp float temporalNoise01) {
                highp vec2 uv = fragcoord.xy + temporalNoise01;
                highp float noise = interleavedGradientNoise(uv) - 0.5;
                return rgba + vec4(noise / _dither.y);
            }
            vec4 main(vec2 fragcoord) {
                vec2 uv = vec2(fragcoord.x, _resolution.y - fragcoord.y);
                vec2 center = _resolution.xy * vec2(0.5, 0.0);
                highp float radius1 = _circleRadius.x * _resolution.x * _circleRadius.z;
                highp float radius2 = _circleRadius.y * _resolution.x * _circleRadius.z;
                vec4 bg = mix(_backgroundBottomColor, _backgroundTopColor, uv.y / _resolution.y);
                float tone = fiveGradient(1.0 - uv.y / _resolution.y, 0.55, 0.80, 0.81, 0.80, 0.0, 0.0, 0.11, 0.15, 0.19, 0.54);
                bg.xyz *= 1.0 - tone * _opacity.z;
                vec4 circle1 = circle(uv, center, radius1, _circleColor);
                circle1.w *= _opacity.x * 1.5 * _opacity.w;
                vec4 circle2 = circle(uv, center, radius2, _circleColor);
                circle2.w *= _opacity.y * 1.5 * _opacity.w;
                vec4 col = mix(bg, circle1, circle1.w);
                col = mix(col, circle2, circle2.w);
                col = Dither_InterleavedGradientNoise(fragcoord, col, _dither.x);
                return vec4(col.xyz, 1.0);
            }
        """.trimIndent()
    }
}

/** ColorOS 17 InCallUI atmospheric background: exact ob.c AGSL VFX on Android 13+, gradient fallback below. */
fun Context.couiIncallBackground(ringing: Boolean = false, ended: Boolean = false): Drawable {
    val glow = when {
        ended -> col(R.color.incall_glow_ended)
        ringing -> col(R.color.incall_glow_ringing)
        else -> col(R.color.incall_glow_default)
    }
    val fallback = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(glow, col(R.color.incall_bg), col(R.color.incall_bg)),
    )
    return when {
        ended -> CouiIncallVfxDrawable(
            circleColor = floatArrayOf(0.922f, 0.231f, 0.184f),
            topColor = floatArrayOf(0.235f, 0.063f, 0.063f, 1.0f),
            bottomColor = floatArrayOf(0.047f, 0.016f, 0.016f, 1.0f),
            fallback = fallback,
        )
        ringing -> CouiIncallVfxDrawable(
            circleColor = floatArrayOf(0.0f, 0.741f, 0.075f),
            topColor = floatArrayOf(0.004f, 0.235f, 0.106f, 1.0f),
            bottomColor = floatArrayOf(0.004f, 0.047f, 0.016f, 1.0f),
            fallback = fallback,
        )
        else -> CouiIncallVfxDrawable(
            // Exact constants from com.android.incallui ob.c.<init> (style.md §2.4).
            circleColor = floatArrayOf(0.0f, 0.5921569f, 0.48235294f),
            topColor = floatArrayOf(0.003921569f, 0.20784314f, 0.23529412f, 1.0f),
            bottomColor = floatArrayOf(0.003921569f, 0.043137256f, 0.047058824f, 1.0f),
            fallback = fallback,
        )
    }
}

/** ColorOS 17 InCallUI circular control button (exact Phone_17.9.0.apk colors + end-call glow-under-solid). */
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
        solidColorId != null -> col(R.color.on_accent)
        checked == true -> col(R.color.incall_btn_on_icon)
        else -> col(R.color.on_accent)
    }
    val isEndRed = solidColorId == R.color.call_red
    val circle = ButtonFrame(this).apply {
        val fillShape = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill) }
        val buttonBg: Drawable = if (isEndRed) {
            // Soft red glow peeking underneath the solid end-call circle (call_btn_end_bg_.xml, style.md §6.3).
            val glow = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(sizeDp / 2 + 12).toFloat()
                colors = intArrayOf(0x66EB3B2F, 0x22EB3B2F, 0x00EB3B2F)
            }
            android.graphics.drawable.LayerDrawable(arrayOf(glow, fillShape)).apply {
                val inset = dp(4)
                setLayerInset(1, inset, 0, inset, dp(6))
            }
        } else fillShape
        val mask = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(context.getColor(R.color.mask_white)) }
        background = RippleDrawable(ColorStateList.valueOf(fgColor).withAlpha(0x33), buttonBg, mask)
        addView(ImageView(context).apply {
            setImageDrawable(getDrawable(iconId)?.mutate()?.apply { setTint(fgColor) })
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER).apply {
            if (isEndRed) bottomMargin = dp(3)
        })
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
        val extra = if (isEndRed) dp(8) else 0
        addView(circle, LinearLayout.LayoutParams(dp(sizeDp) + extra, dp(sizeDp) + extra))
        addView(TextView(context).apply {
            this.text = text
            textSize = 12f
            setTextColor(col(R.color.incall_text_secondary))
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            maxLines = 2
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(7) })
    }
}

/**
 * Floating ColorOS 17 frosted-glass overflow menu (PopupWindow + RenderEffect snapshot blur + CouiRimDrawable)
 * matching the Oppo Find X9 Pro Calls and Messages thread menus.
 */
fun android.app.Activity.couiPopupMenu(anchor: View, items: List<Pair<String, () -> Unit>>) {
    if (items.isEmpty()) return
    val dark = isNightMode()
    val radiusDp = 12
    val radiusPx = dp(radiusDp).toFloat()
    val widthPx = dp(216)
    val rowH = dp(48)
    val padV = dp(8)
    val totalH = items.size * rowH + padV * 2
    val material = GlassMaterials.popup(dark)

    val card = FrameLayout(this).apply {
        elevation = dp(18).toFloat()
        clipToOutline = true
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
            }
        }
    }
    val blurView = ImageView(this).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        // coui_popup_window_background: solid ?couiColorBackgroundTop (#ffffff/#333333).
        setBackgroundColor(if (dark) context.getColor(R.color.popup_bg_dark) else context.getColor(R.color.popup_bg_light))
        material.buildRenderEffect(resources.displayMetrics.density, snapshotScale = 0.35f)?.let { setRenderEffect(it) }
    }
    val listCol = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, padV, 0, padV)
        background = CouiRimDrawable(
            rimColor = context.getColor(R.color.mask_white),
            cornerRadiiPx = uniformRadii(radiusPx),
            fillColor = if (dark) 0x99262626.toInt() else 0xBFEEEEEE.toInt(),
            topStrength = if (dark) 0.14f else 0.30f,
            bottomStrength = if (dark) 0.18f else 0.32f,
            rimReachPx = dp(14).toFloat(),
            layerStepPx = dp(1).toFloat(),
            hairlineStrokePx = resources.displayMetrics.density * 0.7f,
            hairlineColors = if (dark) intArrayOf(0x32FFFFFF, 0x10FFFFFF, 0x10FFFFFF, 0x26FFFFFF)
                else intArrayOf(0x70FFFFFF, 0x18000000, 0x18000000, 0x28000000),
        )
    }
    val popup = android.widget.PopupWindow(card, widthPx, totalH, true).apply {
        isOutsideTouchable = true
        isFocusable = true
        setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        elevation = dp(18).toFloat()
    }
    for ((title, action) in items) {
        listCol.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(col(R.color.text))
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setPadding(dp(20), 0, dp(20), 0)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            background = RippleDrawable(
                rippleColor(R.color.text),
                null,
                android.graphics.drawable.ColorDrawable(context.getColor(R.color.mask_white)),
            )
            isClickable = true
            isFocusable = true
            setOnClickListener {
                popup.dismiss()
                action()
            }
        }, LinearLayout.LayoutParams(-1, rowH))
    }
    card.addView(blurView, FrameLayout.LayoutParams(-1, -1))
    card.addView(listCol, FrameLayout.LayoutParams(-1, -1))
    OplusGlass.applyEdge(card, edgeType = 1, edgeWidthDp = 1.4f, edgeAlpha = 0.14f)

    // Snapshot the live screen content directly behind the popup rectangle before displaying.
    val decor = window?.decorView
    if (decor != null && decor.width > 0 && decor.height > 0) {
        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val popLeft = (loc[0] + anchor.width - widthPx).coerceIn(dp(8), (decor.width - widthPx - dp(8)).coerceAtLeast(dp(8)))
        val popTop = (loc[1] + anchor.height + dp(6)).coerceIn(dp(8), (decor.height - totalH - dp(8)).coerceAtLeast(dp(8)))
        val scale = 0.35f
        val bw = (widthPx * scale).toInt().coerceAtLeast(1)
        val bh = (totalH * scale).toInt().coerceAtLeast(1)
        runCatching {
            val bmp = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(col(R.color.background))
            c.scale(scale, scale)
            c.translate(-popLeft.toFloat(), -popTop.toFloat())
            decor.draw(c)
            blurView.setImageBitmap(bmp)
        }
        popup.showAtLocation(decor, Gravity.TOP or Gravity.START, popLeft, popTop)
    } else {
        popup.showAsDropDown(anchor, anchor.width - widthPx, dp(6))
    }
}

/** Captures a blurred ColorOS 17 snapshot from [source] directly behind [target] into [dest]. */
internal fun captureGlassSlice(
    source: View,
    target: View,
    dest: ImageView,
    bgColor: Int,
    scale: Float = 0.35f,
    reuse: android.graphics.Bitmap? = null,
): android.graphics.Bitmap? {
    val tw = target.width
    val th = target.height
    if (tw <= 0 || th <= 0 || source.width <= 0 || source.height <= 0) return reuse
    val bw = (tw * scale).toInt().coerceAtLeast(1)
    val bh = (th * scale).toInt().coerceAtLeast(1)
    val bmp = reuse?.takeIf { it.width == bw && it.height == bh }
        ?: android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888)
    val srcLoc = IntArray(2)
    val dstLoc = IntArray(2)
    source.getLocationInWindow(srcLoc)
    target.getLocationInWindow(dstLoc)
    val dx = (dstLoc[0] - srcLoc[0]).toFloat()
    val dy = (dstLoc[1] - srcLoc[1]).toFloat()
    val c = Canvas(bmp)
    c.drawColor(bgColor)
    c.scale(scale, scale)
    c.translate(-dx, -dy)
    source.draw(c)
    dest.setImageBitmap(bmp)
    return bmp
}
