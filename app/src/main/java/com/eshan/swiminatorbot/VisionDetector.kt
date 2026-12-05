package com.eshan.swiminatorbot

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect

object VisionDetector {
    private const val BLUE_THRESHOLD = 0.35
    private const val GREEN_THRESHOLD = 0.30
    private const val RED_THRESHOLD = 0.50

    private fun countFraction(bitmap: Bitmap, roi: Rect, predicate: (r: Int, g: Int, b: Int) -> Boolean): Double {
        val left = roi.left.coerceIn(0, bitmap.width - 1)
        val top = roi.top.coerceIn(0, bitmap.height - 1)
        val right = roi.right.coerceIn(left + 1, bitmap.width)
        val bottom = roi.bottom.coerceIn(top + 1, bitmap.height)

        var matched = 0
        var total = 0
        // Step by 2 pixels for ultra-fast mobile CPU execution
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val px = bitmap.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                if (predicate(r, g, b)) matched++
                total++
                x += 2
            }
            y += 2
        }
        return if (total == 0) 0.0 else matched.toDouble() / total.toDouble()
    }

    fun blueFraction(bitmap: Bitmap, roi: Rect): Double =
        countFraction(bitmap, roi) { r, g, b -> b > 130 && (b - r) > 40 && (b - g) > 20 }

    fun greenFraction(bitmap: Bitmap, roi: Rect): Double =
        countFraction(bitmap, roi) { r, g, b -> g > 120 && (g - b) > 25 && (g - r) > 15 }

    fun redFraction(bitmap: Bitmap, roi: Rect): Double =
        countFraction(bitmap, roi) { r, g, b -> r > 150 && (r - b) > 40 && (r - g) > 35 }

    fun isBoxBetNow(bitmap: Bitmap, box: BoxCalibration): Boolean {
        val bFrac = blueFraction(bitmap, box.buttonRoi)
        val gFrac = greenFraction(bitmap, box.buttonRoi)
        val rFrac = redFraction(bitmap, box.buttonRoi)
        return bFrac >= BLUE_THRESHOLD && gFrac < 0.15 && rFrac < 0.25
    }

    fun isBoxYouWon(bitmap: Bitmap, box: BoxCalibration): Boolean {
        return greenFraction(bitmap, box.cardRoi) >= GREEN_THRESHOLD &&
                greenFraction(bitmap, box.inputRoi) >= GREEN_THRESHOLD
    }

    fun isBoxSwamAwayRed(bitmap: Bitmap, box: BoxCalibration): Boolean {
        val cardRed = redFraction(bitmap, box.cardRoi)
        val upperRed = redFraction(bitmap, box.inputRoi)
        val cardGreen = greenFraction(bitmap, box.cardRoi)
        return cardRed >= RED_THRESHOLD && upperRed >= RED_THRESHOLD && cardGreen < 0.15
    }
}
