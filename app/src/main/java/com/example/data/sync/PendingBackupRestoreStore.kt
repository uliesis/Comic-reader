package com.example.data.sync

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PendingComicRestoreLink(
    val guideId: Long?,
    val guideStepId: Long?,
    val collectionComicId: Long?,
    val source: String,
    val externalSeriesId: String,
    val externalIssueId: String,
    val issueNumber: String,
    val year: String,
    val normalizedTitle: String
)

data class PendingComicRestoreEntry(
    val book: BackupComicRecord,
    val link: PendingComicRestoreLink?
) {
    val matchKey: String get() = book.matchKey
}

/**
 * Persists unmatched comic metadata from an imported full backup so that when the user later
 * re-links folders on the receiving phone, files are automatically matched by (fileName, fileSizeBytes)
 * — never by SAF document path — and their reading progress, settings, custom panels, and guide links
 * are restored seamlessly.
 */
class PendingBackupRestoreStore(context: Context) {

    private val syncDir = File(context.applicationContext.filesDir, "nearby_sync").apply { mkdirs() }
    private val pendingFile = File(syncDir, "pending_backup_restore.json")
    private val lock = Any()

    fun loadAll(): Map<String, PendingComicRestoreEntry> = synchronized(lock) {
        if (!pendingFile.exists()) return emptyMap()
        return runCatching {
            val root = JSONObject(pendingFile.readText(Charsets.UTF_8))
            val arr = root.optJSONArray("entries") ?: return emptyMap()
            val map = LinkedHashMap<String, PendingComicRestoreEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val bookObj = obj.optJSONObject("book") ?: continue
                val book = SyncBackupJsonCodec.decodeBook(bookObj)
                val linkObj = obj.optJSONObject("link")
                val link = linkObj?.let {
                    PendingComicRestoreLink(
                        guideId = if (it.has("guideId") && !it.isNull("guideId")) it.optLong("guideId") else null,
                        guideStepId = if (it.has("guideStepId") && !it.isNull("guideStepId")) it.optLong("guideStepId") else null,
                        collectionComicId = if (it.has("collectionComicId") && !it.isNull("collectionComicId")) it.optLong("collectionComicId") else null,
                        source = it.optString("source", ""),
                        externalSeriesId = it.optString("externalSeriesId", ""),
                        externalIssueId = it.optString("externalIssueId", ""),
                        issueNumber = it.optString("issueNumber", ""),
                        year = it.optString("year", ""),
                        normalizedTitle = it.optString("normalizedTitle", "")
                    )
                }
                val entry = PendingComicRestoreEntry(book = book, link = link)
                map[entry.matchKey] = entry
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun upsertAll(newEntries: List<PendingComicRestoreEntry>) = synchronized(lock) {
        if (newEntries.isEmpty()) return
        val current = LinkedHashMap(loadAll())
        for (incoming in newEntries) {
            val existing = current[incoming.matchKey]
            if (existing == null || incoming.book.lastReadAt >= existing.book.lastReadAt) {
                current[incoming.matchKey] = incoming.copy(
                    link = incoming.link ?: existing?.link
                )
            } else if (existing.link == null && incoming.link != null) {
                current[incoming.matchKey] = existing.copy(link = incoming.link)
            }
        }
        writeMapLocked(current)
    }

    fun removeKeys(keys: Collection<String>) = synchronized(lock) {
        if (keys.isEmpty() || !pendingFile.exists()) return
        val current = LinkedHashMap(loadAll())
        var changed = false
        for (k in keys) {
            if (current.remove(k) != null) changed = true
        }
        if (changed) {
            if (current.isEmpty()) {
                runCatching { pendingFile.delete() }
            } else {
                writeMapLocked(current)
            }
        }
    }

    fun clear() = synchronized(lock) {
        runCatching { pendingFile.delete() }
    }

    private fun writeMapLocked(map: Map<String, PendingComicRestoreEntry>) {
        val arr = JSONArray()
        for (entry in map.values) {
            val obj = JSONObject()
            obj.put("book", SyncBackupJsonCodec.encodeBook(entry.book))
            entry.link?.let { l ->
                obj.put("link", JSONObject().apply {
                    if (l.guideId != null) put("guideId", l.guideId)
                    if (l.guideStepId != null) put("guideStepId", l.guideStepId)
                    if (l.collectionComicId != null) put("collectionComicId", l.collectionComicId)
                    put("source", l.source)
                    put("externalSeriesId", l.externalSeriesId)
                    put("externalIssueId", l.externalIssueId)
                    put("issueNumber", l.issueNumber)
                    put("year", l.year)
                    put("normalizedTitle", l.normalizedTitle)
                })
            }
            arr.put(obj)
        }
        val root = JSONObject().put("entries", arr)
        syncDir.mkdirs()
        val tmp = File(syncDir, "pending_backup_restore.json.tmp")
        tmp.writeText(root.toString(), Charsets.UTF_8)
        tmp.renameTo(pendingFile)
    }
}
