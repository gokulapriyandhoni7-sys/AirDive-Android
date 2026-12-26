package com.airdive.android.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.airdive.android.capture.ScreenCaptureCoordinator
import com.airdive.android.model.CoordinateMapper
import com.airdive.android.model.GlobalActionKind
import com.airdive.android.model.UiNodeSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AirDiveAccessibilityService : AccessibilityService() {

    private var lastAgentDispatchedMs: Long = 0L
    private var lastScreenshotAtMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        val type = event.eventType

        // Detect manual user taps/scrolls while AirDive isn't injecting gestures so we yield control.
        val isUserInteraction = type == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            type == AccessibilityEvent.TYPE_VIEW_SCROLLED
        if (isUserInteraction && pkg != packageName) {
            val sinceAgentMs = SystemClock.uptimeMillis() - lastAgentDispatchedMs
            if (sinceAgentMs > 1100L) {
                onUserInteractionDetected?.invoke()
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        super.onDestroy()
    }

    fun markAgentDispatched() {
        lastAgentDispatchedMs = SystemClock.uptimeMillis()
    }

    fun inspectScreenUi(screenWidthPx: Int, screenHeightPx: Int): Pair<String, List<UiNodeSnapshot>> {
        return runCatching {
            UiTreeInspector.collectFromWindows(
                windows = windows.orEmpty(),
                fallbackRoot = rootInActiveWindow,
                screenWidthPx = screenWidthPx,
                screenHeightPx = screenHeightPx
            )
        }.getOrDefault("" to emptyList())
    }

    suspend fun captureScreenshotBase64(): String? {
        val elapsed = SystemClock.uptimeMillis() - lastScreenshotAtMs
        if (elapsed < 950L) {
            delay(950L - elapsed)
        }
        lastScreenshotAtMs = SystemClock.uptimeMillis()

        return suspendCancellableCoroutine { cont ->
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val b64 = runCatching {
                            val hwBuffer = screenshot.hardwareBuffer
                            val colorSpace = screenshot.colorSpace
                            try {
                                val hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                                    ?: return@runCatching null
                                val swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap.recycle()
                                try {
                                    ScreenCaptureCoordinator.encodeBitmapToJpegBase64(swBitmap)
                                } finally {
                                    swBitmap.recycle()
                                }
                            } finally {
                                hwBuffer.close()
                            }
                        }.getOrNull()
                        if (cont.isActive) cont.resume(b64)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            )
        }
    }

    suspend fun tapPx(x: Float, y: Float, holdMs: Long = 60L): Boolean {
        markAgentDispatched()
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, holdMs.coerceIn(25L, 400L))
        return dispatchSingleGesture(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun doubleTapPx(x: Float, y: Float): Boolean {
        val first = tapPx(x, y, 45L)
        if (!first) return false
        delay(85L)
        return tapPx(x, y, 45L)
    }

    suspend fun longPressPx(x: Float, y: Float, durationMs: Long = 650L): Boolean {
        markAgentDispatched()
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(450L, 2500L))
        return dispatchSingleGesture(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun swipePx(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        durationMs: Long = 350L
    ): Boolean {
        markAgentDispatched()
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(120L, 1800L))
        return dispatchSingleGesture(GestureDescription.Builder().addStroke(stroke).build())
    }

    fun inputText(
        text: String,
        targetNormX: Float?,
        targetNormY: Float?,
        screenWidthPx: Int,
        screenHeightPx: Int,
        submit: Boolean
    ): Boolean {
        markAgentDispatched()
        val root = rootInActiveWindow ?: return false
        val targetNode = findEditableTarget(root, targetNormX, targetNormY, screenWidthPx, screenHeightPx)
            ?: return false

        targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        var ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (!ok) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("airdive_input", text))
            ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }

        if (ok && submit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            targetNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return ok
    }

    fun performNavAction(kind: GlobalActionKind): Boolean {
        markAgentDispatched()
        val id = when (kind) {
            GlobalActionKind.BACK -> GLOBAL_ACTION_BACK
            GlobalActionKind.HOME -> GLOBAL_ACTION_HOME
            GlobalActionKind.RECENTS -> GLOBAL_ACTION_RECENTS
            GlobalActionKind.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
            GlobalActionKind.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
        }
        return performGlobalAction(id)
    }

    private fun findEditableTarget(
        root: AccessibilityNodeInfo,
        normX: Float?,
        normY: Float?,
        screenW: Int,
        screenH: Int
    ): AccessibilityNodeInfo? {
        val editables = mutableListOf<AccessibilityNodeInfo>()
        collectEditables(root, editables)
        if (editables.isEmpty()) return null

        if (normX != null && normY != null) {
            val px = CoordinateMapper.toPixelX(normX, screenW)
            val py = CoordinateMapper.toPixelY(normY, screenH)
            val containing = editables.firstOrNull { node ->
                val r = Rect()
                node.getBoundsInScreen(r)
                px.toInt() in r.left..r.right && py.toInt() in r.top..r.bottom
            }
            if (containing != null) return containing

            return editables.minByOrNull { node ->
                val r = Rect()
                node.getBoundsInScreen(r)
                val dx = r.centerX() - px
                val dy = r.centerY() - py
                dx * dx + dy * dy
            }
        }
        return editables.firstOrNull { it.isFocused } ?: editables.firstOrNull()
    }

    private fun collectEditables(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        if (node.isEditable && node.isVisibleToUser) {
            out.add(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectEditables(child, out)
        }
    }

    private suspend fun dispatchSingleGesture(gesture: GestureDescription): Boolean {
        return suspendCancellableCoroutine { cont ->
            val dispatched = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    companion object {
        @Volatile
        var instance: AirDiveAccessibilityService? = null
            private set

        @Volatile
        var onUserInteractionDetected: (() -> Unit)? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
