package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class BookStatus(val label: String) {
    READING("Reading"),
    WANT_TO_READ("Queued"),
    FINISHED("Completed");

    companion object {
        fun fromRaw(raw: String): BookStatus {
            return entries.firstOrNull { it.name == raw } ?: READING
        }
    }
}

enum class CoverTheme(val label: String, val spineHex: Long) {
    CLASSICAL("Oxblood Foil", 0xFF4A1F24),
    ARCHITECTURE("Forest Edition", 0xFF1E3229),
    ASTRONOMY("Midnight Atlas", 0xFF1A2238),
    PARCHMENT("Vellum Gold", 0xFF5A462C),
}

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val author: String,
    val totalPages: Int,
    val currentPage: Int,
    val status: String = BookStatus.READING.name,
    val shelfTag: String = "Classics",
    val notes: String = "",
    val coverTheme: String = CoverTheme.CLASSICAL.name,
    val coverImageUri: String = "",
    val updatedAtMs: Long = System.currentTimeMillis(),
) {
    val progressFraction: Float
        get() = if (totalPages <= 0) 0f else (currentPage.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}
