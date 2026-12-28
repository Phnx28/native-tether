package app.tether.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.tether.R
import app.tether.TetherApp
import app.tether.core.CallEntry
import app.tether.core.Contact
import app.tether.core.ContactSearch
import app.tether.core.KeypadMatch
import app.tether.data.Ussd
import app.tether.data.UssdCode
import app.tether.telecom.CallRegistry
import app.tether.telecom.CallScreen
import org.json.JSONObject

/**
 * The Android phone's own dial pad and recent calls (ACTION_DIAL, tel: links, the call log view, the missed-call
 * notification), for when no client is near: a key pad, one Call button per SIM, carrier codes with their answer shown
 * here, dialer secret codes, voicemail on a long press of 1. Until 1.3.0 it was a bare number field.
 */
class DialerActivity : Activity() {
    private lateinit var app: TetherApp
    private lateinit var number: EditText
    private lateinit var recents: LinearLayout
    private var contacts = emptyList<Contact>()
    private var index = KeypadMatch.Index(emptyList())
    private lateinit var matches: LinearLayout
    private var missedOnly = false
    private var recentRows = emptyList<CallEntry>()
    private var recentNames = emptyList<String?>()
    private var generation = 0
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as TetherApp
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(32), dp(16), dp(24)); gravity = Gravity.CENTER_HORIZONTAL
        }
        number = EditText(this).apply {
            hint = getString(R.string.dialer_hint); textSize = 30f; gravity = Gravity.CENTER; setTextColor(getColor(R.color.text))
            setHintTextColor(getColor(R.color.muted)); inputType = android.text.InputType.TYPE_CLASS_PHONE
            textDirection = View.TEXT_DIRECTION_LTR; showSoftInputOnFocus = false; background = null
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val field = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        field.addView(number)
        field.addView(key("⌫") { erase() }.apply {
            contentDescription = getString(R.string.dial_delete); textSize = 20f
            setOnLongClickListener { number.setText(""); true }
        })
        root.addView(field, LinearLayout.LayoutParams(-1, -2))
        matches = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(matches, LinearLayout.LayoutParams(-1, -2))
        number.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) = showMatches()
        })
        for (line in listOf("123", "456", "789", "*0#")) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            for (d in line) row.addView(key(d.toString()) { type(d.toString()) }.apply {
                when (d) {
                    '0' -> setOnLongClickListener { type("+"); true }
                    '1' -> setOnLongClickListener { voicemail(); true }
                }
            })
            root.addView(row)
        }
        val calls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) }
        val sims = runCatching { app.sims.sims() }.getOrDefault(emptyList())
        // One Call button per SIM on a dual-SIM phone (never Android's "ask every time"), one plain button otherwise.
        if (sims.size > 1) for (s in sims) calls.addView(callButton(getString(R.string.dial_on_sim, s.optString("name"))) { place(s.optInt("sub")) })
        else calls.addView(callButton(getString(R.string.dial)) { place(sims.firstOrNull()?.optInt("sub")) })
        root.addView(calls)
        val tabs = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun tab(title: Int, action: (TextView) -> Unit) {
            tabs.addView(text(getString(title), R.color.accent, 14f).apply {
                gravity = Gravity.CENTER
                setOnClickListener { action(this) }
            }, LinearLayout.LayoutParams(0, dp(52), 1f))
        }
        tab(R.string.dialer_contacts) { directory(false) }
        tab(R.string.dialer_favorites) { directory(true) }
        tab(R.string.dialer_missed) {
            missedOnly = !missedOnly
            it.text = getString(if (missedOnly) R.string.dialer_all else R.string.dialer_missed)
            showRecents(recentRows, recentNames)
        }
        root.addView(tabs, LinearLayout.LayoutParams(-1, -2))
        root.addView(TextView(this).apply {
            text = getString(R.string.dialer_recents).uppercase(resources.configuration.locales[0]); textSize = 12f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.accent)); letterSpacing = 0.08f; setPadding(dp(4), dp(16), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(-1, -2); textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        })
        recents = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply { setColor(getColor(R.color.surface)); cornerRadius = dp(16).toFloat() }
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        root.addView(recents)
        setContentView(ScrollView(this).apply { addView(root); setBackgroundColor(getColor(R.color.background)) })
        fill(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        fill(intent)
    }

    private fun fill(i: android.content.Intent?) {
        val n = i?.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart ?: return
        number.setText(n); number.setSelection(number.text.length)
    }

    @SuppressLint("MissingPermission")   // MODIFY_PHONE_STATE or the default phone app: Tether is the latter
    override fun onResume() {
        super.onResume()
        loadRecents()
        // Seen here: Android marks the missed calls read and takes their notification back (MissedCalls).
        runCatching { getSystemService(TelecomManager::class.java).cancelMissedCallsNotification() }
    }

    private fun type(s: String) {
        val at = number.selectionStart.takeIf { it >= 0 } ?: number.text.length
        number.text.insert(at, s)
    }

    private fun erase() {
        val at = number.selectionStart.let { if (it < 0) number.text.length else it }
        if (at > 0) number.text.delete(at - 1, at)
    }

    private fun place(sub: Int?) {
        val n = number.text.toString().trim()
        if (n.isEmpty()) return
        // *#*#…#*#*: the code goes to the app that registered it, as the phone's own dialer would send it.
        CallScreen.secretCode(n)?.let { code ->
            runCatching { getSystemService(TelephonyManager::class.java).sendDialerSpecialCode(code) }
                .onFailure { Toast.makeText(this, getString(R.string.dial_failed, it.javaClass.simpleName), Toast.LENGTH_LONG).show() }
            number.setText(""); return
        }
        // A carrier code (*123#): sent as a USSD request so its answer shows here, whatever this phone's telephony does
        // with codes dialed as calls.
        if (UssdCode.valid(n)) { ussd(n, sub); return }
        val err = CallRegistry.dial(this, n, sub)
        if (err != null) Toast.makeText(this, getString(R.string.dial_failed, err), Toast.LENGTH_LONG).show() else number.setText("")
    }

    private fun ussd(code: String, sub: Int?) {
        val dialog = AlertDialog.Builder(this).setTitle(code).setMessage(R.string.ussd_waiting)
            .setPositiveButton(android.R.string.ok, null).show()
        Thread {
            val r: JSONObject = Ussd(this).send(code, sub)
            main.post {
                if (isFinishing) return@post
                dialog.setMessage(if (r.optBoolean("ok")) r.optString("text") else getString(R.string.ussd_failed) + "\n" + r.optString("err"))
            }
        }.start()
        number.setText("")
    }

    @SuppressLint("MissingPermission")
    private fun voicemail() {
        val extras = Bundle()
        app.sims.accountFor(null)?.let { extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it) }
        runCatching { getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("voicemail", "", null), extras) }
            .onFailure { Toast.makeText(this, getString(R.string.dial_failed, it.message ?: it.javaClass.simpleName), Toast.LENGTH_LONG).show() }
    }

    private fun fillNumber(value: String) {
        number.setText(value)
        number.setSelection(number.text.length)
        number.requestFocus()
        number.post { (number.rootView.findViewById<View>(android.R.id.content) as? android.view.ViewGroup)
            ?.let { it.getChildAt(0) as? ScrollView }?.smoothScrollTo(0, 0) }
    }

    private fun showMatches() {
        matches.removeAllViews()
        val query = number.text.toString()
        if (query.length < 2 || query.any { it == '*' || it == '#' }) return
        for (hit in index.suggestions(query).filter { it.number != query }.take(2)) {
            matches.addView(text(hit.name + "  ·  " + hit.number, R.color.accent, 15f).apply {
                gravity = Gravity.CENTER
                setOnClickListener { fillNumber(hit.number) }
            }, LinearLayout.LayoutParams(-1, dp(48)))
        }
    }

    private fun directory(favorites: Boolean) {
        val people = contacts.filter { !favorites || it.starred }.flatMap { c ->
            c.phones.filter { it.n.isNotBlank() }.map { c.name to it.n }
        }
        val adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf<String>())
        val search = EditText(this).apply { setHint(R.string.dialer_search); setSingleLine() }
        var shown = people
        fun filter() {
            shown = people.filter { ContactSearch.matches(search.text.toString(), listOf(it.first), listOf(it.second)) }
            adapter.clear()
            adapter.addAll(shown.map { it.first + "  ·  " + it.second })
            search.setHint(if (shown.isEmpty()) R.string.dialer_empty else R.string.dialer_search)
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) = filter()
        })
        filter()
        AlertDialog.Builder(this).setTitle(if (favorites) R.string.dialer_favorites else R.string.dialer_contacts)
            .setCustomTitle(search).setAdapter(adapter) { _, i -> fillNumber(shown[i].second) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun loadRecents() {
        val load = ++generation
        Thread {
            val list = runCatching { app.callLog.since(0, 40).reversed() }.getOrDefault(emptyList())
            val names = list.map { it.name ?: it.num.takeIf { n -> n.isNotEmpty() }?.let(app.contacts::nameFor) }
            val people = app.contacts.all(withPhotos = false).sortedBy { ContactSearch.fold(it.name) }
            val prepared = KeypadMatch.Index(people)
            main.post {
                if (isFinishing || isDestroyed || generation != load) return@post
                contacts = people
                index = prepared
                recentRows = list
                recentNames = names
                showMatches()
                showRecents(list, names)
            }
        }.start()
    }

    private fun showRecents(list: List<CallEntry>, names: List<String?>) {
        recents.removeAllViews()
        val visible = list.indices.filter { !missedOnly || list[it].type == CallLog.Calls.MISSED_TYPE }
        if (visible.isEmpty()) {
            recents.addView(text(getString(R.string.dialer_recents_empty), R.color.muted, 14f))
            return
        }
        val groups = mutableListOf<MutableList<Int>>()
        for (i in visible) {
            val previous = groups.lastOrNull()?.lastOrNull()?.let(list::get)
            val e = list[i]
            if (previous == null || e.num.isBlank() || previous.num != e.num || previous.type != e.type ||
                previous.sub != e.sub || kotlin.math.abs(previous.date - e.date) !in 0L..3600000L) groups.add(mutableListOf())
            groups.last().add(i)
        }
        for (group in groups) {
            val i = group.first()
            val e = list[i]
            val missed = e.type == CallLog.Calls.MISSED_TYPE
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8)); isClickable = true
                // A tap puts the number in the field; Call (on the SIM chosen) places it.
                setOnClickListener { fillNumber(e.num) }
            }
            row.addView(text(names[i] ?: e.num.ifEmpty { getString(R.string.unknown_caller) }, if (missed) R.color.bad else R.color.text, 16f))
            val kind = getString(when (e.type) {
                CallLog.Calls.MISSED_TYPE -> R.string.call_type_missed
                CallLog.Calls.OUTGOING_TYPE -> R.string.call_type_out
                CallLog.Calls.REJECTED_TYPE -> R.string.call_type_rejected
                CallLog.Calls.BLOCKED_TYPE -> R.string.call_type_blocked
                else -> R.string.call_type_in
            })
            val sim = simName(e.sub)
            row.addView(text(listOfNotNull(kind, group.size.takeIf { it > 1 }?.let { "×$it" }, sim, DateUtils.getRelativeTimeSpanString(e.date).toString()).joinToString(" · "), R.color.muted, 13f))
            recents.addView(row)
        }
    }

    private val simNames by lazy {
        runCatching { app.sims.sims() }.getOrDefault(emptyList()).takeIf { it.size > 1 }
            ?.associate { it.optInt("sub") to it.optString("name") } ?: emptyMap()
    }
    private fun simName(sub: Int?): String? = sub?.let { simNames[it] }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(t: String, colorId: Int, size: Float) = TextView(this).apply {
        text = t; textSize = size; setTextColor(getColor(colorId)); textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }

    private fun key(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 26f; setTextColor(getColor(R.color.text))
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(getColor(R.color.surface)) }
        layoutParams = LinearLayout.LayoutParams(dp(72), dp(72)).apply { setMargins(dp(12), dp(6), dp(12), dp(6)) }
        setOnClickListener { onClick() }
    }

    private fun callButton(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 15f; setTextColor(getColor(R.color.text))
        background = GradientDrawable().apply { cornerRadius = dp(36).toFloat(); setColor(getColor(R.color.ok)) }
        layoutParams = LinearLayout.LayoutParams(-2, dp(72)).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) }
        minWidth = dp(96); setPadding(dp(16), 0, dp(16), 0)
        setOnClickListener { onClick() }
    }
}
