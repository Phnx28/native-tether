package app.tether.client.ui

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tether.client.R
import com.itos.coui.shape.CouiShape

internal data class ThreadMessageItem(
    val id: Long,
    val body: String,
    val isMine: Boolean,
    val timeText: String,
    val showTime: Boolean,
    val isFocused: Boolean,
    val isSelected: Boolean,
    val verifyCode: String?,
    val isStarred: Boolean,
    val isFailed: Boolean,
    val showUnreadBefore: Boolean = false,
)

internal data class ThreadScheduledItem(
    val id: String,
    val body: String,
    val labelText: String,
    val isFailed: Boolean,
)

/**
 * Pure COUI-Kit 17.0.3 Compose SMS thread view (API 31+ safe).
 */
@Composable
internal fun ThreadScreenContent(
    title: String,
    subtitle: String?,
    picking: Boolean,
    selectedCount: Int,
    allStarred: Boolean,
    messages: List<ThreadMessageItem>,
    scheduled: List<ThreadScheduledItem>,
    simLabel: String?,
    draft: String,
    onBack: () -> Unit,
    onCall: () -> Unit,
    onMore: () -> Unit,
    onCancelPick: () -> Unit,
    onPickCopy: () -> Unit,
    onPickStar: () -> Unit,
    onPickDelete: () -> Unit,
    onMessageClick: (ThreadMessageItem) -> Unit,
    onMessageLongClick: (ThreadMessageItem) -> Unit,
    onCopyCode: (String) -> Unit,
    onScheduledClick: (ThreadScheduledItem) -> Unit,
    onPickSim: () -> Unit,
    onSend: (String) -> Unit,
    onDraftChanged: (String) -> Unit,
) {
    val bg = colorResource(R.color.background)
    val surface = colorResource(R.color.surface)
    val text = colorResource(R.color.text)
    val muted = colorResource(R.color.muted)
    val accent = colorResource(R.color.accent)
    val bad = colorResource(R.color.bad)
    val warn = colorResource(R.color.warn)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg),
    ) {
        if (picking) {
            val selectedDesc = stringResource(R.string.recents_selected, selectedCount)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(surface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconAction(R.drawable.ic_close, stringResource(R.string.done_selecting), text, onCancelPick)
                Spacer(modifier = Modifier.width(8.dp))
                CouiText(
                    text = selectedDesc,
                    size = 17f,
                    medium = true,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = selectedDesc },
                )
                CircleIconAction(R.drawable.ic_copy, stringResource(R.string.copy), text, onPickCopy)
                CircleIconAction(
                    if (allStarred) R.drawable.ic_star else R.drawable.ic_star_border,
                    stringResource(if (allStarred) R.string.unstar else R.string.star),
                    if (allStarred) warn else text,
                    onPickStar,
                )
                CircleIconAction(R.drawable.ic_delete, stringResource(R.string.delete), bad, onPickDelete)
            }
        } else {
            CouiTopBackBar(
                title = title,
                onBack = onBack,
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!subtitle.isNullOrBlank()) {
                            CouiText(text = subtitle, size = 12f, color = muted, maxLines = 1)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        CircleIconAction(R.drawable.ic_call, stringResource(R.string.call), accent, onCall)
                        CircleIconAction(R.drawable.ic_more_vert, stringResource(R.string.more_options), text, onMore)
                    }
                },
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            messages.forEach { m ->
                if (m.showUnreadBefore) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CouiText(
                            text = stringResource(R.string.unread_messages),
                            size = 13f,
                            color = accent,
                            medium = true,
                        )
                    }
                }
                ThreadBubbleRow(
                    item = m,
                    picking = picking,
                    onClick = { onMessageClick(m) },
                    onLongClick = { onMessageLongClick(m) },
                    onCopyCode = onCopyCode,
                )
            }
            scheduled.forEach { s ->
                val stroke = if (s.isFailed) bad else accent
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 270.dp)
                            .clip(CouiShape(18.dp))
                            .border(1.5.dp, stroke, CouiShape(18.dp))
                            .background(surface)
                            .clickable { onScheduledClick(s) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        CouiText(text = s.body, size = 16f, color = text)
                        Spacer(modifier = Modifier.height(4.dp))
                        CouiText(text = s.labelText, size = 12f, color = stroke, medium = true)
                    }
                }
            }
        }

        // Floating capsule composer bar (API 31+ safe)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (simLabel != null) {
                CouiPillButton(
                    text = simLabel,
                    onClick = onPickSim,
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colorResource(R.color.compose_bg))
                    .border(1.dp, colorResource(R.color.card_stroke), RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (draft.isEmpty()) {
                        CouiText(
                            text = stringResource(R.string.text_message),
                            size = 16f,
                            color = muted,
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = onDraftChanged,
                        maxLines = 5,
                        cursorBrush = SolidColor(accent),
                        textStyle = TextStyle(
                            fontFamily = BeVietnamPro,
                            fontSize = 16.sp,
                            color = text,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (draft.isNotBlank()) {
                val sendDesc = stringResource(R.string.send)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .semantics { contentDescription = sendDesc }
                        .clickable { onSend(draft) },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_send_up),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(Color.White),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThreadBubbleRow(
    item: ThreadMessageItem,
    picking: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCopyCode: (String) -> Unit,
) {
    val bg = colorResource(if (item.isMine) R.color.bubble_out else R.color.bubble_in)
    val fg = if (item.isMine) Color.White else colorResource(R.color.text)
    val muted = colorResource(R.color.muted)
    val accent = colorResource(R.color.accent)
    val warn = colorResource(R.color.warn)
    val starredDesc = stringResource(R.string.starred)
    val rowTint = when {
        item.isSelected -> accent.copy(alpha = 0.15f)
        item.isFocused -> warn.copy(alpha = 0.18f)
        else -> Color.Transparent
    }
    val bubbleShape = if (item.isMine) {
        RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomStart = 20.dp,
            bottomEnd = if (item.showTime) 20.dp else 6.dp,
        )
    } else {
        RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomEnd = 20.dp,
            bottomStart = if (item.showTime) 20.dp else 6.dp,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowTint)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = if (item.isMine) Alignment.End else Alignment.Start,
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = if (item.isMine) Arrangement.End else Arrangement.Start,
        ) {
            if (item.isMine && item.showTime) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 6.dp, bottom = 2.dp),
                ) {
                    if (item.isStarred) {
                        Image(
                            painter = painterResource(R.drawable.ic_star),
                            contentDescription = starredDesc,
                            colorFilter = ColorFilter.tint(warn),
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                    }
                    CouiText(text = item.timeText, size = 11f, color = muted, tabular = true)
                }
            }
            Box(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .clip(bubbleShape)
                    .background(bg)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                CouiText(text = item.body, size = 16f, color = fg)
            }
            if (!item.isMine && item.showTime) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
                ) {
                    if (item.isStarred) {
                        Image(
                            painter = painterResource(R.drawable.ic_star),
                            contentDescription = starredDesc,
                            colorFilter = ColorFilter.tint(warn),
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                    }
                    CouiText(text = item.timeText, size = 11f, color = muted, tabular = true)
                }
            }
        }
        if (!item.isMine && !picking && item.verifyCode != null) {
            Spacer(modifier = Modifier.height(4.dp))
            CouiPillButton(
                text = stringResource(R.string.copy_code),
                onClick = { onCopyCode(item.verifyCode) },
            )
        }
    }
}

@Composable
private fun CircleIconAction(
    iconRes: Int,
    description: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Colours of a text bubble: ours on the accent colour, theirs on a card. */
internal object BubbleColors {
    fun text(mine: Boolean) = if (mine) android.R.color.white else R.color.text
    /** Links take the text colour on our outgoing bubbles (the accent there would hide them), the accent on theirs. */
    fun link(mine: Boolean) = if (mine) text(true) else R.color.accent
}

/** Exact Messages bubble width snapping formula (style.md §8.5 / §12.5, conversation_bubble_width_snap=10dp). */
internal fun snapBubbleWidth(contentWidth: Int, available: Int, snapPx: Int): Int {
    if (available <= 0) return contentWidth.coerceAtLeast(0)
    if (snapPx <= 0) return contentWidth.coerceIn(0, available)
    val rounded = ((contentWidth.coerceAtLeast(0) + snapPx - 1) / snapPx) * snapPx
    return minOf(available, rounded)
}
