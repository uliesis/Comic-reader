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
    val externalIssueId: String
)

data class ImportBatchResult(
    val importedCount: Int,
    val skippedExistingCount: Int,
    val createdGuideId: Long?
)

@Dao
interface CollectionDao {

    @Query("SELECT * FROM collection_comics ORDER BY publisher COLLATE NOCASE ASC, seriesName COLLATE NOCASE ASC, issueSortOrder ASC, issueNumber ASC, id ASC")
    fun observeAllComics(): Flow<List<CollectionComicEntity>>

    @Query("SELECT * FROM collection_comics")
    suspend fun getAllComicsOnce(): List<CollectionComicEntity>

    @Query("SELECT * FROM collection_comics WHERE id = :id LIMIT 1")
    suspend fun getComicById(id: Long): CollectionComicEntity?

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

    @Query("SELECT * FROM reading_guides ORDER BY publisher COLLATE NOCASE ASC, name COLLATE NOCASE ASC, id ASC")
    fun observeAllGuides(): Flow<List<ReadingGuideEntity>>

    @Query("SELECT * FROM reading_guides WHERE id = :guideId LIMIT 1")
    suspend fun getGuideById(guideId: Long): ReadingGuideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGuide(guide: ReadingGuideEntity): Long

    @Query("DELETE FROM reading_guides WHERE id = :guideId")
    suspend fun deleteGuideById(guideId: Long)

    @Query("SELECT * FROM reading_guide_steps ORDER BY guideId ASC, sortOrder ASC, id ASC")
    fun observeAllGuideSteps(): Flow<List<ReadingGuideStepEntity>>

    @Query("SELECT * FROM reading_guide_steps WHERE guideId = :guideId ORDER BY sortOrder ASC, id ASC")
    suspend fun getStepsForGuideOnce(guideId: Long): List<ReadingGuideStepEntity>

    @Query("SELECT * FROM reading_guide_steps WHERE id = :stepId LIMIT 1")
    suspend fun getStepById(stepId: Long): ReadingGuideStepEntity?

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

    @Query("UPDATE reading_guide_steps SET isRead = :isRead, isReading = :isReading, updatedAt = :updatedAt WHERE id = :stepId")
    suspend fun updateStepReadState(stepId: Long, isRead: Boolean, isReading: Boolean, updatedAt: Long)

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

    @Transaction
    suspend fun importIssuesTransactional(
        drafts: List<ImportableComicDraft>,
        createGuide: Boolean,
        guideName: String,
        guidePublisher: String,
        guideSeriesName: String,
        guideSource: String,
        guideExternalSeriesId: String,
        nowMs: Long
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
        val guideStepsDrafts = ArrayList<Pair<CollectionComicEntity, ImportableComicDraft>>(drafts.size)

        for (draft in drafts) {
            val extKey = if (draft.source.isNotBlank() && draft.externalSeriesId.isNotBlank() && draft.externalIssueId.isNotBlank()) {
                "${draft.source}|${draft.externalSeriesId}|${draft.externalIssueId}"
            } else {
                null
            }
            val nameNumKey = "${draft.seriesName.trim().lowercase()}|${IssueNumberUtils.normalizeIssueNumber(draft.issueNumber).lowercase()}"

            val matchedExisting = (extKey?.let { existingByExternal[it] }) ?: existingByNameIssue[nameNumKey]
            val resolvedComic = if (matchedExisting != null) {
                skippedExisting++
                matchedExisting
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
        if (createGuide && guideStepsDrafts.isNotEmpty()) {
            val guideId = insertGuide(
                ReadingGuideEntity(
                    name = guideName.ifBlank { guideSeriesName.ifBlank { "Guía de lectura" } },
                    publisher = guidePublisher,
                    seriesName = guideSeriesName,
                    source = guideSource,
                    externalSeriesId = guideExternalSeriesId,
                    createdAt = nowMs,
                    updatedAt = nowMs
                )
            )
            createdGuideId = guideId
            val steps = guideStepsDrafts.mapIndexed { idx, (comic, draft) ->
                val st = comic.statusEnum()
                ReadingGuideStepEntity(
                    guideId = guideId,
                    sortOrder = idx,
                    linkedComicId = comic.id,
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
            }
            insertSteps(steps)
        }

        return ImportBatchResult(
            importedCount = importedCount,
            skippedExistingCount = skippedExisting,
            createdGuideId = createdGuideId
        )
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
        val cleanTitle = title.trim().ifBlank { "Cómic" }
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
                createdAt = nowMs,
                updatedAt = nowMs
            )
            comicId = insertComic(newComic)
            linkStepToComic(stepId, comicId, nowMs)
        }

        val nextIsReading = if (markAsRead) false else step.isReading
        updateStepReadState(
            stepId = stepId,
            isRead = markAsRead,
            isReading = nextIsReading,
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
        unlinkStepsForComic(comicId)
        deleteComicById(comicId)
    }
}
