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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tether.client.R
import java.util.Locale

data class ChatChipItem(
    val key: String,
    val label: String,
    val selected: Boolean,
)

data class ConversationRowItem(
    val thread: Long,
    val address: String,
    val name: String,
    val snippet: String,
    val dateText: String,
    val unreadCount: Int,
    val isPinned: Boolean,
    val isMuted: Boolean,
    val isSelected: Boolean,
    val isKnown: Boolean,
)

private val AvatarColorResources = intArrayOf(
    R.color.avatar_sky_blue,
    R.color.avatar_terracotta,
    R.color.avatar_periwinkle,
    R.color.avatar_amber,
    R.color.avatar_sage,
    R.color.avatar_lavender,
    R.color.avatar_teal,
    R.color.avatar_rose,
)

internal fun Context.createMessagesComposeView(
    chips: List<ChatChipItem>,
    onChipClick: (ChatChipItem) -> Unit,
    onChipLongClick: (ChatChipItem) -> Unit,
    conversations: List<ConversationRowItem>,
    picking: Boolean,
    selectedCount: Int,
    emptyText: String,
    onConversationClick: (ConversationRowItem) -> Unit,
    onConversationLongClick: (ConversationRowItem) -> Unit,
    onCancelPick: () -> Unit,
    onPickMore: () -> Unit,
    onNewMessage: () -> Unit,
): ComposeView = couiComposeView {
    MessagesTabScreen(
        chips = chips,
        onChipClick = onChipClick,
        onChipLongClick = onChipLongClick,
        conversations = conversations,
        picking = picking,
        selectedCount = selectedCount,
        emptyText = emptyText,
        onConversationClick = onConversationClick,
        onConversationLongClick = onConversationLongClick,
        onCancelPick = onCancelPick,
        onPickMore = onPickMore,
        onNewMessage = onNewMessage,
    )
}

@Composable
private fun MessagesTabScreen(
    chips: List<ChatChipItem>,
    onChipClick: (ChatChipItem) -> Unit,
    onChipLongClick: (ChatChipItem) -> Unit,
    conversations: List<ConversationRowItem>,
    picking: Boolean,
    selectedCount: Int,
    emptyText: String,
    onConversationClick: (ConversationRowItem) -> Unit,
    onConversationLongClick: (ConversationRowItem) -> Unit,
    onCancelPick: () -> Unit,
    onPickMore: () -> Unit,
    onNewMessage: () -> Unit,
) {
    val background = colorResource(R.color.background)
    val muted = colorResource(R.color.muted)
    val newMessageDesc = stringResource(R.string.new_message)
    val bottomBarInset = (Coui.NAV_HEIGHT + Coui.NAV_MARGIN_B + 16).dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (picking) {
                SelectionBar(
                    selectedCount = selectedCount,
                    onCancelPick = onCancelPick,
                    onPickMore = onPickMore,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            } else if (chips.isNotEmpty()) {
                MessagesChipRow(
                    chips = chips,
                    onChipClick = onChipClick,
                    onChipLongClick = onChipLongClick,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (conversations.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CouiText(
                            text = emptyText,
                            size = 16f,
                            color = muted,
                            modifier = Modifier.semantics { contentDescription = emptyText },
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = Coui.MESSAGE_LIST_TOP_PADDING.dp,
                            bottom = (Coui.NAV_HEIGHT + Coui.NAV_MARGIN_B + 84).dp,
                        ),
                    ) {
                        itemsIndexed(
                            items = conversations,
                            key = { _, item -> item.thread },
                        ) { index, item ->
                            val isFirst = index == 0
                            val isLast = index == conversations.lastIndex
                            val shape = when {
                                isFirst && isLast -> CouiCardShape
                                isFirst -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                                isLast -> RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)
                                else -> RoundedCornerShape(0.dp)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(colorResource(R.color.surface)),
                            ) {
                                ConversationRow(
                                    item = item,
                                    picking = picking,
                                    onClick = { onConversationClick(item) },
                                    onLongClick = { onConversationLongClick(item) },
                                )
                                if (!isLast) {
                                    CouiHairline(startPaddingDp = 76, endPaddingDp = 16)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!picking) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = bottomBarInset)
                    .size(56.dp)
                    .shadow(elevation = 10.dp, shape = CircleShape)
                    .clip(CircleShape)
                    .background(colorResource(R.color.msg_fab_bg))
                    .semantics {
                        contentDescription = newMessageDesc
                        role = Role.Button
                    }
                    .clickable(onClick = onNewMessage),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_add_oppo),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(Color.White),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun MessagesChipRow(
    chips: List<ChatChipItem>,
    onChipClick: (ChatChipItem) -> Unit,
    onChipLongClick: (ChatChipItem) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(
            items = chips,
            key = { it.key },
        ) { chip ->
            MessageChip(
                chip = chip,
                onClick = { onChipClick(chip) },
                onLongClick = { onChipLongClick(chip) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageChip(
    chip: ChatChipItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val bgColor = if (chip.selected) {
        colorResource(R.color.accent)
    } else {
        colorResource(R.color.chip_unselected_bg)
    }
    val textColor = if (chip.selected) {
        Color.White
    } else {
        colorResource(R.color.text)
    }

    Box(
        modifier = Modifier
            .height(32.dp)
            .defaultMinSize(minWidth = 32.dp)
            .clip(CircleShape)
            .background(bgColor)
            .semantics {
                contentDescription = chip.label
                selected = chip.selected
                role = Role.Tab
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        CouiText(
            text = chip.label,
            size = 14f,
            color = textColor,
            medium = true,
            maxLines = 1,
        )
    }
}

@Composable
private fun SelectionBar(
    selectedCount: Int,
    onCancelPick: () -> Unit,
    onPickMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val closeDesc = stringResource(R.string.done_selecting)
    val selectedText = stringResource(R.string.recents_selected, selectedCount)
    val moreLabel = stringResource(R.string.more_options)
    val text = colorResource(R.color.text)

    CouiCard(
        modifier = modifier,
        paddingDp = 8,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .semantics {
                        contentDescription = closeDesc
                        role = Role.Button
                    }
                    .clickable(onClick = onCancelPick),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(text),
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            CouiText(
                text = selectedText,
                size = 16f,
                medium = true,
                tabular = true,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = selectedText },
            )
            Spacer(modifier = Modifier.width(8.dp))
            CouiPillButton(
                text = moreLabel,
                onClick = onPickMore,
                modifier = Modifier.semantics { contentDescription = moreLabel },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    item: ConversationRowItem,
    picking: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val text = colorResource(R.color.text)
    val muted = colorResource(R.color.muted)
    val accent = colorResource(R.color.accent)
    val unread = item.unreadCount > 0
    val rowBg = if (item.isSelected) {
        colorResource(R.color.container8)
    } else {
        Color.Transparent
    }
    val displayName = item.name.ifBlank { item.address }
    val unreadLabel = if (unread) stringResource(R.string.unread_n, item.unreadCount) else ""
    val rowDesc = buildString {
        append(displayName)
        if (unreadLabel.isNotEmpty()) {
            append(", ")
            append(unreadLabel)
        }
        if (item.dateText.isNotBlank()) {
            append(", ")
            append(item.dateText)
        }
        if (item.snippet.isNotBlank()) {
            append(", ")
            append(item.snippet)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = Coui.CONV_ROW_HEIGHT.dp)
            .background(rowBg)
            .semantics(mergeDescendants = true) {
                contentDescription = rowDesc
                if (picking) selected = item.isSelected
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConversationAvatar(
            item = item,
            displayName = displayName,
            picking = picking,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CouiText(
                    text = displayName,
                    size = Coui.CONV_NAME_TEXT_SP,
                    color = text,
                    medium = true,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (item.isPinned) {
                        Image(
                            painter = painterResource(R.drawable.ic_pin_oppo),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(accent),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (item.isMuted) {
                        Image(
                            painter = painterResource(R.drawable.ic_notifications_off),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(muted),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (item.dateText.isNotBlank()) {
                        CouiText(
                            text = item.dateText,
                            size = Coui.CONV_SECONDARY_TEXT_SP,
                            color = muted,
                            tabular = true,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            BasicText(
                text = item.snippet,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = BeVietnamPro,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = if (unread) FontWeight.Medium else FontWeight.Normal,
                    color = if (unread) text else muted,
                    textDirection = TextDirection.Content,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
        }
    }
}

@Composable
private fun ConversationAvatar(
    item: ConversationRowItem,
    displayName: String,
    picking: Boolean,
) {
    val accent = colorResource(R.color.accent)
    val muted = colorResource(R.color.muted)
    val surface = colorResource(R.color.surface)
    val unreadRed = colorResource(R.color.unread_red)
    val unknownColor = colorResource(R.color.avatar_unknown)
    val colorIndex = (item.address.hashCode() and 0x7fffffff) % AvatarColorResources.size
    val knownAvatarColor = colorResource(AvatarColorResources[colorIndex])
    val initial = displayName.trim().firstOrNull()?.uppercase(Locale.getDefault()) ?: ""

    Box(modifier = Modifier.size(48.dp)) {
        when {
            picking -> {
                Box(
                    modifier = Modifier
                        .size(48.dp)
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
                            colorFilter = ColorFilter.tint(Color.White),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            !item.isKnown || initial.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(unknownColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_person),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(Color.White),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            else -> {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(knownAvatarColor),
                    contentAlignment = Alignment.Center,
                ) {
                    CouiText(
                        text = initial,
                        size = 18f,
                        color = Color.White,
                        medium = true,
                        maxLines = 1,
                    )
                }
            }
        }

        if (item.unreadCount > 0 && !picking) {
            val badgeText = if (item.unreadCount > 99) "99+" else item.unreadCount.toString()
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 3.dp, y = (-3).dp)
                    .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                    .clip(CircleShape)
                    .background(unreadRed)
                    .border(width = 2.dp, color = surface, shape = CircleShape)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                CouiText(
                    text = badgeText,
                    size = 11f,
                    color = Color.White,
                    medium = true,
                    tabular = true,
                    maxLines = 1,
                )
            }
        }
    }
}
