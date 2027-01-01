package app.tether.client.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.tether.client.R
import com.itos.coui.shape.CouiShape

/** A live T9 / prefix match row shown above the dialpad sheet. */
data class KeypadMatchItem(
    val name: String,
    val number: String,
    val otherCount: Int = 0,
)

private data class DialKeySpec(
    val digit: String,
    val letters: String,
    val longPressChar: String? = null,
)

private val DialpadRows: List<List<DialKeySpec>> = listOf(
    listOf(
        DialKeySpec("1", "oo"),
        DialKeySpec("2", "ABC"),
        DialKeySpec("3", "DEF"),
    ),
    listOf(
        DialKeySpec("4", "GHI"),
        DialKeySpec("5", "JKL"),
        DialKeySpec("6", "MNO"),
    ),
    listOf(
        DialKeySpec("7", "PQRS"),
        DialKeySpec("8", "TUV"),
        DialKeySpec("9", "WXYZ"),
    ),
    listOf(
        DialKeySpec("*", ","),
        DialKeySpec("0", "+", longPressChar = "+"),
        DialKeySpec("#", ";"),
    ),
)

/**
 * Pure COUI-Kit Compose dialpad sheet matching the Oppo Find X9 Pro Phone dialpad:
 * top typed-number readout, live match list, floating rounded-top glass-style sheet,
 * 4x3 Be Vietnam Pro keypad grid, and Hide / Call / Backspace action row.
 */
internal fun Context.createKeypadSheetComposeView(
    initialDigits: String,
    matchesFor: (String) -> List<KeypadMatchItem>,
    onMatchClick: (KeypadMatchItem) -> Unit,
    onMatchMore: (KeypadMatchItem) -> Unit,
    onCall: (String) -> Unit,
    onHide: () -> Unit,
): ComposeView = couiComposeView {
    KeypadSheetContent(
        initialDigits = initialDigits,
        matchesFor = matchesFor,
        onMatchClick = onMatchClick,
        onMatchMore = onMatchMore,
        onCall = onCall,
        onHide = onHide,
    )
}

@Composable
private fun KeypadSheetContent(
    initialDigits: String,
    matchesFor: (String) -> List<KeypadMatchItem>,
    onMatchClick: (KeypadMatchItem) -> Unit,
    onMatchMore: (KeypadMatchItem) -> Unit,
    onCall: (String) -> Unit,
    onHide: () -> Unit,
) {
    var digits by remember(initialDigits) { mutableStateOf(initialDigits) }
    val matches = remember(digits, matchesFor) { matchesFor(digits) }

    val background = colorResource(R.color.background)
    val sheetBg = colorResource(R.color.sheet_bg)
    val cardStroke = colorResource(R.color.card_stroke)
    val shadowSoft = colorResource(R.color.shadow_soft)
    val handleColor = colorResource(R.color.press_overlay)
    val textColor = colorResource(R.color.text)
    val mutedColor = colorResource(R.color.muted)
    val keyHeight: Dp = if (LocalConfiguration.current.screenHeightDp < 690) 52.dp else 58.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(background),
    ) {
        // Top typed-number display (32sp medium tabular numerals, auto-shrink/ellipsis).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 24.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            val numberFontSize = when {
                digits.length <= 12 -> 32f
                digits.length <= 16 -> 27f
                digits.length <= 20 -> 23f
                else -> 20f
            }
            CouiText(
                text = digits,
                size = numberFontSize,
                color = textColor,
                medium = true,
                tabular = true,
                maxLines = 1,
                modifier = Modifier.semantics {
                    contentDescription = digits
                },
            )
        }

        // Live match list above the floating dialpad sheet.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            if (matches.isNotEmpty()) {
                CouiCard(paddingDp = 0) {
                    matches.forEachIndexed { index, item ->
                        if (index > 0) {
                            CouiHairline(startPaddingDp = 16, endPaddingDp = 16)
                        }
                        KeypadMatchRow(
                            item = item,
                            textColor = textColor,
                            mutedColor = mutedColor,
                            onClick = { onMatchClick(item) },
                            onMore = { onMatchMore(item) },
                        )
                    }
                }
            }
        }

        // Floating glass-style rounded-top sheet.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .shadow(
                    elevation = 16.dp,
                    shape = CouiSheetShape,
                    ambientColor = shadowSoft,
                    spotColor = shadowSoft,
                )
                .clip(CouiSheetShape)
                .background(sheetBg)
                .border(1.dp, cardStroke, CouiSheetShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(
                    start = 18.dp,
                    top = 12.dp,
                    end = 18.dp,
                    bottom = (Coui.NAV_HEIGHT + Coui.NAV_MARGIN_B + 14).dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 36x4dp drag handle pill.
            Box(
                modifier = Modifier
                    .padding(top = 2.dp, bottom = 10.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(handleColor)
                    .clickable(onClick = onHide),
            )

            // 4x3 dialpad grid kept strictly LTR across locales.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DialpadRows.forEach { rowKeys ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowKeys.forEach { key ->
                                DialpadKeyButton(
                                    spec = key,
                                    height = keyHeight,
                                    modifier = Modifier.weight(1f),
                                    onTap = { digits += key.digit },
                                    onLongPress = key.longPressChar?.let { ch ->
                                        { digits += ch }
                                    },
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    // Bottom action row: Hide | Call pill | Backspace.
                    DialpadActionRow(
                        height = keyHeight,
                        onHide = onHide,
                        onCall = { onCall(digits) },
                        onBackspace = {
                            if (digits.isNotEmpty()) {
                                digits = digits.dropLast(1)
                            }
                        },
                        onClearAll = { digits = "" },
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun KeypadMatchRow(
    item: KeypadMatchItem,
    textColor: Color,
    mutedColor: Color,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    val chipBg = colorResource(R.color.chip_unselected_bg)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            CouiText(
                text = item.name.ifBlank { item.number },
                size = 15f,
                color = textColor,
                medium = true,
                maxLines = 1,
            )
            if (item.name.isNotBlank() && item.number.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                CouiText(
                    text = item.number,
                    size = 13f,
                    color = mutedColor,
                    tabular = true,
                    maxLines = 1,
                )
            }
        }
        if (item.otherCount > 0) {
            Spacer(modifier = Modifier.width(8.dp))
            val moreLabel = pluralStringResource(
                R.plurals.keypad_more_contacts,
                item.otherCount,
                item.otherCount,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(chipBg)
                    .clickable(onClick = onMore)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                CouiText(
                    text = moreLabel,
                    size = 11f,
                    color = mutedColor,
                    medium = true,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DialpadKeyButton(
    spec: DialKeySpec,
    height: Dp,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onLongPress: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val keyBg = colorResource(R.color.dial_key_bg)
    val keyStroke = colorResource(R.color.dial_key_stroke)
    val textColor = colorResource(R.color.text)
    val mutedColor = colorResource(R.color.muted)
    val keyShape = remember(height) { CouiShape(height / 2) }
    val desc = if (spec.letters.isNotEmpty()) "${spec.digit}, ${spec.letters}" else spec.digit

    Box(
        modifier = modifier
            .height(height)
            .clip(keyShape)
            .background(keyBg)
            .border(1.dp, keyStroke, keyShape)
            .semantics { contentDescription = desc }
            .combinedClickable(
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTap()
                },
                onLongClick = onLongPress?.let { action ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        action()
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CouiText(
                text = spec.digit,
                size = 24f,
                color = textColor,
                medium = true,
                tabular = true,
                maxLines = 1,
            )
            if (spec.letters.isNotEmpty()) {
                CouiText(
                    text = spec.letters,
                    size = 10f,
                    color = mutedColor,
                    medium = true,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DialpadActionRow(
    height: Dp,
    onHide: () -> Unit,
    onCall: () -> Unit,
    onBackspace: () -> Unit,
    onClearAll: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val pillShape = remember(height) { CouiShape(height / 2) }
    val keyBg = colorResource(R.color.dial_key_bg)
    val keyStroke = colorResource(R.color.dial_key_stroke)
    val textColor = colorResource(R.color.text)
    val callGreen = colorResource(R.color.call_green)
    val callStart = colorResource(R.color.call_gradient_start)
    val callMid = colorResource(R.color.call_gradient_middle)
    val callEnd = colorResource(R.color.call_gradient_end)
    val white = colorResource(R.color.mask_white)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Hide keypad button.
        Box(
            modifier = Modifier
                .weight(1f)
                .height(height)
                .clip(pillShape)
                .background(keyBg)
                .border(1.dp, keyStroke, pillShape)
                .semantics { contentDescription = "Hide" }
                .clickable(
                    role = Role.Button,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onHide()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_dialpad),
                contentDescription = null,
                colorFilter = ColorFilter.tint(textColor),
                modifier = Modifier.size(22.dp),
            )
        }

        // Glowing green Call pill with WHITE phone icon.
        Box(
            modifier = Modifier
                .weight(1.3f)
                .height(height)
                .shadow(
                    elevation = 10.dp,
                    shape = pillShape,
                    ambientColor = callGreen,
                    spotColor = callGreen,
                )
                .clip(pillShape)
                .background(callGreen)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(callStart, callMid, callEnd),
                    ),
                )
                .semantics { contentDescription = "Call" }
                .clickable(
                    role = Role.Button,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCall()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_call),
                contentDescription = null,
                colorFilter = ColorFilter.tint(white),
                modifier = Modifier.size(24.dp),
            )
        }

        // Backspace button with long-press clear.
        val backDesc = stringResource(R.string.delete_digit)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(height)
                .clip(pillShape)
                .background(keyBg)
                .border(1.dp, keyStroke, pillShape)
                .semantics { contentDescription = backDesc }
                .combinedClickable(
                    role = Role.Button,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onBackspace()
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onClearAll()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_backspace),
                contentDescription = null,
                colorFilter = ColorFilter.tint(textColor),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
