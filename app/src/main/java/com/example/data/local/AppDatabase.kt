package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        LinkedFolderEntity::class,
        ComicBookEntity::class,
        CustomPagePanelsEntity::class,
        BookPageIndexEntity::class,
        DetectedPagePanelsEntity::class,
        ReadingHistoryEntity::class,
        ReadingDailyStatsEntity::class,
        ReadingCountedPageEntity::class,
        CollectionComicEntity::class,
        ReadingGuideEntity::class,
        ReadingGuideStepEntity::class,
        ComicLinkEntity::class,
        UserIdiomEntity::class,
        CustomPageBubblesEntity::class,
        PageBookmarkEntity::class
    ],
    version = 15,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun readingStatsDao(): ReadingStatsDao
    abstract fun collectionDao(): CollectionDao
    abstract fun userIdiomDao(): UserIdiomDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_page_panels` (
                        `documentUri` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `panelsJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`documentUri`, `pageIndex`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `comic_books` ADD COLUMN `lastModifiedAt` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `book_page_index` (
                        `documentUri` TEXT NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `lastModifiedAt` INTEGER NOT NULL,
                        `format` TEXT NOT NULL,
                        `entriesJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`documentUri`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `detected_page_panels` (
                        `documentUri` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `lastModifiedAt` INTEGER NOT NULL,
                        `panelsJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`documentUri`, `pageIndex`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `comic_books` ADD COLUMN `hasCustomCover` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "UPDATE `comic_books` SET `coverPath` = NULL WHERE `hasCustomCover` = 0"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `comic_books` ADD COLUMN `manualSeriesName` TEXT DEFAULT NULL"
                )
                db.execSQL(
                    "ALTER TABLE `comic_books` ADD COLUMN `seriesExcluded` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `comic_books` ADD COLUMN `scanPreset` TEXT NOT NULL DEFAULT 'ORIGINAL'")
                db.execSQL("ALTER TABLE `comic_books` ADD COLUMN `scanContrast` REAL NOT NULL DEFAULT 1.0")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_history` (
                        `documentUri` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `seriesName` TEXT DEFAULT NULL,
                        `totalPages` INTEGER NOT NULL DEFAULT 0,
                        `pagesRead` INTEGER NOT NULL DEFAULT 0,
                        `readingTimeMs` INTEGER NOT NULL DEFAULT 0,
                        `lastReadAt` INTEGER NOT NULL DEFAULT 0,
                        `finishedAt` INTEGER DEFAULT NULL,
                        `isFinished` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`documentUri`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_daily_stats` (
                        `dayKey` TEXT NOT NULL,
                        `yearMonth` TEXT NOT NULL,
                        `pagesRead` INTEGER NOT NULL DEFAULT 0,
                        `readingTimeMs` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`dayKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_counted_pages` (
                        `documentUri` TEXT NOT NULL,
                        `dayKey` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        PRIMARY KEY(`documentUri`, `dayKey`, `pageIndex`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `collection_comics` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `issueNumber` TEXT NOT NULL DEFAULT '',
                        `issueSortOrder` REAL NOT NULL DEFAULT 0.0,
                        `publisher` TEXT NOT NULL DEFAULT '',
                        `seriesName` TEXT NOT NULL,
                        `format` TEXT NOT NULL DEFAULT 'DIGITAL',
                        `status` TEXT NOT NULL DEFAULT 'LO_QUIERO',
                        `coverUrl` TEXT DEFAULT NULL,
                        `customCoverUrl` TEXT DEFAULT NULL,
                        `releaseDate` TEXT NOT NULL DEFAULT '',
                        `source` TEXT NOT NULL DEFAULT '',
                        `externalSeriesId` TEXT NOT NULL DEFAULT '',
                        `externalIssueId` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_collection_comics_source_externalSeriesId_externalIssueId` ON `collection_comics` (`source`, `externalSeriesId`, `externalIssueId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_collection_comics_publisher_seriesName` ON `collection_comics` (`publisher`, `seriesName`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_guides` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `publisher` TEXT NOT NULL DEFAULT '',
                        `seriesName` TEXT NOT NULL DEFAULT '',
                        `source` TEXT NOT NULL DEFAULT '',
                        `externalSeriesId` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_guide_steps` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `guideId` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `linkedComicId` INTEGER DEFAULT NULL,
                        `title` TEXT NOT NULL,
                        `issueNumber` TEXT NOT NULL DEFAULT '',
                        `publisher` TEXT NOT NULL DEFAULT '',
                        `seriesName` TEXT NOT NULL DEFAULT '',
                        `coverUrl` TEXT DEFAULT NULL,
                        `releaseDate` TEXT NOT NULL DEFAULT '',
                        `isRead` INTEGER NOT NULL DEFAULT 0,
                        `isReading` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(`guideId`) REFERENCES `reading_guides`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reading_guide_steps_guideId_sortOrder` ON `reading_guide_steps` (`guideId`, `sortOrder`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reading_guide_steps_linkedComicId` ON `reading_guide_steps` (`linkedComicId`)"
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `comic_links` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `documentUri` TEXT NOT NULL,
                        `guideStepId` INTEGER DEFAULT NULL,
                        `collectionComicId` INTEGER DEFAULT NULL,
                        `guideId` INTEGER DEFAULT NULL,
                        `source` TEXT NOT NULL DEFAULT '',
                        `externalSeriesId` TEXT NOT NULL DEFAULT '',
                        `externalIssueId` TEXT NOT NULL DEFAULT '',
                        `issueNumber` TEXT NOT NULL DEFAULT '',
                        `year` TEXT NOT NULL DEFAULT '',
                        `normalizedTitle` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_comic_links_documentUri` ON `comic_links` (`documentUri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_comic_links_guideStepId` ON `comic_links` (`guideStepId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_comic_links_collectionComicId` ON `comic_links` (`collectionComicId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_comic_links_guideId` ON `comic_links` (`guideId`)")

                db.execSQL("ALTER TABLE `collection_comics` ADD COLUMN `description` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `collection_comics` ADD COLUMN `startYear` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `collection_comics` ADD COLUMN `linkedDocumentUri` TEXT DEFAULT NULL")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_collection_comics_linkedDocumentUri` ON `collection_comics` (`linkedDocumentUri`)")

                db.execSQL("ALTER TABLE `reading_guide_steps` ADD COLUMN `linkedDocumentUri` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `reading_guide_steps` ADD COLUMN `linkedFileMissing` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `reading_guide_steps` ADD COLUMN `currentPage` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `reading_guide_steps` ADD COLUMN `pageCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `reading_guide_steps` ADD COLUMN `finishedAt` INTEGER DEFAULT NULL")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_guide_steps_linkedDocumentUri` ON `reading_guide_steps` (`linkedDocumentUri`)")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reading_guides` ADD COLUMN `comicType` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `reading_guide_steps` ADD COLUMN `comicType` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reading_guide_steps` ADD COLUMN `rating` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_idioms` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sourceLanguage` TEXT NOT NULL,
                        `targetLanguage` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `target` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `isUserAdded` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_idioms_sourceLanguage_targetLanguage` ON `user_idioms` (`sourceLanguage`, `targetLanguage`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_user_idioms_sourceLanguage_targetLanguage_source` ON `user_idioms` (`sourceLanguage`, `targetLanguage`, `source`)"
                )
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_page_bubbles` (
                        `documentUri` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `bubblesJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`documentUri`, `pageIndex`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `page_bookmarks` (
                        `documentUri` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `thumbnailPath` TEXT DEFAULT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`documentUri`, `pageIndex`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "panelflow_library.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15
                    )
                    .build()
                    .also { instance = it }
            }
        }
    }
}
