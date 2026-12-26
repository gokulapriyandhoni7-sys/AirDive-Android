package com.airdive.android.ai

import com.airdive.android.model.AgentAction
import com.airdive.android.model.AgentStepResponse
import com.airdive.android.model.CoordinateMapper.clampNorm
import com.airdive.android.model.GlobalActionKind
import com.airdive.android.model.InkAnnotation
import com.airdive.android.model.NormPoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.UUID

object AgentResponseParser {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(rawText: String): Result<AgentStepResponse> {
        val extracted = extractJsonObject(rawText)
            ?: return Result.failure(IllegalArgumentException("No JSON object found in model output"))

        return runCatching {
            val obj = lenientJson.parseToJsonElement(extracted).jsonObject
            parseFromObject(obj)
        }
    }

    fun parseFromObject(obj: JsonObject): AgentStepResponse {
        val thought = obj.str("thought")
        val replyText = obj.str("reply_text").ifBlank { obj.str("replyText") }
        val clearPrevious = obj.bool("clear_previous_ink") ?: obj.bool("clearPreviousInk") ?: true
        val requiresConfirmation = obj.bool("requires_confirmation")
            ?: obj.bool("requiresUserConfirmation")
            ?: false
        val confirmationReason = obj.str("confirmation_reason")
            .ifBlank { obj.str("confirmationReason") }
        val isComplete = obj.bool("is_complete") ?: obj.bool("isComplete") ?: false

        val annotations = obj["annotations"]?.let { elem ->
            runCatching { elem.jsonArray.mapNotNull { parseAnnotation(it) } }.getOrDefault(emptyList())
        } ?: emptyList()

        val actions = obj["actions"]?.let { elem ->
            runCatching { elem.jsonArray.mapNotNull { parseAction(it) } }.getOrDefault(emptyList())
        } ?: emptyList()

        val doneFromAction = actions.any { it is AgentAction.Done }
        return AgentStepResponse(
            thought = thought,
            replyText = replyText,
            annotations = annotations,
            clearPreviousInk = clearPrevious,
            actions = actions,
            requiresUserConfirmation = requiresConfirmation,
            confirmationReason = confirmationReason,
            isComplete = isComplete || doneFromAction
        )
    }

    private fun parseAnnotation(elem: JsonElement): InkAnnotation? {
        val obj = elem as? JsonObject ?: return null
        val type = obj.str("type").ifBlank { obj.str("kind") }.lowercase()
        val id = obj.str("id").ifBlank { UUID.randomUUID().toString() }
        val colorHex = obj.str("color_hex").ifBlank { obj.str("colorHex") }.ifBlank { null }
        val ttlMs = (obj.long("ttl_ms") ?: obj.long("ttlMs") ?: 8000L).coerceIn(500L, 60000L)
        val label = obj.str("label")

        return when (type) {
            "circle", "ring" -> {
                val cx = obj.float("cx") ?: obj.float("x") ?: return null
                val cy = obj.float("cy") ?: obj.float("y") ?: return null
                val radius = (obj.float("radius") ?: obj.float("r") ?: 45f).coerceIn(10f, 400f)
                InkAnnotation.Circle(
                    id = id,
                    cx = clampNorm(cx),
                    cy = clampNorm(cy),
                    radius = radius,
                    label = label,
                    colorHex = colorHex,
                    ttlMs = ttlMs
                )
            }
            "box", "rect", "highlight" -> {
                val left = obj.float("left") ?: obj.float("x1") ?: return null
                val top = obj.float("top") ?: obj.float("y1") ?: return null
                val right = obj.float("right") ?: obj.float("x2") ?: return null
                val bottom = obj.float("bottom") ?: obj.float("y2") ?: return null
                val nl = clampNorm(minOf(left, right))
                val nr = clampNorm(maxOf(left, right))
                val nt = clampNorm(minOf(top, bottom))
                val nb = clampNorm(maxOf(top, bottom))
                InkAnnotation.Box(
                    id = id,
                    left = nl,
                    top = nt,
                    right = nr,
                    bottom = nb,
                    label = label,
                    colorHex = colorHex,
                    ttlMs = ttlMs
                )
            }
            "arrow", "pointer" -> {
                val fromX = obj.float("from_x") ?: obj.float("fromX") ?: obj.float("x1") ?: return null
                val fromY = obj.float("from_y") ?: obj.float("fromY") ?: obj.float("y1") ?: return null
                val toX = obj.float("to_x") ?: obj.float("toX") ?: obj.float("x2") ?: return null
                val toY = obj.float("to_y") ?: obj.float("toY") ?: obj.float("y2") ?: return null
                InkAnnotation.Arrow(
                    id = id,
                    fromX = clampNorm(fromX),
                    fromY = clampNorm(fromY),
                    toX = clampNorm(toX),
                    toY = clampNorm(toY),
                    label = label,
                    colorHex = colorHex,
                    ttlMs = ttlMs
                )
            }
            "tap_ripple", "ripple" -> {
                val x = obj.float("x") ?: return null
                val y = obj.float("y") ?: return null
                InkAnnotation.TapRipple(
                    id = id,
                    x = clampNorm(x),
                    y = clampNorm(y),
                    label = label,
                    colorHex = colorHex,
                    ttlMs = ttlMs.coerceAtMost(2500L)
                )
            }
            "swipe_trail", "swipe" -> {
                val fromX = obj.float("from_x") ?: obj.float("fromX") ?: return null
                val fromY = obj.float("from_y") ?: obj.float("fromY") ?: return null
                val toX = obj.float("to_x") ?: obj.float("toX") ?: return null
                val toY = obj.float("to_y") ?: obj.float("toY") ?: return null
                InkAnnotation.SwipeTrail(
                    id = id,
                    fromX = clampNorm(fromX),
                    fromY = clampNorm(fromY),
                    toX = clampNorm(toX),
                    toY = clampNorm(toY),
                    colorHex = colorHex,
                    ttlMs = ttlMs.coerceAtMost(3000L)
                )
            }
            "stroke_path", "path", "freehand" -> {
                val ptsArray = obj["points"] as? JsonArray ?: return null
                val pts = ptsArray.mapNotNull { ptElem ->
                    val pt = ptElem as? JsonObject ?: return@mapNotNull null
                    val x = pt.float("x") ?: return@mapNotNull null
                    val y = pt.float("y") ?: return@mapNotNull null
                    NormPoint(clampNorm(x), clampNorm(y))
                }
                if (pts.size < 2) return null
                InkAnnotation.StrokePath(
                    id = id,
                    points = pts,
                    label = label,
                    colorHex = colorHex,
                    ttlMs = ttlMs
                )
            }
            "callout", "note", "text" -> {
                val x = obj.float("x") ?: 500f
                val y = obj.float("y") ?: 220f
                val text = obj.str("text").ifBlank { label }
                if (text.isBlank()) return null
                InkAnnotation.Callout(
                    id = id,
                    x = clampNorm(x),
                    y = clampNorm(y),
                    text = text,
                    colorHex = colorHex,
                    ttlMs = ttlMs
                )
            }
            else -> null
        }
    }

    private fun parseAction(elem: JsonElement): AgentAction? {
        val obj = elem as? JsonObject ?: return null
        val type = obj.str("type").ifBlank { obj.str("action_type") }.lowercase()
        val reason = obj.str("reason")
        val targetLabel = obj.str("target_label").ifBlank { obj.str("targetLabel") }

        return when (type) {
            "tap", "click" -> {
                val x = obj.float("x") ?: return null
                val y = obj.float("y") ?: return null
                AgentAction.Tap(clampNorm(x), clampNorm(y), targetLabel, reason)
            }
            "double_tap", "double_click" -> {
                val x = obj.float("x") ?: return null
                val y = obj.float("y") ?: return null
                AgentAction.DoubleTap(clampNorm(x), clampNorm(y), targetLabel, reason)
            }
            "long_press", "long_click" -> {
                val x = obj.float("x") ?: return null
                val y = obj.float("y") ?: return null
                val dur = (obj.long("duration_ms") ?: obj.long("durationMs") ?: 650L).coerceIn(300L, 3000L)
                AgentAction.LongPress(clampNorm(x), clampNorm(y), dur, targetLabel, reason)
            }
            "swipe", "scroll" -> {
                val fromX = obj.float("from_x") ?: obj.float("fromX") ?: 500f
                val fromY = obj.float("from_y") ?: obj.float("fromY") ?: 750f
                val toX = obj.float("to_x") ?: obj.float("toX") ?: 500f
                val toY = obj.float("to_y") ?: obj.float("toY") ?: 250f
                val dur = (obj.long("duration_ms") ?: obj.long("durationMs") ?: 350L).coerceIn(100L, 2000L)
                AgentAction.Swipe(clampNorm(fromX), clampNorm(fromY), clampNorm(toX), clampNorm(toY), dur, reason)
            }
            "type_text", "type", "input" -> {
                val text = obj.str("text")
                if (text.isEmpty()) return null
                val tx = obj.float("target_x") ?: obj.float("targetX")
                val ty = obj.float("target_y") ?: obj.float("targetY")
                val submit = obj.bool("submit") ?: false
                AgentAction.TypeText(
                    text = text,
                    targetX = tx?.let(::clampNorm),
                    targetY = ty?.let(::clampNorm),
                    submit = submit,
                    targetLabel = targetLabel,
                    reason = reason
                )
            }
            "global_action", "key", "nav" -> {
                val actionName = obj.str("action").ifBlank { obj.str("key") }.uppercase()
                val kind = runCatching { GlobalActionKind.valueOf(actionName) }.getOrNull() ?: return null
                AgentAction.GlobalKey(kind, reason)
            }
            "launch_app", "open_app" -> {
                val query = obj.str("app_query").ifBlank { obj.str("appQuery") }.ifBlank { obj.str("app") }
                if (query.isBlank()) return null
                AgentAction.LaunchApp(query, reason)
            }
            "wait", "sleep" -> {
                val dur = (obj.long("duration_ms") ?: obj.long("durationMs") ?: 1000L).coerceIn(100L, 10000L)
                AgentAction.Wait(dur, reason)
            }
            "done", "finish" -> {
                val summary = obj.str("summary").ifBlank { reason }.ifBlank { "Task completed" }
                AgentAction.Done(summary, reason)
            }
            else -> null
        }
    }

    internal fun extractJsonObject(raw: String): String? {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        if (firstBrace == -1 || lastBrace <= firstBrace) return null
        return trimmed.substring(firstBrace, lastBrace + 1)
    }

    private fun JsonObject.str(key: String): String =
        this[key]?.let { if (it is kotlinx.serialization.json.JsonNull) "" else runCatching { it.jsonPrimitive.content }.getOrDefault("") }
            ?: ""

    private fun JsonObject.bool(key: String): Boolean? =
        this[key]?.let { runCatching { it.jsonPrimitive.booleanOrNull }.getOrNull() }

    private fun JsonObject.float(key: String): Float? =
        this[key]?.let { runCatching { it.jsonPrimitive.floatOrNull }.getOrNull() }

    private fun JsonObject.long(key: String): Long? =
        this[key]?.let { runCatching { it.jsonPrimitive.longOrNull }.getOrNull() }
}
