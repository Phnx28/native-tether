package app.tether.client.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telecom.CallAudioState
import app.tether.client.calls.nextAudioRoute
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.GridLayout
import android.widget.LinearLayout
import app.tether.client.R
import app.tether.client.calls.CallAudioNotice
import app.tether.client.calls.CallEndTone
import app.tether.client.calls.LocalCall
import app.tether.client.calls.MicPolicy
import app.tether.client.link.LinkService

/**
 * The call screen (self-managed calls show the app's own): who, SIM, state and time; answer / decline while ringing;
 * mute, audio route (earpiece, speaker, Bluetooth, wired), hold, keypad and end. The screen goes off at the ear.
 */
class CallActivity : Activity() {
    private lateinit var root: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private val listener: () -> Unit = { render() }
    private var local: String? = null
    private var showKeys = false
    private var proximity: PowerManager.WakeLock? = null
    private var seenCall = false
    private var lastCallNumber: String? = null
    private var lastCallConnectedAt: Long? = null
    private var lastNotifiedCallKey: String? = null
    private var lastUiKey: String? = null
    private var timerView: android.widget.TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true); setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(48), dp(20), dp(28))
            background = couiIncallBackground()
        }
        setContentView(root)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.insetsController?.setSystemBarsAppearance(
                0,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
            )
        }
        fitSystemBars(root)
        handle(intent)
        // A call is starting: ask for the microphone again if it is still refused (Android stops showing the question
        // after two refusals; the warning below then says where to allow it).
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
        render()
    }

    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: android.content.Intent) {
        i.getStringExtra(EXTRA_LOCAL)?.let { local = it }
        if (i.getBooleanExtra(EXTRA_ANSWER, false)) local?.let { l -> app.telecom.connection(l)?.onAnswer() }
        render()
    }

    override fun onResume() {
        super.onResume()
        // In front now: the link service may become a microphone service (Android refuses that from the background).
        if (app.calls.hasCalls) LinkService.callMode(this, on = true, visibleRequest = true)
        app.addListener(listener); tick(); render()
    }
    override fun onPause() { app.removeListener(listener); main.removeCallbacksAndMessages(null); super.onPause() }
    override fun onDestroy() { proximity?.let { if (it.isHeld) it.release() }; super.onDestroy() }

    private fun tick() {
        main.postDelayed({
            val c = current()
            if (c != null && c.state != "ringing" && c.endTone == null) {
                // Only update the timer text every second — never rebuild/detach button views mid-tap.
                timerView?.text = stateLine(c)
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
            else -> c.connectedAt?.let { val s = ((System.currentTimeMillis() - it) / 1000).coerceAtLeast(0); "%d:%02d".format(s / 60, s % 60) } ?: getString(R.string.call_active)
        }
        return listOfNotNull(stateText, sim).joinToString(" · ")
    }

    private fun current(): LocalCall? {
        val calls = app.calls.calls
        return calls.firstOrNull { it.local == local } ?: calls.firstOrNull()
    }

    private fun render() {
        val c = current()
        if (c == null) {
            if (seenCall) {
                local?.let { app.notifier.cancelOngoingCall(it) }
                val dur = lastCallConnectedAt?.let { ((System.currentTimeMillis() - it) / 1000).coerceAtLeast(0) }
                if (dur != null && lastCallNumber != null) {
                    android.widget.Toast.makeText(
                        this,
                        "${getString(R.string.call_ended)} · %d:%02d".format(dur / 60, dur % 60),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            if (seenCall || app.calls.calls.isEmpty()) { updateProximity(null); finish() }
            return
        }
        seenCall = true
        local = c.local
        lastCallNumber = c.number
        c.connectedAt?.let { lastCallConnectedAt = it }
        if (c.state != "ringing" && c.endTone == null) {
            val notifyKey = "${c.local}|${c.state}|${c.connectedAt != null}"
            if (notifyKey != lastNotifiedCallKey) {
                lastNotifiedCallKey = notifyKey
                app.notifier.showOngoingCall(c.local)
            }
        }
        val helper = app.state.status?.optJSONObject("helper")
        val audioNotice = CallAudioNotice.forCall(c.state, helper?.optString("state"), helper?.optString("why"), helper?.optString("noCallAudio"))
        val audio = app.telecom.audioState
        val route = audio?.route ?: CallAudioState.ROUTE_EARPIECE
        val muted = app.audio.muted
        val canHold = app.calls.cidOf(c.local) != null
        val others = app.calls.calls.filter { it.local != c.local }
        val t = app.telecom
        val phoneAppState = when {
            t.inPhoneApp(c.local) -> 1
            t.canMoveToPhoneApp(c.local) -> 2
            t.usePhoneApp -> 3
            else -> 0
        }
        val uiKey = listOf(
            c.local, c.name, c.number, c.sub, c.state, c.alerting, c.incoming, c.endTone, c.held,
            showKeys, muted, route, canHold, audioNotice, app.micWarning, phoneAppState,
            others.map { "${it.local}:${it.state}:${it.name ?: it.number}" },
        ).joinToString("|")
        if (uiKey == lastUiKey) {
            timerView?.text = stateLine(c)
            return
        }
        lastUiKey = uiKey
        root.removeAllViews()
        root.background = couiIncallBackground(
            ringing = c.state == "ringing" && c.incoming,
            ended = c.endTone != null || c.state == "ended",
        )
        if (!showKeys) {
            root.addView(avatar(c.name ?: app.format(c.number), app.state.photo(c.number), Coui.CALL_AVATAR_SIZE).apply {
                (layoutParams as LinearLayout.LayoutParams).apply {
                    marginEnd = 0
                    topMargin = dp(24)
                    bottomMargin = dp(18)
                }
            })
        }
        root.addView(label(c.name ?: app.format(c.number), size = 26f, bold = true).apply {
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        })
        if (c.name != null) root.addView(label(app.format(c.number), size = 14f).apply {
            setTextColor(android.graphics.Color.argb(0xB8, 0xFF, 0xFF, 0xFF))
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(0, dp(4), 0, 0)
        })
        timerView = label(stateLine(c), size = 16f).apply {
            setTextColor(android.graphics.Color.argb(0xCC, 0xFF, 0xFF, 0xFF))
            typeface = couiNumberFont(medium = true)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(0, dp(10), 0, dp(28))
        }
        root.addView(timerView)
        if (audioNotice == CallAudioNotice.NEEDS_WIFI)
            // The Android phone's audio helper is down and cannot start without Wi-Fi: the call has no audio at all.
            root.addView(label(getString(R.string.call_no_audio_wifi), R.color.warn, 14f).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER; setPadding(0, 0, 0, dp(16)) })
        if (c.endTone != null) {
            // Busy / failed: its tone plays for a few seconds; End stops it at once.
            root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
            root.addView(actionRow(
                couiIncallAction(R.drawable.ic_call_end, getString(R.string.end_call), solidColorId = R.color.call_red, sizeDp = Coui.CALL_END_SIZE) {
                    app.telecom.connection(c.local)?.onDisconnect() ?: app.calls.performEnd(c.local)
                },
            ).apply { setPadding(0, dp(16), 0, dp(12)) })
            updateProximity(null)
            return
        }
        app.micWarning?.let { root.addView(label(getString(micText(it)), R.color.warn, 14f).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER; setPadding(0, 0, 0, dp(16)) }) }
        // Another call (waiting or on hold): tap to show it here.
        for (o in others) root.addView(label("${o.name ?: app.format(o.number)} · ${getString(if (o.state == "holding") R.string.call_on_hold else R.string.call_waiting)}", R.color.warn, 14f).apply {
            gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER; setPadding(dp(16), dp(12), dp(16), dp(12)); minHeight = dp(48)
            pressableCard(R.color.surface, 24f) { local = o.local; render() }
        }, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(8) })
        phoneAppRow(c.local)
        val conn = app.telecom.connection(c.local)
        if (c.state == "ringing" && c.incoming) {
            root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
            root.addView(actionRow(
                couiIncallAction(R.drawable.ic_call_end, getString(R.string.decline), solidColorId = R.color.call_red, sizeDp = Coui.CALL_END_SIZE) { conn?.onReject() ?: app.calls.performEnd(c.local) },
                couiIncallAction(R.drawable.ic_call, getString(R.string.answer), solidColorId = R.color.call_green, sizeDp = Coui.CALL_END_SIZE) { conn?.onAnswer() },
            ))
            root.addView(answerSwipe {
                if (app.calls.calls.any { it.local == c.local && it.state == "ringing" }) conn?.onAnswer()
            })
            updateProximity(null)
            return
        }
        if (showKeys) {
            val keys = listOf("1" to "", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "*" to "", "0" to "+", "#" to "")
            val grid = GridLayout(this).apply { columnCount = 3; layoutDirection = View.LAYOUT_DIRECTION_LTR }
            for ((k, sub) in keys) grid.addView(couiDialKey(k, sub, heightDp = 52, translucent = true) {
                app.calls.performDtmf(c.local, k)
            }, GridLayout.LayoutParams().apply {
                width = dp(92); height = dp(52); setMargins(dp(5), dp(5), dp(5), dp(5))
            })
            root.addView(grid, LinearLayout.LayoutParams(-2, -2))
        }
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val (routeName, routeIcon) = when (route) {
            CallAudioState.ROUTE_SPEAKER -> R.string.route_speaker to R.drawable.ic_speaker
            CallAudioState.ROUTE_BLUETOOTH -> R.string.route_bluetooth to R.drawable.ic_bluetooth
            CallAudioState.ROUTE_WIRED_HEADSET -> R.string.route_wired to R.drawable.ic_headset
            else -> R.string.route_speaker to R.drawable.ic_speaker   // on the earpiece: the switch reads "Speaker", off
        }
        val controls = listOfNotNull(
            couiIncallAction(if (muted) R.drawable.ic_mic_off else R.drawable.ic_mic, getString(R.string.mute_mic), checked = muted) { app.telecom.setMuted(!muted) },
            couiIncallAction(R.drawable.ic_dialpad, getString(R.string.keypad), checked = showKeys) { showKeys = !showKeys; render() },
            couiIncallAction(routeIcon, getString(routeName), checked = route != CallAudioState.ROUTE_EARPIECE) { nextRoute(audio) },
            if (canHold) couiIncallAction(R.drawable.ic_pause, getString(R.string.hold), checked = c.held) { if (c.held) conn?.onUnhold() else conn?.onHold() } else null,
        )
        root.addView(actionRow(*controls.take(3).toTypedArray()))
        if (controls.size > 3) root.addView(actionRow(*controls.drop(3).toTypedArray()).apply { setPadding(0, dp(12), 0, 0) })
        root.addView(actionRow(
            couiIncallAction(R.drawable.ic_call_end, getString(R.string.end_call), solidColorId = R.color.call_red, sizeDp = Coui.CALL_END_SIZE) { conn?.onDisconnect() ?: app.calls.performEnd(c.local) },
        ).apply { setPadding(0, dp(22), 0, dp(10)) })
        updateProximity(route)
    }

    /**
     * The way to the Phone app from here: its own call screen for a call that is in the Phone app; "Move to the Phone
     * app" for a call in this screen when a Tether calling account is on; else, with the setting on, why the call is
     * here and where to turn an account on.
     */
    private fun phoneAppRow(local: String) {
        val t = app.telecom
        when {
            t.inPhoneApp(local) -> root.addView(button(getString(R.string.open_phone_app_screen), Look.TONAL, iconId = R.drawable.ic_call) {
                if (t.showPhoneAppCallScreen()) finish()
            })
            t.canMoveToPhoneApp(local) -> root.addView(button(getString(R.string.move_to_phone_app), Look.TONAL, iconId = R.drawable.ic_call) {
                // The Phone app rings a ringing call itself; a running one shows in its call screen once moved.
                if (t.moveToPhoneApp(local)) main.postDelayed({ t.showPhoneAppCallScreen(); finish() }, 800)
            })
            t.usePhoneApp -> {
                root.addView(label(getString(R.string.call_not_in_phone_app), R.color.muted, 13f).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER })
                root.addView(button(getString(R.string.phone_app_open_accounts), Look.TEXT) { t.openCallingAccounts(this) })
            }
        }
    }

    /** One-tap route picker when Bluetooth / wired headset is attached; otherwise toggles Earpiece ↔ Speaker. */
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
            android.app.AlertDialog.Builder(this)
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

    /** Screen off at the ear while the call is on the earpiece (not on speaker or a headset). */
    private fun updateProximity(route: Int?) {
        val want = route == CallAudioState.ROUTE_EARPIECE
        val pm = getSystemService(PowerManager::class.java)
        if (want && proximity == null && pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK))
            proximity = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "tether:proximity").apply { acquire(4 * 3600_000L) }
        else if (!want && proximity != null) { proximity?.let { if (it.isHeld) it.release() }; proximity = null }
    }

    companion object { const val EXTRA_LOCAL = "local"; const val EXTRA_ANSWER = "answer" }
}
