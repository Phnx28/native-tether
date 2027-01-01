package app.tether.client.ui

import app.tether.client.model.BatteryAlert
import app.tether.client.model.CallSimSetting
import app.tether.client.report.ClientReport
import app.tether.client.report.ReportUi
import app.tether.client.update.UpdateUi
import app.tether.client.update.Updater
import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import app.tether.client.R
import app.tether.client.link.BleCentral
import app.tether.client.link.LinkService
import app.tether.client.model.ChatCategory
import app.tether.client.model.Conversation
import app.tether.core.KeypadMatch
import app.tether.client.model.RecentsLayout
import app.tether.client.model.incoming
import app.tether.client.model.Search
import app.tether.client.model.UssdCodes
import app.tether.client.model.dialable
import app.tether.core.CallEntry
import app.tether.core.Contact
import app.tether.core.Phone

/** Recents, Contacts (Favourites), Keypad, Messages and Link: the iPhone app's five tabs. */
class MainActivity : Activity() {
    private lateinit var content: FrameLayout
    private lateinit var banner: LinearLayout
    private lateinit var status: TextView
    private lateinit var headerTitle: TextView
    private lateinit var headerSubtitle: TextView
    private lateinit var headerControls: LinearLayout
    private lateinit var headerBox: LinearLayout
    private var searchOpen = false
    private var msgFiltersOpen = false
    private val tabs = ArrayList<TabView>()
    private var tab = TAB_RECENTS
    private var keypadOpen = false
    private var backWhileKeypad: Any? = null
    private val listener: () -> Unit = { render() }
    private val updater by lazy { Updater.get(this, "Tether-Client") }
    private var query = ""
    private var number = StringBuilder()
    private var list: ListView? = null
    /** The frame around [list], and Recents' floating date bubble in it (null until Recents shows). */
    private var listFrame: FrameLayout? = null
    private var dayBubble: TextView? = null
    private var listTab = -1
    private val linkViews by lazy { LinkViews(this) }
    /** The Link sub-page open (Network, Pairing, Diagnostics), else the Link menu; Back returns to the menu. */
    private var linkSection: LinkSection? = null
    /** The page [linkTab] drew last (its scroll is kept while it redraws), and the menu's scroll to come back to. */
    private var shownLinkPage: LinkSection? = null
    private var linkMenuScroll = 0
    private var backFromLinkPage: Any? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = savedInstanceState?.getInt("tab")?.takeIf { it in TAB_NAMES.indices }
            ?: if (app.identity.isPaired) TAB_RECENTS else TAB_LINK
        keypadOpen = savedInstanceState?.getBoolean("keypadOpen", false) == true && tab == TAB_RECENTS
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(col(R.color.background)) }
        headerBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
            elevation = 0f
        }
        headerControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
        }
        headerBox.addView(headerControls, LinearLayout.LayoutParams(-1, -2))
        headerTitle = label(getString(R.string.app_name), size = 32f, bold = true).apply {
            typeface = Typeface.create("sans-serif-semibold", Typeface.NORMAL)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.4f)
            letterSpacing = -0.02f
            setPadding(0, dp(10), 0, 0)
        }
        headerBox.addView(headerTitle)
        headerSubtitle = label("", R.color.muted, 14f).apply {
            maxLines = 1; setPadding(0, dp(2), 0, 0); visibility = View.GONE
        }
        headerBox.addView(headerSubtitle)
        status = label("", R.color.muted, 12f).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; visibility = View.GONE
        }
        headerBox.addView(status)
        root.addView(headerBox)
        banner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), 0) }
        val stage = FrameLayout(this)
        content = FrameLayout(this)
        stage.addView(content, FrameLayout.LayoutParams(-1, -1))
        // Floats over the page instead of pushing it down: warnings and the call banner overlay the list.
        stage.addView(banner, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        // Signature ColorOS 17 floating glass capsule bottom navigation bar (Iris bottomBar RenderEffect + subtle hardware edge).
        val navMaterial = GlassMaterials.bottomBar(!resources.getBoolean(R.bool.light_bars))
        navBlurView = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.FIT_XY
            setBackgroundColor(navMaterial.over(col(R.color.background)))
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    val r = dp(28).toFloat()
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
            navMaterial.buildRenderEffect(resources.displayMetrics.density, snapshotScale = 0.5f)?.let { setRenderEffect(it) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        stage.addView(navBlurView, FrameLayout.LayoutParams(-1, dp(56), Gravity.BOTTOM).apply {
            setMargins(dp(Coui.NAV_MARGIN_H), 0, dp(Coui.NAV_MARGIN_H), dp(Coui.NAV_MARGIN_B))
        })
        val bar = FrameLayout(this).apply {
            minimumHeight = dp(56)
            elevation = dp(14).toFloat()
            OplusGlass.applyEdge(this, edgeType = 1, edgeWidthDp = 1.6f, edgeAlpha = 0.14f)
        }
        val composeNav = couiComposeView {
            val selected = navSelectedTab.intValue
            val missed = navMissedCount.intValue
            val unread = navUnreadTotal.intValue
            val items = TAB_NAMES.mapIndexed { i, name ->
                val label = getString(name)
                val badge = when (i) {
                    TAB_RECENTS -> missed
                    TAB_MESSAGES -> unread
                    else -> 0
                }
                val desc = if (badge > 0) getString(R.string.tab_badge, label, badge) else label
                NavTabItem(iconRes = TAB_ICONS[i], label = label, badgeCount = badge, contentDescription = desc)
            }
            TetherBottomNavBar(
                tabs = items,
                selectedIndex = selected,
                onSelect = { select(it) },
            )
        }
        bar.addView(composeNav, FrameLayout.LayoutParams(-1, -1))
        navBar = bar
        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (bar.height > 0 && navBlurView.layoutParams?.height != bar.height) {
                navBlurView.layoutParams = FrameLayout.LayoutParams(-1, bar.height, Gravity.BOTTOM).apply {
                    setMargins(dp(Coui.NAV_MARGIN_H), 0, dp(Coui.NAV_MARGIN_H), dp(Coui.NAV_MARGIN_B))
                }
            }
            scheduleNavBlur()
        }
        stage.addView(bar, FrameLayout.LayoutParams(-1, dp(56), Gravity.BOTTOM).apply {
            bottomMargin = dp(Coui.NAV_MARGIN_B)
        })
        stage.viewTreeObserver.addOnScrollChangedListener { scheduleNavBlur() }
        root.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        fitSystemBars(root)
        handleIntent(intent)
        askPermissions()
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleIntent(intent) }

    private fun handleIntent(i: Intent?) {
        i?.getIntExtra(EXTRA_TAB, -1)?.takeIf { it in TAB_NAMES.indices }?.let { tab = it; keypadOpen = false }
        i?.getStringExtra(EXTRA_NUMBER)?.let { number = StringBuilder(dialable(it)); tab = TAB_RECENTS; keypadOpen = true }
        listTab = -1
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
        outState.putBoolean("keypadOpen", keypadOpen)
    }

    override fun onResume() {
        super.onResume()
        app.addListener(listener)
        updater.addListener(listener)
        updater.maybeCheckDaily()
        app.appVisible = true
        if (app.calls.hasCalls) LinkService.callMode(this, on = true, visibleRequest = true)
        render()
    }

    override fun onPause() {
        app.removeListener(listener)
        updater.removeListener(listener)
        app.appVisible = false
        super.onPause()
    }

    private fun askPermissions() {
        val want = app.linkPermissions() + listOfNotNull(Manifest.permission.RECORD_AUDIO,
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null)
        val missing = want.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
        else if (app.identity.isPaired) LinkService.start(this)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1 && Manifest.permission.RECORD_AUDIO in permissions &&
            app.hasMicPermission() && app.calls.hasCalls) {
            LinkService.callMode(this, on = true, visibleRequest = true)
        }
        if (app.identity.isPaired) LinkService.start(this)
        render()
    }

    private fun select(i: Int) {
        if (tab == TAB_RECENTS && i != TAB_RECENTS) app.state.markRecentsSeen()
        tab = i; keypadOpen = false; query = ""; searchOpen = false; listTab = -1
        watchKeypadBack(false)
        if (linkSection != null) { linkSection = null; watchLinkBack(false) }
        if (picked != null || pickedChats != null) { picked = null; pickedChats = null; watchBack(false) }
        navBlurView.setImageDrawable(null)
        render()
        scheduleNavBlur()
    }

    private fun openKeypad(prefill: String? = null) {
        prefill?.let { number = StringBuilder(dialable(it)) }
        tab = TAB_RECENTS; keypadOpen = true; query = ""; searchOpen = false; listTab = -1
        if (picked != null || pickedChats != null) { picked = null; pickedChats = null; watchBack(false) }
        // Cancel a close animation still running, so it cannot fade the sheet out under the reopened keypad.
        if (::keypadSheet.isInitialized) { keypadSheet.animate().cancel(); keypadSheet.alpha = 1f }
        watchKeypadBack(true)
        render()
    }

    private fun closeKeypad() {
        if (!keypadOpen) return
        keypadOpen = false; listTab = -1
        watchKeypadBack(false)
        val sheet = if (::keypadSheet.isInitialized && keypadRoot?.parent != null) keypadSheet else null
        if (sheet != null && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            sheet.animate().alpha(0f).setDuration(Coui.FADE_MS).setInterpolator(Coui.EASE_STANDARD)
                .withEndAction { if (!keypadOpen) render() }.start()
        } else {
            render()
        }
    }

    private fun watchKeypadBack(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) {
            val d = onBackInvokedDispatcher
            if (on && backWhileKeypad == null) {
                val cb = android.window.OnBackInvokedCallback { closeKeypad() }
                d.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
                backWhileKeypad = cb
            } else if (!on) (backWhileKeypad as? android.window.OnBackInvokedCallback)?.let {
                d.unregisterOnBackInvokedCallback(it); backWhileKeypad = null
            }
        }
    }

    // ------------------------------------------------------------------ render

    private fun renderHeaderControls() {
        headerControls.removeAllViews()
        when (tab) {
            TAB_RECENTS -> {
                val seg = couiSegmented(
                    listOf(0 to getString(R.string.recent_all), 3 to getString(R.string.call_missed)),
                    selected = if (callFilter == 3) 3 else 0,
                ) { next ->
                    callFilter = next; expandedRecent = null; picked = null; listTab = -1; render()
                }
                headerControls.addView(seg, LinearLayout.LayoutParams(-2, -2))
                headerControls.addView(couiCircleIcon(R.drawable.ic_search_oppo, getString(R.string.search)) {
                    searchOpen = !searchOpen; if (!searchOpen) query = ""; listTab = -1; render()
                })
                headerControls.addView(couiCircleIcon(R.drawable.ic_more_vert, getString(R.string.more_options), onClick = {}).apply {
                    setOnClickListener { showCallsOverflow(it) }
                })
            }
            TAB_CONTACTS -> {
                headerControls.addView(couiCircleIcon(R.drawable.ic_search_oppo, getString(R.string.search)) {
                    searchOpen = !searchOpen; if (!searchOpen) query = ""; listTab = -1; render()
                })
                headerControls.addView(couiCircleIcon(R.drawable.ic_more_vert, getString(R.string.more_options), onClick = {}).apply {
                    setOnClickListener { showContactsOverflow(it) }
                })
            }
            TAB_MESSAGES -> {
                headerControls.addView(couiCircleIcon(R.drawable.ic_search_oppo, getString(R.string.search)) {
                    searchOpen = !searchOpen; if (!searchOpen) query = ""; listTab = -1; render()
                })
                headerControls.addView(couiCircleIcon(R.drawable.ic_more_vert, getString(R.string.more_options), onClick = {}).apply {
                    setOnClickListener { showMessagesOverflow(it) }
                })
            }
        }
    }

    private fun showCallsOverflow(anchor: View) {
        couiPopupMenu(anchor, listOf(
            getString(R.string.clear_all) to {
                CouiAlertDialogBuilder(this@MainActivity).setMessage(R.string.clear_recents_confirm)
                    .setPositiveButton(R.string.clear_all) { _, _ -> app.state.clearRecents() }
                    .setNegativeButton(android.R.string.cancel, null).show()
            },
            getString(R.string.recent_all) to { callFilter = 0; listTab = -1; render() },
            getString(R.string.call_missed) to { callFilter = 3; listTab = -1; render() },
            getString(R.string.call_in) to { callFilter = 1; listTab = -1; render() },
            getString(R.string.call_out) to { callFilter = 2; listTab = -1; render() },
            getString(R.string.call_blocked) to { callFilter = 6; listTab = -1; render() },
        ))
    }

    private fun showContactsOverflow(anchor: View) {
        couiPopupMenu(anchor, listOf(
            getString(R.string.new_contact) to { editContact(null) },
            getString(R.string.tab_link) to { select(TAB_LINK) },
        ))
    }

    private fun showMessagesOverflow(anchor: View) {
        val items = ArrayList<Pair<String, () -> Unit>>()
        if (app.state.unreadTotal > 0) items += getString(R.string.read_all) to {
            val n = app.state.unreadTotal
            if (n > 0) CouiAlertDialogBuilder(this@MainActivity).setTitle(R.string.read_all_title)
                .setMessage(resources.getQuantityString(R.plurals.read_all_message, n, n))
                .setPositiveButton(R.string.read_all) { _, _ -> app.state.markAllRead() }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
        items += getString(R.string.starred_messages) to { startActivity(Intent(this@MainActivity, StarredActivity::class.java)) }
        if (app.state.scheduled.isNotEmpty()) items += getString(R.string.scheduled_title) to { startActivity(Intent(this@MainActivity, ScheduledActivity::class.java)) }
        items += (if (msgFiltersOpen) "Hide filters" else "Show filters") to { msgFiltersOpen = !msgFiltersOpen; listTab = -1; render() }
        items += getString(R.string.folder_new) to { startActivity(Intent(this@MainActivity, FolderActivity::class.java)) }
        items += getString(R.string.chips_arrange) to { startActivity(Intent(this@MainActivity, ChipsActivity::class.java)) }
        couiPopupMenu(anchor, items)
    }

    private fun render() {
        val s = app.state
        val typingOnKeypad = tab == TAB_RECENTS && keypadOpen && number.isNotEmpty()
        headerBox.visibility = if (tab == TAB_LINK || typingOnKeypad) View.GONE else View.VISIBLE
        headerTitle.text = when (tab) {
            TAB_RECENTS -> "Calls"
            TAB_CONTACTS -> getString(R.string.tab_contacts)
            TAB_MESSAGES -> getString(R.string.tab_messages)
            else -> getString(TAB_NAMES[tab])
        }
        if (tab == TAB_CONTACTS) {
            headerSubtitle.visibility = View.VISIBLE
            headerSubtitle.text = "${s.contacts.size} contacts"
        } else headerSubtitle.visibility = View.GONE
        renderHeaderControls()
        status.text = when (app.linkState) {
            BleCentral.State.CONNECTED -> "● " + (app.identity.peerName ?: getString(R.string.android_phone))
            BleCentral.State.OFF -> getString(R.string.state_bt_off)
            BleCentral.State.UNPAIRED -> getString(R.string.state_unpaired)
            BleCentral.State.SEARCHING -> getString(R.string.state_searching)
            else -> getString(R.string.state_connecting)
        }
        status.setTextColor(col(if (app.linkState == BleCentral.State.CONNECTED) R.color.ok else R.color.muted))
        status.visibility = if (tab == TAB_LINK) View.GONE else View.VISIBLE
        navSelectedTab.intValue = tab
        navMissedCount.intValue = s.missedCount
        navUnreadTotal.intValue = s.unreadTotal
        renderBanner()
        when (tab) {
            TAB_RECENTS -> if (keypadOpen) keypad() else recents()
            TAB_CONTACTS -> contacts()
            TAB_MESSAGES -> messages()
            else -> linkTab()
        }
        watchKeypadBack(tab == TAB_RECENTS && keypadOpen)
        scheduleNavBlur()
    }

    private fun renderBanner() {
        banner.removeAllViews()
        app.state.problem?.let { p ->
            // Tap to dismiss.
            banner.addView(label(describe(p), R.color.warn, 14f).apply {
                setPadding(dp(12), dp(10), dp(12), dp(10)); minHeight = dp(48)
                pressableCard(R.color.surface) { app.state.problem = null; render() }
            }, bannerParams())
        }
        app.micWarning?.takeIf { app.identity.isPaired }?.let { w ->
            banner.addView(label(getString(micText(w)), R.color.warn, 14f).apply {
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = couiSurface(R.color.surface, 12)
            }, bannerParams())
        }
        app.calls.calls.firstOrNull()?.let { c ->
            // The call in progress: tap to go back to the call screen.
            banner.addView(label((c.name ?: app.format(c.number)) + " · " + stateWord(c.state), android.R.color.white, 14f, bold = true).apply {
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(14), dp(10), dp(14), dp(10)); minHeight = dp(48); gravity = Gravity.CENTER_VERTICAL
                setCompoundDrawablesRelative(icon(R.drawable.ic_call, android.R.color.white, 18), null, null, null); compoundDrawablePadding = dp(10)
                pressableCard(R.color.ok) { app.openCallScreen() }
            }, bannerParams())
        }
        for (r in app.calls.remote.values) {
            banner.addView(row(
                label(getString(R.string.call_elsewhere, app.displayName(r.num), r.where ?: getString(R.string.another_device)), R.color.text, 14f).weight(),
                button(getString(R.string.move_here), iconId = R.drawable.ic_call) { app.calls.take(r.cid) }.apply {
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(8), dp(4), dp(4), dp(4)) }
                },
            ).apply { setPadding(dp(12), dp(2), dp(4), dp(2)); background = couiSurface(R.color.surface, 12) }, bannerParams())
        }
    }

    private fun bannerParams() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }

    private fun stateWord(s: String) = getString(when (s) {
        "ringing" -> R.string.call_ringing; "dialing", "connecting" -> R.string.call_dialing
        "holding" -> R.string.call_on_hold; else -> R.string.call_active
    })

    /** A search field above a list; the list survives redraws (its scroll position too). */
    private fun listScreen(hint: String?, extra: View? = null, rows: Rows<*>, onLong: ((Int) -> Unit)? = null, below: View? = null,
                           topPadding: Int = 0, bottomPadding: Int = Coui.NAV_HEIGHT + Coui.NAV_MARGIN_B + 28,
                           onClick: ((Int) -> Unit)? = null) {
        val lv = list.takeIf { listTab == tab } ?: run {
            content.removeAllViews()
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (hint != null || extra != null) {
                val top = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), dp(2), dp(16), dp(8))
                }
                if (hint != null) {
                    val searchField = EditText(this).apply {
                        background = couiGlassPillDrawable(Coui.SEARCH_HEIGHT / 2)
                        setPaddingRelative(dp(12), 0, dp(40), 0)
                        gravity = Gravity.CENTER_VERTICAL
                        minHeight = dp(Coui.SEARCH_HEIGHT); minimumHeight = dp(Coui.SEARCH_HEIGHT); textSize = 16f
                        setCompoundDrawablesRelative(icon(R.drawable.ic_search_oppo, R.color.muted, 20), null, null, null)
                        compoundDrawablePadding = dp(8)
                        this.hint = hint; setText(query); setSingleLine(); setTextColor(col(R.color.text)); setHintTextColor(col(R.color.muted))
                    }
                    val clearSearch = ButtonFrame(this).apply {
                        tag = "search.clear"
                        contentDescription = "Clear search"
                        visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                        background = pressable(col(R.color.press_overlay), R.color.text, oval = true)
                        addView(android.widget.ImageView(context).apply {
                            setImageDrawable(icon(R.drawable.ic_close, R.color.muted, 12))
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        }, FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER))
                        isClickable = true; isFocusable = true
                        setOnClickListener { searchField.setText("") }
                    }
                    val searchPill = FrameLayout(this).apply {
                        addView(searchField, FrameLayout.LayoutParams(-1, dp(Coui.SEARCH_HEIGHT)))
                        addView(clearSearch, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.END or Gravity.CENTER_VERTICAL).apply {
                            marginEnd = dp(12)
                        })
                    }
                    searchField.addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                        override fun afterTextChanged(e: Editable?) {
                            query = e?.toString() ?: ""
                            clearSearch.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                            render()
                        }
                    })
                    top.addView(searchPill, LinearLayout.LayoutParams(0, dp(Coui.SEARCH_HEIGHT), 1f))
                    // Separate glass Cancel pill matching ColorOS 17 search screen (img 1).
                    top.addView(ButtonView(this).apply {
                        text = getString(android.R.string.cancel)
                        textSize = 16f
                        setTextColor(col(R.color.text))
                        gravity = Gravity.CENTER
                        textAlignment = View.TEXT_ALIGNMENT_CENTER
                        setPadding(dp(15), 0, dp(15), 0)
                        minHeight = dp(Coui.SEARCH_HEIGHT); minimumHeight = dp(Coui.SEARCH_HEIGHT)
                        background = couiGlassPillDrawable(Coui.SEARCH_HEIGHT / 2)
                        isClickable = true; isFocusable = true
                        setOnClickListener { searchOpen = false; query = ""; listTab = -1; render() }
                    }, LinearLayout.LayoutParams(-2, dp(Coui.SEARCH_HEIGHT)).apply { marginStart = dp(10) })
                }
                extra?.let { top.addView(it) }
                box.addView(top)
            }
            below?.let { box.addView(it) }
            val l = ListView(this).apply {
                divider = null
                isFocusable = false
                selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            }
            // The list in a frame, so a screen can float something over it (dialpad sheet, A–Z rail, FABs).
            val frame = FrameLayout(this).apply { addView(l, FrameLayout.LayoutParams(-1, -1)) }
            box.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
            content.addView(box)
            list = l; listTab = tab; listFrame = frame; dayBubble = null
            l
        }
        val first = lv.firstVisiblePosition; val top = lv.getChildAt(0)?.top ?: 0
        lv.isFastScrollEnabled = false
        lv.clipToPadding = false
        lv.setPadding(0, dp(topPadding), 0, dp(bottomPadding))
        lv.adapter = rows
        lv.setSelectionFromTop(first, top)
        lv.setOnItemClickListener { _, _, pos, _ -> onClick?.invoke(pos) }
        lv.setOnItemLongClickListener { _, _, pos, _ -> onLong?.invoke(pos); onLong != null }
    }

    private fun rowView(avatar: View?, title: CharSequence, subtitle: CharSequence?, right: CharSequence?, titleColor: Int = R.color.text, bold: Boolean = false) =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(10), dp(4), dp(10))
            avatar?.let { addView(it) }
            val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(label(title, titleColor, 16f, bold).apply { setSingleLine() })
            subtitle?.let { texts.addView(label(it, R.color.muted, 13f).apply { maxLines = 2 }) }
            addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            right?.let { addView(label(it, R.color.muted, 12f).apply { setPadding(dp(8), 0, 0, 0) }) }
        }

    // ------------------------------------------------------------------ Recents

    /**
     * Recents grouped by day, as phones' own call logs show them: a day heading ("Today", "Yesterday", the date) over a
     * card of that day's calls; per line the direction (arrow), the name (red when missed, a count for calls in a row
     * from the same number), the SIM and how long the call took, and the time. While the list scrolls, a bubble at the
     * top names the day being scrolled through, and fades a moment after it stops.
     */
    private var callFilter = 0
    private var expandedRecent: Long? = null
    private var keypadShortcut: View? = null

    private fun callFilters(): View {
        val strip = LinearLayout(this).apply { setPadding(0, dp(8), 0, dp(6)) }
        for ((type, label) in listOf(0 to R.string.recent_all, 3 to R.string.call_missed, 1 to R.string.call_in,
            2 to R.string.call_out, 6 to R.string.call_blocked)) {
            strip.addView(chip(getString(label), type == callFilter, null) {
                callFilter = type
                expandedRecent = null
                picked = null
                listTab = -1
                render()
            })
        }
        return android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(strip)
            post { val active = (0 until strip.childCount).map { strip.getChildAt(it) }.firstOrNull { it.isSelected }
                if (active != null) scrollTo(active.left - (width - active.width) / 2, 0) }
        }
    }

    private fun recents() {
        val s = app.state
        val calls = s.recents.filter { (callFilter == 0 || it.type == callFilter) && Search.matches(query, listOfNotNull(it.name, s.name(it.num)), listOf(it.num)) }
        val lines = RecentsLayout.build(calls, ::dayStart).filterIsInstance<RecentsLayout.Item.Line>()
        if (picked != null) {
            val have = s.recents.mapTo(HashSet()) { it.id }
            picked!!.retainAll(have)
        }
        val byKey = lines.associateBy { it.newest.id.toString() }
        val items = lines.map { item ->
            val c = item.newest
            val who = s.name(c.num) ?: c.name ?: app.format(c.num)
            val sim = s.sims.takeIf { it.size > 1 }?.firstOrNull { it.sub == c.sub }?.let { it.name.ifEmpty { getString(R.string.sim_n, it.slot + 1) } }
            val time = android.text.format.DateUtils.formatDateTime(this, c.date, android.text.format.DateUtils.FORMAT_SHOW_TIME)
            val isMissed = c.type == 3 || c.type == 5
            val isSel = picked != null && item.calls.any { it.id in picked!! }
            RecentRowItem(
                key = c.id.toString(),
                dayLabel = scheduleDay(item.day),
                name = who,
                number = c.num,
                count = item.calls.size,
                timeText = time,
                type = c.type.toString(),
                simLabel = sim,
                isMissed = isMissed,
                isSelected = isSel,
                isExpanded = picked == null && expandedRecent == c.id,
            )
        }
        list = null
        listTab = TAB_RECENTS
        content.removeAllViews()
        keypadShortcut = null
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(col(R.color.background))
        }
        if (searchOpen || query.isNotEmpty()) {
            val field = EditText(this).apply {
                hint = getString(R.string.search)
                setText(query)
                setSelection(query.length)
                textSize = 16f
                setTextColor(col(R.color.text))
                setHintTextColor(col(R.color.muted))
                background = couiSurface(R.color.chip_unselected_bg, 20)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                isSingleLine = true
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(e: Editable?) {
                        val next = e?.toString().orEmpty()
                        if (next != query) {
                            query = next
                            recents()
                        }
                    }
                })
            }
            wrap.addView(field, LinearLayout.LayoutParams(MATCH_PARENT, dp(Coui.SEARCH_HEIGHT)).apply {
                setMargins(dp(16), dp(8), dp(16), dp(4))
            })
        }
        val composeRecents = createRecentsComposeView(
            items = items,
            picking = picked != null,
            selectedCount = picked?.size ?: 0,
            emptyText = getString(R.string.recent_empty),
            onRowClick = { row ->
                val item = byKey[row.key] ?: return@createRecentsComposeView
                val p = picked
                if (p != null) {
                    val ids = item.calls.map { it.id }
                    if (ids.all { it in p }) p.removeAll(ids.toSet()) else p.addAll(ids)
                    recents()
                } else {
                    expandedRecent = if (expandedRecent == item.newest.id) null else item.newest.id
                    recents()
                }
            },
            onRowLongClick = { row ->
                val item = byKey[row.key] ?: return@createRecentsComposeView
                val p = picked ?: LinkedHashSet<Long>().also { picked = it; watchBack(true) }
                val ids = item.calls.map { it.id }
                if (ids.all { it in p }) p.removeAll(ids.toSet()) else p.addAll(ids)
                recents()
            },
            onCall = { row ->
                val c = byKey[row.key]?.newest ?: return@createRecentsComposeView
                if (c.sub == null || s.sims.none { it.sub == c.sub } || linePrefs.all.isNotEmpty() || availableLines().any { it.handle != null }) {
                    callChoosingSim(c.num)
                } else {
                    app.dial(c.num, c.sub)
                }
            },
            onMessage = { row ->
                val c = byKey[row.key]?.newest ?: return@createRecentsComposeView
                openThread(c.num)
            },
            onInfo = { row ->
                val c = byKey[row.key]?.newest ?: return@createRecentsComposeView
                recentMenu(c)
            },
            onCancelPick = {
                picked = null
                watchBack(false)
                recents()
            },
            onDeletePicked = {
                val ids = picked?.toList().orEmpty()
                if (ids.isEmpty()) return@createRecentsComposeView
                CouiAlertDialogBuilder(this).setMessage(getString(R.string.delete_calls_confirm, ids.size))
                    .setPositiveButton(R.string.delete) { _, _ ->
                        s.deleteRecents(ids)
                        picked = null
                        watchBack(false)
                        recents()
                    }
                    .setNegativeButton(android.R.string.cancel, null).show()
            },
            onClearAll = {
                CouiAlertDialogBuilder(this).setMessage(R.string.clear_recents_confirm)
                    .setPositiveButton(R.string.clear_all) { _, _ -> s.clearRecents() }
                    .setNegativeButton(android.R.string.cancel, null).show()
            },
            onOpenKeypad = { openKeypad() },
        )
        wrap.addView(composeRecents, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        content.addView(wrap, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    /**
     * The calls picked for deleting together (their ids; a line of calls in a row picks all of them), or null when
     * Recents is not picking. Picking ends on Back, on ✕, on another tab and after deleting; unpicking everything keeps
     * it on (a day's heading tapped twice).
     */
    private var picked: LinkedHashSet<Long>? = null
    private var selectBar: View? = null
    private var backWhilePicking: Any? = null

    private fun idsOf(item: RecentsLayout.Item, items: List<RecentsLayout.Item>): List<Long> = when (item) {
        is RecentsLayout.Item.Line -> item.calls.map { it.id }
        // A day's heading picks (or unpicks) every call of that day.
        is RecentsLayout.Item.Day -> items.filterIsInstance<RecentsLayout.Item.Line>().filter { it.day == item.day }.flatMap { l -> l.calls.map { it.id } }
    }

    private fun togglePick(items: List<RecentsLayout.Item>, pos: Int) {
        val set = picked ?: return
        val ids = idsOf(items.getOrNull(pos) ?: return, items)
        if (ids.isNotEmpty() && set.containsAll(ids)) set.removeAll(ids.toSet()) else set.addAll(ids)
        list?.let { CouiHaptics.tick(it) }
        render()   // stays selecting with nothing picked (a day picked and unpicked again); ✕ or Back ends it
    }

    private fun stopPicking() { picked = null; pickedChats = null; render() }

    /** The bar floating at the bottom of Recents while picking: ✕, how many, ⋮ (one call's menu), select all, delete. */
    private fun selectionBar(items: List<RecentsLayout.Item>) {
        val frame = listFrame ?: return
        selectBar?.let { if (it.parent === frame) frame.removeView(it) }; selectBar = null
        val set = picked
        watchBack(set != null)
        if (set == null) return
        val all = items.filterIsInstance<RecentsLayout.Item.Line>().flatMap { l -> l.calls.map { it.id } }
        val allPicked = all.isNotEmpty() && set.containsAll(all)
        val one = items.filterIsInstance<RecentsLayout.Item.Line>().singleOrNull { l -> l.calls.any { it.id in set } }
            ?.takeIf { l -> l.calls.map { it.id }.containsAll(set) }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(8), dp(4)); elevation = dp(8).toFloat()
            background = GradientDrawable().apply { cornerRadius = dp(28).toFloat(); setColor(col(R.color.surface)); setStroke(dp(1), col(R.color.background)) }
            isClickable = true   // taps on the bar never reach the list under it
            addView(iconButton(R.drawable.ic_close, getString(R.string.done_selecting)) { stopPicking() })
            addView(label(getString(R.string.recents_selected, set.size), size = 15f, bold = true).apply {
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }.weight())
            one?.let { l -> addView(iconButton(R.drawable.ic_more_vert, getString(R.string.more_options)) { recentMenu(l.newest) }) }
            // An icon, so "3 selected" keeps its room (in words it cut the count to "1 selec"); lit when all are picked.
            addView(iconButton(R.drawable.ic_select_all, getString(if (allPicked) R.string.select_none else R.string.select_all),
                if (allPicked) R.color.accent else R.color.text) {
                if (allPicked) set.clear() else set.addAll(all); render()
            })
            addView(button(getString(R.string.delete), Look.FILLED, R.color.bad, iconId = R.drawable.ic_delete_sweep) {
                if (set.isEmpty()) return@button
                val ids = set.toList()
                CouiAlertDialogBuilder(this@MainActivity).setMessage(getString(R.string.delete_calls_confirm, ids.size))
                    .setPositiveButton(R.string.delete) { _, _ -> app.state.deleteRecents(ids); stopPicking() }
                    .setNegativeButton(android.R.string.cancel, null).show()
            }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(4) }; isEnabled = set.isNotEmpty() })
        }
        frame.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(dp(4), 0, dp(4), dp(Coui.NAV_HEIGHT + Coui.NAV_MARGIN_B + 14))
        })
        selectBar = bar
        // Room under the last call, so the bar never covers it; the top padding listScreen set stays.
        list?.apply { clipToPadding = false; setPadding(0, paddingTop, 0, dp(156)) }
    }

    /** Back ends picking (Android 13+ through the back dispatcher: an app targeting Android 16 gets no onBackPressed). */
    private fun watchBack(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) {
            val d = onBackInvokedDispatcher
            if (on && backWhilePicking == null) {
                val cb = android.window.OnBackInvokedCallback { stopPicking() }
                d.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb); backWhilePicking = cb
            } else if (!on) (backWhilePicking as? android.window.OnBackInvokedCallback)?.let { d.unregisterOnBackInvokedCallback(it); backWhilePicking = null }
        }
    }

    @Deprecated("Android 12 and older; newer ones use watchBack()")
    override fun onBackPressed() {
        if (picked != null || pickedChats != null) stopPicking()
        else if (keypadOpen) closeKeypad()
        else if (linkSection != null) closeLinkSection()
        else @Suppress("DEPRECATION") super.onBackPressed()
    }

    /** [a] with [f] of [b] mixed in (opaque: the list's rows sit on the page). */
    private fun mix(a: Int, b: Int, f: Float): Int {
        fun ch(s: Int) = (((a shr s) and 0xFF) * (1 - f) + ((b shr s) and 0xFF) * f).toInt() shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    /** One flat row matching live ColorOS 17 Phone: avatar, name + count, arrow + number, time + (i). */
    private fun recentLine(item: RecentsLayout.Item.Line, last: Boolean = false): View {
        val s = app.state
        val c = item.newest
        val who = s.name(c.num) ?: c.name ?: app.format(c.num)
        val missed = c.type == 3
        val (iconId, iconColor) = when (c.type) {
            1 -> R.drawable.ic_call_received to R.color.muted
            2 -> R.drawable.ic_call_made to R.color.muted
            3 -> R.drawable.ic_call_missed to R.color.missed_red
            5 -> R.drawable.ic_call_declined to R.color.missed_red
            6 -> R.drawable.ic_block to R.color.muted
            else -> R.drawable.ic_call_received to R.color.muted
        }
        val kind = getString(when (c.type) { 1 -> R.string.call_in; 2 -> R.string.call_out; 3 -> R.string.call_missed; 5 -> R.string.call_declined; 6 -> R.string.call_blocked; else -> R.string.call_other })
        val time = listDate(c.date)
        val sim = s.simName(c.sub)
        val picking = picked != null
        val isPicked = picking && item.calls.all { it.id in picked!! }
        val formattedNum = app.format(c.num)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val bg = if (isPicked) mix(col(R.color.background), col(R.color.accent), 0.16f) else col(R.color.background)
            background = android.graphics.drawable.RippleDrawable(
                rippleColor(R.color.text),
                android.graphics.drawable.ColorDrawable(bg),
                android.graphics.drawable.ColorDrawable(col(android.R.color.white)),
            )
            if (!picking && c.num.isNotBlank()) attachRowSwipe(
                onSwipeRight = { callChoosingSim(c.num, rememberedFor = c.num) },
            )
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18), dp(12), dp(10), dp(12)); minimumHeight = dp(Coui.CALL_LOG_HEIGHT)
                if (picking) addView(android.widget.ImageView(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        if (isPicked) setColor(col(R.color.accent)) else setStroke(dp(2), col(R.color.muted))
                    }
                    if (isPicked) setImageDrawable(icon(R.drawable.ic_check, R.color.on_accent, 16))
                    scaleType = android.widget.ImageView.ScaleType.CENTER
                }, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(14) })
                else addView(avatar(who, s.photo(c.num), 44))
                val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                texts.addView(label(android.text.SpannableStringBuilder(who).apply {
                    if (item.calls.size > 1) {
                        val at = length; append(" (${item.calls.size})")
                        setSpan(android.text.style.ForegroundColorSpan(col(R.color.muted)), at, length, 0)
                    }
                }, if (missed) R.color.missed_red else R.color.text, 16f).apply {
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, 0, 0, 0)
                })
                texts.addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(3), 0, 0)
                    addView(android.widget.ImageView(context).apply { setImageDrawable(icon(iconId, iconColor, 14)) },
                        LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(5) })
                    addView(label(formattedNum, R.color.muted, 14f).apply {
                        setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END
                        setPadding(0, 0, 0, 0); typeface = couiNumberFont(); textDirection = View.TEXT_DIRECTION_LTR
                    })
                })
                addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
                addView(label(time, R.color.muted, 13f).apply {
                    setSingleLine(); setPadding(dp(8), 0, dp(2), 0); typeface = couiNumberFont(); textDirection = View.TEXT_DIRECTION_LTR
                })
                if (!picking && c.num.isNotBlank()) addView(iconButton(R.drawable.ic_info_circle, getString(R.string.more_options), R.color.muted) {
                    recentMenu(c)
                }.apply { isFocusable = false })
            })
            if (!picking && expandedRecent == c.id && c.num.isNotBlank()) {
                addView(row(
                    iconButton(R.drawable.ic_call, getString(R.string.call_number, who), R.color.call_green) {
                        if (c.sub == null || s.sims.none { it.sub == c.sub } || linePrefs.all.isNotEmpty() || availableLines().any { it.handle != null }) callChoosingSim(c.num)
                        else app.dial(c.num, c.sub)
                    },
                    iconButton(R.drawable.ic_chat, getString(R.string.message)) { openThread(c.num) },
                    iconButton(R.drawable.ic_dialpad, getString(R.string.tab_keypad)) {
                        openKeypad(c.num)
                    },
                    iconButton(R.drawable.ic_copy, getString(R.string.copy_number)) { copy(c.num) },
                    gravity = Gravity.CENTER
                ).apply { descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS; setPadding(0, 0, 0, dp(8)) })
            }
            // Flat dividerless ColorOS 17 Calls list (img 2).
            isSelected = isPicked
            contentDescription = listOfNotNull(if (isPicked) getString(R.string.recents_selected, item.calls.size) else null, who, kind, item.calls.size.takeIf { it > 1 }?.toString(), sim, time).joinToString(", ")
        }
    }

    /** Whether the user is scrolling Recents (a finger on it, or a fling): kept here, as each render adds a new listener. */
    private var recentsScrolling = false
    private var bubbleShown = false
    /** One fade for every render's listener, so a later render can still cancel it. */
    private val bubbleFade = Runnable { bubbleShown = false; dayBubble?.animate()?.alpha(0f)?.setDuration(Coui.FADE_MS)?.setInterpolator(Coui.EASE_STANDARD)?.start() }

    /**
     * The bubble that names the day being scrolled through (as the Samsung Phone app does), "Today" at the top too.
     * Shown when a scroll starts (not when the list only moves because it was rebuilt), faded a moment after it stops.
     * It is shown once per scroll: starting the fade-in again on every scrolled frame kept it invisible until the
     * list stopped.
     */
    private fun dateBubble(items: List<RecentsLayout.Item>) {
        val frame = listFrame ?: return
        val bubble = dayBubble ?: label("", size = 15f).apply {
            gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER; maxLines = 1
            setPadding(dp(18), dp(8), dp(18), dp(8)); alpha = 0f; elevation = dp(6).toFloat()
            background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(col(R.color.surface)); setStroke(dp(1), col(R.color.background)) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            frame.addView(this, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(10) })
            dayBubble = this; recentsScrolling = false; bubbleShown = false
        }
        fun show() {
            bubble.removeCallbacks(bubbleFade)
            if (bubbleShown) return
            bubbleShown = true
            bubble.animate().cancel(); bubble.animate().alpha(1f).setDuration(Coui.FADE_MS).setInterpolator(Coui.EASE_STANDARD).start()
        }
        list?.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: android.widget.AbsListView, state: Int) {
                recentsScrolling = state != android.widget.AbsListView.OnScrollListener.SCROLL_STATE_IDLE
                if (recentsScrolling) show() else { bubble.removeCallbacks(bubbleFade); bubble.postDelayed(bubbleFade, 900) }
            }
            override fun onScroll(v: android.widget.AbsListView, first: Int, visible: Int, total: Int) {
                RecentsLayout.dayAt(items, first)?.let { bubble.text = dayName(it) }
                if (recentsScrolling) show()
            }
        })
    }

    private fun recentMenu(c: CallEntry) {
        val s = app.state
        val blocked = s.isBlocked(c.num)
        val opts = listOf(getString(R.string.call), getString(R.string.message), getString(R.string.copy_number), getString(R.string.delete),
            getString(if (blocked) R.string.unblock else R.string.block))
        CouiAlertDialogBuilder(this).setTitle(s.name(c.num) ?: app.format(c.num)).setItems(opts.toTypedArray()) { _, w ->
            when (w) {
                0 -> if (c.sub == null || app.state.sims.none { it.sub == c.sub } || linePrefs.all.isNotEmpty() || availableLines().any { it.handle != null }) callChoosingSim(c.num) else app.dial(c.num, c.sub)
                1 -> openThread(c.num)
                2 -> copy(c.num)
                3 -> s.deleteRecents(listOf(c.id))
                4 -> s.setBlocked(c.num, !blocked)
            }
        }.show()
    }

    // ------------------------------------------------------------------ Contacts

    private var azRailView: View? = null
    private var azBubbleView: TextView? = null
    private var contactsFab: View? = null

    private fun contacts() {
        val s = app.state
        val all = s.contacts.filter { Search.matches(query, listOf(it.name), it.phones.map { p -> p.n }) }
        val byId = all.associateBy { it.id }
        val items = buildList {
            if (query.isBlank()) {
                all.filter { it.starred }.forEach { c ->
                    add(ContactRowItem(
                        id = "fav_${c.id}",
                        section = "★",
                        name = c.name,
                        subtitle = c.phones.firstOrNull()?.n?.let { app.format(it) },
                        isStarred = true,
                    ))
                }
            }
            all.sortedBy { it.name.lowercase() }.forEach { c ->
                val ch = c.name.trim().firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"
                add(ContactRowItem(
                    id = c.id.toString(),
                    section = if (query.isBlank()) ch else " ",
                    name = c.name,
                    subtitle = c.phones.firstOrNull()?.n?.let { app.format(it) },
                    isStarred = c.starred,
                ))
            }
        }
        list = null
        listTab = TAB_CONTACTS
        content.removeAllViews()
        azRailView = null
        contactsFab = null
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(col(R.color.background))
        }
        if (searchOpen || query.isNotEmpty()) {
            val field = EditText(this).apply {
                hint = getString(R.string.search)
                setText(query)
                setSelection(query.length)
                textSize = 16f
                setTextColor(col(R.color.text))
                setHintTextColor(col(R.color.muted))
                background = couiSurface(R.color.chip_unselected_bg, 20)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                isSingleLine = true
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(e: Editable?) {
                        val next = e?.toString().orEmpty()
                        if (next != query) {
                            query = next
                            contacts()
                        }
                    }
                })
            }
            wrap.addView(field, LinearLayout.LayoutParams(MATCH_PARENT, dp(Coui.SEARCH_HEIGHT)).apply {
                setMargins(dp(16), dp(8), dp(16), dp(4))
            })
        }
        val composeContacts = createContactsComposeView(
            items = items,
            emptyText = getString(R.string.contacts_empty),
            onContactClick = { row ->
                val rawId = row.id.removePrefix("fav_").toLongOrNull() ?: return@createContactsComposeView
                byId[rawId]?.let { contactMenu(it) }
            },
            onAddContact = { editContact(null) },
        )
        wrap.addView(composeContacts, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        content.addView(wrap, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    /** Full-screen ColorOS 17 Contact Detail page (img 3): glass header, avatar, 3 glass pills, grouped card. */
    private fun contactMenu(c: Contact) {
        val s = app.state
        val firstNum = c.phones.firstOrNull()?.n
        val dlg = android.app.Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(col(R.color.background))
        }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(8))
        }
        topBar.addView(couiCircleIcon(R.drawable.ic_arrow_back_oppo, getString(R.string.back), sizeDp = 42, iconSizeDp = 20) { dlg.dismiss() }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = 0
        })
        topBar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val favBtn = couiCircleIcon(
            if (c.starred) R.drawable.ic_star else R.drawable.ic_star_border,
            getString(if (c.starred) R.string.unfavourite else R.string.favourite),
            tintId = if (c.starred) R.color.warn else R.color.text,
            sizeDp = 42, iconSizeDp = 20,
        ) {
            s.setStarred(c.id, !c.starred)
            dlg.dismiss()
        }
        topBar.addView(favBtn)
        topBar.addView(couiCircleIcon(R.drawable.ic_edit, getString(R.string.edit), sizeDp = 42, iconSizeDp = 20) {
            dlg.dismiss(); editContact(c)
        })
        val moreBtn = couiCircleIcon(R.drawable.ic_more_vert, getString(R.string.more_options), sizeDp = 42, iconSizeDp = 20) {}
        moreBtn.setOnClickListener {
            val opts = ArrayList<Pair<String, () -> Unit>>()
            opts += getString(if (c.starred) R.string.unfavourite else R.string.favourite) to { s.setStarred(c.id, !c.starred); dlg.dismiss() }
            opts += getString(R.string.edit) to { dlg.dismiss(); editContact(c) }
            firstNum?.let { n ->
                val b = s.isBlocked(n)
                opts += getString(if (b) R.string.unblock else R.string.block) to { s.setBlocked(n, !b); dlg.dismiss() }
            }
            couiPopupMenu(moreBtn, opts)
        }
        topBar.addView(moreBtn)
        root.addView(topBar)

        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(20), dp(18), dp(36))
        }
        body.addView(avatar(c.name, c.photo, 96).apply {
            (layoutParams as LinearLayout.LayoutParams).apply { marginEnd = 0; bottomMargin = dp(18) }
        })
        body.addView(label(c.name, R.color.text, 26f, bold = true).apply {
            gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER; setPadding(0, 0, 0, dp(22))
        })

        // 3 glass action pills matching img 3 (Call | Message | Block/Video).
        val pills = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(24) }
        }
        fun actionPill(iconId: Int, text: String, enabled: Boolean = true, onClick: () -> Unit): View =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                minimumHeight = dp(64); setPadding(dp(8), dp(10), dp(8), dp(10))
                background = android.graphics.drawable.RippleDrawable(
                    rippleColor(R.color.text),
                    couiGlassPillDrawable(32),
                    GradientDrawable().apply { cornerRadius = dp(32).toFloat(); setColor(col(android.R.color.white)) },
                )
                alpha = if (enabled) 1f else 0.45f
                isClickable = enabled; isFocusable = enabled
                addView(android.widget.ImageView(context).apply { setImageDrawable(icon(iconId, R.color.text, 22)) },
                    LinearLayout.LayoutParams(dp(22), dp(22)))
                addView(label(text, R.color.text, 12f).apply {
                    gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER; maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(4), 0, 0)
                })
                if (enabled) setOnClickListener { onClick() }
            }
        pills.addView(actionPill(R.drawable.ic_call, getString(R.string.call), firstNum != null) {
            firstNum?.let { n -> dlg.dismiss(); callChoosingSim(n, rememberedFor = n) }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
        pills.addView(actionPill(R.drawable.ic_chat, getString(R.string.message), firstNum != null) {
            firstNum?.let { n -> dlg.dismiss(); openThread(n) }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
        val blockLabel = firstNum?.let { getString(if (s.isBlocked(it)) R.string.unblock else R.string.block) } ?: getString(R.string.block)
        pills.addView(actionPill(R.drawable.ic_block, blockLabel, firstNum != null) {
            firstNum?.let { n -> s.setBlocked(n, !s.isBlocked(n)); dlg.dismiss() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(pills)

        // Grouped phone numbers card (#2C2C2E / surface with 20dp corners, img 3).
        if (c.phones.isNotEmpty()) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = couiSurface(R.color.surface, 20)
                clipToOutline = true
            }
            c.phones.forEachIndexed { idx, p ->
                val itemRow = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(20), dp(14), dp(20), dp(14))
                    background = android.graphics.drawable.RippleDrawable(
                        rippleColor(R.color.text), null,
                        GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(col(android.R.color.white)) },
                    )
                    isClickable = true; isFocusable = true
                    setOnClickListener { dlg.dismiss(); callChoosingSim(p.n, rememberedFor = p.n) }
                    setOnLongClickListener { copy(p.n); true }
                    addView(label(app.format(p.n), R.color.text, 16f).apply {
                        typeface = couiNumberFont(); textDirection = View.TEXT_DIRECTION_LTR; setPadding(0, 0, 0, dp(2))
                    })
                    addView(label(p.type.replaceFirstChar { it.uppercase() }, R.color.muted, 13f).apply { setPadding(0, 0, 0, 0) })
                }
                card.addView(itemRow, LinearLayout.LayoutParams(-1, -2))
                if (idx < c.phones.lastIndex) card.addView(View(this).apply { setBackgroundColor(col(R.color.divider)) },
                    LinearLayout.LayoutParams(-1, 1).apply { marginStart = dp(20); marginEnd = dp(20) })
            }
            body.addView(card, LinearLayout.LayoutParams(-1, -2))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        dlg.setContentView(root)
        dlg.show()
    }

    private fun editContact(c: Contact?, prefill: String? = null) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val name = EditText(this).apply { hint = getString(R.string.name); setText(c?.name ?: "") }
        val phone = EditText(this).apply { hint = getString(R.string.phone); inputType = InputType.TYPE_CLASS_PHONE; setText(c?.phones?.firstOrNull()?.n ?: prefill ?: "") }
        box.addView(name); box.addView(phone)
        CouiAlertDialogBuilder(this).setTitle(if (c == null) R.string.new_contact else R.string.edit).setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                val n = name.text.toString().trim(); val p = phone.text.toString().trim()
                if (n.isEmpty()) return@setPositiveButton
                val phones = listOfNotNull(p.takeIf { it.isNotEmpty() }?.let { Phone(it, c?.phones?.firstOrNull()?.type ?: "mobile") }) + (c?.phones?.drop(1) ?: emptyList())
                if (c == null) app.state.addContact(n, phones, emptyList()) else app.state.updateContact(c.id, n, phones, c.emails)
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    // ------------------------------------------------------------------ Keypad

    private var keypadRoot: View? = null
    private lateinit var keypadList: ListView
    private lateinit var keypadBlurView: android.widget.ImageView
    private lateinit var navBlurView: android.widget.ImageView
    private lateinit var navBar: FrameLayout
    private val navSelectedTab = androidx.compose.runtime.mutableIntStateOf(0)
    private val navMissedCount = androidx.compose.runtime.mutableIntStateOf(0)
    private val navUnreadTotal = androidx.compose.runtime.mutableIntStateOf(0)
    private lateinit var keypadSheet: LinearLayout
    private lateinit var keypadTypedWrap: LinearLayout
    private lateinit var keypadNumber: TextView
    private lateinit var keypadCalls: LinearLayout
    private lateinit var keypadBack: View
    private var keypadBlurScheduled = false
    private var navBlurScheduled = false
    private var lastNavBlurAt = 0L
    private var lastKeypadBlurAt = 0L
    private var keypadBlurBmps = arrayOfNulls<android.graphics.Bitmap>(2)
    private var keypadBlurIdx = 0
    private var navBlurBmps = arrayOfNulls<android.graphics.Bitmap>(2)
    private var navBlurIdx = 0
    // One trailing capture per throttle window, so the final scroll/idle frame is never dropped.
    private val keypadBlurTrail = Runnable { lastKeypadBlurAt = 0L; scheduleKeypadBlur() }
    private val navBlurTrail = Runnable { lastNavBlurAt = 0L; scheduleNavBlur() }
    private var keypadSuggestions: List<KeypadMatch.Suggestion> = emptyList()
    /** The contacts prepared for the suggestions, kept until the contact list changes (a new list then). */
    private var keypadIndex: Pair<List<app.tether.core.Contact>, KeypadMatch.Index>? = null

    /**
     * ColorOS 17 Phone dialpad:
     * - Empty: responsive Calls list behind the frosted glass dialpad sheet (Image 5).
     * - Typing: header disappears, huge centered digits + live T9/number match list replace Calls (Images 2 & 3).
     */
    private fun keypad() {
        list = null
        listTab = -1
        content.removeAllViews()
        val s = app.state
        val composeKp = createKeypadSheetComposeView(
            initialDigits = number.toString(),
            matchesFor = { d ->
                number = StringBuilder(d)
                if (d.isBlank()) {
                    emptyList()
                } else {
                    keypadIndexFor(s.contacts).suggestions(d).take(40).map { m ->
                        KeypadMatchItem(
                            name = m.name,
                            number = m.number,
                            otherCount = 0,
                        )
                    }
                }
            },
            onMatchClick = { m ->
                number = StringBuilder(dialable(m.number))
                keypad()
            },
            onMatchMore = { m ->
                val c = s.contacts.firstOrNull { it.name == m.name }
                if (c != null) contactMenu(c)
            },
            onCall = { d ->
                number = StringBuilder(d)
                val target = dialable(d)
                if (target.isEmpty()) return@createKeypadSheetComposeView
                val ussd = app.state.status?.optJSONObject("tools")?.optBoolean("ussd") == true
                if (ussd && UssdCodes.valid(target)) {
                    startActivity(Intent(this, UssdActivity::class.java).putExtra(UssdActivity.EXTRA_CODE, target))
                    return@createKeypadSheetComposeView
                }
                dialTargetWithChoice(target)
            },
            onHide = { closeKeypad() },
        )
        keypadRoot = composeKp
        content.addView(composeKp, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun buildKeypad(): View {
        val overlay = FrameLayout(this)
        val backCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // Shown only while typing digits (exact ColorOS 17 Images 2 & 3).
        keypadTypedWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(22), dp(20), dp(10))
            visibility = View.GONE
        }
        keypadNumber = label("", size = 40f).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            letterSpacing = -0.02f
            typeface = couiNumberFont(medium = true)
            setTextColor(col(R.color.text))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.START
            textDirection = View.TEXT_DIRECTION_LTR
        }
        keypadTypedWrap.addView(keypadNumber, LinearLayout.LayoutParams(-1, -2))
        backCol.addView(keypadTypedWrap)

        keypadList = ListView(this).apply {
            divider = null
            clipToPadding = false
            setPadding(0, 0, 0, dp(420))
            selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        }
        backCol.addView(keypadList, LinearLayout.LayoutParams(-1, 0, 1f))
        overlay.addView(backCol, FrameLayout.LayoutParams(-1, -1))

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(12), dp(18), dp(Coui.NAV_HEIGHT + Coui.NAV_MARGIN_B + 14))
            background = couiGlassSheetDrawable()
            elevation = dp(16).toFloat()
            isClickable = true // clicks on blank glass inside the sheet do not pass through
            OplusGlass.applyEdge(this, edgeType = 1, edgeWidthDp = 1.6f, edgeAlpha = 0.11f)
        }
        keypadSheet = sheet
        // Real ColorOS 17 bottomSheet glass layer (Iris RenderEffect blur + BlendModeColorFilter chain)
        // with sampleOutside vertical bleed above the curved 32dp top edge.
        val sheetMaterial = GlassMaterials.bottomSheet(!resources.getBoolean(R.bool.light_bars))
        val sheetBleedPx = dp(24)
        keypadBlurView = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.FIT_XY
            setBackgroundColor(sheetMaterial.over(col(R.color.background)))
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    val r = dp(Coui.SHEET_RADIUS).toFloat()
                    outline.setRoundRect(0, sheetBleedPx, view.width, (view.height + r).toInt(), r)
                }
            }
            sheetMaterial.buildRenderEffect(resources.displayMetrics.density, snapshotScale = 0.25f)?.let { setRenderEffect(it) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        var draggingCalls = false
        var dragStartFirst = 0
        var dragStartTop = 0
        keypadList.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: android.widget.AbsListView, state: Int) {
                if (state == android.widget.AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL && number.isEmpty()) {
                    draggingCalls = true
                    dragStartFirst = v.firstVisiblePosition
                    dragStartTop = v.getChildAt(0)?.top ?: 0
                } else if (state == android.widget.AbsListView.OnScrollListener.SCROLL_STATE_IDLE) {
                    draggingCalls = false
                }
                scheduleKeypadBlur()
            }
            override fun onScroll(v: android.widget.AbsListView, first: Int, visible: Int, total: Int) {
                if (draggingCalls && number.isEmpty()) {
                    val top = v.getChildAt(0)?.top ?: 0
                    val moved = first != dragStartFirst || kotlin.math.abs(top - dragStartTop) > dp(16)
                    if (moved) {
                        draggingCalls = false
                        closeKeypad()
                        return
                    }
                }
                scheduleKeypadBlur()
            }
        })
        sheet.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val targetH = sheet.height + sheetBleedPx
            if (keypadBlurView.layoutParams?.height != targetH && sheet.height > 0) {
                keypadBlurView.layoutParams = FrameLayout.LayoutParams(-1, targetH, Gravity.BOTTOM)
                scheduleKeypadBlur()
            }
        }
        // Drag handle pill (exact Image 5).
        sheet.addView(View(this).apply {
            background = couiSurface(R.color.press_overlay, 2)
            setOnClickListener { closeKeypad() }
        }, LinearLayout.LayoutParams(dp(36), dp(4)).apply { topMargin = dp(10); bottomMargin = dp(6) })

        val keys = listOf("1" to "oo", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "*" to ",", "0" to "+", "#" to ";")
        val keyHeight = if (resources.configuration.screenHeightDp < 690) 52 else 58
        // Landscape screens are short: the strips scroll inside the sheet instead of clipping.
        val keysBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (line in keys.chunked(3)) {
            val strip = LinearLayout(this).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
            for ((k, sub) in line) {
                val key = couiDialKey(k, sub, heightDp = keyHeight,
                    onLong = if (k == "0") ({ number.append("+"); updateKeypad() }) else null) { number.append(k); updateKeypad() }
                strip.addView(key, LinearLayout.LayoutParams(0, dp(keyHeight), 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
            }
            keysBox.addView(strip, LinearLayout.LayoutParams(-1, -2))
        }
        sheet.addView(ScrollView(this).apply { addView(keysBox) }, LinearLayout.LayoutParams(-1, -2))

        // Row 5 (exact Image 5): Hide keypad glass pill | glossy green Call pill | Backspace glass pill.
        keypadCalls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        keypadBack = ButtonFrame(this).apply {
            val r = dp(keyHeight / 2).toFloat()
            val fill = couiGlassPillDrawable(keyHeight / 2)
            background = android.graphics.drawable.RippleDrawable(rippleColor(R.color.text), fill, GradientDrawable().apply { cornerRadius = r; setColor(col(android.R.color.white)) })
            addView(android.widget.ImageView(context).apply { setImageDrawable(icon(R.drawable.ic_backspace, R.color.text, 22)) }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            contentDescription = getString(R.string.delete_digit)
            isClickable = true; isFocusable = true
            setOnClickListener { if (number.isNotEmpty()) number.deleteCharAt(number.length - 1); updateKeypad() }
            setOnLongClickListener { number.clear(); updateKeypad(); true }
        }
        val hideBtn = ButtonFrame(this).apply {
            val r = dp(keyHeight / 2).toFloat()
            val fill = couiGlassPillDrawable(keyHeight / 2)
            background = android.graphics.drawable.RippleDrawable(rippleColor(R.color.text), fill, GradientDrawable().apply { cornerRadius = r; setColor(col(android.R.color.white)) })
            addView(android.widget.ImageView(context).apply { setImageDrawable(icon(R.drawable.ic_dialpad, R.color.text, 22)) }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            contentDescription = getString(R.string.tab_recents)
            isClickable = true; isFocusable = true
            setOnClickListener { closeKeypad() }
        }
        val actionStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_LTR; gravity = Gravity.CENTER_VERTICAL
            addView(hideBtn, LinearLayout.LayoutParams(0, dp(keyHeight), 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
            addView(keypadCalls, LinearLayout.LayoutParams(0, dp(keyHeight), 1.3f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
            addView(keypadBack, LinearLayout.LayoutParams(0, dp(keyHeight), 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
        }
        sheet.addView(actionStrip, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        overlay.addView(keypadBlurView, FrameLayout.LayoutParams(-1, dp(380), Gravity.BOTTOM))
        overlay.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        return overlay
    }

    /** Captures a double-buffered 1/4x snapshot of the live Calls/T9 list behind the dialpad sheet (plus 24dp sampleOutside bleed). */
    private fun scheduleKeypadBlur() {
        if (keypadBlurScheduled || !::keypadBlurView.isInitialized || !::keypadSheet.isInitialized) return
        val now = android.os.SystemClock.uptimeMillis()
        val since = now - lastKeypadBlurAt
        if (since < 40L) {
            // Inside the throttle window: keep one trailing capture for the remaining deadline.
            keypadList.removeCallbacks(keypadBlurTrail)
            keypadList.postDelayed(keypadBlurTrail, 40L - since)
            return
        }
        keypadList.removeCallbacks(keypadBlurTrail)
        keypadBlurScheduled = true
        keypadList.post {
            keypadBlurScheduled = false
            lastKeypadBlurAt = android.os.SystemClock.uptimeMillis()
            val sw = keypadSheet.width
            val sh = keypadBlurView.height.takeIf { it > 0 } ?: keypadSheet.height
            val lw = keypadList.width
            val lh = keypadList.height
            if (sw <= 0 || sh <= 0 || lw <= 0 || lh <= 0) return@post
            val scale = 0.25f
            val bw = (sw * scale).toInt().coerceAtLeast(1)
            val bh = (sh * scale).toInt().coerceAtLeast(1)
            val slot = keypadBlurIdx and 1
            keypadBlurIdx++
            val bmp = keypadBlurBmps[slot]?.takeIf { it.width == bw && it.height == bh }
                ?: android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888).also { keypadBlurBmps[slot] = it }
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(col(R.color.background))
            val bleedPx = dp(24)
            val sheetTopInList = keypadSheet.top - bleedPx - (keypadList.parent as View).top - keypadList.top
            canvas.scale(scale, scale)
            canvas.translate(0f, -sheetTopInList.toFloat())
            try {
                keypadList.draw(canvas)
            } catch (_: IllegalArgumentException) {
                return@post
            }
            keypadBlurView.setImageBitmap(bmp)
            scheduleNavBlur()
        }
    }

    /** Captures a double-buffered 1/2x snapshot of [content] directly behind the floating glass bottom nav pill. */
    private fun scheduleNavBlur() {
        if (navBlurScheduled || !::navBlurView.isInitialized || !::navBar.isInitialized || !::content.isInitialized) return
        val now = android.os.SystemClock.uptimeMillis()
        val since = now - lastNavBlurAt
        if (since < 48L) {
            // Inside the throttle window: keep one trailing capture for the remaining deadline.
            content.removeCallbacks(navBlurTrail)
            content.postDelayed(navBlurTrail, 48L - since)
            return
        }
        content.removeCallbacks(navBlurTrail)
        navBlurScheduled = true
        content.post {
            navBlurScheduled = false
            if (!hasWindowFocus() || !navBar.isShown) return@post
            lastNavBlurAt = android.os.SystemClock.uptimeMillis()
            val bwPx = navBar.width
            val bhPx = navBar.height
            if (bwPx <= 0 || bhPx <= 0 || content.width <= 0 || content.height <= 0) return@post
            val scale = 0.5f
            val bw = (bwPx * scale).toInt().coerceAtLeast(1)
            val bh = (bhPx * scale).toInt().coerceAtLeast(1)
            val slot = navBlurIdx and 1
            navBlurIdx++
            val bmp = navBlurBmps[slot]?.takeIf { it.width == bw && it.height == bh }
                ?: android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888).also { navBlurBmps[slot] = it }
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(col(R.color.background))
            val barLeftInContent = navBar.left - content.left
            val barTopInContent = navBar.top - content.top
            canvas.scale(scale, scale)
            canvas.translate(-barLeftInContent.toFloat(), -barTopInContent.toFloat())
            try {
                content.draw(canvas)
            } catch (_: IllegalArgumentException) {
                // COUI-Kit hardware RuntimeShader widgets cannot draw into a software Canvas.
                return@post
            }
            navBlurView.setImageBitmap(bmp)
        }
    }

    /** Oppo Phone highlight: matched characters crisp bold white, rest muted grey (Images 2 & 3). */
    private fun oppoHighlight(text: String, range: IntRange?): CharSequence = android.text.SpannableStringBuilder(text).apply {
        setSpan(android.text.style.ForegroundColorSpan(col(R.color.muted)), 0, text.length, 0)
        if (range != null && range.first >= 0 && range.last < text.length) {
            setSpan(android.text.style.ForegroundColorSpan(col(R.color.text)), range.first, range.last + 1, 0)
            setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), range.first, range.last + 1, 0)
        }
    }

    private fun keypadIndexFor(contacts: List<app.tether.core.Contact>): KeypadMatch.Index =
        keypadIndex?.takeIf { it.first === contacts }?.second ?: KeypadMatch.Index(contacts).also { keypadIndex = contacts to it }

    /** The carrier-code screen, with [code] typed in (sent at once when it is a code) on SIM [sub]. */
    private fun openUssd(code: String, sub: Int?) {
        startActivity(Intent(this, UssdActivity::class.java).putExtra(UssdActivity.EXTRA_CODE, code).apply { sub?.let { putExtra(UssdActivity.EXTRA_SUB, it) } }
            .putExtra(UssdActivity.EXTRA_SEND, UssdCodes.valid(code)))
    }

    private fun dialTargetWithChoice(target: String) {
        val sims = app.state.sims
        if (UssdCodes.valid(target) && app.state.canUssd) {
            openUssd(target, sims.firstOrNull()?.sub ?: app.state.defaultSub)
            number.clear(); updateKeypad(); return
        }
        if (sims.size > 1) {
            val names = sims.map { it.name.ifEmpty { getString(R.string.sim_n, it.slot + 1) } }.toTypedArray()
            CouiAlertDialogBuilder(this@MainActivity).setItems(names) { _, w ->
                app.dial(target, sims[w].sub); number.clear(); updateKeypad()
            }.show()
        } else {
            app.dial(target, sims.firstOrNull()?.sub ?: app.state.defaultSub); number.clear(); updateKeypad()
        }
    }

    private fun updateKeypad() {
        val n = number.toString()
        val typing = n.isNotEmpty()
        headerBox.visibility = if (tab == TAB_LINK || typing) View.GONE else View.VISIBLE
        keypadTypedWrap.visibility = if (typing) View.VISIBLE else View.GONE
        keypadNumber.text = if (typing) app.format(n) else ""
        keypadBack.alpha = if (typing) 1f else 0.55f

        if (!typing) {
            // Empty dialpad: live responsive Calls list behind the frosted sheet (Image 5).
            val calls = app.state.recents.filter { callFilter == 0 || it.type == callFilter }
            val lines = RecentsLayout.build(calls, ::dayStart).filterIsInstance<RecentsLayout.Item.Line>()
            keypadList.adapter = Rows(lines) { recentLine(it, last = it === lines.lastOrNull()) }
            keypadList.setOnItemClickListener { _, _, pos, _ ->
                lines.getOrNull(pos)?.newest?.let { c ->
                    if (c.num.isNotBlank()) dialTargetWithChoice(c.num)
                }
            }
        } else {
            // Typing mode: full live T9 & number matches replacing Calls (Images 2 & 3).
            val contacts = app.state.contacts
            keypadSuggestions = keypadIndexFor(contacts).suggestions(n).take(40)
            val queryDigits = n.filter { it.isDigit() }
            keypadList.adapter = Rows(keypadSuggestions) { s ->
                val rawNum = s.number
                val idx = if (queryDigits.isNotEmpty()) rawNum.indexOf(queryDigits) else -1
                val numRange = if (idx >= 0) idx until (idx + queryDigits.length) else null
                LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    isBaselineAligned = false
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(18), dp(11), dp(12), dp(11))
                    minimumHeight = dp(68)
                    background = android.graphics.drawable.RippleDrawable(
                        rippleColor(R.color.text), null,
                        android.graphics.drawable.ColorDrawable(col(android.R.color.white)),
                    )
                    addView(avatar(s.name, app.state.photo(rawNum), 44))
                    val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                    texts.addView(label(oppoHighlight(s.name, s.nameRange), size = 17f).apply {
                        maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                    texts.addView(label(oppoHighlight(rawNum, numRange), size = 14f).apply {
                        typeface = couiNumberFont(); textDirection = View.TEXT_DIRECTION_LTR
                        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                    addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(iconButton(R.drawable.ic_info_circle, getString(R.string.more_options), R.color.muted) {
                        contacts.firstOrNull { c -> c.phones.any { it.n == rawNum } }?.let { contactMenu(it) }
                    }.apply { isFocusable = false })
                }
            }
            keypadList.setOnItemClickListener { _, _, pos, _ ->
                keypadSuggestions.getOrNull(pos)?.let { s ->
                    number.clear(); number.append(dialable(s.number)); updateKeypad()
                }
            }
        }

        // Glossy Oppo Green Call pill (exact Image 5).
        keypadCalls.removeAllViews()
        val callPill = ButtonFrame(this).apply {
            val r = dp(29).toFloat()
            val fill = couiGreenCallDrawable(29)
            background = android.graphics.drawable.RippleDrawable(rippleColor(android.R.color.white), fill, GradientDrawable().apply { cornerRadius = r; setColor(col(android.R.color.white)) })
            addView(android.widget.ImageView(context).apply { setImageDrawable(icon(R.drawable.ic_call, android.R.color.white, 26)) }, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
            contentDescription = getString(R.string.call)
            isClickable = true; isFocusable = true
            setOnClickListener {
                val target = number.toString()
                if (target.isNotBlank()) dialTargetWithChoice(target)
            }
            CouiMotion.attachIrisPress(this, 0.92f)
        }
        keypadCalls.addView(callPill, LinearLayout.LayoutParams(-1, -1))
        scheduleKeypadBlur()
    }

    // ------------------------------------------------------------------ Messages

    private fun messages() {
        val s = app.state
        val sort = app.chatSort
        val all = s.conversations
        val showChips = msgFiltersOpen || chatFilter != CHIP_ALL
        val needSmsIndex = showChips || query.length > 1
        val byThread = if (needSmsIndex) s.sms.groupBy { it.thread } else emptyMap()
        val cats = if (showChips) all.associate { c ->
            c.thread to sort.categories(c.thread, c.address, s.name(c.address) != null) {
                byThread[c.thread].orEmpty().filter { it.incoming }.sortedByDescending { it.date }.map { it.body }
            }
        } else emptyMap()
        if (chatFilter !in setOf(CHIP_ALL, "blocked", "muted") && (chatFilter !in sort.chips() || sort.hidden.any { "c:${it.name}" == chatFilter })) {
            chatFilter = CHIP_ALL
        }
        fun inChip(c: Conversation, key: String): Boolean = when {
            key == "blocked" -> s.isBlocked(c.address)
            s.isBlocked(c.address) -> false
            key == "muted" -> s.isMuted(c.thread)
            key == CHIP_ALL -> true
            key.startsWith("c:") -> cats[c.thread].orEmpty().any { it.name == key.substring(2) }
            else -> sort.folders.firstOrNull { "f:${it.id}" == key }?.has(c.thread, s.name(c.address) != null, c.unread) == true
        }
        val convs = all.filter { c ->
            inChip(c, chatFilter) && (Search.matches(query, listOfNotNull(s.name(c.address)), listOf(c.address)) ||
                (query.length > 1 && byThread[c.thread].orEmpty().any { Search.fold(it.body).contains(Search.fold(query)) }))
        }
        val chipItems = if (showChips) buildList {
            fun addChip(key: String, name: String, shown: Boolean) {
                if (!shown && chatFilter != key) return
                val unread = all.filter { inChip(it, key) }.sumOf { it.unread }
                add(ChatChipItem(key, if (unread > 0) "$name  $unread" else name, chatFilter == key))
            }
            addChip(CHIP_ALL, getString(R.string.chats_all), true)
            addChip("muted", getString(R.string.folder_muted_sms), all.any { inChip(it, "muted") })
            addChip("blocked", getString(R.string.folder_blocked_sms), all.any { inChip(it, "blocked") })
            for (key in sort.chips()) {
                if (key.startsWith("c:")) {
                    val c = ChatCategory.valueOf(key.substring(2))
                    if (c !in sort.hidden) addChip(key, getString(categoryName(c)), cats.values.any { c in it })
                } else {
                    sort.folders.firstOrNull { "f:${it.id}" == key }?.let { f -> addChip(key, f.name, true) }
                }
            }
        } else emptyList()

        val byConvThread = convs.associateBy { it.thread }
        val rows = convs.map { c ->
            val knownName = s.name(c.address)
            ConversationRowItem(
                thread = c.thread,
                address = c.address,
                name = knownName ?: app.format(c.address),
                snippet = c.last.body.replace('\n', ' '),
                dateText = listDate(c.last.date),
                unreadCount = c.unread,
                isPinned = false,
                isMuted = s.isMuted(c.thread),
                isSelected = pickedChats?.contains(c.thread) == true,
                isKnown = knownName != null,
            )
        }
        list = null
        listTab = TAB_MESSAGES
        content.removeAllViews()
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(col(R.color.background))
        }
        if (searchOpen || query.isNotEmpty()) {
            val field = EditText(this).apply {
                hint = getString(R.string.search)
                setText(query)
                setSelection(query.length)
                textSize = 16f
                setTextColor(col(R.color.text))
                setHintTextColor(col(R.color.muted))
                background = couiSurface(R.color.chip_unselected_bg, 20)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                isSingleLine = true
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(e: Editable?) {
                        val next = e?.toString().orEmpty()
                        if (next != query) {
                            query = next
                            messages()
                        }
                    }
                })
            }
            wrap.addView(field, LinearLayout.LayoutParams(MATCH_PARENT, dp(Coui.SEARCH_HEIGHT)).apply {
                setMargins(dp(16), dp(8), dp(16), dp(4))
            })
        }
        val composeMessages = createMessagesComposeView(
            chips = chipItems,
            onChipClick = { chip ->
                if (chatFilter != chip.key) {
                    chatFilter = chip.key
                    messages()
                }
            },
            onChipLongClick = { chip ->
                if (chip.key != "muted" && chip.key != "blocked") chipMenu(chip.key)
            },
            conversations = rows,
            picking = pickedChats != null,
            selectedCount = pickedChats?.size ?: 0,
            emptyText = getString(R.string.folder_no_chats),
            onConversationClick = { row ->
                val c = byConvThread[row.thread] ?: return@createMessagesComposeView
                val p = pickedChats
                if (p != null) {
                    if (!p.remove(c.thread)) p.add(c.thread)
                    messages()
                } else {
                    openThread(c.address, c.thread)
                }
            },
            onConversationLongClick = { row ->
                val c = byConvThread[row.thread] ?: return@createMessagesComposeView
                val p = pickedChats ?: LinkedHashSet<Long>().also { pickedChats = it }
                if (!p.remove(c.thread)) p.add(c.thread)
                messages()
            },
            onCancelPick = {
                pickedChats = null
                messages()
            },
            onPickMore = {
                val sel = pickedChats?.mapNotNull { byConvThread[it] }.orEmpty()
                if (sel.isNotEmpty()) moveChats(sel)
            },
            onNewMessage = {
                val f = EditText(this@MainActivity).apply { hint = getString(R.string.phone); inputType = InputType.TYPE_CLASS_PHONE }
                CouiAlertDialogBuilder(this@MainActivity).setTitle(R.string.new_message)
                    .setView(FrameLayout(this@MainActivity).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(f) })
                    .setPositiveButton(R.string.next) { _, _ -> dialable(f.text.toString()).takeIf { it.isNotEmpty() }?.let { openThread(it) } }
                    .setNegativeButton(android.R.string.cancel, null).show()
            },
        )
        wrap.addView(composeMessages, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        content.addView(wrap, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    /** The Messages chip shown: [CHIP_ALL], "c:<category>" or "f:<folder id>". */
    private var chatFilter = CHIP_ALL
    private var chipRow: LinearLayout? = null
    private var scheduledButton: View? = null
    private var readAllButton: View? = null

    private fun categoryName(c: ChatCategory) = when (c) {
        ChatCategory.PERSONAL -> R.string.chats_personal; ChatCategory.CODES -> R.string.chats_codes
        ChatCategory.BANKING -> R.string.chats_banking; ChatCategory.OTHER -> R.string.chats_other
    }

    /** A chip of the Messages / Calls list: Oppo Green on Phone tabs, Oppo Blue on Messages. */
    private fun chip(text: String, on: Boolean, onLong: (() -> Unit)?, onClick: () -> Unit): TextView {
        val activeColor = if (tab == TAB_MESSAGES) R.color.accent_blue else R.color.accent
        return label(text, if (on) R.color.on_accent else R.color.text, 14f).apply {
            typeface = Typeface.create(typeface, 500, false)
            setSingleLine(); gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(12), 0); minHeight = dp(32); minimumHeight = dp(32)
            minWidth = dp(32); minimumWidth = dp(32)
            background = pressable(if (on) col(activeColor) else col(R.color.chip_unselected_bg), if (on) R.color.on_accent else activeColor)
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) }
            isClickable = true; isFocusable = true; isSelected = on
            setOnClickListener { onClick() }
            onLong?.let { l -> setOnLongClickListener { l(); true } }
        }
    }

    /**
     * A chip's long press: for a folder, edit or delete it; for a category, hide it (categories are built in: they can
     * be hidden, not deleted); for any, arrange the chips.
     */
    private fun chipMenu(key: String) {
        val sort = app.chatSort
        val arrange = getString(R.string.chips_arrange)
        if (key == CHIP_ALL) { startActivity(Intent(this, ChipsActivity::class.java)); return }
        if (key.startsWith("c:")) {
            val c = ChatCategory.valueOf(key.substring(2))
            CouiAlertDialogBuilder(this).setTitle(categoryName(c))
                .setItems(arrayOf(getString(R.string.chip_hide), arrange)) { _, w ->
                    if (w == 0) { sort.setHidden(c, true); render() } else startActivity(Intent(this, ChipsActivity::class.java)) }.show()
            return
        }
        val f = sort.folders.firstOrNull { "f:${it.id}" == key } ?: return
        CouiAlertDialogBuilder(this).setTitle(f.name)
            .setItems(arrayOf(getString(R.string.folder_edit), getString(R.string.folder_delete), arrange)) { _, w ->
                when (w) {
                    0 -> startActivity(Intent(this, FolderActivity::class.java).putExtra(FolderActivity.EXTRA_ID, f.id))
                    1 -> CouiAlertDialogBuilder(this).setMessage(getString(R.string.folder_delete_confirm, f.name))
                        .setPositiveButton(R.string.delete) { _, _ -> sort.remove(f.id); render() }
                        .setNegativeButton(android.R.string.cancel, null).show()
                    else -> startActivity(Intent(this, ChipsActivity::class.java))
                }
            }.show()
    }

    /**
     * The picked chats' place, in one go: ticks for every category and folder (ticked where all the picked chats are
     * in it). Only what is changed applies, to all of them; no category ticked leaves them only in All. "Automatic"
     * gives the categories back to the sorting by sender.
     */
    private fun moveChats(picked: List<Conversation>) {
        val s = app.state
        val sort = app.chatSort
        val threads = picked.map { it.thread }
        val byThread = s.sms.groupBy { it.thread }
        val now = picked.associate { c -> c.thread to sort.categories(c.thread, c.address, s.name(c.address) != null) {
            byThread[c.thread].orEmpty().filter { it.incoming }.sortedByDescending { it.date }.map { it.body } } }
        // In the user's chip order, hidden categories included (a chat can still be in one).
        val keys = sort.chips()
        val names = keys.map { k -> if (k.startsWith("c:")) getString(categoryName(ChatCategory.valueOf(k.substring(2))))
            else getString(R.string.folder_named, sort.folders.first { "f:${it.id}" == k }.name) }
        val conv = picked.associateBy { it.thread }
        // In a folder also by its kinds (from a contact, unread…), as its chip shows it.
        fun inIt(k: String, t: Long) = if (k.startsWith("c:")) now[t].orEmpty().any { it.name == k.substring(2) }
            else sort.folders.first { "f:${it.id}" == k }.has(t, conv[t]?.let { s.name(it.address) != null } == true, conv[t]?.unread ?: 0)
        val before = BooleanArray(keys.size) { i -> threads.all { inIt(keys[i], it) } }
        val ticks = before.copyOf()
        // Some of the picked chats in it, not all: unticked, and saying so (ticking puts them all in).
        val shown = names.mapIndexed { i, n -> if (!before[i] && threads.any { inIt(keys[i], it) }) getString(R.string.chips_some, n) else n }
        CouiAlertDialogBuilder(this).setTitle(getString(R.string.move_chats, picked.size))
            .setMultiChoiceItems(shown.toTypedArray(), ticks) { _, w, on -> ticks[w] = on }
            .setPositiveButton(R.string.save) { _, _ ->
                // Categories: per chat, its own set with the changed ticks applied.
                val catChanged = keys.indices.filter { keys[it].startsWith("c:") && ticks[it] != before[it] }
                if (catChanged.isNotEmpty()) for (t in threads) {
                    val set = now[t].orEmpty().toMutableSet()
                    for (i in catChanged) { val c = ChatCategory.valueOf(keys[i].substring(2)); if (ticks[i]) set += c else set -= c }
                    sort.move(listOf(t), set)
                }
                for (i in keys.indices) if (keys[i].startsWith("f:") && ticks[i] != before[i]) sort.setIn(keys[i].substring(2).toLong(), threads, ticks[i])
                stopPicking()
            }
            .setNeutralButton(R.string.chats_automatic) { _, _ -> sort.move(threads, null); stopPicking() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** The conversations (threads) picked for acting on together, or null when the Messages list is not picking. */
    private var pickedChats: LinkedHashSet<Long>? = null

    private fun toggleChat(thread: Long) {
        val set = pickedChats ?: return
        if (!set.remove(thread)) set += thread
        list?.let { CouiHaptics.tick(it) }
        render()
    }

    /**
     * While picking: the search row gives way to a bar (✕, how many, select all) and a row of actions for the picked
     * conversations: Read, Mute / Unmute, Block / Unblock, Delete, and Call when there is one. Both stay above the
     * list, so they stay in place while it scrolls.
     */
    private fun chatSelectionBar(convs: List<app.tether.client.model.Conversation>) {
        val box = listFrame?.parent as? LinearLayout ?: return
        (0 until box.childCount).map(box::getChildAt).filter { it.tag == SELECTION_TAG }.forEach(box::removeView)
        val search = box.getChildAt(0).takeIf { it !== listFrame }
        val set = pickedChats
        watchBack(set != null)
        search?.visibility = if (set == null) View.VISIBLE else View.GONE
        if (set == null) return
        val s = app.state
        val picked = s.conversations.filter { it.thread in set }
        val all = convs.map { it.thread }
        val allPicked = all.isNotEmpty() && set.containsAll(all)
        fun bar() = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(col(R.color.surface)) }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), 0); background = bar()
            addView(iconButton(R.drawable.ic_close, getString(R.string.done_selecting)) { stopPicking() })
            addView(label(getString(R.string.recents_selected, set.size), size = 16f, bold = true).apply {
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(4), 0, 0, 0) }.weight())
            addView(iconButton(R.drawable.ic_select_all, getString(if (allPicked) R.string.select_none else R.string.select_all),
                if (allPicked) R.color.accent else R.color.text) { if (allPicked) set.clear() else set.addAll(all); render() })
        }
        val muted = picked.isNotEmpty() && picked.all { s.isMuted(it.thread) }
        val blocked = picked.isNotEmpty() && picked.all { s.isBlocked(it.address) }
        val one = picked.singleOrNull()
        fun done() { stopPicking() }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4)); background = bar()
            listOfNotNull(
                one?.let { c -> chatAction(R.drawable.ic_call, getString(R.string.call)) { callChoosingSim(c.address, rememberedFor = c.address); done() } },
                if (picked.isNotEmpty() && picked.all { it.unread == 0 && !s.isBlocked(it.address) })
                    chatAction(R.drawable.ic_mark_read, getString(R.string.mark_unread)) { picked.forEach { s.markUnread(it.thread) }; done() }
                else chatAction(R.drawable.ic_mark_read, getString(R.string.action_read)) { picked.forEach { s.markRead(it.thread) }; done() },
                chatAction(if (muted) R.drawable.ic_notifications else R.drawable.ic_notifications_off, getString(if (muted) R.string.unmute else R.string.mute)) {
                    picked.forEach { s.setMuted(it.thread, !muted) }; done() },
                chatAction(R.drawable.ic_folder, getString(R.string.move)) { moveChats(picked) },
                chatAction(R.drawable.ic_block, getString(if (blocked) R.string.unblock else R.string.block)) {
                    picked.map { it.address }.distinct().forEach { s.setBlocked(it, !blocked) }; done() },
                chatAction(R.drawable.ic_delete, getString(R.string.delete), R.color.bad) {
                    CouiAlertDialogBuilder(this@MainActivity).setMessage(getString(R.string.delete_chats_confirm, picked.size))
                        .setPositiveButton(R.string.delete) { _, _ -> picked.forEach { s.deleteConversation(it.thread) }
                            app.chatSort.forget(picked.map { it.thread }); done() }
                        .setNegativeButton(android.R.string.cancel, null).show()
                },
            ).forEach { a -> a.isEnabled = picked.isNotEmpty(); a.alpha = if (a.isEnabled) 1f else 0.38f; addView(a, LinearLayout.LayoutParams(0, -2, 1f)) }
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; tag = SELECTION_TAG; setPadding(0, dp(4), 0, dp(6))
            addView(head, LinearLayout.LayoutParams(-1, dp(52)))
            addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
        box.addView(wrap, 0)
    }

    /** An action of the conversations bar: its icon over its name, with a ripple; faded when nothing is picked. */
    private fun chatAction(iconId: Int, name: String, colorId: Int = R.color.text, onClick: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(6)); minimumHeight = dp(56)
        background = android.graphics.drawable.RippleDrawable(rippleColor(colorId), null, GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(col(R.color.text)) })
        addView(android.widget.ImageView(context).apply { setImageDrawable(icon(iconId, colorId, 22)) }, LinearLayout.LayoutParams(dp(22), dp(22)))
        addView(label(name, colorId, 12f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER; setPadding(dp(2), dp(4), dp(2), 0) }, LinearLayout.LayoutParams(-1, -2))
        isClickable = true; isFocusable = true; contentDescription = name
        setOnClickListener { if (isEnabled) onClick() }
    }

    /**
     * One conversation, as phones' messaging apps list them: the picture (a person icon for a number that is not a
     * contact), the name and two lines of the last text, the date and, under it, a round count of unread texts; unread
     * ones in bold and brighter. A thin line under each, from the text's start.
     */
    private fun conversationRow(c: app.tether.client.model.Conversation, last: Boolean): View {
        val s = app.state
        val picking = pickedChats != null
        val isPicked = pickedChats?.contains(c.thread) == true
        val name = s.name(c.address)
        val who = name ?: app.format(c.address)
        val unread = c.unread > 0
        val photo = s.photo(c.address)
        val basePic = if (picking) android.widget.ImageView(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (isPicked) setColor(col(R.color.accent)) else setStroke(dp(2), col(R.color.muted))
            }
            if (isPicked) setImageDrawable(icon(R.drawable.ic_check, R.color.on_accent, 20))
            scaleType = android.widget.ImageView.ScaleType.CENTER
        } else if (name == null && photo == null) android.widget.ImageView(this).apply {
            setImageDrawable(icon(R.drawable.ic_person, R.color.on_accent, 20))
            scaleType = android.widget.ImageView.ScaleType.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(col(R.color.avatar_unknown)) }
        } else avatar(who, photo, Coui.CONV_AVATAR_SIZE).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = 0
        }
        // conversation_icon is 36dp at top 14/start 16. The red dot ends at the 56dp guide,
        // sits at top 9, and keeps the window-background cutout stroke.
        val pic = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(Coui.CONV_AVATAR_SIZE), -2)
            clipChildren = false
            clipToPadding = false
            addView(basePic, FrameLayout.LayoutParams(dp(Coui.CONV_AVATAR_SIZE), dp(Coui.CONV_AVATAR_SIZE), Gravity.TOP or Gravity.START).apply {
                topMargin = dp(14)
            })
            if (unread && !picking) addView(label(if (c.unread > 99) "99+" else c.unread.toString(), android.R.color.white, 11f, bold = true).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                setPadding(dp(4), 0, dp(4), 0)
                minWidth = dp(20); minimumWidth = dp(20); minHeight = dp(20); minimumHeight = dp(20)
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(col(R.color.unread_red))
                    setStroke(dp(2), col(R.color.background))
                }
            }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
                topMargin = dp(9)
                marginEnd = dp(-4)
            })
        }
        val preview = c.last.body.replace('\n', ' ').take(160)
        val nameLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
            gravity = Gravity.CENTER_VERTICAL
            addView(label(who, R.color.text, 16f).apply {
                typeface = if (Build.VERSION.SDK_INT >= 28) {
                    Typeface.create(typeface, 575, false)
                } else {
                    Typeface.create("sans-serif-medium", Typeface.NORMAL)
                }
                setSingleLine()
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, 0, dp(8), 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (s.isMuted(c.thread)) addView(android.widget.ImageView(context).apply {
                setImageDrawable(icon(R.drawable.ic_notifications_off, R.color.muted, 14))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(2) })
            if (s.scheduledFor(c.address).isNotEmpty()) addView(android.widget.ImageView(context).apply {
                setImageDrawable(icon(R.drawable.ic_schedule, R.color.muted, 14))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(2) })
            addView(label(listDate(c.last.date), R.color.muted, Coui.CONV_SECONDARY_TEXT_SP).apply {
                maxLines = 1
                setLineSpacing(0f, 1.15f)
                setPadding(0, 0, 0, 0)
            }, LinearLayout.LayoutParams(-2, -2))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(nameLine, LinearLayout.LayoutParams(-1, -2))
            addView(label(preview, R.color.muted, 13f).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setLineSpacing(0f, 1.15f)
                setPadding(0, dp(3), 0, dp(12))
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                textAlignment = View.TEXT_ALIGNMENT_TEXT_START
            }, LinearLayout.LayoutParams(-1, -2))
        }
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
            gravity = Gravity.TOP
            setPadding(dp(16), 0, dp(16), 0)
            addView(pic)
            addView(texts, LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginStart = dp(16)
                topMargin = dp(10)
            })
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(80)
            // ListItemRoundBgSelectorStyle: 8dp side inset, 12dp radius, transparent default,
            // container8 for pressed/selected; no accent tint or divider is substituted.
            background = couiListItemBackground()
            isDuplicateParentStateEnabled = true
            isSelected = isPicked
            addView(line)
            if (!picking) attachRowSwipe(
                onSwipeRight = { callChoosingSim(c.address, rememberedFor = c.address) },
                onSwipeLeft = {
                    if (unread) app.state.markRead(c.thread) else app.state.markUnread(c.thread)
                },
            )
            contentDescription = listOfNotNull(if (isPicked) getString(R.string.recents_selected, 1) else null, who,
                if (unread) getString(R.string.unread_n, c.unread) else null, preview, listDate(c.last.date)).joinToString(", ")
        }
    }


    private fun openThread(address: String, thread: Long? = null, focusId: Long? = null) {
        val intent = Intent(this, ThreadActivity::class.java)
            .putExtra(ThreadActivity.EXTRA_ADDRESS, address)
            .putExtra(ThreadActivity.EXTRA_THREAD, thread ?: app.state.threadFor(address) ?: Long.MIN_VALUE)
        focusId?.let { intent.putExtra(ThreadActivity.EXTRA_FOCUS, it) }
        startActivity(intent)
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.slide_in_right, R.anim.slide_out_left)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
    }

    private fun copy(t: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("number", t))
    }

    // ------------------------------------------------------------------ Link

    private enum class LinkSection(val title: Int) {
        NETWORK(R.string.link_network), PAIRING(R.string.link_pairing), DIAGNOSTICS(R.string.link_diagnostics),
        FIRST_CALL(R.string.first_call_title)
    }

    /** Opens [section] as its own page, at its top; Back (or its arrow) returns to the Link menu where it was. */
    private fun openLinkSection(section: LinkSection) {
        if (linkSection == null) linkMenuScroll = (content.getChildAt(0) as? ScrollView)?.takeIf { listTab == TAB_LINK }?.scrollY ?: 0
        linkSection = section
        watchLinkBack(true)
        navBlurView.setImageDrawable(null)
        linkTab()
        scheduleNavBlur()
    }

    private fun closeLinkSection() {
        linkSection = null
        watchLinkBack(false)
        navBlurView.setImageDrawable(null)
        linkTab()
        scheduleNavBlur()
    }

    /** Back closes the Link page (Android 13+ through the back dispatcher, as [watchBack]). */
    private fun watchLinkBack(on: Boolean) {
        if (Build.VERSION.SDK_INT < 33) return
        val d = onBackInvokedDispatcher
        if (on && backFromLinkPage == null) {
            val cb = android.window.OnBackInvokedCallback { closeLinkSection() }
            d.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb); backFromLinkPage = cb
        } else if (!on) (backFromLinkPage as? android.window.OnBackInvokedCallback)?.let { d.unregisterOnBackInvokedCallback(it); backFromLinkPage = null }
    }

    private fun showLinkOverflow(anchor: View) {
        couiPopupMenu(anchor, listOf(
            getString(R.string.link_log) to { showLog() },
            getString(R.string.link_pairing) to { openLinkSection(LinkSection.PAIRING) },
        ))
    }

    private fun linkTab() {
        val page = linkSection
        // The same page redrawn (a status update): where it was. Another page: its top; back on the menu: where it was.
        val keepScroll = if (listTab == TAB_LINK && shownLinkPage == page) (content.getChildAt(0) as? ScrollView)?.scrollY ?: 0
            else if (page == null) linkMenuScroll else 0
        shownLinkPage = page
        list = null; listTab = TAB_LINK
        content.removeAllViews()
        val s = app.state
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(Coui.NAV_HEIGHT + Coui.NAV_MARGIN_B + 22))
        }
        val connected = app.link.isConnected
        val transport = app.transport.takeIf { connected && it != "none" }?.uppercase()
        val status = when (app.linkState) {
            BleCentral.State.CONNECTED -> getString(if (connected) R.string.link_connected else R.string.state_connecting)
            BleCentral.State.OFF -> getString(R.string.state_bt_off)
            BleCentral.State.UNPAIRED -> getString(R.string.state_unpaired)
            BleCentral.State.SEARCHING -> getString(R.string.state_searching)
            BleCentral.State.HANDSHAKING, BleCentral.State.CONNECTING -> getString(R.string.state_connecting)
        }
        val hostStatus = s.status
        val battery = hostStatus?.optInt("battery", -1)?.takeIf { connected && it in 0..100 }
            ?.let { getString(R.string.battery, it, if (hostStatus.optBoolean("charging")) getString(R.string.link_plugged) else "") }
        if (connected && s.net == null && s.netPending == null) s.refreshNet()
        if (page != null) {
            linkViews.pageHeading(box, page.title) { closeLinkSection() }
            box.addView(when (page) {
                LinkSection.NETWORK -> linkNetwork(connected, status)
                LinkSection.PAIRING -> linkPairing()
                LinkSection.DIAGNOSTICS -> linkDiagnostics(connected)
                LinkSection.FIRST_CALL -> linkFirstCall(connected)
            })
            showLinkPage(box, keepScroll)
            return
        }
        linkViews.heading(box, overflow = ::showLinkOverflow)
        box.addView(createLinkHostMetricsComposeView(
            peerName = app.identity.peerName ?: getString(R.string.android_phone),
            status = status,
            isConnected = connected,
            battery = battery,
            transport = transport,
            rtt = app.link.roundTripMs?.takeIf { connected }?.let { getString(R.string.link_latency_ms, it) } ?: "—",
        ))
        val menuItems = buildList {
            if (app.identity.isPaired) {
                add(LinkSettingRowItem(
                    iconRes = R.drawable.ic_call,
                    title = getString(R.string.first_call_title),
                    subtitle = getString(R.string.first_call_subtitle),
                    onClick = { openLinkSection(LinkSection.FIRST_CALL) },
                ))
            }
            add(LinkSettingRowItem(
                iconRes = R.drawable.ic_link_network,
                title = getString(R.string.link_network),
                subtitle = transport?.let { getString(R.string.link_network_transport, it) } ?: status,
                onClick = { openLinkSection(LinkSection.NETWORK) },
            ))
            add(LinkSettingRowItem(
                iconRes = R.drawable.ic_link_bluetooth,
                title = getString(R.string.link_pairing),
                subtitle = getString(R.string.link_pairing_subtitle),
                onClick = { openLinkSection(LinkSection.PAIRING) },
            ))
            add(LinkSettingRowItem(
                iconRes = R.drawable.ic_link_diagnostics,
                title = getString(R.string.link_diagnostics),
                subtitle = getString(R.string.link_diagnostics_subtitle),
                onClick = { openLinkSection(LinkSection.DIAGNOSTICS) },
            ))
        }
        box.addView(createLinkSettingsMenuComposeView(menuItems))
        if (app.identity.isPaired) {
            val n = app.notifier
            fun word(v: Int) = if (v == 0) getString(R.string.battery_alert_off) else "$v %"
            box.addView(createLinkBatteryAlertComposeView(
                title = getString(R.string.battery_alert),
                valueText = word(n.batteryAlert),
                helpText = getString(R.string.battery_alert_help),
                onClick = {
                    val choices = BatteryAlert.CHOICES
                    CouiAlertDialogBuilder(this).setTitle(R.string.battery_alert)
                        .setSingleChoiceItems(choices.map(::word).toTypedArray(), choices.indexOf(n.batteryAlert)) { d, w -> n.batteryAlert = choices[w]; d.dismiss(); render() }
                        .setNegativeButton(android.R.string.cancel, null).show()
                },
            ))
        }
        box.addView(callsCard())
        textSimCard()?.let { box.addView(it) }
        val needSms = checkSelfPermission(android.Manifest.permission.READ_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        val needContacts = checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        box.addView(createLinkControlsComposeView(
            initialWifiEnabled = app.identity.wifiLinkEnabled,
            onWifiChanged = { on ->
                app.identity.wifiLinkEnabled = on
                app.link.wifiLinkChanged()
            },
            onEnableNativeIntegrations = {
                Thread {
                    val result = app.enableNativeIntegrations()
                    runOnUiThread { android.widget.Toast.makeText(this@MainActivity, result, android.widget.Toast.LENGTH_LONG).show() }
                }.start()
            },
            showGrantPermissions = needSms || needContacts,
            onGrantPermissions = {
                val req = buildList {
                    if (needSms) add(android.Manifest.permission.READ_SMS)
                    if (needContacts) add(android.Manifest.permission.READ_CONTACTS)
                }
                requestPermissions(req.toTypedArray(), 3)
            },
        ))
        showLinkPage(box, keepScroll)
    }

    /** [box] as the Link tab's scrolling page (at most 520 dp wide, centred), scrolled to [scroll]. */
    private fun showLinkPage(box: LinearLayout, scroll: Int) {
        val sv = ScrollView(this).apply {
            setBackgroundColor(linkViews.background)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(FrameLayout(this@MainActivity).apply {
                addView(box, FrameLayout.LayoutParams(-1, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
                addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
                    val width = minOf(right - left, dp(520))
                    if (width > 0 && box.layoutParams.width != width)
                        box.layoutParams = box.layoutParams.apply { this.width = width }
                }
            })
        }
        content.addView(sv)
        sv.post { sv.scrollTo(0, scroll) }
    }

    private fun linkPairing(): View = createLinkPairingComposeView(
        isPaired = app.identity.isPaired,
        onPair = { startActivity(Intent(this@MainActivity, PairActivity::class.java)) },
        onUnpair = {
            CouiAlertDialogBuilder(this@MainActivity).setMessage(R.string.unpair_confirm)
                .setPositiveButton(R.string.unpair) { _, _ -> app.unpair() }
                .setNegativeButton(android.R.string.cancel, null).show()
        },
    )

    private fun linkFirstCall(connected: Boolean): View {
        val s = app.state
        val status = s.status.takeIf { s.hasLiveStatus }
        val helper = status?.optJSONObject("helper")
        val readiness = when {
            !connected -> R.string.first_call_disconnected
            status == null || helper == null -> R.string.first_call_waiting
            !status.optBoolean("dialer", true) -> R.string.first_call_default_dialer
            helper.optString("audio") in listOf("unavailable", "blocked") -> R.string.first_call_audio_on_sim
            helper.optString("state") != "running" -> if (helper.optString("why") == "wifi")
                R.string.first_call_helper_wifi else R.string.first_call_helper_stopped
            !app.hasMicPermission() -> R.string.first_call_mic_permission
            else -> R.string.first_call_helper_running
        }
        val roles = getSystemService(android.app.role.RoleManager::class.java)
        val offerDialer = roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_DIALER) &&
            !roles.isRoleHeld(android.app.role.RoleManager.ROLE_DIALER)
        return createLinkFirstCallComposeView(
            readinessRes = readiness,
            defaultPhoneLabel = if (offerDialer) getString(R.string.default_dialer_offer) else null,
            onDefaultPhone = if (offerDialer) {
                {
                    runCatching { startActivity(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_DIALER)) }
                        .onFailure { android.widget.Toast.makeText(this, R.string.err_call_failed, android.widget.Toast.LENGTH_LONG).show() }
                }
            } else null,
            initialChecks = s.firstCallChecks,
            onSaveChecks = { s.saveFirstCallChecks(it) },
            onOpenDiagnostics = { openLinkSection(LinkSection.DIAGNOSTICS) },
        )
    }

    private fun linkNetwork(connected: Boolean, status: String): View {
        val s = app.state
        val phone = linkViews.card(14)
        val st = s.status.takeIf { connected && s.hasLiveStatus }
        val liveSims = if (st != null) s.sims else emptyList()
        app.transport.takeIf { connected && it != "none" }?.let {
            phone.addView(label(getString(R.string.link_network_transport, it.uppercase()), R.color.muted, 13f))
        }
        // The Android phone cannot bridge call audio (Android 8-10, or its software gives none): calls stay on it.
        when (st?.optJSONObject("helper")?.optString("audio")) {
            "unavailable" -> phone.addView(label(getString(R.string.audio_unavailable), R.color.warn, 13f))
            "blocked" -> phone.addView(label(getString(R.string.audio_blocked), R.color.warn, 13f))
        }
        // The Android phone's helper needs Wi-Fi to start, and without USB debugging stops with it (issues #26, #29).
        st?.optJSONObject("helper")?.let { h ->
            if (h.optString("why") == "wifi") phone.addView(label(getString(R.string.helper_why_wifi), R.color.warn, 13f))
            else if (h.optBoolean("needsWifi")) phone.addView(label(getString(R.string.helper_needs_wifi), R.color.muted, 13f))
            if (h.optString("state") == "running" && h.optBoolean("stopsOnUnplug")) phone.addView(label(getString(R.string.helper_stops_on_unplug), R.color.warn, 13f))
        }
        for (sim in liveSims) {
            val line = listOfNotNull(sim.name.ifEmpty { getString(R.string.sim_n, sim.slot + 1) }, sim.carrier.takeIf { it.isNotEmpty() && it != sim.name },
                if (sim.hasService) getString(R.string.link_sim_signal, sim.signal.coerceIn(0, 4), sim.net.orEmpty()).trim() else getString(R.string.no_service), if (sim.roaming) "R" else null).joinToString(" · ")
            phone.addView(label(line, size = 14f))
        }
        st?.optJSONArray("clients")?.let { a ->
            val names = (0 until a.length()).map { a.getJSONObject(it) }.map { (if (it.optBoolean("self")) "● " else "○ ") + it.optString("name") + if (it.optBoolean("audio")) " ♪" else "" }
            if (names.size > 1) phone.addView(label(getString(R.string.clients, names.joinToString("  ")), R.color.muted, 13f))
        }
        // Switches
        if (connected) {
            val net = s.net
            val can = net?.optJSONObject("can")
            fun current(key: String) = net?.opt(key) as? Boolean
            val switchItems = buildList {
                fun addToggle(title: Int, what: String, shown: Boolean = true) {
                    if (!shown) return
                    val cur = current(what)
                    add(LinkSwitchItem(
                        label = getString(title),
                        checked = cur == true,
                        enabled = cur != null && s.netPending == null,
                        onToggle = { v -> if (v != cur) s.setNet(what, v) },
                    ))
                }
                addToggle(R.string.mobile_data, "data")
                addToggle(R.string.hotspot, "hotspot", can?.optBoolean("hotspot", true) ?: true)
                addToggle(R.string.bt_tethering, "bt", can?.optBoolean("bt", true) ?: true)
                addToggle(R.string.airplane, "airplane")
                addToggle(R.string.share_vpn, "share")
            }
            val proxyLines = buildList {
                net?.optJSONObject("proxy")?.optJSONArray("addrs")?.let { a ->
                    if (net.optBoolean("share")) for (i in 0 until a.length()) a.getJSONObject(i).let { ad ->
                        add("${ad.optString("kind")}: ${ad.optString("ip")}:${net.optJSONObject("proxy")?.optInt("port")}  ·  ${ad.optString("pac")}")
                    }
                }
            }
            val sims = liveSims
            val dataSims = if (sims.size > 1 && net?.has("dataSub") == true) {
                val dataSub = net.optInt("dataSub", -1)
                sims.map { sim ->
                    LinkDataSimItem(
                        label = sim.name.ifEmpty { getString(R.string.sim_n, sim.slot + 1) },
                        selected = sim.sub == dataSub,
                        enabled = s.netPending == null,
                        onClick = { if (sim.sub != dataSub) s.setDataSim(sim.sub) },
                    )
                }
            } else emptyList()
            val modeItems = sims.map { sim ->
                val mode = net?.optJSONArray("rat")?.let { a ->
                    (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optInt("slot") == sim.slot }?.optString("mode")
                }
                LinkNetworkModeItem(
                    label = getString(R.string.network_mode, sim.name.ifEmpty { getString(R.string.sim_n, sim.slot + 1) }),
                    value = mode ?: "–",
                    enabled = s.netPending == null && !mode.isNullOrBlank(),
                    onClick = {
                        val modes = arrayOf("5G", "4G", "3G", "2G")
                        CouiAlertDialogBuilder(this).setItems(modes) { _, w -> s.setNetworkMode(sim.slot, modes[w]) }.show()
                    },
                )
            }
            phone.addView(createLinkNetworkSwitchesComposeView(
                switches = switchItems,
                vpnUpText = if (net?.optBoolean("vpn") == true) getString(R.string.vpn_up) else null,
                proxyLines = proxyLines,
                dataSims = dataSims,
                networkModes = modeItems,
                pendingText = s.netPending?.let { getString(R.string.waiting_for_phone) },
                errorText = s.netError?.let { if (it == "no_answer") getString(R.string.err_no_answer) else it },
            ))
        }


        if (!connected) phone.addView(label(status, R.color.muted, 14f))
        phone.addView(button(getString(R.string.share_vpn_help), Look.TEXT) {
            CouiAlertDialogBuilder(this).setTitle(R.string.share_vpn).setMessage(R.string.share_vpn_steps)
                .setPositiveButton(android.R.string.ok, null).show()
        })
        return phone
    }

    private fun linkDiagnostics(connected: Boolean): View {
        val s = app.state
        val pm = getSystemService(PowerManager::class.java)
        val selftestLines = s.selftest?.let { t ->
            val m = t.optJSONArray("methods")
            (0 until (m?.length() ?: 0)).joinToString("\n") { i ->
                m!!.getJSONObject(i).let { "${if (it.optBoolean("ok")) "✓" else "✗"} ${it.optString("name")} ${it.optString("note")}" }
            }
        }
        return createLinkDiagnosticsComposeView(
            showAllowBackground = !pm.isIgnoringBatteryOptimizations(packageName),
            onAllowBackground = {
                runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            },
            showGrantPermissions = !app.hasLinkPermissions(),
            onGrantPermissions = { askPermissions() },
            roundTripText = app.link.roundTripMs?.let { getString(R.string.round_trip, it) },
            onReport = { ReportUi.send(this) { ClientReport.build(app) } },
            updateButtonText = UpdateUi.button(this, updater),
            onUpdateTap = { UpdateUi.onTap(this, updater, app.calls.hasCalls) },
            dailyButtonText = UpdateUi.dailyButton(this, updater),
            onDailyToggle = { updater.daily = !updater.daily },
            updateStatusText = UpdateUi.status(this, updater),
            onShowLog = { showLog() },
            showSelftest = connected,
            onSelftest = { s.runSelftest() },
            selftestLines = selftestLines,
        )
    }

    /**
     * "Use the Phone app for calls" and what it still needs: the calling accounts turned on in the Phone app, and the
     * Phone permission (to see which accounts are on, to dial from this app's keypad through the Phone app and to open
     * its call screen). Until an account is on, calls use this app's own call screen, which the card says. Also, for
     * that own screen: whether Android lets it wake the screen for an incoming call (full-screen notifications).
     */
    private fun callsCard(): View {
        val roles = getSystemService(android.app.role.RoleManager::class.java)
        val offerDialer = roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_DIALER) &&
            !roles.isRoleHeld(android.app.role.RoleManager.ROLE_DIALER)
        val t = app.telecom
        val hasLines = availableLines().any { it.handle != null } || linePrefs.contains("default")
        val sims = app.state.sims
        val showCallSim = !hasLines && sims.size >= 2
        val callSimChoices = listOf<CallSimSetting>(CallSimSetting.PhoneDefault) +
            sims.map { CallSimSetting.Sim(it.sub) } + CallSimSetting.Ask
        fun callSimWord(s: CallSimSetting): String = when (s) {
            CallSimSetting.PhoneDefault -> getString(R.string.call_sim_default)
            CallSimSetting.Ask -> getString(R.string.call_sim_ask)
            is CallSimSetting.Sim -> sims.firstOrNull { it.sub == s.sub }?.let { simLabel(it) } ?: getString(R.string.call_sim_default)
        }
        val currentCallSim = app.callSim.effective(sims.map { it.sub })
        val accounts = if (t.usePhoneApp) t.phoneAccounts() else emptyList()
        val off = accounts.filter { !it.second }
        val (statusText, statusColorRes) = when {
            !t.usePhoneApp -> getString(R.string.phone_app_off) to R.color.muted
            accounts.isEmpty() -> getString(R.string.phone_app_turn_on) to R.color.warn
            off.isEmpty() -> getString(R.string.phone_app_ready) to R.color.ok
            off.size == accounts.size -> getString(R.string.phone_app_turn_on) to R.color.warn
            else -> getString(R.string.phone_app_turn_on_some, off.joinToString { it.first }) to R.color.warn
        }
        val nm = getSystemService(android.app.NotificationManager::class.java)
        val ownScreen = !t.usePhoneApp || accounts.none { it.second }
        return createLinkCallsComposeView(
            defaultPhoneLabel = if (offerDialer) getString(R.string.default_dialer_offer) else null,
            onDefaultPhone = if (offerDialer) {
                {
                    runCatching { startActivity(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_DIALER)) }
                        .onFailure { android.widget.Toast.makeText(this, R.string.err_call_failed, android.widget.Toast.LENGTH_LONG).show() }
                }
            } else null,
            showAllowPhoneCalls = !t.hasPhonePermissions(),
            onAllowPhoneCalls = { requestPermissions(t.phonePermissions, 2) },
            defaultLineLabel = if (hasLines) getString(R.string.default_line) else null,
            onDefaultLine = if (hasLines) { { pickLine("", configure = true) } } else null,
            callSimTitle = if (showCallSim) getString(R.string.call_sim) else null,
            callSimValue = if (showCallSim) callSimWord(currentCallSim) else null,
            callSimHelp = if (showCallSim) getString(R.string.call_sim_help) else null,
            onCallSim = if (showCallSim) {
                {
                    CouiAlertDialogBuilder(this).setTitle(R.string.call_sim)
                        .setSingleChoiceItems(callSimChoices.map(::callSimWord).toTypedArray(), callSimChoices.indexOf(currentCallSim)) { d, w ->
                            app.callSim = callSimChoices[w]
                            d.dismiss()
                        }
                        .setNegativeButton(android.R.string.cancel, null).show()
                }
            } else null,
            initialUsePhoneApp = t.usePhoneApp,
            onUsePhoneAppChanged = { v ->
                t.usePhoneApp = v
                if (v && !t.hasPhonePermissions()) requestPermissions(t.phonePermissions, 2)
            },
            phoneStatusText = statusText,
            phoneStatusColorRes = statusColorRes,
            showOpenAccounts = t.usePhoneApp && (off.isNotEmpty() || accounts.isEmpty()),
            onOpenAccounts = { t.openCallingAccounts(this) },
            showPhonePermAfterSwitch = t.usePhoneApp && !t.hasPhonePermissions(),
            showFullScreenBanner = Build.VERSION.SDK_INT >= 34 && ownScreen && !nm.canUseFullScreenIntent(),
            onAllowFullScreen = {
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))) }
                    .recoverCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            },
        )
    }

    private fun showLog() {
        val t = TextView(this).apply { text = app.journal.text; textSize = 11f; typeface = Typeface.MONOSPACE; setTextIsSelectable(true); setPadding(dp(16), dp(8), dp(16), dp(8)) }
        CouiAlertDialogBuilder(this).setTitle(R.string.link_log).setView(ScrollView(this).apply { addView(t) })
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.copy) { _, _ -> getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("log", app.journal.text)) }
            .show()
    }

    companion object {
        private const val SELECTION_TAG = "selection"
        private const val CHIP_ALL = "all"
        const val EXTRA_TAB = "tab"; const val EXTRA_NUMBER = "number"
        const val TAB_RECENTS = 0; const val TAB_CONTACTS = 1; const val TAB_MESSAGES = 2; const val TAB_LINK = 3
        private val TAB_NAMES = listOf(R.string.tab_recents, R.string.tab_contacts, R.string.tab_messages, R.string.tab_link)
        private val TAB_ICONS = listOf(R.drawable.ic_history, R.drawable.ic_person, R.drawable.ic_chat, R.drawable.ic_link)
    }
}
