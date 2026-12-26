package com.airdive.android

import com.airdive.android.ai.AgentStepRequest
import com.airdive.android.ai.DemoAgentClient
import com.airdive.android.model.AgentAction
import com.airdive.android.model.AirDiveSettings
import com.airdive.android.model.InkAnnotation
import com.airdive.android.model.InteractionMode
import com.airdive.android.model.NormRect
import com.airdive.android.model.ScreenSnapshot
import com.airdive.android.model.UiNodeSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoAgentClientTest {

    private val client = DemoAgentClient()

    private fun sampleSnapshot() = ScreenSnapshot(
        timestampMs = 10L,
        widthPx = 1080,
        heightPx = 2400,
        foregroundPackage = "com.airdive.android",
        uiNodes = listOf(
            UiNodeSnapshot(
                index = 0,
                className = "android.widget.Button",
                text = "Start Timer",
                contentDescription = "Start Timer",
                viewId = "btn_timer",
                bounds = NormRect(100f, 500f, 420f, 580f),
                clickable = true,
                editable = false,
                scrollable = false
            ),
            UiNodeSnapshot(
                index = 1,
                className = "android.widget.EditText",
                text = "",
                contentDescription = "Quick Note",
                viewId = "note_input",
                bounds = NormRect(100f, 650f, 900f, 730f),
                clickable = true,
                editable = true,
                scrollable = false
            )
        )
    )

    @Test
    fun `matches live UI node and taps in ACT mode`() = runTest {
        val resp = client.nextStep(
            AgentStepRequest(
                goal = "tap start timer",
                snapshot = sampleSnapshot(),
                history = emptyList(),
                settings = AirDiveSettings(interactionMode = InteractionMode.ACT),
                apiKey = "",
                stepIndex = 0
            )
        ).getOrThrow()

        assertTrue(resp.annotations.any { it is InkAnnotation.Box })
        assertTrue(resp.actions.any { it is AgentAction.Tap })
        val tap = resp.actions.first { it is AgentAction.Tap } as AgentAction.Tap
        assertEquals(260f, tap.x, 0.1f)
        assertEquals(540f, tap.y, 0.1f)
    }

    @Test
    fun `guide only mode annotates without performing tap`() = runTest {
        val resp = client.nextStep(
            AgentStepRequest(
                goal = "tap start timer",
                snapshot = sampleSnapshot(),
                history = emptyList(),
                settings = AirDiveSettings(interactionMode = InteractionMode.GUIDE_ONLY),
                apiKey = "",
                stepIndex = 0
            )
        ).getOrThrow()

        assertTrue(resp.annotations.isNotEmpty())
        assertTrue(resp.actions.none { it is AgentAction.Tap })
        assertTrue(resp.isComplete)
    }

    @Test
    fun `parachute demo draws canopy strokes and callout`() = runTest {
        val resp = client.nextStep(
            AgentStepRequest(
                goal = "draw parachute",
                snapshot = sampleSnapshot(),
                history = emptyList(),
                settings = AirDiveSettings(),
                apiKey = "",
                stepIndex = 0
            )
        ).getOrThrow()

        assertTrue(resp.annotations.any { it is InkAnnotation.StrokePath })
        assertTrue(resp.annotations.any { it is InkAnnotation.Callout })
    }
}
