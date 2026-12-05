package com.eshan.swiminatorbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class BotAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: BotAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Events monitored passively; gestures & node actions triggered directly by bot loop
    }

    override fun onInterrupt() {
        instance = null
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    suspend fun tap(x: Int, y: Int, durationMs: Long = 35L): Boolean =
        suspendCancellableCoroutine { cont ->
            val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()

            val dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            }, null)

            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }

    suspend fun setBoxAmount(box: BoxCalibration, amount: Double): Boolean {
        val amtStr = if (amount == amount.toInt().toDouble()) {
            amount.toInt().toString()
        } else {
            String.format("%.2f", amount)
        }

        // 1. Tap the input field to focus it in Chrome
        tap(box.inputX, box.inputY, 40L)
        delay(120L)

        // 2. Try setting text directly on focused AccessibilityNodeInfo
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null) {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, amtStr)
            }
            val ok = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            focused.recycle()
            if (ok) {
                delay(80L)
                return true
            }
        }

        // 3. Fallback: Select all + Paste via clipboard if browser blocked ACTION_SET_TEXT
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("bet", amtStr))

        val fallbackNode = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (fallbackNode != null) {
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, 20)
            }
            fallbackNode.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            delay(40L)
            val pasted = fallbackNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            fallbackNode.recycle()
            if (pasted) {
                delay(80L)
                return true
            }
        }

        return false
    }
}
