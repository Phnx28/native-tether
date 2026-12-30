package app.tether.client.ui

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.provider.ContactsContract
import android.provider.Telephony
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import android.widget.Toast
import app.tether.client.ClientApp
import app.tether.client.model.TextSim
import kotlin.math.abs

/**
 * Optional floating Send pill shown ONLY while inside an Oppo Messages (`com.android.mms`) thread.
 * Receives window state events across apps solely to auto-hide immediately when leaving Oppo
 * Messages; never reads node content from any other app.
 */
class MmsFloatingSendService : AccessibilityService() {
    private var wm: WindowManager? = null
    private var pill: TextView? = null
    @Volatile private var lastHeader: String? = null
    @Volatile private var lastPhone: String? = null
    @Volatile private var lastDraft: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WindowManager::class.java)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg != MMS_PACKAGE) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !isTransientOverlay(pkg)) {
                hidePill()
            }
            return
        }
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != MMS_PACKAGE) {
            hidePill()
            return
        }
        val (inChat, header, phone, draft) = inspect(root)
        lastHeader = header
        lastPhone = phone
        lastDraft = draft
        if (inChat) showPill(draft) else hidePill()
    }

    override fun onInterrupt() = hidePill()

    override fun onDestroy() {
        hidePill()
        super.onDestroy()
    }

    private fun isTransientOverlay(pkg: String): Boolean =
        pkg == packageName ||
            pkg == "com.android.systemui" ||
            pkg.contains("inputmethod", ignoreCase = true) ||
            pkg.contains("keyboard", ignoreCase = true) ||
            pkg.contains("gboard", ignoreCase = true) ||
            pkg.contains("sogou", ignoreCase = true)

    private data class ChatCtx(val inChat: Boolean, val header: String?, val phone: String?, val draft: String?)

    private fun inspect(root: AccessibilityNodeInfo): ChatCtx {
        // Prefer exact resource IDs extracted from ColorOS 17 Messages_17.90.0.apk via apktool.
        val draftById = findFirstText(root, ID_DRAFT, ignoreHint = true)
        val recipientById = findFirstText(root, ID_RECIPIENT)
        val titleById = ID_TITLES.firstNotNullOfOrNull { findFirstText(root, it) }

        val allTexts = ArrayList<String>()
        val topTexts = ArrayList<String>()
        val editable = ArrayList<String>()
        val screenH = resources.displayMetrics.heightPixels
        val rect = Rect()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24) return
            node.getBoundsInScreen(rect)
            val txt = node.text?.toString()?.trim().orEmpty()
            if (node.isEditable && rect.top > screenH / 3) {
                editable += if (node.isShowingHintText) "" else txt
            } else if (txt.isNotEmpty() && !node.isEditable) {
                allTexts += txt
                if (rect.top in 0..(screenH / 5)) topTexts += txt
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)

        val draft = draftById?.takeIf { it.isNotBlank() } ?: editable.firstOrNull { it.isNotBlank() }?.trim()
        val phone = recipientById?.takeIf(::isPhoneLike)
            ?: titleById?.takeIf(::isPhoneLike)
            ?: topTexts.firstOrNull(::isPhoneLike)?.trim()
            ?: allTexts.firstOrNull(::isPhoneLike)?.trim()
        val header = titleById?.takeIf { it.isNotBlank() && it.length <= 60 }
            ?: topTexts.firstOrNull { it.isNotBlank() && it.length <= 60 }?.trim()
        val hasComposer = draftById != null || root.findAccessibilityNodeInfosByViewId(ID_DRAFT).isNotEmpty() || editable.isNotEmpty()
        return ChatCtx(hasComposer && (header != null || phone != null), header, phone, draft)
    }

    private fun findFirstText(root: AccessibilityNodeInfo, id: String, ignoreHint: Boolean = false): String? {
        val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull() ?: return null
        for (n in nodes) {
            if (ignoreHint && n.isShowingHintText) continue
            val t = n.text?.toString()?.trim()
            if (!t.isNullOrEmpty()) return t
        }
        return null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showPill(draft: String?) {
        val windowManager = wm ?: return
        val label = if (!draft.isNullOrBlank()) "Send via SIM" else "Reply via SIM"
        pill?.let { it.text = label; return }

        val view = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            paint.isFakeBoldText = true
            setPadding(34, 20, 34, 20)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F01A8CFF"))
                cornerRadius = 60f
            }
            elevation = 12f
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = 28
            y = 260
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        view.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { downX = ev.rawX; downY = ev.rawY; startX = lp.x; startY = lp.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (downX - ev.rawX).toInt()
                    val dy = (downY - ev.rawY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    lp.x = (startX + dx).coerceAtLeast(8)
                    lp.y = (startY + dy).coerceAtLeast(80)
                    runCatching { windowManager.updateViewLayout(view, lp) }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) onTapped(); true }
                else -> false
            }
        }
        runCatching {
            windowManager.addView(view, lp)
            pill = view
        }
    }

    private fun hidePill() {
        val view = pill ?: return
        pill = null
        runCatching { wm?.removeView(view) }
    }

    private fun onTapped() {
        val app = application as ClientApp
        val number = lastPhone ?: lastHeader?.let(::resolveNumber)
        val draft = lastDraft
        if (!number.isNullOrBlank() && !draft.isNullOrBlank() && app.link.isConnected) {
            val sub = TextSim.lastIncoming(app.state.sms, number) ?: app.state.preferredSim(number)
            app.state.sendSms(number, draft, sub)
            Toast.makeText(this, "Sending via ${app.identity.peerName ?: "SIM phone"}…", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(this, ThreadActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!number.isNullOrBlank()) {
                putExtra(ThreadActivity.EXTRA_ADDRESS, number)
                app.state.threadFor(number)?.let { putExtra(ThreadActivity.EXTRA_THREAD, it) }
                putExtra(ThreadActivity.EXTRA_FOCUS, true)
            }
        }
        startActivity(intent)
    }

    private fun resolveNumber(displayName: String): String? {
        if (isPhoneLike(displayName)) return displayName
        if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runCatching {
                contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME}=?",
                    arrayOf(displayName),
                    null,
                )?.use { if (it.moveToFirst()) return it.getString(0) }
            }
        }
        return runCatching {
            contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS),
                null,
                null,
                "${Telephony.Sms.DATE} DESC LIMIT 1",
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
    }

    companion object {
        const val MMS_PACKAGE = "com.android.mms"
        private const val ID_DRAFT = "com.android.mms:id/embedded_text_editor"
        private const val ID_RECIPIENT = "com.android.mms:id/recipient_text_view"
        private val ID_TITLES = listOf(
            "com.android.mms:id/conversation_title",
            "com.android.mms:id/custom_toolbar_title",
            "com.android.mms:id/toolbar_title",
        )
        private val phoneLike = Regex("""^\+?[\d\s\-()]{3,20}$""")
        fun isPhoneLike(text: String): Boolean = phoneLike.matches(text.trim())
    }
}
