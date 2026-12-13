package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.data.archive.ComicArchiveReader
import com.example.data.archive.Rar5ArchiveReader
import com.example.data.archive.UnsupportedArchiveException
import com.example.model.ArchiveFormat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Rar5ReaderTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun rar5Signature_distinguishesRar5FromRar4AndZip() {
        val rar5File = File(context.cacheDir, "sig_rar5.cbr")
        buildRar5File(
            rar5File,
            listOf(Rar5SpecEntry("01.jpg", makePngBytes(Color.RED)))
        )
        assertTrue(Rar5ArchiveReader.isRar5File(rar5File))

        val rar4Fake = File(context.cacheDir, "sig_rar4.cbr").apply {
            writeBytes(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00, 0x01))
        }
        assertFalse(Rar5ArchiveReader.isRar5File(rar4Fake))

        val zipFile = File(context.cacheDir, "sig_zip.cbz")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("01.png"))
            zos.write(makePngBytes(Color.BLUE))
            zos.closeEntry()
        }
        assertFalse(Rar5ArchiveReader.isRar5File(zipFile))
    }

    @Test
    fun rar5Cbr_opensNaturallyOrderedImages_extractsCoverAndTurnsPagesLazily() = runBlocking {
        val webpCoverBytes = makeWebpBytes(Color.GREEN, width = 800, height = 1200)
        val pngPageBytes = makePngBytes(Color.BLUE, width = 600, height = 900)
        val jpgPageBytes = makeJpgBytes(Color.RED, width = 600, height = 900)
        val gifPageBytes = VALID_1X1_GIF_BYTES

        val rar5Cbr = File(context.cacheDir, "test_comic_rar5.cbr")
        buildRar5File(
            rar5Cbr,
            listOf(
                Rar5SpecEntry("comic/", byteArrayOf(), isDirectory = true),
                Rar5SpecEntry("comic/page10.jpg", jpgPageBytes),
                Rar5SpecEntry("comic/notes.txt", "ignore me".toByteArray()),
                Rar5SpecEntry("__MACOSX/page0.png", pngPageBytes),
                Rar5SpecEntry("comic/page2.png", pngPageBytes),
                Rar5SpecEntry("comic/page20.gif", gifPageBytes),
                Rar5SpecEntry("comic/page1.webp", webpCoverBytes)
            )
        )

        val reader = ComicArchiveReader(context)
        val uri = Uri.fromFile(rar5Cbr).toString()

        // Cover extraction returns thumbnail from first natural-order image (page1.webp)
        val (coverPath, detectedFmt) = reader.extractCoverThumbnailOnly(
            documentUri = uri,
            hintFormat = ArchiveFormat.CBR,
            fileSizeBytes = rar5Cbr.length(),
            lastModifiedAt = rar5Cbr.lastModified()
        )
        assertEquals(ArchiveFormat.CBR, detectedFmt)
        assertNotNull(coverPath)
        val coverBmp = BitmapFactory.decodeFile(coverPath)
        assertNotNull(coverBmp)
        assertTrue(coverBmp.width in 1..420)
        assertTrue(coverBmp.height in 1..620)
        coverBmp.recycle()

        // Open session & verify natural order + image-only filtering
        val session = reader.openSession(
            documentUri = uri,
            hintFormat = ArchiveFormat.CBR,
            fileSizeBytes = rar5Cbr.length(),
            lastModifiedAt = rar5Cbr.lastModified()
        )
        session.use { s ->
            assertEquals(ArchiveFormat.CBR, s.detectedFormat)
            assertEquals(
                listOf("comic/page1.webp", "comic/page2.png", "comic/page10.jpg", "comic/page20.gif"),
                s.pageEntries.map { it.entryName }
            )

            // Decode page 0 (cover webp), turn to page 1 (png) and page 2 (jpg)
            val p0 = reader.decodePage(s, 0)
            val p1 = reader.decodePage(s, 1)
            val p2 = reader.decodePage(s, 2)
            assertTrue(p0.width > 0 && p0.height > 0)
            assertTrue(p1.width > 0 && p1.height > 0)
            assertTrue(p2.width > 0 && p2.height > 0)

            // Page 3 (gif) also extracts cleanly through RAR5 reader
            val gifEntry = s.rar5Handle()!!.findEntry("comic/page20.gif")!!
            assertTrue(s.rar5Handle()!!.extractEntryBytes(gifEntry).contentEquals(VALID_1X1_GIF_BYTES))
        }
    }

    @Test
    fun rar5Cbr_encryptedArchiveOrFile_throwsPasswordProtectedNotice() = runBlocking {
        val archiveEncrypted = File(context.cacheDir, "encrypted_hdr_rar5.cbr")
        buildRar5File(
            archiveEncrypted,
            entries = emptyList(),
            includeArchiveEncryptionBlock = true
        )

        val reader = ComicArchiveReader(context)
        val encUri = Uri.fromFile(archiveEncrypted).toString()

        val (coverNull, _) = reader.extractCoverThumbnailOnly(encUri, ArchiveFormat.CBR, archiveEncrypted.length(), 1L)
        assertNull(coverNull)

        var thrownMsg: String? = null
        try {
            reader.openSession(encUri, ArchiveFormat.CBR, archiveEncrypted.length(), 1L)
        } catch (e: UnsupportedArchiveException) {
            thrownMsg = e.message
        }
        assertEquals("Password-protected CBR archives are not supported.", thrownMsg)

        val fileEncrypted = File(context.cacheDir, "encrypted_file_rar5.cbr")
        buildRar5File(
            fileEncrypted,
            entries = listOf(Rar5SpecEntry("01.jpg", makeJpgBytes(Color.GRAY), isEncrypted = true))
        )
        val fileEncUri = Uri.fromFile(fileEncrypted).toString()
        var fileThrownMsg: String? = null
        try {
            reader.openSession(fileEncUri, ArchiveFormat.CBR, fileEncrypted.length(), 1L)
        } catch (e: UnsupportedArchiveException) {
            fileThrownMsg = e.message
        }
        assertEquals("Password-protected CBR archives are not supported.", fileThrownMsg)
    }

    @Test
    fun rar5Cbr_compressedMethod_showsClearNoticeWithoutCrashing() = runBlocking {
        val compressedRar5 = File(context.cacheDir, "compressed_rar5.cbr")
        buildRar5File(
            compressedRar5,
            entries = listOf(Rar5SpecEntry("01.jpg", byteArrayOf(1, 2, 3, 4), compressionMethod = 3))
        )
        val reader = ComicArchiveReader(context)
        val uri = Uri.fromFile(compressedRar5).toString()

        val (coverNull, _) = reader.extractCoverThumbnailOnly(uri, ArchiveFormat.CBR, compressedRar5.length(), 1L)
        assertNull(coverNull)

        var errMsg: String? = null
        try {
            reader.openSession(uri, ArchiveFormat.CBR, compressedRar5.length(), 1L)
        } catch (e: UnsupportedArchiveException) {
            errMsg = e.message
        }
        assertNotNull(errMsg)
        assertTrue(errMsg!!.contains("RAR5 CBR", ignoreCase = true))
    }

    @Test
    fun rar5Cbr_corruptHeaderCrc_and_normalCbz_remainHandled() = runBlocking {
        val corruptRar5 = File(context.cacheDir, "corrupt_rar5.cbr")
        buildRar5File(
            corruptRar5,
            entries = listOf(Rar5SpecEntry("01.png", makePngBytes(Color.CYAN)))
        )
        // Corrupt the first block CRC byte
        val raw = corruptRar5.readBytes()
        raw[8] = (raw[8].toInt() xor 0xFF).toByte()
        corruptRar5.writeBytes(raw)

        val reader = ComicArchiveReader(context)
        var crcErr: String? = null
        try {
            reader.openSession(Uri.fromFile(corruptRar5).toString(), ArchiveFormat.CBR, corruptRar5.length(), 1L)
        } catch (e: UnsupportedArchiveException) {
            crcErr = e.message
        }
        assertNotNull(crcErr)

        // Verify CBZ format still works completely untouched
        val normalCbz = File(context.cacheDir, "normal.cbz")
        ZipOutputStream(FileOutputStream(normalCbz)).use { zos ->
            zos.putNextEntry(ZipEntry("001.jpg"))
            zos.write(makeJpgBytes(Color.YELLOW))
            zos.closeEntry()
        }
        val cbzSession = reader.openSession(Uri.fromFile(normalCbz).toString(), ArchiveFormat.CBZ, normalCbz.length(), 1L)
        cbzSession.use {
            assertEquals(ArchiveFormat.CBZ, it.detectedFormat)
            assertEquals(1, it.pageCount)
            assertNotNull(reader.decodePage(it, 0))
        }
    }

    // --- Test RAR5 Binary Builder ---

    private data class Rar5SpecEntry(
        val name: String,
        val data: ByteArray,
        val isDirectory: Boolean = false,
        val compressionMethod: Int = 0,
        val isEncrypted: Boolean = false
    )

    private fun buildRar5File(
        outFile: File,
        entries: List<Rar5SpecEntry>,
        includeArchiveEncryptionBlock: Boolean = false
    ) {
        val out = ByteArrayOutputStream()
        out.write(Rar5ArchiveReader.SIGNATURE_BYTES)

        if (includeArchiveEncryptionBlock) {
            // Encryption block type = 4, flags = 0, payload version/flags vints
            val body = ByteArrayOutputStream().apply {
                writeVint(4L) // BLOCK_TYPE_ENCRYPTION
                writeVint(0L) // flags
                writeVint(0L) // version
                writeVint(0L) // encFlags
            }.toByteArray()
            writeRar5Block(out, body, ByteArray(0))
        }

        // Main archive block (type = 1)
        val mainBody = ByteArrayOutputStream().apply {
            writeVint(1L) // BLOCK_TYPE_MAIN
            writeVint(0L) // flags
            writeVint(0L) // archiveFlags
        }.toByteArray()
        writeRar5Block(out, mainBody, ByteArray(0))

        for (entry in entries) {
            val extraArea = ByteArrayOutputStream()
            if (entry.isEncrypted) {
                val recPayload = ByteArrayOutputStream().apply {
                    writeVint(0x01L) // FILE_EXTRA_ENCRYPTION
                    writeVint(0L)    // encVersion
                    writeVint(0L)    // encFlags
                }.toByteArray()
                extraArea.writeVint(recPayload.size.toLong())
                extraArea.write(recPayload)
            }
            val extraBytes = extraArea.toByteArray()

            val flags = (if (extraBytes.isNotEmpty()) 0x01L else 0L) or
                (if (!entry.isDirectory && entry.data.isNotEmpty()) 0x02L else 0L)
            val dataBytes = if (entry.isDirectory) ByteArray(0) else entry.data

            val nameBytes = entry.name.toByteArray(Charsets.UTF_8)
            val compInfo = ((entry.compressionMethod and 0x07).toLong() shl 7)

            val fileBody = ByteArrayOutputStream().apply {
                writeVint(2L) // BLOCK_TYPE_FILE
                writeVint(flags)
                if (extraBytes.isNotEmpty()) writeVint(extraBytes.size.toLong())
                if ((flags and 0x02L) != 0L) writeVint(dataBytes.size.toLong())
                writeVint(if (entry.isDirectory) 0x01L else 0L) // fileFlags
                writeVint(dataBytes.size.toLong()) // unpackedSize
                writeVint(0x20L) // attributes
                writeVint(compInfo) // compression info
                writeVint(0L) // hostOS = Windows
                writeVint(nameBytes.size.toLong())
                write(nameBytes)
                if (extraBytes.isNotEmpty()) write(extraBytes)
            }.toByteArray()
            writeRar5Block(out, fileBody, dataBytes)
        }

        // End block (type = 5)
        val endBody = ByteArrayOutputStream().apply {
            writeVint(5L) // BLOCK_TYPE_END
            writeVint(0L) // flags
            writeVint(0L) // endFlags
        }.toByteArray()
        writeRar5Block(out, endBody, ByteArray(0))

        outFile.writeBytes(out.toByteArray())
    }

    private fun writeRar5Block(out: ByteArrayOutputStream, headerBody: ByteArray, data: ByteArray) {
        val sizeVint = ByteArrayOutputStream().apply { writeVint(headerBody.size.toLong()) }.toByteArray()
        val crc = CRC32().apply {
            update(sizeVint)
            update(headerBody)
        }.value
        out.write((crc and 0xFF).toInt())
        out.write(((crc ushr 8) and 0xFF).toInt())
        out.write(((crc ushr 16) and 0xFF).toInt())
        out.write(((crc ushr 24) and 0xFF).toInt())
        out.write(sizeVint)
        out.write(headerBody)
        if (data.isNotEmpty()) {
            out.write(data)
        }
    }

    private fun ByteArrayOutputStream.writeVint(value: Long) {
        var v = value
        while (true) {
            val part = (v and 0x7FL).toInt()
            v = v ushr 7
            if (v != 0L) {
                write(part or 0x80)
            } else {
                write(part)
                break
            }
        }
    }

    private fun makePngBytes(color: Int, width: Int = 120, height: Int = 180): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(color)
        return ByteArrayOutputStream().use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            bmp.recycle()
            it.toByteArray()
        }
    }

    private fun makeJpgBytes(color: Int, width: Int = 120, height: Int = 180): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(color)
        return ByteArrayOutputStream().use {
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, it)
            bmp.recycle()
            it.toByteArray()
        }
    }

    @Suppress("DEPRECATION")
    private fun makeWebpBytes(color: Int, width: Int = 120, height: Int = 180): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(color)
        return ByteArrayOutputStream().use {
            val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
            bmp.compress(fmt, 85, it)
            bmp.recycle()
            it.toByteArray()
        }
    }

    companion object {
        // Minimal valid 1x1 GIF89a image
        private val VALID_1X1_GIF_BYTES = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00,
            0x80.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(),
            0xFF.toByte(), 0x21, 0xF9.toByte(), 0x04, 0x01, 0x00, 0x00, 0x00, 0x00,
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
            0x02, 0x02, 0x44, 0x01, 0x00, 0x3B
        )
    }
}
