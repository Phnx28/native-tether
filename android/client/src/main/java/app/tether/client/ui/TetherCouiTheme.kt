package app.tether.client.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.tether.client.R
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.shape.CouiShape
import com.itos.coui.switch.Switch
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.CouiTypography

internal val BeVietnamPro = FontFamily(
    Font(R.font.bevietnampro_regular, FontWeight.Normal),
    Font(R.font.bevietnampro_medium, FontWeight.Medium),
)

internal val CouiCardShape = CouiShape(20.dp)
internal val CouiTileShape = CouiShape(10.dp)
internal val CouiSheetShape = CouiShape(32.dp)

@Composable
internal fun TetherCouiTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val accent = colorResource(R.color.accent)
    val surface = colorResource(R.color.surface)
    val background = colorResource(R.color.background)
    val text = colorResource(R.color.text)
    val muted = colorResource(R.color.muted)
    val divider = colorResource(R.color.divider)
    val scheme = CouiColorScheme(
        accent = accent,
        onAccent = Color.White,
        surface = surface,
        container = surface,
        onSurface = text,
        onSurfaceVariant = muted,
        outlineVariant = divider,
        accentOnSurface = accent,
        background = background,
        card = surface,
        controlAccentOverride = accent,
    )
    val typography = CouiTypography(
        body = TextStyle(
            fontFamily = BeVietnamPro,
            fontSize = 15.sp,
            fontWeight = FontWeight.Normal,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
        label = TextStyle(
            fontFamily = BeVietnamPro,
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            lineHeight = 16.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
        menuItem = TextStyle(
            fontFamily = BeVietnamPro,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 20.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
    )
    CouiTheme(
        darkTheme = dark,
        colorScheme = scheme,
        typography = typography,
        content = content,
    )
}

@Composable
internal fun CouiCard(
    modifier: Modifier = Modifier,
    paddingDp: Int = 16,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CouiCardShape)
            .background(colorResource(R.color.surface))
            .padding(paddingDp.dp),
        content = content,
    )
}

@Composable
internal fun CouiText(
    text: String,
    size: Float = 15f,
    color: Color = colorResource(R.color.text),
    medium: Boolean = false,
    tabular: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            fontFamily = BeVietnamPro,
            fontSize = size.sp,
            fontWeight = if (medium) FontWeight.Medium else FontWeight.Normal,
            color = color,
            fontFeatureSettings = if (tabular) "tnum" else null,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
    )
}

@Composable
internal fun CouiHairline(
    startPaddingDp: Int = 0,
    endPaddingDp: Int = 0,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPaddingDp.dp, end = endPaddingDp.dp)
            .height(0.5.dp)
            .background(colorResource(R.color.divider)),
    )
}

@Composable
internal fun CouiTopBackBar(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val backDesc = stringResource(R.string.back)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colorResource(R.color.chip_unselected_bg))
                .semantics { contentDescription = backDesc }
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_arrow_back_oppo),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorResource(R.color.text)),
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        CouiText(
            text = title,
            size = 19f,
            medium = true,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
internal fun CouiPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val accent = colorResource(R.color.accent)
    val bad = colorResource(R.color.bad)
    val textColor = when {
        danger -> bad
        primary -> Color.White
        else -> colorResource(R.color.text)
    }
    val style = when {
        danger -> CouiButtonStyle.Transparent
        primary -> CouiButtonStyle.Primary
        else -> CouiButtonStyle.Secondary
    }
    Button(
        modifier = modifier,
        style = style,
        enabled = enabled,
        colors = if (primary) CouiButtonDefaults.primaryColors(accent) else CouiButtonDefaults.secondaryColors(),
        onClick = onClick,
    ) {
        CouiText(text = text, size = if (primary) 15f else 14f, color = textColor, medium = true, maxLines = 1)
    }
}

@Composable
internal fun CouiSwitchRow(
    label: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val muted = colorResource(R.color.muted)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            CouiText(
                text = label,
                size = 15f,
                medium = true,
                color = colorResource(R.color.text).copy(alpha = if (enabled) 1f else 0.45f),
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                CouiText(text = subtitle, size = 12f, color = muted)
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}

private class ViewScopedComposeOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    init {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    fun onAttached() {
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun onDetached() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    }
}

internal fun ComposeView.installFallbackOwners() {
    val target: View = (context as? Activity)?.window?.decorView ?: this
    if (target.findViewTreeLifecycleOwner() != null) return
    val owner = ViewScopedComposeOwner()
    target.setViewTreeLifecycleOwner(owner)
    target.setViewTreeSavedStateRegistryOwner(owner)
    if (target.isAttachedToWindow) owner.onAttached()
    target.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = owner.onAttached()
        override fun onViewDetachedFromWindow(v: View) {
            owner.onDetached()
            target.removeOnAttachStateChangeListener(this)
        }
    })
}

internal fun Context.couiComposeView(content: @Composable () -> Unit): ComposeView = ComposeView(this).apply {
    installFallbackOwners()
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    setContent { TetherCouiTheme(content) }
}

internal fun Context.couiSwitchRowComposeView(
    label: String,
    subtitle: String? = null,
    initialChecked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
): ComposeView = couiComposeView {
    var checked by remember { mutableStateOf(initialChecked) }
    CouiSwitchRow(
        label = label,
        subtitle = subtitle,
        checked = checked,
        enabled = enabled,
        onCheckedChange = {
            checked = it
            onCheckedChange(it)
        },
    )
}
