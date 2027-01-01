package app.tether.client.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.PersistableBundle
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import app.tether.client.R
import app.tether.client.model.ThreadLayout
import app.tether.client.model.verificationCode
import app.tether.core.Sms

/**
 * One conversation rendered in pure COUI-Kit 17.0.3 Jetpack Compose.
 */
class ThreadActivity : Activity() {
    private lateinit var address: String
    private var thread = Long.MIN_VALUE
    private var sub: Int? = null
    private var focus: Long? = null
    private var unreadFrom: Long? = null
    private var unreadChecked = false
    private var draft by mutableStateOf("")
    private var picked by mutableStateOf<Set<Long>?>(null)
    private var revision by mutableIntStateOf(0)
    private lateinit var moreAnchor: View
    private val listener: () -> Unit = { revision++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val resolvedAddr = intent.getStringExtra(EXTRA_ADDRESS)?.takeIf { it.isNotBlank() }
        if (resolvedAddr == null) {
            startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_MESSAGES))
            finish()
            return
        }
        address = resolvedAddr
        thread = intent.getLongExtra(EXTRA_THREAD, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
            ?: app.state.threadFor(address) ?: Long.MIN_VALUE
        sub = app.state.preferredSim(address, app.textSim)
        focus = intent.getLongExtra(EXTRA_FOCUS, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
        draft = app.state.draft(address)
        app.state.onThreadMoved = { from, to -> if (from == thread) thread = to }

        val root = FrameLayout(this)
        moreAnchor = View(this)
        root.addView(moreAnchor, FrameLayout.LayoutParams(dp(1), dp(1), Gravity.TOP or Gravity.END).apply {
            topMargin = dp(48)
            marginEnd = dp(16)
        })
        val cv = ComposeView(this).apply {
            installFallbackOwners()
            setContent {
                TetherCouiTheme {
                    val rev = revision
                    val s = app.state
                    // Touch rev so state updates trigger recomposition cleanly.
                    val msgs = if (rev >= 0 && thread != Long.MIN_VALUE) s.messages(thread) else emptyList()
                    if (!unreadChecked && msgs.isNotEmpty()) {
                        unreadFrom = ThreadLayout.firstUnread(msgs, s.readUpTo[thread] ?: 0)
                        unreadChecked = true
                    }
                    s.markRead(thread)
                    sub = s.preferredSim(address, app.textSim)
                    val sims = s.sims
                    val simText = if (sims.size > 1) {
                        sims.firstOrNull { it.sub == sub }?.let { it.name.ifEmpty { getString(R.string.sim_n, it.slot + 1) } }
                            ?: getString(R.string.sim)
                    } else null
                    val items = msgs.mapIndexed { idx, m ->
                        val next = msgs.getOrNull(idx + 1)
                        val isIn = m.box == 1
                        val showTime = next == null || (next.box == 1) != isIn || (next.date - m.date) > 120_000L
                        ThreadMessageItem(
                            id = m.id,
                            body = m.body,
                            isMine = !isIn,
                            timeText = DateUtils.formatDateTime(this@ThreadActivity, m.date, DateUtils.FORMAT_SHOW_TIME),
                            showTime = showTime,
                            isFocused = focus == m.id,
                            isSelected = picked?.contains(m.id) == true,
                            verifyCode = if (isIn) m.verificationCode() else null,
                            isStarred = s.isStarred(m.id),
                            isFailed = m.box == 5,
                            showUnreadBefore = unreadFrom == m.id,
                        )
                    }
                    val sched = s.scheduled.filter { it.to == address }.map { t ->
                        ThreadScheduledItem(
                            id = t.id.toString(),
                            body = t.body,
                            labelText = if (t.err != null) getString(R.string.scheduled_failed, scheduleTime(t.at))
                            else getString(R.string.scheduled_at, scheduleTime(t.at)),
                            isFailed = t.err != null,
                        )
                    }
                    val selIds = picked
                    val selMsgs = if (selIds != null) msgs.filter { it.id in selIds } else emptyList()
                    val allStarred = selMsgs.isNotEmpty() && selMsgs.all { s.isStarred(it.id) }

                    ThreadScreenContent(
                        title = app.displayName(address),
                        subtitle = if (s.name(address) != null) app.format(address) else null,
                        picking = selIds != null,
                        selectedCount = selIds?.size ?: 0,
                        allStarred = allStarred,
                        messages = items,
                        scheduled = sched,
                        simLabel = simText,
                        draft = draft,
                        onBack = { finish() },
                        onCall = { callChoosingSim(address, rememberedFor = address) },
                        onMore = { showMoreMenu() },
                        onCancelPick = { picked = null },
                        onPickCopy = {
                            copyText(selMsgs.joinToString("\n\n") { it.body })
                            picked = null
                        },
                        onPickStar = {
                            s.setStarred(selMsgs.map { it.id }, !allStarred)
                            picked = null
                            revision++
                        },
                        onPickDelete = {
                            CouiAlertDialogBuilder(this@ThreadActivity)
                                .setMessage(getString(R.string.delete_texts_confirm, selMsgs.size))
                                .setPositiveButton(R.string.delete) { _, _ ->
                                    s.deleteMessages(selMsgs.map { it.id })
                                    picked = null
                                    revision++
                                }
                                .setNegativeButton(android.R.string.cancel, null)
                                .show()
                        },
                        onMessageClick = { item ->
                            val p = picked
                            if (p != null) {
                                picked = if (item.id in p) p - item.id else p + item.id
                            }
                        },
                        onMessageLongClick = { item ->
                            val p = picked ?: emptySet()
                            picked = if (item.id in p) p - item.id else p + item.id
                        },
                        onCopyCode = { code -> copyText(code, sensitive = true) },
                        onScheduledClick = { sc ->
                            val target = s.scheduled.firstOrNull { it.id.toString() == sc.id } ?: return@ThreadScreenContent
                            scheduledMenu(target) { revision++ }
                        },
                        onPickSim = { pickSim() },
                        onSend = { text -> send(text) },
                        onDraftChanged = { draft = it },
                    )
                }
            }
        }
        root.addView(cv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)
        fitSystemBars(root)
    }

    override fun onResume() {
        super.onResume()
        app.addListener(listener)
        app.appVisible = true
        app.state.openThread = thread
        revision++
    }

    override fun onPause() {
        if (::address.isInitialized) app.state.setDraft(draft, address)
        app.removeListener(listener)
        app.appVisible = false
        if (app.state.openThread == thread) app.state.openThread = null
        super.onPause()
    }

    override fun finish() {
        super.finish()
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.slide_in_left, R.anim.slide_out_right)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
        }
    }

    override fun onDestroy() {
        if (app.state.onThreadMoved != null) app.state.onThreadMoved = null
        super.onDestroy()
    }

    private fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        app.state.sendSms(address, text, sub)
        draft = ""
        revision++
    }

    private fun pickSim() {
        val sims = app.state.sims
        if (sims.size < 2) return
        val names = sims.map { it.name.ifEmpty { getString(R.string.sim_n, it.slot + 1) } }.toTypedArray()
        val idx = sims.indexOfFirst { it.sub == sub }.coerceAtLeast(0)
        CouiAlertDialogBuilder(this)
            .setSingleChoiceItems(names, idx) { d, w ->
                val chosen = sims[w].sub
                sub = chosen
                app.state.setPreferredSim(chosen, address)
                d.dismiss()
                revision++
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showMoreMenu() {
        val s = app.state
        val muted = s.isMuted(thread)
        val blocked = s.isBlocked(address)
        val opts: List<Pair<String, () -> Unit>> = listOf(
            getString(if (muted) R.string.unmute else R.string.mute) to { s.setMuted(thread, !muted); revision++ },
            getString(if (blocked) R.string.unblock else R.string.block) to { s.setBlocked(address, !blocked); revision++ },
            getString(R.string.delete_conversation) to {
                CouiAlertDialogBuilder(this)
                    .setMessage(R.string.delete_conversation_confirm)
                    .setPositiveButton(R.string.delete) { _, _ -> s.deleteConversation(thread); finish() }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            },
        )
        couiPopupMenu(moreAnchor, opts)
    }

    private fun copyText(text: String, sensitive: Boolean = false) {
        val clip = ClipData.newPlainText("text", text)
        if (sensitive) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    companion object {
        const val EXTRA_ADDRESS = "address"
        const val EXTRA_THREAD = "thread"
        const val EXTRA_FOCUS = "focus"
    }
}
