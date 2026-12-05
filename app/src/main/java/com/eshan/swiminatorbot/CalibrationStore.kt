package com.eshan.swiminatorbot

import android.content.Context
import android.graphics.Rect
import org.json.JSONArray
import org.json.JSONObject

data class BoxCalibration(
    val boxId: Int,
    val inputX: Int,
    val inputY: Int,
    val buttonX: Int,
    val buttonY: Int,
    val inputRoi: Rect,
    val buttonRoi: Rect,
    val cardRoi: Rect
)

object CalibrationStore {
    private const val PREFS_NAME = "swiminator_calib"
    private const val KEY_BOXES = "boxes_json"

    fun buildBoxFromTapPoints(
        boxId: Int,
        inputX: Int,
        inputY: Int,
        buttonX: Int,
        buttonY: Int,
        screenWidth: Int,
        screenHeight: Int
    ): BoxCalibration {
        val boxW = (screenWidth * 0.14).toInt().coerceAtLeast(90)
        val btnH = (screenHeight * 0.055).toInt().coerceAtLeast(28)
        val inH = (screenHeight * 0.048).toInt().coerceAtLeast(24)

        val inputRoi = Rect(
            (inputX - boxW / 2).coerceAtLeast(0),
            (inputY - inH / 2).coerceAtLeast(0),
            (inputX + boxW / 2).coerceAtMost(screenWidth),
            (inputY + inH / 2).coerceAtMost(screenHeight)
        )
        val buttonRoi = Rect(
            (buttonX - (boxW * 0.65).toInt()).coerceAtLeast(0),
            (buttonY - btnH / 2).coerceAtLeast(0),
            (buttonX + (boxW * 0.65).toInt()).coerceAtMost(screenWidth),
            (buttonY + btnH / 2).coerceAtMost(screenHeight)
        )
        val cardRoi = Rect(
            (buttonX - (boxW * 0.72).toInt()).coerceAtLeast(0),
            (inputY - inH).coerceAtLeast(0),
            (buttonX + (boxW * 0.72).toInt()).coerceAtMost(screenWidth),
            (buttonY + btnH / 2).coerceAtMost(screenHeight)
        )
        return BoxCalibration(
            boxId = boxId,
            inputX = inputX,
            inputY = inputY,
            buttonX = buttonX,
            buttonY = buttonY,
            inputRoi = inputRoi,
            buttonRoi = buttonRoi,
            cardRoi = cardRoi
        )
    }

    fun save(context: Context, boxes: List<BoxCalibration>) {
        val arr = JSONArray()
        for (b in boxes) {
            val obj = JSONObject().apply {
                put("boxId", b.boxId)
                put("inputX", b.inputX)
                put("inputY", b.inputY)
                put("buttonX", b.buttonX)
                put("buttonY", b.buttonY)
                put("inputRoi", JSONArray(listOf(b.inputRoi.left, b.inputRoi.top, b.inputRoi.right, b.inputRoi.bottom)))
                put("buttonRoi", JSONArray(listOf(b.buttonRoi.left, b.buttonRoi.top, b.buttonRoi.right, b.buttonRoi.bottom)))
                put("cardRoi", JSONArray(listOf(b.cardRoi.left, b.cardRoi.top, b.cardRoi.right, b.cardRoi.bottom)))
            }
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BOXES, arr.toString())
            .apply()
    }

    fun load(context: Context): List<BoxCalibration>? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BOXES, null) ?: return null
        return try {
            val arr = JSONArray(raw)
            if (arr.length() != 4) return null
            val list = mutableListOf<BoxCalibration>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val ir = o.getJSONArray("inputRoi")
                val br = o.getJSONArray("buttonRoi")
                val cr = o.getJSONArray("cardRoi")
                list.add(
                    BoxCalibration(
                        boxId = o.getInt("boxId"),
                        inputX = o.getInt("inputX"),
                        inputY = o.getInt("inputY"),
                        buttonX = o.getInt("buttonX"),
                        buttonY = o.getInt("buttonY"),
                        inputRoi = Rect(ir.getInt(0), ir.getInt(1), ir.getInt(2), ir.getInt(3)),
                        buttonRoi = Rect(br.getInt(0), br.getInt(1), br.getInt(2), br.getInt(3)),
                        cardRoi = Rect(cr.getInt(0), cr.getInt(1), cr.getInt(2), cr.getInt(3))
                    )
                )
            }
            list
        } catch (e: Exception) {
            null
        }
    }
}
