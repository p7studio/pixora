package com.example.ui.library

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.BookEntity
import com.example.data.local.BookRepository
import com.example.data.local.BookStatus
import com.example.data.local.CoverImageStorage
import com.example.data.local.FolioDatabase
import com.example.data.local.RoomSessionStore
import com.example.data.remote.FocusRoomRepository
import com.example.telemetry.FocusSyncService
import com.example.telemetry.PermissionChecker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class LibraryUiState(
    val books: List<BookEntity> = emptyList(),
    val searchQuery: String = "",
    val selectedStatusFilter: BookStatus? = null,
    val totalBooks: Int = 0,
    val totalPagesRead: Int = 0,
    val completedBooks: Int = 0,
    val hasActiveFocusSession: Boolean = false,
)

class LibraryViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val bookRepository = BookRepository(
        bookDao = FolioDatabase.getInstance(application).bookDao(),
        appContext = application,
    )
    private val sessionStore = RoomSessionStore(application)
    private val focusRoomRepository = FocusRoomRepository(application)

    private val _searchQuery = MutableStateFlow("")
    private val _statusFilter = MutableStateFlow<BookStatus?>(null)

    private val _pendingRoomJoinCode = MutableStateFlow<String?>(null)
    val pendingRoomJoinCode: StateFlow<String?> = _pendingRoomJoinCode.asStateFlow()

    private val _joinRoomBusy = MutableStateFlow(false)
    val joinRoomBusy: StateFlow<Boolean> = _joinRoomBusy.asStateFlow()

    private val _joinRoomError = MutableStateFlow<String?>(null)
    val joinRoomError: StateFlow<String?> = _joinRoomError.asStateFlow()

    val uiState: StateFlow<LibraryUiState> = combine(
        bookRepository.observeBooks(),
        _searchQuery,
        _statusFilter,
        sessionStore.sessionFlow,
    ) { allBooks, query, filter, session ->
        val normalized = query.trim().lowercase()
        val filtered = allBooks.filter { book ->
            val matchesFilter = filter == null || BookStatus.fromRaw(book.status) == filter
            val matchesQuery = normalized.isEmpty() ||
                book.title.lowercase().contains(normalized) ||
                book.author.lowercase().contains(normalized) ||
                book.shelfTag.lowercase().contains(normalized)
            matchesFilter && matchesQuery
        }
        LibraryUiState(
            books = filtered,
            searchQuery = query,
            selectedStatusFilter = filter,
            totalBooks = allBooks.size,
            totalPagesRead = allBooks.sumOf { it.currentPage },
            completedBooks = allBooks.count { BookStatus.fromRaw(it.status) == BookStatus.FINISHED },
            hasActiveFocusSession = session.isActive,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = LibraryUiState(),
    )

    init {
        viewModelScope.launch {
            bookRepository.ensureSeeded()
        }
    }

    fun onSearchQueryChanged(newValue: String) {
        val secretCode = extractSecretRoomCode(newValue)
        if (secretCode != null) {
            _searchQuery.value = ""
            _joinRoomError.value = null
            _pendingRoomJoinCode.value = secretCode
            return
        }
        _searchQuery.value = newValue
    }

    fun dismissPendingRoomPrompt() {
        if (_joinRoomBusy.value) return
        _pendingRoomJoinCode.value = null
        _joinRoomError.value = null
    }

    fun submitPendingRoomPassword(
        password: String,
        onJoined: (String) -> Unit,
    ) {
        val code = _pendingRoomJoinCode.value ?: return
        if (password.isBlank()) {
            _joinRoomError.value = "Enter the room encryption password."
            return
        }
        viewModelScope.launch {
            _joinRoomBusy.value = true
            _joinRoomError.value = null
            val result = focusRoomRepository.joinRoom(code, password)
            result.onSuccess {
                sessionStore.saveActiveRoom(code, password)
                val app = getApplication<Application>()
                val session = sessionStore.getSession()
                if (session.consentAccepted && PermissionChecker.getStatus(app).allGranted) {
                    FocusSyncService.start(app)
                }
                _pendingRoomJoinCode.value = null
                _joinRoomError.value = null
                onJoined(code)
            }.onFailure { err ->
                _joinRoomError.value = err.message ?: "Could not join room $code."
            }
            _joinRoomBusy.value = false
        }
    }

    fun onFilterSelected(status: BookStatus?) {
        _statusFilter.value = if (_statusFilter.value == status) null else status
    }

    fun saveBook(book: BookEntity) {
        viewModelScope.launch {
            bookRepository.saveBook(book)
        }
    }

    fun updateBookProgress(
        book: BookEntity,
        newPage: Int,
        newTotalPages: Int,
        newStatus: BookStatus,
        newNotes: String,
    ) {
        viewModelScope.launch {
            bookRepository.updateProgress(book, newPage, newTotalPages, newStatus, newNotes)
        }
    }

    fun deleteBook(bookId: Long) {
        viewModelScope.launch {
            bookRepository.deleteBook(bookId)
        }
    }

    fun cleanupAbandonedCover(path: String?) {
        CoverImageStorage.deleteOwnedCoverFile(getApplication(), path)
    }

    companion object {
        private val TEN_DIGIT_CODE_REGEX = Regex("^\\d{10}$")

        fun extractSecretRoomCode(input: String): String? {
            val trimmed = input.trim()
            return if (TEN_DIGIT_CODE_REGEX.matches(trimmed)) trimmed else null
        }
    }
}
