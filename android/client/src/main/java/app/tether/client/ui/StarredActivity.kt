package app.tether.client.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import app.tether.client.model.Search
import app.tether.client.model.Starred
import app.tether.core.Sms

class StarredActivity : Activity() {
    private var thread: Long? = null
    private var address: String? = null
    private var query by mutableStateOf("")
    private var revision by mutableIntStateOf(0)
    private val listener: () -> Unit = { revision++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        thread = intent.getLongExtra(EXTRA_THREAD, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
        address = intent.getStringExtra(EXTRA_ADDRESS)
        val cv = ComposeView(this).apply {
            installFallbackOwners()
            setContent {
                TetherCouiTheme {
                    val rev = revision
                    StarredScreen(rev)
                }
            }
        }
        setContentView(cv)
        fitSystemBars(cv)
    }

    override fun onResume() {
        super.onResume()
        app.addListener(listener)
        revision++
    }

    override fun onPause() {
        app.removeListener(listener)
        super.onPause()
    }

    private fun matches(m: Sms, withName: Boolean): Boolean = query.isBlank() ||
        Search.fold(m.body).contains(Search.fold(query)) ||
        (withName && Search.matches(query, listOfNotNull(app.state.name(m.addr)), listOf(m.addr)))

    private fun open(m: Sms) {
        startActivity(
            Intent(this, ThreadActivity::class.java)
                .putExtra(ThreadActivity.EXTRA_THREAD, m.thread)
                .putExtra(ThreadActivity.EXTRA_ADDRESS, m.addr)
                .putExtra(ThreadActivity.EXTRA_FOCUS, m.id),
        )
    }

    private fun menu(m: Sms) {
        CouiAlertDialogBuilder(this)
            .setItems(arrayOf(getString(R.string.unstar), getString(R.string.copy))) { _, w ->
                if (w == 0) app.state.setStarred(listOf(m.id), false)
                else getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("text", m.body))
            }
            .show()
    }

    @Composable
    private fun StarredScreen(@Suppress("UNUSED_PARAMETER") rev: Int) {
        val s = app.state
        val t = thread
        val muted = colorResource(R.color.muted)
        val warn = colorResource(R.color.warn)
        val text = colorResource(R.color.text)
        val accent = colorResource(R.color.accent)

        val chats = if (t == null) Starred.chats(s.sms, s.starred) { matches(it, withName = true) } else emptyList()
        val texts = if (t != null) Starred.texts(s.sms, s.starred, t) { matches(it, withName = false) } else emptyList()
        if (t != null && texts.isEmpty() && query.isBlank()) {
            finish()
        }
        val totalCount = if (t == null) chats.sumOf { it.count } else texts.size

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorResource(R.color.background)),
        ) {
            CouiTopBackBar(
                title = address?.let { app.displayName(it) } ?: stringResource(R.string.starred_messages),
                onBack = { finish() },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.ic_star),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(warn),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        CouiText(text = totalCount.toString(), size = 14f, color = warn, medium = true, tabular = true)
                    }
                },
            )
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                CouiCard(paddingDp = 12) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (query.isEmpty()) {
                            CouiText(text = stringResource(R.string.search_starred), size = 15f, color = muted)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            cursorBrush = SolidColor(accent),
                            textStyle = TextStyle(
                                fontFamily = BeVietnamPro,
                                fontSize = 15.sp,
                                color = text,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            val isEmpty = t == null && chats.isEmpty() && query.isBlank()
            if (isEmpty) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_star),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(muted),
                            modifier = Modifier.size(44.dp),
                        )
                        CouiText(text = stringResource(R.string.starred_empty), size = 15f, color = muted)
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (t == null) {
                        CouiCard(paddingDp = 0) {
                            chats.forEachIndexed { idx, c ->
                                if (idx > 0) CouiHairline(startPaddingDp = 76, endPaddingDp = 16)
                                StarredChatRow(c) {
                                    startActivity(
                                        Intent(this@StarredActivity, StarredActivity::class.java)
                                            .putExtra(EXTRA_THREAD, c.thread)
                                            .putExtra(EXTRA_ADDRESS, c.address),
                                    )
                                }
                            }
                        }
                    } else {
                        texts.forEach { m -> StarredBubbleRow(m) }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    @Composable
    private fun StarredChatRow(c: Starred.Chat, onClick: () -> Unit) {
        val s = app.state
        val name = s.name(c.address)
        val who = name ?: app.format(c.address)
        val muted = colorResource(R.color.muted)
        val warn = colorResource(R.color.warn)
        val accent = colorResource(R.color.accent)
        val desc = listOf(who, "${getString(R.string.starred)} ${c.count}", c.newest.body, listDate(c.newest.date)).joinToString(", ")

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = desc }
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (name != null) accent.copy(alpha = 0.85f) else colorResource(R.color.chip_unselected_bg)),
                contentAlignment = Alignment.Center,
            ) {
                if (name != null) {
                    CouiText(
                        text = who.trim().firstOrNull()?.uppercase() ?: "?",
                        size = 16f,
                        color = Color.White,
                        medium = true,
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.ic_person),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(muted),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                CouiText(text = who, size = 16f, medium = true, maxLines = 1)
                Spacer(modifier = Modifier.height(2.dp))
                CouiText(text = c.newest.body.replace('\n', ' '), size = 14f, color = muted, maxLines = 1)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                CouiText(text = listDate(c.newest.date), size = 12f, color = muted, maxLines = 1)
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.ic_star),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(warn),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    CouiText(text = c.count.toString(), size = 14f, color = warn, medium = true, tabular = true)
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun StarredBubbleRow(m: Sms) {
        val mine = m.box != 1
        val bg = colorResource(if (mine) R.color.bubble_out else R.color.bubble_in)
        val fg = if (mine) Color.White else colorResource(R.color.text)
        val muted = colorResource(R.color.muted)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { open(m) },
                    onLongClick = { menu(m) },
                )
                .padding(vertical = 4.dp),
            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom,
        ) {
            if (mine) {
                CouiText(
                    text = listDate(m.date),
                    size = 11f,
                    color = muted,
                    modifier = Modifier.padding(end = 8.dp, bottom = 2.dp),
                )
            }
            Box(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .clip(CouiCardShape)
                    .background(bg)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                CouiText(text = m.body, size = 16f, color = fg)
            }
            if (!mine) {
                CouiText(
                    text = listDate(m.date),
                    size = 11f,
                    color = muted,
                    modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
                )
            }
        }
    }

    companion object {
        const val EXTRA_THREAD = "thread"
        const val EXTRA_ADDRESS = "address"
    }
}
