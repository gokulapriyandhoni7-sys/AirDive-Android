package com.airdive.android

import com.airdive.android.ai.AgentResponseParser
import com.airdive.android.model.AgentAction
import com.airdive.android.model.GlobalActionKind
import com.airdive.android.model.InkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentResponseParserTest {

    @Test
    fun `parses markdown fenced JSON with ink annotations and actions`() {
        val raw = """
            Here is the next step:
            ```json
            {
              "thought": "Dark mode toggle is at center right",
              "reply_text": "Highlighting Dark Mode and tapping it.",
              "clear_previous_ink": true,
              "requires_confirmation": false,
              "is_complete": false,
              "annotations": [
                {"type": "box", "left": 600, "top": 300, "right": 900, "bottom": 380, "label": "Dark Mode"},
                {"type": "arrow", "from_x": 350, "from_y": 240, "to_x": 740, "to_y": 330, "label": "Toggle"}
              ],
              "actions": [
                {"type": "tap", "x": 750, "y": 340, "target_label": "Dark Mode", "reason": "Enable dark theme"},
                {"type": "global_action", "action": "BACK", "reason": "Return"}
              ]
            }
            ```
        """.trimIndent()

        val result = AgentResponseParser.parse(raw)
        assertTrue(result.isSuccess)
        val step = result.getOrThrow()

        assertEquals("Highlighting Dark Mode and tapping it.", step.replyText)
        assertTrue(step.clearPreviousInk)
        assertFalse(step.requiresUserConfirmation)
        assertEquals(2, step.annotations.size)
        assertTrue(step.annotations[0] is InkAnnotation.Box)
        assertTrue(step.annotations[1] is InkAnnotation.Arrow)

        assertEquals(2, step.actions.size)
        val tap = step.actions[0] as AgentAction.Tap
        assertEquals(750f, tap.x, 0.01f)
        assertEquals(340f, tap.y, 0.01f)
        val back = step.actions[1] as AgentAction.GlobalKey
        assertEquals(GlobalActionKind.BACK, back.action)
    }

    @Test
    fun `clamps out-of-range coordinates and marks completion when done action present`() {
        val raw = """
            {
              "reply_text": "All set!",
              "annotations": [
                {"type": "circle", "cx": 1500, "cy": -40, "radius": 999}
              ],
              "actions": [
                {"type": "done", "summary": "Completed workflow"}
              ]
            }
        """.trimIndent()

        val step = AgentResponseParser.parse(raw).getOrThrow()
        assertTrue(step.isComplete)
        val circle = step.annotations.single() as InkAnnotation.Circle
        assertEquals(1000f, circle.cx, 0.01f)
        assertEquals(0f, circle.cy, 0.01f)
        assertEquals(400f, circle.radius, 0.01f)
    }
}
