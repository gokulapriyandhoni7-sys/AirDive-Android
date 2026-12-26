package com.airdive.android.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.airdive.android.R
import com.airdive.android.accessibility.AirDiveAccessibilityService
import com.airdive.android.model.InteractionMode
import com.airdive.android.model.SafetyPrompt
import com.airdive.android.model.SessionPhase
import kotlin.math.abs

interface HudCallbacks {
    fun onSubmitPrompt(text: String)
    fun onToggleMic()
    fun onStopOrStart()
    fun onTogglePause()
    fun onToggleMode()
    fun onTestInk()
    fun onClearInk()
    fun onOpenMainApp()
    fun onDismissHud()
    fun onConfirmSafety(allow: Boolean)
    fun onPositionChanged(x: Int, y: Int)
}

class HudOverlayController(
    private val context: Context,
    private val callbacks: HudCallbacks
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density

    private var windowManager: WindowManager? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var rootContainer: LinearLayout? = null

    private var isAttached = false
    private var isExpanded = false
    private var isFocusableForIme = false

    // UI references
    private lateinit var pillRow: LinearLayout
    private lateinit var statusDot: View
    private lateinit var statusLabel: TextView
    private lateinit var levelBar1: View
    private lateinit var levelBar2: View
    private lateinit var levelBar3: View
    private lateinit var micButton: TextView
    private lateinit var playStopButton: TextView
    private lateinit var expandButton: TextView

    private lateinit var expandedPanel: LinearLayout
    private lateinit var promptInput: EditText
    private lateinit var sendButton: TextView
    private lateinit var replyPreview: TextView
    private lateinit var modeChip: TextView
    private lateinit var pauseChip: TextView

    private lateinit var safetyCard: LinearLayout
    private lateinit var safetyTitle: TextView
    private lateinit var safetyDesc: TextView

    private var currentPhase = SessionPhase.IDLE
    private var isMicOn = false
    private var currentMode = InteractionMode.ACT

    fun isShowing(): Boolean = isAttached

    @SuppressLint("ClickableViewAccessibility")
    fun show(initialX: Int, initialY: Int): Boolean {
        if (isAttached) return true

        val accessService = AirDiveAccessibilityService.instance
        val useAppOverlay = Settings.canDrawOverlays(context)
        val windowType = when {
            useAppOverlay -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            accessService != null -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else -> return false
        }

        val hostContext: Context = if (windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY && accessService != null) {
            accessService
        } else {
            context
        }

        val wm = hostContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val root = buildHudView(hostContext)

        val displayW = wm.currentWindowMetrics.bounds.width()
        val startX = if (initialX >= 0) initialX else (displayW / 2 - dp(156)).coerceAtLeast(dp(12))
        val startY = initialY.coerceAtLeast(dp(24))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            baseWindowFlags(),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        root.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE && isFocusableForIme) {
                setImeFocus(false)
            }
            false
        }

        return runCatching {
            wm.addView(root, params)
            windowManager = wm
            layoutParams = params
            rootContainer = root
            isAttached = true
            refreshUiState()
            true
        }.getOrElse {
            false
        }
    }

    fun hide() {
        if (!isAttached) return
        setImeFocus(false)
        runCatching {
            rootContainer?.let { windowManager?.removeViewImmediate(it) }
        }
        rootContainer = null
        layoutParams = null
        windowManager = null
        isAttached = false
    }

    fun updateState(
        phase: SessionPhase,
        micActive: Boolean,
        mode: InteractionMode,
        lastReply: String,
        safetyPrompt: SafetyPrompt?
    ) {
        mainHandler.post {
            currentPhase = phase
            isMicOn = micActive
            currentMode = mode
            if (!isAttached) return@post

            refreshUiState()
            if (lastReply.isNotBlank()) {
                replyPreview.visibility = View.VISIBLE
                replyPreview.text = lastReply
            } else {
                replyPreview.visibility = View.GONE
            }

            if (safetyPrompt != null) {
                safetyCard.visibility = View.VISIBLE
                safetyTitle.text = safetyPrompt.title
                safetyDesc.text = safetyPrompt.description
            } else {
                safetyCard.visibility = View.GONE
            }
        }
    }

    fun updateMicLevel(rmsNormalized: Float) {
        mainHandler.post {
            if (!isAttached) return@post
            val level = rmsNormalized.coerceIn(0f, 1f)
            setBarHeight(levelBar1, 6 + (10 * level).toInt())
            setBarHeight(levelBar2, 8 + (14 * (level * 1.15f).coerceAtMost(1f)).toInt())
            setBarHeight(levelBar3, 5 + (9 * level).toInt())
        }
    }

    private fun refreshUiState() {
        if (!isAttached) return

        val dotColor = when (currentPhase) {
            SessionPhase.IDLE -> "#64748B"
            SessionPhase.LISTENING -> "#34D399"
            SessionPhase.OBSERVING, SessionPhase.THINKING -> "#38BDF8"
            SessionPhase.ACTING -> "#22D3EE"
            SessionPhase.WAITING_CONFIRMATION, SessionPhase.PAUSED_BY_USER -> "#F59E0B"
            SessionPhase.ERROR -> "#FB7185"
        }
        (statusDot.background as? GradientDrawable)?.setColor(Color.parseColor(dotColor))
        statusLabel.text = currentPhase.label

        val activeSession = currentPhase != SessionPhase.IDLE && currentPhase != SessionPhase.ERROR
        micButton.text = if (isMicOn) "MIC ON" else "MIC"
        micButton.setTextColor(Color.parseColor(if (isMicOn) "#082F49" else "#E2E8F0"))
        (micButton.background as? GradientDrawable)?.setColor(
            Color.parseColor(if (isMicOn) "#34D399" else "#1E293B")
        )

        val barsVis = if (isMicOn) View.VISIBLE else View.GONE
        levelBar1.visibility = barsVis
        levelBar2.visibility = barsVis
        levelBar3.visibility = barsVis

        playStopButton.text = if (activeSession) "STOP" else "ASK"
        playStopButton.setTextColor(Color.parseColor(if (activeSession) "#FFFFFF" else "#082F49"))
        (playStopButton.background as? GradientDrawable)?.setColor(
            Color.parseColor(if (activeSession) "#EF4444" else "#38BDF8")
        )

        modeChip.text = if (currentMode == InteractionMode.ACT) "Mode: Act" else "Mode: Guide"
        pauseChip.text = if (currentPhase == SessionPhase.PAUSED_BY_USER) "Resume" else "Pause"

        expandedPanel.visibility = if (isExpanded) View.VISIBLE else View.GONE
        expandButton.text = if (isExpanded) "▴" else "▾"
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildHudView(ctx: Context): LinearLayout {
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable("#EA0B1220", "#4738BDF8", 22, 1.2f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            elevation = 14f * density
        }

        // Top collapsed capsule row
        pillRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val dragHandle = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(8), dp(4))
        }

        val icon = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_airdive_mark)
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                marginEnd = dp(6)
            }
        }

        statusDot = View(ctx).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#64748B"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                marginEnd = dp(6)
            }
        }

        statusLabel = TextView(ctx).apply {
            text = "Ready"
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6)
            }
        }

        dragHandle.addView(icon)
        dragHandle.addView(statusDot)
        dragHandle.addView(statusLabel)

        // Dragging support on the handle
        var initialTouchX = 0f
        var initialTouchY = 0f
        var initialParamX = 0
        var initialParamY = 0
        var moved = false
        dragHandle.setOnTouchListener { _, event ->
            val params = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    initialParamX = params.x
                    initialParamY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 4 || abs(dy) > 4) moved = true
                    params.x = (initialParamX + dx).coerceAtLeast(0)
                    params.y = (initialParamY + dy).coerceAtLeast(0)
                    runCatching { windowManager?.updateViewLayout(container, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        callbacks.onPositionChanged(params.x, params.y)
                    } else {
                        toggleExpand()
                    }
                    true
                }
                else -> false
            }
        }

        // Audio level mini bars
        val barsContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(4), 0)
        }
        levelBar1 = makeLevelBar(ctx)
        levelBar2 = makeLevelBar(ctx)
        levelBar3 = makeLevelBar(ctx)
        barsContainer.addView(levelBar1)
        barsContainer.addView(levelBar2)
        barsContainer.addView(levelBar3)

        micButton = makePillChip(ctx, "MIC", "#1E293B", "#E2E8F0") {
            callbacks.onToggleMic()
        }

        playStopButton = makePillChip(ctx, "ASK", "#38BDF8", "#082F49") {
            if (currentPhase == SessionPhase.IDLE || currentPhase == SessionPhase.ERROR) {
                if (!isExpanded) {
                    toggleExpand()
                }
                focusPromptInput()
            } else {
                callbacks.onStopOrStart()
            }
        }

        expandButton = TextView(ctx).apply {
            text = "▾"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 15f
            setPadding(dp(8), dp(4), dp(6), dp(4))
            setOnClickListener { toggleExpand() }
        }

        pillRow.addView(dragHandle)
        pillRow.addView(barsContainer)
        pillRow.addView(micButton)
        pillRow.addView(playStopButton)
        pillRow.addView(expandButton)
        container.addView(pillRow)

        // Safety confirmation banner
        safetyCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = roundedDrawable("#2B1C06", "#F59E0B", 14, 1f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        safetyTitle = TextView(ctx).apply {
            setTextColor(Color.parseColor("#FDE68A"))
            textSize = 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        safetyDesc = TextView(ctx).apply {
            setTextColor(Color.parseColor("#FEF3C7"))
            textSize = 11.5f
            setPadding(0, dp(3), 0, dp(6))
        }
        val safetyActions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val denyBtn = makeActionChip(ctx, "Deny", "#7F1D1D", "#FECACA") {
            callbacks.onConfirmSafety(false)
        }
        val allowBtn = makeActionChip(ctx, "Allow", "#065F46", "#A7F3D0") {
            callbacks.onConfirmSafety(true)
        }
        safetyActions.addView(denyBtn)
        safetyActions.addView(allowBtn)
        safetyCard.addView(safetyTitle)
        safetyCard.addView(safetyDesc)
        safetyCard.addView(safetyActions)
        container.addView(safetyCard)

        // Expanded drawer
        expandedPanel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                dp(304),
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        // Input bar
        val inputRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedDrawable("#111827", "#334155", 14, 1f)
            setPadding(dp(10), dp(4), dp(6), dp(4))
        }
        promptInput = EditText(ctx).apply {
            hint = "Ask or tell AirDive what to do…"
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 13f
            background = null
            maxLines = 2
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_DOWN) {
                    setImeFocus(true)
                }
                false
            }
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEND ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                ) {
                    submitPromptFromInput()
                    true
                } else false
            }
        }
        sendButton = makePillChip(ctx, "GO", "#38BDF8", "#082F49") {
            submitPromptFromInput()
        }
        inputRow.addView(promptInput)
        inputRow.addView(sendButton)

        replyPreview = TextView(ctx).apply {
            visibility = View.GONE
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setPadding(dp(4), dp(6), dp(4), dp(4))
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        }

        // Action chips row 1
        val chipsRow1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        modeChip = makeActionChip(ctx, "Mode: Act", "#1E293B", "#38BDF8") {
            callbacks.onToggleMode()
        }
        pauseChip = makeActionChip(ctx, "Pause", "#1E293B", "#FDE68A") {
            callbacks.onTogglePause()
        }
        val testInkChip = makeActionChip(ctx, "Test Ink", "#1E293B", "#E2E8F0") {
            callbacks.onTestInk()
        }
        chipsRow1.addView(modeChip)
        chipsRow1.addView(pauseChip)
        chipsRow1.addView(testInkChip)

        // Action chips row 2
        val chipsRow2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        val clearChip = makeActionChip(ctx, "Clear Ink", "#1E293B", "#E2E8F0") {
            callbacks.onClearInk()
        }
        val openAppChip = makeActionChip(ctx, "Open App", "#1E293B", "#E2E8F0") {
            setImeFocus(false)
            callbacks.onOpenMainApp()
        }
        val closeChip = makeActionChip(ctx, "Close HUD", "#3F1D2B", "#FDA4AF") {
            callbacks.onDismissHud()
        }
        chipsRow2.addView(clearChip)
        chipsRow2.addView(openAppChip)
        chipsRow2.addView(closeChip)

        expandedPanel.addView(inputRow)
        expandedPanel.addView(replyPreview)
        expandedPanel.addView(chipsRow1)
        expandedPanel.addView(chipsRow2)
        container.addView(expandedPanel)

        return container
    }

    private fun toggleExpand() {
        isExpanded = !isExpanded
        if (!isExpanded) {
            setImeFocus(false)
        }
        refreshUiState()
    }

    private fun focusPromptInput() {
        setImeFocus(true)
        promptInput.post {
            promptInput.requestFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(promptInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun submitPromptFromInput() {
        val text = promptInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        promptInput.setText("")
        setImeFocus(false)
        callbacks.onSubmitPrompt(text)
    }

    private fun setImeFocus(focusable: Boolean) {
        if (!isAttached || isFocusableForIme == focusable) return
        isFocusableForIme = focusable
        val params = layoutParams ?: return
        params.flags = if (focusable) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            baseWindowFlags()
        }
        runCatching {
            rootContainer?.let { windowManager?.updateViewLayout(it, params) }
        }
        if (!focusable) {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(promptInput.windowToken, 0)
            promptInput.clearFocus()
        }
    }

    private fun baseWindowFlags(): Int =
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

    private fun makeLevelBar(ctx: Context): View = View(ctx).apply {
        visibility = View.GONE
        background = GradientDrawable().apply {
            cornerRadius = 4f * density
            setColor(Color.parseColor("#34D399"))
        }
        layoutParams = LinearLayout.LayoutParams(dp(3), dp(8)).apply {
            marginEnd = dp(2)
        }
    }

    private fun setBarHeight(view: View, heightDp: Int) {
        val lp = view.layoutParams
        lp.height = dp(heightDp)
        view.layoutParams = lp
    }

    private fun makePillChip(
        ctx: Context,
        label: String,
        bgHex: String,
        fgHex: String,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = label
        setTextColor(Color.parseColor(fgHex))
        textSize = 11f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        background = roundedDrawable(bgHex, "#00000000", 14, 0f)
        setPadding(dp(10), dp(5), dp(10), dp(5))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(5) }
        setOnClickListener { onClick() }
    }

    private fun makeActionChip(
        ctx: Context,
        label: String,
        bgHex: String,
        fgHex: String,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = label
        setTextColor(Color.parseColor(fgHex))
        textSize = 11f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        background = roundedDrawable(bgHex, "#334155", 10, 1f)
        setPadding(dp(9), dp(5), dp(9), dp(5))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6) }
        setOnClickListener { onClick() }
    }

    private fun roundedDrawable(
        fillHex: String,
        strokeHex: String,
        radiusDp: Int,
        strokeDp: Float
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * density
        setColor(Color.parseColor(fillHex))
        if (strokeDp > 0f) {
            setStroke((strokeDp * density).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
