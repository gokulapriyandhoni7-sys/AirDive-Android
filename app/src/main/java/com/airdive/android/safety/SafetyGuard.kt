package com.airdive.android.safety

import com.airdive.android.model.AgentAction
import com.airdive.android.model.RiskCategory
import com.airdive.android.model.SafetyPrompt
import com.airdive.android.model.ScreenSnapshot
import com.airdive.android.model.UiNodeSnapshot
import java.util.UUID

object SafetyGuard {

    private val messagingKeywords = setOf(
        "send", "post", "publish", "tweet", "reply", "submit", "share", "broadcast", "email"
    )
    private val financialKeywords = setOf(
        "pay", "purchase", "buy", "checkout", "order", "transfer", "confirm payment",
        "place order", "subscribe", "authorize", "donate", "send money"
    )
    private val destructiveKeywords = setOf(
        "delete", "erase", "remove", "uninstall", "wipe", "factory reset",
        "clear data", "permanently", "format", "revoke", "deactivate"
    )
    private val permissionKeywords = setOf(
        "allow", "grant", "accept", "install", "trust", "enable admin"
    )

    fun evaluate(
        action: AgentAction,
        snapshot: ScreenSnapshot?,
        modelFlaggedConfirmation: Boolean = false,
        modelConfirmationReason: String = ""
    ): SafetyPrompt? {
        if (action is AgentAction.Wait || action is AgentAction.Done) return null

        val nearbyNode = findNearbyNode(action, snapshot?.uiNodes.orEmpty())
        val combinedText = buildString {
            when (action) {
                is AgentAction.Tap -> {
                    append(action.targetLabel).append(' ').append(action.reason)
                }
                is AgentAction.DoubleTap -> {
                    append(action.targetLabel).append(' ').append(action.reason)
                }
                is AgentAction.LongPress -> {
                    append(action.targetLabel).append(' ').append(action.reason)
                }
                is AgentAction.TypeText -> {
                    append(action.targetLabel).append(' ').append(action.reason)
                }
                is AgentAction.LaunchApp -> {
                    append(action.appQuery).append(' ').append(action.reason)
                }
                else -> append(action.reason)
            }
            if (nearbyNode != null) {
                append(' ').append(nearbyNode.bestLabel)
                append(' ').append(nearbyNode.text)
                append(' ').append(nearbyNode.contentDescription)
                append(' ').append(nearbyNode.viewId)
            }
        }.lowercase()

        if (nearbyNode?.isPassword == true && action is AgentAction.TypeText) {
            return SafetyPrompt(
                id = UUID.randomUUID().toString(),
                title = "Password input review",
                description = "AirDive is trying to type into a protected password field. Confirm before continuing.",
                action = action,
                riskCategory = RiskCategory.PASSWORD_OR_CREDENTIAL
            )
        }

        val matchedCategory = when {
            financialKeywords.any { containsWordOrPhrase(combinedText, it) } ->
                RiskCategory.FINANCIAL_OR_PURCHASE
            destructiveKeywords.any { containsWordOrPhrase(combinedText, it) } ->
                RiskCategory.DESTRUCTIVE_OR_DELETE
            messagingKeywords.any { containsWordOrPhrase(combinedText, it) } ->
                RiskCategory.MESSAGING_OR_POST
            (snapshot?.foregroundPackage?.contains("packageinstaller") == true ||
                snapshot?.foregroundPackage?.contains("permissioncontroller") == true) &&
                permissionKeywords.any { containsWordOrPhrase(combinedText, it) } ->
                RiskCategory.SECURITY_OR_PERMISSION
            modelFlaggedConfirmation -> RiskCategory.MODEL_FLAGGED
            else -> null
        } ?: return null

        val targetDesc = when (action) {
            is AgentAction.Tap -> action.targetLabel.ifBlank { nearbyNode?.bestLabel ?: "element at (${action.x.toInt()}, ${action.y.toInt()})" }
            is AgentAction.TypeText -> "type into ${action.targetLabel.ifBlank { nearbyNode?.bestLabel ?: "input field" }}"
            else -> action.reason.ifBlank { action::class.simpleName.orEmpty() }
        }

        val title = when (matchedCategory) {
            RiskCategory.FINANCIAL_OR_PURCHASE -> "Confirm payment / purchase"
            RiskCategory.DESTRUCTIVE_OR_DELETE -> "Confirm delete / destructive action"
            RiskCategory.MESSAGING_OR_POST -> "Review before sending"
            RiskCategory.SECURITY_OR_PERMISSION -> "Confirm system permission"
            RiskCategory.PASSWORD_OR_CREDENTIAL -> "Password field check"
            RiskCategory.MODEL_FLAGGED -> "Confirm sensitive action"
        }

        val desc = modelConfirmationReason.ifBlank {
            "AirDive wants to act on \"$targetDesc\". Review the highlighted screen element before allowing."
        }

        return SafetyPrompt(
            id = UUID.randomUUID().toString(),
            title = title,
            description = desc,
            action = action,
            riskCategory = matchedCategory
        )
    }

    private fun findNearbyNode(action: AgentAction, nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        val (x, y) = when (action) {
            is AgentAction.Tap -> action.x to action.y
            is AgentAction.DoubleTap -> action.x to action.y
            is AgentAction.LongPress -> action.x to action.y
            is AgentAction.TypeText -> {
                if (action.targetX != null && action.targetY != null) {
                    action.targetX to action.targetY
                } else {
                    return nodes.firstOrNull { it.focused && it.editable }
                }
            }
            else -> return null
        }

        return nodes.firstOrNull { node ->
            x in node.bounds.left..node.bounds.right &&
                y in node.bounds.top..node.bounds.bottom
        } ?: nodes.minByOrNull { node ->
            val dx = node.bounds.centerX - x
            val dy = node.bounds.centerY - y
            dx * dx + dy * dy
        }?.takeIf { node ->
            val dx = node.bounds.centerX - x
            val dy = node.bounds.centerY - y
            dx * dx + dy * dy <= 90f * 90f
        }
    }

    private fun containsWordOrPhrase(haystack: String, needle: String): Boolean {
        if (' ' in needle) return haystack.contains(needle)
        val regex = Regex("\\b${Regex.escape(needle)}\\b")
        return regex.containsMatchIn(haystack)
    }
}
