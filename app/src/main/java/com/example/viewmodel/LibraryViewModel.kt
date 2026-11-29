package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.BookmarkEntity
import com.example.data.local.CollectionEntity
import com.example.data.local.DocumentEntity
import com.example.data.local.DocumentWithMeta
import com.example.data.local.TagEntity
import com.example.data.local.UserPreferences
import com.example.data.model.AppThemeMode
import com.example.data.model.DocumentFormat
import com.example.data.repository.FolioRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryFilterState(
    val searchQuery: String = "",
    val selectedFormat: DocumentFormat? = null,
    val selectedCollectionId: Long? = null,
    val selectedTagId: Long? = null
)

data class OpenDocumentEvent(
    val documentId: Long,
    val startInEditMode: Boolean = false,
    val initialPosition: Int? = null
)

data class LibraryUiState(
    val allDocuments: List<DocumentWithMeta> = emptyList(),
    val filteredDocuments: List<DocumentWithMeta> = emptyList(),
    val favoriteDocuments: List<DocumentWithMeta> = emptyList(),
    val collections: List<CollectionEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val allBookmarks: List<BookmarkEntity> = emptyList(),
    val filter: LibraryFilterState = LibraryFilterState(),
    val preferences: UserPreferences = UserPreferences(),
    val snackbarMessage: String? = null,
    val openEvent: OpenDocumentEvent? = null,
    val isBusy: Boolean = false
)

class LibraryViewModel(private val repository: FolioRepository) : ViewModel() {

    private val filterFlow = MutableStateFlow(LibraryFilterState())
    private val snackbarFlow = MutableStateFlow<String?>(null)
    private val openEventFlow = MutableStateFlow<OpenDocumentEvent?>(null)
    private val busyFlow = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            repository.purgeLegacySamplesIfNeeded()
        }
    }

    private val baseDataFlow = combine(
        repository.allDocuments,
        repository.collections,
        repository.tags,
        repository.allBookmarks,
        repository.userPreferences
    ) { docs, cols, tags, bookmarks, prefs ->
        BaseLibraryData(docs, cols, tags, bookmarks, prefs)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        baseDataFlow,
        filterFlow,
        snackbarFlow,
        openEventFlow,
        busyFlow
    ) { base, filter, snack, openEv, busy ->
        val query = filter.searchQuery.trim().lowercase()
        val filtered = base.docs.filter { item ->
            val matchesFormat = filter.selectedFormat == null || item.document.format == filter.selectedFormat
            val matchesCollection = filter.selectedCollectionId == null || item.document.collectionId == filter.selectedCollectionId
            val matchesTag = filter.selectedTagId == null || item.tags.any { it.id == filter.selectedTagId }
            val matchesQuery = query.isEmpty() ||
                item.document.displayName.lowercase().contains(query) ||
                item.document.format.label.lowercase().contains(query) ||
                item.tags.any { it.name.lowercase().contains(query) } ||
                (item.collection?.name?.lowercase()?.contains(query) == true)
            matchesFormat && matchesCollection && matchesTag && matchesQuery
        }
        val favorites = base.docs.filter { it.document.isFavorite }

        LibraryUiState(
            allDocuments = base.docs,
            filteredDocuments = filtered,
            favoriteDocuments = favorites,
            collections = base.collections,
            tags = base.tags,
            allBookmarks = base.bookmarks,
            filter = filter,
            preferences = base.preferences,
            snackbarMessage = snack,
            openEvent = openEv,
            isBusy = busy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibraryUiState()
    )

    fun updateSearchQuery(query: String) {
        filterFlow.value = filterFlow.value.copy(searchQuery = query)
    }

    fun selectFormat(format: DocumentFormat?) {
        val current = filterFlow.value.selectedFormat
        filterFlow.value = filterFlow.value.copy(selectedFormat = if (current == format) null else format)
    }

    fun selectCollectionFilter(collectionId: Long?) {
        val current = filterFlow.value.selectedCollectionId
        filterFlow.value = filterFlow.value.copy(selectedCollectionId = if (current == collectionId) null else collectionId)
    }

    fun selectTagFilter(tagId: Long?) {
        val current = filterFlow.value.selectedTagId
        filterFlow.value = filterFlow.value.copy(selectedTagId = if (current == tagId) null else tagId)
    }

    fun clearFilters() {
        filterFlow.value = LibraryFilterState()
    }

    fun importUri(uri: Uri) {
        viewModelScope.launch {
            busyFlow.value = true
            val result = repository.importExternalUri(uri)
            busyFlow.value = false
            result.onSuccess { docId ->
                openEventFlow.value = OpenDocumentEvent(documentId = docId, startInEditMode = false)
            }.onFailure { err ->
                snackbarFlow.value = err.message ?: "Unable to open selected file."
            }
        }
    }

    fun createNewDocument(title: String, format: DocumentFormat, collectionId: Long? = null) {
        viewModelScope.launch {
            busyFlow.value = true
            val result = repository.createBlankDocument(title, format, collectionId)
            busyFlow.value = false
            result.onSuccess { docId ->
                openEventFlow.value = OpenDocumentEvent(documentId = docId, startInEditMode = true)
            }.onFailure { err ->
                snackbarFlow.value = err.message ?: "Could not create document."
            }
        }
    }

    fun toggleFavorite(documentId: Long) {
        viewModelScope.launch { repository.toggleFavorite(documentId) }
    }

    fun renameDocument(documentId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameDocument(documentId, newName)
            snackbarFlow.value = "Document renamed"
        }
    }

    fun deleteDocument(doc: DocumentEntity) {
        viewModelScope.launch {
            repository.deleteDocument(doc)
            snackbarFlow.value = "Removed \"${doc.displayName}\""
        }
    }

    fun assignCollection(documentId: Long, collectionId: Long?) {
        viewModelScope.launch { repository.assignCollection(documentId, collectionId) }
    }

    fun createCollection(name: String, colorHex: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createCollection(name, colorHex)
            snackbarFlow.value = "Created collection \"$name\""
        }
    }

    fun deleteCollection(id: Long) {
        viewModelScope.launch {
            if (filterFlow.value.selectedCollectionId == id) {
                filterFlow.value = filterFlow.value.copy(selectedCollectionId = null)
            }
            repository.deleteCollection(id)
        }
    }

    fun createTag(name: String, colorHex: String, attachToDocumentId: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val tagId = repository.createOrGetTag(name, colorHex)
            if (attachToDocumentId != null && tagId > 0) {
                repository.toggleDocumentTag(attachToDocumentId, tagId, currentlyAttached = false)
            }
        }
    }

    fun deleteTag(tagId: Long) {
        viewModelScope.launch {
            if (filterFlow.value.selectedTagId == tagId) {
                filterFlow.value = filterFlow.value.copy(selectedTagId = null)
            }
            repository.deleteTag(tagId)
        }
    }

    fun toggleTagForDocument(documentId: Long, tagId: Long, currentlyAttached: Boolean) {
        viewModelScope.launch {
            repository.toggleDocumentTag(documentId, tagId, currentlyAttached)
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch { repository.deleteBookmark(bookmarkId) }
    }

    fun cycleThemeMode() {
        viewModelScope.launch {
            val next = when (uiState.value.preferences.themeMode) {
                AppThemeMode.SYSTEM -> AppThemeMode.LIGHT
                AppThemeMode.LIGHT -> AppThemeMode.DARK
                AppThemeMode.DARK -> AppThemeMode.SYSTEM
            }
            repository.setThemeMode(next)
            snackbarFlow.value = "Theme: ${next.name.lowercase().replaceFirstChar { it.uppercase() }}"
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            repository.setOnboardingCompleted(true)
        }
    }

    fun consumeSnackbar() {
        snackbarFlow.value = null
    }

    fun consumeOpenEvent() {
        openEventFlow.value = null
    }

    private data class BaseLibraryData(
        val docs: List<DocumentWithMeta>,
        val collections: List<CollectionEntity>,
        val tags: List<TagEntity>,
        val bookmarks: List<BookmarkEntity>,
        val preferences: UserPreferences
    )

    class Factory(private val repository: FolioRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(repository) as T
        }
    }
}
