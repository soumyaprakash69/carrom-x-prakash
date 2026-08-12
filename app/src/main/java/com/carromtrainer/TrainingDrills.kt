package com.carromtrainer

import android.graphics.PointF
import kotlin.math.*

class TrainingDrills {

    data class Drill(
        val name: String,
        val description: String,
        val strikerPos: PointF,
        val coins: List<PointF>,
        val targetPocket: Int,
        val difficulty: ShotCalculator.Difficulty,
        val category: Category
    )

    enum class Category(val label: String) {
        STRAIGHT("Straight Shots"),
        CUT("Cut Shots"),
        BANK("Bank Shots"),
        DEFENSIVE("Defensive Play"),
        COMBO("Combo Shots"),
        PRESSURE("Pressure Shots")
    }

    companion object {
        private const val B = ShotCalculator.BOARD_SIZE

        fun getAllDrills(): List<Drill> = listOf(
            // Straight shots
            Drill(
                name = "Center Pocket Direct",
                description = "Straight shot from center baseline to top-left pocket",
                strikerPos = PointF(B / 2, B * 0.85f),
                coins = listOf(PointF(B * 0.25f, B * 0.25f)),
                targetPocket = 0,
                difficulty = ShotCalculator.Difficulty.EASY,
                category = Category.STRAIGHT
            ),
            Drill(
                name = "Long Range Straight",
                description = "Full-board straight shot to far pocket",
                strikerPos = PointF(B * 0.15f, B * 0.85f),
                coins = listOf(PointF(B * 0.85f, B * 0.15f)),
                targetPocket = 1,
                difficulty = ShotCalculator.Difficulty.MEDIUM,
                category = Category.STRAIGHT
            ),
            Drill(
                name = "Close Range Tap",
                description = "Short distance precision shot",
                strikerPos = PointF(B / 2, B * 0.85f),
                coins = listOf(PointF(B * 0.8f, B * 0.75f)),
                targetPocket = 3,
                difficulty = ShotCalculator.Difficulty.EASY,
                category = Category.STRAIGHT
            ),

            // Cut shots
            Drill(
                name = "30° Cut Shot",
                description = "Moderate cut angle to side pocket",
                strikerPos = PointF(B / 2, B * 0.85f),
                coins = listOf(PointF(B * 0.5f, B * 0.4f)),
                targetPocket = 1,
                difficulty = ShotCalculator.Difficulty.MEDIUM,
                category = Category.CUT
            ),
            Drill(
                name = "Sharp Cut 60°",
                description = "Sharp angle cut requiring precision",
                strikerPos = PointF(B * 0.2f, B * 0.85f),
                coins = listOf(PointF(B * 0.5f, B * 0.5f)),
                targetPocket = 3,
                difficulty = ShotCalculator.Difficulty.HARD,
                category = Category.CUT
            ),
            Drill(
                name = "Hair-thin Cut",
                description = "Extreme cut angle — tournament-level precision",
                strikerPos = PointF(B * 0.8f, B * 0.85f),
                coins = listOf(PointF(B * 0.45f, B * 0.3f)),
                targetPocket = 0,
                difficulty = ShotCalculator.Difficulty.EXPERT,
                category = Category.CUT
            ),

            // Bank shots
            Drill(
                name = "Side Wall Bank",
                description = "Bounce off right wall into top-right pocket",
                strikerPos = PointF(B / 2, B * 0.85f),
                coins = listOf(PointF(B * 0.7f, B * 0.5f)),
                targetPocket = 1,
                difficulty = ShotCalculator.Difficulty.HARD,
                category = Category.BANK
            ),
            Drill(
                name = "Double Cushion Bank",
                description = "Two-wall bounce shot — read the geometry",
                strikerPos = PointF(B * 0.3f, B * 0.85f),
                coins = listOf(PointF(B * 0.6f, B * 0.6f)),
                targetPocket = 0,
                difficulty = ShotCalculator.Difficulty.EXPERT,
                category = Category.BANK
            ),

            // Defensive
            Drill(
                name = "Block and Cover",
                description = "Position striker to block opponent's path while potting",
                strikerPos = PointF(B / 2, B * 0.85f),
                coins = listOf(PointF(B * 0.5f, B * 0.5f), PointF(B * 0.3f, B * 0.4f)),
                targetPocket = 0,
                difficulty = ShotCalculator.Difficulty.MEDIUM,
                category = Category.DEFENSIVE
            ),
            Drill(
                name = "Safe Leave",
                description = "Pot one coin and leave striker in safe position",
                strikerPos = PointF(B * 0.6f, B * 0.85f),
                coins = listOf(PointF(B * 0.7f, B * 0.7f)),
                targetPocket = 3,
                difficulty = ShotCalculator.Difficulty.MEDIUM,
                category = Category.DEFENSIVE
            ),

            // Combo
            Drill(
                name = "Two-Coin Combo",
                description = "Hit first coin into second, second into pocket",
                strikerPos = PointF(B / 2, B * 0.85f),
                coins = listOf(PointF(B * 0.5f, B * 0.6f), PointF(B * 0.35f, B * 0.35f)),
                targetPocket = 0,
                difficulty = ShotCalculator.Difficulty.EXPERT,
                category = Category.COMBO
            ),

            // Pressure
            Drill(
                name = "Last Coin Pressure",
                description = "One coin left, awkward position. Make it count.",
                strikerPos = PointF(B * 0.4f, B * 0.85f),
                coins = listOf(PointF(B * 0.15f, B * 0.15f)),
                targetPocket = 0,
                difficulty = ShotCalculator.Difficulty.HARD,
                category = Category.PRESSURE
            ),
            Drill(
                name = "Queen Under Pressure",
                description = "Queen near center, must pot and cover",
                strikerPos = PointF(B / 2, B * 0.85f),
                coins = listOf(PointF(B * 0.48f, B * 0.48f)),
                targetPocket = 0,
                difficulty = ShotCalculator.Difficulty.HARD,
                category = Category.PRESSURE
            )
        )

        fun getDrillsByCategory(category: Category): List<Drill> =
            getAllDrills().filter { it.category == category }

        fun getDrillsByDifficulty(difficulty: ShotCalculator.Difficulty): List<Drill> =
            getAllDrills().filter { it.difficulty == difficulty }

        fun getRandomDrill(): Drill = getAllDrills().random()

        fun getProgressiveDrills(): List<Drill> =
            getAllDrills().sortedBy { it.difficulty.ordinal }
    }
}
