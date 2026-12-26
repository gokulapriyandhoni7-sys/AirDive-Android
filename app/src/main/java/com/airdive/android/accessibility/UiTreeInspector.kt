package com.airdive.android.accessibility

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.airdive.android.model.CoordinateMapper
import com.airdive.android.model.UiNodeSnapshot

object UiTreeInspector {

    private const val MAX_NODES = 120
    private const val MAX_DEPTH = 26

    fun collectFromWindows(
        windows: List<AccessibilityWindowInfo>,
        fallbackRoot: AccessibilityNodeInfo?,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): Pair<String, List<UiNodeSnapshot>> {
        val collected = mutableListOf<UiNodeSnapshot>()
        var foregroundPackage = ""

        val appWindows = windows
            .filter { win ->
                win.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                    win.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
            }
            .sortedByDescending { it.isActive }

        if (appWindows.isNotEmpty()) {
            for (win in appWindows) {
                val root = win.root ?: continue
                val pkg = root.packageName?.toString().orEmpty()
                if (foregroundPackage.isEmpty() && win.type == AccessibilityWindowInfo.TYPE_APPLICATION && pkg.isNotBlank()) {
                    foregroundPackage = pkg
                }
                traverse(root, 0, screenWidthPx, screenHeightPx, collected)
                if (collected.size >= MAX_NODES) break
            }
        } else if (fallbackRoot != null) {
            foregroundPackage = fallbackRoot.packageName?.toString().orEmpty()
            traverse(fallbackRoot, 0, screenWidthPx, screenHeightPx, collected)
        }

        return foregroundPackage to collected
    }

    private fun traverse(
        node: AccessibilityNodeInfo,
        depth: Int,
        screenWidthPx: Int,
        screenHeightPx: Int,
        out: MutableList<UiNodeSnapshot>
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_NODES) return
        if (!node.isVisibleToUser) return

        val rect = Rect()
        node.getBoundsInScreen(rect)

        val hasSize = rect.width() > 4 && rect.height() > 4 &&
            rect.right > 0 && rect.bottom > 0 &&
            rect.left < screenWidthPx && rect.top < screenHeightPx

        val rawText = if (node.isPassword) "" else node.text?.toString()?.trim().orEmpty()
        val rawDesc = if (node.isPassword) "" else node.contentDescription?.toString()?.trim().orEmpty()
        val viewId = node.viewIdResourceName?.trim().orEmpty()

        val isInteresting = hasSize && (
            node.isClickable ||
                node.isEditable ||
                node.isScrollable ||
                node.isCheckable ||
                rawText.isNotEmpty() ||
                rawDesc.isNotEmpty()
            )

        if (isInteresting) {
            val normBounds = CoordinateMapper.pixelBoundsToNorm(
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom,
                screenWidthPx = screenWidthPx,
                screenHeightPx = screenHeightPx
            )
            out.add(
                UiNodeSnapshot(
                    index = out.size,
                    className = node.className?.toString().orEmpty(),
                    text = rawText.take(120),
                    contentDescription = rawDesc.take(120),
                    viewId = viewId.take(80),
                    bounds = normBounds,
                    clickable = node.isClickable,
                    editable = node.isEditable,
                    scrollable = node.isScrollable,
                    checked = node.isChecked,
                    focused = node.isFocused,
                    isPassword = node.isPassword
                )
            )
        }

        val count = node.childCount
        for (i in 0 until count) {
            if (out.size >= MAX_NODES) break
            val child = node.getChild(i) ?: continue
            traverse(child, depth + 1, screenWidthPx, screenHeightPx, out)
        }
    }
}
