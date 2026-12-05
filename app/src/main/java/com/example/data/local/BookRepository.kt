package com.example.data.local

import android.content.Context
import kotlinx.coroutines.flow.Flow

class BookRepository(
    private val bookDao: BookDao,
    private val appContext: Context? = null,
) {
    fun observeBooks(): Flow<List<BookEntity>> = bookDao.observeAllBooks()

    suspend fun ensureSeeded() {
        if (bookDao.countBooks() == 0) {
            val now = System.currentTimeMillis()
            bookDao.insertAll(
                listOf(
                    BookEntity(
                        title = "The Secret History",
                        author = "Donna Tartt",
                        totalPages = 559,
                        currentPage = 214,
                        status = BookStatus.READING.name,
                        shelfTag = "Hampden Classics",
                        notes = "Greek seminar notes on Dionysian frenzy & winter term.",
                        coverTheme = CoverTheme.CLASSICAL.name,
                        updatedAtMs = now - 10_000L,
                    ),
                    BookEntity(
                        title = "The Name of the Rose",
                        author = "Umberto Eco",
                        totalPages = 536,
                        currentPage = 148,
                        status = BookStatus.READING.name,
                        shelfTag = "Medieval Philosophy",
                        notes = "Scriptorium labyrinth floorplan & Aristotle's second book.",
                        coverTheme = CoverTheme.ARCHITECTURE.name,
                        updatedAtMs = now - 20_000L,
                    ),
                    BookEntity(
                        title = "Piranesi",
                        author = "Susanna Clarke",
                        totalPages = 245,
                        currentPage = 245,
                        status = BookStatus.FINISHED.name,
                        shelfTag = "Archival Fiction",
                        notes = "The Beauty of the House is immeasurable; its Kindness infinite.",
                        coverTheme = CoverTheme.ASTRONOMY.name,
                        updatedAtMs = now - 30_000L,
                    ),
                    BookEntity(
                        title = "Babel",
                        author = "R. F. Kuang",
                        totalPages = 544,
                        currentPage = 72,
                        status = BookStatus.READING.name,
                        shelfTag = "Etymology",
                        notes = "Silver-working match-pairs and translation loss.",
                        coverTheme = CoverTheme.PARCHMENT.name,
                        updatedAtMs = now - 40_000L,
                    ),
                    BookEntity(
                        title = "If on a winter's night a traveler",
                        author = "Italo Calvino",
                        totalPages = 260,
                        currentPage = 0,
                        status = BookStatus.WANT_TO_READ.name,
                        shelfTag = "Literary Theory",
                        notes = "",
                        coverTheme = CoverTheme.CLASSICAL.name,
                        updatedAtMs = now - 50_000L,
                    ),
                )
            )
        }
    }

    suspend fun saveBook(book: BookEntity) {
        val existing = if (book.id > 0L) bookDao.getBookById(book.id) else null
        if (existing != null &&
            existing.coverImageUri.isNotBlank() &&
            existing.coverImageUri != book.coverImageUri
        ) {
            appContext?.let { CoverImageStorage.deleteOwnedCoverFile(it, existing.coverImageUri) }
        }
        val clampedTotal = book.totalPages.coerceAtLeast(1)
        val clampedPage = book.currentPage.coerceIn(0, clampedTotal)
        val resolvedStatus = when {
            clampedPage >= clampedTotal -> BookStatus.FINISHED.name
            clampedPage > 0 && book.status == BookStatus.WANT_TO_READ.name -> BookStatus.READING.name
            else -> book.status
        }
        bookDao.upsertBook(
            book.copy(
                totalPages = clampedTotal,
                currentPage = clampedPage,
                status = resolvedStatus,
                updatedAtMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun updateProgress(book: BookEntity, newPage: Int, newTotalPages: Int, newStatus: BookStatus, newNotes: String) {
        val safeTotal = newTotalPages.coerceAtLeast(1)
        val safePage = newPage.coerceIn(0, safeTotal)
        val finalStatus = when {
            newStatus == BookStatus.FINISHED -> BookStatus.FINISHED
            safePage >= safeTotal -> BookStatus.FINISHED
            safePage == 0 && newStatus == BookStatus.WANT_TO_READ -> BookStatus.WANT_TO_READ
            else -> BookStatus.READING
        }
        bookDao.updateBook(
            book.copy(
                currentPage = safePage,
                totalPages = safeTotal,
                status = finalStatus.name,
                notes = newNotes,
                updatedAtMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun deleteBook(bookId: Long) {
        val existing = bookDao.getBookById(bookId)
        bookDao.deleteById(bookId)
        appContext?.let { CoverImageStorage.deleteOwnedCoverFile(it, existing?.coverImageUri) }
    }
}
