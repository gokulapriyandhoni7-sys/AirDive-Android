package com.airdive.android.accessibility

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.airdive.android.capture.ScreenCaptureCoordinator
import com.airdive.android.model.ActionSpeed
import com.airdive.android.model.AgentAction
import com.airdive.android.model.CoordinateMapper
import com.airdive.android.model.InkAnnotation
import com.airdive.android.overlay.InkOverlayController
import kotlinx.coroutines.delay
import java.util.UUID

data class ActionExecutionResult(
    val success: Boolean,
    val summary: String
)

class ActionExecutor(
    private val context: Context,
    private val captureCoordinator: ScreenCaptureCoordinator,
    private val inkOverlay: InkOverlayController
) {

    suspend fun execute(action: AgentAction, speed: ActionSpeed): ActionExecutionResult {
        val service = AirDiveAccessibilityService.instance
        val (widthPx, heightPx) = captureCoordinator.getDisplaySizePx()

        return when (action) {
            is AgentAction.Tap -> {
                if (service == null) return notConnectedResult("tap")
                val px = CoordinateMapper.toPixelX(action.x, widthPx)
                val py = CoordinateMapper.toPixelY(action.y, heightPx)
                inkOverlay.addTransient(
                    InkAnnotation.TapRipple(
                        id = UUID.randomUUID().toString(),
                        x = action.x,
                        y = action.y,
                        label = action.targetLabel
                    )
                )
                val ok = service.tapPx(px, py, speed.tapHoldMs)
                ActionExecutionResult(ok, if (ok) "Tapped ${action.targetLabel.ifBlank { "(${action.x.toInt()}, ${action.y.toInt()})" }}" else "Tap cancelled")
            }

            is AgentAction.DoubleTap -> {
                if (service == null) return notConnectedResult("double-tap")
                val px = CoordinateMapper.toPixelX(action.x, widthPx)
                val py = CoordinateMapper.toPixelY(action.y, heightPx)
                inkOverlay.addTransient(
                    InkAnnotation.TapRipple(
                        id = UUID.randomUUID().toString(),
                        x = action.x,
                        y = action.y,
                        label = action.targetLabel
                    )
                )
                val ok = service.doubleTapPx(px, py)
                ActionExecutionResult(ok, if (ok) "Double-tapped ${action.targetLabel}" else "Double-tap cancelled")
            }

            is AgentAction.LongPress -> {
                if (service == null) return notConnectedResult("long-press")
                val px = CoordinateMapper.toPixelX(action.x, widthPx)
                val py = CoordinateMapper.toPixelY(action.y, heightPx)
                inkOverlay.addTransient(
                    InkAnnotation.TapRipple(
                        id = UUID.randomUUID().toString(),
                        x = action.x,
                        y = action.y,
                        label = action.targetLabel
                    )
                )
                val ok = service.longPressPx(px, py, action.durationMs)
                ActionExecutionResult(ok, if (ok) "Long-pressed ${action.targetLabel}" else "Long-press cancelled")
            }

            is AgentAction.Swipe -> {
                if (service == null) return notConnectedResult("swipe")
                val x1 = CoordinateMapper.toPixelX(action.fromX, widthPx)
                val y1 = CoordinateMapper.toPixelY(action.fromY, heightPx)
                val x2 = CoordinateMapper.toPixelX(action.toX, widthPx)
                val y2 = CoordinateMapper.toPixelY(action.toY, heightPx)
                inkOverlay.addTransient(
                    InkAnnotation.SwipeTrail(
                        id = UUID.randomUUID().toString(),
                        fromX = action.fromX,
                        fromY = action.fromY,
                        toX = action.toX,
                        toY = action.toY
                    )
                )
                val ok = service.swipePx(x1, y1, x2, y2, speed.swipeDurationMs)
                ActionExecutionResult(ok, if (ok) "Swiped screen" else "Swipe cancelled")
            }

            is AgentAction.TypeText -> {
                if (service == null) return notConnectedResult("type text")
                if (action.targetX != null && action.targetY != null) {
                    val tx = CoordinateMapper.toPixelX(action.targetX, widthPx)
                    val ty = CoordinateMapper.toPixelY(action.targetY, heightPx)
                    inkOverlay.addTransient(
                        InkAnnotation.TapRipple(
                            id = UUID.randomUUID().toString(),
                            x = action.targetX,
                            y = action.targetY,
                            label = "Focus input"
                        )
                    )
                    service.tapPx(tx, ty, speed.tapHoldMs)
                    delay(180L)
                }
                val ok = service.inputText(
                    text = action.text,
                    targetNormX = action.targetX,
                    targetNormY = action.targetY,
                    screenWidthPx = widthPx,
                    screenHeightPx = heightPx,
                    submit = action.submit
                )
                ActionExecutionResult(ok, if (ok) "Typed \"${action.text.take(24)}\"" else "No editable field found")
            }

            is AgentAction.GlobalKey -> {
                if (service == null) return notConnectedResult("navigation key")
                val ok = service.performNavAction(action.action)
                ActionExecutionResult(ok, "Performed ${action.action.name}")
            }

            is AgentAction.LaunchApp -> {
                val launched = launchAppByQuery(action.appQuery)
                ActionExecutionResult(
                    launched,
                    if (launched) "Opened ${action.appQuery}" else "Could not find app \"${action.appQuery}\""
                )
            }

            is AgentAction.Wait -> {
                delay(action.durationMs.coerceIn(100L, 6000L))
                ActionExecutionResult(true, "Waited ${action.durationMs}ms")
            }

            is AgentAction.Done -> {
                ActionExecutionResult(true, action.summary)
            }
        }
    }

    private fun launchAppByQuery(query: String): Boolean {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
        val needle = query.trim().lowercase()
        val match = apps.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().lowercase()
            val pkg = info.activityInfo.packageName.lowercase()
            label == needle || pkg == needle
        } ?: apps.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().lowercase()
            val pkg = info.activityInfo.packageName.lowercase()
            label.contains(needle) || pkg.contains(needle)
        } ?: return false

        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launch)
            true
        }.getOrDefault(false)
    }

    private fun notConnectedResult(op: String): ActionExecutionResult =
        ActionExecutionResult(
            success = false,
            summary = "Enable AirDive Accessibility Service in Android Settings to $op."
        )
}
