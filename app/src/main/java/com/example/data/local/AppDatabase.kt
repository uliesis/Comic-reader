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
        ReadingGuideStepEntity::class
    ],
    version = 9,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun readingStatsDao(): ReadingStatsDao
    abstract fun collectionDao(): CollectionDao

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
                        MIGRATION_8_9
                    )
                    .build()
                    .also { instance = it }
            }
        }
    }
}
