package com.carromtrainer

import android.graphics.PointF
import kotlin.math.*

class ShotRecommender {

    data class Recommendation(
        val shot: ShotCalculator.ShotResult,
        val score: Float,
        val reason: String,
        val riskLevel: RiskLevel
    )

    enum class RiskLevel(val label: String, val emoji: String) {
        LOW("Safe", "🟢"),
        MEDIUM("Moderate", "🟡"),
        HIGH("Risky", "🔴")
    }

    private val calculator = ShotCalculator()

    fun recommend(
        striker: PointF,
        coins: List<ScreenAnalyzer.CoinDetection>,
        prioritizeQueen: Boolean = true
    ): List<Recommendation> {
        val recommendations = mutableListOf<Recommendation>()

        for (coin in coins) {
            if (coin.type == ScreenAnalyzer.CoinType.STRIKER) continue

            val shots = calculator.analyzeAllShots(striker, coin.position)
            for (shot in shots) {
                val score = scoreShot(shot, coin, coins, prioritizeQueen)
                val risk = assessRisk(shot, coins)
                val reason = buildReason(shot, coin, risk)
                recommendations.add(Recommendation(shot, score, reason, risk))
            }
        }

        return recommendations.sortedByDescending { it.score }.take(5)
    }

    fun bestShot(
        striker: PointF,
        coins: List<ScreenAnalyzer.CoinDetection>
    ): Recommendation? {
        return recommend(striker, coins).firstOrNull()
    }

    private fun scoreShot(
        shot: ShotCalculator.ShotResult,
        targetCoin: ScreenAnalyzer.CoinDetection,
        allCoins: List<ScreenAnalyzer.CoinDetection>,
        prioritizeQueen: Boolean
    ): Float {
        var score = 100f

        // Difficulty penalty
        score -= when (shot.difficulty) {
            ShotCalculator.Difficulty.EASY -> 0f
            ShotCalculator.Difficulty.MEDIUM -> 15f
            ShotCalculator.Difficulty.HARD -> 35f
            ShotCalculator.Difficulty.EXPERT -> 60f
        }

        // Bank shot penalty
        score -= shot.bankCount * 20f

        // Force penalty — less force = more control
        score -= (shot.force / 100f) * 10f

        // Cut angle penalty — smaller cut = easier pot
        score -= (shot.cutAngleDeg / 180f) * 15f

        // Queen bonus
        if (prioritizeQueen && targetCoin.type == ScreenAnalyzer.CoinType.QUEEN) {
            score += 25f
        }

        // Path obstruction penalty
        val obstructions = countObstructions(shot, targetCoin, allCoins)
        score -= obstructions * 30f

        // Coin detection confidence bonus
        score *= targetCoin.confidence

        // Distance to pocket bonus — closer coins to pocket are easier
        val pocketDist = distToPoint(targetCoin.position, ShotCalculator.POCKETS[shot.pocketIndex])
        score += (1f - pocketDist / (ShotCalculator.BOARD_SIZE * 1.4f)) * 15f

        return score.coerceIn(0f, 100f)
    }

    private fun assessRisk(
        shot: ShotCalculator.ShotResult,
        allCoins: List<ScreenAnalyzer.CoinDetection>
    ): RiskLevel {
        val obstructions = countObstructions(shot, null, allCoins)
        return when {
            shot.difficulty == ShotCalculator.Difficulty.EASY && obstructions == 0 -> RiskLevel.LOW
            shot.difficulty == ShotCalculator.Difficulty.MEDIUM && obstructions <= 1 -> RiskLevel.MEDIUM
            shot.bankCount > 0 -> RiskLevel.HIGH
            obstructions >= 2 -> RiskLevel.HIGH
            shot.difficulty.ordinal >= ShotCalculator.Difficulty.HARD.ordinal -> RiskLevel.HIGH
            else -> RiskLevel.MEDIUM
        }
    }

    private fun countObstructions(
        shot: ShotCalculator.ShotResult,
        excludeCoin: ScreenAnalyzer.CoinDetection?,
        allCoins: List<ScreenAnalyzer.CoinDetection>
    ): Int {
        if (shot.path.size < 2) return 0
        var count = 0
        val checkRadius = ShotCalculator.COIN_RADIUS * 2.5f

        for (i in 0 until shot.path.size - 1) {
            val segStart = shot.path[i]
            val segEnd = shot.path[i + 1]

            for (coin in allCoins) {
                if (coin.type == ScreenAnalyzer.CoinType.STRIKER) continue
                if (excludeCoin != null && coin.position.x == excludeCoin.position.x && coin.position.y == excludeCoin.position.y) continue

                val dist = pointToSegmentDist(coin.position, segStart, segEnd)
                if (dist < checkRadius) count++
            }
        }
        return count
    }

    private fun pointToSegmentDist(point: PointF, segA: PointF, segB: PointF): Float {
        val dx = segB.x - segA.x
        val dy = segB.y - segA.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 0.001f) return distToPoint(point, segA)

        var t = ((point.x - segA.x) * dx + (point.y - segA.y) * dy) / lenSq
        t = t.coerceIn(0f, 1f)

        val projX = segA.x + t * dx
        val projY = segA.y + t * dy
        return distToPoint(point, PointF(projX, projY))
    }

    private fun distToPoint(a: PointF, b: PointF): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }

    private fun buildReason(
        shot: ShotCalculator.ShotResult,
        coin: ScreenAnalyzer.CoinDetection,
        risk: RiskLevel
    ): String {
        val coinLabel = coin.type.label
        val pocketLabel = shot.pocketName
        val diffLabel = shot.difficulty.label
        val bankLabel = if (shot.bankCount > 0) " (bank shot)" else ""

        return "${risk.emoji} $coinLabel → $pocketLabel | $diffLabel$bankLabel | Force ${shot.force.toInt()}%"
    }
}
