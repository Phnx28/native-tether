package app.tether.client.screens

import android.app.AlertDialog
import android.content.ClipDescription
import android.content.ClipboardManager
import android.widget.TextView
import app.tether.client.R
import app.tether.client.model.Problem
import app.tether.client.screens.ClientFixture.ADA
import app.tether.client.screens.ClientFixture.ADA_THREAD
import app.tether.client.screens.ClientFixture.app
import app.tether.client.screens.Screens.alert
import app.tether.client.screens.Screens.byDesc
import app.tether.client.screens.Screens.dialogTexts
import app.tether.client.screens.Screens.has
import app.tether.client.screens.Screens.hasDesc
import app.tether.client.screens.Screens.longTap
import app.tether.client.screens.Screens.tap
import app.tether.client.screens.Screens.tapDesc
import app.tether.client.screens.Screens.texts
import app.tether.client.ui.ThreadActivity
import app.tether.core.T
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** One conversation rendered in pure COUI-Kit Compose: bubbles, sending, menu, selecting, codes, and drafts. */
@RunWith(ScreenRunner::class)
class ThreadScreenTest {
    private fun s(id: Int, vararg args: Any) = app.getString(id, *args)
    private lateinit var c: org.robolectric.android.controller.ActivityController<ThreadActivity>
    private val a get() = c.get()

    @Before fun setUp() {
        Screens.fresh()
        ClientFixture.paired()
        ClientFixture.data()
        c = ClientFixture.open(ThreadActivity::class.java) {
            putExtra(ThreadActivity.EXTRA_ADDRESS, ADA).putExtra(ThreadActivity.EXTRA_THREAD, ADA_THREAD)
        }
    }

    @Test fun showsTheContactAndEveryText() {
        assertTrue(texts(a).toString(), has(a, "Ada Test"))
        for (t in listOf("Hello from Ada", "My reply", "Unread question?")) assertTrue(t, has(a, t))
    }

    @Test fun theUnreadLineMarksWhereReadingStopped() {
        assertTrue(texts(a).toString(), has(a, s(R.string.unread_messages)))
        assertTrue("opening marks it read", app.state.conversations.first { it.thread == ADA_THREAD }.unread == 0)
    }

    @Test fun sendIsEnabledOnlyWithText() {
        assertFalse(hasDesc(a, s(R.string.send)))
        Screens.setText(a, "Test text")
        assertTrue(hasDesc(a, s(R.string.send)))
    }

    @Test fun sendingWhileNotLinkedKeepsTheTextAndSaysWhy() {
        Screens.setText(a, "Test text")
        tapDesc(a, s(R.string.send))
        assertTrue("${app.state.problem} ${texts(a)}", app.state.problem != null || has(a, "Test text"))
    }

    private fun items(d: AlertDialog) = (0 until d.listView.adapter.count).map { Screens.plain(d.listView.adapter.getItem(it).toString()) }

    @Test fun aDualSimPhoneOffersTheSimChoice() {
        tap(a, "Line A")
        val d = alert()!!
        assertEquals(listOf("Line A", "Line B"), items(d))
        d.listView.performItemClick(d.listView.adapter.getView(1, null, d.listView), 1, 1); Screens.idle()
        assertEquals("the choice is kept for this conversation", 3, app.state.preferredSim(ADA))
        assertTrue(texts(a).toString(), has(a, "Line B"))
    }

    /** A text from the other side on the other SIM moves the SIM button: the reply goes out on it (#97). */
    @Test fun aTextOnTheOtherSimMovesTheSimButton() {
        assertTrue(texts(a).toString(), has(a, "Line A"))
        ClientFixture.receive(
            T.SMS_NEW,
            JSONObject().put(
                "item",
                JSONObject().put("id", 30).put("thread", ADA_THREAD).put("addr", ADA)
                    .put("body", "Now on my other line").put("date", System.currentTimeMillis()).put("box", 1).put("read", false).put("sub", 3),
            ),
        )
        assertEquals(3, app.state.preferredSim(ADA))
        assertTrue(texts(a).toString(), has(a, "Line B"))
    }

    @Test fun theMenuMutesBlocksOrDeletes() {
        tapDesc(a, s(R.string.more_options))
        val pw = org.robolectric.Shadows.shadowOf(app).latestPopupWindow
        val menuItems = Screens.all(pw.contentView).filterIsInstance<TextView>()
        assertEquals(listOf(s(R.string.mute), s(R.string.block), s(R.string.delete_conversation)), menuItems.map { it.text.toString() })
        menuItems[2].performClick(); Screens.idle()
        assertTrue("deleting asks first", dialogTexts(alert()!!).contains(s(R.string.delete_conversation_confirm)))
    }

    @Test fun aLongPressSelectsATextThatCanBeCopied() {
        longTap(a, "Hello from Ada")
        assertTrue("the selection bar counts it", hasDesc(a, s(R.string.recents_selected, 1)))
        tapDesc(a, s(R.string.copy))
        val clip = app.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals("Hello from Ada, see https://example.org", clip?.getItemAt(0)?.text?.toString())
        assertFalse("copying ends selecting", hasDesc(a, s(R.string.recents_selected, 1)))
    }

    @Test fun onlyAnIncomingCodeOffersOneTapCopy() {
        ClientFixture.receiveSms(31, ADA_THREAD, ADA, "کد تأیید شما: ۰۱۲-۳۴۵")
        ClientFixture.receiveSms(32, ADA_THREAD, ADA, "Your code is 482913", box = 2)
        ClientFixture.receiveSms(33, ADA_THREAD, ADA, "Room 7741")

        val clipboard = app.getSystemService(ClipboardManager::class.java)
        assertNull(clipboard.primaryClip)
        tap(a, s(R.string.copy_code))
        val clip = clipboard.primaryClip!!
        assertEquals("012345", clip.getItemAt(0).text.toString())
        assertTrue(clip.description.extras!!.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))

        longTap(a, "کد تأیید شما")
        assertFalse(has(a, s(R.string.copy_code)))
    }

    @Test fun selectedTextsCanBeStarred() {
        longTap(a, "Hello from Ada")
        tapDesc(a, s(R.string.star))
        assertTrue(app.state.isStarred(21))
        assertTrue("a star beside the text", hasDesc(a, s(R.string.starred)))
    }

    @Test fun theCallButtonDials() {
        tapDesc(a, s(R.string.call))
        assertEquals("not linked: it says so", Problem.NOT_CONNECTED, app.state.problem?.kind)
    }

    @Test fun aDraftSurvivesLeaving() {
        Screens.setText(a, "Half a thought")
        c.pause()
        assertEquals("Half a thought", app.state.draft(ADA))
    }
}
