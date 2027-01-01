package app.tether.client.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tether.client.R
import app.tether.client.model.ChatCategory

/**
 * The Messages chips, arranged using pure COUI-Kit 17.0.3 Compose: All stays first; built-in
 * categories can be hidden or reordered, and custom folders can be edited, reordered, or deleted.
 */
class ChipsActivity : Activity() {
    private var revision by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cv = ComposeView(this).apply {
            installFallbackOwners()
            setContent {
                TetherCouiTheme {
                    // Reading revision triggers recomposition after resume/edits.
                    val rev = revision
                    ChipsScreen(rev)
                }
            }
        }
        setContentView(cv)
        fitSystemBars(cv)
    }

    override fun onResume() {
        super.onResume()
        revision++
    }

    private fun categoryName(c: ChatCategory) = getString(
        when (c) {
            ChatCategory.PERSONAL -> R.string.chats_personal
            ChatCategory.CODES -> R.string.chats_codes
            ChatCategory.BANKING -> R.string.chats_banking
            ChatCategory.OTHER -> R.string.chats_other
        },
    )

    private fun moveBy(key: String, by: Int) {
        val k = app.chatSort.chips().toMutableList()
        val from = k.indexOf(key)
        val to = from + by
        if (from < 0 || to !in k.indices) return
        k.add(to, k.removeAt(from))
        app.chatSort.arrange(k)
        revision++
    }

    @Composable
    private fun ChipsScreen(@Suppress("UNUSED_PARAMETER") rev: Int) {
        val sort = app.chatSort
        val chips = sort.chips()
        val muted = colorResource(R.color.muted)
        val accent = colorResource(R.color.accent)
        val text = colorResource(R.color.text)
        val bad = colorResource(R.color.bad)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorResource(R.color.background)),
        ) {
            CouiTopBackBar(
                title = stringResource(R.string.chips_arrange),
                onBack = { finish() },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                CouiText(
                    text = stringResource(R.string.chips_help),
                    size = 13f,
                    color = muted,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp),
                )
                CouiCard(paddingDp = 0) {
                    ChipRow(
                        name = stringResource(R.string.chats_all),
                        kind = stringResource(R.string.chips_all_note),
                        dimmed = false,
                        actions = {},
                    )
                    chips.forEachIndexed { index, key ->
                        CouiHairline(startPaddingDp = 16, endPaddingDp = 16)
                        if (key.startsWith("c:")) {
                            val c = ChatCategory.valueOf(key.substring(2))
                            val hidden = c in sort.hidden
                            ChipRow(
                                name = categoryName(c),
                                kind = stringResource(if (hidden) R.string.chips_hidden else R.string.chips_builtin),
                                dimmed = hidden,
                                actions = {
                                    SmallActionIcon(
                                        iconRes = if (hidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                                        description = stringResource(if (hidden) R.string.chip_show else R.string.chip_hide),
                                        tint = if (hidden) muted else accent,
                                        onClick = { sort.setHidden(c, !hidden); revision++ },
                                    )
                                    ReorderArrows(
                                        canMoveUp = index > 0,
                                        canMoveDown = index < chips.lastIndex,
                                        onUp = { moveBy(key, -1) },
                                        onDown = { moveBy(key, 1) },
                                    )
                                },
                            )
                        } else {
                            val f = sort.folders.firstOrNull { "f:${it.id}" == key }
                            if (f != null) {
                                ChipRow(
                                    name = f.name,
                                    kind = stringResource(R.string.chips_folder),
                                    dimmed = false,
                                    actions = {
                                        SmallActionIcon(
                                            iconRes = R.drawable.ic_edit,
                                            description = stringResource(R.string.folder_edit),
                                            tint = text,
                                            onClick = {
                                                startActivity(
                                                    Intent(this@ChipsActivity, FolderActivity::class.java)
                                                        .putExtra(FolderActivity.EXTRA_ID, f.id),
                                                )
                                            },
                                        )
                                        SmallActionIcon(
                                            iconRes = R.drawable.ic_delete,
                                            description = stringResource(R.string.folder_delete),
                                            tint = bad,
                                            onClick = {
                                                CouiAlertDialogBuilder(this@ChipsActivity)
                                                    .setMessage(getString(R.string.folder_delete_confirm, f.name))
                                                    .setPositiveButton(R.string.delete) { _, _ -> sort.remove(f.id); revision++ }
                                                    .setNegativeButton(android.R.string.cancel, null)
                                                    .show()
                                            },
                                        )
                                        ReorderArrows(
                                            canMoveUp = index > 0,
                                            canMoveDown = index < chips.lastIndex,
                                            onUp = { moveBy(key, -1) },
                                            onDown = { moveBy(key, 1) },
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                CouiPillButton(
                    text = stringResource(R.string.folder_new),
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { startActivity(Intent(this@ChipsActivity, FolderActivity::class.java)) },
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    @Composable
    private fun ChipRow(
        name: String,
        kind: String,
        dimmed: Boolean,
        actions: @Composable () -> Unit,
    ) {
        val text = colorResource(R.color.text)
        val muted = colorResource(R.color.muted)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                CouiText(
                    text = name,
                    size = 16f,
                    medium = true,
                    color = if (dimmed) muted else text,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(2.dp))
                CouiText(text = kind, size = 12f, color = muted, maxLines = 1)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                actions()
            }
        }
    }

    @Composable
    private fun SmallActionIcon(
        iconRes: Int,
        description: String,
        tint: androidx.compose.ui.graphics.Color,
        enabled: Boolean = true,
        rotationDeg: Float = 0f,
        onClick: () -> Unit,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .semantics { contentDescription = description }
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(tint.copy(alpha = if (enabled) 1f else 0.3f)),
                modifier = Modifier.size(20.dp).rotate(rotationDeg),
            )
        }
    }

    @Composable
    private fun ReorderArrows(
        canMoveUp: Boolean,
        canMoveDown: Boolean,
        onUp: () -> Unit,
        onDown: () -> Unit,
    ) {
        val muted = colorResource(R.color.muted)
        Spacer(modifier = Modifier.width(2.dp))
        SmallActionIcon(
            iconRes = R.drawable.ic_link_chevron,
            description = stringResource(R.string.chip_up),
            tint = muted,
            enabled = canMoveUp,
            rotationDeg = -90f,
            onClick = onUp,
        )
        SmallActionIcon(
            iconRes = R.drawable.ic_link_chevron,
            description = stringResource(R.string.chip_down),
            tint = muted,
            enabled = canMoveDown,
            rotationDeg = 90f,
            onClick = onDown,
        )
    }
}
