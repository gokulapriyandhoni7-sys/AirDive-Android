package com.airdive.android.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

/**
 * Optional live MediaProjection screen-stream holder.
 *
 * AirDive primarily captures on-demand via AccessibilityService.takeScreenshot() (API 30+),
 * which avoids repeated consent dialogs. When the user opts into continuous screen streaming,
 * this class manages the single-use MediaProjection token safely for Android 14-16.
 */
object MediaProjectionHolder {

    private var pendingResultCode: Int = Activity.RESULT_CANCELED
    private var pendingDataIntent: Intent? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    @Volatile
    private var latestJpegBase64: String? = null

    @Volatile
    private var latestFrameTimestampMs: Long = 0L

    fun setPendingConsent(resultCode: Int, data: Intent?) {
        if (resultCode == Activity.RESULT_OK && data != null) {
            pendingResultCode = resultCode
            pendingDataIntent = data
        }
    }

    fun hasPendingConsent(): Boolean =
        pendingResultCode == Activity.RESULT_OK && pendingDataIntent != null

    fun startIfConsented(context: Context, widthPx: Int, heightPx: Int, densityDpi: Int): Boolean {
        if (_isActive.value) return true
        val data = pendingDataIntent ?: return false
        if (pendingResultCode != Activity.RESULT_OK) return false

        return runCatching {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mgr.getMediaProjection(pendingResultCode, data) ?: return false
            // Single-use token since Android 14: clear immediately after consumption.
            pendingResultCode = Activity.RESULT_CANCELED
            pendingDataIntent = null

            val targetWidth = (widthPx.coerceAtLeast(360) / 2).coerceIn(360, 720)
            val aspect = heightPx.toFloat() / widthPx.coerceAtLeast(1).toFloat()
            val targetHeight = (targetWidth * aspect).toInt().coerceIn(480, 1440)

            val reader = ImageReader.newInstance(targetWidth, targetHeight, PixelFormat.RGBA_8888, 2)
            val handler = Handler(Looper.getMainLooper())

            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stop()
                }
            }, handler)

            reader.setOnImageAvailableListener({ r ->
                val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                try {
                    val now = System.currentTimeMillis()
                    if (now - latestFrameTimestampMs < 250L) {
                        return@setOnImageAvailableListener
                    }
                    val plane = image.planes.firstOrNull() ?: return@setOnImageAvailableListener
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * targetWidth
                    val rawBitmap = Bitmap.createBitmap(
                        targetWidth + rowPadding / pixelStride,
                        targetHeight,
                        Bitmap.Config.ARGB_8888
                    )
                    rawBitmap.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, targetWidth, targetHeight)
                    if (cropped !== rawBitmap) rawBitmap.recycle()

                    val out = ByteArrayOutputStream()
                    cropped.compress(Bitmap.CompressFormat.JPEG, 70, out)
                    cropped.recycle()
                    latestJpegBase64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    latestFrameTimestampMs = now
                } finally {
                    image.close()
                }
            }, handler)

            val display = projection.createVirtualDisplay(
                "AirDiveStream",
                targetWidth,
                targetHeight,
                densityDpi.coerceAtLeast(160),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )

            mediaProjection = projection
            imageReader = reader
            virtualDisplay = display
            _isActive.value = true
            true
        }.getOrElse {
            stop()
            false
        }
    }

    fun getFreshFrameBase64(maxAgeMs: Long = 1500L): String? {
        if (!_isActive.value) return null
        val frame = latestJpegBase64 ?: return null
        return if (System.currentTimeMillis() - latestFrameTimestampMs <= maxAgeMs) frame else null
    }

    fun stop() {
        _isActive.value = false
        latestJpegBase64 = null
        latestFrameTimestampMs = 0L
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }
}
