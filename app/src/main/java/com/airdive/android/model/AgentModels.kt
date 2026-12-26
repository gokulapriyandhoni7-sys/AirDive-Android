package com.airdive.android.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class NormPoint(
    val x: Float,
    val y: Float
)

@Serializable
data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

@Serializable
sealed class InkAnnotation {
    abstract val id: String
    abstract val colorHex: String?
    abstract val ttlMs: Long

    @Serializable
    @SerialName("circle")
    data class Circle(
        override val id: String,
        val cx: Float,
        val cy: Float,
        val radius: Float = 45f,
        val label: String = "",
        override val colorHex: String? = null,
        override val ttlMs: Long = 8000L
    ) : InkAnnotation()

    @Serializable
    @SerialName("box")
    data class Box(
        override val id: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val label: String = "",
        override val colorHex: String? = null,
        override val ttlMs: Long = 8000L
    ) : InkAnnotation()

    @Serializable
    @SerialName("arrow")
    data class Arrow(
        override val id: String,
        val fromX: Float,
        val fromY: Float,
        val toX: Float,
        val toY: Float,
        val label: String = "",
        override val colorHex: String? = null,
        override val ttlMs: Long = 8000L
    ) : InkAnnotation()

    @Serializable
    @SerialName("tap_ripple")
    data class TapRipple(
        override val id: String,
        val x: Float,
        val y: Float,
        val label: String = "",
        override val colorHex: String? = null,
        override val ttlMs: Long = 1600L
    ) : InkAnnotation()

    @Serializable
    @SerialName("swipe_trail")
    data class SwipeTrail(
        override val id: String,
        val fromX: Float,
        val fromY: Float,
        val toX: Float,
        val toY: Float,
        override val colorHex: String? = null,
        override val ttlMs: Long = 1800L
    ) : InkAnnotation()

    @Serializable
    @SerialName("stroke_path")
    data class StrokePath(
        override val id: String,
        val points: List<NormPoint>,
        val label: String = "",
        override val colorHex: String? = null,
        override val ttlMs: Long = 8000L
    ) : InkAnnotation()

    @Serializable
    @SerialName("callout")
    data class Callout(
        override val id: String,
        val x: Float,
        val y: Float,
        val text: String,
        override val colorHex: String? = null,
        override val ttlMs: Long = 8000L
    ) : InkAnnotation()
}

@Serializable
enum class GlobalActionKind {
    BACK,
    HOME,
    RECENTS,
    NOTIFICATIONS,
    QUICK_SETTINGS
}

@Serializable
sealed class AgentAction {
    abstract val reason: String

    @Serializable
    @SerialName("tap")
    data class Tap(
        val x: Float,
        val y: Float,
        val targetLabel: String = "",
        override val reason: String = ""
    ) : AgentAction()

    @Serializable
    @SerialName("double_tap")
    data class DoubleTap(
        val x: Float,
        val y: Float,
        val targetLabel: String = "",
        override val reason: String = ""
    ) : AgentAction()

    @Serializable
    @SerialName("long_press")
    data class LongPress(
        val x: Float,
        val y: Float,
        val durationMs: Long = 650L,
        val targetLabel: String = "",
        override val reason: String = ""
    ) : AgentAction()

    @Serializable
    @SerialName("swipe")
    data class Swipe(
        val fromX: Float,
        val fromY: Float,
        val toX: Float,
        val toY: Float,
        val durationMs: Long = 350L,
        override val reason: String = ""
    ) : AgentAction()

    @Serializable
    @SerialName("type_text")
    data class TypeText(
        val text: String,
        val targetX: Float? = null,
        val targetY: Float? = null,
        val submit: Boolean = false,
        val targetLabel: String = "",
        override val reason: String = ""
    ) : AgentAction()

    @Serializable
    @SerialName("global_action")
    data class GlobalKey(
        val action: GlobalActionKind,
        override val reason: String = ""
    ) : AgentAction()

    @Serializable
    @SerialName("launch_app")
    data class LaunchApp(
        val appQuery: String,
        override val reason: String = ""
    ) : AgentAction()

    @Serializable
    @SerialName("wait")
    data class Wait(
        val durationMs: Long = 1000L,
        override val reason: String = ""
    ) : AgentAction()

    @Serializable
    @SerialName("done")
    data class Done(
        val summary: String,
        override val reason: String = ""
    ) : AgentAction()
}

data class AgentStepResponse(
    val thought: String = "",
    val replyText: String = "",
    val annotations: List<InkAnnotation> = emptyList(),
    val clearPreviousInk: Boolean = true,
    val actions: List<AgentAction> = emptyList(),
    val requiresUserConfirmation: Boolean = false,
    val confirmationReason: String = "",
    val isComplete: Boolean = false
)

@Serializable
data class UiNodeSnapshot(
    val index: Int,
    val className: String,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val bounds: NormRect,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val checked: Boolean = false,
    val focused: Boolean = false,
    val isPassword: Boolean = false
) {
    val bestLabel: String
        get() = listOf(text, contentDescription, viewId.substringAfterLast('/'))
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
}

data class ScreenSnapshot(
    val timestampMs: Long,
    val widthPx: Int,
    val heightPx: Int,
    val foregroundPackage: String,
    val jpegBase64: String? = null,
    val uiNodes: List<UiNodeSnapshot> = emptyList(),
    val captureSource: String = "accessibility"
)

enum class SessionPhase(val label: String) {
    IDLE("Ready"),
    LISTENING("Listening"),
    OBSERVING("Watching screen"),
    THINKING("Thinking"),
    ACTING("Acting"),
    WAITING_CONFIRMATION("Needs review"),
    PAUSED_BY_USER("Paused"),
    ERROR("Attention needed")
}

enum class RiskCategory {
    MESSAGING_OR_POST,
    FINANCIAL_OR_PURCHASE,
    DESTRUCTIVE_OR_DELETE,
    SECURITY_OR_PERMISSION,
    PASSWORD_OR_CREDENTIAL,
    MODEL_FLAGGED
}

data class SafetyPrompt(
    val id: String,
    val title: String,
    val description: String,
    val action: AgentAction,
    val riskCategory: RiskCategory
)

enum class LogKind {
    USER,
    AGENT,
    ACTION,
    INK,
    SAFETY,
    ERROR,
    SYSTEM
}

data class SessionLogEntry(
    val id: String,
    val timestampMs: Long,
    val kind: LogKind,
    val title: String,
    val detail: String,
    val latencyMs: Long? = null
)

data class SandboxState(
    val darkPreviewCard: Boolean = true,
    val airplaneSync: Boolean = false,
    val autoThrottle: Boolean = true,
    val isPlayingTrack: Boolean = false,
    val trackTitle: String = "Free Fallin' (Sky Mix)",
    val timerMinutes: Int = 5,
    val timerRunning: Boolean = false,
    val quickNote: String = "",
    val selectedChartSeries: String = "Weekly",
    val clickCount: Int = 0
)
