package app.tether.client.ui

import app.tether.client.model.NumberShape
import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.util.Linkify
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import app.tether.client.R
import app.tether.client.copyText
import app.tether.client.model.ScheduleTimes
import app.tether.client.model.ScheduledText
import app.tether.client.model.ThreadLayout
import app.tether.client.model.verificationCode
import app.tether.core.Sms

/**
 * One conversation: bubbles under a heading per day, the time beside them, a line above the texts that were unread
 * when it was opened (it opens there); send from either SIM, call, mute, block. A long press selects texts (tap more):
 * copy them together, star them, delete them; with one selected, a long press on it again (or Select text) picks part of
 * its text, as Telegram does.
 */
class ThreadActivity : Activity() {
    private var thread = Long.MIN_VALUE
    private lateinit var address: String
    private lateinit var list: ListView
    private lateinit var input: EditText
    private lateinit var title: android.widget.TextView
    private lateinit var subtitle: android.widget.TextView
    private lateinit var simButton: android.widget.TextView
    private lateinit var sendButton: View
    private lateinit var moreButton: View
    private var headerBlurView: android.widget.ImageView? = null
    private var composerBlurView: android.widget.ImageView? = null
    private var headerBlurBmp: android.graphics.Bitmap? = null
    private var headerBlurBmpBack: android.graphics.Bitmap? = null
    private var composerBlurBmp: android.graphics.Bitmap? = null
    private var composerBlurBmpBack: android.graphics.Bitmap? = null
    private var lastThreadBlurAt = 0L
    private var threadBlurScheduled = false
    private lateinit var composerWrap: android.widget.FrameLayout
    private var sub: Int? = null
    /** The next render scrolls to the end (a text was just sent). */
    private var toEnd = false
    /** The first text that was unread when the conversation opened (the "Unread messages" line goes above it). */
    private var unreadFrom: Long? = null
    private var unreadChecked = false
    /** The SIM beside the time: only when this conversation's texts went over more than one SIM. */
    private var showSim = false
    /** The rows on screen now (the pinned day reads them while scrolling). */
    private var items: List<ThreadLayout.Item> = emptyList()
    private lateinit var pinned: android.widget.TextView
    private val listener: () -> Unit = { render() }
    private lateinit var header: LinearLayout
    /** The bar shown instead of [header] while texts are selected. */
    private lateinit var selBar: LinearLayout
    /** The selected texts (ids), or null when not selecting. */
    private var picked: LinkedHashSet<Long>? = null
    private var backCb: Any? = null
    /** A text to show when the conversation opens (from the Starred screen): scrolled to and briefly lit. */
    private var focus: Long? = null
    /** Incoming rows already given the one-shot show animation in this conversation. */
    private val animatedIncoming = mutableSetOf<Long>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uriAddr = intent?.data?.schemeSpecificPart?.substringBefore('?')?.trim().orEmpty()
        val extraAddr = intent.getStringExtra(EXTRA_ADDRESS).orEmpty()
        val initialBody = intent.getStringExtra("sms_body") ?: intent.getStringExtra(android.content.Intent.EXTRA_TEXT)
        val resolvedAddr = extraAddr.ifBlank { uriAddr }
        if (resolvedAddr.isBlank()) {
            // Opened via New SMS shortcut / Share sheet / QS tile without a recipient: jump to Messages tab.
            val i = android.content.Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_MESSAGES)
            if (!initialBody.isNullOrBlank()) i.putExtra(android.content.Intent.EXTRA_TEXT, initialBody)
            startActivity(i)
            finish()
            return
        }
        address = resolvedAddr
        thread = intent.getLongExtra(EXTRA_THREAD, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE } ?: app.state.threadFor(address) ?: Long.MIN_VALUE
        sub = app.state.preferredSim(address, app.textSim)
        focus = intent.getLongExtra(EXTRA_FOCUS, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
        // A text sent into a new conversation gets its real thread id with the provider row: follow it.
        app.state.onThreadMoved = { from, to -> if (from == thread) thread = to }
        val root = android.widget.FrameLayout(this).apply { setBackgroundColor(col(R.color.background)) }
        list = ListView(this).apply {
            divider = null
            transcriptMode = ListView.TRANSCRIPT_MODE_NORMAL
            isStackFromBottom = true
            clipToPadding = false
        }
        // Full-bleed list so messages scroll and visibly blur behind both the floating header and composer pill.
        pinned = dayChip("").apply {
            visibility = View.GONE
            setPadding(dp(12), dp(4), dp(12), dp(4))
            background = couiGlassPillDrawable(14)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(list, android.widget.FrameLayout.LayoutParams(-1, -1))
        root.addView(pinned, android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(PIN_TOP) })

        val dark = isNightMode()
        val topBlurMat = GlassMaterials.topBar(dark, blur = true)
        val topFade = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (dark) intArrayOf(0xF0171717.toInt(), 0xCC171717.toInt(), 0x00171717)
            else intArrayOf(0xF0F5F6F7.toInt(), 0xCCF5F6F7.toInt(), 0x00F5F6F7),
        )
        val hBlur = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.FIT_XY
            setBackgroundColor(if (dark) 0x99171717.toInt() else 0xB3F5F6F7.toInt())
            topBlurMat.buildRenderEffect(resources.displayMetrics.density, snapshotScale = 0.3f)?.let { setRenderEffect(it) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        headerBlurView = hBlur
        val headerStack = android.widget.FrameLayout(this).apply {
            background = topFade
        }
        headerStack.addView(hBlur, android.widget.FrameLayout.LayoutParams(-1, -1))
        header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(14), dp(12))
        }
        header.addView(couiCircleIcon(R.drawable.ic_arrow_back_oppo, getString(R.string.back), bgId = R.color.pill_bg, sizeDp = 42, iconSizeDp = 20) { finish() }.apply {
            (layoutParams as LinearLayout.LayoutParams).apply { marginStart = 0; marginEnd = dp(12) }
        })
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        title = label(app.displayName(address), size = 18f, bold = true).apply {
            setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, 0, 0, 0)
        }
        subtitle = label(app.format(address), R.color.muted, 12f).apply {
            setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(1), 0, 0)
            textDirection = View.TEXT_DIRECTION_LTR
            visibility = if (app.state.name(address) != null) View.VISIBLE else View.GONE
        }
        titleCol.addView(title)
        titleCol.addView(subtitle)
        header.addView(titleCol, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(couiCircleIcon(R.drawable.ic_call, getString(R.string.call), R.color.text, R.color.pill_bg, sizeDp = 42, iconSizeDp = 20) { callChoosingSim(address, rememberedFor = address) })
        val moreBtn = couiCircleIcon(R.drawable.ic_more_vert, getString(R.string.more_options), R.color.text, R.color.pill_bg, sizeDp = 42, iconSizeDp = 20) {}
        moreBtn.setOnClickListener { menu(moreBtn) }
        moreButton = moreBtn
        header.addView(moreBtn)
        headerStack.addView(header, android.widget.FrameLayout.LayoutParams(-1, -2))
        selBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(12), dp(8), dp(10)); visibility = View.GONE
        }
        headerStack.addView(selBar, android.widget.FrameLayout.LayoutParams(-1, -2))
        root.addView(headerStack, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        list.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: android.widget.AbsListView, state: Int) { scheduleThreadBlur() }
            override fun onScroll(v: android.widget.AbsListView, first: Int, visible: Int, total: Int) {
                updatePinned()
                scheduleThreadBlur()
            }
        })

        // Floating ColorOS 17 frosted-glass pill composer (img 5).
        val compMat = GlassMaterials.bottomBar(dark)
        val compRadius = dp(22).toFloat()
        composerWrap = android.widget.FrameLayout(this)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        // The SIM this text goes out on (dual-SIM phones only): tap to choose.
        simButton = button("", Look.TONAL, colorId = R.color.text) { pickSim() }.apply {
            textSize = 11f; minHeight = dp(32); minimumHeight = dp(32); setPadding(dp(10), dp(2), dp(10), dp(2))
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) }
        }
        bar.addView(simButton)
        input = EditText(this).apply {
            hint = getString(R.string.text_message); setTextColor(col(R.color.text)); setHintTextColor(col(R.color.muted)); maxLines = 5
            background = null; textSize = 16f; setPadding(dp(16), dp(10), dp(16), dp(10))
            setLineSpacing(dp(2).toFloat(), 1f)
            setText(initialBody?.takeIf { it.isNotBlank() } ?: app.state.draft(address))
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) {
                    sendButton.animate().cancel()
                    val has = !e.isNullOrBlank()
                    sendButton.isEnabled = has
                    if (has) {
                        val entering = sendButton.visibility != View.VISIBLE
                        sendButton.visibility = View.VISIBLE
                        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                            if (entering) {
                                sendButton.alpha = 0f
                                sendButton.scaleX = 0.96f
                                sendButton.scaleY = 0.96f
                            }
                            sendButton.animate()
                                .alpha(1f).scaleX(1f).scaleY(1f)
                                .setDuration(Coui.FADE_MS)
                                .setInterpolator(Coui.EASE_DECELERATE)
                                .start()
                        } else {
                            sendButton.alpha = 1f
                            sendButton.scaleX = 1f
                            sendButton.scaleY = 1f
                        }
                    } else {
                        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                            sendButton.animate()
                                .alpha(0f).scaleX(0.96f).scaleY(0.96f)
                                .setDuration(Coui.FADE_MS)
                                .setInterpolator(Coui.EASE_DECELERATE)
                                .withEndAction { if (input.text.isNullOrBlank()) sendButton.visibility = View.INVISIBLE }
                                .start()
                        } else {
                            sendButton.alpha = 0f
                            sendButton.scaleX = 0.96f
                            sendButton.scaleY = 0.96f
                            sendButton.visibility = View.INVISIBLE
                        }
                    }
                }
            })
        }
        val inputGlassWrap = android.widget.FrameLayout(this).apply {
            // Messages uses an 8dp ordinary shadow (#8a000000), not a generic 10dp elevation.
            elevation = dp(8).toFloat()
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, compRadius)
                }
            }
        }
        val cBlur = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.FIT_XY
            setBackgroundColor(compMat.over(col(R.color.background)))
            compMat.buildRenderEffect(resources.displayMetrics.density, snapshotScale = 0.4f)?.let { setRenderEffect(it) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        composerBlurView = cBlur
        inputGlassWrap.addView(cBlur, android.widget.FrameLayout.LayoutParams(-1, -1))
        val inputWrap = android.widget.FrameLayout(this).apply {
            minimumHeight = dp(44)
            background = CouiRimDrawable(
                rimColor = context.getColor(R.color.mask_white),
                cornerRadiiPx = floatArrayOf(compRadius, compRadius, compRadius, compRadius, compRadius, compRadius, compRadius, compRadius),
                // mms_compose_input_bar_bg: ?couiColorBar (#fafafa/#1e1e1e), alpha 250.
                fillColor = if (dark) 0xFA1E1E1E.toInt() else 0xFAFAFAFA.toInt(),
                topStrength = if (dark) 0.14f else 0.30f,
                bottomStrength = if (dark) 0.18f else 0.34f,
                rimReachPx = dp(12).toFloat(),
                layerStepPx = dp(1).toFloat(),
                hairlineStrokePx = resources.displayMetrics.density * 0.65f,
                hairlineColors = if (dark) intArrayOf(0x30FFFFFF, 0x0FFFFFFF, 0x0FFFFFFF, 0x26FFFFFF)
                    else intArrayOf(0x66FFFFFF, 0x10000000, 0x10000000, 0x24000000),
            )
        }
        inputWrap.addView(input, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))
        inputGlassWrap.addView(inputWrap, android.widget.FrameLayout.LayoutParams(-1, -2))
        bar.addView(inputGlassWrap, LinearLayout.LayoutParams(0, -2, 1f))
        sendButton = ButtonFrame(this).apply {
            background = pressable(col(R.color.accent), R.color.on_accent, oval = true)
            addView(android.widget.ImageView(context).apply { setImageDrawable(icon(R.drawable.ic_send_up, R.color.on_accent, 26)) },
                android.widget.FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
            contentDescription = getString(R.string.send)
            isClickable = true; isFocusable = true
            isEnabled = input.text.isNotBlank()
            visibility = if (isEnabled) View.VISIBLE else View.INVISIBLE
            setOnClickListener { send() }
            setOnLongClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); scheduleNew(); true }
        }
        bar.addView(sendButton, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(8) })
        composerWrap.addView(bar, android.widget.FrameLayout.LayoutParams(-1, -2))
        root.addView(composerWrap, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        fitSystemBars(root)
        headerStack.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            list.setPadding(0, if (headerStack.height > 0) headerStack.height else dp(76), 0, list.paddingBottom)
            scheduleThreadBlur()
        }
        composerWrap.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            list.setPadding(0, list.paddingTop, 0, if (composerWrap.height > 0) composerWrap.height else dp(86))
            scheduleThreadBlur()
        }
    }

    override fun onResume() {
        super.onResume()
        app.addListener(listener)
        app.appVisible = true
        render()
    }

    override fun onPause() {
        app.state.setDraft(input.text.toString(), address)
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

    override fun onDestroy() { if (app.state.onThreadMoved != null) app.state.onThreadMoved = null; super.onDestroy() }

    private fun render() {
        val s = app.state
        s.openThread = thread
        title.text = app.displayName(address)
        subtitle.visibility = if (app.state.name(address) != null) View.VISIBLE else View.GONE
        subtitle.text = app.format(address)
        val sims = s.sims
        // A text from the other side on another SIM moves the conversation, so the reply goes out on it (TextSim);
        // a SIM picked with the button is the conversation's until then.
        sub = s.preferredSim(address, app.textSim)
        simButton.visibility = if (sims.size > 1) View.VISIBLE else View.GONE
        simButton.text = sims.firstOrNull { it.sub == sub }?.let { it.name.ifEmpty { getString(R.string.sim_n, it.slot + 1) } } ?: getString(R.string.sim)
        val msgs = if (thread == Long.MIN_VALUE) emptyList() else s.messages(thread)
        // Read before marking it read: once, when the texts are first there.
        val first = !unreadChecked && msgs.isNotEmpty()
        if (first) { unreadFrom = ThreadLayout.firstUnread(msgs, s.readUpTo[thread] ?: 0); unreadChecked = true }
        s.markRead(thread)
        showSim = s.sims.size > 1 && msgs.mapTo(HashSet()) { it.sub }.size > 1
        val items = ThreadLayout.build(msgs, ::dayStart, unreadFrom).also { items = it }
        val atEnd = list.count == 0 || list.lastVisiblePosition >= list.count - 2
        // Where the reader is, kept when the rows are rebuilt (a new adapter starts at the end of a bottom-stacked list).
        val keepAt = list.firstVisiblePosition
        val keepTop = list.getChildAt(0)?.top ?: 0
        // The texts waiting to be sent by the Android phone come last, as dashed bubbles.
        val waiting = s.scheduledFor(address)
        val rows: List<Any> = items + waiting
        list.adapter = Rows(rows) { item ->
            when (item) {
                is ThreadLayout.Item.Day -> dayHeading(dayName(item.day))
                ThreadLayout.Item.Unread -> unreadLine()
                is ThreadLayout.Item.Msg -> bubble(item)
                is ScheduledText -> scheduledBubble(item)
                else -> View(this)
            }
        }
        // Texts deleted meanwhile are no longer selected.
        picked?.retainAll(msgs.mapTo(HashSet()) { it.id })
        selectionBar(msgs)
        val unreadAt = items.indexOf(ThreadLayout.Item.Unread)
        // Opened with unread texts: at the line (the older ones above it); else, and as new texts come, at the end.
        val focusAt = focus?.let { f -> items.indexOfFirst { it is ThreadLayout.Item.Msg && it.sms.id == f } } ?: -1
        val explicitFocus = focusAt >= 0
        if (first && explicitFocus) {
            list.setSelectionFromTop(focusAt, resources.displayMetrics.heightPixels / 4)
            // Lit for a moment, then as the others.
            list.postDelayed({ focus = null; render() }, 3000L)
        } else if (first && unreadAt >= 0) list.setSelectionFromTop(unreadAt, dp(8))
        else if (atEnd || toEnd || explicitFocus) {
            // After the rows are laid out, so the newest text (and the space under it) is fully in view.
            list.setSelection(rows.size - 1)
            list.post { list.setSelection(list.count - 1) }
        } else list.setSelectionFromTop(keepAt, keepTop)
        toEnd = false
        list.post { updatePinned(); scheduleThreadBlur() }
    }

    private fun scheduleThreadBlur() {
        if (threadBlurScheduled) return
        val now = android.os.SystemClock.uptimeMillis()
        val elapsed = now - lastThreadBlurAt
        threadBlurScheduled = true
        if (elapsed < 40L) {
            // Coalesce bursts into one trailing capture so the last scroll/layout frame is not dropped.
            list.postDelayed({
                threadBlurScheduled = false
                lastThreadBlurAt = android.os.SystemClock.uptimeMillis()
                captureThreadBlur()
            }, 40L - elapsed)
            return
        }
        list.post {
            threadBlurScheduled = false
            lastThreadBlurAt = android.os.SystemClock.uptimeMillis()
            captureThreadBlur()
        }
    }

    private fun captureThreadBlur() {
        if (list.width <= 0 || list.height <= 0) return
        val bg = col(R.color.background)
        headerBlurView?.let { hv ->
            if (hv.width > 0 && hv.height > 0) {
                val next = captureGlassSlice(list, hv, hv, bg, scale = 0.3f, reuse = headerBlurBmpBack)
                headerBlurBmpBack = headerBlurBmp
                headerBlurBmp = next
            }
        }
        composerBlurView?.let { cv ->
            if (cv.width > 0 && cv.height > 0) {
                val next = captureGlassSlice(list, cv, cv, bg, scale = 0.4f, reuse = composerBlurBmpBack)
                composerBlurBmpBack = composerBlurBmp
                composerBlurBmp = next
            }
        }
    }

    /** Plain centered timestamp heading matching ColorOS 17 Messages (img 5). */
    private fun dayChip(t: String) = label(t, R.color.muted, 12f).apply {
        gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER; maxLines = 1
        setPadding(dp(8), dp(4), dp(8), dp(4))
    }

    /** A day's heading: plain centered timestamp without boxed chip or lines (img 5). */
    private fun dayHeading(t: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER
        setPadding(dp(16), dp(HEADING_TOP), dp(16), dp(6))
        addView(dayChip(t), LinearLayout.LayoutParams(-2, -2))
    }

    /**
     * The day pinned at the top: shown only while the heading of the day at the top of the list is out of sight
     * (scrolled away above), and hidden as the next day's heading comes up under it, so two never overlap.
     */
    private fun updatePinned() {
        val first = list.firstVisiblePosition
        val top = list.getChildAt(0)
        // The heading's chip (below the row's top padding) still below the pinned day's place: no pinned day yet. It takes
        // over when the chip reaches that place, right over it, so the heading looks as if it sticks to the top.
        val headingInSight = items.getOrNull(first) is ThreadLayout.Item.Day && (top?.top ?: 0) + dp(HEADING_TOP) >= dp(PIN_TOP)
        val next = list.getChildAt(1)
        val nextHeadingClose = items.getOrNull(first + 1) is ThreadLayout.Item.Day && next != null && next.top < pinned.height + dp(PIN_TOP + 8)
        val day = ThreadLayout.dayAt(items, first)
        if (top == null || day == null || headingInSight || nextHeadingClose) { pinned.visibility = View.GONE; return }
        pinned.text = dayName(day)
        pinned.visibility = View.VISIBLE
    }

    /** The line above the texts that were unread when the conversation opened. */
    private fun unreadLine(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(6))
        fun rule() = View(context).apply { setBackgroundColor(col(R.color.muted)); alpha = 0.4f }
        addView(rule(), LinearLayout.LayoutParams(0, dp(1), 1f))
        addView(label(getString(R.string.unread_messages), R.color.accent, 13f, bold = true).apply {
            setPadding(dp(12), 0, dp(12), 0)
            setCompoundDrawablesRelative(icon(R.drawable.ic_chat, R.color.accent, 16), null, null, null); compoundDrawablePadding = dp(6)
        })
        addView(rule(), LinearLayout.LayoutParams(0, dp(1), 1f))
    }

    /**
     * A text's bubble, and beside it (towards the middle, at its bottom) the time, the SIM on a dual-SIM phone and
     * "Sending" / "Not delivered"; a run of texts in one minute shows the time once, on the last.
     */
    private fun bubble(item: ThreadLayout.Item.Msg): View {
        val m = item.sms
        val mine = ThreadLayout.mine(m)
        val age = System.currentTimeMillis() - m.date
        val animateIncoming = !mine && m.box == 1 && age >= 0L && age <= 500L && animatedIncoming.add(m.id)
        val picking = picked != null
        val isPicked = picked?.contains(m.id) == true
        val starred = app.state.isStarred(m.id)
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false
            gravity = (if (mine && !picking) Gravity.END else Gravity.START) or Gravity.BOTTOM
            setPadding(dp(12), dp(if (item.startsRun) 8 else 2), dp(12), dp(2))
            // Selected: the whole row tinted, as Telegram does.
            if (isPicked) setBackgroundColor(android.content.res.ColorStateList.valueOf(col(R.color.accent)).withAlpha(0x26).defaultColor)
            else if (m.id == focus) setBackgroundColor(android.content.res.ColorStateList.valueOf(col(R.color.warn)).withAlpha(0x2E).defaultColor)
            setOnLongClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); onLong(m); true }
            setOnClickListener { if (picked != null) toggle(m.id) }
        }
        if (picking) {
            // A ring at the start of each row, filled with a check mark when selected; own texts pushed to the end.
            wrap.addView(android.widget.ImageView(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL
                    if (isPicked) setColor(col(R.color.accent)) else setStroke(dp(2), col(R.color.muted)) }
                if (isPicked) setImageDrawable(icon(R.drawable.ic_check, R.color.on_accent, 16))
                scaleType = android.widget.ImageView.ScaleType.CENTER
            }, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(10); bottomMargin = dp(8) })
            if (mine) wrap.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        }
        val r = dp(20).toFloat(); val s = dp(6).toFloat()
        // The corner on the sender's side is tighter where the next bubble of the run follows (as phones draw runs).
        val tail = if (item.showTime) r else s
        val radii = if (mine) floatArrayOf(r, r, r, r, tail, tail, r, r) else floatArrayOf(r, r, r, r, r, r, tail, tail)
        val body = SnapBubbleTextView(this, dp(Coui.BUBBLE_SNAP_DP)).apply {
            textSize = 16f
            setTextColor(col(BubbleColors.text(mine)))
            gravity = Gravity.CENTER_VERTICAL
            ellipsize = android.text.TextUtils.TruncateAt.END
            maxHeight = dp(Coui.BUBBLE_MAX_HEIGHT_DP)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setPadding(dp(Coui.BUBBLE_PAD_H_DP), dp(Coui.BUBBLE_PAD_V_DP), dp(Coui.BUBBLE_PAD_H_DP), dp(Coui.BUBBLE_PAD_V_DP))
            background = GradientDrawable().apply {
                cornerRadii = radii
                setColor(col(if (mine) R.color.bubble_out else R.color.bubble_in))
            }
            // Links, e-mail addresses and phone numbers, except "numbers" that are dates, versions or amounts.
            text = android.text.SpannableString(m.body).also { sp ->
                Linkify.addLinks(sp, Linkify.WEB_URLS or Linkify.PHONE_NUMBERS or Linkify.EMAIL_ADDRESSES)
                for (link in sp.getSpans(0, sp.length, android.text.style.URLSpan::class.java)) {
                    if (link.url.startsWith("tel:") && NumberShape.isNotAPhoneNumber(sp.substring(sp.getSpanStart(link), sp.getSpanEnd(link)))) sp.removeSpan(link)
                }
            }
            // Links in the bubble's own text colour on our teal bubbles: in the accent colour they were invisible there, so a
            // text that was only a number showed as an empty bubble (issue #34). The iPhone tints them the same way.
            setLinkTextColor(col(BubbleColors.link(mine)))
            // Links open with a tap, except while selecting (a tap then selects the text).
            if (!picking) movementMethod = android.text.method.LinkMovementMethod.getInstance()
            setOnLongClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); onLong(m); true }
            setOnClickListener { if (picked != null) toggle(m.id) }
            // Each line takes the direction of its first letter (Persian: right to left, on the right; English: left to
            // right, on the left); a line with no letters follows the phone's language.
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            textAlignment = View.TEXT_ALIGNMENT_TEXT_START
            maxWidth = (resources.displayMetrics.widthPixels * 0.72).toInt()
        }
        val state = when (m.box) { 4, 6 -> getString(R.string.sending); 5 -> getString(R.string.not_delivered); else -> null }
        // A text sent from here: Sent (the network took it), then Delivered (the recipient's phone confirmed it).
        val delivery = if (mine && m.box == 2) app.state.deliveryOf(m.id) else null
        val side = if (!item.showTime && state == null && !starred && delivery == null) null else LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = if (mine) Gravity.END else Gravity.START
            setPaddingRelative(dp(if (mine) 0 else 8), 0, dp(if (mine) 8 else 0), dp(2))   // relative: the gap faces the bubble in Persian too
            // Its own width too: matching the column, a SIM name wider than a short (Persian) time was cut to "S".
            if (showSim) app.state.simName(m.sub)?.let { addView(label(it, R.color.muted, 10f).apply { setPadding(0, 0, 0, 0); maxLines = 1 }, LinearLayout.LayoutParams(-2, -2)) }
            if (starred) addView(android.widget.ImageView(context).apply { setImageDrawable(icon(R.drawable.ic_star, R.color.warn, 14))
                contentDescription = getString(R.string.starred) }, LinearLayout.LayoutParams(dp(14), dp(14)).apply { bottomMargin = dp(2) })
            // Each line its own width (the column is as wide as its widest; a star alone made the time cut off).
            if (item.showTime || state != null || delivery != null) addView(label(android.text.format.DateUtils.formatDateTime(context, m.date, android.text.format.DateUtils.FORMAT_SHOW_TIME), R.color.muted, 11f).apply {
                setPadding(0, 0, 0, 0); textDirection = View.TEXT_DIRECTION_LTR }, LinearLayout.LayoutParams(-2, -2))
            state?.let { addView(label(it, if (m.box == 5) R.color.bad else R.color.muted, 11f).apply { setPadding(0, 0, 0, 0) }, LinearLayout.LayoutParams(-2, -2)) }
            delivery?.let { d -> addView(label(getString(if (d == "delivered") R.string.sms_delivered else R.string.sms_sent),
                if (d == "delivered") R.color.accent else R.color.muted, 11f, bold = d == "delivered").apply { setPadding(0, 0, 0, 0) },
                LinearLayout.LayoutParams(-2, -2)) }
        }
        if (mine) side?.let { wrap.addView(it) }
        wrap.addView(body, LinearLayout.LayoutParams(-2, -2))
        if (!mine) side?.let { wrap.addView(it) }
        if (animateIncoming) {
            // Fade the row while the bubble grows from its outer bottom edge; metadata keeps its own fade.
            wrap.alpha = 0f
            wrap.post {
                wrap.alpha = 1f
                body.pivotX = if (mine) body.width.toFloat() else 0f
                body.pivotY = body.height.toFloat()
                if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                    body.alpha = 0f
                    body.scaleX = 0.96f
                    body.scaleY = 0.96f
                    body.animate()
                        .alpha(1f).scaleX(1f).scaleY(1f)
                        .setDuration(Coui.FADE_MS)
                        .setInterpolator(Coui.EASE_DECELERATE)
                        .start()
                    side?.startAnimation(android.view.animation.AnimationUtils.loadAnimation(this@ThreadActivity, R.anim.coui_metadata_show))
                } else {
                    body.alpha = 1f
                    body.scaleX = 1f
                    body.scaleY = 1f
                    side?.alpha = 1f
                }
            }
        }
        val code = if (picking) null else m.verificationCode()
        if (code == null) return wrap
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(wrap, LinearLayout.LayoutParams(-1, -2))
            addView(button(getString(R.string.copy_code), Look.TEXT, iconId = R.drawable.ic_copy) {
                copyText(code, sensitive = true)
            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) })
        }
    }

    /**
     * A long press: starts selecting with this text; on the only selected text, picks part of its text (as Telegram
     * does: holding the selected message again goes into its text); else adds or removes it.
     */
    private fun onLong(m: Sms) {
        val set = picked
        when {
            set == null -> { picked = linkedSetOf(m.id); render() }
            set.size == 1 && m.id in set -> selectText(m)
            else -> toggle(m.id)
        }
    }

    private fun toggle(id: Long) {
        val set = picked ?: return
        if (!set.remove(id)) set += id
        list.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        render()
    }

    private fun stopPicking() { picked = null; render() }

    /**
     * While selecting, the header gives way to: ✕, how many, and actions for the selected texts: Select text (one),
     * Send again (one that was not delivered), Star / Unstar, Copy (together, oldest first), Delete (asks first).
     */
    private fun selectionBar(msgs: List<Sms>) {
        val set = picked
        watchBack(set != null)
        header.visibility = if (set == null) View.VISIBLE else View.GONE
        selBar.visibility = if (set == null) View.GONE else View.VISIBLE
        selBar.removeAllViews()
        if (set == null) return
        val s = app.state
        val sel = msgs.filter { it.id in set }
        val one = sel.singleOrNull()
        val allStarred = sel.isNotEmpty() && sel.all { s.isStarred(it.id) }
        selBar.addView(iconButton(R.drawable.ic_close, getString(R.string.done_selecting)) { stopPicking() })
        selBar.addView(label(set.size.toString(), size = 19f, bold = true).apply {
            maxLines = 1; contentDescription = getString(R.string.recents_selected, set.size); setPadding(dp(6), 0, 0, 0) }.weight())
        fun act(iconId: Int, name: String, colorId: Int = R.color.text, onClick: () -> Unit) =
            selBar.addView(iconButton(iconId, name, colorId, onClick = onClick).apply { isEnabled = sel.isNotEmpty(); alpha = if (sel.isEmpty()) 0.38f else 1f })
        one?.let { m -> act(R.drawable.ic_text_fields, getString(R.string.select_text)) { selectText(m) } }
        one?.takeIf { it.box == 5 }?.let { m -> act(R.drawable.ic_send, getString(R.string.send_again)) {
            s.deleteMessages(listOf(m.id)); s.sendSms(address, m.body, sub); stopPicking() } }
        act(if (allStarred) R.drawable.ic_star else R.drawable.ic_star_border, getString(if (allStarred) R.string.unstar else R.string.star),
            if (allStarred) R.color.warn else R.color.text) { s.setStarred(sel.map { it.id }, !allStarred); stopPicking() }
        act(R.drawable.ic_copy, getString(R.string.copy)) { copyText(sel.joinToString("\n\n") { it.body }); stopPicking() }
        act(R.drawable.ic_delete, getString(R.string.delete), R.color.bad) {
            CouiAlertDialogBuilder(this).setMessage(getString(R.string.delete_texts_confirm, sel.size))
                .setPositiveButton(R.string.delete) { _, _ -> s.deleteMessages(sel.map { it.id }); stopPicking() }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
    }

    /** Part of a text: the text, selectable (hold a word, drag the handles, Copy), or Copy all. */
    private fun selectText(m: Sms) {
        val tv = label(m.body, size = 17f).apply {
            setTextIsSelectable(true); setPadding(dp(24), dp(8), dp(24), dp(8))
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG; textAlignment = View.TEXT_ALIGNMENT_TEXT_START
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(getString(R.string.select_text_hint), R.color.muted, 13f).apply { setPadding(dp(24), dp(4), dp(24), dp(4)) })
            addView(android.widget.ScrollView(context).apply { addView(tv) })
        }
        CouiAlertDialogBuilder(this).setTitle(R.string.select_text).setView(box)
            .setPositiveButton(R.string.copy_all) { _, _ -> copyText(m.body); stopPicking() }
            .setNegativeButton(R.string.done_selecting, null).show()
    }

    /** Back ends selecting (Android 13+ through the back dispatcher: an app targeting Android 16 gets no onBackPressed). */
    private fun watchBack(on: Boolean) {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val d = onBackInvokedDispatcher
        if (on && backCb == null) {
            val cb = android.window.OnBackInvokedCallback { stopPicking() }
            d.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb); backCb = cb
        } else if (!on) (backCb as? android.window.OnBackInvokedCallback)?.let { d.unregisterOnBackInvokedCallback(it); backCb = null }
    }

    @Deprecated("Android 12 and older; newer ones use watchBack()")
    override fun onBackPressed() {
        if (picked != null) stopPicking() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun pickSim() {
        val sims = app.state.sims
        CouiAlertDialogBuilder(this).setItems(sims.map { it.name.ifEmpty { getString(R.string.sim_n, it.slot + 1) } }.toTypedArray()) { _, w ->
            sub = sims[w].sub; app.state.setPreferredSim(sub, address); render()
        }.show()
    }

    /** Hold Send: the typed text, scheduled. */
    private fun scheduleNew() {
        val text = input.text.toString()
        if (text.isBlank()) { android.widget.Toast.makeText(this, R.string.schedule_type_first, android.widget.Toast.LENGTH_SHORT).show(); return }
        if (!app.state.canSchedule) { android.widget.Toast.makeText(this, R.string.schedule_unavailable, android.widget.Toast.LENGTH_LONG).show(); return }
        scheduleSheet(null, sub) { at -> if (app.state.schedule(address, text, at, sub)) { input.setText(""); render() } }
    }

    /** A text the Android phone will send: dashed, on our side, with when (or why it failed); a tap offers what to do. */
    private fun scheduledBubble(t: ScheduledText): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.END
            setPadding(dp(12), dp(8), dp(12), dp(4))
        }
        val failed = t.err != null
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(2), col(if (failed) R.color.bad else R.color.accent), dp(6).toFloat(), dp(4).toFloat())
            }
            addView(label(t.body, R.color.text, 16f).apply { setPadding(0, 0, 0, dp(4))
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG; textAlignment = View.TEXT_ALIGNMENT_TEXT_START
                maxWidth = (resources.displayMetrics.widthPixels * 0.68).toInt() })
            addView(label(if (failed) getString(R.string.scheduled_failed, scheduleTime(t.at)) else getString(R.string.scheduled_at, scheduleTime(t.at)),
                if (failed) R.color.bad else R.color.accent, 12f, bold = true).apply {
                setPadding(0, 0, 0, 0)
                setCompoundDrawablesRelative(icon(R.drawable.ic_schedule, if (failed) R.color.bad else R.color.accent, 14), null, null, null)
                compoundDrawablePadding = dp(4) })
            isClickable = true; isFocusable = true
            foreground = android.graphics.drawable.RippleDrawable(rippleColor(R.color.accent), null, GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(col(R.color.text)) })
            setOnClickListener { scheduledMenu(t) { render() } }
            contentDescription = getString(R.string.scheduled_at, scheduleTime(t.at)) + ", " + t.body
        }
        wrap.addView(box, LinearLayout.LayoutParams(-2, -2))
        return wrap
    }

    private fun send() {
        val text = input.text.toString()
        if (text.isBlank()) return
        app.state.sendSms(address, text, sub)
        toEnd = true   // what you send is always shown, also when you had scrolled up to read
        if (thread == Long.MIN_VALUE) thread = app.state.threadFor(address) ?: thread
        input.setText("")
        render()
    }

    private fun menu(anchor: View = moreButton) {
        val s = app.state
        val muted = thread != Long.MIN_VALUE && s.isMuted(thread); val blocked = s.isBlocked(address)
        val items: List<Pair<String, () -> Unit>> = listOf(
            getString(if (muted) R.string.unmute else R.string.mute) to {
                if (thread != Long.MIN_VALUE) s.setMuted(thread, !muted)
            },
            getString(if (blocked) R.string.unblock else R.string.block) to {
                s.setBlocked(address, !blocked)
            },
            getString(R.string.delete_conversation) to {
                CouiAlertDialogBuilder(this).setMessage(R.string.delete_conversation_confirm)
                    .setPositiveButton(R.string.delete) { _, _ -> if (thread != Long.MIN_VALUE) s.deleteConversation(thread); finish() }
                    .setNegativeButton(android.R.string.cancel, null).show()
            },
        )
        couiPopupMenu(anchor, items)
    }

    companion object { private const val PIN_TOP = 64; private const val HEADING_TOP = 18; const val EXTRA_ADDRESS = "address"; const val EXTRA_THREAD = "thread"; const val EXTRA_FOCUS = "focus" }
}

/** Colours of a text bubble: ours on the accent colour, theirs on a card (the iPhone's MessagesViews does the same). */
internal object BubbleColors {
    fun text(mine: Boolean) = if (mine) android.R.color.white else R.color.text
    /** Links take the text colour on our outgoing bubbles (the accent there would hide them), the accent on theirs. */
    fun link(mine: Boolean) = if (mine) text(true) else R.color.accent
}

/** Exact Messages bubble width snapping formula (style.md §8.5 / §12.5, conversation_bubble_width_snap=10dp). */
internal fun snapBubbleWidth(contentWidth: Int, available: Int, snapPx: Int): Int {
    if (available <= 0) return contentWidth.coerceAtLeast(0)
    if (snapPx <= 0) return contentWidth.coerceIn(0, available)
    val rounded = ((contentWidth.coerceAtLeast(0) + snapPx - 1) / snapPx) * snapPx
    return minOf(available, rounded)
}

/** TextView implementing ColorOS 17 Messages' 10dp bubble content-width snap (MessageBubbleBackground.onMeasure). */
private class SnapBubbleTextView(context: android.content.Context, private val snapPx: Int) : android.widget.TextView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (View.MeasureSpec.getMode(widthMeasureSpec) != View.MeasureSpec.AT_MOST) return
        val padH = paddingLeft + paddingRight
        val available = View.MeasureSpec.getSize(widthMeasureSpec) - padH
        val target = snapBubbleWidth(measuredWidth - padH, available, snapPx) + padH
        if (target != measuredWidth && target <= View.MeasureSpec.getSize(widthMeasureSpec)) {
            super.onMeasure(View.MeasureSpec.makeMeasureSpec(target, View.MeasureSpec.EXACTLY), heightMeasureSpec)
        }
    }
}
