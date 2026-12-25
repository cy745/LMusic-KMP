package com.lalilu

import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import kotlin.test.Test
import kotlin.test.assertEquals

class AdaptiveValueTest {
    private fun widthClass(width: Float) =
        WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(widthDp = width, heightDp = 400f)

    @Test
    fun eachBreakpointIncludesItsLowerBound() {
        for ((width, expected) in listOf(
            0f to 1, 599.5f to 1, 600f to 2, 839.5f to 2, 840f to 3,
            1199.5f to 3, 1200f to 4, 1599.5f to 4, 1600f to 5, 2400f to 5,
        )) {
            assertEquals(expected, widthClass(width).selectByWidth(1, 2, 3, 4, 5), "width = $width")
        }
    }

    @Test
    fun missingSizesFallBackToTheNearestSmallerOption() {
        val wide = widthClass(1800f)
        assertEquals(1, wide.selectByWidth(1, null, null, null, null))
        assertEquals(2, wide.selectByWidth(1, 2, null, null, null))
        assertEquals(3, wide.selectByWidth(1, 2, 3, null, null))
        assertEquals(4, wide.selectByWidth(1, null, null, 4, null))
        assertEquals(2, widthClass(980f).selectByWidth(1, 2, null, 4, 5))
        assertEquals(1, widthClass(700f).selectByWidth(1, null, 3, 4, 5))
    }
}
