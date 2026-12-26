package com.airdive.android.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import com.airdive.android.accessibility.AirDiveAccessibilityService
import com.airdive.android.model.InkAnnotation
import com.airdive.android.model.InkThemePreset

class InkOverlayController(private val context: Context) {

    private var windowManager: WindowManager? = null
    private var inkView: InkCanvasView? = null
    private var isAttached = false

    fun show(): Boolean {
        if (isAttached) return true

        val accessService = AirDiveAccessibilityService.instance
        val useApplicationOverlay = Settings.canDrawOverlays(context)
        val windowType = when {
            useApplicationOverlay -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            accessService != null -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else -> return false
        }

        val hostContext: Context = if (windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY && accessService != null) {
            accessService
        } else {
            context
        }

        val wm = hostContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val view = InkCanvasView(hostContext)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        return runCatching {
            wm.addView(view, params)
            windowManager = wm
            inkView = view
            isAttached = true
            true
        }.getOrElse {
            false
        }
    }

    fun hide() {
        if (!isAttached) return
        runCatching {
            inkView?.let { windowManager?.removeViewImmediate(it) }
        }
        inkView = null
        windowManager = null
        isAttached = false
    }

    fun setTheme(preset: InkThemePreset) {
        inkView?.setThemePreset(preset)
    }

    fun renderAnnotations(annotations: List<InkAnnotation>, clearPrevious: Boolean) {
        if (!isAttached && !show()) return
        inkView?.setAnnotations(annotations, clearPrevious)
    }

    fun addTransient(annotation: InkAnnotation) {
        if (!isAttached && !show()) return
        inkView?.addTransientAnnotation(annotation)
    }

    fun showToast(text: String) {
        if (!isAttached && !show()) return
        inkView?.showStatusToast(text)
    }

    fun clearInk() {
        inkView?.clearAll()
    }
}
