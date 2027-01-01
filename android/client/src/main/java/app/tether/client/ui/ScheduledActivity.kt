package app.tether.client.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tether.client.R
import app.tether.client.model.ScheduledText

/**
 * Every text the Android phone will send later, grouped by day, rendered in pure
 * COUI-Kit 17.0.3 Compose with G2 squircle cards and Be Vietnam Pro typography.
 */
class ScheduledActivity : Activity() {
    private var revision by mutableIntStateOf(0)
    private val listener: () -> Unit = { revision++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cv = ComposeView(this).apply {
            installFallbackOwners()
            setContent {
                TetherCouiTheme {
                    val rev = revision
                    ScheduledScreen(rev)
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

    private fun menu(t: ScheduledText) {
        CouiAlertDialogBuilder(this)
            .setItems(arrayOf(getString(R.string.scheduled_open_chat), getString(R.string.scheduled_more))) { _, w ->
                if (w == 0) {
                    startActivity(
                        Intent(this, ThreadActivity::class.java)
                            .putExtra(ThreadActivity.EXTRA_ADDRESS, t.to)
                            .putExtra(ThreadActivity.EXTRA_THREAD, app.state.threadFor(t.to) ?: Long.MIN_VALUE),
                    )
                } else {
                    scheduledMenu(t) { revision++ }
                }
            }
            .show()
    }

    @Composable
    private fun ScheduledScreen(@Suppress("UNUSED_PARAMETER") rev: Int) {
        val items = app.state.scheduled
        val muted = colorResource(R.color.muted)
        val grouped = LinkedHashMap<Long, MutableList<ScheduledText>>()
        for (t in items) grouped.getOrPut(dayStart(t.at)) { ArrayList() }.add(t)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorResource(R.color.background)),
        ) {
            CouiTopBackBar(
                title = stringResource(R.string.scheduled_title),
                onBack = { finish() },
            )
            if (items.isEmpty()) {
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
                            painter = painterResource(R.drawable.ic_schedule),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(muted),
                            modifier = Modifier.size(44.dp),
                        )
                        CouiText(
                            text = stringResource(R.string.scheduled_empty),
                            size = 15f,
                            color = muted,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    grouped.entries.forEachIndexed { groupIdx, (day, texts) ->
                        if (groupIdx > 0) Spacer(modifier = Modifier.height(14.dp))
                        CouiText(
                            text = scheduleDay(day).uppercase(),
                            size = 12f,
                            color = colorResource(R.color.accent),
                            medium = true,
                            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp, top = 4.dp),
                        )
                        CouiCard(paddingDp = 0) {
                            texts.forEachIndexed { idx, t ->
                                if (idx > 0) CouiHairline(startPaddingDp = 76, endPaddingDp = 16)
                                ScheduledRow(t) { menu(t) }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
            CouiText(
                text = stringResource(R.string.scheduled_hint),
                size = 13f,
                color = muted,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }

    @Composable
    private fun ScheduledRow(t: ScheduledText, onClick: () -> Unit) {
        val s = app.state
        val name = s.name(t.to)
        val who = name ?: app.format(t.to)
        val failed = t.err != null
        val sim = s.sims.takeIf { it.size > 1 }?.firstOrNull { it.sub == t.sub }?.let {
            it.name.ifEmpty { getString(R.string.sim_n, it.slot + 1) }
        }
        val timeText = DateUtils.formatDateTime(this, t.at, DateUtils.FORMAT_SHOW_TIME)
        val desc = listOfNotNull(
            who,
            scheduleTime(t.at),
            sim,
            if (failed) getString(R.string.scheduled_not_sent) else null,
            t.body,
        ).joinToString(", ")

        val text = colorResource(R.color.text)
        val muted = colorResource(R.color.muted)
        val bad = colorResource(R.color.bad)
        val accent = colorResource(R.color.accent)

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
                    val letter = who.trim().firstOrNull()?.uppercase() ?: "?"
                    CouiText(
                        text = letter,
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
                CouiText(text = who, size = 16f, medium = true, color = text, maxLines = 1)
                Spacer(modifier = Modifier.height(2.dp))
                CouiText(text = t.body.replace('\n', ' '), size = 14f, color = muted, maxLines = 2)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                CouiText(
                    text = timeText,
                    size = 13f,
                    medium = true,
                    tabular = true,
                    color = if (failed) bad else text,
                )
                val under = if (failed) stringResource(R.string.scheduled_not_sent) else sim
                if (under != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    CouiText(text = under, size = 12f, color = if (failed) bad else accent)
                }
            }
        }
    }
}
