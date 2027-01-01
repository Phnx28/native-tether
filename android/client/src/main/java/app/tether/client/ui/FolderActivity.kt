package app.tether.client.ui

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tether.client.R
import app.tether.client.model.ChatFolder
import com.itos.coui.checkbox.Checkbox

/**
 * A folder of the Messages list, new or edited ([EXTRA_ID]), rendered in pure
 * COUI-Kit 17.0.3 Compose with animated `Checkbox`es and G2 squircle cards.
 */
class FolderActivity : Activity() {
    private var editing: ChatFolder? = null
    private var folderName by mutableStateOf("")
    private var byContacts by mutableStateOf(false)
    private var byOthers by mutableStateOf(false)
    private var byUnread by mutableStateOf(false)
    private val picked = LinkedHashSet<Long>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sort = app.chatSort
        editing = intent.getLongExtra(EXTRA_ID, -1).takeIf { it >= 0 }?.let { id ->
            sort.folders.firstOrNull { it.id == id }
        }
        val f = editing
        folderName = f?.name.orEmpty()
        byContacts = f?.contacts == true
        byOthers = f?.others == true
        byUnread = f?.unread == true
        f?.let { fo ->
            app.state.conversations
                .filter { fo.has(it.thread, app.state.name(it.address) != null, it.unread) }
                .forEach { picked += it.thread }
        }
        intent.getLongArrayExtra(EXTRA_THREADS)?.let { picked += it.toList() }

        val cv = ComposeView(this).apply {
            installFallbackOwners()
            setContent {
                TetherCouiTheme { FolderScreen() }
            }
        }
        setContentView(cv)
        fitSystemBars(cv)
    }

    @Composable
    private fun FolderScreen() {
        val f = editing
        val s = app.state
        val sort = app.chatSort
        val convs = remember { s.conversations.sortedByDescending { it.thread in picked } }
        val pickedIds = remember { picked.toMutableStateList() }
        val muted = colorResource(R.color.muted)
        val text = colorResource(R.color.text)
        val accent = colorResource(R.color.accent)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorResource(R.color.background)),
        ) {
            CouiTopBackBar(
                title = stringResource(if (f == null) R.string.folder_new else R.string.folder_edit),
                onBack = { finish() },
                trailing = {
                    CouiPillButton(
                        text = stringResource(R.string.save),
                        primary = true,
                        onClick = { save(pickedIds.toSet()) },
                    )
                },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                CouiText(
                    text = stringResource(R.string.folder_name),
                    size = 13f,
                    color = muted,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
                CouiCard(paddingDp = 14) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CouiTileShape),
                    ) {
                        if (folderName.isEmpty()) {
                            CouiText(
                                text = stringResource(R.string.folder_name_hint),
                                size = 16f,
                                color = muted,
                            )
                        }
                        BasicTextField(
                            value = folderName,
                            onValueChange = { folderName = it },
                            singleLine = true,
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
                Spacer(modifier = Modifier.height(14.dp))
                CouiText(
                    text = stringResource(R.string.folder_by_type).uppercase(),
                    size = 12f,
                    color = accent,
                    medium = true,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
                CouiCard(paddingDp = 0) {
                    FolderCheckRow(stringResource(R.string.folder_contacts), byContacts) { byContacts = it }
                    CouiHairline(startPaddingDp = 16, endPaddingDp = 16)
                    FolderCheckRow(stringResource(R.string.folder_others), byOthers) { byOthers = it }
                    CouiHairline(startPaddingDp = 16, endPaddingDp = 16)
                    FolderCheckRow(stringResource(R.string.folder_unread), byUnread) { byUnread = it }
                }
                Spacer(modifier = Modifier.height(14.dp))
                CouiText(
                    text = stringResource(R.string.folder_include).uppercase(),
                    size = 12f,
                    color = accent,
                    medium = true,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
                if (convs.isEmpty()) {
                    CouiText(
                        text = stringResource(R.string.folder_no_chats),
                        size = 14f,
                        color = muted,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                } else {
                    CouiCard(paddingDp = 0) {
                        convs.forEachIndexed { idx, c ->
                            if (idx > 0) CouiHairline(startPaddingDp = 16, endPaddingDp = 16)
                            val who = s.name(c.address) ?: app.format(c.address)
                            val isChecked = c.thread in pickedIds
                            FolderCheckRow(who, isChecked) { on ->
                                if (on) {
                                    if (c.thread !in pickedIds) pickedIds.add(c.thread)
                                } else {
                                    pickedIds.remove(c.thread)
                                }
                            }
                        }
                    }
                }
                if (f != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    CouiPillButton(
                        text = stringResource(R.string.folder_delete),
                        danger = true,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            CouiAlertDialogBuilder(this@FolderActivity)
                                .setMessage(getString(R.string.folder_delete_confirm, f.name))
                                .setPositiveButton(R.string.delete) { _, _ -> sort.remove(f.id); finish() }
                                .setNegativeButton(android.R.string.cancel, null)
                                .show()
                        },
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    @Composable
    private fun FolderCheckRow(
        label: String,
        checked: Boolean,
        onToggle: (Boolean) -> Unit,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle(!checked) }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked)
            Spacer(modifier = Modifier.width(12.dp))
            CouiText(
                text = label,
                size = 16f,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }
    }

    private fun save(currentPicked: Set<Long>) {
        val n = folderName.trim()
        if (n.isEmpty()) {
            Toast.makeText(this, R.string.folder_name_needed, Toast.LENGTH_SHORT).show()
            return
        }
        val sort = app.chatSort
        val s = app.state
        val kinds = ChatFolder(0, n, contacts = byContacts, others = byOthers, unread = byUnread)
        val shown = s.conversations.associateBy { it.thread }
        val threads = currentPicked.filterTo(HashSet()) { t ->
            shown[t]?.let { !kinds.byKind(s.name(it.address) != null, it.unread) } ?: true
        }
        val excluded = shown.values
            .filter { it.thread !in currentPicked && kinds.byKind(s.name(it.address) != null, it.unread) }
            .mapTo(HashSet()) { it.thread }
        sort.put(kinds.copy(id = editing?.id ?: sort.newId(), name = n.take(30), threads = threads, excluded = excluded))
        finish()
    }

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_THREADS = "threads"
    }
}
