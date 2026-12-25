package com.lalilu.component.waterfall

/** The measured difference from the width-dependent estimate follows the item across reflows. */
internal class WaterfallLanes(private val corrections: IntArray, private val columns: Int) {
    private class Block {
        var sum = 0
        var lowerBound = 0

        fun update(previous: Int, current: Int) {
            sum += current - previous
            lowerBound = minOf(lowerBound, current)
        }
    }

    private val blocks = Array(columns) { lane -> Array((rows(lane) + BlockSize - 1) / BlockSize) { Block() } }

    init {
        // Only the lane index is rebuilt at a column breakpoint. Retain off-screen measurements.
        corrections.forEachIndexed { index, value -> blockFor(index).update(0, value) }
    }

    private fun blockFor(index: Int) = blocks[index % columns][index / columns / BlockSize]

    fun rows(lane: Int) = (corrections.size + columns - 1 - lane) / columns

    fun record(index: Int, height: Int, estimate: Int) {
        val previous = corrections[index]
        val current = height - estimate
        if (previous == current) return
        blockFor(index).update(previous, current)
        corrections[index] = current
    }

    private fun rowHeight(lane: Int, row: Int, estimate: Int) =
        (estimate + corrections[row * columns + lane]).coerceAtLeast(0)

    private fun blockExtent(lane: Int, blockIndex: Int, estimate: Int, gap: Int): Int {
        val block = blocks[lane][blockIndex]
        val first = blockIndex * BlockSize
        val end = minOf(first + BlockSize, rows(lane))
        if (estimate + block.lowerBound >= 0) return (end - first) * (estimate + gap) + block.sum
        // An unusually small new estimate can take individual heights below zero.
        return (first until end).sumOf { rowHeight(lane, it, estimate) + gap }
    }

    fun height(lane: Int, estimate: Int, gap: Int) =
        blocks[lane].indices.sumOf { blockExtent(lane, it, estimate, gap) }

    fun seek(lane: Int, offset: Int, estimate: Int, gap: Int): Pair<Int, Int> {
        var top = 0
        var row = 0
        val count = rows(lane)
        for (block in blocks[lane].indices) {
            val size = minOf(BlockSize, count - row)
            val end = top + blockExtent(lane, block, estimate, gap)
            if (end > offset) break
            row += size
            top = end
        }
        while (row < count) {
            val end = top + rowHeight(lane, row, estimate) + gap
            if (end > offset) break
            top = end
            row++
        }
        return row to top
    }

    fun topOf(index: Int, estimate: Int, gap: Int): Int {
        val lane = index % columns
        val row = index / columns
        val block = row / BlockSize
        var top = 0
        for (b in 0 until block) top += blockExtent(lane, b, estimate, gap)
        for (r in block * BlockSize until row) top += rowHeight(lane, r, estimate) + gap
        return top
    }

    private companion object {
        const val BlockSize = 64
    }
}
