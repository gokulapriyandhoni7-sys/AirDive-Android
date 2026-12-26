package com.airdive.android.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import com.airdive.android.model.CoordinateMapper
import com.airdive.android.model.InkAnnotation
import com.airdive.android.model.InkThemePreset
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class InkCanvasView(context: Context) : View(context) {

    private data class ActiveAnnotation(
        val annotation: InkAnnotation,
        val createdAtMs: Long
    )

    private val activeAnnotations = mutableListOf<ActiveAnnotation>()
    private var themePreset: InkThemePreset = InkThemePreset.SKY_CYAN
    private var statusToastText: String = ""
    private var statusToastUntilMs: Long = 0L

    private val density = resources.displayMetrics.density

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(232, 11, 18, 32)
    }

    private val labelBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
    }

    private val labelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val toastTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(255, 241, 245, 249)
        textSize = 13.5f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }

    private val path = Path()
    private val subPath = Path()
    private val pathMeasure = PathMeasure()
    private val rectF = RectF()

    fun setThemePreset(preset: InkThemePreset) {
        themePreset = preset
        postInvalidateOnAnimation()
    }

    fun setAnnotations(annotations: List<InkAnnotation>, clearPrevious: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (clearPrevious) {
            activeAnnotations.clear()
        } else {
            val incomingIds = annotations.map { it.id }.toSet()
            activeAnnotations.removeAll { it.annotation.id in incomingIds }
        }
        annotations.forEach { item ->
            activeAnnotations.add(ActiveAnnotation(item, now))
        }
        postInvalidateOnAnimation()
    }

    fun addTransientAnnotation(annotation: InkAnnotation) {
        val now = SystemClock.uptimeMillis()
        activeAnnotations.removeAll { it.annotation.id == annotation.id }
        activeAnnotations.add(ActiveAnnotation(annotation, now))
        postInvalidateOnAnimation()
    }

    fun showStatusToast(text: String, durationMs: Long = 5500L) {
        statusToastText = text.trim()
        statusToastUntilMs = if (statusToastText.isEmpty()) 0L else SystemClock.uptimeMillis() + durationMs
        postInvalidateOnAnimation()
    }

    fun clearAll() {
        activeAnnotations.clear()
        statusToastText = ""
        statusToastUntilMs = 0L
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        val now = SystemClock.uptimeMillis()
        activeAnnotations.removeAll { now - it.createdAtMs >= it.annotation.ttlMs }

        var keepAnimating = false

        for (entry in activeAnnotations) {
            val elapsed = now - entry.createdAtMs
            val ttl = entry.annotation.ttlMs.coerceAtLeast(500L)
            val fadeAlpha = if (elapsed > ttl - 260L) {
                ((ttl - elapsed).coerceAtLeast(0L) / 260f).coerceIn(0f, 1f)
            } else {
                1f
            }
            if (elapsed < 900L || elapsed > ttl - 300L || entry.annotation is InkAnnotation.TapRipple || entry.annotation is InkAnnotation.SwipeTrail) {
                keepAnimating = true
            }

            val baseColor = parseColorOrDefault(entry.annotation.colorHex, themePreset.primaryHex)
            val accentColor = parseColorOrDefault(null, themePreset.accentHex)

            when (val ann = entry.annotation) {
                is InkAnnotation.Circle -> drawCircle(canvas, ann, w, h, elapsed, fadeAlpha, baseColor)
                is InkAnnotation.Box -> drawBox(canvas, ann, w, h, elapsed, fadeAlpha, baseColor)
                is InkAnnotation.Arrow -> drawArrow(canvas, ann, w, h, elapsed, fadeAlpha, accentColor)
                is InkAnnotation.TapRipple -> drawTapRipple(canvas, ann, w, h, elapsed, ttl, accentColor)
                is InkAnnotation.SwipeTrail -> drawSwipeTrail(canvas, ann, w, h, elapsed, ttl, baseColor)
                is InkAnnotation.StrokePath -> drawStrokePath(canvas, ann, w, h, elapsed, fadeAlpha, accentColor)
                is InkAnnotation.Callout -> drawCallout(canvas, ann, w, h, elapsed, fadeAlpha, baseColor)
            }
        }

        if (statusToastText.isNotEmpty()) {
            if (now < statusToastUntilMs) {
                val toastAlpha = if (statusToastUntilMs - now < 280L) {
                    ((statusToastUntilMs - now) / 280f).coerceIn(0f, 1f)
                } else 1f
                drawBottomToast(canvas, statusToastText, w, h, toastAlpha)
                if (statusToastUntilMs - now < 320L) keepAnimating = true
            } else {
                statusToastText = ""
            }
        }

        if (keepAnimating || activeAnnotations.isNotEmpty()) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawCircle(
        canvas: Canvas,
        ann: InkAnnotation.Circle,
        w: Int,
        h: Int,
        elapsedMs: Long,
        fadeAlpha: Float,
        color: Int
    ) {
        val cx = CoordinateMapper.toPixelX(ann.cx, w)
        val cy = CoordinateMapper.toPixelY(ann.cy, h)
        val r = CoordinateMapper.toPixelRadius(ann.radius, w, h)
        val sweep = ((elapsedMs / 260f).coerceIn(0.05f, 1f)) * 360f

        glowPaint.color = withAlpha(color, (80 * fadeAlpha).toInt())
        glowPaint.strokeWidth = 9f * density
        glowPaint.pathEffect = null

        strokePaint.color = withAlpha(color, (245 * fadeAlpha).toInt())
        strokePaint.strokeWidth = 3.2f * density
        strokePaint.pathEffect = null

        rectF.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(rectF, -90f, sweep, false, glowPaint)
        canvas.drawArc(rectF, -90f, sweep, false, strokePaint)

        if (ann.label.isNotBlank()) {
            val labelY = if (cy - r > 56f * density) cy - r - 18f * density else cy + r + 26f * density
            drawPillLabel(canvas, ann.label, cx, labelY, w, h, fadeAlpha, color)
        }
    }

    private fun drawBox(
        canvas: Canvas,
        ann: InkAnnotation.Box,
        w: Int,
        h: Int,
        elapsedMs: Long,
        fadeAlpha: Float,
        color: Int
    ) {
        val l = CoordinateMapper.toPixelX(ann.left, w)
        val t = CoordinateMapper.toPixelY(ann.top, h)
        val r = CoordinateMapper.toPixelX(ann.right, w)
        val b = CoordinateMapper.toPixelY(ann.bottom, h)
        val grow = (elapsedMs / 180f).coerceIn(0.2f, 1f)
        val pad = 4f * density * grow
        rectF.set(l - pad, t - pad, r + pad, b + pad)

        val corner = 12f * density

        fillPaint.color = withAlpha(color, (26 * fadeAlpha).toInt())
        canvas.drawRoundRect(rectF, corner, corner, fillPaint)

        glowPaint.color = withAlpha(color, (75 * fadeAlpha).toInt())
        glowPaint.strokeWidth = 7f * density
        glowPaint.pathEffect = null
        canvas.drawRoundRect(rectF, corner, corner, glowPaint)

        strokePaint.color = withAlpha(color, (245 * fadeAlpha).toInt())
        strokePaint.strokeWidth = 2.6f * density
        strokePaint.pathEffect = null
        canvas.drawRoundRect(rectF, corner, corner, strokePaint)

        if (ann.label.isNotBlank()) {
            val labelX = ((l + r) / 2f).coerceIn(80f * density, w - 80f * density)
            val labelY = if (t > 56f * density) t - 20f * density else b + 24f * density
            drawPillLabel(canvas, ann.label, labelX, labelY, w, h, fadeAlpha, color)
        }
    }

    private fun drawArrow(
        canvas: Canvas,
        ann: InkAnnotation.Arrow,
        w: Int,
        h: Int,
        elapsedMs: Long,
        fadeAlpha: Float,
        color: Int
    ) {
        val x1 = CoordinateMapper.toPixelX(ann.fromX, w)
        val y1 = CoordinateMapper.toPixelY(ann.fromY, h)
        val x2 = CoordinateMapper.toPixelX(ann.toX, w)
        val y2 = CoordinateMapper.toPixelY(ann.toY, h)
        val progress = (elapsedMs / 240f).coerceIn(0.05f, 1f)

        val curX = x1 + (x2 - x1) * progress
        val curY = y1 + (y2 - y1) * progress

        glowPaint.color = withAlpha(color, (85 * fadeAlpha).toInt())
        glowPaint.strokeWidth = 8.5f * density
        glowPaint.pathEffect = null
        canvas.drawLine(x1, y1, curX, curY, glowPaint)

        strokePaint.color = withAlpha(color, (250 * fadeAlpha).toInt())
        strokePaint.strokeWidth = 3.4f * density
        strokePaint.pathEffect = null
        canvas.drawLine(x1, y1, curX, curY, strokePaint)

        if (progress > 0.35f) {
            val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
            val headLen = 14f * density
            val spread = PI / 6.0
            val hx1 = curX - (headLen * cos(angle - spread)).toFloat()
            val hy1 = curY - (headLen * sin(angle - spread)).toFloat()
            val hx2 = curX - (headLen * cos(angle + spread)).toFloat()
            val hy2 = curY - (headLen * sin(angle + spread)).toFloat()
            path.reset()
            path.moveTo(curX, curY)
            path.lineTo(hx1, hy1)
            path.lineTo(hx2, hy2)
            path.close()
            fillPaint.color = withAlpha(color, (250 * fadeAlpha).toInt())
            canvas.drawPath(path, fillPaint)
        }

        if (ann.label.isNotBlank()) {
            drawPillLabel(canvas, ann.label, x1, y1 - 18f * density, w, h, fadeAlpha, color)
        }
    }

    private fun drawTapRipple(
        canvas: Canvas,
        ann: InkAnnotation.TapRipple,
        w: Int,
        h: Int,
        elapsedMs: Long,
        ttlMs: Long,
        color: Int
    ) {
        val cx = CoordinateMapper.toPixelX(ann.x, w)
        val cy = CoordinateMapper.toPixelY(ann.y, h)
        val t = (elapsedMs.toFloat() / ttlMs.toFloat()).coerceIn(0f, 1f)
        val alpha = (1f - t).coerceIn(0f, 1f)

        val maxRadius = 42f * density
        val r1 = 8f * density + maxRadius * t
        val r2 = 6f * density + maxRadius * (t * 0.65f)

        strokePaint.pathEffect = null
        strokePaint.strokeWidth = 3f * density
        strokePaint.color = withAlpha(color, (220 * alpha).toInt())
        canvas.drawCircle(cx, cy, r1, strokePaint)

        strokePaint.strokeWidth = 2f * density
        strokePaint.color = withAlpha(color, (165 * alpha).toInt())
        canvas.drawCircle(cx, cy, r2, strokePaint)

        fillPaint.color = withAlpha(color, (235 * alpha).toInt())
        canvas.drawCircle(cx, cy, 7f * density * (1f - t * 0.5f), fillPaint)

        if (ann.label.isNotBlank() && alpha > 0.25f) {
            drawPillLabel(canvas, ann.label, cx, cy - 32f * density, w, h, alpha, color)
        }
    }

    private fun drawSwipeTrail(
        canvas: Canvas,
        ann: InkAnnotation.SwipeTrail,
        w: Int,
        h: Int,
        elapsedMs: Long,
        ttlMs: Long,
        color: Int
    ) {
        val x1 = CoordinateMapper.toPixelX(ann.fromX, w)
        val y1 = CoordinateMapper.toPixelY(ann.fromY, h)
        val x2 = CoordinateMapper.toPixelX(ann.toX, w)
        val y2 = CoordinateMapper.toPixelY(ann.toY, h)
        val t = (elapsedMs.toFloat() / ttlMs.toFloat()).coerceIn(0f, 1f)
        val alpha = if (t > 0.7f) ((1f - t) / 0.3f).coerceIn(0f, 1f) else 1f

        strokePaint.color = withAlpha(color, (215 * alpha).toInt())
        strokePaint.strokeWidth = 3.2f * density
        strokePaint.pathEffect = DashPathEffect(floatArrayOf(14f * density, 10f * density), -elapsedMs * 0.08f)
        canvas.drawLine(x1, y1, x2, y2, strokePaint)
        strokePaint.pathEffect = null

        val headT = (t * 1.4f).coerceIn(0f, 1f)
        val hx = x1 + (x2 - x1) * headT
        val hy = y1 + (y2 - y1) * headT
        fillPaint.color = withAlpha(color, (245 * alpha).toInt())
        canvas.drawCircle(hx, hy, 8f * density, fillPaint)
    }

    private fun drawStrokePath(
        canvas: Canvas,
        ann: InkAnnotation.StrokePath,
        w: Int,
        h: Int,
        elapsedMs: Long,
        fadeAlpha: Float,
        color: Int
    ) {
        if (ann.points.size < 2) return
        path.reset()
        val first = ann.points.first()
        path.moveTo(CoordinateMapper.toPixelX(first.x, w), CoordinateMapper.toPixelY(first.y, h))
        for (i in 1 until ann.points.size) {
            val pt = ann.points[i]
            path.lineTo(CoordinateMapper.toPixelX(pt.x, w), CoordinateMapper.toPixelY(pt.y, h))
        }

        pathMeasure.setPath(path, false)
        val totalLen = pathMeasure.length
        val progress = (elapsedMs / 360f).coerceIn(0.05f, 1f)
        subPath.reset()
        pathMeasure.getSegment(0f, totalLen * progress, subPath, true)

        glowPaint.color = withAlpha(color, (80 * fadeAlpha).toInt())
        glowPaint.strokeWidth = 8f * density
        glowPaint.pathEffect = null
        canvas.drawPath(subPath, glowPaint)

        strokePaint.color = withAlpha(color, (245 * fadeAlpha).toInt())
        strokePaint.strokeWidth = 3.2f * density
        strokePaint.pathEffect = null
        canvas.drawPath(subPath, strokePaint)

        if (ann.label.isNotBlank()) {
            val anchor = ann.points.first()
            drawPillLabel(
                canvas,
                ann.label,
                CoordinateMapper.toPixelX(anchor.x, w),
                CoordinateMapper.toPixelY(anchor.y, h) - 22f * density,
                w,
                h,
                fadeAlpha,
                color
            )
        }
    }

    private fun drawCallout(
        canvas: Canvas,
        ann: InkAnnotation.Callout,
        w: Int,
        h: Int,
        elapsedMs: Long,
        fadeAlpha: Float,
        color: Int
    ) {
        val alpha = fadeAlpha * (elapsedMs / 160f).coerceIn(0f, 1f)
        val cx = CoordinateMapper.toPixelX(ann.x, w)
        val cy = CoordinateMapper.toPixelY(ann.y, h)
        drawPillLabel(canvas, ann.text, cx, cy, w, h, alpha, color)
    }

    private fun drawPillLabel(
        canvas: Canvas,
        rawText: String,
        anchorX: Float,
        anchorY: Float,
        w: Int,
        h: Int,
        alpha: Float,
        borderColor: Int
    ) {
        val text = rawText.trim().take(52)
        if (text.isEmpty()) return
        val padH = 12f * density
        val padV = 7f * density
        val textWidth = labelTextPaint.measureText(text)
        val fm = labelTextPaint.fontMetrics
        val textHeight = fm.descent - fm.ascent

        val pillW = (textWidth + padH * 2).coerceAtMost(w * 0.86f)
        val pillH = textHeight + padV * 2

        val left = (anchorX - pillW / 2f).coerceIn(12f * density, (w - pillW - 12f * density).coerceAtLeast(12f * density))
        val top = (anchorY - pillH / 2f).coerceIn(32f * density, (h - pillH - 24f * density).coerceAtLeast(32f * density))
        rectF.set(left, top, left + pillW, top + pillH)

        labelBgPaint.color = Color.argb((232 * alpha).toInt(), 10, 16, 30)
        canvas.drawRoundRect(rectF, pillH / 2f, pillH / 2f, labelBgPaint)

        labelBorderPaint.color = withAlpha(borderColor, (220 * alpha).toInt())
        canvas.drawRoundRect(rectF, pillH / 2f, pillH / 2f, labelBorderPaint)

        labelTextPaint.color = Color.argb((255 * alpha).toInt(), 248, 250, 252)
        val baseline = top + padV - fm.ascent
        canvas.drawText(text, left + padH, baseline, labelTextPaint)
    }

    private fun drawBottomToast(canvas: Canvas, text: String, w: Int, h: Int, alpha: Float) {
        val maxW = (w - 48f * density).coerceAtLeast(160f)
        val lines = wrapText(text, toastTextPaint, maxW - 28f * density).take(3)
        if (lines.isEmpty()) return

        val fm = toastTextPaint.fontMetrics
        val lineH = (fm.descent - fm.ascent) + 3f * density
        val longest = lines.maxOf { toastTextPaint.measureText(it) }
        val boxW = (longest + 32f * density).coerceAtMost(maxW)
        val boxH = lines.size * lineH + 20f * density

        val left = (w - boxW) / 2f
        val bottom = h - 78f * density
        val top = bottom - boxH
        rectF.set(left, top, left + boxW, bottom)

        labelBgPaint.color = Color.argb((235 * alpha).toInt(), 10, 16, 30)
        canvas.drawRoundRect(rectF, 18f * density, 18f * density, labelBgPaint)

        val borderCol = parseColorOrDefault(null, themePreset.primaryHex)
        labelBorderPaint.color = withAlpha(borderCol, (210 * alpha).toInt())
        canvas.drawRoundRect(rectF, 18f * density, 18f * density, labelBorderPaint)

        toastTextPaint.color = Color.argb((255 * alpha).toInt(), 241, 245, 249)
        var y = top + 12f * density - fm.ascent
        for (line in lines) {
            canvas.drawText(line, left + 16f * density, y, toastTextPaint)
            y += lineH
        }
    }

    private fun wrapText(text: String, paint: Paint, maxLineWidth: Float): List<String> {
        val words = text.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxLineWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    private fun parseColorOrDefault(rawHex: String?, fallbackHex: String): Int {
        if (!rawHex.isNullOrBlank()) {
            val parsed = runCatching { Color.parseColor(rawHex) }.getOrNull()
            if (parsed != null) return parsed
        }
        return runCatching { Color.parseColor(fallbackHex) }.getOrDefault(Color.CYAN)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }
}
