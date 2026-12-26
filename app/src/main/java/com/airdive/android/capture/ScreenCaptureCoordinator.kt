package com.airdive.android.capture

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.view.WindowManager
import com.airdive.android.accessibility.AirDiveAccessibilityService
import com.airdive.android.model.ScreenSnapshot
import java.io.ByteArrayOutputStream

class ScreenCaptureCoordinator(private val context: Context) {

    fun getDisplaySizePx(): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val bounds = wm.currentWindowMetrics.bounds
        return bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
    }

    suspend fun captureSnapshot(includeImage: Boolean = true): ScreenSnapshot {
        val (widthPx, heightPx) = getDisplaySizePx()
        val service = AirDiveAccessibilityService.instance
        val uiResult = service?.inspectScreenUi(widthPx, heightPx)

        val foregroundPkg = uiResult?.first.orEmpty()
        val uiNodes = uiResult?.second.orEmpty()

        val jpegBase64 = if (!includeImage) {
            null
        } else {
            MediaProjectionHolder.getFreshFrameBase64()
                ?: service?.captureScreenshotBase64()
        }

        val source = when {
            MediaProjectionHolder.getFreshFrameBase64() != null -> "media_projection"
            jpegBase64 != null -> "accessibility_screenshot"
            else -> "ui_tree_only"
        }

        return ScreenSnapshot(
            timestampMs = System.currentTimeMillis(),
            widthPx = widthPx,
            heightPx = heightPx,
            foregroundPackage = foregroundPkg,
            jpegBase64 = jpegBase64,
            uiNodes = uiNodes,
            captureSource = source
        )
    }

    companion object {
        fun encodeBitmapToJpegBase64(bitmap: Bitmap, maxWidthPx: Int = 720, quality: Int = 72): String {
            val scale = if (bitmap.width > maxWidthPx) {
                maxWidthPx.toFloat() / bitmap.width.toFloat()
            } else {
                1f
            }
            val scaled = if (scale < 0.99f) {
                val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, maxWidthPx, targetH, true)
            } else {
                bitmap
            }
            val stream = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            if (scaled !== bitmap) scaled.recycle()
            return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        }
    }
}
