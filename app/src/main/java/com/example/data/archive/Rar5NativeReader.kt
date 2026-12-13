package com.example.data.archive

import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.util.Locale

class Rar5NativeException(
    val code: Int,
    message: String
) : Exception(message)

class Rar5NativeEntry(
    val nameBytes: ByteArray,
    val unpackedSize: Long,
    val rawIndex: Int
) {
    val name: String = String(nameBytes, Charsets.UTF_8)
}

class Rar5NativeSession internal constructor(
    private var nativeHandle: Long,
    val entries: List<Rar5NativeEntry>
) : Closeable {

    private val entriesByName: Map<String, Rar5NativeEntry> = entries.associateBy { it.name }
    private val sessionLock = Any()
    @Volatile
    private var closed = false

    fun findEntry(name: String): Rar5NativeEntry? = entriesByName[name]

    fun extractEntryBytes(entry: Rar5NativeEntry): ByteArray {
        synchronized(sessionLock) {
            check(!closed && nativeHandle != 0L) { "RAR5 native session is already closed." }
            return try {
                Rar5NativeReader.extractEntry(nativeHandle, entry.nameBytes, entry.rawIndex)
            } catch (e: Rar5NativeException) {
                throw mapNativeException(e)
            }
        }
    }

    override fun close() {
        val handle = synchronized(sessionLock) {
            if (closed) return
            closed = true
            val h = nativeHandle
            nativeHandle = 0L
            h
        }
        if (handle != 0L) {
            Rar5NativeReader.closeSession(handle)
        }
    }

    protected fun finalize() {
        close()
    }

    companion object {
        const val STATUS_ENCRYPTED = -2

        internal fun mapNativeException(e: Rar5NativeException): UnsupportedArchiveException {
            val msg = e.message.orEmpty()
            return if (e.code == STATUS_ENCRYPTED ||
                msg.contains("encrypt", ignoreCase = true) ||
                msg.contains("password", ignoreCase = true)
            ) {
                UnsupportedArchiveException("Password-protected CBR archives are not supported.", e)
            } else {
                UnsupportedArchiveException(
                    msg.ifBlank { "Could not read RAR5 CBR archive." },
                    e
                )
            }
        }
    }
}

internal object Rar5NativeReader {

    val SIGNATURE_BYTES = byteArrayOf(
        0x52.toByte(),
        0x61.toByte(),
        0x72.toByte(),
        0x21.toByte(),
        0x1A.toByte(),
        0x07.toByte(),
        0x01.toByte(),
        0x00.toByte()
    )

    private val RAR5_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")

    private val nativeLoadError: Throwable? = runCatching {
        System.loadLibrary("panelflow_rar5")
    }.exceptionOrNull()

    fun isNativeLibraryLoaded(): Boolean = nativeLoadError == null

    fun isRar5Signature(header: ByteArray, read: Int = header.size): Boolean {
        if (read < SIGNATURE_BYTES.size) return false
        for (i in SIGNATURE_BYTES.indices) {
            if (header[i] != SIGNATURE_BYTES[i]) return false
        }
        return true
    }

    fun isRar5File(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < SIGNATURE_BYTES.size) return false
        return runCatching {
            val header = ByteArray(SIGNATURE_BYTES.size)
            val read = FileInputStream(file).use { it.read(header) }
            isRar5Signature(header, read)
        }.getOrDefault(false)
    }

    fun isSupportedRar5ImageEntry(rawName: String): Boolean {
        val normalized = rawName.replace('\\', '/').removePrefix("./")
        if (normalized.isEmpty() || normalized.endsWith("/")) return false
        if (normalized.contains("__MACOSX/") || normalized.startsWith(".")) return false
        val leaf = normalized.substringAfterLast('/')
        if (leaf.isEmpty() || leaf.startsWith(".") || leaf.equals("Thumbs.db", ignoreCase = true)) return false
        val ext = leaf.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in RAR5_IMAGE_EXTENSIONS
    }

    fun open(file: File): Rar5NativeSession {
        if (!file.exists() || !file.isFile || file.length() < SIGNATURE_BYTES.size) {
            throw UnsupportedArchiveException("Invalid or truncated RAR5 CBR archive.")
        }
        if (nativeLoadError != null) {
            throw UnsupportedArchiveException(
                "Native RAR5 library failed to load on this device.",
                nativeLoadError
            )
        }
        val collected = ArrayList<Rar5NativeEntry>()
        val handle = try {
            nativeOpenSession(file.absolutePath.toByteArray(Charsets.UTF_8), collected)
        } catch (e: Rar5NativeException) {
            throw Rar5NativeSession.mapNativeException(e)
        } catch (e: UnsatisfiedLinkError) {
            throw UnsupportedArchiveException("Native RAR5 decoder is unavailable on this architecture.", e)
        }
        if (handle == 0L) {
            throw UnsupportedArchiveException("Could not open RAR5 CBR archive.")
        }
        return Rar5NativeSession(handle, collected)
    }

    internal fun extractEntry(handle: Long, entryNameBytes: ByteArray, rawIndex: Int): ByteArray {
        return nativeExtractEntry(handle, entryNameBytes, rawIndex)
    }

    internal fun closeSession(handle: Long) {
        runCatching { nativeCloseSession(handle) }
    }

    private external fun nativeOpenSession(filePathUtf8: ByteArray, outEntries: MutableList<Rar5NativeEntry>): Long

    private external fun nativeExtractEntry(handle: Long, targetEntryNameUtf8: ByteArray, targetRawIndex: Int): ByteArray

    private external fun nativeCloseSession(handle: Long)
}
