package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.archive.ComicArchiveReader
import com.example.data.archive.NaturalOrderComparator
import com.example.data.archive.Rar5NativeEntry
import com.example.data.archive.Rar5NativeException
import com.example.data.archive.Rar5NativeReader
import com.example.data.archive.Rar5NativeSession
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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Rar5ReaderTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun rar5Signature_distinguishesRar5FromRar4AndZip() {
        val rar5File = File(context.cacheDir, "sig_rar5.cbr").apply {
            writeBytes(Rar5NativeReader.SIGNATURE_BYTES + byteArrayOf(0x00, 0x01, 0x02))
        }
        assertTrue(Rar5NativeReader.isRar5File(rar5File))

        val rar4Fake = File(context.cacheDir, "sig_rar4.cbr").apply {
            writeBytes(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00, 0x01))
        }
        assertFalse(Rar5NativeReader.isRar5File(rar4Fake))

        val zipFile = File(context.cacheDir, "sig_zip.cbz")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("01.png"))
            zos.write(makePngBytes(Color.BLUE))
            zos.closeEntry()
        }
        assertFalse(Rar5NativeReader.isRar5File(zipFile))
    }

    @Test
    fun rar5EntryFilter_acceptsOnlySupportedImagesInNaturalOrder() {
        val rawNames = listOf(
            "comic/page10.JPG",
            "comic/notes.txt",
            "__MACOSX/page0.png",
            "comic/.hidden.webp",
            "comic/Thumbs.db",
            "comic/page2.Png",
            "comic/page20.GIF",
            "comic/page1.webp",
            "comic/"
        )
        val filtered = rawNames
            .filter { Rar5NativeReader.isSupportedRar5ImageEntry(it) }
            .map { Rar5NativeEntry(it.toByteArray(Charsets.UTF_8), 100L, 0) }
            .sortedWith(compareBy(NaturalOrderComparator) { it.name })
            .map { it.name }

        assertEquals(
            listOf("comic/page1.webp", "comic/page2.Png", "comic/page10.JPG", "comic/page20.GIF"),
            filtered
        )
    }

    @Test
    fun rar5EncryptionError_mapsToStandardPasswordWarningWithoutCrashing() {
        val byCode = Rar5NativeSession.mapNativeException(
            Rar5NativeException(Rar5NativeSession.STATUS_ENCRYPTED, "raw error")
        )
        assertEquals("Password-protected CBR archives are not supported.", byCode.message)

        val byMsg = Rar5NativeSession.mapNativeException(
            Rar5NativeException(-5, "Reading encrypted data is not currently supported")
        )
        assertEquals("Password-protected CBR archives are not supported.", byMsg.message)

        val other = Rar5NativeSession.mapNativeException(
            Rar5NativeException(-5, "Truncated input file")
        )
        assertEquals("Truncated input file", other.message)
    }

    @Test
    fun rar5WithoutNativeHostLib_failsGracefully_andCbzStillWorks() = runBlocking {
        val fakeRar5 = File(context.cacheDir, "host_fallback.cbr").apply {
            writeBytes(Rar5NativeReader.SIGNATURE_BYTES + byteArrayOf(1, 2, 3, 4))
        }
        val reader = ComicArchiveReader(context)
        val uri = Uri.fromFile(fakeRar5).toString()

        // Cover extraction returns null safely instead of crashing
        val (coverNull, _) = reader.extractCoverThumbnailOnly(
            documentUri = uri,
            hintFormat = ArchiveFormat.CBR,
            fileSizeBytes = fakeRar5.length(),
            lastModifiedAt = 1L
        )
        assertNull(coverNull)

        var errMsg: String? = null
        try {
            reader.openSession(uri, ArchiveFormat.CBR, fakeRar5.length(), 1L)
        } catch (e: UnsupportedArchiveException) {
            errMsg = e.message
        }
        assertNotNull(errMsg)

        // Normal CBZ still works cleanly
        val normalCbz = File(context.cacheDir, "normal_after_native.cbz")
        ZipOutputStream(FileOutputStream(normalCbz)).use { zos ->
            zos.putNextEntry(ZipEntry("001.jpg"))
            zos.write(makeJpgBytes(Color.YELLOW))
            zos.closeEntry()
        }
        val cbzSession = reader.openSession(
            Uri.fromFile(normalCbz).toString(),
            ArchiveFormat.CBZ,
            normalCbz.length(),
            1L
        )
        cbzSession.use {
            assertEquals(ArchiveFormat.CBZ, it.detectedFormat)
            assertEquals(1, it.pageCount)
            assertNotNull(reader.decodePage(it, 0))
        }
    }

    private fun makePngBytes(color: Int, width: Int = 64, height: Int = 64): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(color)
        return ByteArrayOutputStream().use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            bmp.recycle()
            it.toByteArray()
        }
    }

    private fun makeJpgBytes(color: Int, width: Int = 64, height: Int = 64): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(color)
        return ByteArrayOutputStream().use {
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, it)
            bmp.recycle()
            it.toByteArray()
        }
    }
}
