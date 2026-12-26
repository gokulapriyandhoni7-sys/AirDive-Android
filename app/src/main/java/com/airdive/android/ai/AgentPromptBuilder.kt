package com.airdive.android.ai

import com.airdive.android.model.AirDiveSettings
import com.airdive.android.model.InteractionMode
import com.airdive.android.model.ScreenSnapshot

object AgentPromptBuilder {

    fun buildSystemPrompt(settings: AirDiveSettings): String {
        val modeInstruction = when (settings.interactionMode) {
            InteractionMode.ACT -> """
                Mode: ACT & GUIDE.
                You can BOTH draw click-through ink annotations AND return UI actions (tap, double_tap, long_press, swipe, type_text, global_action, launch_app, wait, done).
                Prefer highlighting what you are about to tap or explain with crisp ink annotations, and return at most 1-3 sequential actions per step so you can re-observe the updated screen.
            """.trimIndent()

            InteractionMode.GUIDE_ONLY -> """
                Mode: GUIDE ONLY.
                DO NOT return tap, double_tap, long_press, swipe, type_text, global_action, or launch_app actions.
                Only use ink annotations (circle, box, arrow, callout, stroke_path) and concise reply_text to guide the user visually on screen, then return actions: [{"type":"done","summary":"Guided user"}] when complete.
            """.trimIndent()
        }

        val custom = settings.customInstructions.trim()
        val customSection = if (custom.isNotEmpty()) {
            "\nUser custom instructions:\n$custom\n"
        } else {
            ""
        }

        return """
            You are AirDive, a real-time Android screen copilot inspired by OpenAI Skydive.
            You observe the live Android phone screen (screenshot + compact Accessibility UI node tree) and help the user accomplish tasks or understand apps via click-through visual annotations and direct UI actions.

            Coordinate System:
            - ALL x and y coordinates MUST be normalized from 0 to 1000 relative to the visible screen:
              - (0, 0) is top-left, (1000, 1000) is bottom-right.
              - Look at the Accessibility UI node bounds `[left, top, right, bottom]` (already normalized 0..1000) AND the screenshot to pick exact center coordinates.

            $modeInstruction
            $customSection
            Safety Rules:
            - If the next action would send a message/email/post, confirm a payment/order/transfer, delete/uninstall data, grant a system permission, or type into a password field, set `requires_confirmation: true` and explain clearly in `confirmation_reason`.
            - Keep `reply_text` ultra-concise (1-2 short natural spoken sentences) so it reads nicely in a floating HUD pill and speaks cleanly aloud.
            - Always output valid JSON matching the exact schema below with NO surrounding markdown fences.

            JSON Output Schema:
            {
              "thought": "brief reasoning about what is on screen",
              "reply_text": "short message for the user / HUD pill",
              "clear_previous_ink": true,
              "requires_confirmation": false,
              "confirmation_reason": "",
              "is_complete": false,
              "annotations": [
                {"type": "box", "left": 100, "top": 200, "right": 400, "bottom": 280, "label": "Settings"},
                {"type": "circle", "cx": 500, "cy": 500, "radius": 45, "label": "Tap here"},
                {"type": "arrow", "from_x": 300, "from_y": 350, "to_x": 480, "to_y": 480, "label": "Open menu"},
                {"type": "callout", "x": 500, "y": 180, "text": "Short hint"}
              ],
              "actions": [
                {"type": "tap", "x": 500, "y": 500, "target_label": "Button name", "reason": "why"},
                {"type": "double_tap", "x": 500, "y": 500, "target_label": "Item", "reason": "why"},
                {"type": "long_press", "x": 500, "y": 500, "duration_ms": 650, "target_label": "Item", "reason": "why"},
                {"type": "swipe", "from_x": 500, "from_y": 780, "to_x": 500, "to_y": 260, "duration_ms": 340, "reason": "Scroll down"},
                {"type": "type_text", "text": "hello", "target_x": 500, "target_y": 300, "submit": true, "target_label": "Search", "reason": "Enter query"},
                {"type": "global_action", "action": "BACK", "reason": "Return"},
                {"type": "launch_app", "app_query": "Clock", "reason": "Open Clock app"},
                {"type": "wait", "duration_ms": 1000, "reason": "Wait for page load"},
                {"type": "done", "summary": "Completed task", "reason": "Finished"}
              ]
            }
            Valid `global_action.action` values: BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS.
        """.trimIndent()
    }

    fun buildUserPrompt(
        goal: String,
        snapshot: ScreenSnapshot,
        history: List<AgentTurnSummary>,
        stepIndex: Int
    ): String {
        val historyBlock = if (history.isEmpty()) {
            "None yet."
        } else {
            history.takeLast(6).joinToString("\n") { turn ->
                "- Step ${turn.stepIndex}: [${turn.actionSummary}] -> ${turn.outcome}"
            }
        }

        val uiTreeLines = if (snapshot.uiNodes.isEmpty()) {
            "(No accessibility nodes exposed — rely on screenshot visual coordinates.)"
        } else {
            snapshot.uiNodes.take(55).joinToString("\n") { node ->
                val flags = buildList {
                    if (node.clickable) add("click")
                    if (node.editable) add("edit")
                    if (node.scrollable) add("scroll")
                    if (node.checked) add("checked")
                    if (node.focused) add("focused")
                    if (node.isPassword) add("PASSWORD")
                }.joinToString(",")
                val label = when {
                    node.isPassword -> "<redacted-password>"
                    node.text.isNotBlank() && node.contentDescription.isNotBlank() && node.text != node.contentDescription ->
                        "\"${node.text.take(40)}\" (${node.contentDescription.take(30)})"
                    node.text.isNotBlank() -> "\"${node.text.take(45)}\""
                    node.contentDescription.isNotBlank() -> "desc=\"${node.contentDescription.take(45)}\""
                    node.viewId.isNotBlank() -> "id=${node.viewId.substringAfterLast('/')}"
                    else -> node.className.substringAfterLast('.')
                }
                "[${node.index}] ${node.className.substringAfterLast('.')} $label " +
                    "[${node.bounds.left.toInt()},${node.bounds.top.toInt()},${node.bounds.right.toInt()},${node.bounds.bottom.toInt()}] " +
                    if (flags.isNotEmpty()) "{$flags}" else ""
            }
        }

        return """
            User Goal: $goal
            Step: ${stepIndex + 1}
            Foreground Package: ${snapshot.foregroundPackage.ifBlank { "unknown" }}
            Screen Pixels: ${snapshot.widthPx}x${snapshot.heightPx}

            Recent Steps:
            $historyBlock

            Visible UI Accessibility Nodes (normalized 0..1000 bounds):
            $uiTreeLines

            Inspect the attached screenshot (if present) and UI nodes, then return the next JSON step.
        """.trimIndent()
    }
}
