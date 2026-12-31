package app.tether.client.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import app.tether.client.R

/**
 * AlertDialog.Builder with the COUI bottom-dialog treatment while retaining the platform dialog,
 * list view, button callbacks, and accessibility behavior used by the app and its screen tests.
 *
 * The platform builder remains the source of truth for all actions. This class only changes the
 * window, typography, list selector, and button drawables after the platform has created them.
 */
class CouiAlertDialogBuilder(context: Context) : AlertDialog.Builder(context) {
    override fun create(): AlertDialog {
        val dialog = super.create()
        dialog.applyCouiCenterDialogStyle()
        return dialog
    }
}

private fun AlertDialog.applyCouiCenterDialogStyle() {
    val window = window ?: return
    val context = context
    window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    window.attributes = window.attributes.apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        width = WindowManager.LayoutParams.MATCH_PARENT
        height = WindowManager.LayoutParams.WRAP_CONTENT
        dimAmount = if (context.isNightMode()) 0.60f else 0.40f
        windowAnimations = R.style.CouiDialogAnimation
    }
    val decor = window.decorView
    val radius = context.dp(Coui.DIALOG_RADIUS).toFloat()
    val sideMargin = context.dp(16)
    val bottomMargin = context.dp(16)
    decor.setPadding(sideMargin, 0, sideMargin, bottomMargin)
    decor.background = InsetDrawable(
        context.couiGlassPillDrawable(Coui.DIALOG_RADIUS),
        sideMargin,
        0,
        sideMargin,
        bottomMargin,
    )
    decor.elevation = 0f
    decor.clipToOutline = true
    decor.outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setRoundRect(
                sideMargin,
                0,
                view.width - sideMargin,
                view.height - bottomMargin,
                radius,
            )
        }
    }

    // Remove the platform's rectangular panel paints, but never the caller's custom content view.
    val content = findViewById<View>(android.R.id.content)
    var parent = content?.parent as? View
    while (parent != null && parent !== decor) {
        if (parent is ViewGroup) parent.background = null
        parent = parent.parent as? View
    }

    findViewById<TextView>(android.R.id.title)?.apply {
        textSize = 18f
        setTextColor(context.col(R.color.text))
        setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.15f)
    }
    findViewById<TextView>(android.R.id.message)?.apply {
        textSize = 13f
        setTextColor(context.col(R.color.muted))
        setLineSpacing(0f, 1.15f)
    }

    // AlertController creates its buttons and list during show(), so finish styling on the next frame.
    setOnShowListener { source ->
        styleCouiButtons(context)
        styleCouiList(context)
    }
    decor.post {
        if (isShowing) {
            styleCouiButtons(context)
            styleCouiList(context)
        }
    }
}

private fun AlertDialog.styleCouiButtons(context: Context) {
    val buttons = listOf(
        Triple(AlertDialog.BUTTON_POSITIVE, true, context.col(R.color.on_accent)),
        Triple(AlertDialog.BUTTON_NEGATIVE, false, context.col(R.color.accent)),
        Triple(AlertDialog.BUTTON_NEUTRAL, false, context.col(R.color.accent)),
    )
    val styledButtons = mutableListOf<Button>()
    for ((which, filled, foreground) in buttons) {
        val button: Button = getButton(which) ?: continue
        button.textSize = 15f
        button.setTextColor(foreground)
        button.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        button.minHeight = context.dp(44)
        button.minimumHeight = context.dp(44)
        button.layoutParams?.height = context.dp(44)
        button.setPadding(context.dp(20), context.dp(8), context.dp(20), context.dp(8))
        button.stateListAnimator = null
        val fill = if (filled) context.col(R.color.accent) else {
            android.content.res.ColorStateList.valueOf(context.col(R.color.accent)).withAlpha(0x18).defaultColor
        }
        button.background = context.pressable(
            fill,
            if (filled) R.color.on_accent else R.color.accent,
            radiusDp = 22f,
        )
        styledButtons += button
    }
    val visibleButtons = styledButtons.filter { it.visibility == View.VISIBLE }
    val buttonBar = visibleButtons.firstOrNull()?.parent as? ViewGroup
    if (buttonBar != null) {
        buttonBar.setPadding(context.dp(16), buttonBar.paddingTop, context.dp(16), buttonBar.paddingBottom)
        val orderedButtons = (0 until buttonBar.childCount)
            .map { buttonBar.getChildAt(it) }
            .filter { it in styledButtons && it.visibility == View.VISIBLE }
            .ifEmpty { visibleButtons }
        orderedButtons.forEachIndexed { index, button ->
            val params = button.layoutParams as? ViewGroup.MarginLayoutParams ?: return@forEachIndexed
            params.marginStart = if (index == 0) 0 else context.dp(8)
            params.marginEnd = 0
            button.layoutParams = params
        }
    }
}

private fun AlertDialog.styleCouiList(context: Context) {
    val list = listView ?: return
    list.divider = null
    list.selector = context.couiListItemBackground()
    list.setBackgroundColor(Color.TRANSPARENT)
    list.clipToPadding = false
    list.setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(8))
}
