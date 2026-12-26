package com.yvii.vietnav.notification

import org.junit.Assert.assertEquals
import org.junit.Test

class GmapsIconClassifierTest {
    private val size = 24

    private fun newGrid() = BooleanArray(size * size)

    private fun drawRect(g: BooleanArray, x0: Int, y0: Int, x1: Int, y1: Int) {
        for (y in y0..y1) {
            for (x in x0..x1) {
                if (x in 0 until size && y in 0 until size) {
                    g[y * size + x] = true
                }
            }
        }
    }

    @Test
    fun classifiesStraightArrow() {
        val g = newGrid()
        drawRect(g, 10, 6, 13, 21)
        drawRect(g, 8, 4, 15, 7)
        drawRect(g, 10, 2, 13, 4)
        assertEquals("STRAIGHT", GmapsIconClassifier.classifyGrid(g, size))
    }

    @Test
    fun classifiesLeftAndRightArrows() {
        val left = newGrid()
        drawRect(left, 15, 10, 18, 21)
        drawRect(left, 4, 6, 18, 9)
        drawRect(left, 2, 5, 7, 11)
        assertEquals("LEFT", GmapsIconClassifier.classifyGrid(left, size))

        val right = newGrid()
        drawRect(right, 5, 10, 8, 21)
        drawRect(right, 5, 6, 19, 9)
        drawRect(right, 16, 5, 21, 11)
        assertEquals("RIGHT", GmapsIconClassifier.classifyGrid(right, size))
    }

    @Test
    fun classifiesUturnLeft() {
        val u = newGrid()
        drawRect(u, 4, 6, 7, 20)
        drawRect(u, 16, 6, 19, 21)
        drawRect(u, 5, 2, 18, 5)
        drawRect(u, 2, 15, 9, 19)
        assertEquals("UTURN_LEFT", GmapsIconClassifier.classifyGrid(u, size))
    }

    @Test
    fun classifiesRoundaboutRing() {
        val r = newGrid()
        drawRect(r, 5, 3, 18, 6)
        drawRect(r, 5, 17, 18, 20)
        drawRect(r, 3, 5, 6, 18)
        drawRect(r, 17, 5, 20, 18)
        assertEquals("ROUNDABOUT", GmapsIconClassifier.classifyGrid(r, size))
    }

    @Test
    fun rejectsEmptyAndSolidGrids() {
        assertEquals("UNKNOWN", GmapsIconClassifier.classifyGrid(newGrid(), size))
        val full = BooleanArray(size * size) { true }
        assertEquals("UNKNOWN", GmapsIconClassifier.classifyGrid(full, size))
    }
}
