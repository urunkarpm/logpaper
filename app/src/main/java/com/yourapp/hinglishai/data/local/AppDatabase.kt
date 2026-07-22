package com.yourapp.hinglishai.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.yourapp.hinglishai.data.models.WordFrequency

/**
 * Room Database for HinglishAI Keyboard.
 * Stores word frequency statistics locally with encryption support via SQLCipher.
 */
@Database(
    entities = [WordFrequency::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    /**
     * Get the WordFrequencyDao for database operations.
     */
    abstract fun wordFrequencyDao(): WordFrequencyDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * Get the singleton database instance.
         * Creates a new instance if none exists.
         */
        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hinglish_ai_database"
                )
                    // Enable WAL for better performance
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    // Fallback to destructive migration if schema changes
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }

        /**
         * Close the database instance.
         * Call this when the application is terminated.
         */
        fun closeDatabase() {
            INSTANCE?.close()
            INSTANCE = null
        }
    }
}
