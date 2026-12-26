package com.yvii.vietnav.notification

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import kotlin.math.abs

/** Classifies turn-arrow icon silhouettes when notification text omits maneuver direction. */
object GmapsIconClassifier {
    private const val GRID_SIZE = 24
    private const val RASTER_SIZE = 32

    fun classifyBitmap(bitmap: Bitmap): String {
        val soft = ensureSoftwareScaled(bitmap)
        val w = soft.width
        val h = soft.height
        if (w < 4 || h < 4) return "UNKNOWN"

        val pixels = IntArray(w * h)
        soft.getPixels(pixels, 0, w, 0, 0, w, h)
        val fg = extractForeground(pixels, w, h)
        val resampled = downsampleToGrid(fg, w, h, GRID_SIZE)
        return classifyGrid(resampled, GRID_SIZE)
    }

    fun classifyDrawable(drawable: Drawable): String {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return classifyBitmap(drawable.bitmap)
        }
        val size = 48
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        val result = classifyBitmap(bmp)
        bmp.recycle()
        return result
    }

    fun classifyGrid(grid: BooleanArray, size: Int = GRID_SIZE): String {
        if (size < 12 || grid.size != size * size) return "UNKNOWN"

        var minX = size
        var maxX = -1
        var minY = size
        var maxY = -1
        var total = 0
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (grid[y * size + x]) {
                    total++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        val ratio = total.toFloat() / (size * size).toFloat()
        if (ratio < 0.02f || ratio > 0.85f) return "UNKNOWN"
        val boxW = maxX - minX + 1
        val boxH = maxY - minY + 1
        if (boxW < 4 || boxH < 4) return "UNKNOWN"

        val norm = normalizeTightBox(grid, size, minX, maxX, minY, maxY, GRID_SIZE)
        return classifyNormalized(norm, GRID_SIZE)
    }

    private fun classifyNormalized(g: BooleanArray, s: Int): String {
        // Sample center cavity and 4 ring walls to detect roundabouts first.
        val centerFill = regionFill(g, s, 8, 15, 8, 15)
        val ringTop = regionFill(g, s, 6, 17, 0, 7)
        val ringBot = regionFill(g, s, 6, 17, 15, 23)
        val ringBotCenter = regionFill(g, s, 10, 14, 16, 23)
        val ringLeft = regionFill(g, s, 0, 6, 6, 17)
        val ringRight = regionFill(g, s, 17, 23, 6, 17)
        if (centerFill < 0.16f && ringTop >= 0.22f && ringBot >= 0.22f && ringBotCenter >= 0.28f && ringLeft >= 0.22f && ringRight >= 0.22f) {
            return "ROUNDABOUT"
        }

        // Detect two parallel vertical legs at bottom bridged across top for U-turns.
        val botRuns = countRowRuns(g, s, 14..21)
        val topBridge = regionFill(g, s, 6, 17, 0, 6)
        val midHole = regionFill(g, s, 9, 14, 7, 19)
        if (botRuns >= 2 && topBridge >= 0.22f && midHole < 0.25f) {
            val leftMass = regionFill(g, s, 0, 9, 8, 22)
            val rightMass = regionFill(g, s, 14, 23, 8, 22)
            return if (rightMass > leftMass * 1.15f) "UTURN_RIGHT" else "UTURN_LEFT"
        }

        // Detect two separated branches at top converging to a bottom center stem for forks.
        val topRuns = countRowRuns(g, s, 2..7)
        val botCenter = regionFill(g, s, 8, 15, 16, 23)
        val topLeft = regionFill(g, s, 0, 9, 0, 9)
        val topRight = regionFill(g, s, 14, 23, 0, 9)
        if (topRuns >= 2 && botCenter >= 0.22f && topLeft >= 0.18f && topRight >= 0.18f) {
            val topMidVoid = regionFill(g, s, 9, 14, 0, 5)
            if (topMidVoid < 0.20f) {
                return if (topLeft >= topRight) "FORK_LEFT" else "FORK_RIGHT"
            }
        }

        val topCx = centroidX(g, s, 0..7)
        val botCx = centroidX(g, s, 16..23)
        val topCenter = regionFill(g, s, 8, 15, 0, 7)
        val midLeftLow = regionFill(g, s, 0, 7, 10, 17)
        val midRightLow = regionFill(g, s, 16, 23, 10, 17)
        val botLeft = regionFill(g, s, 0, 9, 16, 23)
        val botRight = regionFill(g, s, 14, 23, 16, 23)

        val leftward = (topCx >= 0f && botCx >= 0f && (botCx - topCx) >= 2.2f &&
            (topCx <= 10.5f || (botCx >= 14.5f && topCx <= 12.2f))) ||
            (topLeft > topRight * 1.45f && botRight >= botLeft)
        if (leftward) {
            if (midLeftLow >= 0.28f && botLeft > 0.12f) return "SHARP_LEFT"
            if (topCenter >= 0.25f && (botCx - topCx) < 4.5f) return "SLIGHT_LEFT"
            return "LEFT"
        }

        val rightward = (topCx >= 0f && botCx >= 0f && (topCx - botCx) >= 2.2f &&
            (topCx >= 12.5f || (botCx <= 8.5f && topCx >= 10.8f))) ||
            (topRight > topLeft * 1.45f && botLeft >= botRight)
        if (rightward) {
            if (midRightLow >= 0.28f && botRight > 0.12f) return "SHARP_RIGHT"
            if (topCenter >= 0.25f && (topCx - botCx) < 4.5f) return "SLIGHT_RIGHT"
            return "RIGHT"
        }

        if (abs(topCx - 11.5f) <= 2.5f && abs(botCx - 11.5f) <= 2.5f && topCenter >= 0.20f && botCenter >= 0.20f) {
            return "STRAIGHT"
        }

        return "UNKNOWN"
    }

    private fun countRowRuns(g: BooleanArray, s: Int, rows: IntRange): Int {
        var doubleRunRows = 0
        for (y in rows) {
            var runs = 0
            var inRun = false
            var lastRunEnd = -10
            for (x in 0 until s) {
                val on = g[y * s + x]
                if (on && !inRun) {
                    if (runs == 0 || x - lastRunEnd >= 3) {
                        runs++
                    }
                    inRun = true
                } else if (!on && inRun) {
                    inRun = false
                    lastRunEnd = x - 1
                }
            }
            if (runs >= 2) doubleRunRows++
        }
        return if (doubleRunRows >= 2) 2 else 1
    }

    private fun regionFill(g: BooleanArray, s: Int, x0: Int, x1: Int, y0: Int, y1: Int): Float {
        var count = 0
        var total = 0
        for (y in y0..y1) {
            for (x in x0..x1) {
                total++
                if (g[y * s + x]) count++
            }
        }
        return if (total == 0) 0f else count.toFloat() / total.toFloat()
    }

    private fun centroidX(g: BooleanArray, s: Int, rows: IntRange): Float {
        var sum = 0
        var count = 0
        for (y in rows) {
            for (x in 0 until s) {
                if (g[y * s + x]) {
                    sum += x
                    count++
                }
            }
        }
        return if (count == 0) -1f else sum.toFloat() / count.toFloat()
    }

    private fun normalizeTightBox(
        src: BooleanArray,
        srcSize: Int,
        minX: Int,
        maxX: Int,
        minY: Int,
        maxY: Int,
        dstSize: Int
    ): BooleanArray {
        val out = BooleanArray(dstSize * dstSize)
        val boxW = maxX - minX + 1
        val boxH = maxY - minY + 1
        for (dy in 0 until dstSize) {
            val sy = minY + (dy * boxH) / dstSize
            for (dx in 0 until dstSize) {
                val sx = minX + (dx * boxW) / dstSize
                out[dy * dstSize + dx] = src[sy * srcSize + sx]
            }
        }
        return out
    }

    private fun ensureSoftwareScaled(bitmap: Bitmap): Bitmap {
        val usable = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        return if (usable.width == RASTER_SIZE && usable.height == RASTER_SIZE) {
            usable
        } else {
            Bitmap.createScaledBitmap(usable, RASTER_SIZE, RASTER_SIZE, true)
        }
    }

    private fun extractForeground(pixels: IntArray, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(w * h)
        var transparentCorners = 0
        val corners = listOf(
            pixels[0],
            pixels[w - 1],
            pixels[(h - 1) * w],
            pixels[(h - 1) * w + (w - 1)]
        )
        for (c in corners) {
            if (Color.alpha(c) < 40) transparentCorners++
        }
        if (transparentCorners >= 3) {
            for (i in pixels.indices) {
                out[i] = Color.alpha(pixels[i]) >= 96
            }
            return out
        }

        val bgR = corners.sumOf { Color.red(it) } / 4
        val bgG = corners.sumOf { Color.green(it) } / 4
        val bgB = corners.sumOf { Color.blue(it) } / 4
        for (i in pixels.indices) {
            val p = pixels[i]
            if (Color.alpha(p) < 64) {
                out[i] = false
                continue
            }
            val diff = abs(Color.red(p) - bgR) + abs(Color.green(p) - bgG) + abs(Color.blue(p) - bgB)
            out[i] = diff >= 90
        }
        return out
    }

    private fun downsampleToGrid(fg: BooleanArray, w: Int, h: Int, targetSize: Int): BooleanArray {
        val out = BooleanArray(targetSize * targetSize)
        for (y in 0 until targetSize) {
            val sy = (y * h) / targetSize
            for (x in 0 until targetSize) {
                val sx = (x * w) / targetSize
                out[y * targetSize + x] = fg[sy * w + sx]
            }
        }
        return out
    }
}
