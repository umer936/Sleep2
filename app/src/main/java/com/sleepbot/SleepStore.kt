package com.sleepbot

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class SleepSession(
    val id: Long,
    val startedAt: Long,
    val endedAt: Long?,
    val soundFile: String?,
    val sampleCount: Int = 0,
    val soundSampleCount: Int = 0,
)

data class MovementSample(val time: Long, val level: Float)

data class SoundSample(val time: Long, val level: Float)

data class DreamEntry(val date: String, val title: String, val body: String)

class SleepStore private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "sleepbot.db", null, 2) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE sleep_sessions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                started_at INTEGER NOT NULL,
                ended_at INTEGER,
                sound_file TEXT
            )""",
        )
        db.execSQL(
            """CREATE TABLE movement_samples (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                session_id INTEGER NOT NULL REFERENCES sleep_sessions(id) ON DELETE CASCADE,
                sampled_at INTEGER NOT NULL,
                level REAL NOT NULL
            )""",
        )
        db.execSQL(
            """CREATE TABLE sound_samples (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                session_id INTEGER NOT NULL REFERENCES sleep_sessions(id) ON DELETE CASCADE,
                sampled_at INTEGER NOT NULL,
                level REAL NOT NULL
            )""",
        )
        db.execSQL(
            """CREATE TABLE dream_entries (
                date TEXT PRIMARY KEY NOT NULL,
                title TEXT NOT NULL,
                body TEXT NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX movement_session_idx ON movement_samples(session_id, sampled_at)")
        db.execSQL("CREATE INDEX sound_session_idx ON sound_samples(session_id, sampled_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE sleep_sessions ADD COLUMN sound_file TEXT")
            db.execSQL(
                """CREATE TABLE sound_samples (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id INTEGER NOT NULL REFERENCES sleep_sessions(id) ON DELETE CASCADE,
                    sampled_at INTEGER NOT NULL,
                    level REAL NOT NULL
                )""",
            )
            db.execSQL("CREATE INDEX sound_session_idx ON sound_samples(session_id, sampled_at)")
        }
    }

    @Synchronized
    fun startSession(
        startedAt: Long = System.currentTimeMillis(),
        soundFile: String? = null,
    ): Long {
        val values = ContentValues().apply {
            put("started_at", startedAt)
            if (soundFile != null) put("sound_file", soundFile)
        }
        return writableDatabase.insertOrThrow("sleep_sessions", null, values)
    }

    @Synchronized
    fun setSoundFile(id: Long, path: String?) {
        val values = ContentValues().apply {
            if (path == null) putNull("sound_file") else put("sound_file", path)
        }
        writableDatabase.update("sleep_sessions", values, "id = ?", arrayOf(id.toString()))
    }

    @Synchronized
    fun endSession(id: Long, endedAt: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply { put("ended_at", endedAt) }
        writableDatabase.update(
            "sleep_sessions",
            values,
            "id = ? AND ended_at IS NULL",
            arrayOf(id.toString()),
        )
    }

    @Synchronized
    fun addMovementSample(sessionId: Long, time: Long, level: Float) {
        val values = ContentValues().apply {
            put("session_id", sessionId)
            put("sampled_at", time)
            put("level", level.coerceIn(0f, 100f))
        }
        writableDatabase.insertOrThrow("movement_samples", null, values)
    }

    @Synchronized
    fun addSoundSample(sessionId: Long, time: Long, level: Float) {
        val values = ContentValues().apply {
            put("session_id", sessionId)
            put("sampled_at", time)
            put("level", level.coerceIn(0f, 100f))
        }
        writableDatabase.insertOrThrow("sound_samples", null, values)
    }

    @Synchronized
    fun sessions(): List<SleepSession> {
        val result = mutableListOf<SleepSession>()
        readableDatabase.rawQuery(
            """SELECT s.id, s.started_at, s.ended_at, s.sound_file,
                      (SELECT COUNT(*) FROM movement_samples m WHERE m.session_id = s.id),
                      (SELECT COUNT(*) FROM sound_samples a WHERE a.session_id = s.id)
               FROM sleep_sessions s
               ORDER BY s.started_at DESC""",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += SleepSession(
                    id = cursor.getLong(0),
                    startedAt = cursor.getLong(1),
                    endedAt = if (cursor.isNull(2)) null else cursor.getLong(2),
                    soundFile = if (cursor.isNull(3)) null else cursor.getString(3),
                    sampleCount = cursor.getInt(4),
                    soundSampleCount = cursor.getInt(5),
                )
            }
        }
        return result
    }

    @Synchronized
    fun movement(sessionId: Long): List<MovementSample> {
        val result = mutableListOf<MovementSample>()
        readableDatabase.query(
            "movement_samples",
            arrayOf("sampled_at", "level"),
            "session_id = ?",
            arrayOf(sessionId.toString()),
            null,
            null,
            "sampled_at ASC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += MovementSample(cursor.getLong(0), cursor.getFloat(1))
            }
        }
        return result
    }

    @Synchronized
    fun sound(sessionId: Long): List<SoundSample> {
        val result = mutableListOf<SoundSample>()
        readableDatabase.query(
            "sound_samples",
            arrayOf("sampled_at", "level"),
            "session_id = ?",
            arrayOf(sessionId.toString()),
            null,
            null,
            "sampled_at ASC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += SoundSample(cursor.getLong(0), cursor.getFloat(1))
            }
        }
        return result
    }

    @Synchronized
    fun dream(date: String): DreamEntry? =
        readableDatabase.query(
            "dream_entries",
            arrayOf("date", "title", "body"),
            "date = ?",
            arrayOf(date),
            null,
            null,
            null,
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                DreamEntry(cursor.getString(0), cursor.getString(1), cursor.getString(2))
            } else {
                null
            }
        }

    @Synchronized
    fun dreamDates(): Set<String> {
        val dates = mutableSetOf<String>()
        readableDatabase.query(
            "dream_entries", arrayOf("date"), null, null, null, null, null,
        ).use { cursor ->
            while (cursor.moveToNext()) dates.add(cursor.getString(0))
        }
        return dates
    }

    @Synchronized
    fun saveDream(entry: DreamEntry) {
        val values = ContentValues().apply {
            put("date", entry.date)
            put("title", entry.title)
            put("body", entry.body)
        }
        writableDatabase.insertWithOnConflict(
            "dream_entries",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    companion object {
        @Volatile
        private var instance: SleepStore? = null

        fun get(context: Context): SleepStore =
            instance ?: synchronized(this) {
                instance ?: SleepStore(context).also { instance = it }
            }
    }
}
