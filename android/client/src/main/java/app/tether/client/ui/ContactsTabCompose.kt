package app.tether.client.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tether.client.R
import kotlinx.coroutines.launch

data class ContactRowItem(
    val id: String,
    val section: String,
    val name: String,
    val subtitle: String?,
    val isStarred: Boolean,
)

private data class ContactSection(
    val key: String,
    val contacts: List<ContactRowItem>,
)

private fun groupContactsBySection(items: List<ContactRowItem>): List<ContactSection> {
    if (items.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<ContactRowItem>>()
    for (item in items) {
        val normalized = item.section.trim().ifEmpty { "#" }.let { raw ->
            when {
                raw == "★" || raw == "☆" -> "★"
                raw.length == 1 && raw[0].isLetter() -> raw.uppercase()
                raw == "#" -> "#"
                else -> raw.uppercase()
            }
        }
        grouped.getOrPut(normalized) { ArrayList() }.add(item)
    }
    return grouped.entries
        .sortedWith(compareBy({ sectionSortRank(it.key) }, { it.key }))
        .map { (key, list) -> ContactSection(key = key, contacts = list) }
}

private fun sectionSortRank(key: String): Int = when {
    key == "★" -> 0
    key == "#" -> 2
    key.length == 1 && key[0].isLetter() -> 1
    else -> 3
}

private fun contactInitials(name: String): Pair<String, Boolean> {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?" to false
    val parts = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val letters = parts.mapNotNull { part ->
        part.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
    }
    if (letters.isEmpty()) return "?" to false
    val initials = if (letters.size >= 2) {
        "${letters[0]}${letters[1]}"
    } else {
        letters[0].toString()
    }
    return initials to true
}

/**
 * Pure COUI-Kit 17.0.3 Compose Contacts tab: full-bleed grouped [LazyColumn] with accent section
 * headers, squircle section cards, circular initials avatars, right-edge A–Z fast-scroll rail,
 * and floating green "+" action button.
 */
internal fun Context.createContactsComposeView(
    items: List<ContactRowItem>,
    emptyText: String,
    onContactClick: (ContactRowItem) -> Unit,
    onAddContact: () -> Unit,
): ComposeView = couiComposeView {
    val sections = remember(items) { groupContactsBySection(items) }
    val sectionKeys = remember(sections) { sections.map { it.key } }
    val showRail = sections.size > 1
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var activeSection by remember { mutableStateOf<String?>(null) }

    val background = colorResource(R.color.background)
    val surface = colorResource(R.color.surface)
    val accent = colorResource(R.color.accent)
    val muted = colorResource(R.color.muted)
    val avatarMuted = colorResource(R.color.avatar_muted)
    val warn = colorResource(R.color.warn)
    val fabBg = colorResource(R.color.call_green)
    val addDesc = stringResource(R.string.new_contact)
    val fabBottomMargin = Coui.NAV_HEIGHT + Coui.NAV_MARGIN_B + 16

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background),
    ) {
        if (sections.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp)
                    .padding(bottom = (fabBottomMargin + 56).dp),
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
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = "Contacts list" },
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = if (showRail) 28.dp else 16.dp,
                    top = 8.dp,
                    bottom = (fabBottomMargin + 56 + 16).dp,
                ),
            ) {
                itemsIndexed(
                    items = sections,
                    key = { _, section -> "section-${section.key}" },
                ) { _, section ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    ) {
                        CouiText(
                            text = section.key,
                            size = if (section.key == "★") 14f else 13f,
                            color = accent,
                            medium = true,
                            maxLines = 1,
                            modifier = Modifier
                                .padding(start = 16.dp, top = 6.dp, bottom = 6.dp)
                                .semantics {
                                    contentDescription = if (section.key == "★") {
                                        "Favourites section"
                                    } else {
                                        "Section ${section.key}"
                                    }
                                },
                        )
                        CouiCard(paddingDp = 0) {
                            section.contacts.forEachIndexed { index, contact ->
                                if (index > 0) {
                                    CouiHairline(startPaddingDp = 72, endPaddingDp = 16)
                                }
                                ContactRow(
                                    contact = contact,
                                    accent = accent,
                                    avatarMuted = avatarMuted,
                                    muted = muted,
                                    warn = warn,
                                    onClick = { onContactClick(contact) },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showRail) {
            FastScrollRail(
                sectionKeys = sectionKeys,
                activeSection = activeSection,
                accent = accent,
                muted = muted,
                onSelectSection = { index, key ->
                    activeSection = key
                    scope.launch {
                        listState.scrollToItem(index)
                    }
                },
                onRelease = {
                    activeSection = null
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(top = 8.dp, bottom = (fabBottomMargin + 56 + 16).dp, end = 2.dp),
            )
        }

        activeSection?.let { letter ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .clip(CouiCardShape)
                    .background(surface.copy(alpha = 0.94f)),
                contentAlignment = Alignment.Center,
            ) {
                CouiText(
                    text = letter,
                    size = 28f,
                    color = accent,
                    medium = true,
                    maxLines = 1,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = fabBottomMargin.dp)
                .size(56.dp)
                .clip(CircleShape)
                .background(fabBg)
                .semantics {
                    contentDescription = addDesc
                    role = Role.Button
                }
                .clickable(onClick = onAddContact),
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

@Composable
private fun ContactRow(
    contact: ContactRowItem,
    accent: Color,
    avatarMuted: Color,
    muted: Color,
    warn: Color,
    onClick: () -> Unit,
) {
    val (initials, isKnown) = remember(contact.name) { contactInitials(contact.name) }
    val displayName = contact.name.ifBlank { contact.subtitle.orEmpty().ifBlank { "?" } }
    val rowDescription = remember(contact) {
        buildString {
            append(displayName)
            if (!contact.subtitle.isNullOrBlank() && contact.subtitle != displayName) {
                append(", ")
                append(contact.subtitle)
            }
            if (contact.isStarred) {
                append(", starred")
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Coui.CONTACT_ROW_HEIGHT.dp)
            .semantics { contentDescription = rowDescription }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (isKnown) accent else avatarMuted),
            contentAlignment = Alignment.Center,
        ) {
            CouiText(
                text = initials,
                size = if (initials.length > 1) 14f else 16f,
                color = Color.White,
                medium = true,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            CouiText(
                text = displayName,
                size = 16f,
                medium = true,
                maxLines = 1,
            )
            if (!contact.subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                CouiText(
                    text = contact.subtitle,
                    size = 13f,
                    color = muted,
                    maxLines = 1,
                )
            }
        }
        if (contact.isStarred) {
            Spacer(modifier = Modifier.width(8.dp))
            Image(
                painter = painterResource(R.drawable.ic_star),
                contentDescription = null,
                colorFilter = ColorFilter.tint(warn),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun FastScrollRail(
    sectionKeys: List<String>,
    activeSection: String?,
    accent: Color,
    muted: Color,
    onSelectSection: (index: Int, key: String) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var railHeightPx by remember { mutableIntStateOf(0) }
    val count = sectionKeys.size

    Column(
        modifier = modifier
            .width(24.dp)
            .fillMaxHeight()
            .onSizeChanged { railHeightPx = it.height }
            .semantics { contentDescription = "Alphabet fast scroll rail" }
            .pointerInput(sectionKeys) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var lastIndex = -1
                    fun jumpForY(y: Float) {
                        val height = railHeightPx
                        if (height <= 0 || count == 0) return
                        val idx = ((y / height.toFloat()) * count)
                            .toInt()
                            .coerceIn(0, count - 1)
                        if (idx != lastIndex) {
                            lastIndex = idx
                            onSelectSection(idx, sectionKeys[idx])
                        }
                    }
                    jumpForY(down.position.y)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            onRelease()
                            break
                        }
                        change.consume()
                        jumpForY(change.position.y)
                    }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        sectionKeys.forEach { key ->
            val isActive = key == activeSection
            CouiText(
                text = key,
                size = 11f,
                color = if (isActive) accent else muted,
                medium = true,
                maxLines = 1,
            )
        }
    }
}
