package app.tether.client.screens

import app.tether.client.R
import app.tether.client.screens.ClientFixture.ADA
import app.tether.client.screens.ClientFixture.BOB
import app.tether.client.screens.ClientFixture.app
import app.tether.client.screens.Screens.has
import app.tether.client.screens.Screens.hasDesc
import app.tether.client.screens.Screens.tapDesc
import app.tether.client.screens.Screens.texts
import app.tether.client.ui.CallActivity
import app.tether.core.T
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The client's call screen for each state a call shows: ringing, going, a second call waiting, and the end states that
 * stay on screen for their tone (busy, failed), plus the "no call audio" notice.
 */
@RunWith(ScreenRunner::class)
class CallScreenTest {
    private fun s(id: Int, vararg args: Any) = app.getString(id, *args)

    @Before fun setUp() {
        Screens.fresh()
        ClientFixture.paired()
        ClientFixture.data()
    }

    private fun call(cid: String, num: String, state: String, dir: String = "in", tone: String? = null, since: Long? = null) =
        ClientFixture.receive(T.CALL_STATE, JSONObject().put("cid", cid).put("num", num).put("state", state).put("dir", dir)
            .put("sub", 2).put("hold", true).apply { tone?.let { put("tone", it) }; since?.let { put("since", it) } })

    private fun open() = ClientFixture.open(CallActivity::class.java).get()

    @Test fun aRingingCallOffersAnswerAndDecline() {
        call("c1", ADA, "ringing")
        val a = open()
        assertTrue(texts(a).toString(), has(a, "Ada Test") && has(a, s(R.string.incoming_call) + " · Line A"))
        assertTrue(hasDesc(a, s(R.string.answer)))
        assertTrue(hasDesc(a, s(R.string.decline)))
        assertFalse("no in-call controls while ringing", hasDesc(a, s(R.string.mute_mic)))
    }

    @Test fun aGoingCallHasItsControlsAndTheKeypad() {
        call("c1", BOB, "active", dir = "out", since = System.currentTimeMillis() - 65_000)
        val a = open()
        assertTrue(texts(a).toString(), has(a, "Bob Test") && texts(a).any { it.startsWith("1:0") })
        for (d in listOf(R.string.mute_mic, R.string.keypad, R.string.hold, R.string.end_call)) assertTrue(s(d), hasDesc(a, s(d)))
        assertFalse(hasDesc(a, "5"))
        tapDesc(a, s(R.string.keypad))
        assertTrue("the keypad opens", hasDesc(a, "5"))
    }

    @Test fun aSecondCallShowsAsWaiting() {
        call("c1", BOB, "active", dir = "out", since = System.currentTimeMillis())
        call("c2", ADA, "ringing")
        val a = open()
        val all = texts(a)
        assertTrue("$all", all.contains("Ada Test · " + s(R.string.call_waiting)))
    }

    @Test fun aBusyCallStaysOnScreenWithBusyAndEnd() {
        call("c1", BOB, "dialing", dir = "out")
        val a = open()
        call("c1", BOB, "ended", dir = "out", tone = "busy")
        Screens.idle()
        assertTrue(texts(a).toString(), texts(a).any { it.startsWith(s(R.string.call_busy)) })
        assertTrue(hasDesc(a, s(R.string.end_call)))
        assertFalse("only End while the busy tone plays", hasDesc(a, s(R.string.mute_mic)))
        assertFalse(a.isFinishing)
    }

    @Test fun aFailedCallSaysSo() {
        call("c1", BOB, "dialing", dir = "out")
        val a = open()
        call("c1", BOB, "ended", dir = "out", tone = "congestion")
        Screens.idle()
        assertTrue(texts(a).toString(), texts(a).any { it.startsWith(s(R.string.err_call_failed)) })
    }

    @Test fun aCallWithoutAudioSaysTurnOnWifi() {
        app.state.received(T.STATUS, app.state.status!!.put("helper", JSONObject().put("state", "stopped").put("why", "wifi")), null)
        call("c1", BOB, "active", dir = "out", since = System.currentTimeMillis())
        val a = open()
        assertTrue(texts(a).toString(), has(a, s(R.string.call_no_audio_wifi)))
    }

    @Test fun noCallClosesTheScreen() {
        val a = open()
        assertTrue(a.isFinishing)
    }

    @Test fun theScreenClosesWhenTheCallEnds() {
        call("c1", BOB, "active", dir = "out", since = System.currentTimeMillis())
        val a = open()
        call("c1", BOB, "ended", dir = "out")
        Screens.idle()
        assertTrue(a.isFinishing)
    }

    /** Android 14+ crashes CallActivity if a CallStyle notification is posted outside startForeground without a fullScreenIntent. */
    @Test fun ongoingCallNotificationSetsFullScreenIntentForCallStyle() {
        call("c1", BOB, "dialing", dir = "out")
        open()
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        val ongoing = org.robolectric.Shadows.shadowOf(nm).allNotifications
            .firstOrNull { it.category == android.app.Notification.CATEGORY_CALL }
        assertNotNull("ongoing call notification should be posted", ongoing)
        assertNotNull("CallStyle notification must include fullScreenIntent", ongoing!!.fullScreenIntent)
    }

    /** The 1-second timer tick must keep call controls present and advance the displayed timer. */
    @Test fun timerTickPreservesCallButtons() {
        call("c1", BOB, "active", dir = "out", since = System.currentTimeMillis() - 10_000)
        val a = open()
        assertTrue(hasDesc(a, s(R.string.mute_mic)))
        assertTrue(hasDesc(a, s(R.string.end_call)))
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue("mute button must stay present across timer ticks", hasDesc(a, s(R.string.mute_mic)))
        assertTrue("end button must stay present across timer ticks", hasDesc(a, s(R.string.end_call)))
    }
}
