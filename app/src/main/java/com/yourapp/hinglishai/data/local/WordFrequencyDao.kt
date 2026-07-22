package com.yourapp.hinglishai.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.yourapp.hinglishai.data.models.WordFrequency
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for WordFrequency entity.
 * Provides CRUD operations for word frequency data with Flow support for reactive updates.
 */
@Dao
interface WordFrequencyDao {

    /**
     * Insert or update a word frequency entry.
     * If the word already exists, it will be replaced (handled by OnConflictStrategy).
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(word: WordFrequency)

    /**
     * Increment the count for a specific word.
     * If the word doesn't exist, it will be created with count = 1.
     */
    @Query("""
        INSERT INTO word_frequency (word, count) 
        VALUES (:word, 1) 
        ON CONFLICT(word) DO UPDATE SET count = count + 1
    """)
    suspend fun incrementWordCount(word: String)

    /**
     * Get the top N most frequently used words, sorted by count descending.
     * Returns a Flow for reactive UI updates.
     */
    @Query("SELECT * FROM word_frequency ORDER BY count DESC LIMIT :limit")
    fun getTopWords(limit: Int = 10): Flow<List<WordFrequency>>

    /**
     * Get all word frequencies (for debugging/export purposes).
     */
    @Query("SELECT * FROM word_frequency ORDER BY count DESC")
    suspend fun getAllWords(): List<WordFrequency>

    /**
     * Delete all word frequency data (reset statistics).
     */
    @Query("DELETE FROM word_frequency")
    suspend fun deleteAll()

    /**
     * Get the count for a specific word.
     */
    @Query("SELECT count FROM word_frequency WHERE word = :word")
    suspend fun getWordCount(word: String): Int?

    /**
     * Delete a specific word from the database.
     */
    @Query("DELETE FROM word_frequency WHERE word = :word")
    suspend fun deleteWord(word: String)
}
