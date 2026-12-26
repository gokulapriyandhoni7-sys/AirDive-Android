package com.airdive.android.ai

import com.airdive.android.model.AgentAction
import com.airdive.android.model.AgentStepResponse
import com.airdive.android.model.GlobalActionKind
import com.airdive.android.model.InkAnnotation
import com.airdive.android.model.InteractionMode
import com.airdive.android.model.NormPoint
import com.airdive.android.model.UiNodeSnapshot
import kotlinx.coroutines.delay
import java.util.UUID

/**
 * Offline Demo / Heuristic UI-Tree Copilot.
 *
 * Works immediately without an API key:
 * - Inspects the real Android Accessibility UI node tree on whatever screen is visible
 * - Understands natural requests ("highlight", "draw parachute", "tap <label>", "type <text>",
 *   "scroll down", "go back", "open <app>", "where is <element>")
 * - Draws real click-through boxes, arrows, circles, and callouts over live UI elements!
 */
class DemoAgentClient : AiAgentClient {

    override suspend fun nextStep(request: AgentStepRequest): Result<AgentStepResponse> {
        delay(220L)
        val goal = request.goal.trim()
        val lower = goal.lowercase()
        val nodes = request.snapshot.uiNodes
        val isGuideOnly = request.settings.interactionMode == InteractionMode.GUIDE_ONLY

        // 1. Clear ink
        if (lower.contains("clear") && (lower.contains("ink") || lower.contains("draw") || lower.contains("overlay"))) {
            return Result.success(
                AgentStepResponse(
                    thought = "User asked to clear ink annotations.",
                    replyText = "Cleared all screen markings.",
                    clearPreviousInk = true,
                    annotations = emptyList(),
                    actions = listOf(AgentAction.Done("Cleared overlay")),
                    isComplete = true
                )
            )
        }

        // 2. Signature fun Skydive parachute demo drawing!
        if (lower.contains("parachute") || lower.contains("demo ink") || lower.contains("test ink")) {
            return Result.success(buildParachuteDemoResponse())
        }

        // 3. Global navigation commands
        if (lower == "go back" || lower == "back") {
            return Result.success(
                AgentStepResponse(
                    thought = "Navigating back.",
                    replyText = if (isGuideOnly) "Tap Back on your navigation bar." else "Going back.",
                    annotations = listOf(
                        InkAnnotation.Callout(id = uid(), x = 500f, y = 870f, text = "Navigate Back")
                    ),
                    actions = if (isGuideOnly) {
                        listOf(AgentAction.Done("Showed back guidance"))
                    } else {
                        listOf(AgentAction.GlobalKey(GlobalActionKind.BACK, "User asked to go back"), AgentAction.Done("Navigated back"))
                    },
                    isComplete = true
                )
            )
        }

        if (lower == "go home" || lower == "home screen" || lower == "home") {
            return Result.success(
                AgentStepResponse(
                    thought = "Returning to home screen.",
                    replyText = if (isGuideOnly) "Swipe up from bottom to go Home." else "Going Home.",
                    annotations = emptyList(),
                    actions = if (isGuideOnly) {
                        listOf(AgentAction.Done("Showed home guidance"))
                    } else {
                        listOf(AgentAction.GlobalKey(GlobalActionKind.HOME, "Go home"), AgentAction.Done("Returned Home"))
                    },
                    isComplete = true
                )
            )
        }

        // 4. Scroll commands
        if (lower.contains("scroll down") || lower.contains("swipe up")) {
            return Result.success(
                AgentStepResponse(
                    thought = "Scrolling down to reveal more content.",
                    replyText = "Scrolling down.",
                    annotations = listOf(
                        InkAnnotation.SwipeTrail(id = uid(), fromX = 500f, fromY = 760f, toX = 500f, toY = 280f)
                    ),
                    actions = if (isGuideOnly) {
                        listOf(AgentAction.Done("Showed scroll trail"))
                    } else {
                        listOf(AgentAction.Swipe(500f, 760f, 500f, 280f, 360L, "Scroll down"), AgentAction.Done("Scrolled down"))
                    },
                    isComplete = true
                )
            )
        }

        if (lower.contains("scroll up") || lower.contains("swipe down")) {
            return Result.success(
                AgentStepResponse(
                    thought = "Scrolling up.",
                    replyText = "Scrolling up.",
                    annotations = listOf(
                        InkAnnotation.SwipeTrail(id = uid(), fromX = 500f, fromY = 300f, toX = 500f, toY = 780f)
                    ),
                    actions = if (isGuideOnly) {
                        listOf(AgentAction.Done("Showed scroll trail"))
                    } else {
                        listOf(AgentAction.Swipe(500f, 300f, 500f, 780f, 360L, "Scroll up"), AgentAction.Done("Scrolled up"))
                    },
                    isComplete = true
                )
            )
        }

        // 5. Open / Launch an app
        if (lower.startsWith("open ") || lower.startsWith("launch ")) {
            val appQuery = goal.substringAfter(' ').trim()
            if (appQuery.isNotBlank() && !lower.contains("menu") && !lower.contains("settings card")) {
                // Check if a matching node exists on current screen first!
                val onScreenNode = findBestMatchingNode(appQuery, nodes)
                if (onScreenNode == null && !isGuideOnly) {
                    return Result.success(
                        AgentStepResponse(
                            thought = "Launching requested app '$appQuery'.",
                            replyText = "Opening $appQuery.",
                            annotations = listOf(
                                InkAnnotation.Callout(id = uid(), x = 500f, y = 200f, text = "Launching $appQuery…")
                            ),
                            actions = listOf(
                                AgentAction.LaunchApp(appQuery, "Launch $appQuery"),
                                AgentAction.Done("Launched $appQuery")
                            ),
                            isComplete = true
                        )
                    )
                }
            }
        }

        // 6. Highlight all interactive controls on screen
        if (lower.contains("highlight") || lower.contains("show button") || lower.contains("what is on") || lower.contains("what's on")) {
            val interactive = nodes.filter { (it.clickable || it.editable) && it.bestLabel.isNotBlank() }.take(5)
            if (interactive.isNotEmpty()) {
                val boxes = interactive.mapIndexed { idx, node ->
                    InkAnnotation.Box(
                        id = uid(),
                        left = node.bounds.left,
                        top = node.bounds.top,
                        right = node.bounds.right,
                        bottom = node.bounds.bottom,
                        label = "${idx + 1}. ${node.bestLabel.take(22)}"
                    )
                }
                val summaryNames = interactive.joinToString(", ") { it.bestLabel.take(18) }
                return Result.success(
                    AgentStepResponse(
                        thought = "Highlighted ${interactive.size} interactive nodes on screen.",
                        replyText = "Found ${interactive.size} controls: $summaryNames.",
                        annotations = boxes,
                        actions = listOf(AgentAction.Done("Highlighted screen controls")),
                        isComplete = true
                    )
                )
            }
            return Result.success(buildParachuteDemoResponse("Demo screen map (no live Accessibility tree yet)"))
        }

        // 7. Type into a field (e.g. "type hello into note" or "type coffee")
        if (lower.startsWith("type ") || lower.startsWith("write ") || lower.startsWith("enter ")) {
            val rawPayload = goal.substringAfter(' ').trim()
            val textToType = rawPayload.substringBefore(" into ").substringBefore(" in ").trim()
            val targetHint = if (rawPayload.contains(" into ")) rawPayload.substringAfter(" into ").trim() else ""
            val editableNode = if (targetHint.isNotBlank()) {
                findBestMatchingNode(targetHint, nodes.filter { it.editable }) ?: nodes.firstOrNull { it.editable }
            } else {
                nodes.firstOrNull { it.editable || it.focused }
            }

            if (editableNode != null && textToType.isNotBlank()) {
                val box = InkAnnotation.Box(
                    id = uid(),
                    left = editableNode.bounds.left,
                    top = editableNode.bounds.top,
                    right = editableNode.bounds.right,
                    bottom = editableNode.bounds.bottom,
                    label = "Typing: $textToType"
                )
                return Result.success(
                    AgentStepResponse(
                        thought = "Found editable field '${editableNode.bestLabel}' to type text.",
                        replyText = if (isGuideOnly) "Type \"$textToType\" in the highlighted box." else "Typing \"$textToType\".",
                        annotations = listOf(box),
                        actions = if (isGuideOnly) {
                            listOf(AgentAction.Done("Highlighted input box"))
                        } else {
                            listOf(
                                AgentAction.TypeText(
                                    text = textToType,
                                    targetX = editableNode.bounds.centerX,
                                    targetY = editableNode.bounds.centerY,
                                    submit = false,
                                    targetLabel = editableNode.bestLabel.ifBlank { "text box" },
                                    reason = "User asked to type '$textToType'"
                                ),
                                AgentAction.Done("Typed text")
                            )
                        },
                        isComplete = true
                    )
                )
            }
        }

        // 8. Generic match against any visible UI node (e.g. "tap dark mode", "where is timer", "play track", "send")
        val matchedNode = findBestMatchingNode(goal, nodes)
        if (matchedNode != null) {
            val cx = matchedNode.bounds.centerX
            val cy = matchedNode.bounds.centerY
            val fromX = if (cx > 500f) (cx - 180f).coerceAtLeast(80f) else (cx + 180f).coerceAtMost(920f)
            val fromY = (cy - 130f).coerceAtLeast(110f)
            val label = matchedNode.bestLabel.ifBlank { "Target" }
            val annotations = listOf(
                InkAnnotation.Box(
                    id = uid(),
                    left = matchedNode.bounds.left,
                    top = matchedNode.bounds.top,
                    right = matchedNode.bounds.right,
                    bottom = matchedNode.bounds.bottom,
                    label = label
                ),
                InkAnnotation.Arrow(
                    id = uid(),
                    fromX = fromX,
                    fromY = fromY,
                    toX = cx,
                    toY = matchedNode.bounds.top.coerceAtLeast(cy - 20f),
                    label = if (isGuideOnly) "Tap here" else "AirDive -> $label"
                )
            )
            val shouldGuideOnly = isGuideOnly || lower.startsWith("where") || lower.startsWith("show") || lower.startsWith("find") || lower.startsWith("guide")
            return Result.success(
                AgentStepResponse(
                    thought = "Matched UI node '$label' at (${cx.toInt()}, ${cy.toInt()}).",
                    replyText = if (shouldGuideOnly) "Here is $label — highlighted on screen." else "Tapping $label.",
                    annotations = annotations,
                    actions = if (shouldGuideOnly) {
                        listOf(AgentAction.Done("Highlighted $label"))
                    } else {
                        listOf(
                            AgentAction.Tap(cx, cy, label, "Tap matched control '$label'"),
                            AgentAction.Done("Tapped $label")
                        )
                    },
                    isComplete = true
                )
            )
        }

        // Fallback helpful response in Demo mode
        return Result.success(
            buildParachuteDemoResponse(
                caption = "Offline Demo Mode: Try \"highlight buttons\", \"tap Dark Mode\", \"draw parachute\", or add an OpenAI / Gemini / Claude API key in Settings!"
            )
        )
    }

    private fun buildParachuteDemoResponse(
        caption: String = "Skydive-style click-through ink! Try tapping through these markings."
    ): AgentStepResponse {
        val canopy = InkAnnotation.StrokePath(
            id = uid(),
            points = listOf(
                NormPoint(340f, 360f),
                NormPoint(390f, 290f),
                NormPoint(500f, 265f),
                NormPoint(610f, 290f),
                NormPoint(660f, 360f),
                NormPoint(580f, 345f),
                NormPoint(500f, 360f),
                NormPoint(420f, 345f),
                NormPoint(340f, 360f)
            ),
            label = "Parachute!"
        )
        val leftLine = InkAnnotation.StrokePath(
            id = uid(),
            points = listOf(NormPoint(350f, 360f), NormPoint(500f, 470f))
        )
        val midLine = InkAnnotation.StrokePath(
            id = uid(),
            points = listOf(NormPoint(500f, 360f), NormPoint(500f, 470f))
        )
        val rightLine = InkAnnotation.StrokePath(
            id = uid(),
            points = listOf(NormPoint(650f, 360f), NormPoint(500f, 470f))
        )
        val dropRing = InkAnnotation.Circle(
            id = uid(),
            cx = 500f,
            cy = 485f,
            radius = 48f,
            label = "AirDive Drop"
        )
        val callout = InkAnnotation.Callout(
            id = uid(),
            x = 500f,
            y = 580f,
            text = caption
        )
        return AgentStepResponse(
            thought = "Drawing offline parachute & callout ink demo.",
            replyText = caption,
            annotations = listOf(canopy, leftLine, midLine, rightLine, dropRing, callout),
            actions = listOf(AgentAction.Done("Demo ink rendered")),
            isComplete = true
        )
    }

    private fun findBestMatchingNode(query: String, nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        val tokens = query.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 && it !in stopWords }
        if (tokens.isEmpty()) return null

        var bestNode: UiNodeSnapshot? = null
        var bestScore = 0
        for (node in nodes) {
            val hay = "${node.text} ${node.contentDescription} ${node.viewId.substringAfterLast('/')}".lowercase()
            if (hay.isBlank()) continue
            var score = 0
            for (token in tokens) {
                if (hay.contains(token)) score += 3
            }
            if (node.clickable || node.editable) score += 1
            if (score > bestScore && score >= 3) {
                bestScore = score
                bestNode = node
            }
        }
        return bestNode
    }

    private fun uid(): String = UUID.randomUUID().toString()

    companion object {
        private val stopWords = setOf(
            "the", "and", "tap", "click", "press", "on", "to", "for", "me", "please",
            "where", "is", "show", "find", "guide", "can", "you", "my", "in", "a", "an"
        )
    }
}
