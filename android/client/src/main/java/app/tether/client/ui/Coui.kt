package app.tether.client.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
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
 * Authentic ColorOS 17 directional glass drawable: vertical translucent gradient fill
 * plus a luminous top-heavy specular rim gradient stroke (bright top arc, soft sides,
 * subtle bottom bounce light) matching COUI 17 MaterialBlur / Liquid Glass surfaces.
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
private fun Context.isNightMode(): Boolean = !resources.getBoolean(R.bool.light_bars)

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

/** Frosted specular dialpad bottom sheet drawable calibrated to Contacts_17.40.6.apk (#B30F0F0F blend blur). */
fun Context.couiGlassSheetDrawable(radiusDp: Int = Coui.SHEET_RADIUS): Drawable {
    val r = dp(radiusDp).toFloat()
    val stroke = (1.1f * resources.displayMetrics.density).coerceAtLeast(1f)
    return if (isNightMode()) {
        GlassDrawable(
            fillColors = intArrayOf(0x991C1C1F.toInt(), 0xBD121214.toInt(), 0xD90E0E10.toInt()),
            cornerRadiiPx = topRadii(r),
            rimColors = intArrayOf(0x5AFFFFFF, 0x1EFFFFFF, 0x0AFFFFFF, 0x00FFFFFF),
            strokePx = stroke,
        )
    } else {
        GlassDrawable(
            fillColors = intArrayOf(0xB8FFFFFF.toInt(), 0xD8F2F3F5.toInt(), 0xEBECEDF0.toInt()),
            cornerRadiiPx = topRadii(r),
            rimColors = intArrayOf(0xAAFFFFFF.toInt(), 0x26000000, 0x0A000000, 0x00000000),
            strokePx = stroke,
        )
    }
}

/** Floating glass capsule bottom navigation bar drawable calibrated to Contacts_17.40.6.apk (#4D666666/#E6333333 + #33FFFFFF edge mask). */
fun Context.couiGlassNavDrawable(radiusDp: Int = Coui.NAV_HEIGHT / 2): Drawable {
    val r = dp(radiusDp).toFloat()
    val stroke = (1.15f * resources.displayMetrics.density).coerceAtLeast(1f)
    return if (isNightMode()) {
        GlassDrawable(
            fillColors = intArrayOf(0xD6303033.toInt(), 0xE61F1F21.toInt(), 0xEE18181A.toInt()),
            cornerRadiiPx = uniformRadii(r),
            rimColors = intArrayOf(0x59FFFFFF, 0x1CFFFFFF, 0x14FFFFFF, 0x33FFFFFF),
            strokePx = stroke,
        )
    } else {
        GlassDrawable(
            fillColors = intArrayOf(0xEBFFFFFF.toInt(), 0xF2F7F8FA.toInt(), 0xF5F2F3F5.toInt()),
            cornerRadiiPx = uniformRadii(r),
            rimColors = intArrayOf(0xCCFFFFFF.toInt(), 0x1C000000, 0x14000000, 0x24000000),
            strokePx = stroke,
        )
    }
}

/** Circular glass header button / pill drawable (Search, Overflow, All|Missed). */
fun Context.couiGlassPillDrawable(radiusDp: Int = 22, oval: Boolean = false, bright: Boolean = false): Drawable {
    val r = dp(radiusDp).toFloat()
    val stroke = (1.0f * resources.displayMetrics.density).coerceAtLeast(1f)
    return if (isNightMode()) {
        val fills = if (bright) {
            intArrayOf(0xCC3C3C40.toInt(), 0xB82B2B2E.toInt())
        } else {
            intArrayOf(0xB82C2C30.toInt(), 0xA8202022.toInt())
        }
        GlassDrawable(
            fillColors = fills,
            cornerRadiiPx = uniformRadii(r),
            rimColors = intArrayOf(0x48FFFFFF, 0x18FFFFFF, 0x12FFFFFF, 0x28FFFFFF),
            strokePx = stroke,
            oval = oval,
        )
    } else {
        val fills = if (bright) {
            intArrayOf(0xE6FFFFFF.toInt(), 0xD9EFEFF2.toInt())
        } else {
            intArrayOf(0xCCECECEF.toInt(), 0xC0E2E3E6.toInt())
        }
        GlassDrawable(
            fillColors = fills,
            cornerRadiiPx = uniformRadii(r),
            rimColors = intArrayOf(0xAAFFFFFF.toInt(), 0x18000000, 0x10000000, 0x1A000000),
            strokePx = stroke,
            oval = oval,
        )
    }
}

/** Glossy Oppo Phone green Call pill with vertical depth & luminous top rim. */
fun Context.couiGreenCallDrawable(radiusDp: Int = 29): Drawable {
    val r = dp(radiusDp).toFloat()
    val stroke = (1.1f * resources.displayMetrics.density).coerceAtLeast(1f)
    return GlassDrawable(
        fillColors = intArrayOf(0xFF39E24D.toInt(), 0xFF21C834.toInt(), 0xFF16B228.toInt()),
        cornerRadiiPx = uniformRadii(r),
        rimColors = intArrayOf(0x70FFFFFF, 0x22FFFFFF, 0x0AFFFFFF, 0x28FFFFFF),
        strokePx = stroke,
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
    val stroke = (1.0f * resources.displayMetrics.density).coerceAtLeast(1f)
    val fill = if (translucent || isNightMode()) {
        GlassDrawable(
            fillColors = intArrayOf(0x8A3B3B40.toInt(), 0x7228282B),
            cornerRadiiPx = uniformRadii(radius),
            rimColors = intArrayOf(0x4AFFFFFF, 0x16FFFFFF, 0x0CFFFFFF, 0x26FFFFFF),
            strokePx = stroke,
        )
    } else {
        GlassDrawable(
            fillColors = intArrayOf(0xE6FFFFFF.toInt(), 0xD9EFEFF2.toInt()),
            cornerRadiiPx = uniformRadii(radius),
            rimColors = intArrayOf(0xAAFFFFFF.toInt(), 0x16000000, 0x0E000000, 0x1A000000),
            strokePx = stroke,
        )
    }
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
