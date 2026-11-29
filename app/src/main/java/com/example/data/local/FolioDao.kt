package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FolioDao {

    @Transaction
    @Query("SELECT * FROM documents ORDER BY lastOpenedAt DESC")
    fun observeAllDocumentsWithMeta(): Flow<List<DocumentWithMeta>>

    @Transaction
    @Query("SELECT * FROM documents WHERE id = :documentId LIMIT 1")
    fun observeDocumentWithMeta(documentId: Long): Flow<DocumentWithMeta?>

    @Transaction
    @Query("SELECT * FROM documents WHERE id = :documentId LIMIT 1")
    suspend fun getDocumentWithMeta(documentId: Long): DocumentWithMeta?

    @Query("SELECT * FROM documents WHERE uriString = :uriString LIMIT 1")
    suspend fun getDocumentByUri(uriString: String): DocumentEntity?

    @Query("SELECT COUNT(*) FROM documents")
    suspend fun getDocumentCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: DocumentEntity): Long

    @Update
    suspend fun updateDocument(document: DocumentEntity)

    @Query("UPDATE documents SET lastOpenedAt = :timestamp WHERE id = :documentId")
    suspend fun touchLastOpened(documentId: Long, timestamp: Long)

    @Query("UPDATE documents SET lastPositionIndex = :position, totalUnits = :totalUnits, lastOpenedAt = :timestamp WHERE id = :documentId")
    suspend fun updateReadingProgress(documentId: Long, position: Int, totalUnits: Int, timestamp: Long)

    @Query("UPDATE documents SET fileSizeBytes = :sizeBytes, totalUnits = :totalUnits, lastModifiedAt = :timestamp WHERE id = :documentId")
    suspend fun updateFileMetadataAfterSave(documentId: Long, sizeBytes: Long, totalUnits: Int, timestamp: Long)

    @Query("UPDATE documents SET isFavorite = NOT isFavorite WHERE id = :documentId")
    suspend fun toggleFavorite(documentId: Long)

    @Query("UPDATE documents SET displayName = :newName WHERE id = :documentId")
    suspend fun renameDocument(documentId: Long, newName: String)

    @Query("UPDATE documents SET collectionId = :collectionId WHERE id = :documentId")
    suspend fun assignCollection(documentId: Long, collectionId: Long?)

    @Query("DELETE FROM documents WHERE id = :documentId")
    suspend fun deleteDocument(documentId: Long)

    @Query("DELETE FROM documents WHERE isSample = 1")
    suspend fun deleteAllSampleDocuments()

    // Collections
    @Query("SELECT * FROM collections ORDER BY name ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Query("UPDATE collections SET name = :name, colorHex = :colorHex WHERE id = :id")
    suspend fun updateCollection(id: Long, name: String, colorHex: String)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteCollection(id: Long)

    @Query("DELETE FROM collections WHERE name IN (:names)")
    suspend fun deleteCollectionsByNames(names: List<String>)

    // Tags
    @Query("SELECT * FROM tags ORDER BY name ASC")
    fun observeTags(): Flow<List<TagEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(tag: TagEntity): Long

    @Query("SELECT * FROM tags WHERE name = :name LIMIT 1")
    suspend fun getTagByName(name: String): TagEntity?

    @Query("DELETE FROM tags WHERE id = :tagId")
    suspend fun deleteTag(tagId: Long)

    @Query("DELETE FROM tags WHERE name IN (:names)")
    suspend fun deleteTagsByNames(names: List<String>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTagToDocument(crossRef: DocumentTagCrossRef)

    @Query("DELETE FROM document_tag_cross_ref WHERE documentId = :documentId AND tagId = :tagId")
    suspend fun removeTagFromDocument(documentId: Long, tagId: Long)

    // Bookmarks
    @Query("SELECT * FROM bookmarks WHERE documentId = :documentId ORDER BY unitIndex ASC")
    fun observeBookmarksForDocument(documentId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAllBookmarks(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmark(bookmarkId: Long)

    @Query("DELETE FROM bookmarks WHERE documentId = :documentId AND unitIndex = :unitIndex")
    suspend fun deleteBookmarkAtUnit(documentId: Long, unitIndex: Int)
}
