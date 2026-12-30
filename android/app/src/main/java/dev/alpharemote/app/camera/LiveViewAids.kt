package dev.alpharemote.app.camera

import android.graphics.Bitmap

/** App-side live-view aids computed from the remote JPEG, not from a camera overlay command. */
object LiveViewAids {
    const val HIGHLIGHT_LEVEL = 250
    const val HISTOGRAM_BINS = 64

    fun luma(r: Int, g: Int, b: Int): Int {
        return (0.2126 * r + 0.7152 * g + 0.0722 * b).toInt().coerceIn(0, 255)
    }

    fun isHighlight(r: Int, g: Int, b: Int, level: Int = HIGHLIGHT_LEVEL): Boolean {
        return r >= level || g >= level || b >= level
    }

    fun histogramFromPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        stride: Int = 1,
        bins: Int = HISTOGRAM_BINS,
    ): IntArray {
        val counts = IntArray(bins.coerceAtLeast(0))
        if (width <= 0 || height <= 0 || bins <= 0) return counts
        val step = stride.coerceAtLeast(1)
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val color = pixels[y * width + x]
                val value = luma(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF)
                val bin = (value * bins / 256).coerceAtMost(bins - 1)
                counts[bin] += 1
                x += step
            }
            y += step
        }
        return counts
    }

    fun histogramFromBitmap(bitmap: Bitmap, stride: Int = 2, bins: Int = HISTOGRAM_BINS): IntArray {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return histogramFromPixels(pixels, width, height, stride, bins)
    }

    fun highlightCount(
        pixels: IntArray,
        width: Int,
        height: Int,
        stride: Int = 1,
        level: Int = HIGHLIGHT_LEVEL,
    ): Int {
        if (width <= 0 || height <= 0) return 0
        val step = stride.coerceAtLeast(1)
        var count = 0
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val color = pixels[y * width + x]
                if (isHighlight(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, level)) count += 1
                x += step
            }
            y += step
        }
        return count
    }

    fun gridFractions(): FloatArray = floatArrayOf(1f / 3f, 2f / 3f)

    fun histogramPeak(counts: IntArray): Int {
        var peak = 1
        for (count in counts) if (count > peak) peak = count
        return peak
    }
}
