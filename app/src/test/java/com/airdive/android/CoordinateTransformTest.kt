package com.airdive.android

import com.airdive.android.model.CoordinateMapper
import org.junit.Assert.assertEquals
import org.junit.Test

class CoordinateTransformTest {

    @Test
    fun `toPixel maps normalized coordinates accurately and clamps bounds`() {
        assertEquals(0f, CoordinateMapper.toPixelX(-50f, 1080), 0.01f)
        assertEquals(540f, CoordinateMapper.toPixelX(500f, 1080), 0.01f)
        assertEquals(1080f, CoordinateMapper.toPixelX(1400f, 1080), 0.01f)

        assertEquals(1200f, CoordinateMapper.toPixelY(500f, 2400), 0.01f)
        assertEquals(2400f, CoordinateMapper.toPixelY(1000f, 2400), 0.01f)
    }

    @Test
    fun `pixelBoundsToNorm normalizes screen bounds into 0 to 1000 space`() {
        val rect = CoordinateMapper.pixelBoundsToNorm(
            left = 270,
            top = 600,
            right = 810,
            bottom = 1200,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )
        assertEquals(250f, rect.left, 0.1f)
        assertEquals(250f, rect.top, 0.1f)
        assertEquals(750f, rect.right, 0.1f)
        assertEquals(500f, rect.bottom, 0.1f)
        assertEquals(500f, rect.centerX, 0.1f)
        assertEquals(375f, rect.centerY, 0.1f)
    }
}
