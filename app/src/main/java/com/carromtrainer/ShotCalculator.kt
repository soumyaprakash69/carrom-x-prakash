package com.carromtrainer

import android.graphics.PointF
import kotlin.math.*

class ShotCalculator {

    companion object {
        const val BOARD_SIZE = 1000f
        const val POCKET_OFFSET = 22f
        const val POCKET_RADIUS = 26f
        const val COIN_RADIUS = 16f
        const val STRIKER_RADIUS = 21f

        val POCKETS = arrayOf(
            PointF(POCKET_OFFSET, POCKET_OFFSET),
            PointF(BOARD_SIZE - POCKET_OFFSET, POCKET_OFFSET),
            PointF(POCKET_OFFSET, BOARD_SIZE - POCKET_OFFSET),
            PointF(BOARD_SIZE - POCKET_OFFSET, BOARD_SIZE - POCKET_OFFSET)
        )
        val POCKET_NAMES = arrayOf("Top-Left", "Top-Right", "Bot-Left", "Bot-Right")
    }

    enum class Difficulty(val label: String, val color: Int) {
        EASY("Easy", 0xFF00E676.toInt()),
        MEDIUM("Medium", 0xFFFFAB00.toInt()),
        HARD("Hard", 0xFFFF5252.toInt()),
        EXPERT("Expert", 0xFFE040FB.toInt())
    }

    enum class Wall { TOP, BOTTOM, LEFT, RIGHT }

    data class ShotResult(
        val pocketIndex: Int,
        val pocketName: String,
        val angleDeg: Float,
        val force: Float,
        val difficulty: Difficulty,
        val bankCount: Int,
        val bankWall: Wall?,
        val path: List<PointF>,
        val cutAngleDeg: Float
    )

    fun analyzeAllShots(striker: PointF, target: PointF): List<ShotResult> {
        val results = mutableListOf<ShotResult>()
        for (i in POCKETS.indices) {
            directShot(striker, target, i)?.let { results.add(it) }
            for (w in Wall.values()) {
                bankShot(striker, target, i, w)?.let { results.add(it) }
            }
        }
        return results.sortedWith(compareBy({ it.difficulty.ordinal }, { it.force }))
    }

    fun directShot(striker: PointF, target: PointF, pocketIdx: Int): ShotResult? {
        val pocket = POCKETS[pocketIdx]
        val tpX = pocket.x - target.x
        val tpY = pocket.y - target.y
        val tpDist = hypot(tpX, tpY)
        if (tpDist < 1f) return null

        val ghostX = target.x - (tpX / tpDist) * (COIN_RADIUS + STRIKER_RADIUS)
        val ghostY = target.y - (tpY / tpDist) * (COIN_RADIUS + STRIKER_RADIUS)
        if (!inBounds(ghostX, ghostY)) return null

        val dx = ghostX - striker.x
        val dy = ghostY - striker.y
        val shotDist = hypot(dx, dy)
        if (shotDist < 1f) return null

        val angleDeg = Math.toDegrees(atan2(-dy.toDouble(), dx.toDouble())).toFloat()
        val force = (shotDist / (BOARD_SIZE * 1.2f) * 100f).coerceIn(5f, 100f)
        val cutAngle = calcCutAngle(striker, target, pocket)
        val diff = rateDirect(cutAngle, shotDist)

        return ShotResult(
            pocketIndex = pocketIdx,
            pocketName = POCKET_NAMES[pocketIdx],
            angleDeg = angleDeg,
            force = force,
            difficulty = diff,
            bankCount = 0,
            bankWall = null,
            path = listOf(PointF(striker.x, striker.y), PointF(ghostX, ghostY), PointF(target.x, target.y), PointF(pocket.x, pocket.y)),
            cutAngleDeg = cutAngle
        )
    }

    fun bankShot(striker: PointF, target: PointF, pocketIdx: Int, wall: Wall): ShotResult? {
        val pocket = POCKETS[pocketIdx]
        val reflected = reflect(pocket, wall)

        val tpX = reflected.x - target.x
        val tpY = reflected.y - target.y
        val tpDist = hypot(tpX, tpY)
        if (tpDist < 1f) return null

        val ghostX = target.x - (tpX / tpDist) * (COIN_RADIUS + STRIKER_RADIUS)
        val ghostY = target.y - (tpY / tpDist) * (COIN_RADIUS + STRIKER_RADIUS)

        val bounce = wallIntersect(target, reflected, wall) ?: return null
        if (!inBounds(bounce.x, bounce.y)) return null

        val dx = ghostX - striker.x
        val dy = ghostY - striker.y
        val shotDist = hypot(dx, dy)
        if (shotDist < 1f) return null

        val totalDist = shotDist + hypot(target.x - bounce.x, target.y - bounce.y) + hypot(bounce.x - pocket.x, bounce.y - pocket.y)
        val angleDeg = Math.toDegrees(atan2(-dy.toDouble(), dx.toDouble())).toFloat()
        val force = (totalDist / (BOARD_SIZE * 2f) * 100f).coerceIn(15f, 100f)
        val diff = if (totalDist < 700f) Difficulty.HARD else Difficulty.EXPERT

        return ShotResult(
            pocketIndex = pocketIdx,
            pocketName = "${POCKET_NAMES[pocketIdx]} (${wall.name})",
            angleDeg = angleDeg,
            force = force,
            difficulty = diff,
            bankCount = 1,
            bankWall = wall,
            path = listOf(PointF(striker.x, striker.y), PointF(ghostX, ghostY), PointF(target.x, target.y), bounce, PointF(pocket.x, pocket.y)),
            cutAngleDeg = 45f
        )
    }

    private fun reflect(pt: PointF, wall: Wall): PointF = when (wall) {
        Wall.TOP -> PointF(pt.x, -pt.y)
        Wall.BOTTOM -> PointF(pt.x, 2 * BOARD_SIZE - pt.y)
        Wall.LEFT -> PointF(-pt.x, pt.y)
        Wall.RIGHT -> PointF(2 * BOARD_SIZE - pt.x, pt.y)
    }

    private fun wallIntersect(from: PointF, to: PointF, wall: Wall): PointF? {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val t: Float = when (wall) {
            Wall.TOP -> if (abs(dy) < 0.001f) return null else (0f - from.y) / dy
            Wall.BOTTOM -> if (abs(dy) < 0.001f) return null else (BOARD_SIZE - from.y) / dy
            Wall.LEFT -> if (abs(dx) < 0.001f) return null else (0f - from.x) / dx
            Wall.RIGHT -> if (abs(dx) < 0.001f) return null else (BOARD_SIZE - from.x) / dx
        }
        if (t < 0f || t > 1f) return null
        return PointF(from.x + dx * t, from.y + dy * t)
    }

    private fun calcCutAngle(striker: PointF, target: PointF, pocket: PointF): Float {
        val a1 = atan2((target.y - striker.y).toDouble(), (target.x - striker.x).toDouble())
        val a2 = atan2((pocket.y - target.y).toDouble(), (pocket.x - target.x).toDouble())
        return (abs(Math.toDegrees(a1 - a2)).toFloat() % 180f)
    }

    private fun rateDirect(cutAngle: Float, dist: Float): Difficulty = when {
        cutAngle < 15f && dist < 400f -> Difficulty.EASY
        cutAngle < 30f && dist < 600f -> Difficulty.MEDIUM
        cutAngle < 55f -> Difficulty.HARD
        else -> Difficulty.EXPERT
    }

    private fun inBounds(x: Float, y: Float): Boolean =
        x in 0f..BOARD_SIZE && y in 0f..BOARD_SIZE

    private fun hypot(a: Float, b: Float): Float = sqrt(a * a + b * b)
}
