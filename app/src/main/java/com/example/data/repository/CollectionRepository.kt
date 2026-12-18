package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.CollectionComicEntity
import com.example.data.local.CollectionDao
import com.example.data.local.EncryptedApiKeyStore
import com.example.data.local.ImportBatchResult
import com.example.data.local.ImportableComicDraft
import com.example.data.local.LocalBookIdentificationDraft
import com.example.data.local.ReadingGuideEntity
import com.example.data.local.ReadingGuideStepEntity
import com.example.data.remote.CatalogMetadataClient
import com.example.model.CollectionFormat
import com.example.model.CollectionStatus
import com.example.model.ExploreSource
import com.example.model.IssueNumberUtils
import com.example.model.RemoteIssueItem
import com.example.model.RemoteSeriesDetailResult
import com.example.model.RemoteSeriesSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class SeriesDetailFilteredResult(
    val series: RemoteSeriesSummary,
    val allRemoteIssues: List<RemoteIssueItem>,
    val remainingIssues: List<RemoteIssueItem>,
    val hiddenExistingCount: Int
)

class CollectionRepository(
    context: Context,
    private val database: AppDatabase = AppDatabase.getInstance(context),
    private val apiKeyStore: EncryptedApiKeyStore = EncryptedApiKeyStore(context),
    private val metadataClient: CatalogMetadataClient = CatalogMetadataClient()
) {
    private val dao: CollectionDao = database.collectionDao()

    val allComics: Flow<List<CollectionComicEntity>> = dao.observeAllComics()

    val readingNowComics: Flow<List<CollectionComicEntity>> = dao.observeAllComics().map { list ->
        list.filter { it.statusEnum() == CollectionStatus.LEYENDO }
            .sortedWith(
                compareByDescending<CollectionComicEntity> { it.updatedAt }
                    .thenBy { it.seriesName.lowercase() }
                    .thenBy { it.issueSortOrder }
            )
    }

    val allGuides: Flow<List<ReadingGuideEntity>> = dao.observeAllGuides()
    val allGuideSteps: Flow<List<ReadingGuideStepEntity>> = dao.observeAllGuideSteps()

    val hasComicVineKeyFlow: Flow<Boolean> = apiKeyStore.hasComicVineKeyFlow
    val maskedComicVineKeyHintFlow: Flow<String?> = apiKeyStore.maskedKeyHintFlow

    fun hasComicVineApiKey(): Boolean = apiKeyStore.hasComicVineApiKey()

    fun getMaskedComicVineKeyHint(): String? = apiKeyStore.getMaskedComicVineApiKeyHint()

    fun saveComicVineApiKey(rawKey: String): Boolean = apiKeyStore.saveComicVineApiKey(rawKey)

    fun clearComicVineApiKey() = apiKeyStore.clearComicVineApiKey()

    suspend fun searchSeries(query: String, source: ExploreSource): List<RemoteSeriesSummary> {
        val key = apiKeyStore.readComicVineApiKeyForRequest()
        return metadataClient.searchSeries(
            query = query,
            source = source,
            comicVineApiKey = key
        )
    }

    suspend fun searchComicVineIssues(
        titleQuery: String,
        issueNumberQuery: String
    ): List<com.example.data.remote.ComicVineIssueSearchResult> {
        val key = apiKeyStore.readComicVineApiKeyForRequest()
        return metadataClient.searchComicVineIssues(
            titleQuery = titleQuery,
            issueNumberQuery = issueNumberQuery,
            comicVineApiKey = key
        )
    }

    suspend fun fetchSeriesDetailFiltered(series: RemoteSeriesSummary): SeriesDetailFilteredResult {
        val key = apiKeyStore.readComicVineApiKeyForRequest()
        val detail: RemoteSeriesDetailResult = metadataClient.fetchSeriesDetail(
            series = series,
            comicVineApiKey = key
        )
        val existing = dao.getAllComicsOnce()
        val existingExternalKeys = HashSet<String>(existing.size)
        val existingNameNumKeys = HashSet<String>(existing.size)

        for (comic in existing) {
            if (comic.source.isNotBlank() && comic.externalSeriesId.isNotBlank() && comic.externalIssueId.isNotBlank()) {
                existingExternalKeys.add("${comic.source}|${comic.externalSeriesId}|${comic.externalIssueId}")
            }
            val normSeries = comic.seriesName.trim().lowercase()
            val normNum = IssueNumberUtils.normalizeIssueNumber(comic.issueNumber).lowercase()
            if (normSeries.isNotBlank() && normNum.isNotBlank()) {
                existingNameNumKeys.add("$normSeries|$normNum")
            }
        }

        var hiddenCount = 0
        val remaining = ArrayList<RemoteIssueItem>(detail.issues.size)
        for (issue in detail.issues) {
            val extKey = "${issue.source.name}|${issue.externalSeriesId}|${issue.externalIssueId}"
            val nameNumKey = "${issue.seriesTitle.trim().lowercase()}|${IssueNumberUtils.normalizeIssueNumber(issue.issueNumber).lowercase()}"
            if (extKey in existingExternalKeys || nameNumKey in existingNameNumKeys) {
                hiddenCount++
            } else {
                remaining.add(issue)
            }
        }

        return SeriesDetailFilteredResult(
            series = detail.series,
            allRemoteIssues = detail.issues,
            remainingIssues = remaining,
            hiddenExistingCount = hiddenCount
        )
    }

    suspend fun fetchSeriesDetailRaw(series: RemoteSeriesSummary): RemoteSeriesDetailResult {
        val key = apiKeyStore.readComicVineApiKeyForRequest()
        return metadataClient.fetchSeriesDetail(
            series = series,
            comicVineApiKey = key
        )
    }

    suspend fun enrichComicVineMetadataIfMissing(
        comicId: Long,
        externalIssueId: String,
        externalSeriesId: String
    ): Boolean {
        val key = apiKeyStore.readComicVineApiKeyForRequest()?.trim().orEmpty()
        if (key.isEmpty()) return false
        if (externalIssueId.isBlank() && externalSeriesId.isBlank()) return false

        val extra = runCatching {
            metadataClient.fetchComicVineIssueMetadata(
                externalIssueId = externalIssueId,
                externalSeriesId = externalSeriesId,
                apiKey = key
            )
        }.getOrNull() ?: return false

        dao.backfillComicMetadata(
            comicId = comicId,
            description = extra.description,
            startYear = extra.startYear,
            releaseDate = extra.releaseDate,
            publisher = extra.publisher,
            nowMs = System.currentTimeMillis()
        )
        return !extra.description.isNullOrBlank() ||
            extra.startYear.isNotBlank() ||
            extra.releaseDate.isNotBlank() ||
            extra.publisher.isNotBlank()
    }

    val allComicLinks: Flow<List<com.example.data.local.ComicLinkEntity>> = dao.observeAllComicLinks()

    suspend fun importRemoteIssues(
        series: RemoteSeriesSummary,
        issues: List<RemoteIssueItem>,
        createGuide: Boolean,
        matchesByIssueId: Map<String, String> = emptyMap(),
        existingGuideId: Long? = null
    ): ImportBatchResult {
        if (issues.isEmpty()) {
            return ImportBatchResult(
                importedCount = 0,
                skippedExistingCount = 0,
                createdGuideId = null,
                linkedCount = 0,
                updatedExistingGuideId = null
            )
        }

        // If any issue arrives without a cover, check Comic Vine first (if key exists).
        val needsCoverLookup = issues.any { it.coverUrl.isNullOrBlank() }
        val cvCoversByNum = if (needsCoverLookup && series.source != ExploreSource.COMIC_VINE) {
            val key = apiKeyStore.readComicVineApiKeyForRequest()
            if (!key.isNullOrBlank()) {
                metadataClient.lookupComicVineIssueCoversForSeries(series.title, key)
            } else {
                emptyMap()
            }
        } else {
            emptyMap()
        }

        val sorted = issues.sortedWith { a, b ->
            IssueNumberUtils.compareIssues(
                numA = a.issueNumber,
                dateA = a.releaseDate,
                titleA = a.displayTitle,
                numB = b.issueNumber,
                dateB = b.releaseDate,
                titleB = b.displayTitle
            )
        }

        val drafts = sorted.map { item ->
            val normNum = IssueNumberUtils.normalizeIssueNumber(item.issueNumber).lowercase()
            val resolvedCover = item.coverUrl?.trim()?.takeIf { it.isNotEmpty() }
                ?: cvCoversByNum[normNum]
            val matchedDocUri = matchesByIssueId[item.externalIssueId]
            ImportableComicDraft(
                title = item.displayTitle,
                issueNumber = item.issueNumber.trim(),
                issueSortOrder = IssueNumberUtils.parseSortKey(item.issueNumber),
                publisher = item.publisher.ifBlank { series.publisher }.trim(),
                seriesName = item.seriesTitle.ifBlank { series.title }.trim(),
                coverUrl = resolvedCover,
                releaseDate = item.releaseDate.trim(),
                source = item.source.name,
                externalSeriesId = item.externalSeriesId,
                externalIssueId = item.externalIssueId,
                description = item.description ?: series.description,
                startYear = series.startYear,
                linkedDocumentUri = matchedDocUri
            )
        }

        return dao.importIssuesTransactional(
            drafts = drafts,
            createGuide = createGuide,
            guideName = series.title,
            guidePublisher = series.publisher,
            guideSeriesName = series.title,
            guideSource = series.source.name,
            guideExternalSeriesId = series.externalId,
            nowMs = System.currentTimeMillis(),
            existingGuideId = existingGuideId
        )
    }

    suspend fun identifySingleLocalBook(
        book: com.example.data.local.ComicBookEntity,
        series: RemoteSeriesSummary,
        issue: RemoteIssueItem,
        createNewGuide: Boolean,
        existingGuideId: Long? = null,
        preserveExistingGuide: Boolean = true
    ): ImportBatchResult {
        val status = when {
            book.isFinished() -> CollectionStatus.LEIDO.name
            book.lastReadAt > 0L && book.currentPage > 0 -> CollectionStatus.LEYENDO.name
            else -> CollectionStatus.LO_QUIERO.name
        }
        val cleanSeriesTitle = issue.seriesTitle.ifBlank { series.title }.trim()
        val cleanNum = issue.issueNumber.trim()
        val draft = LocalBookIdentificationDraft(
            documentUri = book.documentUri,
            title = issue.displayTitle.ifBlank { cleanSeriesTitle },
            issueNumber = cleanNum,
            issueSortOrder = IssueNumberUtils.parseSortKey(cleanNum),
            publisher = issue.publisher.ifBlank { series.publisher }.trim(),
            seriesName = cleanSeriesTitle,
            coverUrl = issue.coverUrl?.takeIf { it.isNotBlank() } ?: series.coverUrl?.takeIf { it.isNotBlank() },
            releaseDate = issue.releaseDate.trim(),
            source = issue.source.name,
            externalSeriesId = issue.externalSeriesId.ifBlank { series.externalId },
            externalIssueId = issue.externalIssueId,
            description = issue.description ?: series.description,
            startYear = series.startYear,
            status = status
        )
        return dao.identifyLocalBooksTransactional(
            drafts = listOf(draft),
            createNewGuide = createNewGuide,
            existingGuideId = existingGuideId,
            preserveExistingGuides = preserveExistingGuide,
            guideName = cleanSeriesTitle,
            guidePublisher = series.publisher,
            guideSeriesName = cleanSeriesTitle,
            guideSource = series.source.name,
            guideExternalSeriesId = series.externalId,
            nowMs = System.currentTimeMillis()
        )
    }

    /**
     * Applies series-level catalog metadata (cover, title, publisher, year, synopsis) directly to
     * local ComicBookEntity files—ideal for MangaUpdates volumes/tomos or unnumbered series—without
     * generating unrequested phantom chapter wishlist rows.
     */
    suspend fun applySeriesMetadataToLocalBooks(
        series: RemoteSeriesSummary,
        books: List<com.example.data.local.ComicBookEntity>,
        createNewGuide: Boolean,
        existingGuideId: Long? = null,
        preserveExistingGuides: Boolean = true
    ): ImportBatchResult {
        if (books.isEmpty()) {
            return ImportBatchResult(0, 0, null, 0, null)
        }
        val parsedByUri = books.associate { book ->
            book.documentUri to com.example.data.library.SeriesNameParser.parse(book.fileName.ifBlank { book.title })
        }
        val sortedBooks = books.sortedWith { a, b ->
            com.example.data.library.SeriesNameParser.compareIssues(
                aInfo = parsedByUri.getValue(a.documentUri),
                aFileName = a.fileName,
                bInfo = parsedByUri.getValue(b.documentUri),
                bFileName = b.fileName
            )
        }
        val drafts = sortedBooks.map { book ->
            val extractedNum = com.example.data.archive.ComicMatchingUtils.extractFirstIssueNumber(
                book.fileName,
                book.title
            ).orEmpty()
            val status = when {
                book.isFinished() -> CollectionStatus.LEIDO.name
                book.lastReadAt > 0L && book.currentPage > 0 -> CollectionStatus.LEYENDO.name
                else -> CollectionStatus.LO_QUIERO.name
            }
            val displayTitle = if (extractedNum.isNotBlank()) {
                "${series.title} #$extractedNum"
            } else if (books.size == 1) {
                series.title
            } else {
                book.title.ifBlank { series.title }
            }
            val uniqueExtIssueId = if (extractedNum.isNotBlank()) {
                "vol-$extractedNum"
            } else {
                "doc-${book.documentUri.hashCode()}"
            }
            LocalBookIdentificationDraft(
                documentUri = book.documentUri,
                title = displayTitle,
                issueNumber = extractedNum,
                issueSortOrder = IssueNumberUtils.parseSortKey(extractedNum),
                publisher = series.publisher.trim(),
                seriesName = series.title.trim(),
                coverUrl = series.coverUrl?.trim()?.takeIf { it.isNotEmpty() },
                releaseDate = "",
                source = series.source.name,
                externalSeriesId = series.externalId,
                externalIssueId = uniqueExtIssueId,
                description = series.description,
                startYear = series.startYear,
                status = status
            )
        }
        return dao.identifyLocalBooksTransactional(
            drafts = drafts,
            createNewGuide = createNewGuide,
            existingGuideId = existingGuideId,
            preserveExistingGuides = preserveExistingGuides,
            guideName = series.title,
            guidePublisher = series.publisher,
            guideSeriesName = series.title,
            guideSource = series.source.name,
            guideExternalSeriesId = series.externalId,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun identifyLocalBooksWithMatchedIssues(
        series: RemoteSeriesSummary,
        issues: List<RemoteIssueItem>,
        booksByUri: Map<String, com.example.data.local.ComicBookEntity>,
        matchesByIssueId: Map<String, String>,
        createNewGuide: Boolean,
        existingGuideId: Long? = null,
        preserveExistingGuides: Boolean = true
    ): ImportBatchResult {
        val matchedIssues = issues.filter { matchesByIssueId[it.externalIssueId] != null }
        if (matchedIssues.isEmpty()) {
            return ImportBatchResult(0, 0, null, 0, null)
        }
        val sorted = matchedIssues.sortedWith { a, b ->
            IssueNumberUtils.compareIssues(
                numA = a.issueNumber,
                dateA = a.releaseDate,
                titleA = a.displayTitle,
                numB = b.issueNumber,
                dateB = b.releaseDate,
                titleB = b.displayTitle
            )
        }
        val drafts = sorted.mapNotNull { issue ->
            val docUri = matchesByIssueId[issue.externalIssueId] ?: return@mapNotNull null
            val book = booksByUri[docUri]
            val status = when {
                book?.isFinished() == true -> CollectionStatus.LEIDO.name
                book != null && book.lastReadAt > 0L && book.currentPage > 0 -> CollectionStatus.LEYENDO.name
                else -> CollectionStatus.LO_QUIERO.name
            }
            LocalBookIdentificationDraft(
                documentUri = docUri,
                title = issue.displayTitle,
                issueNumber = issue.issueNumber.trim(),
                issueSortOrder = IssueNumberUtils.parseSortKey(issue.issueNumber),
                publisher = issue.publisher.ifBlank { series.publisher }.trim(),
                seriesName = issue.seriesTitle.ifBlank { series.title }.trim(),
                coverUrl = issue.coverUrl?.takeIf { it.isNotBlank() } ?: series.coverUrl?.takeIf { it.isNotBlank() },
                releaseDate = issue.releaseDate.trim(),
                source = issue.source.name,
                externalSeriesId = issue.externalSeriesId.ifBlank { series.externalId },
                externalIssueId = issue.externalIssueId,
                description = issue.description ?: series.description,
                startYear = series.startYear,
                status = status
            )
        }
        return dao.identifyLocalBooksTransactional(
            drafts = drafts,
            createNewGuide = createNewGuide,
            existingGuideId = existingGuideId,
            preserveExistingGuides = preserveExistingGuides,
            guideName = series.title,
            guidePublisher = series.publisher,
            guideSeriesName = series.title,
            guideSource = series.source.name,
            guideExternalSeriesId = series.externalId,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun addManualComic(
        title: String,
        issueNumber: String,
        publisher: String,
        seriesName: String,
        format: CollectionFormat,
        status: CollectionStatus,
        customCoverUrl: String?
    ): Long {
        val cleanTitle = title.trim().ifBlank { "Comic" }
        val cleanNum = issueNumber.trim()
        val cleanSeries = seriesName.trim().ifBlank { cleanTitle }
        val cleanCustomCover = customCoverUrl?.trim()?.takeIf { it.isNotEmpty() }

        var fetchedCover: String? = null
        if (cleanCustomCover == null) {
            val key = apiKeyStore.readComicVineApiKeyForRequest()
            if (!key.isNullOrBlank()) {
                val covers = metadataClient.lookupComicVineIssueCoversForSeries(cleanSeries, key)
                val normNum = IssueNumberUtils.normalizeIssueNumber(cleanNum).lowercase()
                fetchedCover = covers[normNum] ?: covers.values.firstOrNull()
            }
        }

        val now = System.currentTimeMillis()
        return dao.insertComic(
            CollectionComicEntity(
                title = cleanTitle,
                issueNumber = cleanNum,
                issueSortOrder = IssueNumberUtils.parseSortKey(cleanNum),
                publisher = publisher.trim(),
                seriesName = cleanSeries,
                format = format.name,
                status = status.name,
                coverUrl = fetchedCover,
                customCoverUrl = cleanCustomCover,
                source = "MANUAL",
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updateComic(
        comicId: Long,
        title: String,
        issueNumber: String,
        publisher: String,
        seriesName: String,
        format: CollectionFormat,
        status: CollectionStatus,
        coverUrl: String?,
        customCoverUrl: String?
    ) {
        dao.updateComicAndSyncSteps(
            comicId = comicId,
            title = title,
            issueNumber = issueNumber,
            publisher = publisher,
            seriesName = seriesName,
            format = format,
            status = status,
            coverUrl = coverUrl,
            customCoverUrl = customCoverUrl,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun deleteComic(comicId: Long) {
        dao.deleteComicAndUnlinkSteps(comicId)
    }

    suspend fun createManualGuide(
        name: String,
        publisher: String,
        seriesName: String
    ): Long {
        val now = System.currentTimeMillis()
        val cleanName = name.trim().ifBlank { "New guide" }
        return dao.insertGuide(
            ReadingGuideEntity(
                name = cleanName,
                publisher = publisher.trim(),
                seriesName = seriesName.trim().ifBlank { cleanName },
                source = "MANUAL",
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun addStepToGuide(
        guideId: Long,
        title: String,
        issueNumber: String,
        publisher: String,
        seriesName: String,
        coverUrl: String? = null,
        linkedComicId: Long? = null
    ): Long {
        var resolvedCover = coverUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (resolvedCover == null && linkedComicId == null && seriesName.isNotBlank()) {
            val key = apiKeyStore.readComicVineApiKeyForRequest()
            if (!key.isNullOrBlank()) {
                val covers = metadataClient.lookupComicVineIssueCoversForSeries(seriesName, key)
                val normNum = IssueNumberUtils.normalizeIssueNumber(issueNumber).lowercase()
                resolvedCover = covers[normNum]
            }
        }
        return dao.addStepToGuideTransactional(
            guideId = guideId,
            title = title,
            issueNumber = issueNumber,
            publisher = publisher,
            seriesName = seriesName,
            coverUrl = resolvedCover,
            linkedComicId = linkedComicId,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun toggleStepRead(stepId: Long, markAsRead: Boolean) {
        dao.toggleStepReadTransactional(
            stepId = stepId,
            markAsRead = markAsRead,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun toggleStepReading(stepId: Long, markAsReading: Boolean) {
        dao.toggleStepReadingTransactional(
            stepId = stepId,
            markAsReading = markAsReading,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun moveStep(guideId: Long, stepId: Long, moveUp: Boolean) {
        dao.moveGuideStep(
            guideId = guideId,
            stepId = stepId,
            moveUp = moveUp,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun ensureComicForStepEdit(stepId: Long): CollectionComicEntity? {
        return dao.ensureComicLinkedForStepTransactional(
            stepId = stepId,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun renameGuide(guideId: Long, newName: String): Boolean {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return false
        dao.renameGuide(
            guideId = guideId,
            newName = cleanName,
            nowMs = System.currentTimeMillis()
        )
        return true
    }

    suspend fun renamePublisher(
        oldPublisher: String,
        isNoPublisher: Boolean,
        newPublisher: String
    ): Boolean {
        val cleanNew = newPublisher.trim()
        if (cleanNew.isEmpty()) return false
        return dao.renamePublisherTransactional(
            oldPublisher = oldPublisher,
            isNoPublisher = isNoPublisher,
            newPublisher = cleanNew,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun deleteGuide(guideId: Long) {
        dao.deleteGuideById(guideId)
    }

    suspend fun deleteStep(stepId: Long) {
        dao.deleteStepById(stepId)
    }

    suspend fun getAllComicsSnapshot(): List<CollectionComicEntity> = dao.getAllComicsOnce()

    suspend fun getComicLinkForBook(documentUri: String): com.example.data.local.ComicLinkEntity? {
        return dao.getComicLinkByDocumentUri(documentUri)
    }

    suspend fun linkBookToStep(
        documentUri: String,
        guideId: Long,
        stepId: Long
    ) {
        val step = dao.getStepById(stepId) ?: return
        linkBookToStep(documentUri = documentUri, step = step)
    }

    suspend fun linkBookToStep(
        documentUri: String,
        step: com.example.data.local.ReadingGuideStepEntity,
        year: String = ""
    ) {
        val guide = dao.getGuideById(step.guideId)
        val linkedComic = step.linkedComicId?.let { dao.getComicById(it) }
        val resolvedYear = year.ifBlank {
            linkedComic?.startYear.orEmpty().ifBlank {
                com.example.data.archive.ComicMatchingUtils.extractYear(
                    null,
                    step.releaseDate.ifBlank { linkedComic?.releaseDate.orEmpty() }
                ).orEmpty()
            }
        }
        val resolvedNormTitle = com.example.data.archive.ComicMatchingUtils.normalize(
            step.seriesName.ifBlank { guide?.seriesName.orEmpty() }.ifBlank { guide?.name.orEmpty() }
        )
        dao.saveComicLinkTransaction(
            documentUri = documentUri,
            guideStepId = step.id,
            collectionComicId = step.linkedComicId,
            guideId = step.guideId,
            source = linkedComic?.source?.takeIf { it.isNotBlank() } ?: guide?.source.orEmpty(),
            externalSeriesId = linkedComic?.externalSeriesId?.takeIf { it.isNotBlank() } ?: guide?.externalSeriesId.orEmpty(),
            externalIssueId = linkedComic?.externalIssueId?.takeIf { it.isNotBlank() } ?: step.issueNumber,
            issueNumber = step.issueNumber,
            year = resolvedYear,
            normalizedTitle = resolvedNormTitle,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun linkBookToCollectionComic(
        documentUri: String,
        comicId: Long
    ) {
        val comic = dao.getComicById(comicId) ?: return
        val steps = dao.getStepsByLinkedComicId(comicId)
        val firstStep = steps.firstOrNull()
        val resolvedYear = comic.startYear.ifBlank {
            com.example.data.archive.ComicMatchingUtils.extractYear(null, comic.releaseDate).orEmpty()
        }
        val resolvedNormTitle = com.example.data.archive.ComicMatchingUtils.normalize(
            comic.seriesName.ifBlank { comic.title }
        )
        dao.saveComicLinkTransaction(
            documentUri = documentUri,
            guideStepId = firstStep?.id,
            collectionComicId = comic.id,
            guideId = firstStep?.guideId,
            source = comic.source,
            externalSeriesId = comic.externalSeriesId,
            externalIssueId = comic.externalIssueId.ifBlank { comic.issueNumber },
            issueNumber = comic.issueNumber,
            year = resolvedYear,
            normalizedTitle = resolvedNormTitle,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun linkBatchStepsToBooks(matchesByStepId: Map<Long, String>): Int {
        var linked = 0
        for ((stepId, docUri) in matchesByStepId) {
            val step = dao.getStepById(stepId) ?: continue
            linkBookToStep(documentUri = docUri, step = step)
            linked++
        }
        return linked
    }

    suspend fun unlinkBook(documentUri: String) {
        dao.removeComicLinkTransaction(documentUri, System.currentTimeMillis())
    }

    suspend fun relinkStep(stepId: Long, documentUri: String) {
        val step = dao.getStepById(stepId) ?: return
        linkBookToStep(documentUri = documentUri, step = step)
    }

    suspend fun linkLocalBooksToGuideInOrder(
        guideId: Long,
        books: List<com.example.data.local.ComicBookEntity>
    ): com.example.data.local.LinkLocalBooksToGuideResult {
        val parsedByUri = books.associate { book ->
            book.documentUri to com.example.data.library.SeriesNameParser.parse(book.title.ifBlank { book.fileName })
        }
        val sortedBooks = books.sortedWith { a, b ->
            com.example.data.library.SeriesNameParser.compareIssues(
                aInfo = parsedByUri.getValue(a.documentUri),
                aFileName = a.fileName,
                bInfo = parsedByUri.getValue(b.documentUri),
                bFileName = b.fileName
            )
        }
        val drafts = sortedBooks.map { book ->
            val parsed = parsedByUri.getValue(book.documentUri)
            val issueStr = parsed.issueNumber?.let { num ->
                if (num == num.toLong().toDouble()) num.toLong().toString() else num.toString()
            }.orEmpty()
            val resolvedSeries = book.manualSeriesName?.takeIf { it.isNotBlank() }
                ?: parsed.displaySeriesName.ifBlank { book.title }
            val isRead = book.isFinished()
            val isReading = !isRead && book.lastReadAt > 0L && book.currentPage > 0
            com.example.data.local.LocalBookGuideStepDraft(
                documentUri = book.documentUri,
                title = book.title,
                seriesName = resolvedSeries,
                issueNumber = issueStr,
                isRead = isRead,
                isReading = isReading
            )
        }
        return dao.linkLocalBooksToGuideInOrderTransactional(
            guideId = guideId,
            drafts = drafts,
            nowMs = System.currentTimeMillis()
        )
    }

    suspend fun createGuideAndLinkLocalBooksInOrder(
        guideName: String,
        publisher: String,
        books: List<com.example.data.local.ComicBookEntity>
    ): com.example.data.local.LinkLocalBooksToGuideResult {
        val cleanName = guideName.trim().ifBlank { "Reading guide" }
        val guideId = createManualGuide(
            name = cleanName,
            publisher = publisher.trim(),
            seriesName = cleanName
        )
        return linkLocalBooksToGuideInOrder(guideId = guideId, books = books)
    }

    suspend fun getStepsForGuideSnapshot(guideId: Long): List<ReadingGuideStepEntity> {
        return dao.getStepsForGuideOnce(guideId)
    }

    suspend fun getGuideByIdSnapshot(guideId: Long): ReadingGuideEntity? {
        return dao.getGuideById(guideId)
    }

    suspend fun setRatingForComic(
        stepId: Long?,
        documentUri: String?,
        collectionComicId: Long?,
        fallbackTitle: String?,
        fallbackSeriesName: String?,
        fallbackIssueNumber: String?,
        fallbackPublisher: String?,
        fallbackCoverUrl: String?,
        rating: Int,
        nowMs: Long = System.currentTimeMillis()
    ): com.example.data.local.SetComicRatingResult {
        val cleanDocUri = documentUri?.takeIf { it.isNotBlank() }
        val book = cleanDocUri?.let { database.libraryDao().getBookOnce(it) }
        val rawTitle = fallbackTitle?.trim()?.takeIf { it.isNotBlank() }
            ?: book?.title?.trim()?.takeIf { it.isNotBlank() }
            ?: book?.fileName?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotBlank() }
            ?: "Comic"
        val parsed = com.example.data.library.SeriesNameParser.parse(book?.fileName?.ifBlank { rawTitle } ?: rawTitle)
        val derivedSeries = fallbackSeriesName?.trim()?.takeIf { it.isNotBlank() }
            ?: book?.manualSeriesName?.trim()?.takeIf { it.isNotBlank() }
            ?: parsed.displaySeriesName.trim().takeIf { it.isNotBlank() }
            ?: stripTrailingIssueNumber(rawTitle)
        val derivedIssue = fallbackIssueNumber?.trim()?.takeIf { it.isNotBlank() }
            ?: parsed.issueNumber?.let { num ->
                if (num == num.toLong().toDouble()) num.toLong().toString() else num.toString()
            }.orEmpty()
        val isRead = book?.isFinished() == true
        val isReading = !isRead && book != null && book.lastReadAt > 0L && book.currentPage > 0

        return dao.setRatingForComicTransactional(
            stepId = stepId,
            documentUri = cleanDocUri,
            collectionComicId = collectionComicId,
            fallbackTitle = rawTitle,
            fallbackSeriesName = derivedSeries,
            fallbackIssueNumber = derivedIssue,
            fallbackPublisher = fallbackPublisher.orEmpty(),
            fallbackCoverUrl = fallbackCoverUrl,
            fallbackCurrentPage = book?.currentPage ?: 0,
            fallbackPageCount = book?.pageCount ?: 0,
            fallbackIsRead = isRead,
            fallbackIsReading = isReading,
            rating = rating,
            nowMs = nowMs
        )
    }

    private fun stripTrailingIssueNumber(title: String): String {
        val stripped = title.trim()
            .replace(Regex("""(?i)[\s\-_]+(?:#|no\.?|num\.?|issue|vol\.?|v)?\s*\d+(?:\.\d+)?\s*$"""), "")
            .trim()
        return stripped.ifBlank { title.trim() }
    }
}


