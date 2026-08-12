package com.carromtrainer

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class SessionTracker(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "carrom_trainer.db"
        private const val DB_VERSION = 1
        private const val TABLE = "sessions"
    }

    data class SessionStats(
        val totalSessions: Int,
        val totalShots: Int,
        val totalPots: Int,
        val accuracy: Float,
        val bestStreak: Int,
        val totalPlayTimeMs: Long
    )

    data class Session(
        val id: Long,
        val startTime: Long,
        val endTime: Long,
        val shots: Int,
        val pots: Int,
        val streak: Int
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE $TABLE (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                start_time INTEGER NOT NULL,
                end_time INTEGER DEFAULT 0,
                shots INTEGER DEFAULT 0,
                pots INTEGER DEFAULT 0,
                best_streak INTEGER DEFAULT 0
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE")
        onCreate(db)
    }

    fun startSession(): Long {
        val cv = ContentValues().apply {
            put("start_time", System.currentTimeMillis())
        }
        return writableDatabase.insert(TABLE, null, cv)
    }

    fun recordShot(sessionId: Long, potted: Boolean) {
        val db = writableDatabase
        db.execSQL("UPDATE $TABLE SET shots = shots + 1 WHERE id = ?", arrayOf(sessionId))
        if (potted) {
            db.execSQL("UPDATE $TABLE SET pots = pots + 1 WHERE id = ?", arrayOf(sessionId))
        }
    }

    fun updateStreak(sessionId: Long, streak: Int) {
        writableDatabase.execSQL(
            "UPDATE $TABLE SET best_streak = MAX(best_streak, ?) WHERE id = ?",
            arrayOf(streak, sessionId)
        )
    }

    fun endSession(sessionId: Long) {
        val cv = ContentValues().apply {
            put("end_time", System.currentTimeMillis())
        }
        writableDatabase.update(TABLE, cv, "id = ?", arrayOf(sessionId.toString()))
    }

    fun getLifetimeStats(): SessionStats {
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT COUNT(*), COALESCE(SUM(shots),0), COALESCE(SUM(pots),0), COALESCE(MAX(best_streak),0), COALESCE(SUM(end_time - start_time),0) FROM $TABLE WHERE end_time > 0",
            null
        )
        cursor.use {
            if (it.moveToFirst()) {
                val sessions = it.getInt(0)
                val shots = it.getInt(1)
                val pots = it.getInt(2)
                val streak = it.getInt(3)
                val playTime = it.getLong(4)
                val accuracy = if (shots > 0) (pots.toFloat() / shots * 100f) else 0f
                return SessionStats(sessions, shots, pots, accuracy, streak, playTime)
            }
        }
        return SessionStats(0, 0, 0, 0f, 0, 0L)
    }

    fun getRecentSessions(limit: Int = 10): List<Session> {
        val sessions = mutableListOf<Session>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, start_time, end_time, shots, pots, best_streak FROM $TABLE WHERE end_time > 0 ORDER BY start_time DESC LIMIT ?",
            arrayOf(limit.toString())
        )
        cursor.use {
            while (it.moveToNext()) {
                sessions.add(Session(
                    id = it.getLong(0),
                    startTime = it.getLong(1),
                    endTime = it.getLong(2),
                    shots = it.getInt(3),
                    pots = it.getInt(4),
                    streak = it.getInt(5)
                ))
            }
        }
        return sessions
    }

    fun getCurrentSessionStats(sessionId: Long): Pair<Int, Int> {
        val cursor = readableDatabase.rawQuery(
            "SELECT shots, pots FROM $TABLE WHERE id = ?",
            arrayOf(sessionId.toString())
        )
        cursor.use {
            if (it.moveToFirst()) return Pair(it.getInt(0), it.getInt(1))
        }
        return Pair(0, 0)
    }
}
