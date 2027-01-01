package app.tether.client.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tether.client.R

data class RecentRowItem(
    val key: String,
    val dayLabel: String,
    val name: String,
    val number: String,
    val count: Int,
    val timeText: String,
    val type: String,
    val simLabel: String?,
    val isMissed: Boolean,
    val isSelected: Boolean,
    val isExpanded: Boolean,
)

internal fun Context.createRecentsComposeView(
    items: List<RecentRowItem>,
    picking: Boolean,
    selectedCount: Int,
    emptyText: String,
    onRowClick: (RecentRowItem) -> Unit,
    onRowLongClick: (RecentRowItem) -> Unit,
    onCall: (RecentRowItem) -> Unit,
    onMessage: (RecentRowItem) -> Unit,
    onInfo: (RecentRowItem) -> Unit,
    onCancelPick: () -> Unit,
    onDeletePicked: () -> Unit,
    onClearAll: () -> Unit,
    onOpenKeypad: () -> Unit,
): ComposeView = couiComposeView {
    RecentsTabContent(
        items = items,
        picking = picking,
        selectedCount = selectedCount,
        emptyText = emptyText,
        onRowClick = onRowClick,
        onRowLongClick = onRowLongClick,
        onCall = onCall,
        onMessage = onMessage,
        onInfo = onInfo,
        onCancelPick = onCancelPick,
        onDeletePicked = onDeletePicked,
        onClearAll = onClearAll,
        onOpenKeypad = onOpenKeypad,
    )
}

@Composable
private fun RecentsTabContent(
    items: List<RecentRowItem>,
    picking: Boolean,
    selectedCount: Int,
    emptyText: String,
    onRowClick: (RecentRowItem) -> Unit,
    onRowLongClick: (RecentRowItem) -> Unit,
    onCall: (RecentRowItem) -> Unit,
    onMessage: (RecentRowItem) -> Unit,
    onInfo: (RecentRowItem) -> Unit,
    onCancelPick: () -> Unit,
    onDeletePicked: () -> Unit,
    onClearAll: () -> Unit,
    onOpenKeypad: () -> Unit,
) {
    val background = colorResource(R.color.background)
    val accent = colorResource(R.color.accent)
    val muted = colorResource(R.color.muted)
    val maskWhite = colorResource(R.color.mask_white)
    val keypadDesc = stringResource(R.string.tab_keypad)

    val grouped = remember(items) {
        items.groupBy { it.dayLabel }.entries.toList()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (picking) {
                RecentsSelectionBar(
                    selectedCount = selectedCount,
                    onCancelPick = onCancelPick,
                    onDeletePicked = onDeletePicked,
                )
            }

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            painter = painterResource(R.drawable.ic_history),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(muted),
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        CouiText(
                            text = emptyText,
                            size = 15f,
                            color = muted,
                            modifier = Modifier.semantics { contentDescription = emptyText },
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 96.dp,
                    ),
                ) {
                    grouped.forEachIndexed { groupIndex, (dayLabel, dayItems) ->
                        item(key = "header_$groupIndex:$dayLabel") {
                            val clearAllText = stringResource(R.string.clear_all)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = 6.dp,
                                        end = 6.dp,
                                        top = if (groupIndex == 0) 4.dp else 16.dp,
                                        bottom = 6.dp,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CouiText(
                                    text = dayLabel.uppercase(),
                                    size = 12f,
                                    color = accent,
                                    medium = true,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f),
                                )
                                if (groupIndex == 0 && !picking) {
                                    CouiText(
                                        text = clearAllText,
                                        size = 12f,
                                        color = muted,
                                        medium = true,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(onClick = onClearAll)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                            .semantics { contentDescription = clearAllText },
                                    )
                                }
                            }
                        }

                        item(key = "card_$groupIndex:$dayLabel") {
                            CouiCard(paddingDp = 0) {
                                dayItems.forEachIndexed { rowIndex, item ->
                                    if (rowIndex > 0) {
                                        CouiHairline(startPaddingDp = 70, endPaddingDp = 16)
                                    }
                                    RecentRow(
                                        item = item,
                                        picking = picking,
                                        onClick = { onRowClick(item) },
                                        onLongClick = { onRowLongClick(item) },
                                        onCall = { onCall(item) },
                                        onMessage = { onMessage(item) },
                                        onInfo = { onInfo(item) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = (Coui.NAV_HEIGHT + Coui.NAV_MARGIN_B + 16).dp)
                .size(56.dp)
                .shadow(elevation = 6.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(accent)
                .semantics { contentDescription = keypadDesc }
                .clickable(onClick = onOpenKeypad),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_dialpad),
                contentDescription = null,
                colorFilter = ColorFilter.tint(maskWhite),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun RecentsSelectionBar(
    selectedCount: Int,
    onCancelPick: () -> Unit,
    onDeletePicked: () -> Unit,
) {
    val text = colorResource(R.color.text)
    val chipBg = colorResource(R.color.chip_unselected_bg)
    val cancelDesc = stringResource(R.string.done_selecting)
    val countText = stringResource(R.string.recents_selected, selectedCount)
    val deleteText = stringResource(R.string.delete)

    CouiCard(
        paddingDp = 10,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(chipBg)
                    .semantics { contentDescription = cancelDesc }
                    .clickable(onClick = onCancelPick),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(text),
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            CouiText(
                text = countText,
                size = 15f,
                medium = true,
                tabular = true,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            CouiPillButton(
                text = deleteText,
                danger = true,
                enabled = selectedCount > 0,
                onClick = onDeletePicked,
                modifier = Modifier.semantics { contentDescription = deleteText },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentRow(
    item: RecentRowItem,
    picking: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCall: () -> Unit,
    onMessage: () -> Unit,
    onInfo: () -> Unit,
) {
    val text = colorResource(R.color.text)
    val muted = colorResource(R.color.muted)
    val accent = colorResource(R.color.accent)
    val missedRed = colorResource(R.color.missed_red)
    val selectedBg = colorResource(R.color.connected_surface)
    val maskWhite = colorResource(R.color.mask_white)

    val displayName = item.name.ifBlank { item.number }
    val (typeIconRes, typeLabelRes, typeIsAlert) = callTypeMeta(item.type)
    val typeLabel = stringResource(typeLabelRes)
    val tintMissed = item.isMissed || typeIsAlert
    val rowBg = if (item.isSelected) selectedBg else colorResource(R.color.surface)
    val selectedLabel = if (item.isSelected) {
        stringResource(R.string.recents_selected, item.count.coerceAtLeast(1))
    } else {
        null
    }
    val rowDescription = listOfNotNull(
        selectedLabel,
        displayName,
        typeLabel,
        item.count.takeIf { it > 1 }?.toString(),
        item.simLabel?.takeIf { it.isNotBlank() },
        item.timeText.takeIf { it.isNotBlank() },
    ).joinToString(", ")
    val moreOptionsDesc = stringResource(R.string.more_options)
    val callDesc = stringResource(R.string.call_number, displayName)
    val messageDesc = stringResource(R.string.message_number, displayName)
    val infoDesc = moreOptionsDesc

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = rowDescription }
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (picking) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .then(
                                if (item.isSelected) {
                                    Modifier.background(accent)
                                } else {
                                    Modifier.border(width = 2.dp, color = muted, shape = CircleShape)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (item.isSelected) {
                            Image(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(maskWhite),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                } else {
                    RecentAvatar(label = displayName)
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CouiText(
                        text = displayName,
                        size = 16f,
                        color = if (tintMissed) missedRed else text,
                        medium = true,
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.count > 1) {
                        Spacer(modifier = Modifier.width(4.dp))
                        CouiText(
                            text = "(${item.count})",
                            size = 15f,
                            color = muted,
                            tabular = true,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(typeIconRes),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(if (tintMissed) missedRed else muted),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    val subtitle = buildString {
                        if (item.number.isNotBlank()) append(item.number) else append(typeLabel)
                        if (!item.simLabel.isNullOrBlank()) {
                            append(" · ")
                            append(item.simLabel)
                        }
                    }
                    CouiText(
                        text = subtitle,
                        size = 13f,
                        color = muted,
                        tabular = true,
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                CouiText(
                    text = item.timeText,
                    size = 13f,
                    color = muted,
                    tabular = true,
                    maxLines = 1,
                )
                if (!picking) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .semantics { contentDescription = moreOptionsDesc }
                            .clickable(onClick = onInfo),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_info_circle),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(muted),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = item.isExpanded && !picking) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 70.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CouiPillButton(
                    text = stringResource(R.string.call),
                    primary = true,
                    onClick = onCall,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = callDesc },
                )
                CouiPillButton(
                    text = stringResource(R.string.message),
                    onClick = onMessage,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = messageDesc },
                )
                CouiPillButton(
                    text = "Info",
                    onClick = onInfo,
                    modifier = Modifier.semantics { contentDescription = infoDesc },
                )
            }
        }
    }
}

@Composable
private fun RecentAvatar(label: String) {
    val avatarColors = listOf(
        R.color.avatar_sky_blue,
        R.color.avatar_terracotta,
        R.color.avatar_periwinkle,
        R.color.avatar_amber,
        R.color.avatar_sage,
        R.color.avatar_lavender,
        R.color.avatar_teal,
        R.color.avatar_rose,
    )
    val initial = label.trim().firstOrNull { it.isLetter() }?.uppercaseChar()?.toString()
    val bgColorRes = if (initial == null) {
        R.color.avatar_unknown
    } else {
        avatarColors[(label.hashCode() and 0x7fffffff) % avatarColors.size]
    }
    val maskWhite = colorResource(R.color.mask_white)

    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(colorResource(bgColorRes)),
        contentAlignment = Alignment.Center,
    ) {
        if (initial != null) {
            CouiText(
                text = initial,
                size = 16f,
                color = maskWhite,
                medium = true,
                maxLines = 1,
            )
        } else {
            Image(
                painter = painterResource(R.drawable.ic_person),
                contentDescription = null,
                colorFilter = ColorFilter.tint(maskWhite),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private data class CallTypeMeta(
    val iconRes: Int,
    val labelRes: Int,
    val isAlert: Boolean,
)

private fun callTypeMeta(type: String): CallTypeMeta = when (type.lowercase()) {
    "2", "out", "outgoing" -> CallTypeMeta(R.drawable.ic_call_made, R.string.call_out, isAlert = false)
    "3", "missed" -> CallTypeMeta(R.drawable.ic_call_missed, R.string.call_missed, isAlert = true)
    "5", "declined", "rejected" -> CallTypeMeta(R.drawable.ic_call_declined, R.string.call_declined, isAlert = true)
    "6", "blocked" -> CallTypeMeta(R.drawable.ic_block, R.string.call_blocked, isAlert = false)
    else -> CallTypeMeta(R.drawable.ic_call_received, R.string.call_in, isAlert = false)
}
