package com.example.data.archive

import org.apache.commons.compress.utils.BoundedSeekableByteChannelInputStream
import org.apache.commons.compress.utils.IOUtils
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.zip.CRC32

data class Rar5Entry(
    val name: String,
    val unpackedSize: Long,
    val dataOffset: Long,
    val dataSize: Long,
    val compressionMethod: Int,
    val isSolid: Boolean,
    val isEncrypted: Boolean
)

class Rar5Archive internal constructor(
    val entries: List<Rar5Entry>,
    private val entriesByName: Map<String, Rar5Entry>,
    private val channel: FileChannel,
    private val raf: RandomAccessFile
) : Closeable {

    val isEncrypted: Boolean
        get() = entries.any { it.isEncrypted }

    fun findEntry(name: String): Rar5Entry? = entriesByName[name]

    fun extractEntryBytes(entry: Rar5Entry): ByteArray {
        if (entry.isEncrypted) {
            throw UnsupportedArchiveException("Password-protected CBR archives are not supported.")
        }
        if (entry.compressionMethod != 0) {
            throw UnsupportedArchiveException(
                "This RAR5 CBR uses compressed entries (method ${entry.compressionMethod}), which aren't supported in pure Java/Kotlin yet. Please re-save it without compression (Store) or convert it to CBZ."
            )
        }
        if (entry.dataSize <= 0L || entry.dataSize > MAX_IMAGE_ENTRY_BYTES) {
            throw UnsupportedArchiveException("Invalid or oversized RAR5 image entry: ${entry.name}")
        }
        val fileSize = channel.size()
        if (entry.dataOffset < Rar5ArchiveReader.SIGNATURE_BYTES.size.toLong() ||
            entry.dataOffset + entry.dataSize > fileSize
        ) {
            throw UnsupportedArchiveException("Corrupt or truncated RAR5 entry: ${entry.name}")
        }

        return BoundedSeekableByteChannelInputStream(entry.dataOffset, entry.dataSize, channel).use { bounded ->
            IOUtils.toByteArray(bounded)
        }
    }

    override fun close() {
        IOUtils.closeQuietly(channel)
        IOUtils.closeQuietly(raf)
    }

    companion object {
        private const val MAX_IMAGE_ENTRY_BYTES = 64L * 1024L * 1024L
    }
}

object Rar5ArchiveReader {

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

    private const val BLOCK_TYPE_MAIN = 1L
    private const val BLOCK_TYPE_FILE = 2L
    private const val BLOCK_TYPE_SERVICE = 3L
    private const val BLOCK_TYPE_ENCRYPTION = 4L
    private const val BLOCK_TYPE_END = 5L

    private const val HEADER_FLAG_EXTRA_AREA = 0x0001L
    private const val HEADER_FLAG_DATA_AREA = 0x0002L

    private const val FILE_FLAG_DIRECTORY = 0x0001L
    private const val FILE_FLAG_UNIX_TIME = 0x0002L
    private const val FILE_FLAG_CRC32 = 0x0004L

    private const val FILE_EXTRA_ENCRYPTION = 0x01L
    private const val MAX_HEADER_SIZE_BYTES = 16L * 1024L * 1024L

    private val RAR5_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")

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
        if (normalized.contains("__MACOSX/") || normalized.startsWith(".")) return false
        val leaf = normalized.substringAfterLast('/')
        if (leaf.startsWith(".") || leaf.equals("Thumbs.db", ignoreCase = true)) return false
        val ext = leaf.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in RAR5_IMAGE_EXTENSIONS
    }

    fun open(file: File): Rar5Archive {
        val raf = RandomAccessFile(file, "r")
        val channel = raf.channel
        try {
            val fileSize = channel.size()
            if (fileSize < SIGNATURE_BYTES.size) {
                throw UnsupportedArchiveException("Invalid or truncated RAR5 CBR archive.")
            }

            val sig = ByteArray(SIGNATURE_BYTES.size)
            readChannelFully(channel, 0L, sig)
            if (!isRar5Signature(sig, sig.size)) {
                throw UnsupportedArchiveException("Archive does not have a valid RAR5 signature.")
            }

            val entries = mutableListOf<Rar5Entry>()
            val entriesByName = LinkedHashMap<String, Rar5Entry>()
            var blockPos = SIGNATURE_BYTES.size.toLong()

            while (blockPos + 4L < fileSize) {
                val crcBytes = ByteArray(4)
                readChannelFully(channel, blockPos, crcBytes)
                val expectedCrc = (crcBytes[0].toLong() and 0xFFL) or
                    ((crcBytes[1].toLong() and 0xFFL) shl 8) or
                    ((crcBytes[2].toLong() and 0xFFL) shl 16) or
                    ((crcBytes[3].toLong() and 0xFFL) shl 24)

                var cursorPos = blockPos + 4L
                val (headerSize, headerSizeRawBytes) = readChannelVint(channel, cursorPos, fileSize)
                cursorPos += headerSizeRawBytes.size

                if (headerSize <= 0L || headerSize > MAX_HEADER_SIZE_BYTES || cursorPos + headerSize > fileSize) {
                    throw UnsupportedArchiveException("Corrupt or truncated RAR5 block header.")
                }

                val headerBody = ByteArray(headerSize.toInt())
                readChannelFully(channel, cursorPos, headerBody)

                val crc32 = CRC32().apply {
                    update(headerSizeRawBytes, 0, headerSizeRawBytes.size)
                    update(headerBody, 0, headerBody.size)
                }
                if ((crc32.value and 0xFFFFFFFFL) != expectedCrc) {
                    throw UnsupportedArchiveException("Corrupt RAR5 archive (header CRC mismatch).")
                }

                val headerEnd = cursorPos + headerSize
                val cursor = HeaderCursor(headerBody)
                val headerType = cursor.readVint()
                val headerFlags = cursor.readVint()
                val extraSize = if ((headerFlags and HEADER_FLAG_EXTRA_AREA) != 0L) cursor.readVint() else 0L
                val dataSize = if ((headerFlags and HEADER_FLAG_DATA_AREA) != 0L) cursor.readVint() else 0L

                if (extraSize < 0L || dataSize < 0L || extraSize > headerSize) {
                    throw UnsupportedArchiveException("Invalid RAR5 block sizes.")
                }

                val dataOffset = headerEnd
                val nextBlockOffset = dataOffset + dataSize
                if (nextBlockOffset < blockPos || nextBlockOffset > fileSize) {
                    throw UnsupportedArchiveException("Corrupt or truncated RAR5 archive data block.")
                }

                when (headerType) {
                    BLOCK_TYPE_ENCRYPTION -> {
                        throw UnsupportedArchiveException("Password-protected CBR archives are not supported.")
                    }

                    BLOCK_TYPE_MAIN -> {
                        // Archive flags vint; no per-file extraction needed here
                        if (cursor.remaining() > 0) {
                            cursor.readVint()
                        }
                    }

                    BLOCK_TYPE_FILE -> {
                        val fileFlags = cursor.readVint()
                        val isDirectory = (fileFlags and FILE_FLAG_DIRECTORY) != 0L
                        val hasTime = (fileFlags and FILE_FLAG_UNIX_TIME) != 0L
                        val hasDataCrc = (fileFlags and FILE_FLAG_CRC32) != 0L

                        val unpackedSize = cursor.readVint()
                        cursor.readVint() // attributes
                        if (hasTime) cursor.skip(4)
                        if (hasDataCrc) cursor.skip(4)

                        val compInfo = cursor.readVint()
                        val isSolid = (compInfo and 0x40L) != 0L
                        val compressionMethod = ((compInfo ushr 7) and 0x07L).toInt()
                        cursor.readVint() // hostOs

                        val nameLen = cursor.readVint().toInt()
                        if (nameLen < 0 || nameLen > cursor.remaining()) {
                            throw UnsupportedArchiveException("Corrupt RAR5 file header name.")
                        }
                        val name = cursor.readUtf8(nameLen)

                        var isEncrypted = false
                        if (extraSize > 0L) {
                            val extraStart = headerBody.size - extraSize.toInt()
                            if (extraStart >= cursor.position && extraStart <= headerBody.size) {
                                cursor.position = extraStart
                                while (cursor.remaining() > 0) {
                                    val recSize = cursor.readVint().toInt()
                                    if (recSize <= 0 || recSize > cursor.remaining()) break
                                    val recEnd = cursor.position + recSize
                                    val recType = cursor.readVint()
                                    if (recType == FILE_EXTRA_ENCRYPTION) {
                                        isEncrypted = true
                                    }
                                    cursor.position = recEnd
                                }
                            }
                        }

                        if (isEncrypted) {
                            throw UnsupportedArchiveException("Password-protected CBR archives are not supported.")
                        }

                        if (!isDirectory && isSupportedRar5ImageEntry(name)) {
                            val entry = Rar5Entry(
                                name = name,
                                unpackedSize = unpackedSize,
                                dataOffset = dataOffset,
                                dataSize = dataSize,
                                compressionMethod = compressionMethod,
                                isSolid = isSolid,
                                isEncrypted = false
                            )
                            entries.add(entry)
                            entriesByName[name] = entry
                        }
                    }

                    BLOCK_TYPE_SERVICE -> Unit

                    BLOCK_TYPE_END -> {
                        break
                    }
                }

                if (nextBlockOffset <= blockPos) {
                    throw UnsupportedArchiveException("Invalid RAR5 block offset progression.")
                }
                blockPos = nextBlockOffset
            }

            return Rar5Archive(
                entries = entries,
                entriesByName = entriesByName,
                channel = channel,
                raf = raf
            )
        } catch (t: Throwable) {
            IOUtils.closeQuietly(channel)
            IOUtils.closeQuietly(raf)
            if (t is UnsupportedArchiveException) throw t
            throw UnsupportedArchiveException(
                "Could not open RAR5 CBR archive (${t.localizedMessage ?: "corrupt or unsupported format"}).",
                t
            )
        }
    }

    private fun readChannelFully(channel: FileChannel, offset: Long, dst: ByteArray) {
        val buffer = ByteBuffer.wrap(dst)
        var pos = offset
        while (buffer.hasRemaining()) {
            val n = channel.read(buffer, pos)
            if (n < 0) throw EOFException("Unexpected end of RAR5 archive")
            pos += n
        }
    }

    private fun readChannelVint(
        channel: FileChannel,
        startOffset: Long,
        fileSize: Long
    ): Pair<Long, ByteArray> {
        var result = 0L
        var shift = 0
        val raw = ByteArray(10)
        val oneByte = ByteBuffer.allocate(1)
        for (i in 0 until 10) {
            if (startOffset + i >= fileSize) {
                throw EOFException("Unexpected EOF reading RAR5 vint")
            }
            oneByte.clear()
            val n = channel.read(oneByte, startOffset + i)
            if (n != 1) throw EOFException("Unexpected EOF reading RAR5 vint")
            val b = oneByte.get(0)
            raw[i] = b
            val unsigned = b.toInt() and 0xFF
            result = result or ((unsigned.toLong() and 0x7FL) shl shift)
            if ((unsigned and 0x80) == 0) {
                return result to raw.copyOf(i + 1)
            }
            shift += 7
        }
        throw IOException("RAR5 vint exceeded 10 bytes")
    }

    private class HeaderCursor(private val data: ByteArray) {
        var position: Int = 0

        fun remaining(): Int = data.size - position

        fun readVint(): Long {
            var result = 0L
            var shift = 0
            for (i in 0 until 10) {
                if (position >= data.size) {
                    throw EOFException("Unexpected end of RAR5 header")
                }
                val unsigned = data[position++].toInt() and 0xFF
                result = result or ((unsigned.toLong() and 0x7FL) shl shift)
                if ((unsigned and 0x80) == 0) {
                    return result
                }
                shift += 7
            }
            throw IOException("RAR5 header vint exceeded 10 bytes")
        }

        fun skip(count: Int) {
            if (count < 0 || position + count > data.size) {
                throw EOFException("Unexpected end of RAR5 header skipping $count bytes")
            }
            position += count
        }

        fun readUtf8(length: Int): String {
            if (length < 0 || position + length > data.size) {
                throw EOFException("Unexpected end of RAR5 header reading string")
            }
            val str = String(data, position, length, Charsets.UTF_8)
            position += length
            return str
        }
    }
}
