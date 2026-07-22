package com.yourapp.hinglishai.data.models

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Entity class representing word frequency data stored in Room database.
 * Each time a user types a word and submits it (by pressing space or punctuation),
 * the count for that word is incremented.
 */
@Entity(tableName = "word_frequency")
data class WordFrequency(
    @PrimaryKey(autoGenerate = false)
    val word: String,
    val count: Int = 1
)
