package com.ahmadajjaka.sahheh.omr

/**
 * Source components are discovered clockwise: top-left, top-right,
 * bottom-right, bottom-left. The generated JSON stores markers row-wise:
 * top-left, top-right, bottom-left, bottom-right.
 */
internal object OmrCornerMapping {
    private val markerIndexByClockwiseCorner = intArrayOf(0, 1, 3, 2)

    fun markerIndex(clockwiseCornerIndex: Int): Int {
        require(clockwiseCornerIndex in markerIndexByClockwiseCorner.indices) {
            "Corner index must be between 0 and 3."
        }
        return markerIndexByClockwiseCorner[clockwiseCornerIndex]
    }
}
