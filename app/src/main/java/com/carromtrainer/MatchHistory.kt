package com.carromtrainer

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class MatchHistory(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "carrom_history.db"
        private const val DB_VERSION = 1
        private const val T_MATCHES = "matches"
        private const val T_SHOTS = "shot_log"
    }

    data class MatchRecord(
        val id: Long,
        val timestamp: Long,
        val totalShots: Int,
        val totalPots: Int,
        val accuracy: Float,
        val bestStreak: Int,
        val durationMs: Long,
        val favoritePocket: String,
        val drillCategory: String?
    )

    data class Analytics(
        val totalMatches: Int,
        val totalShots: Int,
        val totalPots: Int,
        val overallAccuracy: Float,
        val bestStreak: Int,
        val totalPlayTimeMs: Long,
        val avgAccuracyLast10: Float,
        val improvementPercent: Float,
        val pocketDistribution: Map<String, Int>,
        val difficultyDistribution: Map<String, Int>,
        val weakestAngleRange: String,
        val strongestAngleRange: String
    )

    data class ShotLog(
        val matchId: Long,
        val timestamp: Long,
        val potted: Boolean,
        val pocketIndex: Int,
        val difficulty: String,
        val angleDeg: Float,
        val force: Float,
        val bankShot: Boolean
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE $T_MATCHES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp INTEGER NOT NULL,
                total_shots INTEGER DEFAULT 0,
                total_pots INTEGER DEFAULT 0,
                best_streak INTEGER DEFAULT 0,
                duration_ms INTEGER DEFAULT 0,
                favorite_pocket TEXT,
                drill_category TEXT
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE $T_SHOTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                match_id INTEGER NOT NULL,
                timestamp INTEGER NOT NULL,
                potted INTEGER NOT NULL,
                pocket_index INTEGER DEFAULT -1,
                difficulty TEXT,
                angle_deg REAL DEFAULT 0,
                force REAL DEFAULT 0,
                bank_shot INTEGER DEFAULT 0,
                FOREIGN KEY (match_id) REFERENCES $T_MATCHES(id)
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        db.execSQL("DROP TABLE IF EXISTS $T_SHOTS")
        db.execSQL("DROP TABLE IF EXISTS $T_MATCHES")
        onCreate(db)
    }

    fun startMatch(drillCategory: String? = null): Long {
        val cv = ContentValues().apply {
            put("timestamp", System.currentTimeMillis())
            put("drill_category", drillCategory)
        }
        return writableDatabase.insert(T_MATCHES, null, cv)
    }

    fun logShot(
        matchId: Long,
        potted: Boolean,
        pocketIndex: Int = -1,
        difficulty: String = "",
        angleDeg: Float = 0f,
        force: Float = 0f,
        bankShot: Boolean = false
    ) {
        val cv = ContentValues().apply {
            put("match_id", matchId)
            put("timestamp", System.currentTimeMillis())
            put("potted", if (potted) 1 else 0)
            put("pocket_index", pocketIndex)
            put("difficulty", difficulty)
            put("angle_deg", angleDeg)
            put("force", force)
            put("bank_shot", if (bankShot) 1 else 0)
        }
        writableDatabase.insert(T_SHOTS, null, cv)

        // Update match stats
        writableDatabase.execSQL(
            "UPDATE $T_MATCHES SET total_shots = total_shots + 1 WHERE id = ?",
            arrayOf(matchId)
        )
        if (potted) {
            writableDatabase.execSQL(
                "UPDATE $T_MATCHES SET total_pots = total_pots + 1 WHERE id = ?",
                arrayOf(matchId)
            )
        }
    }

    fun endMatch(matchId: Long, bestStreak: Int) {
        val cursor = readableDatabase.rawQuery(
            "SELECT timestamp FROM $T_MATCHES WHERE id = ?", arrayOf(matchId.toString())
        )
        val startTime = cursor.use {
            if (it.moveToFirst()) it.getLong(0) else System.currentTimeMillis()
        }

        // Find favorite pocket for this match
        val pocketCursor = readableDatabase.rawQuery(
            "SELECT pocket_index, COUNT(*) as cnt FROM $T_SHOTS WHERE match_id = ? AND potted = 1 AND pocket_index >= 0 GROUP BY pocket_index ORDER BY cnt DESC LIMIT 1",
            arrayOf(matchId.toString())
        )
        val favPocket = pocketCursor.use {
            if (it.moveToFirst()) ShotCalculator.POCKET_NAMES.getOrElse(it.getInt(0)) { "Unknown" }
            else "None"
        }

        val cv = ContentValues().apply {
            put("duration_ms", System.currentTimeMillis() - startTime)
            put("best_streak", bestStreak)
            put("favorite_pocket", favPocket)
        }
        writableDatabase.update(T_MATCHES, cv, "id = ?", arrayOf(matchId.toString()))
    }

    fun getFullAnalytics(): Analytics {
        val db = readableDatabase

        // Basic aggregates
        val basicCursor = db.rawQuery(
            "SELECT COUNT(*), COALESCE(SUM(total_shots),0), COALESCE(SUM(total_pots),0), COALESCE(MAX(best_streak),0), COALESCE(SUM(duration_ms),0) FROM $T_MATCHES",
            null
        )
        val (matches, shots, pots, streak, playTime) = basicCursor.use {
            if (it.moveToFirst()) listOf(it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3), it.getLong(4))
            else listOf(0, 0, 0, 0, 0L)
        }

        val totalMatches = matches as Int
        val totalShots = shots as Int
        val totalPots = pots as Int
        val bestStreak = streak as Int
        val totalPlayTimeMs = playTime as Long
        val overallAccuracy = if (totalShots > 0) totalPots.toFloat() / totalShots * 100f else 0f

        // Last 10 matches accuracy
        val last10Cursor = db.rawQuery(
            "SELECT COALESCE(SUM(total_pots),0), COALESCE(SUM(total_shots),0) FROM (SELECT * FROM $T_MATCHES ORDER BY timestamp DESC LIMIT 10)",
            null
        )
        val avgAccLast10 = last10Cursor.use {
            if (it.moveToFirst()) {
                val p = it.getInt(0)
                val s = it.getInt(1)
                if (s > 0) p.toFloat() / s * 100f else 0f
            } else 0f
        }

        // Improvement: compare first 5 matches to last 5
        val improvement = calculateImprovement(db)

        // Pocket distribution
        val pocketDist = mutableMapOf<String, Int>()
        val pocketCursor = db.rawQuery(
            "SELECT pocket_index, COUNT(*) FROM $T_SHOTS WHERE potted = 1 AND pocket_index >= 0 GROUP BY pocket_index",
            null
        )
        pocketCursor.use {
            while (it.moveToNext()) {
                val name = ShotCalculator.POCKET_NAMES.getOrElse(it.getInt(0)) { "Unknown" }
                pocketDist[name] = it.getInt(1)
            }
        }

        // Difficulty distribution
        val diffDist = mutableMapOf<String, Int>()
        val diffCursor = db.rawQuery(
            "SELECT difficulty, COUNT(*) FROM $T_SHOTS WHERE potted = 1 AND difficulty != '' GROUP BY difficulty",
            null
        )
        diffCursor.use {
            while (it.moveToNext()) {
                diffDist[it.getString(0)] = it.getInt(1)
            }
        }

        // Angle analysis — find weakest and strongest 45° ranges
        val angleSuccess = mutableMapOf<String, Pair<Int, Int>>() // range -> (pots, total)
        val ranges = listOf("0-45", "45-90", "90-135", "135-180", "180-225", "225-270", "270-315", "315-360")
        for (range in ranges) {
            val parts = range.split("-")
            val low = parts[0].toFloat()
            val high = parts[1].toFloat()
            val angleCursor = db.rawQuery(
                "SELECT COALESCE(SUM(potted),0), COUNT(*) FROM $T_SHOTS WHERE angle_deg >= ? AND angle_deg < ?",
                arrayOf(low.toString(), high.toString())
            )
            angleCursor.use {
                if (it.moveToFirst() && it.getInt(1) > 0) {
                    angleSuccess[range] = Pair(it.getInt(0), it.getInt(1))
                }
            }
        }

        val weakest = angleSuccess.minByOrNull { if (it.value.second > 0) it.value.first.toFloat() / it.value.second else 1f }?.key ?: "N/A"
        val strongest = angleSuccess.maxByOrNull { if (it.value.second > 0) it.value.first.toFloat() / it.value.second else 0f }?.key ?: "N/A"

        return Analytics(
            totalMatches = totalMatches,
            totalShots = totalShots,
            totalPots = totalPots,
            overallAccuracy = overallAccuracy,
            bestStreak = bestStreak,
            totalPlayTimeMs = totalPlayTimeMs,
            avgAccuracyLast10 = avgAccLast10,
            improvementPercent = improvement,
            pocketDistribution = pocketDist,
            difficultyDistribution = diffDist,
            weakestAngleRange = weakest + "°",
            strongestAngleRange = strongest + "°"
        )
    }

    private fun calculateImprovement(db: SQLiteDatabase): Float {
        val earlyCursor = db.rawQuery(
            "SELECT COALESCE(SUM(total_pots),0), COALESCE(SUM(total_shots),0) FROM (SELECT * FROM $T_MATCHES ORDER BY timestamp ASC LIMIT 5)",
            null
        )
        val earlyAcc = earlyCursor.use {
            if (it.moveToFirst() && it.getInt(1) > 0) it.getInt(0).toFloat() / it.getInt(1) * 100f else 0f
        }

        val lateCursor = db.rawQuery(
            "SELECT COALESCE(SUM(total_pots),0), COALESCE(SUM(total_shots),0) FROM (SELECT * FROM $T_MATCHES ORDER BY timestamp DESC LIMIT 5)",
            null
        )
        val lateAcc = lateCursor.use {
            if (it.moveToFirst() && it.getInt(1) > 0) it.getInt(0).toFloat() / it.getInt(1) * 100f else 0f
        }

        return lateAcc - earlyAcc
    }

    fun getRecentMatches(limit: Int = 20): List<MatchRecord> {
        val matches = mutableListOf<MatchRecord>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, timestamp, total_shots, total_pots, best_streak, duration_ms, favorite_pocket, drill_category FROM $T_MATCHES ORDER BY timestamp DESC LIMIT ?",
            arrayOf(limit.toString())
        )
        cursor.use {
            while (it.moveToNext()) {
                val s = it.getInt(2)
                val p = it.getInt(3)
                matches.add(MatchRecord(
                    id = it.getLong(0),
                    timestamp = it.getLong(1),
                    totalShots = s,
                    totalPots = p,
                    accuracy = if (s > 0) p.toFloat() / s * 100f else 0f,
                    bestStreak = it.getInt(4),
                    durationMs = it.getLong(5),
                    favoritePocket = it.getString(6) ?: "None",
                    drillCategory = it.getString(7)
                ))
            }
        }
        return matches
    }
}
