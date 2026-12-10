package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {

    @Query("SELECT * FROM linked_folders ORDER BY addedAt DESC")
    fun observeFolders(): Flow<List<LinkedFolderEntity>>

    @Query("SELECT * FROM linked_folders")
    suspend fun getAllFoldersOnce(): List<LinkedFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: LinkedFolderEntity)

    @Query("DELETE FROM linked_folders WHERE treeUri = :treeUri")
    suspend fun deleteFolder(treeUri: String)

    @Query("SELECT * FROM comic_books ORDER BY CASE WHEN lastReadAt > 0 THEN 0 ELSE 1 END, lastReadAt DESC, title COLLATE NOCASE ASC")
    fun observeAllBooks(): Flow<List<ComicBookEntity>>

    @Query("SELECT * FROM comic_books WHERE documentUri = :documentUri LIMIT 1")
    fun observeBook(documentUri: String): Flow<ComicBookEntity?>

    @Query("SELECT * FROM comic_books WHERE documentUri = :documentUri LIMIT 1")
    suspend fun getBookOnce(documentUri: String): ComicBookEntity?

    @Query("SELECT * FROM comic_books WHERE folderUri = :folderUri")
    suspend fun getBooksForFolderOnce(folderUri: String): List<ComicBookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: ComicBookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBooks(books: List<ComicBookEntity>)

    @Query("DELETE FROM comic_books WHERE folderUri = :folderUri")
    suspend fun deleteBooksForFolder(folderUri: String)

    @Query("DELETE FROM comic_books WHERE folderUri = :folderUri AND documentUri NOT IN (:keepUris)")
    suspend fun deleteMissingBooksInFolder(folderUri: String, keepUris: List<String>)

    @Query("DELETE FROM comic_books WHERE documentUri = :documentUri")
    suspend fun deleteBook(documentUri: String)

    @Query(
        "UPDATE comic_books SET currentPage = :page, currentPanelIndex = :panelIndex, pageCount = :pageCount, lastReadAt = :lastReadAt WHERE documentUri = :documentUri"
    )
    suspend fun updateReadingProgress(
        documentUri: String,
        page: Int,
        panelIndex: Int,
        pageCount: Int,
        lastReadAt: Long
    )

    @Query(
        "UPDATE comic_books SET readingMode = :readingMode, comicType = :comicType WHERE documentUri = :documentUri"
    )
    suspend fun updateBookSettings(
        documentUri: String,
        readingMode: String,
        comicType: String
    )

    @Query("SELECT * FROM custom_page_panels WHERE documentUri = :documentUri AND pageIndex = :pageIndex LIMIT 1")
    suspend fun getCustomPagePanels(documentUri: String, pageIndex: Int): CustomPagePanelsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomPagePanels(entity: CustomPagePanelsEntity)

    @Query("DELETE FROM custom_page_panels WHERE documentUri = :documentUri AND pageIndex = :pageIndex")
    suspend fun deleteCustomPagePanels(documentUri: String, pageIndex: Int)

    @Query("DELETE FROM custom_page_panels WHERE documentUri = :documentUri")
    suspend fun deleteAllCustomPanelsForBook(documentUri: String)

    @Query("SELECT * FROM detected_page_bubbles WHERE documentUri = :documentUri AND pageIndex = :pageIndex LIMIT 1")
    suspend fun getDetectedPageBubbles(documentUri: String, pageIndex: Int): DetectedPageBubblesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDetectedPageBubbles(entity: DetectedPageBubblesEntity)

    @Query("DELETE FROM detected_page_bubbles WHERE documentUri = :documentUri")
    suspend fun deleteAllDetectedBubblesForBook(documentUri: String)
}
