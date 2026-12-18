package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.model.CollectionFormat
import com.example.model.CollectionStatus
import com.example.model.IssueNumberUtils
import kotlinx.coroutines.flow.Flow

data class ImportableComicDraft(
    val title: String,
    val issueNumber: String,
    val issueSortOrder: Double,
    val publisher: String,
    val seriesName: String,
    val coverUrl: String?,
    val releaseDate: String,
    val source: String,
    val externalSeriesId: String,
    val externalIssueId: String,
    val description: String? = null,
    val startYear: String = "",
    val linkedDocumentUri: String? = null
)

data class ImportBatchResult(
    val importedCount: Int,
    val skippedExistingCount: Int,
    val createdGuideId: Long?,
    val linkedCount: Int = 0,
    val updatedExistingGuideId: Long? = null
)

@Dao
interface CollectionDao {

    @Query("SELECT * FROM collection_comics ORDER BY publisher COLLATE NOCASE ASC, seriesName COLLATE NOCASE ASC, issueSortOrder ASC, issueNumber ASC, id ASC")
    fun observeAllComics(): Flow<List<CollectionComicEntity>>

    @Query("SELECT * FROM collection_comics")
    suspend fun getAllComicsOnce(): List<CollectionComicEntity>

    @Query("SELECT * FROM collection_comics WHERE id = :id LIMIT 1")
    suspend fun getComicById(id: Long): CollectionComicEntity?

    @Query("SELECT * FROM collection_comics WHERE linkedDocumentUri = :uri LIMIT 1")
    suspend fun getComicByDocumentUri(uri: String): CollectionComicEntity?

    @Query("SELECT * FROM collection_comics WHERE source = :source AND externalSeriesId = :seriesId AND externalIssueId = :issueId LIMIT 1")
    suspend fun findComicByExternalId(source: String, seriesId: String, issueId: String): CollectionComicEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComic(comic: CollectionComicEntity): Long

    @Query("DELETE FROM collection_comics WHERE id = :comicId")
    suspend fun deleteComicById(comicId: Long)

    @Query(
        """
        UPDATE collection_comics SET
            title = :title,
            issueNumber = :issueNumber,
            issueSortOrder = :issueSortOrder,
            publisher = :publisher,
            seriesName = :seriesName,
            format = :format,
            status = :status,
            coverUrl = :coverUrl,
            customCoverUrl = :customCoverUrl,
            description = :description,
            startYear = :startYear,
            linkedDocumentUri = :linkedDocumentUri,
            updatedAt = :updatedAt
        WHERE id = :comicId
        """
    )
    suspend fun updateComicFieldsFull(
        comicId: Long,
        title: String,
        issueNumber: String,
        issueSortOrder: Double,
        publisher: String,
        seriesName: String,
        format: String,
        status: String,
        coverUrl: String?,
        customCoverUrl: String?,
        description: String?,
        startYear: String,
        linkedDocumentUri: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE collection_comics SET
            title = :title,
            issueNumber = :issueNumber,
            issueSortOrder = :issueSortOrder,
            publisher = :publisher,
            seriesName = :seriesName,
            format = :format,
            status = :status,
            coverUrl = :coverUrl,
            customCoverUrl = :customCoverUrl,
            updatedAt = :updatedAt
        WHERE id = :comicId
        """
    )
    suspend fun updateComicFields(
        comicId: Long,
        title: String,
        issueNumber: String,
        issueSortOrder: Double,
        publisher: String,
        seriesName: String,
        format: String,
        status: String,
        coverUrl: String?,
        customCoverUrl: String?,
        updatedAt: Long
    )

    @Query("UPDATE collection_comics SET status = :status, updatedAt = :updatedAt WHERE id = :comicId")
    suspend fun updateComicStatus(comicId: Long, status: String, updatedAt: Long)

    @Query("UPDATE collection_comics SET linkedDocumentUri = :uri, updatedAt = :updatedAt WHERE id = :comicId")
    suspend fun updateComicLinkedUri(comicId: Long, uri: String?, updatedAt: Long)

    @Query(
        """
        UPDATE collection_comics SET
            title = :title,
            issueNumber = :issueNumber,
            issueSortOrder = :issueSortOrder,
            publisher = :publisher,
            seriesName = :seriesName,
            coverUrl = :coverUrl,
            releaseDate = :releaseDate,
            source = :source,
            externalSeriesId = :externalSeriesId,
            externalIssueId = :externalIssueId,
            description = :description,
            startYear = :startYear,
            linkedDocumentUri = :linkedDocumentUri,
            updatedAt = :updatedAt
        WHERE id = :comicId
        """
    )
    suspend fun updateComicRemoteIdentification(
        comicId: Long,
        title: String,
        issueNumber: String,
        issueSortOrder: Double,
        publisher: String,
        seriesName: String,
        coverUrl: String?,
        releaseDate: String,
        source: String,
        externalSeriesId: String,
        externalIssueId: String,
        description: String?,
        startYear: String,
        linkedDocumentUri: String?,
        updatedAt: Long
    )

    @Query("SELECT * FROM reading_guides ORDER BY publisher COLLATE NOCASE ASC, name COLLATE NOCASE ASC, id ASC")
    fun observeAllGuides(): Flow<List<ReadingGuideEntity>>

    @Query("SELECT * FROM reading_guides")
    suspend fun getAllGuidesOnce(): List<ReadingGuideEntity>

    @Query("SELECT * FROM reading_guides WHERE id = :guideId LIMIT 1")
    suspend fun getGuideById(guideId: Long): ReadingGuideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGuide(guide: ReadingGuideEntity): Long

    @Query("UPDATE reading_guides SET name = :newName, updatedAt = :nowMs WHERE id = :guideId")
    suspend fun renameGuide(guideId: Long, newName: String, nowMs: Long)

    @Query("UPDATE reading_guides SET publisher = :newPublisher, updatedAt = :nowMs WHERE id = :guideId")
    suspend fun updateGuidePublisher(guideId: Long, newPublisher: String, nowMs: Long)

    @Query(
        """
        UPDATE reading_guide_steps
        SET publisher = :newPublisher, updatedAt = :nowMs
        WHERE guideId = :guideId
          AND (TRIM(publisher) = '' OR LOWER(TRIM(publisher)) = LOWER(TRIM(:oldPublisher)))
        """
    )
    suspend fun updateGuideStepsPublisherForGuide(
        guideId: Long,
        oldPublisher: String,
        newPublisher: String,
        nowMs: Long
    )

    @Query("UPDATE collection_comics SET publisher = :newPublisher, updatedAt = :nowMs WHERE id = :comicId")
    suspend fun updateCollectionComicPublisher(comicId: Long, newPublisher: String, nowMs: Long)

    @Query("UPDATE reading_guides SET updatedAt = :nowMs WHERE id = :guideId")
    suspend fun touchGuideUpdatedAt(guideId: Long, nowMs: Long)

    @Query("DELETE FROM reading_guides WHERE id = :guideId")
    suspend fun deleteGuideById(guideId: Long)

    @Query("SELECT * FROM reading_guide_steps ORDER BY guideId ASC, sortOrder ASC, id ASC")
    fun observeAllGuideSteps(): Flow<List<ReadingGuideStepEntity>>

    @Query("SELECT * FROM reading_guide_steps ORDER BY guideId ASC, sortOrder ASC, id ASC")
    suspend fun getAllGuideStepsOnce(): List<ReadingGuideStepEntity>

    @Query("SELECT * FROM reading_guide_steps WHERE guideId = :guideId ORDER BY sortOrder ASC, id ASC")
    fun observeStepsForGuide(guideId: Long): Flow<List<ReadingGuideStepEntity>>

    @Query("SELECT * FROM reading_guide_steps WHERE guideId = :guideId ORDER BY sortOrder ASC, id ASC")
    suspend fun getStepsForGuideOnce(guideId: Long): List<ReadingGuideStepEntity>

    @Query("SELECT * FROM reading_guide_steps WHERE id = :stepId LIMIT 1")
    suspend fun getStepById(stepId: Long): ReadingGuideStepEntity?

    @Query("SELECT * FROM reading_guide_steps WHERE linkedDocumentUri = :uri LIMIT 1")
    suspend fun getStepByDocumentUri(uri: String): ReadingGuideStepEntity?

    @Query("SELECT * FROM reading_guide_steps WHERE linkedComicId = :comicId")
    suspend fun getStepsByLinkedComicId(comicId: Long): List<ReadingGuideStepEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStep(step: ReadingGuideStepEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSteps(steps: List<ReadingGuideStepEntity>)

    @Query("DELETE FROM reading_guide_steps WHERE id = :stepId")
    suspend fun deleteStepById(stepId: Long)

    @Query("UPDATE reading_guide_steps SET linkedComicId = NULL WHERE linkedComicId = :comicId")
    suspend fun unlinkStepsForComic(comicId: Long)

    @Query("UPDATE reading_guide_steps SET sortOrder = :sortOrder, updatedAt = :updatedAt WHERE id = :stepId")
    suspend fun updateStepSortOrder(stepId: Long, sortOrder: Int, updatedAt: Long)

    @Query("UPDATE reading_guide_steps SET linkedComicId = :comicId, updatedAt = :updatedAt WHERE id = :stepId")
    suspend fun linkStepToComic(stepId: Long, comicId: Long, updatedAt: Long)

    @Query("UPDATE reading_guide_steps SET linkedDocumentUri = :docUri, linkedFileMissing = 0, updatedAt = :updatedAt WHERE id = :stepId")
    suspend fun linkStepToDocumentUri(stepId: Long, docUri: String?, updatedAt: Long)

    @Query("UPDATE reading_guide_steps SET isRead = :isRead, isReading = :isReading, updatedAt = :updatedAt WHERE id = :stepId")
    suspend fun updateStepReadState(stepId: Long, isRead: Boolean, isReading: Boolean, updatedAt: Long)

    @Query("UPDATE reading_guide_steps SET isRead = :isRead, isReading = :isReading, finishedAt = :finishedAt, updatedAt = :updatedAt WHERE id = :stepId")
    suspend fun updateStepReadStateWithFinished(stepId: Long, isRead: Boolean, isReading: Boolean, finishedAt: Long?, updatedAt: Long)

    @Query("UPDATE reading_guide_steps SET rating = :rating, updatedAt = :updatedAt WHERE id = :stepId")
    suspend fun updateStepRating(stepId: Long, rating: Int, updatedAt: Long)

    @Query("UPDATE reading_guide_steps SET isRead = :isRead, isReading = :isReading, updatedAt = :updatedAt WHERE linkedComicId = :comicId")
    suspend fun syncStepsReadStateForComic(comicId: Long, isRead: Boolean, isReading: Boolean, updatedAt: Long)

    @Query("UPDATE reading_guide_steps SET isReading = :isReading, updatedAt = :updatedAt WHERE linkedComicId = :comicId")
    suspend fun syncStepsReadingOnlyForComic(comicId: Long, isReading: Boolean, updatedAt: Long)

    @Query(
        """
        UPDATE reading_guide_steps SET
            title = :title,
            issueNumber = :issueNumber,
            publisher = :publisher,
            seriesName = :seriesName,
            coverUrl = :coverUrl,
            updatedAt = :updatedAt
        WHERE linkedComicId = :comicId
        """
    )
    suspend fun syncStepsMetadataForComic(
        comicId: Long,
        title: String,
        issueNumber: String,
        publisher: String,
        seriesName: String,
        coverUrl: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE reading_guide_steps SET
            linkedComicId = :linkedComicId,
            title = :title,
            issueNumber = :issueNumber,
            publisher = :publisher,
            seriesName = :seriesName,
            coverUrl = :coverUrl,
            releaseDate = :releaseDate,
            updatedAt = :updatedAt
        WHERE id = :stepId
        """
    )
    suspend fun updateStepMetadataFull(
        stepId: Long,
        linkedComicId: Long?,
        title: String,
        issueNumber: String,
        publisher: String,
        seriesName: String,
        coverUrl: String?,
        releaseDate: String,
        updatedAt: Long
    )

    // COMIC LINKS
    @Query("SELECT * FROM comic_links")
    fun observeAllComicLinks(): Flow<List<ComicLinkEntity>>

    @Query("SELECT * FROM comic_links")
    suspend fun getAllComicLinksOnce(): List<ComicLinkEntity>

    @Query("SELECT * FROM comic_links WHERE documentUri = :uri LIMIT 1")
    suspend fun getComicLinkByDocumentUri(uri: String): ComicLinkEntity?

    @Query("SELECT * FROM comic_links WHERE guideStepId = :stepId LIMIT 1")
    suspend fun getComicLinkByStepId(stepId: Long): ComicLinkEntity?

    @Query("SELECT * FROM comic_links WHERE collectionComicId = :comicId LIMIT 1")
    suspend fun getComicLinkByComicId(comicId: Long): ComicLinkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComicLink(link: ComicLinkEntity): Long

    @Query("DELETE FROM comic_links WHERE documentUri = :uri")
    suspend fun deleteComicLinkByDocumentUri(uri: String)

    @Query("DELETE FROM comic_links WHERE guideStepId = :stepId")
    suspend fun deleteComicLinkByStepId(stepId: Long)

    @Query("DELETE FROM comic_links WHERE collectionComicId = :comicId")
    suspend fun deleteComicLinkByComicId(comicId: Long)

    @Query("UPDATE reading_guide_steps SET linkedFileMissing = 1, updatedAt = :nowMs WHERE linkedDocumentUri = :documentUri")
    suspend fun markStepsLinkedFileMissing(documentUri: String, nowMs: Long)

    @Query("UPDATE reading_guide_steps SET linkedDocumentUri = :documentUri, linkedFileMissing = 0, updatedAt = :nowMs WHERE id = :stepId")
    suspend fun relinkStepToFile(stepId: Long, documentUri: String, nowMs: Long)

    @Query("UPDATE collection_comics SET linkedDocumentUri = :documentUri, updatedAt = :nowMs WHERE id = :comicId")
    suspend fun relinkCollectionComicToFile(comicId: Long, documentUri: String, nowMs: Long)

    @Query(
        """
        UPDATE collection_comics SET
            description = CASE WHEN :description IS NOT NULL AND :description != '' THEN :description ELSE description END,
            startYear = CASE WHEN :startYear != '' AND startYear = '' THEN :startYear ELSE startYear END,
            releaseDate = CASE WHEN :releaseDate != '' AND releaseDate = '' THEN :releaseDate ELSE releaseDate END,
            publisher = CASE WHEN :publisher != '' AND publisher = '' THEN :publisher ELSE publisher END,
            updatedAt = :nowMs
        WHERE id = :comicId
        """
    )
    suspend fun backfillComicMetadata(
        comicId: Long,
        description: String?,
        startYear: String,
        releaseDate: String,
        publisher: String,
        nowMs: Long
    )

    @Query("UPDATE reading_guide_steps SET currentPage = :currentPage, pageCount = :pageCount, updatedAt = :nowMs WHERE linkedDocumentUri = :documentUri")
    suspend fun updateStepPageProgress(documentUri: String, currentPage: Int, pageCount: Int, nowMs: Long)

    @Query("UPDATE reading_guide_steps SET isReading = 1, isRead = 0, currentPage = :currentPage, pageCount = :pageCount, updatedAt = :nowMs WHERE linkedDocumentUri = :documentUri AND isRead = 0")
    suspend fun markStepReadingStarted(documentUri: String, currentPage: Int, pageCount: Int, nowMs: Long)

    @Query("UPDATE reading_guide_steps SET isRead = 1, isReading = 0, finishedAt = :finishedAt, currentPage = :currentPage, pageCount = :pageCount, updatedAt = :nowMs WHERE linkedDocumentUri = :documentUri")
    suspend fun markStepReadingFinished(documentUri: String, currentPage: Int, pageCount: Int, finishedAt: Long, nowMs: Long)

    @Query("UPDATE reading_guides SET comicType = :comicType, updatedAt = :nowMs WHERE id = :guideId")
    suspend fun updateGuideComicType(guideId: Long, comicType: String?, nowMs: Long)

    @Query("UPDATE reading_guide_steps SET comicType = :comicType, updatedAt = :nowMs WHERE id IN (:stepIds)")
    suspend fun updateStepsComicTypeByIds(stepIds: List<Long>, comicType: String, nowMs: Long)

    @Transaction
    suspend fun updateStepsComicTypeBatch(stepIds: List<Long>, comicType: String, nowMs: Long) {
        if (stepIds.isEmpty()) return
        stepIds.distinct().chunked(400).forEach { chunk ->
            updateStepsComicTypeByIds(chunk, comicType, nowMs)
        }
    }

    @Query("UPDATE reading_guide_steps SET comicType = :comicType, updatedAt = :nowMs WHERE linkedDocumentUri = :documentUri")
    suspend fun updateLinkedStepsComicTypeByUri(documentUri: String, comicType: String, nowMs: Long)

    @Transaction
    suspend fun importIssuesTransactional(
        drafts: List<ImportableComicDraft>,
        createGuide: Boolean,
        guideName: String,
        guidePublisher: String,
        guideSeriesName: String,
        guideSource: String,
        guideExternalSeriesId: String,
        nowMs: Long,
        existingGuideId: Long? = null
    ): ImportBatchResult {
        val existingComics = getAllComicsOnce()
        val existingByExternal = HashMap<String, CollectionComicEntity>(existingComics.size)
        val existingByNameIssue = HashMap<String, CollectionComicEntity>(existingComics.size)

        for (comic in existingComics) {
            if (comic.source.isNotBlank() && comic.externalSeriesId.isNotBlank() && comic.externalIssueId.isNotBlank()) {
                existingByExternal["${comic.source}|${comic.externalSeriesId}|${comic.externalIssueId}"] = comic
            }
            val normSeries = comic.seriesName.trim().lowercase()
            val normNum = IssueNumberUtils.normalizeIssueNumber(comic.issueNumber).lowercase()
            if (normSeries.isNotBlank() && normNum.isNotBlank()) {
                existingByNameIssue["$normSeries|$normNum"] = comic
            }
        }

        var importedCount = 0
        var skippedExisting = 0
        var linkedCount = 0
        val guideStepsDrafts = ArrayList<Pair<CollectionComicEntity, ImportableComicDraft>>(drafts.size)

        for (draft in drafts) {
            val extKey = if (draft.source.isNotBlank() && draft.externalSeriesId.isNotBlank() && draft.externalIssueId.isNotBlank()) {
                "${draft.source}|${draft.externalSeriesId}|${draft.externalIssueId}"
            } else {
                null
            }
            val nameNumKey = "${draft.seriesName.trim().lowercase()}|${IssueNumberUtils.normalizeIssueNumber(draft.issueNumber).lowercase()}"

            val nameIssueCandidate = existingByNameIssue[nameNumKey]?.takeIf { candidate ->
                draft.externalSeriesId.isBlank() ||
                    candidate.externalSeriesId.isBlank() ||
                    candidate.externalSeriesId == draft.externalSeriesId
            }
            val matchedExisting = (extKey?.let { existingByExternal[it] }) ?: nameIssueCandidate
            val resolvedComic = if (matchedExisting != null) {
                skippedExisting++
                var updatedExisting = matchedExisting
                if (!draft.linkedDocumentUri.isNullOrBlank() && updatedExisting.linkedDocumentUri != draft.linkedDocumentUri) {
                    updateComicLinkedUri(updatedExisting.id, draft.linkedDocumentUri, nowMs)
                    updatedExisting = updatedExisting.copy(linkedDocumentUri = draft.linkedDocumentUri)
                }
                val needsMetaBackfill = (updatedExisting.description.isNullOrBlank() && !draft.description.isNullOrBlank()) ||
                    (updatedExisting.startYear.isBlank() && draft.startYear.isNotBlank()) ||
                    (updatedExisting.releaseDate.isBlank() && draft.releaseDate.isNotBlank()) ||
                    (updatedExisting.publisher.isBlank() && draft.publisher.isNotBlank())
                if (needsMetaBackfill) {
                    backfillComicMetadata(
                        comicId = updatedExisting.id,
                        description = draft.description,
                        startYear = draft.startYear,
                        releaseDate = draft.releaseDate,
                        publisher = draft.publisher,
                        nowMs = nowMs
                    )
                    updatedExisting = updatedExisting.copy(
                        description = updatedExisting.description?.takeIf { it.isNotBlank() } ?: draft.description,
                        startYear = updatedExisting.startYear.ifBlank { draft.startYear },
                        releaseDate = updatedExisting.releaseDate.ifBlank { draft.releaseDate },
                        publisher = updatedExisting.publisher.ifBlank { draft.publisher }
                    )
                }
                updatedExisting
            } else {
                val newComic = CollectionComicEntity(
                    title = draft.title,
                    issueNumber = draft.issueNumber,
                    issueSortOrder = draft.issueSortOrder,
                    publisher = draft.publisher,
                    seriesName = draft.seriesName,
                    format = CollectionFormat.DIGITAL.name,
                    status = CollectionStatus.LO_QUIERO.name,
                    coverUrl = draft.coverUrl?.takeIf { it.isNotBlank() },
                    customCoverUrl = null,
                    releaseDate = draft.releaseDate,
                    source = draft.source,
                    externalSeriesId = draft.externalSeriesId,
                    externalIssueId = draft.externalIssueId,
                    description = draft.description,
                    startYear = draft.startYear,
                    linkedDocumentUri = draft.linkedDocumentUri,
                    createdAt = nowMs,
                    updatedAt = nowMs
                )
                val insertedId = insertComic(newComic)
                val savedComic = newComic.copy(id = insertedId)
                if (extKey != null) existingByExternal[extKey] = savedComic
                existingByNameIssue[nameNumKey] = savedComic
                importedCount++
                savedComic
            }
            guideStepsDrafts.add(resolvedComic to draft)
        }

        var createdGuideId: Long? = null
        var updatedExistingGuideId: Long? = null
        val resolvedExistingGuide = existingGuideId?.let { getGuideById(it) }

        if (resolvedExistingGuide != null && guideStepsDrafts.isNotEmpty()) {
            val targetGuideId = resolvedExistingGuide.id
            val existingSteps = getStepsForGuideOnce(targetGuideId)
            val existingStepByComicId = existingSteps
                .mapNotNull { s -> s.linkedComicId?.let { it to s } }
                .toMap()
            var nextSortOrder = (existingSteps.maxOfOrNull { it.sortOrder } ?: -1) + 1

            for ((comic, draft) in guideStepsDrafts) {
                val existingStep = existingStepByComicId[comic.id]
                val stepId: Long
                val docUri: String?
                if (existingStep != null) {
                    stepId = existingStep.id
                    docUri = draft.linkedDocumentUri ?: comic.linkedDocumentUri ?: existingStep.linkedDocumentUri
                    if (!docUri.isNullOrBlank() && existingStep.linkedDocumentUri != docUri) {
                        relinkStepToFile(stepId, docUri, nowMs)
                    }
                } else {
                    val st = comic.statusEnum()
                    docUri = draft.linkedDocumentUri ?: comic.linkedDocumentUri
                    val step = ReadingGuideStepEntity(
                        guideId = targetGuideId,
                        sortOrder = nextSortOrder++,
                        linkedComicId = comic.id,
                        linkedDocumentUri = docUri,
                        linkedFileMissing = false,
                        title = comic.title,
                        issueNumber = comic.issueNumber,
                        publisher = comic.publisher,
                        seriesName = comic.seriesName,
                        coverUrl = comic.effectiveCoverUrl ?: draft.coverUrl?.takeIf { it.isNotBlank() },
                        releaseDate = comic.releaseDate.ifBlank { draft.releaseDate },
                        isRead = st == CollectionStatus.LEIDO,
                        isReading = st == CollectionStatus.LEYENDO,
                        createdAt = nowMs,
                        updatedAt = nowMs
                    )
                    stepId = insertStep(step)
                }

                if (!docUri.isNullOrBlank()) {
                    val resolvedYear = draft.startYear.ifBlank {
                        com.example.data.archive.ComicMatchingUtils.extractYear(null, draft.releaseDate).orEmpty()
                    }
                    val resolvedNormTitle = com.example.data.archive.ComicMatchingUtils.normalize(
                        draft.seriesName.ifBlank { guideSeriesName }
                    )
                    deleteComicLinkByDocumentUri(docUri)
                    insertComicLink(
                        ComicLinkEntity(
                            documentUri = docUri,
                            guideStepId = stepId,
                            collectionComicId = comic.id,
                            guideId = targetGuideId,
                            source = draft.source.ifBlank { guideSource },
                            externalSeriesId = draft.externalSeriesId.ifBlank { guideExternalSeriesId },
                            externalIssueId = draft.externalIssueId.ifBlank { comic.issueNumber },
                            issueNumber = draft.issueNumber.ifBlank { comic.issueNumber },
                            year = resolvedYear,
                            normalizedTitle = resolvedNormTitle,
                            createdAt = nowMs,
                            updatedAt = nowMs
                        )
                    )
                    linkedCount++
                }
            }
            touchGuideUpdatedAt(targetGuideId, nowMs)
            updatedExistingGuideId = targetGuideId
        } else if (createGuide && existingGuideId == null && guideStepsDrafts.isNotEmpty()) {
            val guideId = insertGuide(
                ReadingGuideEntity(
                    name = guideName.ifBlank { guideSeriesName.ifBlank { "Reading guide" } },
                    publisher = guidePublisher,
                    seriesName = guideSeriesName,
                    source = guideSource,
                    externalSeriesId = guideExternalSeriesId,
                    createdAt = nowMs,
                    updatedAt = nowMs
                )
            )
            createdGuideId = guideId
            guideStepsDrafts.forEachIndexed { idx, (comic, draft) ->
                val st = comic.statusEnum()
                val step = ReadingGuideStepEntity(
                    guideId = guideId,
                    sortOrder = idx,
                    linkedComicId = comic.id,
                    linkedDocumentUri = draft.linkedDocumentUri ?: comic.linkedDocumentUri,
                    linkedFileMissing = false,
                    title = comic.title,
                    issueNumber = comic.issueNumber,
                    publisher = comic.publisher,
                    seriesName = comic.seriesName,
                    coverUrl = comic.effectiveCoverUrl ?: draft.coverUrl?.takeIf { it.isNotBlank() },
                    releaseDate = comic.releaseDate.ifBlank { draft.releaseDate },
                    isRead = st == CollectionStatus.LEIDO,
                    isReading = st == CollectionStatus.LEYENDO,
                    createdAt = nowMs,
                    updatedAt = nowMs
                )
                val stepId = insertStep(step)
                val docUri = step.linkedDocumentUri
                if (!docUri.isNullOrBlank()) {
                    val resolvedYear = draft.startYear.ifBlank {
                        com.example.data.archive.ComicMatchingUtils.extractYear(null, draft.releaseDate).orEmpty()
                    }
                    val resolvedNormTitle = com.example.data.archive.ComicMatchingUtils.normalize(
                        draft.seriesName.ifBlank { guideSeriesName }
                    )
                    deleteComicLinkByDocumentUri(docUri)
                    insertComicLink(
                        ComicLinkEntity(
                            documentUri = docUri,
                            guideStepId = stepId,
                            collectionComicId = step.linkedComicId,
                            guideId = guideId,
                            source = draft.source.ifBlank { guideSource },
                            externalSeriesId = draft.externalSeriesId.ifBlank { guideExternalSeriesId },
                            externalIssueId = draft.externalIssueId.ifBlank { step.issueNumber },
                            issueNumber = draft.issueNumber.ifBlank { step.issueNumber },
                            year = resolvedYear,
                            normalizedTitle = resolvedNormTitle,
                            createdAt = nowMs,
                            updatedAt = nowMs
                        )
                    )
                    linkedCount++
                }
            }
        } else {
            // No guide created or updated, but still link collection comics if linkedDocumentUri provided
            for ((comic, draft) in guideStepsDrafts) {
                val docUri = draft.linkedDocumentUri
                if (!docUri.isNullOrBlank()) {
                    val resolvedYear = draft.startYear.ifBlank {
                        com.example.data.archive.ComicMatchingUtils.extractYear(null, draft.releaseDate).orEmpty()
                    }
                    val resolvedNormTitle = com.example.data.archive.ComicMatchingUtils.normalize(draft.seriesName)
                    deleteComicLinkByDocumentUri(docUri)
                    insertComicLink(
                        ComicLinkEntity(
                            documentUri = docUri,
                            guideStepId = null,
                            collectionComicId = comic.id,
                            guideId = null,
                            source = draft.source,
                            externalSeriesId = draft.externalSeriesId,
                            externalIssueId = draft.externalIssueId,
                            issueNumber = draft.issueNumber,
                            year = resolvedYear,
                            normalizedTitle = resolvedNormTitle,
                            createdAt = nowMs,
                            updatedAt = nowMs
                        )
                    )
                    linkedCount++
                }
            }
        }

        return ImportBatchResult(
            importedCount = importedCount,
            skippedExistingCount = skippedExisting,
            createdGuideId = createdGuideId,
            linkedCount = linkedCount,
            updatedExistingGuideId = updatedExistingGuideId
        )
    }

    @Transaction
    suspend fun identifyLocalBooksTransactional(
        drafts: List<LocalBookIdentificationDraft>,
        createNewGuide: Boolean,
        existingGuideId: Long?,
        preserveExistingGuides: Boolean,
        guideName: String,
        guidePublisher: String,
        guideSeriesName: String,
        guideSource: String,
        guideExternalSeriesId: String,
        nowMs: Long
    ): ImportBatchResult {
        if (drafts.isEmpty()) {
            return ImportBatchResult(
                importedCount = 0,
                skippedExistingCount = 0,
                createdGuideId = null,
                linkedCount = 0,
                updatedExistingGuideId = null
            )
        }

        val allComics = getAllComicsOnce()
        val comicById = allComics.associateBy { it.id }.toMutableMap()
        val comicByExternal = HashMap<String, CollectionComicEntity>(allComics.size)
        for (comic in allComics) {
            if (comic.source.isNotBlank() && comic.externalSeriesId.isNotBlank() && comic.externalIssueId.isNotBlank()) {
                comicByExternal["${comic.source}|${comic.externalSeriesId}|${comic.externalIssueId}"] = comic
            }
        }

        val resolvedPairs = ArrayList<Pair<CollectionComicEntity, LocalBookIdentificationDraft>>(drafts.size)
        var importedCount = 0
        var updatedCount = 0

        for (draft in drafts) {
            val prevByUri = getComicByDocumentUri(draft.documentUri)
            val prevLink = getComicLinkByDocumentUri(draft.documentUri)
            val extKey = if (draft.source.isNotBlank() && draft.externalSeriesId.isNotBlank() && draft.externalIssueId.isNotBlank()) {
                "${draft.source}|${draft.externalSeriesId}|${draft.externalIssueId}"
            } else {
                null
            }
            val matchedByExt = extKey?.let { comicByExternal[it] }
            val resolvedCover = draft.coverUrl?.trim()?.takeIf { it.isNotEmpty() }

            val savedComic: CollectionComicEntity = if (matchedByExt != null &&
                (matchedByExt.linkedDocumentUri.isNullOrBlank() || matchedByExt.linkedDocumentUri == draft.documentUri)
            ) {
                if (prevByUri != null && prevByUri.id != matchedByExt.id) {
                    updateComicLinkedUri(prevByUri.id, null, nowMs)
                }
                updateComicRemoteIdentification(
                    comicId = matchedByExt.id,
                    title = draft.title,
                    issueNumber = draft.issueNumber,
                    issueSortOrder = draft.issueSortOrder,
                    publisher = draft.publisher,
                    seriesName = draft.seriesName,
                    coverUrl = resolvedCover ?: matchedByExt.coverUrl,
                    releaseDate = draft.releaseDate,
                    source = draft.source,
                    externalSeriesId = draft.externalSeriesId,
                    externalIssueId = draft.externalIssueId,
                    description = draft.description ?: matchedByExt.description,
                    startYear = draft.startYear.ifBlank { matchedByExt.startYear },
                    linkedDocumentUri = draft.documentUri,
                    updatedAt = nowMs
                )
                val updated = matchedByExt.copy(
                    title = draft.title,
                    issueNumber = draft.issueNumber,
                    issueSortOrder = draft.issueSortOrder,
                    publisher = draft.publisher,
                    seriesName = draft.seriesName,
                    coverUrl = resolvedCover ?: matchedByExt.coverUrl,
                    releaseDate = draft.releaseDate,
                    source = draft.source,
                    externalSeriesId = draft.externalSeriesId,
                    externalIssueId = draft.externalIssueId,
                    description = draft.description ?: matchedByExt.description,
                    startYear = draft.startYear.ifBlank { matchedByExt.startYear },
                    linkedDocumentUri = draft.documentUri,
                    updatedAt = nowMs
                )
                comicById[updated.id] = updated
                if (extKey != null) comicByExternal[extKey] = updated
                updatedCount++
                updated
            } else {
                if (prevByUri != null) {
                    updateComicLinkedUri(prevByUri.id, null, nowMs)
                }
                val initialStatus = prevByUri?.status?.takeIf { it.isNotBlank() } ?: draft.status
                val newComic = CollectionComicEntity(
                    title = draft.title,
                    issueNumber = draft.issueNumber,
                    issueSortOrder = draft.issueSortOrder,
                    publisher = draft.publisher,
                    seriesName = draft.seriesName,
                    format = prevByUri?.format ?: CollectionFormat.DIGITAL.name,
                    status = initialStatus,
                    coverUrl = resolvedCover,
                    customCoverUrl = prevByUri?.customCoverUrl,
                    releaseDate = draft.releaseDate,
                    source = draft.source,
                    externalSeriesId = draft.externalSeriesId,
                    externalIssueId = draft.externalIssueId,
                    description = draft.description,
                    startYear = draft.startYear,
                    linkedDocumentUri = draft.documentUri,
                    createdAt = nowMs,
                    updatedAt = nowMs
                )
                val newId = insertComic(newComic)
                val inserted = newComic.copy(id = newId)
                comicById[newId] = inserted
                if (extKey != null) comicByExternal[extKey] = inserted
                if (prevLink != null && prevLink.collectionComicId != null && prevLink.collectionComicId != newId) {
                    val oldComic = comicById[prevLink.collectionComicId]
                    if (oldComic != null && oldComic.linkedDocumentUri == draft.documentUri) {
                        updateComicLinkedUri(oldComic.id, null, nowMs)
                    }
                }
                importedCount++
                inserted
            }
            resolvedPairs.add(savedComic to draft)
        }

        var createdGuideId: Long? = null
        var updatedExistingGuideId: Long? = null
        var linkedCount = 0

        val resolvedExistingGuide = existingGuideId?.let { getGuideById(it) }
        if (resolvedExistingGuide != null) {
            val targetGuideId = resolvedExistingGuide.id
            val existingSteps = getStepsForGuideOnce(targetGuideId)
            val existingStepByUri = existingSteps
                .mapNotNull { s -> s.linkedDocumentUri?.takeIf { it.isNotBlank() }?.let { it to s } }
                .toMap()
            val existingStepByComicId = existingSteps
                .mapNotNull { s -> s.linkedComicId?.let { it to s } }
                .toMap()
            var nextSortOrder = (existingSteps.maxOfOrNull { it.sortOrder } ?: -1) + 1

            for ((comic, draft) in resolvedPairs) {
                val existingStep = existingStepByComicId[comic.id] ?: existingStepByUri[draft.documentUri]
                val stepId = if (existingStep != null) {
                    updateStepMetadataFull(
                        stepId = existingStep.id,
                        linkedComicId = comic.id,
                        title = comic.title,
                        issueNumber = comic.issueNumber,
                        publisher = comic.publisher,
                        seriesName = comic.seriesName,
                        coverUrl = comic.effectiveCoverUrl ?: draft.coverUrl,
                        releaseDate = comic.releaseDate.ifBlank { draft.releaseDate },
                        updatedAt = nowMs
                    )
                    relinkStepToFile(existingStep.id, draft.documentUri, nowMs)
                    existingStep.id
                } else {
                    val st = comic.statusEnum()
                    insertStep(
                        ReadingGuideStepEntity(
                            guideId = targetGuideId,
                            sortOrder = nextSortOrder++,
                            linkedComicId = comic.id,
                            linkedDocumentUri = draft.documentUri,
                            linkedFileMissing = false,
                            title = comic.title,
                            issueNumber = comic.issueNumber,
                            publisher = comic.publisher,
                            seriesName = comic.seriesName,
                            coverUrl = comic.effectiveCoverUrl ?: draft.coverUrl,
                            releaseDate = comic.releaseDate.ifBlank { draft.releaseDate },
                            isRead = st == CollectionStatus.LEIDO,
                            isReading = st == CollectionStatus.LEYENDO,
                            createdAt = nowMs,
                            updatedAt = nowMs
                        )
                    )
                }

                val resolvedYear = draft.startYear.ifBlank {
                    com.example.data.archive.ComicMatchingUtils.extractYear(null, draft.releaseDate).orEmpty()
                }
                val resolvedNormTitle = com.example.data.archive.ComicMatchingUtils.normalize(
                    draft.seriesName.ifBlank { guideSeriesName }
                )
                saveComicLinkTransaction(
                    documentUri = draft.documentUri,
                    guideStepId = stepId,
                    collectionComicId = comic.id,
                    guideId = targetGuideId,
                    source = draft.source,
                    externalSeriesId = draft.externalSeriesId,
                    externalIssueId = draft.externalIssueId,
                    issueNumber = draft.issueNumber,
                    year = resolvedYear,
                    normalizedTitle = resolvedNormTitle,
                    nowMs = nowMs
                )
                linkedCount++
            }
            touchGuideUpdatedAt(targetGuideId, nowMs)
            updatedExistingGuideId = targetGuideId
        } else if (createNewGuide) {
            val guideId = insertGuide(
                ReadingGuideEntity(
                    name = guideName.ifBlank { guideSeriesName.ifBlank { "Reading guide" } },
                    publisher = guidePublisher,
                    seriesName = guideSeriesName,
                    source = guideSource,
                    externalSeriesId = guideExternalSeriesId,
                    createdAt = nowMs,
                    updatedAt = nowMs
                )
            )
            createdGuideId = guideId
            resolvedPairs.forEachIndexed { idx, (comic, draft) ->
                val st = comic.statusEnum()
                val stepId = insertStep(
                    ReadingGuideStepEntity(
                        guideId = guideId,
                        sortOrder = idx,
                        linkedComicId = comic.id,
                        linkedDocumentUri = draft.documentUri,
                        linkedFileMissing = false,
                        title = comic.title,
                        issueNumber = comic.issueNumber,
                        publisher = comic.publisher,
                        seriesName = comic.seriesName,
                        coverUrl = comic.effectiveCoverUrl ?: draft.coverUrl,
                        releaseDate = comic.releaseDate.ifBlank { draft.releaseDate },
                        isRead = st == CollectionStatus.LEIDO,
                        isReading = st == CollectionStatus.LEYENDO,
                        createdAt = nowMs,
                        updatedAt = nowMs
                    )
                )
                val resolvedYear = draft.startYear.ifBlank {
                    com.example.data.archive.ComicMatchingUtils.extractYear(null, draft.releaseDate).orEmpty()
                }
                val resolvedNormTitle = com.example.data.archive.ComicMatchingUtils.normalize(
                    draft.seriesName.ifBlank { guideSeriesName }
                )
                saveComicLinkTransaction(
                    documentUri = draft.documentUri,
                    guideStepId = stepId,
                    collectionComicId = comic.id,
                    guideId = guideId,
                    source = draft.source,
                    externalSeriesId = draft.externalSeriesId,
                    externalIssueId = draft.externalIssueId,
                    issueNumber = draft.issueNumber,
                    year = resolvedYear,
                    normalizedTitle = resolvedNormTitle,
                    nowMs = nowMs
                )
                linkedCount++
            }
        } else {
            for ((comic, draft) in resolvedPairs) {
                val existingLink = getComicLinkByDocumentUri(draft.documentUri)
                val existingStep = if (preserveExistingGuides) {
                    existingLink?.guideStepId?.let { getStepById(it) }
                        ?: getStepByDocumentUri(draft.documentUri)
                } else {
                    null
                }
                val keptGuideId = if (preserveExistingGuides && existingStep != null) existingStep.guideId else null
                val keptStepId = if (preserveExistingGuides && existingStep != null) existingStep.id else null
                if (existingStep != null) {
                    updateStepMetadataFull(
                        stepId = existingStep.id,
                        linkedComicId = comic.id,
                        title = comic.title,
                        issueNumber = comic.issueNumber,
                        publisher = comic.publisher,
                        seriesName = comic.seriesName,
                        coverUrl = comic.effectiveCoverUrl ?: draft.coverUrl,
                        releaseDate = comic.releaseDate.ifBlank { draft.releaseDate },
                        updatedAt = nowMs
                    )
                }
                val resolvedYear = draft.startYear.ifBlank {
                    com.example.data.archive.ComicMatchingUtils.extractYear(null, draft.releaseDate).orEmpty()
                }
                val resolvedNormTitle = com.example.data.archive.ComicMatchingUtils.normalize(draft.seriesName)
                saveComicLinkTransaction(
                    documentUri = draft.documentUri,
                    guideStepId = keptStepId,
                    collectionComicId = comic.id,
                    guideId = keptGuideId,
                    source = draft.source,
                    externalSeriesId = draft.externalSeriesId,
                    externalIssueId = draft.externalIssueId,
                    issueNumber = draft.issueNumber,
                    year = resolvedYear,
                    normalizedTitle = resolvedNormTitle,
                    nowMs = nowMs
                )
                linkedCount++
            }
        }

        return ImportBatchResult(
            importedCount = importedCount,
            skippedExistingCount = updatedCount,
            createdGuideId = createdGuideId,
            linkedCount = linkedCount,
            updatedExistingGuideId = updatedExistingGuideId
        )
    }

    @Transaction
    suspend fun saveComicLinkTransaction(
        documentUri: String,
        guideStepId: Long?,
        collectionComicId: Long?,
        guideId: Long?,
        source: String,
        externalSeriesId: String,
        externalIssueId: String,
        issueNumber: String,
        year: String,
        normalizedTitle: String,
        nowMs: Long
    ) {
        // Clear any previous link attached to this document or target step
        val existingDocLink = getComicLinkByDocumentUri(documentUri)
        if (existingDocLink != null) {
            if (existingDocLink.guideStepId != null && existingDocLink.guideStepId != guideStepId) {
                linkStepToDocumentUri(existingDocLink.guideStepId, null, nowMs)
            }
            if (existingDocLink.collectionComicId != null && existingDocLink.collectionComicId != collectionComicId) {
                updateComicLinkedUri(existingDocLink.collectionComicId, null, nowMs)
            }
            deleteComicLinkByDocumentUri(documentUri)
        }
        if (guideStepId != null) {
            deleteComicLinkByStepId(guideStepId)
        }
        insertComicLink(
            ComicLinkEntity(
                documentUri = documentUri,
                guideStepId = guideStepId,
                collectionComicId = collectionComicId,
                guideId = guideId,
                source = source,
                externalSeriesId = externalSeriesId,
                externalIssueId = externalIssueId,
                issueNumber = issueNumber,
                year = year,
                normalizedTitle = normalizedTitle,
                createdAt = nowMs,
                updatedAt = nowMs
            )
        )
        if (guideStepId != null) {
            relinkStepToFile(guideStepId, documentUri, nowMs)
        }
        if (collectionComicId != null) {
            relinkCollectionComicToFile(collectionComicId, documentUri, nowMs)
        }
    }

    @Transaction
    suspend fun removeComicLinkTransaction(
        documentUri: String,
        nowMs: Long
    ) {
        val link = getComicLinkByDocumentUri(documentUri)
        if (link != null) {
            if (link.guideStepId != null) {
                linkStepToDocumentUri(link.guideStepId, null, nowMs)
            }
            if (link.collectionComicId != null) {
                updateComicLinkedUri(link.collectionComicId, null, nowMs)
            }
            deleteComicLinkByDocumentUri(documentUri)
        }
    }

    @Transaction
    suspend fun handleFileDeletion(documentUri: String, nowMs: Long) {
        markStepsLinkedFileMissing(documentUri, nowMs)
        // Keep the ComicLinkEntity with documentUri so the user can easily re-link!
    }

    @Transaction
    suspend fun autoSyncLinkedReadingProgress(
        documentUri: String,
        page: Int,
        pageCount: Int,
        isReadingConfirmed: Boolean,
        reachedLastPage: Boolean,
        nowMs: Long
    ) {
        val link = getComicLinkByDocumentUri(documentUri)
        val step = link?.guideStepId?.let { getStepById(it) } ?: getStepByDocumentUri(documentUri)
        val comicId = link?.collectionComicId ?: step?.linkedComicId ?: getComicByDocumentUri(documentUri)?.id

        if (step != null) {
            if (reachedLastPage) {
                val finishedTime = step.finishedAt ?: nowMs
                markStepReadingFinished(documentUri, pageCount - 1, pageCount, finishedTime, nowMs)
                if (comicId != null) {
                    updateComicStatus(comicId, CollectionStatus.LEIDO.name, nowMs)
                }
            } else if (page > 0 && isReadingConfirmed) {
                if (!step.isRead) {
                    markStepReadingStarted(documentUri, page, pageCount, nowMs)
                    if (comicId != null) {
                        val comic = getComicById(comicId)
                        if (comic != null && comic.statusEnum() != CollectionStatus.LEIDO) {
                            updateComicStatus(comicId, CollectionStatus.LEYENDO.name, nowMs)
                        }
                    }
                } else {
                    // Re-reading a finished comic: update page progress without clearing finished status!
                    updateStepPageProgress(documentUri, page, pageCount, nowMs)
                }
            } else if (page > 0) {
                updateStepPageProgress(documentUri, page, pageCount, nowMs)
            }
        } else if (comicId != null) {
            val comic = getComicById(comicId) ?: return
            if (reachedLastPage) {
                updateComicStatus(comicId, CollectionStatus.LEIDO.name, nowMs)
            } else if (page > 0 && isReadingConfirmed && comic.statusEnum() != CollectionStatus.LEIDO) {
                updateComicStatus(comicId, CollectionStatus.LEYENDO.name, nowMs)
            }
        }
    }

    @Transaction
    suspend fun resetReadingStateForDocumentUri(
        documentUri: String,
        nowMs: Long
    ) {
        val link = getComicLinkByDocumentUri(documentUri)
        val step = link?.guideStepId?.let { getStepById(it) } ?: getStepByDocumentUri(documentUri)
        val comicId = link?.collectionComicId ?: step?.linkedComicId ?: getComicByDocumentUri(documentUri)?.id

        if (step != null) {
            updateStepReadState(
                stepId = step.id,
                isRead = step.isRead,
                isReading = false,
                updatedAt = nowMs
            )
            updateStepPageProgress(
                documentUri = documentUri,
                currentPage = 0,
                pageCount = step.pageCount,
                nowMs = nowMs
            )
        }

        if (comicId != null) {
            val comic = getComicById(comicId)
            if (comic != null && comic.statusEnum() == CollectionStatus.LEYENDO) {
                val fallbackStatus = if (step?.isRead == true) CollectionStatus.LEIDO else CollectionStatus.LO_QUIERO
                updateComicStatus(comicId, fallbackStatus.name, nowMs)
                syncStepsReadingOnlyForComic(comicId, isReading = false, updatedAt = nowMs)
            }
        }
    }

    @Transaction
    suspend fun markFinishedForDocumentUri(
        documentUri: String,
        pageCount: Int,
        nowMs: Long
    ) {
        val link = getComicLinkByDocumentUri(documentUri)
        val step = link?.guideStepId?.let { getStepById(it) } ?: getStepByDocumentUri(documentUri)
        val comicId = link?.collectionComicId ?: step?.linkedComicId ?: getComicByDocumentUri(documentUri)?.id
        val resolvedPageCount = maxOf(pageCount, step?.pageCount ?: 0)
        val lastPage = (resolvedPageCount - 1).coerceAtLeast(0)

        if (step != null) {
            val finishedAt = step.finishedAt ?: nowMs
            updateStepReadStateWithFinished(
                stepId = step.id,
                isRead = true,
                isReading = false,
                finishedAt = finishedAt,
                updatedAt = nowMs
            )
            updateStepPageProgress(
                documentUri = documentUri,
                currentPage = lastPage,
                pageCount = resolvedPageCount,
                nowMs = nowMs
            )
        }

        if (comicId != null) {
            updateComicStatus(comicId, CollectionStatus.LEIDO.name, nowMs)
            syncStepsReadStateForComic(
                comicId = comicId,
                isRead = true,
                isReading = false,
                updatedAt = nowMs
            )
        }
    }

    @Transaction
    suspend fun updateComicAndSyncSteps(
        comicId: Long,
        title: String,
        issueNumber: String,
        publisher: String,
        seriesName: String,
        format: CollectionFormat,
        status: CollectionStatus,
        coverUrl: String?,
        customCoverUrl: String?,
        nowMs: Long
    ) {
        val cleanTitle = title.trim().ifBlank { "Comic" }
        val cleanNum = issueNumber.trim()
        val cleanPub = publisher.trim()
        val cleanSeries = seriesName.trim().ifBlank { cleanTitle }
        val cleanCover = coverUrl?.trim()?.takeIf { it.isNotEmpty() }
        val cleanCustomCover = customCoverUrl?.trim()?.takeIf { it.isNotEmpty() }

        updateComicFields(
            comicId = comicId,
            title = cleanTitle,
            issueNumber = cleanNum,
            issueSortOrder = IssueNumberUtils.parseSortKey(cleanNum),
            publisher = cleanPub,
            seriesName = cleanSeries,
            format = format.name,
            status = status.name,
            coverUrl = cleanCover,
            customCoverUrl = cleanCustomCover,
            updatedAt = nowMs
        )

        val effectiveCover = cleanCustomCover ?: cleanCover
        syncStepsMetadataForComic(
            comicId = comicId,
            title = cleanTitle,
            issueNumber = cleanNum,
            publisher = cleanPub,
            seriesName = cleanSeries,
            coverUrl = effectiveCover,
            updatedAt = nowMs
        )

        when (status) {
            CollectionStatus.LEIDO -> {
                syncStepsReadStateForComic(
                    comicId = comicId,
                    isRead = true,
                    isReading = false,
                    updatedAt = nowMs
                )
            }
            CollectionStatus.LEYENDO -> {
                syncStepsReadingOnlyForComic(
                    comicId = comicId,
                    isReading = true,
                    updatedAt = nowMs
                )
            }
            CollectionStatus.LO_QUIERO -> {
                syncStepsReadStateForComic(
                    comicId = comicId,
                    isRead = false,
                    isReading = false,
                    updatedAt = nowMs
                )
            }
        }
    }

    @Transaction
    suspend fun toggleStepReadTransactional(
        stepId: Long,
        markAsRead: Boolean,
        nowMs: Long
    ) {
        val step = getStepById(stepId) ?: return
        var comicId = step.linkedComicId
        if (markAsRead && comicId == null) {
            val newComic = CollectionComicEntity(
                title = step.title,
                issueNumber = step.issueNumber,
                issueSortOrder = IssueNumberUtils.parseSortKey(step.issueNumber),
                publisher = step.publisher,
                seriesName = step.seriesName.ifBlank { step.title },
                format = CollectionFormat.DIGITAL.name,
                status = CollectionStatus.LEIDO.name,
                coverUrl = step.coverUrl?.takeIf { it.isNotBlank() },
                customCoverUrl = null,
                releaseDate = step.releaseDate,
                source = "GUIDE_STEP",
                linkedDocumentUri = step.linkedDocumentUri,
                createdAt = nowMs,
                updatedAt = nowMs
            )
            comicId = insertComic(newComic)
            linkStepToComic(stepId, comicId, nowMs)
        }

        val nextIsReading = if (markAsRead) false else step.isReading
        val finishedAt = if (markAsRead) (step.finishedAt ?: nowMs) else null
        updateStepReadStateWithFinished(
            stepId = stepId,
            isRead = markAsRead,
            isReading = nextIsReading,
            finishedAt = finishedAt,
            updatedAt = nowMs
        )

        if (comicId != null) {
            val nextComicStatus = when {
                markAsRead -> CollectionStatus.LEIDO
                step.isReading -> CollectionStatus.LEYENDO
                else -> CollectionStatus.LO_QUIERO
            }
            updateComicStatus(comicId, nextComicStatus.name, nowMs)
            syncStepsReadStateForComic(
                comicId = comicId,
                isRead = markAsRead,
                isReading = nextIsReading,
                updatedAt = nowMs
            )
        }
    }

    @Transaction
    suspend fun toggleStepReadingTransactional(
        stepId: Long,
        markAsReading: Boolean,
        nowMs: Long
    ) {
        val step = getStepById(stepId) ?: return
        var comicId = step.linkedComicId
        if (markAsReading && comicId == null) {
            val newComic = CollectionComicEntity(
                title = step.title,
                issueNumber = step.issueNumber,
                issueSortOrder = IssueNumberUtils.parseSortKey(step.issueNumber),
                publisher = step.publisher,
                seriesName = step.seriesName.ifBlank { step.title },
                format = CollectionFormat.DIGITAL.name,
                status = CollectionStatus.LEYENDO.name,
                coverUrl = step.coverUrl?.takeIf { it.isNotBlank() },
                customCoverUrl = null,
                releaseDate = step.releaseDate,
                source = "GUIDE_STEP",
                linkedDocumentUri = step.linkedDocumentUri,
                createdAt = nowMs,
                updatedAt = nowMs
            )
            comicId = insertComic(newComic)
            linkStepToComic(stepId, comicId, nowMs)
        }

        // Preserve step.isRead untouched!
        updateStepReadState(
            stepId = stepId,
            isRead = step.isRead,
            isReading = markAsReading,
            updatedAt = nowMs
        )

        if (comicId != null) {
            val nextStatus = when {
                markAsReading -> CollectionStatus.LEYENDO
                step.isRead -> CollectionStatus.LEIDO
                else -> CollectionStatus.LO_QUIERO
            }
            updateComicStatus(comicId, nextStatus.name, nowMs)
            syncStepsReadingOnlyForComic(comicId, isReading = markAsReading, updatedAt = nowMs)
        }
    }

    @Transaction
    suspend fun ensureComicLinkedForStepTransactional(
        stepId: Long,
        nowMs: Long
    ): CollectionComicEntity? {
        val step = getStepById(stepId) ?: return null
        val existingId = step.linkedComicId
        if (existingId != null) {
            getComicById(existingId)?.let { return it }
        }
        val initialStatus = when {
            step.isReading -> CollectionStatus.LEYENDO
            step.isRead -> CollectionStatus.LEIDO
            else -> CollectionStatus.LO_QUIERO
        }
        val created = CollectionComicEntity(
            title = step.title,
            issueNumber = step.issueNumber,
            issueSortOrder = IssueNumberUtils.parseSortKey(step.issueNumber),
            publisher = step.publisher,
            seriesName = step.seriesName.ifBlank { step.title },
            format = CollectionFormat.DIGITAL.name,
            status = initialStatus.name,
            coverUrl = step.coverUrl?.takeIf { it.isNotBlank() },
            customCoverUrl = null,
            releaseDate = step.releaseDate,
            source = "GUIDE_STEP",
            linkedDocumentUri = step.linkedDocumentUri,
            createdAt = nowMs,
            updatedAt = nowMs
        )
        val newId = insertComic(created)
        linkStepToComic(stepId, newId, nowMs)
        return created.copy(id = newId)
    }

    @Transaction
    suspend fun moveGuideStep(
        guideId: Long,
        stepId: Long,
        moveUp: Boolean,
        nowMs: Long
    ) {
        val steps = getStepsForGuideOnce(guideId).toMutableList()
        if (steps.size < 2) return
        val index = steps.indexOfFirst { it.id == stepId }
        if (index == -1) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in steps.indices) return

        val moved = steps.removeAt(index)
        steps.add(targetIndex, moved)
        steps.forEachIndexed { idx, s ->
            if (s.sortOrder != idx) {
                updateStepSortOrder(s.id, idx, nowMs)
            }
        }
    }

    @Transaction
    suspend fun addStepToGuideTransactional(
        guideId: Long,
        title: String,
        issueNumber: String,
        publisher: String,
        seriesName: String,
        coverUrl: String?,
        linkedComicId: Long?,
        nowMs: Long
    ): Long {
        val existingSteps = getStepsForGuideOnce(guideId)
        val nextSortOrder = (existingSteps.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val linkedComic = linkedComicId?.let { getComicById(it) }
        val status = linkedComic?.statusEnum()
        return insertStep(
            ReadingGuideStepEntity(
                guideId = guideId,
                sortOrder = nextSortOrder,
                linkedComicId = linkedComic?.id ?: linkedComicId,
                linkedDocumentUri = linkedComic?.linkedDocumentUri,
                title = title.trim().ifBlank { "Paso ${nextSortOrder + 1}" },
                issueNumber = issueNumber.trim(),
                publisher = publisher.trim(),
                seriesName = seriesName.trim(),
                coverUrl = linkedComic?.effectiveCoverUrl ?: coverUrl?.trim()?.takeIf { it.isNotEmpty() },
                releaseDate = linkedComic?.releaseDate.orEmpty(),
                isRead = status == CollectionStatus.LEIDO,
                isReading = status == CollectionStatus.LEYENDO,
                createdAt = nowMs,
                updatedAt = nowMs
            )
        )
    }

    @Transaction
    suspend fun deleteComicAndUnlinkSteps(comicId: Long) {
        deleteComicLinkByComicId(comicId)
        unlinkStepsForComic(comicId)
        deleteComicById(comicId)
    }

    @Transaction
    suspend fun linkLocalBooksToGuideInOrderTransactional(
        guideId: Long,
        drafts: List<LocalBookGuideStepDraft>,
        nowMs: Long
    ): LinkLocalBooksToGuideResult {
        val guide = getGuideById(guideId) ?: return LinkLocalBooksToGuideResult(
            guideId = guideId,
            guideName = "",
            addedCount = 0,
            alreadyInGuideCount = 0,
            alreadyInGuideTitles = emptyList()
        )
        val existingSteps = getStepsForGuideOnce(guideId)
        val existingDocUrisInGuide = existingSteps
            .mapNotNull { it.linkedDocumentUri?.takeIf { u -> u.isNotBlank() } }
            .toHashSet()
        val existingLinks = getAllComicLinksOnce()
        val existingLinkByDocUri = existingLinks.associateBy { it.documentUri }
        for (link in existingLinks) {
            if (link.guideId == guideId && link.documentUri.isNotBlank()) {
                existingDocUrisInGuide.add(link.documentUri)
            }
        }

        var nextSortOrder = (existingSteps.maxOfOrNull { it.sortOrder } ?: -1) + 1
        var addedCount = 0
        val alreadyTitles = mutableListOf<String>()

        for (draft in drafts) {
            if (draft.documentUri in existingDocUrisInGuide) {
                alreadyTitles.add(draft.title)
                continue
            }
            val prevLink = existingLinkByDocUri[draft.documentUri]
            val existingComic = prevLink?.collectionComicId?.let { getComicById(it) }
            val resolvedPublisher = existingComic?.publisher?.takeIf { it.isNotBlank() }
                ?: guide.publisher.trim()
            val resolvedSeries = existingComic?.seriesName?.takeIf { it.isNotBlank() }
                ?: draft.seriesName.ifBlank { guide.seriesName.ifBlank { guide.name } }
            val resolvedIssue = existingComic?.issueNumber?.takeIf { it.isNotBlank() }
                ?: draft.issueNumber

            val step = ReadingGuideStepEntity(
                guideId = guideId,
                sortOrder = nextSortOrder++,
                linkedComicId = existingComic?.id,
                linkedDocumentUri = draft.documentUri,
                linkedFileMissing = false,
                title = draft.title.trim().ifBlank { "Step $nextSortOrder" },
                issueNumber = resolvedIssue.trim(),
                publisher = resolvedPublisher,
                seriesName = resolvedSeries.trim(),
                coverUrl = existingComic?.effectiveCoverUrl,
                releaseDate = existingComic?.releaseDate.orEmpty(),
                isRead = draft.isRead || existingComic?.statusEnum() == CollectionStatus.LEIDO,
                isReading = draft.isReading || existingComic?.statusEnum() == CollectionStatus.LEYENDO,
                createdAt = nowMs,
                updatedAt = nowMs
            )
            val stepId = insertStep(step)
            existingDocUrisInGuide.add(draft.documentUri)

            val resolvedYear = existingComic?.startYear?.takeIf { it.isNotBlank() }
                ?: prevLink?.year.orEmpty()
            val resolvedNormTitle = com.example.data.archive.ComicMatchingUtils.normalize(resolvedSeries)
            saveComicLinkTransaction(
                documentUri = draft.documentUri,
                guideStepId = stepId,
                collectionComicId = existingComic?.id,
                guideId = guideId,
                source = existingComic?.source?.takeIf { it.isNotBlank() } ?: guide.source,
                externalSeriesId = existingComic?.externalSeriesId?.takeIf { it.isNotBlank() } ?: guide.externalSeriesId,
                externalIssueId = existingComic?.externalIssueId?.takeIf { it.isNotBlank() } ?: resolvedIssue,
                issueNumber = resolvedIssue,
                year = resolvedYear,
                normalizedTitle = resolvedNormTitle,
                nowMs = nowMs
            )
            addedCount++
        }

        if (addedCount > 0) {
            touchGuideUpdatedAt(guideId, nowMs)
        }
        return LinkLocalBooksToGuideResult(
            guideId = guideId,
            guideName = guide.name,
            addedCount = addedCount,
            alreadyInGuideCount = alreadyTitles.size,
            alreadyInGuideTitles = alreadyTitles
        )
    }

    @Transaction
    suspend fun renamePublisherTransactional(
        oldPublisher: String,
        isNoPublisher: Boolean,
        newPublisher: String,
        nowMs: Long
    ): Boolean {
        val cleanNew = newPublisher.trim()
        if (cleanNew.isEmpty()) return false
        val cleanOld = oldPublisher.trim()

        val allGuides = getAllGuidesOnce()
        val matchingGuides = allGuides.filter { guide ->
            if (isNoPublisher) guide.publisher.isBlank()
            else guide.publisher.trim().equals(cleanOld, ignoreCase = true)
        }
        if (matchingGuides.isEmpty()) return false

        val matchingGuideIds = matchingGuides.mapTo(HashSet()) { it.id }
        val affectedComicIds = HashSet<Long>()
        val stepMatchOld = if (isNoPublisher) "" else cleanOld

        for (guide in matchingGuides) {
            updateGuidePublisher(guide.id, cleanNew, nowMs)
            updateGuideStepsPublisherForGuide(
                guideId = guide.id,
                oldPublisher = stepMatchOld,
                newPublisher = cleanNew,
                nowMs = nowMs
            )
            val steps = getStepsForGuideOnce(guide.id)
            for (step in steps) {
                step.linkedComicId?.let { affectedComicIds.add(it) }
            }
        }

        val links = getAllComicLinksOnce()
        for (link in links) {
            if (link.guideId in matchingGuideIds) {
                link.collectionComicId?.let { affectedComicIds.add(it) }
            }
        }

        val allComics = getAllComicsOnce()
        for (comic in allComics) {
            val shouldUpdate = if (isNoPublisher) {
                comic.id in affectedComicIds && comic.publisher.isBlank()
            } else {
                comic.publisher.trim().equals(cleanOld, ignoreCase = true) ||
                    (comic.id in affectedComicIds && comic.publisher.isBlank())
            }
            if (shouldUpdate) {
                updateCollectionComicPublisher(comic.id, cleanNew, nowMs)
            }
        }
        return true
    }

    @Transaction
    suspend fun setRatingForComicTransactional(
        stepId: Long?,
        documentUri: String?,
        collectionComicId: Long?,
        fallbackTitle: String,
        fallbackSeriesName: String,
        fallbackIssueNumber: String,
        fallbackPublisher: String,
        fallbackCoverUrl: String?,
        fallbackCurrentPage: Int,
        fallbackPageCount: Int,
        fallbackIsRead: Boolean,
        fallbackIsReading: Boolean,
        rating: Int,
        nowMs: Long
    ): SetComicRatingResult {
        val clampedRating = rating.coerceIn(0, 5)
        val cleanDocUri = documentUri?.takeIf { it.isNotBlank() }

        // 1. Resolve existing reading_guide_steps row if linked in any way
        var targetStep: ReadingGuideStepEntity? = stepId?.let { getStepById(it) }
        val existingLink = cleanDocUri?.let { getComicLinkByDocumentUri(it) }
        if (targetStep == null && existingLink?.guideStepId != null) {
            targetStep = getStepById(existingLink.guideStepId)
        }
        if (targetStep == null && cleanDocUri != null) {
            targetStep = getStepByDocumentUri(cleanDocUri)
        }
        val resolvedColId = collectionComicId ?: existingLink?.collectionComicId
        if (targetStep == null && resolvedColId != null) {
            targetStep = getStepsByLinkedComicId(resolvedColId).firstOrNull()
        }

        if (targetStep != null) {
            updateStepRating(targetStep.id, clampedRating, nowMs)
            return SetComicRatingResult(
                guideId = targetStep.guideId,
                stepId = targetStep.id,
                rating = clampedRating
            )
        }

        // Unlinked comic cleared to 0: no need to create a guide/step
        if (clampedRating == 0) {
            return SetComicRatingResult(guideId = null, stepId = null, rating = 0)
        }

        // 2. No linked step yet -> find or create reading guide, insert step with rating, and link via comic_links
        val colComic = resolvedColId?.let { getComicById(it) }
        val resolvedTitle = colComic?.title?.trim()?.takeIf { it.isNotBlank() }
            ?: fallbackTitle.trim().ifBlank { "Comic" }
        val resolvedSeries = colComic?.seriesName?.trim()?.takeIf { it.isNotBlank() }
            ?: fallbackSeriesName.trim().ifBlank { resolvedTitle }
        val resolvedIssue = colComic?.issueNumber?.trim()?.takeIf { it.isNotBlank() }
            ?: fallbackIssueNumber.trim()
        val resolvedPublisher = colComic?.publisher?.trim()?.takeIf { it.isNotBlank() }
            ?: fallbackPublisher.trim()
        val resolvedCoverUrl = colComic?.effectiveCoverUrl?.takeIf { it.isNotBlank() }
            ?: fallbackCoverUrl?.takeIf { it.isNotBlank() }

        val guideName = resolvedSeries.ifBlank { resolvedTitle }
        val existingGuide = getAllGuidesOnce().firstOrNull { g ->
            g.name.trim().equals(guideName, ignoreCase = true)
        }
        val targetGuideId = existingGuide?.id ?: insertGuide(
            ReadingGuideEntity(
                name = guideName,
                publisher = resolvedPublisher,
                seriesName = guideName,
                source = colComic?.source.orEmpty(),
                externalSeriesId = colComic?.externalSeriesId.orEmpty(),
                createdAt = nowMs,
                updatedAt = nowMs
            )
        )

        val existingSteps = getStepsForGuideOnce(targetGuideId)
        val nextSortOrder = (existingSteps.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val isRead = fallbackIsRead || (colComic?.statusEnum() == CollectionStatus.LEIDO)
        val isReading = !isRead && (fallbackIsReading || (colComic?.statusEnum() == CollectionStatus.LEYENDO))

        val newStepId = insertStep(
            ReadingGuideStepEntity(
                guideId = targetGuideId,
                sortOrder = nextSortOrder,
                linkedComicId = colComic?.id ?: resolvedColId,
                linkedDocumentUri = cleanDocUri,
                linkedFileMissing = false,
                currentPage = fallbackCurrentPage.coerceAtLeast(0),
                pageCount = fallbackPageCount.coerceAtLeast(0),
                title = resolvedTitle,
                issueNumber = resolvedIssue,
                publisher = resolvedPublisher,
                seriesName = guideName,
                coverUrl = resolvedCoverUrl,
                releaseDate = colComic?.releaseDate.orEmpty(),
                isRead = isRead,
                isReading = isReading,
                finishedAt = if (isRead) nowMs else null,
                createdAt = nowMs,
                updatedAt = nowMs,
                rating = clampedRating
            )
        )
        touchGuideUpdatedAt(targetGuideId, nowMs)

        if (cleanDocUri != null) {
            saveComicLinkTransaction(
                documentUri = cleanDocUri,
                guideStepId = newStepId,
                collectionComicId = colComic?.id ?: resolvedColId,
                guideId = targetGuideId,
                source = colComic?.source?.takeIf { it.isNotBlank() } ?: existingLink?.source.orEmpty(),
                externalSeriesId = colComic?.externalSeriesId?.takeIf { it.isNotBlank() } ?: existingLink?.externalSeriesId.orEmpty(),
                externalIssueId = colComic?.externalIssueId?.takeIf { it.isNotBlank() } ?: existingLink?.externalIssueId.orEmpty(),
                issueNumber = resolvedIssue,
                year = colComic?.startYear?.takeIf { it.isNotBlank() } ?: existingLink?.year.orEmpty(),
                normalizedTitle = com.example.data.archive.ComicMatchingUtils.normalize(guideName),
                nowMs = nowMs
            )
        }

        return SetComicRatingResult(
            guideId = targetGuideId,
            stepId = newStepId,
            rating = clampedRating
        )
    }
}

data class SetComicRatingResult(
    val guideId: Long?,
    val stepId: Long?,
    val rating: Int
)

data class LocalBookIdentificationDraft(
    val documentUri: String,
    val title: String,
    val issueNumber: String,
    val issueSortOrder: Double,
    val publisher: String,
    val seriesName: String,
    val coverUrl: String?,
    val releaseDate: String,
    val source: String,
    val externalSeriesId: String,
    val externalIssueId: String,
    val description: String? = null,
    val startYear: String = "",
    val status: String = CollectionStatus.LO_QUIERO.name
)

data class LocalBookGuideStepDraft(
    val documentUri: String,
    val title: String,
    val seriesName: String,
    val issueNumber: String,
    val isRead: Boolean,
    val isReading: Boolean
)

data class LinkLocalBooksToGuideResult(
    val guideId: Long,
    val guideName: String,
    val addedCount: Int,
    val alreadyInGuideCount: Int,
    val alreadyInGuideTitles: List<String>
)

