package app.tether.client.ui

import android.app.Activity
import android.content.Context
import android.os.Bundle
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tether.client.R
import app.tether.client.model.Problem
import app.tether.client.model.UssdCodes

class UssdActivity : Activity() {
    private var sub by mutableStateOf<Int?>(null)
    private var codeText by mutableStateOf("")
    private var replyText by mutableStateOf("")
    private var problem by mutableStateOf<Problem?>(null)
    private var pending by mutableStateOf<String?>(null)
    private var answer by mutableStateOf<app.tether.client.model.ClientState.UssdAnswer?>(null)
    private val listener: () -> Unit = { syncState() }
    private val prefs get() = getSharedPreferences("ussd", Context.MODE_PRIVATE)

    private fun syncState() {
        val s = app.state
        problem = s.problem
        pending = s.ussdPending
        answer = s.ussdAnswer
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sub = intent.takeIf { it.hasExtra(EXTRA_SUB) }?.getIntExtra(EXTRA_SUB, 0) ?: app.state.defaultSub
        codeText = intent.getStringExtra(EXTRA_CODE)?.let(UssdCodes::clean) ?: ""
        syncState()
        val cv = ComposeView(this).apply {
            installFallbackOwners()
            setContent {
                TetherCouiTheme {
                    UssdScreen()
                }
            }
        }
        setContentView(cv)
        fitSystemBars(cv)
    }

    override fun onResume() {
        super.onResume()
        app.addListener(listener)
        syncState()
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_SEND, false)) send()
    }

    override fun onPause() {
        app.removeListener(listener)
        super.onPause()
    }

    private fun recent(): List<String> = prefs.getString(PREF_RECENT, "").orEmpty().split(',').filter(UssdCodes::valid)

    private fun send(c: String = UssdCodes.clean(codeText)) {
        if (!UssdCodes.valid(c)) {
            app.problem(Problem.OTHER, getString(R.string.ussd_invalid))
            syncState()
            return
        }
        if (!app.link.isConnected) {
            app.problem(Problem.NOT_CONNECTED)
            syncState()
            return
        }
        codeText = c
        replyText = ""
        prefs.edit().putString(PREF_RECENT, UssdCodes.remember(recent(), c).joinToString(",")).apply()
        app.state.sendUssd(c, sub)
        syncState()
    }

    private fun sendReply() {
        val a = app.state.ussdAnswer ?: return
        val choice = replyText.filter { it.isDigit() || it == '*' || it == '#' || it == '+' }
        if (choice.isEmpty()) return
        if (a.session) {
            replyText = ""
            app.state.replyUssd(choice)
            syncState()
            return
        }
        UssdCodes.reply(a.code, choice)?.let { send(it) }
    }

    @Composable
    private fun UssdScreen() {
        val s = app.state
        val muted = colorResource(R.color.muted)
        val warn = colorResource(R.color.warn)
        val text = colorResource(R.color.text)
        val accent = colorResource(R.color.accent)

        if (s.sims.size > 1 && s.sims.none { it.sub == sub }) {
            sub = s.defaultSub ?: s.sims.first().sub
        }

        val recentCodes = recent()
        val curProblem = problem
        val curPending = pending
        val curAnswer = answer

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorResource(R.color.background)),
        ) {
            CouiTopBackBar(
                title = stringResource(R.string.ussd_title),
                onBack = { finish() },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CouiText(text = stringResource(R.string.ussd_note), size = 13f, color = muted)
                if (s.sims.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        s.sims.forEach { sim ->
                            CouiPillButton(
                                text = sim.name.ifEmpty { getString(R.string.sim_n, sim.slot + 1) },
                                primary = sim.sub == sub,
                                modifier = Modifier.weight(1f),
                                onClick = { sub = sim.sub },
                            )
                        }
                    }
                }
                CouiCard(paddingDp = 14) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (codeText.isEmpty()) {
                            CouiText(text = stringResource(R.string.ussd_hint), size = 16f, color = muted)
                        }
                        BasicTextField(
                            value = codeText,
                            onValueChange = { codeText = it },
                            singleLine = true,
                            cursorBrush = SolidColor(accent),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone,
                                imeAction = ImeAction.Send,
                            ),
                            keyboardActions = KeyboardActions(onSend = { send() }),
                            textStyle = TextStyle(
                                fontFamily = BeVietnamPro,
                                fontSize = 16.sp,
                                color = text,
                                fontFeatureSettings = "tnum",
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                CouiPillButton(
                    text = stringResource(R.string.ussd_send),
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { send() },
                )
                if (curProblem != null) {
                    CouiText(
                        text = describe(curProblem),
                        size = 14f,
                        color = warn,
                        modifier = Modifier.clickable { s.problem = null; syncState() },
                    )
                }
                when {
                    curPending != null -> {
                        CouiText(
                            text = stringResource(R.string.ussd_waiting, curPending),
                            size = 15f,
                            color = muted,
                        )
                    }
                    curAnswer != null -> {
                        CouiCard(paddingDp = 16) {
                            CouiText(text = curAnswer.code, size = 13f, color = accent, medium = true, tabular = true)
                            Spacer(modifier = Modifier.height(6.dp))
                            if (curAnswer.ok) {
                                CouiText(text = curAnswer.text.orEmpty(), size = 16f)
                            } else {
                                CouiText(
                                    text = if (curAnswer.err == Problem.NO_ANSWER) getString(R.string.err_no_answer)
                                    else curAnswer.err ?: getString(R.string.ussd_failed),
                                    size = 15f,
                                    color = warn,
                                )
                            }
                            if (curAnswer.ok && (curAnswer.session || UssdCodes.isMenu(curAnswer.text))) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (replyText.isEmpty()) {
                                        CouiText(text = stringResource(R.string.ussd_reply_hint), size = 15f, color = muted)
                                    }
                                    BasicTextField(
                                        value = replyText,
                                        onValueChange = { replyText = it },
                                        singleLine = true,
                                        cursorBrush = SolidColor(accent),
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Phone,
                                            imeAction = ImeAction.Send,
                                        ),
                                        keyboardActions = KeyboardActions(onSend = { sendReply() }),
                                        textStyle = TextStyle(
                                            fontFamily = BeVietnamPro,
                                            fontSize = 15.sp,
                                            color = text,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                val nextCode = curAnswer.takeIf { !it.session }?.code?.let { UssdCodes.reply(it, replyText) }
                                if (nextCode != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    CouiText(
                                        text = stringResource(R.string.ussd_reply_sends, nextCode),
                                        size = 12f,
                                        color = muted,
                                        tabular = true,
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CouiPillButton(
                                        text = stringResource(R.string.ussd_reply),
                                        primary = true,
                                        onClick = { sendReply() },
                                    )
                                    if (curAnswer.session) {
                                        CouiPillButton(
                                            text = stringResource(android.R.string.cancel),
                                            onClick = { app.state.cancelUssd(); syncState() },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (recentCodes.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    CouiText(
                        text = stringResource(R.string.ussd_recent).uppercase(),
                        size = 12f,
                        color = accent,
                        medium = true,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    CouiCard(paddingDp = 0) {
                        recentCodes.forEachIndexed { idx, c ->
                            if (idx > 0) CouiHairline(startPaddingDp = 16, endPaddingDp = 16)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { codeText = c; send(c) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            ) {
                                CouiText(text = c, size = 15f, tabular = true)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_SUB = "sub"
        const val EXTRA_SEND = "send"
        private const val PREF_RECENT = "recent"
    }
}
