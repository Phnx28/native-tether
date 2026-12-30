package app.tether.client.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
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

/**
 * Shared ColorOS 17 (COUI 17) design primitives extracted from Phone_17.9.0.apk,
 * Contacts.apk (17.x) and Messages_17.90.0.apk.
 */
internal object Coui {
    const val CARD_RADIUS = 20
    const val SHEET_RADIUS = 28
    const val PILL_RADIUS = 28
    const val COMPOSE_RADIUS = 24
    const val COMPOSE_HEIGHT = 50
    const val SEARCH_HEIGHT = 50
    const val NAV_HEIGHT = 58
    const val NAV_MARGIN_H = 14
    const val NAV_MARGIN_B = 10
    const val CALL_END_SIZE = 70
    const val CALL_CONTROL_SIZE = 64
    const val CALL_AVATAR_SIZE = 90
    const val CALL_LOG_HEIGHT = 70
    const val CONV_ROW_HEIGHT = 80
}

/** Oppo's extracted tabular number typeface, falling back gracefully on older runtimes/Robolectric. */
fun Context.couiNumberFont(medium: Boolean = false): Typeface {
    val resId = if (medium) R.font.oplus_sans_number_medium else R.font.oplus_sans_number_regular
    return runCatching { resources.getFont(resId) }.getOrNull()
        ?: if (medium) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
}

/** Rounded COUI card drawable with subtle 1px hairline border matching ColorOS 17 surfaces. */
fun Context.couiSurface(colorId: Int, radiusDp: Int = Coui.CARD_RADIUS, strokeId: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(col(colorId))
        cornerRadius = dp(radiusDp).toFloat()
        strokeId?.let { setStroke(1, col(it)) }
    }

/** Circular translucent action button used in Oppo Phone / Messages / Contacts headers. */
fun Context.couiCircleIcon(
    iconId: Int,
    description: String,
    tintId: Int = R.color.text,
    bgId: Int = R.color.pill_bg,
    sizeDp: Int = 40,
    iconSizeDp: Int = 20,
    onClick: () -> Unit,
): ButtonFrame = ButtonFrame(this).apply {
    val mask = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
    val fill = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(col(bgId)) }
    background = RippleDrawable(rippleColor(tintId), fill, mask)
    addView(ImageView(context).apply {
        setImageDrawable(icon(iconId, tintId, iconSizeDp))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, FrameLayout.LayoutParams(dp(iconSizeDp), dp(iconSizeDp), Gravity.CENTER))
    contentDescription = description
    isClickable = true
    isFocusable = true
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply { marginStart = dp(6) }
    setOnClickListener { onClick() }
}

/** ColorOS 17 segmented top pill switcher (e.g. Oppo Phone's "All | Missed"). */
fun Context.couiSegmented(
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    setPadding(dp(3), dp(3), dp(3), dp(3))
    background = couiSurface(R.color.pill_bg, 22, R.color.card_stroke)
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
            setPadding(dp(14), dp(6), dp(14), dp(6))
            minHeight = dp(34)
            minimumHeight = dp(34)
            background = if (active) {
                GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(col(R.color.surface_raised))
                }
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
        }, LinearLayout.LayoutParams(-2, dp(34)))
    }
}

/**
 * Pill-shaped ColorOS 17 dialpad key extracted from Phone_17.9.0.apk & Contacts.apk:
 * rounded capsule card fill, tabular digit, subtle letter subtitle, bounded ripple.
 */
fun Context.couiDialKey(
    digit: String,
    letters: String?,
    heightDp: Int = 56,
    translucent: Boolean = false,
    onLong: (() -> Unit)? = null,
    onClick: () -> Unit,
): ButtonFrame = ButtonFrame(this).apply {
    val bgColor = if (translucent) col(R.color.incall_btn_off) else col(R.color.surface)
    val fgColor = if (translucent) Color.WHITE else col(R.color.text)
    val subColor = if (translucent) Color.argb(0x99, 0xFF, 0xFF, 0xFF) else col(R.color.muted)
    val radius = dp(heightDp / 2).toFloat()
    val fill = GradientDrawable().apply {
        cornerRadius = radius
        setColor(bgColor)
        if (!translucent) setStroke(1, col(R.color.card_stroke))
    }
    val mask = GradientDrawable().apply { cornerRadius = radius; setColor(Color.WHITE) }
    val rippleTint = ColorStateList.valueOf(fgColor).withAlpha(0x28)
    background = RippleDrawable(rippleTint, fill, mask)
    val inner = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        addView(TextView(context).apply {
            text = digit
            textSize = if (letters == null) 26f else 25f
            typeface = couiNumberFont(medium = true)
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
 * Calls [onPick] with the letter as the user taps or drags vertically along the rail.
 */
fun Context.couiAzRail(
    letters: List<String>,
    bubble: TextView,
    onPick: (String) -> Unit,
): LinearLayout {
    val rail = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(2), dp(6), dp(2), dp(6))
    }
    val items = if (letters.isEmpty()) emptyList() else letters
    for (ch in items) {
        rail.addView(TextView(this).apply {
            text = ch
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(col(R.color.muted))
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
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
