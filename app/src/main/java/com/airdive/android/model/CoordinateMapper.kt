package com.airdive.android.model

object CoordinateMapper {
    const val NORM_MAX = 1000f

    fun clampNorm(value: Float): Float = value.coerceIn(0f, NORM_MAX)

    fun toPixelX(normX: Float, screenWidthPx: Int): Float {
        if (screenWidthPx <= 0) return 0f
        return (clampNorm(normX) / NORM_MAX) * screenWidthPx.toFloat()
    }

    fun toPixelY(normY: Float, screenHeightPx: Int): Float {
        if (screenHeightPx <= 0) return 0f
        return (clampNorm(normY) / NORM_MAX) * screenHeightPx.toFloat()
    }

    fun toPixelRadius(normRadius: Float, screenWidthPx: Int, screenHeightPx: Int): Float {
        val minDim = minOf(screenWidthPx, screenHeightPx).coerceAtLeast(1)
        return (normRadius.coerceIn(4f, NORM_MAX) / NORM_MAX) * minDim.toFloat()
    }

    fun toNormX(pixelX: Int, screenWidthPx: Int): Float {
        if (screenWidthPx <= 0) return 0f
        return ((pixelX.toFloat() / screenWidthPx.toFloat()) * NORM_MAX).coerceIn(0f, NORM_MAX)
    }

    fun toNormY(pixelY: Int, screenHeightPx: Int): Float {
        if (screenHeightPx <= 0) return 0f
        return ((pixelY.toFloat() / screenHeightPx.toFloat()) * NORM_MAX).coerceIn(0f, NORM_MAX)
    }

    fun pixelBoundsToNorm(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): NormRect {
        val nl = toNormX(left, screenWidthPx)
        val nt = toNormY(top, screenHeightPx)
        val nr = toNormX(right, screenWidthPx).coerceAtLeast(nl)
        val nb = toNormY(bottom, screenHeightPx).coerceAtLeast(nt)
        return NormRect(nl, nt, nr, nb)
    }
}
