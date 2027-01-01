package app.tether.client.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telecom.CallAudioState
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import app.tether.client.calls.CallAudioNotice
import app.tether.client.calls.CallEndTone
import app.tether.client.calls.LocalCall
import app.tether.client.calls.MicPolicy
import app.tether.client.calls.nextAudioRoute
import app.tether.client.link.LinkService

/**
 * In-call screen rendered in pure COUI-Kit 17.0.3 Jetpack Compose.
 * The 1-second timer updates only [timerText] so call buttons stay mounted across ticks.
 */
class CallActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val listener: () -> Unit = { syncUi() }
    private var local: String? = null
    private var showKeys by mutableStateOf(false)
    private var timerText by mutableStateOf("")
    private var revision by mutableIntStateOf(0)
    private var proximity: PowerManager.WakeLock? = null
    private var seenCall = false
    private var lastCallNumber: String? = null
    private var lastCallConnectedAt: Long? = null
    private var lastNotifiedCallKey: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val cv = ComposeView(this).apply {
            installFallbackOwners()
            setContent {
                TetherCouiTheme {
                    val rev = revision
                    CallScreen(rev)
                }
            }
        }
        setContentView(cv)
        couiInCallWindow()
        handle(intent)
        if (MicPolicy.atCall(app.hasMicPermission()) == MicPolicy.CallCheck.ASK) {
            app.journal.add("microphone: permission missing at call start: asking")
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 2)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 2) return
        app.journal.add("microphone: " + if (app.hasMicPermission()) "allowed" else "refused")
        if (app.hasMicPermission() && app.calls.hasCalls) {
            LinkService.callMode(this, on = true, visibleRequest = true)
        }
        syncUi()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: android.content.Intent) {
        i.getStringExtra(EXTRA_LOCAL)?.let { local = it }
        if (i.getBooleanExtra(EXTRA_ANSWER, false)) local?.let { l -> app.telecom.connection(l)?.onAnswer() }
        syncUi()
    }

    override fun onResume() {
        super.onResume()
        if (app.calls.hasCalls) LinkService.callMode(this, on = true, visibleRequest = true)
        app.addListener(listener)
        tick()
        syncUi()
    }

    override fun onPause() {
        app.removeListener(listener)
        main.removeCallbacksAndMessages(null)
        super.onPause()
    }

    override fun onDestroy() {
        proximity?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun tick() {
        main.postDelayed({
            val c = current()
            if (c != null && c.state != "ringing" && c.endTone == null) {
                timerText = stateLine(c)
            }
            tick()
        }, 1000)
    }

    private fun stateLine(c: LocalCall): String {
        val sim = app.state.simName(c.sub)
        val stateText = when (c.state) {
            "ringing" -> getString(R.string.incoming_call)
            "dialing", "connecting" -> getString(if (c.alerting) R.string.call_ringing else R.string.call_dialing)
            "holding" -> getString(R.string.call_on_hold)
            "ended" -> getString(if (c.endTone == CallEndTone.BUSY) R.string.call_busy else R.string.err_call_failed)
            else -> c.connectedAt?.let {
                val s = ((System.currentTimeMillis() - it) / 1000).coerceAtLeast(0)
                "%d:%02d".format(s / 60, s % 60)
            } ?: getString(R.string.call_active)
        }
        return listOfNotNull(stateText, sim).joinToString(" · ")
    }

    private fun current(): LocalCall? {
        val calls = app.calls.calls
        return calls.firstOrNull { it.local == local } ?: calls.firstOrNull()
    }

    private fun syncUi() {
        val c = current()
        if (c == null) {
            if (seenCall) {
                local?.let { app.notifier.cancelOngoingCall(it) }
                val dur = lastCallConnectedAt?.let { ((System.currentTimeMillis() - it) / 1000).coerceAtLeast(0) }
                if (dur != null && lastCallNumber != null) {
                    Toast.makeText(
                        this,
                        "${getString(R.string.call_ended)} · %d:%02d".format(dur / 60, dur % 60),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            if (seenCall || app.calls.calls.isEmpty()) {
                updateProximity(null)
                finish()
            }
            return
        }
        seenCall = true
        local = c.local
        lastCallNumber = c.number
        c.connectedAt?.let { lastCallConnectedAt = it }
        timerText = stateLine(c)
        if (c.state != "ringing" && c.endTone == null) {
            val notifyKey = "${c.local}|${c.state}|${c.connectedAt != null}"
            if (notifyKey != lastNotifiedCallKey) {
                lastNotifiedCallKey = notifyKey
                app.notifier.showOngoingCall(c.local)
            }
        }
        if (c.endTone != null || (c.state == "ringing" && c.incoming)) {
            updateProximity(null)
        } else {
            val route = app.telecom.audioState?.route ?: CallAudioState.ROUTE_EARPIECE
            updateProximity(route)
        }
        revision++
    }

    @Composable
    private fun CallScreen(@Suppress("UNUSED_PARAMETER") rev: Int) {
        val c = current() ?: return
        val ringing = c.state == "ringing" && c.incoming
        val ended = c.endTone != null || c.state == "ended"
        val topBg = when {
            ended -> colorResource(R.color.incall_glow_ended)
            ringing -> colorResource(R.color.incall_glow_ringing)
            else -> colorResource(R.color.incall_fallback_top)
        }
        val bottomBg = colorResource(R.color.incall_fallback_bottom)
        val helper = app.state.status?.optJSONObject("helper")
        val audioNotice = CallAudioNotice.forCall(
            c.state,
            helper?.optString("state"),
            helper?.optString("why"),
            helper?.optString("noCallAudio"),
        )
        val audio = app.telecom.audioState
        val route = audio?.route ?: CallAudioState.ROUTE_EARPIECE
        val muted = app.audio.muted
        val canHold = app.calls.cidOf(c.local) != null
        val others = app.calls.calls.filter { it.local != c.local }
        val conn = app.telecom.connection(c.local)
        val primaryText = colorResource(R.color.incall_text_primary)
        val secondaryText = colorResource(R.color.incall_text_secondary)
        val tertiaryText = colorResource(R.color.incall_text_tertiary)
        val warn = colorResource(R.color.warn)
        val callRed = colorResource(R.color.call_red)
        val callGreen = colorResource(R.color.call_green)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(topBg, bottomBg)))
                .padding(horizontal = 20.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!showKeys) {
                Box(
                    modifier = Modifier
                        .size(Coui.CALL_AVATAR_SIZE.dp)
                        .clip(CircleShape)
                        .background(colorResource(R.color.incall_btn_off)),
                    contentAlignment = Alignment.Center,
                ) {
                    val title = c.name ?: app.format(c.number)
                    CouiText(
                        text = title.trim().firstOrNull()?.uppercase() ?: "?",
                        size = 34f,
                        color = primaryText,
                        medium = true,
                    )
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
            CouiText(
                text = c.name ?: app.format(c.number),
                size = 26f,
                color = primaryText,
                medium = true,
                maxLines = 1,
            )
            if (c.name != null) {
                Spacer(modifier = Modifier.height(4.dp))
                CouiText(
                    text = app.format(c.number),
                    size = 14f,
                    color = tertiaryText,
                    tabular = true,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            CouiText(
                text = timerText,
                size = 16f,
                color = secondaryText,
                medium = true,
                tabular = true,
            )
            Spacer(modifier = Modifier.height(20.dp))

            if (audioNotice == CallAudioNotice.NEEDS_WIFI) {
                CouiText(
                    text = stringResource(R.string.call_no_audio_wifi),
                    size = 14f,
                    color = warn,
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            if (c.endTone != null) {
                Spacer(modifier = Modifier.weight(1f))
                InCallCircleButton(
                    iconRes = R.drawable.ic_call_end,
                    label = stringResource(R.string.end_call),
                    fill = callRed,
                    iconTint = Color.White,
                    sizeDp = Coui.CALL_END_SIZE,
                    onClick = { conn?.onDisconnect() ?: app.calls.performEnd(c.local) },
                )
                Spacer(modifier = Modifier.height(12.dp))
                return@Column
            }

            app.micWarning?.let { w ->
                CouiText(text = stringResource(micText(w)), size = 14f, color = warn)
                Spacer(modifier = Modifier.height(12.dp))
            }
            others.forEach { o ->
                Box(
                    modifier = Modifier
                        .clip(CouiCardShape)
                        .background(colorResource(R.color.incall_btn_off))
                        .clickable { local = o.local; syncUi() }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    CouiText(
                        text = "${o.name ?: app.format(o.number)} · ${stringResource(if (o.state == "holding") R.string.call_on_hold else R.string.call_waiting)}",
                        size = 14f,
                        color = warn,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            PhoneAppControls(c.local)

            if (ringing) {
                Spacer(modifier = Modifier.weight(1f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InCallCircleButton(
                        iconRes = R.drawable.ic_call_end,
                        label = stringResource(R.string.decline),
                        fill = callRed,
                        iconTint = Color.White,
                        sizeDp = Coui.CALL_END_SIZE,
                        onClick = { conn?.onReject() ?: app.calls.performEnd(c.local) },
                    )
                    InCallCircleButton(
                        iconRes = R.drawable.ic_call,
                        label = stringResource(R.string.answer),
                        fill = callGreen,
                        iconTint = Color.White,
                        sizeDp = Coui.CALL_END_SIZE,
                        onClick = { conn?.onAnswer() },
                    )
                }
                Spacer(modifier = Modifier.height(18.dp))
                return@Column
            }

            AnimatedVisibility(visible = showKeys) {
                val rows = listOf(
                    listOf("1" to "", "2" to "ABC", "3" to "DEF"),
                    listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
                    listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
                    listOf("*" to "", "0" to "+", "#" to ""),
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { (k, sub) ->
                                Box(
                                    modifier = Modifier
                                        .width(92.dp)
                                        .height(52.dp)
                                        .clip(CouiCardShape)
                                        .background(colorResource(R.color.incall_btn_off))
                                        .semantics { contentDescription = k }
                                        .clickable { app.calls.performDtmf(c.local, k) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        CouiText(text = k, size = 20f, color = primaryText, medium = true, tabular = true)
                                        if (sub.isNotEmpty()) {
                                            CouiText(text = sub, size = 10f, color = secondaryText)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))
            val (routeName, routeIcon) = when (route) {
                CallAudioState.ROUTE_SPEAKER -> R.string.route_speaker to R.drawable.ic_speaker
                CallAudioState.ROUTE_BLUETOOTH -> R.string.route_bluetooth to R.drawable.ic_bluetooth
                CallAudioState.ROUTE_WIRED_HEADSET -> R.string.route_wired to R.drawable.ic_headset
                else -> R.string.route_speaker to R.drawable.ic_speaker
            }
            val offFill = colorResource(R.color.incall_btn_off)
            val onFill = colorResource(R.color.incall_btn_on)
            val onIcon = colorResource(R.color.incall_btn_on_icon)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                InCallCircleButton(
                    iconRes = if (muted) R.drawable.ic_mic_off else R.drawable.ic_mic,
                    label = stringResource(R.string.mute_mic),
                    fill = if (muted) onFill else offFill,
                    iconTint = if (muted) onIcon else primaryText,
                    onClick = { app.telecom.setMuted(!muted) },
                )
                InCallCircleButton(
                    iconRes = R.drawable.ic_dialpad,
                    label = stringResource(R.string.keypad),
                    fill = if (showKeys) onFill else offFill,
                    iconTint = if (showKeys) onIcon else primaryText,
                    onClick = { showKeys = !showKeys },
                )
                InCallCircleButton(
                    iconRes = routeIcon,
                    label = stringResource(routeName),
                    fill = if (route != CallAudioState.ROUTE_EARPIECE) onFill else offFill,
                    iconTint = if (route != CallAudioState.ROUTE_EARPIECE) onIcon else primaryText,
                    onClick = { nextRoute(audio) },
                )
            }
            if (canHold) {
                Spacer(modifier = Modifier.height(14.dp))
                InCallCircleButton(
                    iconRes = R.drawable.ic_pause,
                    label = stringResource(R.string.hold),
                    fill = if (c.held) onFill else offFill,
                    iconTint = if (c.held) onIcon else primaryText,
                    onClick = { if (c.held) conn?.onUnhold() else conn?.onHold() },
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
            InCallCircleButton(
                iconRes = R.drawable.ic_call_end,
                label = stringResource(R.string.end_call),
                fill = callRed,
                iconTint = Color.White,
                sizeDp = Coui.CALL_END_SIZE,
                onClick = { conn?.onDisconnect() ?: app.calls.performEnd(c.local) },
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    @Composable
    private fun InCallCircleButton(
        iconRes: Int,
        label: String,
        fill: Color,
        iconTint: Color,
        sizeDp: Int = 62,
        onClick: () -> Unit,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(CircleShape)
                    .background(fill)
                    .semantics { contentDescription = label }
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(iconTint),
                    modifier = Modifier.size((sizeDp * 0.44f).dp),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            CouiText(
                text = label,
                size = 12f,
                color = colorResource(R.color.incall_text_secondary),
                maxLines = 1,
            )
        }
    }

    @Composable
    private fun PhoneAppControls(local: String) {
        val t = app.telecom
        val secondaryText = colorResource(R.color.incall_text_secondary)
        when {
            t.inPhoneApp(local) -> {
                CouiPillButton(
                    text = stringResource(R.string.open_phone_app_screen),
                    onClick = { if (t.showPhoneAppCallScreen()) finish() },
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
            t.canMoveToPhoneApp(local) -> {
                CouiPillButton(
                    text = stringResource(R.string.move_to_phone_app),
                    onClick = { if (t.moveToPhoneApp(local)) main.postDelayed({ t.showPhoneAppCallScreen(); finish() }, 800) },
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
            t.usePhoneApp -> {
                CouiText(
                    text = stringResource(R.string.call_not_in_phone_app),
                    size = 13f,
                    color = secondaryText,
                )
                Spacer(modifier = Modifier.height(6.dp))
                CouiPillButton(
                    text = stringResource(R.string.phone_app_open_accounts),
                    onClick = { t.openCallingAccounts(this@CallActivity) },
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    private fun nextRoute(s: CallAudioState?) {
        val mask = s?.supportedRouteMask ?: return
        val choices = buildList {
            if (mask and CallAudioState.ROUTE_EARPIECE != 0) add(CallAudioState.ROUTE_EARPIECE to getString(R.string.route_earpiece))
            if (mask and CallAudioState.ROUTE_SPEAKER != 0) add(CallAudioState.ROUTE_SPEAKER to getString(R.string.route_speaker))
            if (mask and CallAudioState.ROUTE_BLUETOOTH != 0) add(CallAudioState.ROUTE_BLUETOOTH to getString(R.string.route_bluetooth))
            if (mask and CallAudioState.ROUTE_WIRED_HEADSET != 0) add(CallAudioState.ROUTE_WIRED_HEADSET to getString(R.string.route_wired))
        }
        if (choices.size > 2) {
            val idx = choices.indexOfFirst { it.first == s.route }.coerceAtLeast(0)
            CouiAlertDialogBuilder(this)
                .setSingleChoiceItems(choices.map { it.second }.toTypedArray(), idx) { d, w ->
                    app.telecom.setRoute(choices[w].first)
                    d.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            return
        }
        nextAudioRoute(s.supportedRouteMask, s.route)?.let { app.telecom.setRoute(it) }
    }

    private fun updateProximity(route: Int?) {
        val want = route == CallAudioState.ROUTE_EARPIECE
        val pm = getSystemService(PowerManager::class.java)
        if (want && proximity == null && pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            proximity = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "tether:proximity").apply { acquire(4 * 3600_000L) }
        } else if (!want && proximity != null) {
            proximity?.let { if (it.isHeld) it.release() }
            proximity = null
        }
    }

    companion object {
        const val EXTRA_LOCAL = "local"
        const val EXTRA_ANSWER = "answer"
    }
}
