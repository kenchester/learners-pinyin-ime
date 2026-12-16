package com.learnerspinyin.ime.companion

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Insert
import com.learnerspinyin.ime.engine.LexiconEntry

/**
 * One row per (hanzi, reading) the learner has opened "More" on. The lookup counter is the
 * friction signal; [inDeck] controls whether the word is drilled and exported.
 * Glosses are copied in so the review screen never has to touch the 31 MB lexicon.
 */
@Entity(tableName = "word_progress", indices = [Index(value = ["simplified", "pinyinNum"], unique = true)])
data class WordProgress(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val simplified: String,
    val traditional: String,
    val pinyinToned: String,
    val pinyinNum: String,
    val tone: Int,
    val gloss1: String,
    val gloss2: String?,
    val gloss3: String?,
    val lookupCount: Int = 1,
    val firstLookupAt: Long,
    val lastLookupAt: Long,
    val inDeck: Boolean = true,
    /** Leitner box 0..4: 0 = new/forgotten. */
    val box: Int = 0,
    val lastReviewedAt: Long = 0,
    val reviewCount: Int = 0,
) {
    val glosses: List<String> get() = listOfNotNull(gloss1, gloss2, gloss3)
}

/** How often the learner chose a word from the candidates; used to float favourites up. */
@Entity(tableName = "pick_count", primaryKeys = ["simplified", "pinyinNum"])
data class PickCount(val simplified: String, val pinyinNum: String, val picks: Int)

@Dao
abstract class WordProgressDao {
    @Query("SELECT * FROM pick_count WHERE picks >= 2")
    abstract suspend fun frequentPicks(): List<PickCount>

    @Query("SELECT * FROM pick_count WHERE simplified = :simplified AND pinyinNum = :pinyinNum LIMIT 1")
    abstract suspend fun pickRow(simplified: String, pinyinNum: String): PickCount?

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    abstract suspend fun savePick(row: PickCount)

    @Transaction
    open suspend fun recordPick(simplified: String, pinyinNum: String): Int {
        val next = (pickRow(simplified, pinyinNum)?.picks ?: 0) + 1
        savePick(PickCount(simplified, pinyinNum, next))
        return next
    }

    @Query("SELECT * FROM word_progress WHERE simplified = :simplified AND pinyinNum = :pinyinNum LIMIT 1")
    abstract suspend fun find(simplified: String, pinyinNum: String): WordProgress?

    @Insert abstract suspend fun insert(row: WordProgress): Long
    @Update abstract suspend fun update(row: WordProgress)

    /** Friction list: most-looked-up first, then most recent. */
    @Query("SELECT * FROM word_progress ORDER BY lookupCount DESC, lastLookupAt DESC")
    abstract suspend fun all(): List<WordProgress>

    /** Drill order: weakest box first, then the card seen longest ago. */
    @Query("SELECT * FROM word_progress WHERE inDeck = 1 ORDER BY box ASC, lastReviewedAt ASC, lookupCount DESC")
    abstract suspend fun drillQueue(): List<WordProgress>

    @Query("SELECT * FROM word_progress WHERE inDeck = 1 ORDER BY lookupCount DESC, lastLookupAt DESC")
    abstract suspend fun deck(): List<WordProgress>

    @Query("UPDATE word_progress SET inDeck = :inDeck WHERE id = :id")
    abstract suspend fun setInDeck(id: Long, inDeck: Boolean)

    @Query("DELETE FROM word_progress WHERE id = :id")
    abstract suspend fun delete(id: Long)

    /**
     * Logs an opened "More" drawer. The first time a word is opened it goes into the deck
     * automatically; after that the counter goes up but a word the learner removed stays removed.
     * Returns the row as stored.
     */
    @Transaction
    open suspend fun recordLookup(entry: LexiconEntry, now: Long = System.currentTimeMillis()): WordProgress {
        val existing = find(entry.simplified, entry.pinyinNum)
        if (existing != null) {
            val updated = existing.copy(lookupCount = existing.lookupCount + 1, lastLookupAt = now)
            update(updated)
            return updated
        }
        val row = WordProgress(
            simplified = entry.simplified,
            traditional = entry.traditional,
            pinyinToned = entry.pinyinToned,
            pinyinNum = entry.pinyinNum,
            tone = entry.tone,
            gloss1 = entry.glosses.getOrNull(0) ?: "",
            gloss2 = entry.glosses.getOrNull(1),
            gloss3 = entry.glosses.getOrNull(2),
            firstLookupAt = now,
            lastLookupAt = now,
        )
        return row.copy(id = insert(row))
    }

    @Transaction
    open suspend fun setInDeck(entry: LexiconEntry, inDeck: Boolean) {
        find(entry.simplified, entry.pinyinNum)?.let { setInDeck(it.id, inDeck) }
    }

    /** Leitner: right answer climbs a box, wrong answer drops back to 0. */
    @Transaction
    open suspend fun review(id: Long, correct: Boolean, now: Long = System.currentTimeMillis()) {
        val all = deck().firstOrNull { it.id == id } ?: return
        update(all.copy(
            box = if (correct) minOf(all.box + 1, 4) else 0,
            lastReviewedAt = now,
            reviewCount = all.reviewCount + 1,
        ))
    }
}

@Database(entities = [WordProgress::class, PickCount::class], version = 2, exportSchema = false)
abstract class UserProgressDb : RoomDatabase() {
    abstract fun words(): WordProgressDao

    companion object {
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pick_count` (`simplified` TEXT NOT NULL, `pinyinNum` TEXT NOT NULL, " +
                        "`picks` INTEGER NOT NULL, PRIMARY KEY(`simplified`, `pinyinNum`))",
                )
            }
        }

        @Volatile private var instance: UserProgressDb? = null

        fun get(context: Context): UserProgressDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, UserProgressDb::class.java, "user_progress.db")
                .addMigrations(MIGRATION_1_2) // never fall back to destructive: this holds the learner's deck
                .build().also { instance = it }
        }
    }
}
