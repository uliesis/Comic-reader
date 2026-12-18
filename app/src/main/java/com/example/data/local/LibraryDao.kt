package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    @Query("SELECT * FROM comic_books")
    suspend fun getAllBooksOnce(): List<ComicBookEntity>

    @Query("SELECT * FROM comic_books WHERE folderUri = :folderUri")
    suspend fun getBooksForFolderOnce(folderUri: String): List<ComicBookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: ComicBookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBooks(books: List<ComicBookEntity>)

    @Query("DELETE FROM comic_books WHERE folderUri = :folderUri")
    suspend fun deleteBooksForFolder(folderUri: String)

    @Query("DELETE FROM comic_books WHERE documentUri IN (:uris)")
    suspend fun deleteBooksByUris(uris: List<String>)

    @Query("DELETE FROM comic_books WHERE documentUri = :documentUri")
    suspend fun deleteBook(documentUri: String)

    @Query("UPDATE comic_books SET coverPath = :coverPath, hasCustomCover = :hasCustomCover WHERE documentUri = :documentUri")
    suspend fun updateBookCover(documentUri: String, coverPath: String?, hasCustomCover: Boolean = false)

    @Query("UPDATE comic_books SET pageCount = :pageCount, format = :format WHERE documentUri = :documentUri")
    suspend fun updateBookPageCountAndFormat(documentUri: String, pageCount: Int, format: String)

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
        "UPDATE comic_books SET readingMode = :readingMode, comicType = :comicType, scanPreset = :scanPreset, scanContrast = :scanContrast WHERE documentUri = :documentUri"
    )
    suspend fun updateBookSettings(
        documentUri: String,
        readingMode: String,
        comicType: String,
        scanPreset: String,
        scanContrast: Float
    )

    @Query(
        "UPDATE comic_books SET manualSeriesName = :manualSeriesName, seriesExcluded = :seriesExcluded WHERE documentUri = :documentUri"
    )
    suspend fun updateBookManualSeries(
        documentUri: String,
        manualSeriesName: String?,
        seriesExcluded: Boolean
    )

    @Query(
        "UPDATE comic_books SET manualSeriesName = :manualSeriesName, seriesExcluded = 0 WHERE documentUri IN (:documentUris)"
    )
    suspend fun updateBooksManualSeriesByUris(
        documentUris: List<String>,
        manualSeriesName: String?
    )

    @Query(
        "UPDATE comic_books SET manualSeriesName = NULL, seriesExcluded = 1 WHERE documentUri IN (:documentUris)"
    )
    suspend fun removeBooksFromSeriesByUris(documentUris: List<String>)

    @Transaction
    suspend fun updateBooksManualSeriesBatch(
        documentUris: List<String>,
        manualSeriesName: String
    ) {
        documentUris.chunked(400).forEach { chunk ->
            updateBooksManualSeriesByUris(chunk, manualSeriesName)
        }
    }

    @Transaction
    suspend fun removeBooksFromSeriesBatch(documentUris: List<String>) {
        documentUris.chunked(400).forEach { chunk ->
            removeBooksFromSeriesByUris(chunk)
        }
    }

    @Query("UPDATE comic_books SET comicType = :comicType WHERE documentUri IN (:documentUris)")
    suspend fun updateBooksComicTypeByUris(documentUris: List<String>, comicType: String)

    @Transaction
    suspend fun updateBooksComicTypeBatch(documentUris: List<String>, comicType: String) {
        if (documentUris.isEmpty()) return
        documentUris.chunked(400).forEach { chunk ->
            updateBooksComicTypeByUris(chunk, comicType)
        }
    }

    @Query("UPDATE comic_books SET comicType = :comicType, readingMode = :readingMode WHERE documentUri IN (:documentUris)")
    suspend fun updateBooksComicTypeAndModeByUris(
        documentUris: List<String>,
        comicType: String,
        readingMode: String
    )

    @Transaction
    suspend fun updateBooksComicTypeAndModeBatch(
        documentUris: List<String>,
        comicType: String,
        readingMode: String
    ) {
        if (documentUris.isEmpty()) return
        documentUris.chunked(400).forEach { chunk ->
            updateBooksComicTypeAndModeByUris(chunk, comicType, readingMode)
        }
    }

    @Query("UPDATE comic_books SET currentPage = 0, currentPanelIndex = 0, lastReadAt = 0 WHERE documentUri IN (:documentUris)")
    suspend fun resetBooksProgressByUris(documentUris: List<String>)

    @Transaction
    suspend fun resetBooksProgressBatch(documentUris: List<String>) {
        if (documentUris.isEmpty()) return
        documentUris.chunked(400).forEach { chunk ->
            resetBooksProgressByUris(chunk)
        }
    }

    @Query("UPDATE comic_books SET manualSeriesName = NULL, seriesExcluded = 0")
    suspend fun resetAllManualSeriesOverrides()

    @Query("SELECT * FROM custom_page_panels WHERE documentUri = :documentUri AND pageIndex = :pageIndex LIMIT 1")
    suspend fun getCustomPagePanels(documentUri: String, pageIndex: Int): CustomPagePanelsEntity?

    @Query("SELECT * FROM custom_page_panels")
    suspend fun getAllCustomPagePanelsOnce(): List<CustomPagePanelsEntity>

    @Query("SELECT * FROM custom_page_panels WHERE documentUri = :documentUri ORDER BY pageIndex ASC")
    suspend fun getCustomPagePanelsForBook(documentUri: String): List<CustomPagePanelsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomPagePanels(entity: CustomPagePanelsEntity)

    @Query("DELETE FROM custom_page_panels WHERE documentUri = :documentUri AND pageIndex = :pageIndex")
    suspend fun deleteCustomPagePanels(documentUri: String, pageIndex: Int)

    @Query("DELETE FROM custom_page_panels WHERE documentUri = :documentUri")
    suspend fun deleteAllCustomPanelsForBook(documentUri: String)

    @Query("DELETE FROM custom_page_panels WHERE documentUri IN (:uris)")
    suspend fun deleteAllCustomPanelsByUris(uris: List<String>)

    @Query("SELECT * FROM custom_page_bubbles WHERE documentUri = :documentUri AND pageIndex = :pageIndex LIMIT 1")
    suspend fun getCustomPageBubbles(documentUri: String, pageIndex: Int): CustomPageBubblesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomPageBubbles(entity: CustomPageBubblesEntity)

    @Query("DELETE FROM custom_page_bubbles WHERE documentUri = :documentUri AND pageIndex = :pageIndex")
    suspend fun deleteCustomPageBubbles(documentUri: String, pageIndex: Int)

    @Query("DELETE FROM custom_page_bubbles WHERE documentUri = :documentUri")
    suspend fun deleteAllCustomBubblesForBook(documentUri: String)

    @Query("DELETE FROM custom_page_bubbles WHERE documentUri IN (:uris)")
    suspend fun deleteAllCustomBubblesByUris(uris: List<String>)

    @Query("SELECT * FROM book_page_index WHERE documentUri = :documentUri LIMIT 1")
    suspend fun getBookPageIndex(documentUri: String): BookPageIndexEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookPageIndex(entity: BookPageIndexEntity)

    @Query("DELETE FROM book_page_index WHERE documentUri = :documentUri")
    suspend fun deleteBookPageIndex(documentUri: String)

    @Query("DELETE FROM book_page_index WHERE documentUri IN (:uris)")
    suspend fun deleteBookPageIndexesByUris(uris: List<String>)

    @Query("SELECT * FROM detected_page_panels WHERE documentUri = :documentUri AND pageIndex = :pageIndex LIMIT 1")
    suspend fun getDetectedPagePanels(documentUri: String, pageIndex: Int): DetectedPagePanelsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDetectedPagePanels(entity: DetectedPagePanelsEntity)

    @Query("DELETE FROM detected_page_panels WHERE documentUri = :documentUri AND pageIndex = :pageIndex")
    suspend fun deleteDetectedPagePanels(documentUri: String, pageIndex: Int)

    @Query("DELETE FROM detected_page_panels WHERE documentUri = :documentUri")
    suspend fun deleteAllDetectedPanelsForBook(documentUri: String)

    @Query("DELETE FROM detected_page_panels WHERE documentUri IN (:uris)")
    suspend fun deleteAllDetectedPanelsByUris(uris: List<String>)

    @Query("SELECT * FROM page_bookmarks WHERE documentUri = :documentUri ORDER BY pageIndex ASC")
    fun observeBookmarksForBook(documentUri: String): Flow<List<PageBookmarkEntity>>

    @Query("SELECT * FROM page_bookmarks WHERE documentUri = :documentUri ORDER BY pageIndex ASC")
    suspend fun getBookmarksForBookOnce(documentUri: String): List<PageBookmarkEntity>

    @Query("SELECT * FROM page_bookmarks WHERE documentUri = :documentUri AND pageIndex = :pageIndex LIMIT 1")
    suspend fun getBookmarkOnce(documentUri: String, pageIndex: Int): PageBookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(entity: PageBookmarkEntity)

    @Query("DELETE FROM page_bookmarks WHERE documentUri = :documentUri AND pageIndex = :pageIndex")
    suspend fun deleteBookmark(documentUri: String, pageIndex: Int)

    @Query("DELETE FROM page_bookmarks WHERE documentUri = :documentUri")
    suspend fun deleteAllBookmarksForBook(documentUri: String)

    @Query("DELETE FROM page_bookmarks WHERE documentUri IN (:uris)")
    suspend fun deleteAllBookmarksByUris(uris: List<String>)

    @Transaction
    suspend fun deleteBooksAndCachesBatch(uris: List<String>) {
        if (uris.isEmpty()) return
        uris.chunked(400).forEach { chunk ->
            deleteBooksByUris(chunk)
            deleteAllCustomPanelsByUris(chunk)
            deleteAllCustomBubblesByUris(chunk)
            deleteBookPageIndexesByUris(chunk)
            deleteAllDetectedPanelsByUris(chunk)
            deleteAllBookmarksByUris(chunk)
        }
    }

    @Transaction
    suspend fun commitFolderScanBatch(
        folder: LinkedFolderEntity,
        booksToUpsert: List<ComicBookEntity>,
        removedBookUris: List<String>,
        staleCacheBookUris: List<String>
    ) {
        upsertFolder(folder)
        if (booksToUpsert.isNotEmpty()) {
            booksToUpsert.chunked(200).forEach { chunk ->
                upsertBooks(chunk)
            }
        }
        if (removedBookUris.isNotEmpty()) {
            removedBookUris.chunked(400).forEach { chunk ->
                deleteBooksByUris(chunk)
                deleteBookPageIndexesByUris(chunk)
                deleteAllDetectedPanelsByUris(chunk)
            }
        }
        if (staleCacheBookUris.isNotEmpty()) {
            staleCacheBookUris.chunked(400).forEach { chunk ->
                deleteBookPageIndexesByUris(chunk)
                deleteAllDetectedPanelsByUris(chunk)
            }
        }
    }
}
