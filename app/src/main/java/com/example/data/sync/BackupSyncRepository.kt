package com.example.data.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.BuildConfig
import com.example.data.library.ReadingStatsCalculator
import com.example.data.local.AppDatabase
import com.example.data.local.CollectionComicEntity
import com.example.data.local.ComicBookEntity
import com.example.data.local.CustomPagePanelsEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.data.local.ReadingCountedPageEntity
import com.example.data.local.ReadingDailyStatsEntity
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.model.CollectionFormat
import com.example.model.CollectionStatus
import com.example.model.IssueNumberUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class ExportedTempFile(
    val file: File,
    val sizeBytes: Long,
    val sha256: String,
    val timestampMs: Long
)

data class FullBackupImportSummary(
    val mergedLocalBooksCount: Int,
    val pendingBooksForRelinkCount: Int,
    val importedGuidesCount: Int,
    val importedCollectionComicsCount: Int,
    val importedStatsDaysCount: Int,
    val backupTimestampMs: Long,
    val safetyBackupFile: File
)

data class IncomingComicCheckResult(
    val alreadyHasFile: Boolean,
    val alreadyHasMetadata: Boolean,
    val existingBookUri: String?
)

data class SingleComicImportResult(
    val documentUri: String,
    val title: String,
    val fileWasTransferred: Boolean,
    val isDeltaOnly: Boolean,
    val linkedToGuide: Boolean
)

class BackupSyncRepository(
    context: Context,
    private val database: AppDatabase = AppDatabase.getInstance(context),
    private val prefsStore: ReaderPreferencesStore = ReaderPreferencesStore(context),
    private val pendingStore: PendingBackupRestoreStore = PendingBackupRestoreStore(context)
) {
    private val appContext = context.applicationContext
    private val libraryDao = database.libraryDao()
    private val statsDao = database.readingStatsDao()
    private val collectionDao = database.collectionDao()

    private val syncCacheDir: File
        get() = File(appContext.cacheDir, "nearby_sync").apply { mkdirs() }

    private val safetyBackupDir: File
        get() = File(appContext.filesDir, "nearby_sync").apply { mkdirs() }

    suspend fun buildFullBackupSnapshot(
        nowMs: Long = System.currentTimeMillis()
    ): PanelFlowFullBackup = withContext(Dispatchers.IO) {
        val prefs = prefsStore.preferences.first()
        val books = libraryDao.getAllBooksOnce()
        val allPanels = libraryDao.getAllCustomPagePanelsOnce().groupBy { it.documentUri }
        val booksByUri = books.associateBy { it.documentUri }

        val backupBooks = books.map { b ->
            val panels = allPanels[b.documentUri].orEmpty().map { p ->
                BackupCustomPanelRecord(
                    pageIndex = p.pageIndex,
                    panelsJson = p.panelsJson,
                    updatedAt = p.updatedAt
                )
            }
            BackupComicRecord(
                fileName = b.fileName,
                fileSizeBytes = b.fileSizeBytes,
                title = b.title,
                format = b.format,
                pageCount = b.pageCount,
                currentPage = b.currentPage,
                currentPanelIndex = b.currentPanelIndex,
                readingMode = b.readingMode,
                comicType = b.comicType,
                lastReadAt = b.lastReadAt,
                addedAt = b.addedAt,
                manualSeriesName = b.manualSeriesName,
                seriesExcluded = b.seriesExcluded,
                scanPreset = b.scanPreset,
                scanContrast = b.scanContrast,
                customPanels = panels
            )
        }

        val collectionComics = collectionDao.getAllComicsOnce()
        val backupCollection = collectionComics.map { c ->
            val linkedBook = c.linkedDocumentUri?.let { booksByUri[it] }
            BackupCollectionComicRecord(
                exportId = c.id,
                title = c.title,
                issueNumber = c.issueNumber,
                issueSortOrder = c.issueSortOrder,
                publisher = c.publisher,
                seriesName = c.seriesName,
                format = c.format,
                status = c.status,
                coverUrl = c.coverUrl,
                customCoverUrl = c.customCoverUrl,
                releaseDate = c.releaseDate,
                source = c.source,
                externalSeriesId = c.externalSeriesId,
                externalIssueId = c.externalIssueId,
                description = c.description,
                startYear = c.startYear,
                linkedFileName = linkedBook?.fileName,
                linkedFileSizeBytes = linkedBook?.fileSizeBytes,
                createdAt = c.createdAt,
                updatedAt = c.updatedAt
            )
        }

        val guides = collectionDao.getAllGuidesOnce()
        val backupGuides = guides.map { g ->
            val steps = collectionDao.getStepsForGuideOnce(g.id)
            BackupGuideRecord(
                exportId = g.id,
                name = g.name,
                publisher = g.publisher,
                seriesName = g.seriesName,
                source = g.source,
                externalSeriesId = g.externalSeriesId,
                createdAt = g.createdAt,
                updatedAt = g.updatedAt,
                steps = steps.map { s ->
                    val linkedBook = s.linkedDocumentUri?.let { booksByUri[it] }
                    BackupGuideStepRecord(
                        sortOrder = s.sortOrder,
                        linkedCollectionExportId = s.linkedComicId,
                        linkedFileName = linkedBook?.fileName,
                        linkedFileSizeBytes = linkedBook?.fileSizeBytes,
                        linkedFileMissing = s.linkedFileMissing,
                        currentPage = s.currentPage,
                        pageCount = s.pageCount,
                        title = s.title,
                        issueNumber = s.issueNumber,
                        publisher = s.publisher,
                        seriesName = s.seriesName,
                        coverUrl = s.coverUrl,
                        releaseDate = s.releaseDate,
                        isRead = s.isRead,
                        isReading = s.isReading,
                        finishedAt = s.finishedAt,
                        createdAt = s.createdAt,
                        updatedAt = s.updatedAt,
                        rating = s.rating
                    )
                }
            )
        }

        val stepSortByStepId = HashMap<Long, Int>()
        for (g in guides) {
            for (s in collectionDao.getStepsForGuideOnce(g.id)) {
                stepSortByStepId[s.id] = s.sortOrder
            }
        }

        val comicLinks = collectionDao.getAllComicLinksOnce()
        val backupLinks = comicLinks.mapNotNull { l ->
            val linkedBook = booksByUri[l.documentUri] ?: return@mapNotNull null
            BackupComicLinkRecord(
                fileName = linkedBook.fileName,
                fileSizeBytes = linkedBook.fileSizeBytes,
                guideExportId = l.guideId,
                guideStepSortOrder = l.guideStepId?.let { stepSortByStepId[it] },
                collectionExportId = l.collectionComicId,
                source = l.source,
                externalSeriesId = l.externalSeriesId,
                externalIssueId = l.externalIssueId,
                issueNumber = l.issueNumber,
                year = l.year,
                normalizedTitle = l.normalizedTitle,
                createdAt = l.createdAt,
                updatedAt = l.updatedAt
            )
        }

        val history = statsDao.getAllHistoryOnce().map { h ->
            val linkedBook = booksByUri[h.documentUri]
            BackupReadingHistoryRecord(
                fileName = linkedBook?.fileName,
                fileSizeBytes = linkedBook?.fileSizeBytes,
                title = h.title,
                seriesName = h.seriesName,
                totalPages = h.totalPages,
                pagesRead = h.pagesRead,
                readingTimeMs = h.readingTimeMs,
                lastReadAt = h.lastReadAt,
                finishedAt = h.finishedAt,
                isFinished = h.isFinished,
                updatedAt = h.updatedAt
            )
        }

        val dailyStats = statsDao.getAllDailyStatsOnce().map { d ->
            BackupDailyStatsRecord(
                dayKey = d.dayKey,
                yearMonth = d.yearMonth,
                pagesRead = d.pagesRead,
                readingTimeMs = d.readingTimeMs
            )
        }

        PanelFlowFullBackup(
            schemaVersion = SyncBackupSchema.CURRENT_VERSION,
            backupTimestampMs = nowMs,
            deviceName = NearbyPermissionUtils.buildAdvertisingDeviceName(),
            appVersion = BuildConfig.VERSION_NAME,
            preferences = prefs,
            books = backupBooks,
            collectionComics = backupCollection,
            readingGuides = backupGuides,
            comicLinks = backupLinks,
            readingHistory = history,
            readingDailyStats = dailyStats
        )
    }

    suspend fun exportFullBackupToTempFile(): ExportedTempFile = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val snapshot = buildFullBackupSnapshot(now)
        val json = SyncBackupJsonCodec.encodeFullBackup(snapshot)
        val tempFile = File(syncCacheDir, "panelflow_backup_$now.json")
        tempFile.writeText(json, Charsets.UTF_8)
        ExportedTempFile(
            file = tempFile,
            sizeBytes = tempFile.length(),
            sha256 = NearbyPermissionUtils.sha256OfFile(tempFile),
            timestampMs = now
        )
    }

    suspend fun createLocalSafetyBackup(): File = withContext(Dispatchers.IO) {
        val snapshot = buildFullBackupSnapshot(System.currentTimeMillis())
        val json = SyncBackupJsonCodec.encodeFullBackup(snapshot)
        val target = File(safetyBackupDir, "pre_import_safety_backup.json")
        val tmp = File(safetyBackupDir, "pre_import_safety_backup.json.tmp")
        tmp.writeText(json, Charsets.UTF_8)
        tmp.renameTo(target)
        target
    }

    suspend fun importFullBackupFromFile(
        file: File,
        expectedSha256: String? = null,
        expectedSizeBytes: Long? = null
    ): FullBackupImportSummary = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile || file.length() <= 0L) {
            throw IOException("Backup file is empty or does not exist")
        }
        if (expectedSizeBytes != null && expectedSizeBytes > 0L && file.length() != expectedSizeBytes) {
            throw IOException("Backup file arrived incomplete")
        }
        if (!expectedSha256.isNullOrBlank()) {
            val actualHash = NearbyPermissionUtils.sha256OfFile(file)
            if (!actualHash.equals(expectedSha256, ignoreCase = true)) {
                throw IOException("Backup file is corrupted or incomplete")
            }
        }

        // Validate and parse full JSON BEFORE touching local database or preferences
        val rawJson = file.readText(Charsets.UTF_8)
        val backup = SyncBackupJsonCodec.decodeFullBackup(rawJson)

        // Create safety snapshot of current local data before modifying anything
        val safetyBackup = createLocalSafetyBackup()

        val now = System.currentTimeMillis()

        // 1. Merge general preferences (NEVER touches Comic Vine API key)
        applyBackupPreferences(backup.preferences)

        // 2. Match & merge local library books strictly by (fileName, fileSizeBytes)
        val localBooks = libraryDao.getAllBooksOnce()
        val localByKey = localBooks.associateBy { SyncBackupSchema.bookMatchKey(it.fileName, it.fileSizeBytes) }

        var mergedLocalBooks = 0
        val unmatchedBackupBooks = LinkedHashMap<String, BackupComicRecord>()

        for (incoming in backup.books) {
            val existing = localByKey[incoming.matchKey]
            if (existing != null) {
                mergeExistingBookKeepingLatestProgress(existing, incoming)
                mergedLocalBooks++
            } else {
                unmatchedBackupBooks[incoming.matchKey] = incoming
            }
        }

        // 3. Merge Collection comics
        val existingComics = collectionDao.getAllComicsOnce().toMutableList()
        val exportColIdToLocalId = HashMap<Long, Long>()
        var importedColCount = 0

        for (inc in backup.collectionComics) {
            val matchedLocalBook = if (!inc.linkedFileName.isNullOrBlank() && inc.linkedFileSizeBytes != null) {
                localByKey[SyncBackupSchema.bookMatchKey(inc.linkedFileName, inc.linkedFileSizeBytes)]
            } else null

            val existing = findMatchingCollectionComic(existingComics, inc)
            if (existing != null) {
                val mergedStatus = pickMoreAdvancedOrNewerStatus(existing, inc)
                val mergedDesc = existing.description?.takeIf { it.isNotBlank() } ?: inc.description
                val mergedYear = existing.startYear.ifBlank { inc.startYear }
                val mergedDate = existing.releaseDate.ifBlank { inc.releaseDate }
                val mergedPublisher = existing.publisher.ifBlank { inc.publisher }
                val mergedCover = existing.coverUrl?.takeIf { it.isNotBlank() } ?: inc.coverUrl
                val mergedCustomCover = existing.customCoverUrl?.takeIf { it.isNotBlank() } ?: inc.customCoverUrl
                val mergedUri = existing.linkedDocumentUri ?: matchedLocalBook?.documentUri
                val updated = existing.copy(
                    status = mergedStatus.name,
                    description = mergedDesc,
                    startYear = mergedYear,
                    releaseDate = mergedDate,
                    publisher = mergedPublisher,
                    coverUrl = mergedCover,
                    customCoverUrl = mergedCustomCover,
                    linkedDocumentUri = mergedUri,
                    updatedAt = maxOf(existing.updatedAt, inc.updatedAt)
                )
                collectionDao.insertComic(updated)
                exportColIdToLocalId[inc.exportId] = existing.id
            } else {
                val insertedId = collectionDao.insertComic(
                    CollectionComicEntity(
                        title = inc.title,
                        issueNumber = inc.issueNumber,
                        issueSortOrder = inc.issueSortOrder,
                        publisher = inc.publisher,
                        seriesName = inc.seriesName,
                        format = inc.format,
                        status = inc.status,
                        coverUrl = inc.coverUrl,
                        customCoverUrl = inc.customCoverUrl,
                        releaseDate = inc.releaseDate,
                        source = inc.source,
                        externalSeriesId = inc.externalSeriesId,
                        externalIssueId = inc.externalIssueId,
                        description = inc.description,
                        startYear = inc.startYear,
                        linkedDocumentUri = matchedLocalBook?.documentUri,
                        createdAt = inc.createdAt.takeIf { it > 0L } ?: now,
                        updatedAt = inc.updatedAt.takeIf { it > 0L } ?: now
                    )
                )
                exportColIdToLocalId[inc.exportId] = insertedId
                existingComics.add(
                    CollectionComicEntity(
                        id = insertedId,
                        title = inc.title,
                        issueNumber = inc.issueNumber,
                        issueSortOrder = inc.issueSortOrder,
                        publisher = inc.publisher,
                        seriesName = inc.seriesName,
                        format = inc.format,
                        status = inc.status,
                        coverUrl = inc.coverUrl,
                        customCoverUrl = inc.customCoverUrl,
                        releaseDate = inc.releaseDate,
                        source = inc.source,
                        externalSeriesId = inc.externalSeriesId,
                        externalIssueId = inc.externalIssueId,
                        description = inc.description,
                        startYear = inc.startYear,
                        linkedDocumentUri = matchedLocalBook?.documentUri
                    )
                )
                importedColCount++
            }
        }

        // 4. Merge Reading Guides & Steps
        val existingGuides = collectionDao.getAllGuidesOnce().toMutableList()
        val exportGuideToLocalId = HashMap<Long, Long>()
        val exportGuideStepToLocalId = HashMap<Pair<Long, Int>, Long>()
        var importedGuidesCount = 0

        for (incGuide in backup.readingGuides) {
            val matchedGuide = existingGuides.firstOrNull { g ->
                (incGuide.externalSeriesId.isNotBlank() &&
                    g.source.equals(incGuide.source, ignoreCase = true) &&
                    g.externalSeriesId == incGuide.externalSeriesId) ||
                    (g.name.equals(incGuide.name, ignoreCase = true) &&
                        g.seriesName.equals(incGuide.seriesName, ignoreCase = true))
            }
            val localGuideId = if (matchedGuide != null) {
                matchedGuide.id
            } else {
                val newId = collectionDao.insertGuide(
                    ReadingGuideEntity(
                        name = incGuide.name,
                        publisher = incGuide.publisher,
                        seriesName = incGuide.seriesName,
                        source = incGuide.source,
                        externalSeriesId = incGuide.externalSeriesId,
                        createdAt = incGuide.createdAt.takeIf { it > 0L } ?: now,
                        updatedAt = incGuide.updatedAt.takeIf { it > 0L } ?: now
                    )
                )
                importedGuidesCount++
                newId
            }
            exportGuideToLocalId[incGuide.exportId] = localGuideId

            val existingSteps = collectionDao.getStepsForGuideOnce(localGuideId)
            for (incStep in incGuide.steps) {
                val mappedColId = incStep.linkedCollectionExportId?.let { exportColIdToLocalId[it] }
                val matchedLocalBook = if (!incStep.linkedFileName.isNullOrBlank() && incStep.linkedFileSizeBytes != null) {
                    localByKey[SyncBackupSchema.bookMatchKey(incStep.linkedFileName, incStep.linkedFileSizeBytes)]
                } else null

                val matchedStep = existingSteps.firstOrNull { s ->
                    (mappedColId != null && s.linkedComicId == mappedColId) ||
                        (incStep.issueNumber.isNotBlank() &&
                            IssueNumberUtils.normalizeIssueNumber(s.issueNumber)
                                .equals(IssueNumberUtils.normalizeIssueNumber(incStep.issueNumber), ignoreCase = true) &&
                            s.seriesName.equals(incStep.seriesName, ignoreCase = true)) ||
                        (s.sortOrder == incStep.sortOrder && s.title.equals(incStep.title, ignoreCase = true))
                }

                if (matchedStep != null) {
                    val keepIncomingProgress = incStep.updatedAt > matchedStep.updatedAt
                    val mergedIsRead = matchedStep.isRead || incStep.isRead
                    val mergedIsReading = if (mergedIsRead) false else (matchedStep.isReading || incStep.isReading)
                    val mergedCurrentPage = if (keepIncomingProgress) incStep.currentPage else maxOf(matchedStep.currentPage, incStep.currentPage)
                    val mergedPageCount = maxOf(matchedStep.pageCount, incStep.pageCount)
                    val mergedFinishedAt = when {
                        matchedStep.finishedAt != null && incStep.finishedAt != null ->
                            minOf(matchedStep.finishedAt, incStep.finishedAt)
                        else -> matchedStep.finishedAt ?: incStep.finishedAt
                    }
                    val mergedDocUri = matchedStep.linkedDocumentUri ?: matchedLocalBook?.documentUri
                    val mergedRating = if (keepIncomingProgress) {
                        incStep.rating.coerceIn(0, 5)
                    } else if (matchedStep.rating > 0) {
                        matchedStep.rating
                    } else {
                        incStep.rating.coerceIn(0, 5)
                    }
                    collectionDao.insertStep(
                        matchedStep.copy(
                            linkedComicId = matchedStep.linkedComicId ?: mappedColId,
                            linkedDocumentUri = mergedDocUri,
                            linkedFileMissing = if (mergedDocUri != null) false else matchedStep.linkedFileMissing,
                            currentPage = mergedCurrentPage,
                            pageCount = mergedPageCount,
                            isRead = mergedIsRead,
                            isReading = mergedIsReading,
                            finishedAt = mergedFinishedAt,
                            coverUrl = matchedStep.coverUrl ?: incStep.coverUrl,
                            releaseDate = matchedStep.releaseDate.ifBlank { incStep.releaseDate },
                            updatedAt = maxOf(matchedStep.updatedAt, incStep.updatedAt),
                            rating = mergedRating
                        )
                    )
                    exportGuideStepToLocalId[incGuide.exportId to incStep.sortOrder] = matchedStep.id
                } else {
                    val newStepId = collectionDao.insertStep(
                        ReadingGuideStepEntity(
                            guideId = localGuideId,
                            sortOrder = incStep.sortOrder,
                            linkedComicId = mappedColId,
                            linkedDocumentUri = matchedLocalBook?.documentUri,
                            linkedFileMissing = false,
                            currentPage = incStep.currentPage,
                            pageCount = incStep.pageCount,
                            title = incStep.title,
                            issueNumber = incStep.issueNumber,
                            publisher = incStep.publisher,
                            seriesName = incStep.seriesName,
                            coverUrl = incStep.coverUrl,
                            releaseDate = incStep.releaseDate,
                            isRead = incStep.isRead,
                            isReading = incStep.isReading,
                            finishedAt = incStep.finishedAt,
                            createdAt = incStep.createdAt.takeIf { it > 0L } ?: now,
                            updatedAt = incStep.updatedAt.takeIf { it > 0L } ?: now,
                            rating = incStep.rating.coerceIn(0, 5)
                        )
                    )
                    exportGuideStepToLocalId[incGuide.exportId to incStep.sortOrder] = newStepId
                }
            }
        }

        // 5. Merge Comic Links (attach immediately to matched local books, or store pending for folder relink)
        val pendingLinksByKey = HashMap<String, PendingComicRestoreLink>()
        for (incLink in backup.comicLinks) {
            val localGuideId = incLink.guideExportId?.let { exportGuideToLocalId[it] }
            val localStepId = if (incLink.guideExportId != null && incLink.guideStepSortOrder != null) {
                exportGuideStepToLocalId[incLink.guideExportId to incLink.guideStepSortOrder]
            } else null
            val localColId = incLink.collectionExportId?.let { exportColIdToLocalId[it] }

            val matchedBook = localByKey[incLink.matchKey]
            if (matchedBook != null) {
                collectionDao.saveComicLinkTransaction(
                    documentUri = matchedBook.documentUri,
                    guideStepId = localStepId,
                    collectionComicId = localColId,
                    guideId = localGuideId,
                    source = incLink.source,
                    externalSeriesId = incLink.externalSeriesId,
                    externalIssueId = incLink.externalIssueId,
                    issueNumber = incLink.issueNumber,
                    year = incLink.year,
                    normalizedTitle = incLink.normalizedTitle,
                    nowMs = maxOf(incLink.updatedAt, now)
                )
            } else {
                pendingLinksByKey[incLink.matchKey] = PendingComicRestoreLink(
                    guideId = localGuideId,
                    guideStepId = localStepId,
                    collectionComicId = localColId,
                    source = incLink.source,
                    externalSeriesId = incLink.externalSeriesId,
                    externalIssueId = incLink.externalIssueId,
                    issueNumber = incLink.issueNumber,
                    year = incLink.year,
                    normalizedTitle = incLink.normalizedTitle
                )
            }
        }

        // Save unmatched books + links into PendingBackupRestoreStore so re-linking folders matches them by name + size
        val pendingEntries = unmatchedBackupBooks.values.map { bookRec ->
            PendingComicRestoreEntry(
                book = bookRec,
                link = pendingLinksByKey[bookRec.matchKey]
            )
        }
        pendingStore.upsertAll(pendingEntries)

        // 6. Merge Reading Stats (daily + per-comic history including deleted comics)
        var importedDays = 0
        for (d in backup.readingDailyStats) {
            if (d.dayKey.isBlank()) continue
            val existing = statsDao.getDailyStats(d.dayKey)
            val merged = ReadingDailyStatsEntity(
                dayKey = d.dayKey,
                yearMonth = d.yearMonth.ifBlank { d.dayKey.take(7) },
                pagesRead = maxOf(existing?.pagesRead ?: 0, d.pagesRead),
                readingTimeMs = maxOf(existing?.readingTimeMs ?: 0L, d.readingTimeMs)
            )
            statsDao.upsertDailyStats(merged)
            importedDays++
        }

        val existingHistory = statsDao.getAllHistoryOnce()
        for (h in backup.readingHistory) {
            val matchedLocalBook = if (!h.fileName.isNullOrBlank() && h.fileSizeBytes != null) {
                localByKey[SyncBackupSchema.bookMatchKey(h.fileName, h.fileSizeBytes)]
            } else null

            val matchedExisting = when {
                matchedLocalBook != null -> existingHistory.firstOrNull { it.documentUri == matchedLocalBook.documentUri }
                else -> existingHistory.firstOrNull {
                    it.title.equals(h.title, ignoreCase = true) &&
                        it.seriesName.orEmpty().equals(h.seriesName.orEmpty(), ignoreCase = true)
                }
            }
            val targetUri = matchedExisting?.documentUri
                ?: matchedLocalBook?.documentUri
                ?: "backup_history://${SyncBackupSchema.bookMatchKey(h.fileName ?: h.title, h.fileSizeBytes ?: 0L)}"

            val mergedFinished = (matchedExisting?.isFinished == true) || h.isFinished
            val mergedFinishedAt = when {
                matchedExisting?.finishedAt != null && h.finishedAt != null ->
                    minOf(matchedExisting.finishedAt, h.finishedAt)
                else -> matchedExisting?.finishedAt ?: h.finishedAt
            }
            statsDao.upsertHistory(
                ReadingHistoryEntity(
                    documentUri = targetUri,
                    title = h.title.ifBlank { matchedExisting?.title ?: "Comic" },
                    seriesName = h.seriesName ?: matchedExisting?.seriesName,
                    totalPages = maxOf(matchedExisting?.totalPages ?: 0, h.totalPages),
                    pagesRead = maxOf(matchedExisting?.pagesRead ?: 0, h.pagesRead),
                    readingTimeMs = maxOf(matchedExisting?.readingTimeMs ?: 0L, h.readingTimeMs),
                    lastReadAt = maxOf(matchedExisting?.lastReadAt ?: 0L, h.lastReadAt),
                    finishedAt = mergedFinishedAt,
                    isFinished = mergedFinished,
                    updatedAt = maxOf(matchedExisting?.updatedAt ?: 0L, h.updatedAt)
                )
            )
        }

        FullBackupImportSummary(
            mergedLocalBooksCount = mergedLocalBooks,
            pendingBooksForRelinkCount = pendingEntries.size,
            importedGuidesCount = importedGuidesCount,
            importedCollectionComicsCount = importedColCount,
            importedStatsDaysCount = importedDays,
            backupTimestampMs = backup.backupTimestampMs,
            safetyBackupFile = safetyBackup
        )
    }

    /**
     * Called during LibraryRepository.scanFolder() after files are discovered in a newly re-linked folder.
     * Matches each scanned file strictly by (fileName, fileSizeBytes) — never by path — and restores
     * pending progress, settings, custom panels, and guide/collection links.
     */
    suspend fun applyPendingBackupToScannedBooks(scannedBooks: List<ComicBookEntity>): Int =
        withContext(Dispatchers.IO) {
            if (scannedBooks.isEmpty()) return@withContext 0
            val pending = pendingStore.loadAll()
            if (pending.isEmpty()) return@withContext 0

            val consumedKeys = ArrayList<String>()
            var restoredCount = 0
            val now = System.currentTimeMillis()

            for (book in scannedBooks) {
                val key = SyncBackupSchema.bookMatchKey(book.fileName, book.fileSizeBytes)
                val entry = pending[key] ?: continue

                mergeExistingBookKeepingLatestProgress(book, entry.book)
                entry.link?.let { link ->
                    collectionDao.saveComicLinkTransaction(
                        documentUri = book.documentUri,
                        guideStepId = link.guideStepId,
                        collectionComicId = link.collectionComicId,
                        guideId = link.guideId,
                        source = link.source,
                        externalSeriesId = link.externalSeriesId,
                        externalIssueId = link.externalIssueId,
                        issueNumber = link.issueNumber,
                        year = link.year,
                        normalizedTitle = link.normalizedTitle,
                        nowMs = now
                    )
                }
                consumedKeys.add(key)
                restoredCount++
            }

            if (consumedKeys.isNotEmpty()) {
                pendingStore.removeKeys(consumedKeys)
            }
            restoredCount
        }

    // -------------------------------------------------------------------------
    // SINGLE COMIC SYNC (Export, Receiver Dedup/Diff Check, Import)
    // -------------------------------------------------------------------------

    suspend fun checkLocalComicForIncomingOffer(
        fileName: String,
        fileSizeBytes: Long
    ): IncomingComicCheckResult = withContext(Dispatchers.IO) {
        val targetKey = SyncBackupSchema.bookMatchKey(fileName, fileSizeBytes)
        val localBook = libraryDao.getAllBooksOnce().firstOrNull {
            SyncBackupSchema.bookMatchKey(it.fileName, it.fileSizeBytes) == targetKey
        }
        if (localBook == null) {
            return@withContext IncomingComicCheckResult(
                alreadyHasFile = false,
                alreadyHasMetadata = false,
                existingBookUri = null
            )
        }
        val link = collectionDao.getComicLinkByDocumentUri(localBook.documentUri)
        val hasMetadata = link != null && (link.collectionComicId != null || link.guideStepId != null)
        IncomingComicCheckResult(
            alreadyHasFile = true,
            alreadyHasMetadata = hasMetadata,
            existingBookUri = localBook.documentUri
        )
    }

    suspend fun exportSingleComicJsonToTempFile(
        book: ComicBookEntity,
        deltaOnly: Boolean
    ): ExportedTempFile = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val panels = if (deltaOnly) {
            emptyList()
        } else {
            libraryDao.getCustomPagePanelsForBook(book.documentUri).map { p ->
                BackupCustomPanelRecord(p.pageIndex, p.panelsJson, p.updatedAt)
            }
        }

        val link = collectionDao.getComicLinkByDocumentUri(book.documentUri)
        val colComic = link?.collectionComicId?.let { collectionDao.getComicById(it) }
        val step = link?.guideStepId?.let { collectionDao.getStepById(it) }
            ?: collectionDao.getStepByDocumentUri(book.documentUri)
        val guideId = link?.guideId ?: step?.guideId
        val guideEntity = guideId?.let { id -> collectionDao.getAllGuidesOnce().firstOrNull { it.id == id } }

        val backupBook = BackupComicRecord(
            fileName = book.fileName,
            fileSizeBytes = book.fileSizeBytes,
            title = book.title,
            format = book.format,
            pageCount = book.pageCount,
            currentPage = book.currentPage,
            currentPanelIndex = book.currentPanelIndex,
            readingMode = book.readingMode,
            comicType = book.comicType,
            lastReadAt = book.lastReadAt,
            addedAt = book.addedAt,
            manualSeriesName = book.manualSeriesName,
            seriesExcluded = book.seriesExcluded,
            scanPreset = book.scanPreset,
            scanContrast = book.scanContrast,
            customPanels = panels
        )

        val backupColComic = colComic?.let { c ->
            BackupCollectionComicRecord(
                exportId = c.id,
                title = c.title,
                issueNumber = c.issueNumber,
                issueSortOrder = c.issueSortOrder,
                publisher = c.publisher,
                seriesName = c.seriesName,
                format = c.format,
                status = c.status,
                coverUrl = if (deltaOnly) null else c.coverUrl,
                customCoverUrl = if (deltaOnly) null else c.customCoverUrl,
                releaseDate = c.releaseDate,
                source = c.source,
                externalSeriesId = c.externalSeriesId,
                externalIssueId = c.externalIssueId,
                description = c.description,
                startYear = c.startYear,
                linkedFileName = book.fileName,
                linkedFileSizeBytes = book.fileSizeBytes,
                createdAt = c.createdAt,
                updatedAt = c.updatedAt
            )
        }

        // Full series metadata ONLY as info (no other CBZ/CBR/PDF files); omitted if deltaOnly
        val backupGuide = if (!deltaOnly && guideEntity != null) {
            val allSteps = collectionDao.getStepsForGuideOnce(guideEntity.id)
            BackupGuideRecord(
                exportId = guideEntity.id,
                name = guideEntity.name,
                publisher = guideEntity.publisher,
                seriesName = guideEntity.seriesName,
                source = guideEntity.source,
                externalSeriesId = guideEntity.externalSeriesId,
                createdAt = guideEntity.createdAt,
                updatedAt = guideEntity.updatedAt,
                steps = allSteps.map { s ->
                    val isTargetStep = s.id == step?.id
                    BackupGuideStepRecord(
                        sortOrder = s.sortOrder,
                        linkedCollectionExportId = if (isTargetStep) colComic?.id else null,
                        linkedFileName = if (isTargetStep) book.fileName else null,
                        linkedFileSizeBytes = if (isTargetStep) book.fileSizeBytes else null,
                        linkedFileMissing = false,
                        currentPage = if (isTargetStep) book.currentPage else s.currentPage,
                        pageCount = if (isTargetStep) maxOf(book.pageCount, s.pageCount) else s.pageCount,
                        title = s.title,
                        issueNumber = s.issueNumber,
                        publisher = s.publisher,
                        seriesName = s.seriesName,
                        coverUrl = s.coverUrl,
                        releaseDate = s.releaseDate,
                        isRead = s.isRead,
                        isReading = s.isReading,
                        finishedAt = s.finishedAt,
                        createdAt = s.createdAt,
                        updatedAt = s.updatedAt,
                        rating = s.rating
                    )
                }
            )
        } else null

        val backupLink = link?.let { l ->
            BackupComicLinkRecord(
                fileName = book.fileName,
                fileSizeBytes = book.fileSizeBytes,
                guideExportId = l.guideId,
                guideStepSortOrder = step?.sortOrder,
                collectionExportId = l.collectionComicId,
                source = l.source,
                externalSeriesId = l.externalSeriesId,
                externalIssueId = l.externalIssueId,
                issueNumber = l.issueNumber,
                year = l.year,
                normalizedTitle = l.normalizedTitle,
                createdAt = l.createdAt,
                updatedAt = l.updatedAt
            )
        }

        val todayKey = ReadingStatsCalculator.formatDayKey(now)
        val historyEntity = statsDao.getHistoryForBook(book.documentUri)
        val backupReadingHistory = historyEntity?.let { h ->
            BackupReadingHistoryRecord(
                fileName = book.fileName,
                fileSizeBytes = book.fileSizeBytes,
                title = h.title,
                seriesName = h.seriesName,
                totalPages = h.totalPages,
                pagesRead = h.pagesRead,
                readingTimeMs = h.readingTimeMs,
                lastReadAt = h.lastReadAt,
                finishedAt = h.finishedAt,
                isFinished = h.isFinished,
                updatedAt = h.updatedAt
            )
        }
        val countedPagesToday = statsDao.getCountedPagesForBookOnDay(book.documentUri, todayKey)

        val progressPct = (book.progressFraction * 100f).toInt().coerceIn(0, 100)
        val payload = SingleComicSyncPayload(
            schemaVersion = SyncBackupSchema.CURRENT_VERSION,
            sentAtMs = now,
            isDeltaOnly = deltaOnly,
            fileName = book.fileName,
            fileSizeBytes = book.fileSizeBytes,
            format = book.format,
            progressPercent = progressPct,
            isFinished = book.isFinished(),
            book = backupBook,
            collectionComic = backupColComic,
            guide = backupGuide,
            targetStepSortOrder = step?.sortOrder,
            comicLink = backupLink,
            readingHistory = backupReadingHistory,
            countedPagesToday = countedPagesToday,
            rating = step?.rating?.coerceIn(0, 5) ?: 0
        )

        val json = SyncBackupJsonCodec.encodeSingleComic(payload)
        val tempFile = File(syncCacheDir, "panelflow_comic_${now}.json")
        tempFile.writeText(json, Charsets.UTF_8)
        ExportedTempFile(
            file = tempFile,
            sizeBytes = tempFile.length(),
            sha256 = NearbyPermissionUtils.sha256OfFile(tempFile),
            timestampMs = now
        )
    }

    suspend fun importSingleComicPackage(
        jsonFile: File,
        expectedJsonSha256: String?,
        receivedComicTempFile: File?,
        expectedComicSha256: String?,
        destinationFolderTreeUri: Uri?
    ): SingleComicImportResult = withContext(Dispatchers.IO) {
        if (!jsonFile.exists() || jsonFile.length() <= 0L) {
            throw IOException("Comic info file is missing")
        }
        if (!expectedJsonSha256.isNullOrBlank()) {
            val actualJsonHash = NearbyPermissionUtils.sha256OfFile(jsonFile)
            if (!actualJsonHash.equals(expectedJsonSha256, ignoreCase = true)) {
                throw IOException("Comic info arrived incomplete or corrupted")
            }
        }
        val payload = SyncBackupJsonCodec.decodeSingleComic(jsonFile.readText(Charsets.UTF_8))

        if (receivedComicTempFile != null) {
            if (!receivedComicTempFile.exists() || receivedComicTempFile.length() <= 0L) {
                throw IOException("Comic file arrived empty")
            }
            if (!expectedComicSha256.isNullOrBlank()) {
                val actualComicHash = NearbyPermissionUtils.sha256OfFile(receivedComicTempFile)
                if (!actualComicHash.equals(expectedComicSha256, ignoreCase = true)) {
                    throw IOException("Comic file arrived corrupted or incomplete")
                }
            }
        }

        val now = System.currentTimeMillis()
        val matchKey = SyncBackupSchema.bookMatchKey(payload.fileName, payload.fileSizeBytes)
        val existingBook = libraryDao.getAllBooksOnce().firstOrNull {
            SyncBackupSchema.bookMatchKey(it.fileName, it.fileSizeBytes) == matchKey
        }
        val incomingProgressIsNewer = when {
            existingBook == null -> true
            payload.book.lastReadAt > existingBook.lastReadAt -> true
            payload.book.lastReadAt < existingBook.lastReadAt -> false
            else -> payload.book.currentPage > existingBook.currentPage
        }

        val finalDocUri: String
        var fileTransferred = false

        if (existingBook != null) {
            finalDocUri = existingBook.documentUri
            mergeExistingBookKeepingLatestProgress(existingBook, payload.book)
        } else {
            val sourceTemp = receivedComicTempFile
                ?: throw IOException("Comic file was not received and does not exist on this device")
            val destUri = destinationFolderTreeUri
                ?: throw IOException("No destination folder selected to save the comic")

            val savedDocUri = copyTempFileIntoSafFolder(
                tempFile = sourceTemp,
                folderTreeUri = destUri,
                fileName = payload.fileName,
                format = payload.format
            )
            finalDocUri = savedDocUri.toString()
            fileTransferred = true

            // Ensure destination folder is registered in linked_folders
            val folderUriStr = destUri.toString()
            val existingFolder = libraryDao.getAllFoldersOnce().firstOrNull { it.treeUri == folderUriStr }
            val folderName = DocumentFile.fromTreeUri(appContext, destUri)?.name ?: "Received folder"
            val folderBooksCount = libraryDao.getBooksForFolderOnce(folderUriStr).size + 1
            libraryDao.upsertFolder(
                LinkedFolderEntity(
                    treeUri = folderUriStr,
                    displayName = existingFolder?.displayName ?: folderName,
                    addedAt = existingFolder?.addedAt ?: now,
                    lastScannedAt = now,
                    fileCount = folderBooksCount
                )
            )

            libraryDao.upsertBook(
                ComicBookEntity(
                    documentUri = finalDocUri,
                    folderUri = folderUriStr,
                    title = payload.book.title.ifBlank { payload.fileName.substringBeforeLast('.') },
                    fileName = payload.fileName,
                    format = payload.format,
                    fileSizeBytes = sourceTemp.length(),
                    lastModifiedAt = now,
                    pageCount = payload.book.pageCount,
                    currentPage = payload.book.currentPage,
                    currentPanelIndex = payload.book.currentPanelIndex,
                    readingMode = payload.book.readingMode,
                    comicType = payload.book.comicType,
                    coverPath = null,
                    hasCustomCover = false,
                    lastReadAt = payload.book.lastReadAt,
                    addedAt = now,
                    manualSeriesName = payload.book.manualSeriesName,
                    seriesExcluded = payload.book.seriesExcluded,
                    scanPreset = payload.book.scanPreset,
                    scanContrast = payload.book.scanContrast
                )
            )

            for (panel in payload.book.customPanels) {
                libraryDao.upsertCustomPagePanels(
                    CustomPagePanelsEntity(
                        documentUri = finalDocUri,
                        pageIndex = panel.pageIndex,
                        panelsJson = panel.panelsJson,
                        updatedAt = panel.updatedAt
                    )
                )
            }
        }

        // Import/merge collection metadata, synopsis, status, and full series guide info (metadata only)
        var linkedToGuide = false
        var localCollectionId: Long? = null

        val incCol = payload.collectionComic
        if (incCol != null) {
            val allCols = collectionDao.getAllComicsOnce()
            val matchedCol = findMatchingCollectionComic(allCols, incCol)
                ?: collectionDao.getComicLinkByDocumentUri(finalDocUri)?.collectionComicId?.let {
                    collectionDao.getComicById(it)
                }
            if (matchedCol != null) {
                val mergedStatus = pickMoreAdvancedOrNewerStatus(matchedCol, incCol)
                collectionDao.insertComic(
                    matchedCol.copy(
                        status = mergedStatus.name,
                        description = incCol.description?.takeIf { it.isNotBlank() } ?: matchedCol.description,
                        startYear = matchedCol.startYear.ifBlank { incCol.startYear },
                        releaseDate = matchedCol.releaseDate.ifBlank { incCol.releaseDate },
                        publisher = matchedCol.publisher.ifBlank { incCol.publisher },
                        coverUrl = matchedCol.coverUrl?.takeIf { it.isNotBlank() } ?: incCol.coverUrl,
                        customCoverUrl = matchedCol.customCoverUrl?.takeIf { it.isNotBlank() } ?: incCol.customCoverUrl,
                        linkedDocumentUri = finalDocUri,
                        updatedAt = maxOf(matchedCol.updatedAt, incCol.updatedAt, now)
                    )
                )
                localCollectionId = matchedCol.id
            } else if (!payload.isDeltaOnly) {
                localCollectionId = collectionDao.insertComic(
                    CollectionComicEntity(
                        title = incCol.title,
                        issueNumber = incCol.issueNumber,
                        issueSortOrder = incCol.issueSortOrder,
                        publisher = incCol.publisher,
                        seriesName = incCol.seriesName,
                        format = incCol.format,
                        status = incCol.status,
                        coverUrl = incCol.coverUrl,
                        customCoverUrl = incCol.customCoverUrl,
                        releaseDate = incCol.releaseDate,
                        source = incCol.source,
                        externalSeriesId = incCol.externalSeriesId,
                        externalIssueId = incCol.externalIssueId,
                        description = incCol.description,
                        startYear = incCol.startYear,
                        linkedDocumentUri = finalDocUri,
                        createdAt = incCol.createdAt.takeIf { it > 0L } ?: now,
                        updatedAt = maxOf(incCol.updatedAt, now)
                    )
                )
            }
        }

        var localGuideId: Long? = null
        var localTargetStepId: Long? = null

        val incGuide = payload.guide
        if (incGuide != null && !payload.isDeltaOnly) {
            val allGuides = collectionDao.getAllGuidesOnce()
            val matchedGuide = allGuides.firstOrNull { g ->
                (incGuide.externalSeriesId.isNotBlank() &&
                    g.source.equals(incGuide.source, ignoreCase = true) &&
                    g.externalSeriesId == incGuide.externalSeriesId) ||
                    (g.name.equals(incGuide.name, ignoreCase = true) &&
                        g.seriesName.equals(incGuide.seriesName, ignoreCase = true))
            }
            localGuideId = matchedGuide?.id ?: collectionDao.insertGuide(
                ReadingGuideEntity(
                    name = incGuide.name,
                    publisher = incGuide.publisher,
                    seriesName = incGuide.seriesName,
                    source = incGuide.source,
                    externalSeriesId = incGuide.externalSeriesId,
                    createdAt = incGuide.createdAt.takeIf { it > 0L } ?: now,
                    updatedAt = maxOf(incGuide.updatedAt, now)
                )
            )

            val existingSteps = collectionDao.getStepsForGuideOnce(localGuideId)
            for (s in incGuide.steps) {
                val isTargetStep = payload.targetStepSortOrder != null && s.sortOrder == payload.targetStepSortOrder
                val matchedStep = existingSteps.firstOrNull { ex ->
                    (isTargetStep && localCollectionId != null && ex.linkedComicId == localCollectionId) ||
                        (s.issueNumber.isNotBlank() &&
                            IssueNumberUtils.normalizeIssueNumber(ex.issueNumber)
                                .equals(IssueNumberUtils.normalizeIssueNumber(s.issueNumber), ignoreCase = true) &&
                            ex.seriesName.equals(s.seriesName, ignoreCase = true)) ||
                        (ex.sortOrder == s.sortOrder && ex.title.equals(s.title, ignoreCase = true))
                }
                val stepId = if (matchedStep != null) {
                    val mergedRead = matchedStep.isRead || s.isRead || (isTargetStep && payload.isFinished)
                    val mergedReading = if (mergedRead) false else (matchedStep.isReading || s.isReading || (isTargetStep && payload.book.currentPage > 0))
                    val mergedRating = if (isTargetStep) {
                        if (incomingProgressIsNewer) payload.rating.coerceIn(0, 5) else matchedStep.rating
                    } else {
                        matchedStep.rating
                    }
                    collectionDao.insertStep(
                        matchedStep.copy(
                            linkedComicId = if (isTargetStep) (localCollectionId ?: matchedStep.linkedComicId) else matchedStep.linkedComicId,
                            linkedDocumentUri = if (isTargetStep) finalDocUri else matchedStep.linkedDocumentUri,
                            linkedFileMissing = if (isTargetStep) false else matchedStep.linkedFileMissing,
                            currentPage = if (isTargetStep) maxOf(matchedStep.currentPage, payload.book.currentPage) else matchedStep.currentPage,
                            pageCount = if (isTargetStep) maxOf(matchedStep.pageCount, payload.book.pageCount) else matchedStep.pageCount,
                            isRead = mergedRead,
                            isReading = mergedReading,
                            finishedAt = matchedStep.finishedAt ?: s.finishedAt,
                            updatedAt = maxOf(matchedStep.updatedAt, now),
                            rating = mergedRating
                        )
                    )
                    matchedStep.id
                } else {
                    collectionDao.insertStep(
                        ReadingGuideStepEntity(
                            guideId = localGuideId,
                            sortOrder = s.sortOrder,
                            linkedComicId = if (isTargetStep) localCollectionId else null,
                            linkedDocumentUri = if (isTargetStep) finalDocUri else null,
                            linkedFileMissing = false,
                            currentPage = if (isTargetStep) payload.book.currentPage else s.currentPage,
                            pageCount = if (isTargetStep) maxOf(payload.book.pageCount, s.pageCount) else s.pageCount,
                            title = s.title,
                            issueNumber = s.issueNumber,
                            publisher = s.publisher,
                            seriesName = s.seriesName,
                            coverUrl = s.coverUrl,
                            releaseDate = s.releaseDate,
                            isRead = s.isRead || (isTargetStep && payload.isFinished),
                            isReading = if (s.isRead || (isTargetStep && payload.isFinished)) false else s.isReading,
                            finishedAt = s.finishedAt,
                            createdAt = s.createdAt.takeIf { it > 0L } ?: now,
                            updatedAt = maxOf(s.updatedAt, now),
                            rating = if (isTargetStep) payload.rating.coerceIn(0, 5) else s.rating.coerceIn(0, 5)
                        )
                    )
                }
                if (isTargetStep) {
                    localTargetStepId = stepId
                }
            }
        } else if (payload.isDeltaOnly) {
            // Update existing linked step status & progress directly
            val existingLink = collectionDao.getComicLinkByDocumentUri(finalDocUri)
            localGuideId = existingLink?.guideId
            localTargetStepId = existingLink?.guideStepId
            if (localTargetStepId != null) {
                val step = collectionDao.getStepById(localTargetStepId)
                if (step != null) {
                    val mergedRead = step.isRead || payload.isFinished
                    val mergedReading = if (mergedRead) false else (step.isReading || payload.book.currentPage > 0)
                    val mergedRating = if (incomingProgressIsNewer) payload.rating.coerceIn(0, 5) else step.rating
                    collectionDao.insertStep(
                        step.copy(
                            currentPage = maxOf(step.currentPage, payload.book.currentPage),
                            pageCount = maxOf(step.pageCount, payload.book.pageCount),
                            isRead = mergedRead,
                            isReading = mergedReading,
                            finishedAt = step.finishedAt ?: if (mergedRead) payload.sentAtMs else null,
                            updatedAt = now,
                            rating = mergedRating
                        )
                    )
                    linkedToGuide = true
                }
            }
        }

        // If incoming payload carries a rating and no guide step existed yet on receiver, persist it via reading_guide_steps
        if (localTargetStepId == null && payload.rating > 0 && incomingProgressIsNewer) {
            val saved = collectionDao.setRatingForComicTransactional(
                stepId = null,
                documentUri = finalDocUri,
                collectionComicId = localCollectionId,
                fallbackTitle = payload.book.title.ifBlank { payload.fileName.substringBeforeLast('.') },
                fallbackSeriesName = payload.book.manualSeriesName
                    ?: com.example.data.library.SeriesNameParser.parse(payload.fileName).displaySeriesName,
                fallbackIssueNumber = "",
                fallbackPublisher = incCol?.publisher.orEmpty(),
                fallbackCoverUrl = incCol?.coverUrl,
                fallbackCurrentPage = payload.book.currentPage,
                fallbackPageCount = payload.book.pageCount,
                fallbackIsRead = payload.isFinished,
                fallbackIsReading = !payload.isFinished && payload.book.currentPage > 0,
                rating = payload.rating,
                nowMs = now
            )
            localGuideId = saved.guideId ?: localGuideId
            localTargetStepId = saved.stepId ?: localTargetStepId
            linkedToGuide = localTargetStepId != null || linkedToGuide
        }

        // Save/refresh ComicLinkEntity connecting the new local file to its guide step & Comic Vine metadata
        val incLink = payload.comicLink
        if (localTargetStepId != null || localCollectionId != null) {
            collectionDao.saveComicLinkTransaction(
                documentUri = finalDocUri,
                guideStepId = localTargetStepId,
                collectionComicId = localCollectionId,
                guideId = localGuideId,
                source = incLink?.source ?: incCol?.source.orEmpty(),
                externalSeriesId = incLink?.externalSeriesId ?: incCol?.externalSeriesId.orEmpty(),
                externalIssueId = incLink?.externalIssueId ?: incCol?.externalIssueId.orEmpty(),
                issueNumber = incLink?.issueNumber ?: incCol?.issueNumber.orEmpty(),
                year = incLink?.year ?: incCol?.startYear.orEmpty(),
                normalizedTitle = incLink?.normalizedTitle ?: payload.book.title.lowercase(),
                nowMs = now
            )
            linkedToGuide = localTargetStepId != null || linkedToGuide
        }

        // Merge per-comic reading history & today's counted pages without duplicating stats
        val localHistory = statsDao.getHistoryForBook(finalDocUri)
        val incHistory = payload.readingHistory
        if (incHistory != null) {
            val mergedFinished = (localHistory?.isFinished == true) || incHistory.isFinished
            val mergedFinishedAt = when {
                localHistory?.finishedAt != null && incHistory.finishedAt != null ->
                    minOf(localHistory.finishedAt, incHistory.finishedAt)
                else -> localHistory?.finishedAt ?: incHistory.finishedAt
            }
            statsDao.upsertHistory(
                ReadingHistoryEntity(
                    documentUri = finalDocUri,
                    title = incHistory.title.ifBlank {
                        localHistory?.title ?: payload.book.title.ifBlank { payload.fileName.substringBeforeLast('.') }
                    },
                    seriesName = incHistory.seriesName ?: localHistory?.seriesName,
                    totalPages = maxOf(localHistory?.totalPages ?: 0, incHistory.totalPages),
                    pagesRead = maxOf(localHistory?.pagesRead ?: 0, incHistory.pagesRead),
                    readingTimeMs = maxOf(localHistory?.readingTimeMs ?: 0L, incHistory.readingTimeMs),
                    lastReadAt = maxOf(localHistory?.lastReadAt ?: 0L, incHistory.lastReadAt),
                    finishedAt = mergedFinishedAt,
                    isFinished = mergedFinished,
                    updatedAt = maxOf(localHistory?.updatedAt ?: 0L, incHistory.updatedAt, now)
                )
            )
        }

        val todayKey = ReadingStatsCalculator.formatDayKey(now)
        val todayYearMonth = ReadingStatsCalculator.formatYearMonth(now)
        for (pageIndex in payload.countedPagesToday) {
            val insertedId = statsDao.insertCountedPage(
                ReadingCountedPageEntity(
                    documentUri = finalDocUri,
                    dayKey = todayKey,
                    pageIndex = pageIndex
                )
            )
            if (insertedId != -1L) {
                statsDao.incrementDailyStats(
                    dayKey = todayKey,
                    yearMonth = todayYearMonth,
                    deltaPagesRead = 1,
                    deltaTimeMs = 0L
                )
            }
        }

        if (localHistory == null && incHistory != null && incHistory.readingTimeMs > 0L) {
            val timeTs = incHistory.lastReadAt.takeIf { it > 0L } ?: now
            val timeDayKey = ReadingStatsCalculator.formatDayKey(timeTs)
            val timeYearMonth = ReadingStatsCalculator.formatYearMonth(timeTs)
            statsDao.incrementDailyStats(
                dayKey = timeDayKey,
                yearMonth = timeYearMonth,
                deltaPagesRead = 0,
                deltaTimeMs = incHistory.readingTimeMs
            )
        }

        SingleComicImportResult(
            documentUri = finalDocUri,
            title = incCol?.title?.takeIf { it.isNotBlank() } ?: payload.book.title.ifBlank { payload.fileName },
            fileWasTransferred = fileTransferred,
            isDeltaOnly = payload.isDeltaOnly,
            linkedToGuide = linkedToGuide
        )
    }

    // -------------------------------------------------------------------------
    // Internal Merge & File Helpers
    // -------------------------------------------------------------------------

    private suspend fun applyBackupPreferences(prefs: ReaderPreferences) {
        prefsStore.setDefaultReadingMode(prefs.defaultReadingMode)
        prefsStore.setDefaultComicType(prefs.defaultComicType)
        prefsStore.setShowPanelGuides(prefs.showPanelGuides)
        prefsStore.setDimOutsidePanel(prefs.dimOutsidePanel)
        prefsStore.setAutoRotateWidePanels(prefs.autoRotateWidePanels)
        prefsStore.setPanelSwipeAction(prefs.panelSwipeAction)
        prefsStore.setThemeMode(prefs.themeMode)
        prefsStore.setVolumeKeysNavigate(prefs.volumeKeysNavigate)
        prefsStore.setDoubleTapZoomScale(prefs.doubleTapZoomScale)
        prefsStore.setPageTurnAnimation(prefs.pageTurnAnimation)
        prefsStore.setPanelTransitionAnimated(prefs.panelTransitionAnimated)
        prefsStore.setEInkMode(prefs.eInkMode)
        prefsStore.setKeepScreenOn(prefs.keepScreenOn)
        prefsStore.setLibraryViewMode(prefs.libraryViewMode)
        prefsStore.setAutoUpdateEnabled(prefs.autoUpdateEnabled)
        prefsStore.setAutoUpdateWifiOnly(prefs.autoUpdateWifiOnly)
    }

    private suspend fun mergeExistingBookKeepingLatestProgress(
        local: ComicBookEntity,
        incoming: BackupComicRecord
    ) {
        // Keep the most recent reading progress per comic — never blindly overwrite newer local progress
        val incomingProgressIsNewer = when {
            incoming.lastReadAt > local.lastReadAt -> true
            incoming.lastReadAt < local.lastReadAt -> false
            else -> incoming.currentPage > local.currentPage
        }

        val resolvedCurrentPage = if (incomingProgressIsNewer) incoming.currentPage else local.currentPage
        val resolvedPanelIndex = if (incomingProgressIsNewer) incoming.currentPanelIndex else local.currentPanelIndex
        val resolvedLastReadAt = maxOf(local.lastReadAt, incoming.lastReadAt)
        val resolvedPageCount = maxOf(local.pageCount, incoming.pageCount)

        val mergedBook = local.copy(
            pageCount = resolvedPageCount,
            currentPage = resolvedCurrentPage,
            currentPanelIndex = resolvedPanelIndex,
            lastReadAt = resolvedLastReadAt,
            readingMode = if (incomingProgressIsNewer) incoming.readingMode else local.readingMode,
            comicType = if (incomingProgressIsNewer) incoming.comicType else local.comicType,
            scanPreset = if (incomingProgressIsNewer) incoming.scanPreset else local.scanPreset,
            scanContrast = if (incomingProgressIsNewer) incoming.scanContrast else local.scanContrast,
            manualSeriesName = local.manualSeriesName ?: incoming.manualSeriesName,
            seriesExcluded = local.seriesExcluded || incoming.seriesExcluded
        )
        libraryDao.upsertBook(mergedBook)

        for (panel in incoming.customPanels) {
            val existingPanel = libraryDao.getCustomPagePanels(local.documentUri, panel.pageIndex)
            if (existingPanel == null || panel.updatedAt >= existingPanel.updatedAt) {
                libraryDao.upsertCustomPagePanels(
                    CustomPagePanelsEntity(
                        documentUri = local.documentUri,
                        pageIndex = panel.pageIndex,
                        panelsJson = panel.panelsJson,
                        updatedAt = panel.updatedAt
                    )
                )
            }
        }
    }

    private fun findMatchingCollectionComic(
        existingComics: List<CollectionComicEntity>,
        inc: BackupCollectionComicRecord
    ): CollectionComicEntity? {
        if (inc.source.isNotBlank() && inc.externalSeriesId.isNotBlank() && inc.externalIssueId.isNotBlank()) {
            existingComics.firstOrNull {
                it.source.equals(inc.source, ignoreCase = true) &&
                    it.externalSeriesId == inc.externalSeriesId &&
                    it.externalIssueId == inc.externalIssueId
            }?.let { return it }
        }
        val normSeries = inc.seriesName.trim().lowercase()
        val normNum = IssueNumberUtils.normalizeIssueNumber(inc.issueNumber).lowercase()
        if (normSeries.isNotBlank() && normNum.isNotBlank()) {
            existingComics.firstOrNull {
                it.seriesName.trim().lowercase() == normSeries &&
                    IssueNumberUtils.normalizeIssueNumber(it.issueNumber).lowercase() == normNum
            }?.let { return it }
        }
        return null
    }

    private fun pickMoreAdvancedOrNewerStatus(
        local: CollectionComicEntity,
        incoming: BackupCollectionComicRecord
    ): CollectionStatus {
        val localStatus = local.statusEnum()
        val incStatus = CollectionStatus.fromRaw(incoming.status)
        if (localStatus == CollectionStatus.LEIDO || incStatus == CollectionStatus.LEIDO) {
            return CollectionStatus.LEIDO
        }
        return if (incoming.updatedAt >= local.updatedAt) incStatus else localStatus
    }

    private fun copyTempFileIntoSafFolder(
        tempFile: File,
        folderTreeUri: Uri,
        fileName: String,
        format: String
    ): Uri {
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                folderTreeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        val treeDir = DocumentFile.fromTreeUri(appContext, folderTreeUri)
            ?: throw IOException("No se pudo acceder a la carpeta elegida")

        // Check if a file with exact same name already exists in the chosen folder
        val existing = treeDir.findFile(fileName)
        if (existing != null && existing.length() == tempFile.length()) {
            return existing.uri
        }

        val mimeType = when (format.uppercase()) {
            "PDF" -> "application/pdf"
            "CBR" -> "application/vnd.comicbook-rar"
            else -> "application/vnd.comicbook+zip"
        }
        val created = treeDir.createFile(mimeType, fileName)
            ?: throw IOException("No se pudo crear el archivo \"$fileName\" en la carpeta elegida")

        appContext.contentResolver.openOutputStream(created.uri)?.use { out ->
            tempFile.inputStream().buffered(65_536).use { input ->
                input.copyTo(out, 65_536)
            }
            out.flush()
        } ?: throw IOException("No se pudo escribir el archivo en la carpeta elegida")

        return created.uri
    }

    fun cleanupTempFiles() {
        runCatching {
            syncCacheDir.listFiles()?.forEach { it.delete() }
        }
    }
}
