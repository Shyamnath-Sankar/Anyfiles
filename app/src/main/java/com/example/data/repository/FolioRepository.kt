package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.BookmarkEntity
import com.example.data.local.CollectionEntity
import com.example.data.local.DocumentEntity
import com.example.data.local.DocumentTagCrossRef
import com.example.data.local.DocumentWithMeta
import com.example.data.local.FolioDao
import com.example.data.local.PreferencesRepository
import com.example.data.local.TagEntity
import com.example.data.local.UserPreferences
import com.example.data.model.AppThemeMode
import com.example.data.model.DocumentFormat
import com.example.data.model.ReaderPaperMode
import com.example.engine.DocumentEngineCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class FolioRepository(
    private val context: Context,
    private val dao: FolioDao,
    private val preferences: PreferencesRepository,
    val engine: DocumentEngineCoordinator
) {
    val allDocuments: Flow<List<DocumentWithMeta>> = dao.observeAllDocumentsWithMeta()
    val collections: Flow<List<CollectionEntity>> = dao.observeCollections()
    val tags: Flow<List<TagEntity>> = dao.observeTags()
    val allBookmarks: Flow<List<BookmarkEntity>> = dao.observeAllBookmarks()
    val userPreferences: Flow<UserPreferences> = preferences.preferencesFlow

    fun observeDocument(documentId: Long): Flow<DocumentWithMeta?> =
        dao.observeDocumentWithMeta(documentId)

    suspend fun getDocument(documentId: Long): DocumentWithMeta? =
        dao.getDocumentWithMeta(documentId)

    suspend fun purgeLegacySamplesIfNeeded() {
        withContext(Dispatchers.IO) {
            if (!preferences.isSamplesPurged()) {
                dao.deleteAllSampleDocuments()
                runCatching {
                    File(context.filesDir, "folio_samples").takeIf { it.exists() }?.deleteRecursively()
                }
                if (dao.getDocumentCount() == 0) {
                    dao.deleteCollectionsByNames(listOf("Getting Started", "Studio Ops"))
                    dao.deleteTagsByNames(listOf("Guide", "Product", "Finance", "Catalog"))
                }
                preferences.markSamplesPurged()
            }
        }
    }

    suspend fun importExternalUri(uri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            runCatching {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.onFailure {
                runCatching {
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }

            var displayName: String? = null
            var fileSize = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) fileSize = cursor.getLong(sizeIdx)
                }
            }

            val mimeType = resolver.getType(uri)
            val fallbackName = uri.lastPathSegment?.substringAfterLast('/') ?: "Document"
            val finalName = displayName?.takeIf { it.isNotBlank() } ?: fallbackName
            val format = DocumentFormat.detectOrFallback(finalName, mimeType)

            val uriStr = uri.toString()
            val existing = dao.getDocumentByUri(uriStr)
            val now = System.currentTimeMillis()
            if (existing != null) {
                dao.touchLastOpened(existing.id, now)
                return@runCatching existing.id
            }

            val entity = DocumentEntity(
                uriString = uriStr,
                displayName = finalName,
                formatName = format.name,
                fileSizeBytes = fileSize,
                lastOpenedAt = now,
                lastModifiedAt = now,
                isInternalFile = false
            )
            dao.insertDocument(entity)
        }
    }

    suspend fun createBlankDocument(
        title: String,
        format: DocumentFormat,
        collectionId: Long? = null
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = title.trim().ifBlank { "Untitled ${format.label}" }
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val fileName = if (cleanBase.lowercase().endsWith(".${format.extension}")) {
                cleanBase
            } else {
                "$cleanBase.${format.extension}"
            }

            val docsDir = File(context.filesDir, "folio_docs").apply { mkdirs() }
            var targetFile = File(docsDir, fileName)
            var counter = 1
            while (targetFile.exists()) {
                val stem = fileName.substringBeforeLast('.')
                targetFile = File(docsDir, "${stem}_$counter.${format.extension}")
                counter++
            }

            val unitCount = engine.createBlankFile(targetFile, cleanBase.substringBeforeLast('.'), format)
            val uri = Uri.fromFile(targetFile)
            val now = System.currentTimeMillis()
            val entity = DocumentEntity(
                uriString = uri.toString(),
                displayName = targetFile.name,
                formatName = format.name,
                fileSizeBytes = targetFile.length(),
                lastOpenedAt = now,
                lastModifiedAt = now,
                collectionId = collectionId,
                totalUnits = unitCount,
                isSample = false,
                isInternalFile = true
            )
            dao.insertDocument(entity)
        }
    }

    suspend fun updateReadingProgress(documentId: Long, position: Int, totalUnits: Int) {
        dao.updateReadingProgress(documentId, position, totalUnits.coerceAtLeast(1), System.currentTimeMillis())
    }

    suspend fun updateAfterSave(documentId: Long, sizeBytes: Long, totalUnits: Int) {
        dao.updateFileMetadataAfterSave(documentId, sizeBytes, totalUnits.coerceAtLeast(1), System.currentTimeMillis())
    }

    suspend fun toggleFavorite(documentId: Long) = dao.toggleFavorite(documentId)

    suspend fun renameDocument(documentId: Long, newName: String) {
        if (newName.isNotBlank()) dao.renameDocument(documentId, newName.trim())
    }

    suspend fun assignCollection(documentId: Long, collectionId: Long?) {
        dao.assignCollection(documentId, collectionId)
    }

    suspend fun deleteDocument(doc: DocumentEntity) = withContext(Dispatchers.IO) {
        dao.deleteDocument(doc.id)
        if (doc.isInternalFile) {
            runCatching {
                Uri.parse(doc.uriString).path?.let { path ->
                    File(path).takeIf { it.exists() }?.delete()
                }
            }
        }
    }

    suspend fun createCollection(name: String, colorHex: String): Long {
        return dao.insertCollection(CollectionEntity(name = name.trim(), colorHex = colorHex))
    }

    suspend fun deleteCollection(id: Long) = dao.deleteCollection(id)

    suspend fun createOrGetTag(name: String, colorHex: String): Long {
        val clean = name.trim()
        val inserted = dao.insertTag(TagEntity(name = clean, colorHex = colorHex))
        return if (inserted != -1L) inserted else (dao.getTagByName(clean)?.id ?: -1L)
    }

    suspend fun deleteTag(tagId: Long) = dao.deleteTag(tagId)

    suspend fun toggleDocumentTag(documentId: Long, tagId: Long, currentlyAttached: Boolean) {
        if (currentlyAttached) {
            dao.removeTagFromDocument(documentId, tagId)
        } else {
            dao.addTagToDocument(DocumentTagCrossRef(documentId, tagId))
        }
    }

    suspend fun toggleBookmark(documentId: Long, unitIndex: Int, label: String, alreadyBookmarked: Boolean) {
        if (alreadyBookmarked) {
            dao.deleteBookmarkAtUnit(documentId, unitIndex)
        } else {
            dao.insertBookmark(BookmarkEntity(documentId = documentId, unitIndex = unitIndex, label = label))
        }
    }

    suspend fun deleteBookmark(bookmarkId: Long) = dao.deleteBookmark(bookmarkId)

    suspend fun setThemeMode(mode: AppThemeMode) = preferences.setThemeMode(mode)
    suspend fun setReaderPaperMode(mode: ReaderPaperMode) = preferences.setReaderPaperMode(mode)
    suspend fun setFontScale(scale: Float) = preferences.setFontScale(scale)
    suspend fun setOnboardingCompleted(completed: Boolean) = preferences.setOnboardingCompleted(completed)
}
