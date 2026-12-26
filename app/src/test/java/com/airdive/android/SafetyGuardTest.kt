package com.airdive.android

import com.airdive.android.model.AgentAction
import com.airdive.android.model.NormRect
import com.airdive.android.model.RiskCategory
import com.airdive.android.model.ScreenSnapshot
import com.airdive.android.model.UiNodeSnapshot
import com.airdive.android.safety.SafetyGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SafetyGuardTest {

    @Test
    fun `flags tap on Send button or nearby Send node`() {
        val snapshot = ScreenSnapshot(
            timestampMs = 1L,
            widthPx = 1080,
            heightPx = 2400,
            foregroundPackage = "com.example.mail",
            uiNodes = listOf(
                UiNodeSnapshot(
                    index = 0,
                    className = "android.widget.Button",
                    text = "Send",
                    contentDescription = "Send email",
                    viewId = "btn_send",
                    bounds = NormRect(800f, 100f, 950f, 180f),
                    clickable = true,
                    editable = false,
                    scrollable = false
                )
            )
        )

        val prompt = SafetyGuard.evaluate(
            action = AgentAction.Tap(860f, 140f, reason = "Confirm"),
            snapshot = snapshot
        )
        assertNotNull(prompt)
        assertEquals(RiskCategory.MESSAGING_OR_POST, prompt!!.riskCategory)
    }

    @Test
    fun `flags password typing and purchase buttons`() {
        val snapshot = ScreenSnapshot(
            timestampMs = 1L,
            widthPx = 1080,
            heightPx = 2400,
            foregroundPackage = "com.example.shop",
            uiNodes = listOf(
                UiNodeSnapshot(
                    index = 0,
                    className = "android.widget.EditText",
                    text = "",
                    contentDescription = "Password",
                    viewId = "password_field",
                    bounds = NormRect(100f, 300f, 900f, 380f),
                    clickable = true,
                    editable = true,
                    scrollable = false,
                    isPassword = true
                )
            )
        )

        val pwdPrompt = SafetyGuard.evaluate(
            action = AgentAction.TypeText("secret123", targetX = 400f, targetY = 340f),
            snapshot = snapshot
        )
        assertNotNull(pwdPrompt)
        assertEquals(RiskCategory.PASSWORD_OR_CREDENTIAL, pwdPrompt!!.riskCategory)

        val payPrompt = SafetyGuard.evaluate(
            action = AgentAction.Tap(500f, 800f, targetLabel = "Place Order"),
            snapshot = snapshot
        )
        assertNotNull(payPrompt)
        assertEquals(RiskCategory.FINANCIAL_OR_PURCHASE, payPrompt!!.riskCategory)
    }

    @Test
    fun `allows normal navigation taps without interruption`() {
        val snapshot = ScreenSnapshot(
            timestampMs = 1L,
            widthPx = 1080,
            heightPx = 2400,
            foregroundPackage = "com.android.settings",
            uiNodes = emptyList()
        )
        val prompt = SafetyGuard.evaluate(
            action = AgentAction.Tap(300f, 400f, targetLabel = "Display & brightness"),
            snapshot = snapshot
        )
        assertNull(prompt)
    }
}
