package com.example.data.sync

import com.example.data.local.ReaderPreferences
import com.example.model.AppThemeMode
import com.example.model.ComicType
import com.example.model.LibraryViewMode
import com.example.model.PageTurnAnimation
import com.example.model.PanelSwipeAction
import com.example.model.ReadingMode
import org.json.JSONArray
import org.json.JSONObject

object SyncBackupSchema {
    const val CURRENT_VERSION = 1
    const val TYPE_FULL_BACKUP = "PANELFLOW_FULL_BACKUP"
    const val TYPE_SINGLE_COMIC = "PANELFLOW_SINGLE_COMIC"

    fun bookMatchKey(fileName: String, fileSizeBytes: Long): String {
        return "${fileName.trim().lowercase()}|$fileSizeBytes"
    }
}

data class BackupCustomPanelRecord(
    val pageIndex: Int,
    val panelsJson: String,
    val updatedAt: Long
)

data class BackupComicRecord(
    val fileName: String,
    val fileSizeBytes: Long,
    val title: String,
    val format: String,
    val pageCount: Int,
    val currentPage: Int,
    val currentPanelIndex: Int,
    val readingMode: String,
    val comicType: String,
    val lastReadAt: Long,
    val addedAt: Long,
    val manualSeriesName: String?,
    val seriesExcluded: Boolean,
    val scanPreset: String,
    val scanContrast: Float,
    val customPanels: List<BackupCustomPanelRecord>
) {
    val matchKey: String get() = SyncBackupSchema.bookMatchKey(fileName, fileSizeBytes)
}

data class BackupCollectionComicRecord(
    val exportId: Long,
    val title: String,
    val issueNumber: String,
    val issueSortOrder: Double,
    val publisher: String,
    val seriesName: String,
    val format: String,
    val status: String,
    val coverUrl: String?,
    val customCoverUrl: String?,
    val releaseDate: String,
    val source: String,
    val externalSeriesId: String,
    val externalIssueId: String,
    val description: String?,
    val startYear: String,
    val linkedFileName: String?,
    val linkedFileSizeBytes: Long?,
    val createdAt: Long,
    val updatedAt: Long
)

data class BackupGuideStepRecord(
    val sortOrder: Int,
    val linkedCollectionExportId: Long?,
    val linkedFileName: String?,
    val linkedFileSizeBytes: Long?,
    val linkedFileMissing: Boolean,
    val currentPage: Int,
    val pageCount: Int,
    val title: String,
    val issueNumber: String,
    val publisher: String,
    val seriesName: String,
    val coverUrl: String?,
    val releaseDate: String,
    val isRead: Boolean,
    val isReading: Boolean,
    val finishedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val rating: Int = 0
)

data class BackupGuideRecord(
    val exportId: Long,
    val name: String,
    val publisher: String,
    val seriesName: String,
    val source: String,
    val externalSeriesId: String,
    val createdAt: Long,
    val updatedAt: Long,
    val steps: List<BackupGuideStepRecord>
)

data class BackupComicLinkRecord(
    val fileName: String,
    val fileSizeBytes: Long,
    val guideExportId: Long?,
    val guideStepSortOrder: Int?,
    val collectionExportId: Long?,
    val source: String,
    val externalSeriesId: String,
    val externalIssueId: String,
    val issueNumber: String,
    val year: String,
    val normalizedTitle: String,
    val createdAt: Long,
    val updatedAt: Long
) {
    val matchKey: String get() = SyncBackupSchema.bookMatchKey(fileName, fileSizeBytes)
}

data class BackupReadingHistoryRecord(
    val fileName: String?,
    val fileSizeBytes: Long?,
    val title: String,
    val seriesName: String?,
    val totalPages: Int,
    val pagesRead: Int,
    val readingTimeMs: Long,
    val lastReadAt: Long,
    val finishedAt: Long?,
    val isFinished: Boolean,
    val updatedAt: Long
)

data class BackupDailyStatsRecord(
    val dayKey: String,
    val yearMonth: String,
    val pagesRead: Int,
    val readingTimeMs: Long
)

data class PanelFlowFullBackup(
    val schemaVersion: Int = SyncBackupSchema.CURRENT_VERSION,
    val backupTimestampMs: Long,
    val deviceName: String,
    val appVersion: String,
    val preferences: ReaderPreferences,
    val books: List<BackupComicRecord>,
    val collectionComics: List<BackupCollectionComicRecord>,
    val readingGuides: List<BackupGuideRecord>,
    val comicLinks: List<BackupComicLinkRecord>,
    val readingHistory: List<BackupReadingHistoryRecord>,
    val readingDailyStats: List<BackupDailyStatsRecord>
)

data class SingleComicSyncPayload(
    val schemaVersion: Int = SyncBackupSchema.CURRENT_VERSION,
    val sentAtMs: Long,
    val isDeltaOnly: Boolean,
    val fileName: String,
    val fileSizeBytes: Long,
    val format: String,
    val progressPercent: Int,
    val isFinished: Boolean,
    val book: BackupComicRecord,
    val collectionComic: BackupCollectionComicRecord?,
    val guide: BackupGuideRecord?,
    val targetStepSortOrder: Int?,
    val comicLink: BackupComicLinkRecord?,
    val readingHistory: BackupReadingHistoryRecord? = null,
    val countedPagesToday: List<Int> = emptyList(),
    val rating: Int = 0
)

object SyncBackupJsonCodec {

    fun encodeFullBackup(backup: PanelFlowFullBackup): String {
        val root = JSONObject()
        root.put("type", SyncBackupSchema.TYPE_FULL_BACKUP)
        root.put("schemaVersion", backup.schemaVersion)
        root.put("backupTimestampMs", backup.backupTimestampMs)
        root.put("deviceName", backup.deviceName)
        root.put("appVersion", backup.appVersion)
        root.put("preferences", encodePreferences(backup.preferences))
        root.put("books", JSONArray().apply {
            backup.books.forEach { put(encodeBook(it)) }
        })
        root.put("collectionComics", JSONArray().apply {
            backup.collectionComics.forEach { put(encodeCollectionComic(it)) }
        })
        root.put("readingGuides", JSONArray().apply {
            backup.readingGuides.forEach { put(encodeGuide(it)) }
        })
        root.put("comicLinks", JSONArray().apply {
            backup.comicLinks.forEach { put(encodeComicLink(it)) }
        })
        root.put("readingHistory", JSONArray().apply {
            backup.readingHistory.forEach { put(encodeReadingHistory(it)) }
        })
        root.put("readingDailyStats", JSONArray().apply {
            backup.readingDailyStats.forEach { put(encodeDailyStats(it)) }
        })
        return root.toString()
    }

    fun decodeFullBackup(rawJson: String): PanelFlowFullBackup {
        if (rawJson.isBlank()) throw IllegalArgumentException("Empty backup file")
        val root = JSONObject(rawJson)
        val type = root.optString("type", "")
        if (type != SyncBackupSchema.TYPE_FULL_BACKUP) {
            throw IllegalArgumentException("File is not a valid PanelFlow backup")
        }
        val schemaVersion = root.optInt("schemaVersion", -1)
        if (schemaVersion <= 0 || schemaVersion > SyncBackupSchema.CURRENT_VERSION) {
            throw IllegalArgumentException("Unsupported backup version ($schemaVersion)")
        }
        val timestamp = root.optLong("backupTimestampMs", 0L)
        if (timestamp <= 0L) {
            throw IllegalArgumentException("Invalid backup timestamp")
        }
        val prefsObj = root.optJSONObject("preferences")
            ?: throw IllegalArgumentException("Missing settings in backup")

        return PanelFlowFullBackup(
            schemaVersion = schemaVersion,
            backupTimestampMs = timestamp,
            deviceName = root.optString("deviceName", ""),
            appVersion = root.optString("appVersion", ""),
            preferences = decodePreferences(prefsObj),
            books = decodeArray(root.optJSONArray("books"), ::decodeBook),
            collectionComics = decodeArray(root.optJSONArray("collectionComics"), ::decodeCollectionComic),
            readingGuides = decodeArray(root.optJSONArray("readingGuides"), ::decodeGuide),
            comicLinks = decodeArray(root.optJSONArray("comicLinks"), ::decodeComicLink),
            readingHistory = decodeArray(root.optJSONArray("readingHistory"), ::decodeReadingHistory),
            readingDailyStats = decodeArray(root.optJSONArray("readingDailyStats"), ::decodeDailyStats)
        )
    }

    fun encodeSingleComic(payload: SingleComicSyncPayload): String {
        val root = JSONObject()
        root.put("type", SyncBackupSchema.TYPE_SINGLE_COMIC)
        root.put("schemaVersion", payload.schemaVersion)
        root.put("sentAtMs", payload.sentAtMs)
        root.put("isDeltaOnly", payload.isDeltaOnly)
        root.put("fileName", payload.fileName)
        root.put("fileSizeBytes", payload.fileSizeBytes)
        root.put("format", payload.format)
        root.put("progressPercent", payload.progressPercent)
        root.put("isFinished", payload.isFinished)
        root.put("book", encodeBook(payload.book))
        payload.collectionComic?.let { root.put("collectionComic", encodeCollectionComic(it)) }
        payload.guide?.let { root.put("guide", encodeGuide(it)) }
        payload.targetStepSortOrder?.let { root.put("targetStepSortOrder", it) }
        payload.comicLink?.let { root.put("comicLink", encodeComicLink(it)) }
        payload.readingHistory?.let { root.put("readingHistory", encodeReadingHistory(it)) }
        root.put("countedPagesToday", JSONArray().apply {
            payload.countedPagesToday.forEach { put(it) }
        })
        root.put("rating", payload.rating.coerceIn(0, 5))
        return root.toString()
    }

    fun decodeSingleComic(rawJson: String): SingleComicSyncPayload {
        if (rawJson.isBlank()) throw IllegalArgumentException("Empty comic info")
        val root = JSONObject(rawJson)
        if (root.optString("type", "") != SyncBackupSchema.TYPE_SINGLE_COMIC) {
            throw IllegalArgumentException("File is not a valid PanelFlow comic package")
        }
        val schemaVersion = root.optInt("schemaVersion", -1)
        if (schemaVersion <= 0 || schemaVersion > SyncBackupSchema.CURRENT_VERSION) {
            throw IllegalArgumentException("Unsupported package version ($schemaVersion)")
        }
        val fileName = root.optString("fileName", "").trim()
        val fileSizeBytes = root.optLong("fileSizeBytes", -1L)
        if (fileName.isEmpty() || fileSizeBytes < 0L) {
            throw IllegalArgumentException("Missing comic filename or file size")
        }
        val bookObj = root.optJSONObject("book")
            ?: throw IllegalArgumentException("Missing comic data")

        return SingleComicSyncPayload(
            schemaVersion = schemaVersion,
            sentAtMs = root.optLong("sentAtMs", System.currentTimeMillis()),
            isDeltaOnly = root.optBoolean("isDeltaOnly", false),
            fileName = fileName,
            fileSizeBytes = fileSizeBytes,
            format = root.optString("format", "CBZ"),
            progressPercent = root.optInt("progressPercent", 0).coerceIn(0, 100),
            isFinished = root.optBoolean("isFinished", false),
            book = decodeBook(bookObj),
            collectionComic = root.optJSONObject("collectionComic")?.let(::decodeCollectionComic),
            guide = root.optJSONObject("guide")?.let(::decodeGuide),
            targetStepSortOrder = if (root.has("targetStepSortOrder") && !root.isNull("targetStepSortOrder")) {
                root.optInt("targetStepSortOrder")
            } else {
                null
            },
            comicLink = root.optJSONObject("comicLink")?.let(::decodeComicLink),
            readingHistory = root.optJSONObject("readingHistory")?.let(::decodeReadingHistory),
            countedPagesToday = root.optJSONArray("countedPagesToday")?.let { arr ->
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        if (!arr.isNull(i)) add(arr.optInt(i))
                    }
                }
            } ?: emptyList(),
            rating = root.optInt("rating", 0).coerceIn(0, 5)
        )
    }

    internal fun encodePreferences(p: ReaderPreferences): JSONObject = JSONObject().apply {
        put("defaultReadingMode", p.defaultReadingMode.name)
        put("defaultComicType", p.defaultComicType.name)
        put("showPanelGuides", p.showPanelGuides)
        put("dimOutsidePanel", p.dimOutsidePanel)
        put("autoRotateWidePanels", p.autoRotateWidePanels)
        put("panelSwipeAction", p.panelSwipeAction.name)
        put("themeMode", p.themeMode.name)
        put("volumeKeysNavigate", p.volumeKeysNavigate)
        put("doubleTapZoomScale", p.doubleTapZoomScale.toDouble())
        put("pageTurnAnimation", p.pageTurnAnimation.name)
        put("panelTransitionAnimated", p.panelTransitionAnimated)
        put("eInkMode", p.eInkMode)
        put("keepScreenOn", p.keepScreenOn)
        put("libraryViewMode", p.libraryViewMode.name)
        put("autoUpdateEnabled", p.autoUpdateEnabled)
        put("autoUpdateWifiOnly", p.autoUpdateWifiOnly)
    }

    internal fun decodePreferences(obj: JSONObject): ReaderPreferences = ReaderPreferences(
        defaultReadingMode = runCatching { ReadingMode.valueOf(obj.optString("defaultReadingMode", "")) }
            .getOrDefault(ReadingMode.FULL_PAGE),
        defaultComicType = runCatching { ComicType.valueOf(obj.optString("defaultComicType", "")) }
            .getOrDefault(ComicType.COMIC),
        showPanelGuides = obj.optBoolean("showPanelGuides", true),
        dimOutsidePanel = obj.optBoolean("dimOutsidePanel", true),
        autoRotateWidePanels = obj.optBoolean("autoRotateWidePanels", false),
        panelSwipeAction = runCatching { PanelSwipeAction.valueOf(obj.optString("panelSwipeAction", "")) }
            .getOrDefault(PanelSwipeAction.CHANGE_PANEL),
        themeMode = runCatching { AppThemeMode.valueOf(obj.optString("themeMode", "")) }
            .getOrDefault(AppThemeMode.SYSTEM),
        volumeKeysNavigate = obj.optBoolean("volumeKeysNavigate", true),
        doubleTapZoomScale = obj.optDouble("doubleTapZoomScale", 2.5).toFloat(),
        pageTurnAnimation = runCatching { PageTurnAnimation.valueOf(obj.optString("pageTurnAnimation", "")) }
            .getOrDefault(PageTurnAnimation.CURVED_PAGE),
        panelTransitionAnimated = obj.optBoolean("panelTransitionAnimated", true),
        eInkMode = obj.optBoolean("eInkMode", false),
        keepScreenOn = obj.optBoolean("keepScreenOn", true),
        libraryViewMode = runCatching { LibraryViewMode.valueOf(obj.optString("libraryViewMode", "")) }
            .getOrDefault(LibraryViewMode.SERIES),
        autoUpdateEnabled = obj.optBoolean("autoUpdateEnabled", true),
        autoUpdateWifiOnly = obj.optBoolean("autoUpdateWifiOnly", false)
    )

    internal fun encodeBook(b: BackupComicRecord): JSONObject = JSONObject().apply {
        put("fileName", b.fileName)
        put("fileSizeBytes", b.fileSizeBytes)
        put("title", b.title)
        put("format", b.format)
        put("pageCount", b.pageCount)
        put("currentPage", b.currentPage)
        put("currentPanelIndex", b.currentPanelIndex)
        put("readingMode", b.readingMode)
        put("comicType", b.comicType)
        put("lastReadAt", b.lastReadAt)
        put("addedAt", b.addedAt)
        if (b.manualSeriesName != null) put("manualSeriesName", b.manualSeriesName)
        put("seriesExcluded", b.seriesExcluded)
        put("scanPreset", b.scanPreset)
        put("scanContrast", b.scanContrast.toDouble())
        put("customPanels", JSONArray().apply {
            b.customPanels.forEach { p ->
                put(JSONObject().apply {
                    put("pageIndex", p.pageIndex)
                    put("panelsJson", p.panelsJson)
                    put("updatedAt", p.updatedAt)
                })
            }
        })
    }

    internal fun decodeBook(obj: JSONObject): BackupComicRecord = BackupComicRecord(
        fileName = obj.optString("fileName", ""),
        fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
        title = obj.optString("title", ""),
        format = obj.optString("format", "CBZ"),
        pageCount = obj.optInt("pageCount", 0),
        currentPage = obj.optInt("currentPage", 0),
        currentPanelIndex = obj.optInt("currentPanelIndex", 0),
        readingMode = obj.optString("readingMode", ReadingMode.FULL_PAGE.name),
        comicType = obj.optString("comicType", ComicType.COMIC.name),
        lastReadAt = obj.optLong("lastReadAt", 0L),
        addedAt = obj.optLong("addedAt", 0L),
        manualSeriesName = obj.optStringOrNull("manualSeriesName"),
        seriesExcluded = obj.optBoolean("seriesExcluded", false),
        scanPreset = obj.optString("scanPreset", "ORIGINAL"),
        scanContrast = obj.optDouble("scanContrast", 1.0).toFloat(),
        customPanels = decodeArray(obj.optJSONArray("customPanels")) { p ->
            BackupCustomPanelRecord(
                pageIndex = p.optInt("pageIndex", 0),
                panelsJson = p.optString("panelsJson", "[]"),
                updatedAt = p.optLong("updatedAt", 0L)
            )
        }
    )

    internal fun encodeCollectionComic(c: BackupCollectionComicRecord): JSONObject = JSONObject().apply {
        put("exportId", c.exportId)
        put("title", c.title)
        put("issueNumber", c.issueNumber)
        put("issueSortOrder", c.issueSortOrder)
        put("publisher", c.publisher)
        put("seriesName", c.seriesName)
        put("format", c.format)
        put("status", c.status)
        if (c.coverUrl != null) put("coverUrl", c.coverUrl)
        if (c.customCoverUrl != null) put("customCoverUrl", c.customCoverUrl)
        put("releaseDate", c.releaseDate)
        put("source", c.source)
        put("externalSeriesId", c.externalSeriesId)
        put("externalIssueId", c.externalIssueId)
        if (c.description != null) put("description", c.description)
        put("startYear", c.startYear)
        if (c.linkedFileName != null) put("linkedFileName", c.linkedFileName)
        if (c.linkedFileSizeBytes != null) put("linkedFileSizeBytes", c.linkedFileSizeBytes)
        put("createdAt", c.createdAt)
        put("updatedAt", c.updatedAt)
    }

    internal fun decodeCollectionComic(obj: JSONObject): BackupCollectionComicRecord = BackupCollectionComicRecord(
        exportId = obj.optLong("exportId", 0L),
        title = obj.optString("title", ""),
        issueNumber = obj.optString("issueNumber", ""),
        issueSortOrder = obj.optDouble("issueSortOrder", 0.0),
        publisher = obj.optString("publisher", ""),
        seriesName = obj.optString("seriesName", ""),
        format = obj.optString("format", "DIGITAL"),
        status = obj.optString("status", "LO_QUIERO"),
        coverUrl = obj.optStringOrNull("coverUrl"),
        customCoverUrl = obj.optStringOrNull("customCoverUrl"),
        releaseDate = obj.optString("releaseDate", ""),
        source = obj.optString("source", ""),
        externalSeriesId = obj.optString("externalSeriesId", ""),
        externalIssueId = obj.optString("externalIssueId", ""),
        description = obj.optStringOrNull("description"),
        startYear = obj.optString("startYear", ""),
        linkedFileName = obj.optStringOrNull("linkedFileName"),
        linkedFileSizeBytes = obj.optLongOrNull("linkedFileSizeBytes"),
        createdAt = obj.optLong("createdAt", 0L),
        updatedAt = obj.optLong("updatedAt", 0L)
    )

    internal fun encodeGuide(g: BackupGuideRecord): JSONObject = JSONObject().apply {
        put("exportId", g.exportId)
        put("name", g.name)
        put("publisher", g.publisher)
        put("seriesName", g.seriesName)
        put("source", g.source)
        put("externalSeriesId", g.externalSeriesId)
        put("createdAt", g.createdAt)
        put("updatedAt", g.updatedAt)
        put("steps", JSONArray().apply {
            g.steps.forEach { s ->
                put(JSONObject().apply {
                    put("sortOrder", s.sortOrder)
                    if (s.linkedCollectionExportId != null) put("linkedCollectionExportId", s.linkedCollectionExportId)
                    if (s.linkedFileName != null) put("linkedFileName", s.linkedFileName)
                    if (s.linkedFileSizeBytes != null) put("linkedFileSizeBytes", s.linkedFileSizeBytes)
                    put("linkedFileMissing", s.linkedFileMissing)
                    put("currentPage", s.currentPage)
                    put("pageCount", s.pageCount)
                    put("title", s.title)
                    put("issueNumber", s.issueNumber)
                    put("publisher", s.publisher)
                    put("seriesName", s.seriesName)
                    if (s.coverUrl != null) put("coverUrl", s.coverUrl)
                    put("releaseDate", s.releaseDate)
                    put("isRead", s.isRead)
                    put("isReading", s.isReading)
                    if (s.finishedAt != null) put("finishedAt", s.finishedAt)
                    put("createdAt", s.createdAt)
                    put("updatedAt", s.updatedAt)
                    put("rating", s.rating.coerceIn(0, 5))
                })
            }
        })
    }

    internal fun decodeGuide(obj: JSONObject): BackupGuideRecord = BackupGuideRecord(
        exportId = obj.optLong("exportId", 0L),
        name = obj.optString("name", ""),
        publisher = obj.optString("publisher", ""),
        seriesName = obj.optString("seriesName", ""),
        source = obj.optString("source", ""),
        externalSeriesId = obj.optString("externalSeriesId", ""),
        createdAt = obj.optLong("createdAt", 0L),
        updatedAt = obj.optLong("updatedAt", 0L),
        steps = decodeArray(obj.optJSONArray("steps")) { s ->
            BackupGuideStepRecord(
                sortOrder = s.optInt("sortOrder", 0),
                linkedCollectionExportId = s.optLongOrNull("linkedCollectionExportId"),
                linkedFileName = s.optStringOrNull("linkedFileName"),
                linkedFileSizeBytes = s.optLongOrNull("linkedFileSizeBytes"),
                linkedFileMissing = s.optBoolean("linkedFileMissing", false),
                currentPage = s.optInt("currentPage", 0),
                pageCount = s.optInt("pageCount", 0),
                title = s.optString("title", ""),
                issueNumber = s.optString("issueNumber", ""),
                publisher = s.optString("publisher", ""),
                seriesName = s.optString("seriesName", ""),
                coverUrl = s.optStringOrNull("coverUrl"),
                releaseDate = s.optString("releaseDate", ""),
                isRead = s.optBoolean("isRead", false),
                isReading = s.optBoolean("isReading", false),
                finishedAt = s.optLongOrNull("finishedAt"),
                createdAt = s.optLong("createdAt", 0L),
                updatedAt = s.optLong("updatedAt", 0L),
                rating = s.optInt("rating", 0).coerceIn(0, 5)
            )
        }
    )

    internal fun encodeComicLink(l: BackupComicLinkRecord): JSONObject = JSONObject().apply {
        put("fileName", l.fileName)
        put("fileSizeBytes", l.fileSizeBytes)
        if (l.guideExportId != null) put("guideExportId", l.guideExportId)
        if (l.guideStepSortOrder != null) put("guideStepSortOrder", l.guideStepSortOrder)
        if (l.collectionExportId != null) put("collectionExportId", l.collectionExportId)
        put("source", l.source)
        put("externalSeriesId", l.externalSeriesId)
        put("externalIssueId", l.externalIssueId)
        put("issueNumber", l.issueNumber)
        put("year", l.year)
        put("normalizedTitle", l.normalizedTitle)
        put("createdAt", l.createdAt)
        put("updatedAt", l.updatedAt)
    }

    internal fun decodeComicLink(obj: JSONObject): BackupComicLinkRecord = BackupComicLinkRecord(
        fileName = obj.optString("fileName", ""),
        fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
        guideExportId = obj.optLongOrNull("guideExportId"),
        guideStepSortOrder = obj.optIntOrNull("guideStepSortOrder"),
        collectionExportId = obj.optLongOrNull("collectionExportId"),
        source = obj.optString("source", ""),
        externalSeriesId = obj.optString("externalSeriesId", ""),
        externalIssueId = obj.optString("externalIssueId", ""),
        issueNumber = obj.optString("issueNumber", ""),
        year = obj.optString("year", ""),
        normalizedTitle = obj.optString("normalizedTitle", ""),
        createdAt = obj.optLong("createdAt", 0L),
        updatedAt = obj.optLong("updatedAt", 0L)
    )

    internal fun encodeReadingHistory(h: BackupReadingHistoryRecord): JSONObject = JSONObject().apply {
        if (h.fileName != null) put("fileName", h.fileName)
        if (h.fileSizeBytes != null) put("fileSizeBytes", h.fileSizeBytes)
        put("title", h.title)
        if (h.seriesName != null) put("seriesName", h.seriesName)
        put("totalPages", h.totalPages)
        put("pagesRead", h.pagesRead)
        put("readingTimeMs", h.readingTimeMs)
        put("lastReadAt", h.lastReadAt)
        if (h.finishedAt != null) put("finishedAt", h.finishedAt)
        put("isFinished", h.isFinished)
        put("updatedAt", h.updatedAt)
    }

    internal fun decodeReadingHistory(obj: JSONObject): BackupReadingHistoryRecord = BackupReadingHistoryRecord(
        fileName = obj.optStringOrNull("fileName"),
        fileSizeBytes = obj.optLongOrNull("fileSizeBytes"),
        title = obj.optString("title", ""),
        seriesName = obj.optStringOrNull("seriesName"),
        totalPages = obj.optInt("totalPages", 0),
        pagesRead = obj.optInt("pagesRead", 0),
        readingTimeMs = obj.optLong("readingTimeMs", 0L),
        lastReadAt = obj.optLong("lastReadAt", 0L),
        finishedAt = obj.optLongOrNull("finishedAt"),
        isFinished = obj.optBoolean("isFinished", false),
        updatedAt = obj.optLong("updatedAt", 0L)
    )

    internal fun encodeDailyStats(d: BackupDailyStatsRecord): JSONObject = JSONObject().apply {
        put("dayKey", d.dayKey)
        put("yearMonth", d.yearMonth)
        put("pagesRead", d.pagesRead)
        put("readingTimeMs", d.readingTimeMs)
    }

    internal fun decodeDailyStats(obj: JSONObject): BackupDailyStatsRecord = BackupDailyStatsRecord(
        dayKey = obj.optString("dayKey", ""),
        yearMonth = obj.optString("yearMonth", ""),
        pagesRead = obj.optInt("pagesRead", 0),
        readingTimeMs = obj.optLong("readingTimeMs", 0L)
    )

    private inline fun <T> decodeArray(array: JSONArray?, mapper: (JSONObject) -> T): List<T> {
        if (array == null) return emptyList()
        return buildList(array.length()) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                add(mapper(obj))
            }
        }
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key, "").takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun JSONObject.optLongOrNull(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return optLong(key)
    }

    private fun JSONObject.optIntOrNull(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return optInt(key)
    }
}
