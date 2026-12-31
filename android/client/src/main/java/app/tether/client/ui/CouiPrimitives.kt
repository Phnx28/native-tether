package app.tether.client.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.tether.client.R

/** A header action using the same circular glass control as the primary ColorOS screens. */
data class CouiHeaderAction(val icon: Int, val description: String, val onClick: () -> Unit)

/**
 * The Messages list-item selector: an 8dp horizontal inset, 12dp corners, transparent at rest,
 * and the observed container8 tint for pressed/selected states (style.md §17.5).
 */
fun Context.couiListItemBackground(): Drawable {
    fun state(color: Int): Drawable {
        val shape = GradientDrawable().apply {
            cornerRadius = dp(Coui.CONV_ROW_RADIUS).toFloat()
            setColor(color)
        }
        return InsetDrawable(shape, dp(Coui.CONV_ROW_INSET), 0, dp(Coui.CONV_ROW_INSET), 0)
    }
    return StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), state(col(R.color.container8)))
        addState(intArrayOf(android.R.attr.state_selected), state(col(R.color.container8)))
        addState(intArrayOf(), state(Color.TRANSPARENT))
    }
}

/** A rounded COUI card with a bounded ripple and no invented outer stroke or elevation. */
fun Context.couiCardBackground(radiusDp: Int = Coui.CARD_RADIUS): Drawable {
    val radius = dp(radiusDp).toFloat()
    val mask = GradientDrawable().apply { cornerRadius = radius; setColor(col(R.color.mask_white)) }
    return RippleDrawable(rippleColor(R.color.text), couiSurface(R.color.surface, radiusDp), mask)
}

/** The shared 50dp glass input used by editors, search, pairing, and carrier-code screens. */
fun Context.couiTextField(
    hintText: CharSequence,
    initial: CharSequence? = null,
    singleLine: Boolean = true,
): EditText = EditText(this).apply {
    hint = hintText
    setText(initial)
    setTextColor(col(R.color.text))
    setHintTextColor(col(R.color.muted))
    textSize = 16f
    setSingleLine(singleLine)
    maxLines = if (singleLine) 1 else 5
    includeFontPadding = false
    setLineSpacing(0f, 1.15f)
    gravity = if (singleLine) Gravity.CENTER_VERTICAL else Gravity.TOP or Gravity.START
    setPadding(dp(16), dp(12), dp(16), dp(12))
    minHeight = dp(Coui.COMPOSE_HEIGHT)
    minimumHeight = dp(Coui.COMPOSE_HEIGHT)
    background = couiGlassPillDrawable(if (singleLine) Coui.COMPOSE_HEIGHT / 2 else Coui.COMPOSE_RADIUS)
    if (initial != null) setSelection(text.length)
}

/**
 * Large-title COUI page chrome: a 52dp control row, 32sp semibold title, and 14sp secondary line.
 * The app bar itself stays flat (zero elevation); glass is confined to its controls.
 */
fun Context.couiPageHeader(
    title: CharSequence,
    subtitle: CharSequence? = null,
    onBack: (() -> Unit)? = null,
    actions: List<CouiHeaderAction> = emptyList(),
): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    isBaselineAligned = false
    setPadding(dp(16), dp(8), dp(16), dp(8))
    elevation = 0f
    val controls = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = false
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(52)
    }
    if (onBack != null) {
        controls.addView(couiCircleIcon(R.drawable.ic_arrow_back_oppo, context.getString(R.string.back), sizeDp = 42, iconSizeDp = 20) {
            onBack()
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginStart = 0 })
    }
    controls.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
    actions.forEach { action ->
        controls.addView(couiCircleIcon(action.icon, action.description, sizeDp = 42, iconSizeDp = 20) {
            action.onClick()
        })
    }
    addView(controls, LinearLayout.LayoutParams(-1, -2))
    addView(label(title, R.color.text, 32f, bold = true).apply {
        typeface = Typeface.create("sans-serif-semibold", Typeface.NORMAL)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(8), dp(10), dp(8), dp(2))
    }, LinearLayout.LayoutParams(-1, -2))
    if (subtitle != null) {
        addView(label(subtitle, R.color.muted, 14f).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.15f)
            setPadding(dp(8), dp(2), dp(8), dp(8))
        }, LinearLayout.LayoutParams(-1, -2))
    }
}

/** A COUI preference-category label, rather than a platform all-caps section header. */
fun Context.couiSectionLabel(text: CharSequence): TextView = label(text, R.color.muted, 13f, bold = true).apply {
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    setLineSpacing(0f, 1.15f)
    setPadding(dp(4), dp(20), dp(4), dp(8))
}

/** A 64dp preference row with a 40dp icon tile, 16sp title, and 14sp summary. */
fun Context.couiPreferenceRow(
    iconId: Int?,
    title: CharSequence,
    subtitle: CharSequence? = null,
    end: View? = null,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    isBaselineAligned = false
    gravity = Gravity.CENTER_VERTICAL
    minimumHeight = dp(64)
    setPadding(dp(16), dp(12), dp(16), dp(12))
    if (onClick != null) {
        background = RippleDrawable(
            rippleColor(R.color.text),
            null,
            GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(col(R.color.mask_white)) },
        )
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }
    if (iconId != null) {
        addView(FrameLayoutWithIcon(context, iconId), LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(14) })
    }
    addView(LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(label(title, R.color.text, 16f).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, 0, 0, dp(2))
        })
        if (subtitle != null) addView(label(subtitle, R.color.muted, 14f).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.15f)
            setPadding(0, 0, 0, 0)
        })
    }, LinearLayout.LayoutParams(0, -2, 1f))
    if (end != null) addView(end, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
    if (showChevron) addView(ImageView(context).apply {
        setImageDrawable(icon(R.drawable.ic_link_chevron, R.color.muted, 20))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(8) })
}

/** Small circular icon tile used by [couiPreferenceRow]. */
private class FrameLayoutWithIcon(context: Context, iconId: Int) : android.widget.FrameLayout(context) {
    init {
        background = context.couiGlassPillDrawable(20, oval = true)
        addView(ImageView(context).apply {
            setImageDrawable(context.icon(iconId, R.color.accent, 20))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(context.dp(20), context.dp(20), Gravity.CENTER))
    }
}

/** A centered COUI empty state with a glass icon container and two-line explanation. */
fun Context.couiEmptyState(iconId: Int, title: CharSequence, message: CharSequence? = null): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(32), dp(48), dp(32), dp(32))
        addView(FrameLayoutWithIcon(context, iconId).apply {
            background = context.couiGlassPillDrawable(36, oval = true)
        }, LinearLayout.LayoutParams(dp(72), dp(72)).apply { bottomMargin = dp(18) })
        addView(label(title, R.color.text, 16f, bold = true).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(0, 0, 0, dp(6))
        })
        if (message != null) addView(label(message, R.color.muted, 14f).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setLineSpacing(0f, 1.15f)
        })
    }
