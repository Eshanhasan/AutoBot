package com.eshan.swiminatorbot

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round

class MartingaleEngine(
    val steps: List<Double> = DEFAULT_STEPS,
    val maxPerBox: Double = 250.0,
    val numBoxes: Int = 4,
    var takeProfit: Double? = null,
    var stopLoss: Double? = null
) {
    companion object {
        // Exact 33-step Martingale sequence requested by user
        val DEFAULT_STEPS: List<Double> = listOf(
            1.0, 1.0, 1.0, 1.0, 2.0, 2.0, 3.0, 3.0, 4.0, 5.0,
            6.0, 8.0, 10.0, 12.0, 15.0, 19.0, 24.0, 30.0, 37.0, 47.0,
            58.0, 73.0, 91.0, 114.0, 142.0, 178.0, 222.0, 278.0, 347.0, 434.0,
            543.0, 678.0, 848.0
        )

        fun splitBetAcrossBoxes(
            totalAmount: Double,
            maxPerBox: Double = 250.0,
            numBoxes: Int = 4
        ): List<Double> {
            require(totalAmount > 0.0) { "Bet amount must be positive" }
            var remaining = round(totalAmount * 100.0) / 100.0
            val allocations = mutableListOf<Double>()
            for (i in 0 until numBoxes) {
                if (remaining <= 0.0) break
                val chunk = min(remaining, maxPerBox)
                val cleanChunk = round(chunk * 100.0) / 100.0
                allocations.add(cleanChunk)
                remaining = round((remaining - cleanChunk) * 100.0) / 100.0
            }
            require(remaining <= 0.0) {
                "Bet $$totalAmount exceeds max capacity $${maxPerBox * numBoxes}"
            }
            return allocations
        }
    }

    var stepIndex: Int = 0
    var totalRounds: Int = 0
    var totalWins: Int = 0
    var totalLosses: Int = 0
    var consecutiveLosses: Int = 0
    var maxConsecutiveLosses: Int = 0
    var netProfit: Double = 0.0
    var stopped: Boolean = false
    var stopReason: String = ""

    val currentStepNumber: Int
        get() = stepIndex + 1

    val currentBet: Double
        get() = steps[stepIndex]

    fun currentAllocations(): List<Double> =
        splitBetAcrossBoxes(currentBet, maxPerBox, numBoxes)

    fun resetSession(startStep: Int = 1) {
        stepIndex = (startStep - 1).coerceIn(0, steps.lastIndex)
        totalRounds = 0
        totalWins = 0
        totalLosses = 0
        consecutiveLosses = 0
        maxConsecutiveLosses = 0
        netProfit = 0.0
        stopped = false
        stopReason = ""
    }

    fun recordWin(multiplier: Double = 5.0) {
        val bet = currentBet
        val gross = bet * multiplier
        val profit = round((gross - bet) * 100.0) / 100.0

        totalRounds++
        totalWins++
        consecutiveLosses = 0
        netProfit = round((netProfit + profit) * 100.0) / 100.0
        stepIndex = 0

        val tp = takeProfit
        if (tp != null && netProfit >= tp) {
            stopped = true
            stopReason = "Take-profit reached (+$$netProfit >= +$$tp)"
        }
    }

    fun recordLoss() {
        val bet = currentBet
        totalRounds++
        totalLosses++
        consecutiveLosses++
        if (consecutiveLosses > maxConsecutiveLosses) {
            maxConsecutiveLosses = consecutiveLosses
        }
        netProfit = round((netProfit - bet) * 100.0) / 100.0

        stepIndex++
        if (stepIndex >= steps.size) {
            stopped = true
            stopReason = "Step ${steps.size} ($$bet) lost — max depth reached."
            return
        }

        val sl = stopLoss
        if (sl != null && netProfit <= -abs(sl)) {
            stopped = true
            stopReason = "Stop-loss limit reached ($$netProfit <= -$${abs(sl)})"
        }
    }
}
