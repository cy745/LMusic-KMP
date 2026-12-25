package com.lalilu.component.waterfall

import kotlin.test.Test
import kotlin.test.assertEquals

class WaterfallLanesTest {
    @Test
    fun cachedHeightsAndSeeksMatchTheMeasuredLayoutAcrossBlockBoundaries() {
        val count = 419
        val columns = 3
        val gap = 3
        val corrections = IntArray(count)
        val lanes = WaterfallLanes(corrections, columns)
        val originalEstimate = 24
        val heights = arrayOfNulls<Int>(count)
        // Measure non-consecutive items, then remeasure a subset, including zero-height items.
        for (step in listOf(2, 5)) {
            for (i in 0 until count step step) {
                val height = (i + step) % 47
                heights[i] = height
                lanes.record(i, height, originalEstimate)
            }
        }
        for (laneCount in listOf(columns, 4)) {
            val index = if (laneCount == columns) lanes else WaterfallLanes(corrections, laneCount)
            for (estimate in listOf(7, originalEstimate, 90)) {
                for (lane in 0 until laneCount) {
                    var top = 0
                    for (i in lane until count step laneCount) {
                        val correction = (heights[i] ?: originalEstimate) - originalEstimate
                        val height = (estimate + correction).coerceAtLeast(0)
                        val end = top + height + gap
                        assertEquals(top, index.topOf(i, estimate, gap))
                        assertEquals(i / laneCount to top, index.seek(lane, top, estimate, gap))
                        assertEquals(i / laneCount to top, index.seek(lane, end - 1, estimate, gap))
                        top = end
                    }
                    assertEquals(top, index.height(lane, estimate, gap))
                    assertEquals(index.rows(lane) to top, index.seek(lane, top, estimate, gap))
                }
            }
        }
    }
}
