package com.example

import android.content.Context
import android.util.Base64
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.opds.OpdsClient
import com.example.data.opds.OpdsConnectionTestResult
import com.example.data.opds.OpdsDownloadRepository
import com.example.data.opds.OpdsEntry
import com.example.data.opds.OpdsFeedParser
import com.example.data.opds.OpdsParseException
import com.example.data.opds.OpdsServer
import com.example.data.opds.OpdsServerStore
import com.example.data.opds.OpdsXmlParser
import com.example.model.AppLanguage
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.FoldersManagerBottomSheet
import com.example.ui.opds.AddOpdsServerDialog
import com.example.ui.opds.OpdsBrowserUiState
import com.example.ui.opds.OpdsExplorerScreen
import com.example.ui.theme.PanelFlowTheme
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpdsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var store: OpdsServerStore
    private var server: HttpServer? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppLocaleManager.setLanguage(AppLanguage.SPANISH)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        store = OpdsServerStore(context)
        runBlocking { store.clearAllForTest() }
    }

    @After
    fun tearDown() {
        runCatching { server?.stop(0) }
        server = null
        db.close()
        runBlocking { store.clearAllForTest() }
    }

    @Test
    fun xmlParser_parsesCatalogSubsectionsThumbnailsNextAndRejectsUnsafeSchemes() {
        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:thr="http://purl.org/syndication/thread/1.0">
              <title>Kavita Catalog</title>
              <link rel="next" href="/opds/v1.2/series?page=2" type="application/atom+xml;profile=opds-catalog" />
              <entry>
                <id>series-batman</id>
                <title>Batman (2016)</title>
                <summary>42 issues</summary>
                <link rel="http://opds-spec.org/image/thumbnail" href="/api/image/series/1" type="image/jpeg" />
                <link rel="subsection" href="/opds/v1.2/series/1" thr:count="42" type="application/atom+xml;profile=opds-catalog" />
              </entry>
              <entry>
                <id>unsafe-entry</id>
                <title>Evil Local File</title>
                <link rel="subsection" href="file:///etc/passwd" />
              </entry>
            </feed>
        """.trimIndent()

        val feed = OpdsXmlParser.parse(
            atomXml.byteInputStream(Charsets.UTF_8),
            "http://192.168.1.50:5000/opds/v1.2/catalog"
        )

        assertEquals("Kavita Catalog", feed.title)
        assertEquals("http://192.168.1.50:5000/opds/v1.2/series?page=2", feed.nextPageUrl)
        assertEquals(1, feed.entries.size)

        val batman = feed.entries.first()
        assertEquals("Batman (2016)", batman.title)
        assertEquals(42, batman.itemCount)
        assertEquals("http://192.168.1.50:5000/api/image/series/1", batman.thumbnailUrl)
        assertEquals("http://192.168.1.50:5000/opds/v1.2/series/1", batman.subsectionUrl)
        assertFalse(batman.isAcquisition)
    }

    @Test
    fun xmlParser_parsesIssuesAcquisitionSizeAndSanitizesFilename() {
        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:dcterms="http://purl.org/dc/terms/">
              <title>Batman (2016)</title>
              <entry>
                <id>issue-1</id>
                <title>Batman #001</title>
                <link rel="http://opds-spec.org/image/thumbnail" href="/thumb/1.jpg" type="image/jpeg" />
                <link rel="http://opds-spec.org/acquisition" href="/download/Batman%20001.cbz" type="application/vnd.comicbook+zip" length="15728640" />
              </entry>
            </feed>
        """.trimIndent()

        val feed = OpdsXmlParser.parse(
            atomXml.byteInputStream(Charsets.UTF_8),
            "http://10.0.0.5:25600/opds/v1.2/series/1"
        )

        assertEquals(1, feed.entries.size)
        val issue = feed.entries.first()
        assertTrue(issue.isAcquisition)
        assertEquals("001", issue.issueNumber)
        assertEquals(15_728_640L, issue.fileSizeBytes)
        assertEquals("http://10.0.0.5:25600/download/Batman%20001.cbz", issue.acquisitionUrl)
        assertEquals("Batman 001.cbz", issue.fileNameHint)
        assertEquals("evil_comic.cbz", OpdsXmlParser.sanitizeFileName("../../evil_comic.cbz", "cbz"))
    }

    @Test
    fun serverStore_preservesExactUrlAndEncryptsPassword() = runBlocking<Unit> {
        val exactUrl = "http://192.168.1.25:25600/opds/v1.2/catalog"
        val secretPassword = "SuperSecretOpdsPassword!99"

        val saved = store.saveServer(
            name = "Komga Casa",
            url = exactUrl,
            username = "reader",
            password = secretPassword,
            isConnected = true
        )

        assertEquals(exactUrl, saved.url)
        assertTrue(saved.isConnected)

        val rawJson = store.rawStoredJsonForTest().orEmpty()
        assertTrue(rawJson.replace("\\/", "/").contains(exactUrl))
        assertFalse("Raw DataStore payload must never contain plaintext password", rawJson.contains(secretPassword))
        assertEquals(exactUrl, store.getAllServersOnce().first().url)

        val decrypted = store.readPasswordForRequest(saved.id)
        assertEquals(secretPassword, decrypted)

        store.updateConnectionStatus(saved.id, false)
        assertFalse(store.getServerById(saved.id)!!.isConnected)

        store.deleteServer(saved.id)
        assertNull(store.getServerById(saved.id))
    }

    @Test
    fun opdsClient_sendsBasicAuthAndDownloadsWithOriginalFilename() = runBlocking<Unit> {
        val expectedAuth = "Basic " + Base64.encodeToString("alice:pass123".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val sampleCbzBytes = ByteArray(1024) { (it % 251).toByte() }

        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server = httpServer
        httpServer.createContext("/opds") { exchange ->
            val auth = exchange.requestHeaders.getFirst("Authorization")
            if (auth != expectedAuth) {
                val msg = "Invalid credentials".toByteArray(Charsets.UTF_8)
                exchange.sendResponseHeaders(401, msg.size.toLong())
                exchange.responseBody.use { it.write(msg) }
            } else {
                val body = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <feed xmlns="http://www.w3.org/2005/Atom">
                      <title>My Komga</title>
                    </feed>
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/atom+xml")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
        }
        httpServer.createContext("/dl/book") { exchange ->
            val auth = exchange.requestHeaders.getFirst("Authorization")
            if (auth != expectedAuth) {
                exchange.sendResponseHeaders(401, -1)
                exchange.close()
                return@createContext
            }
            exchange.responseHeaders.add("Content-Type", "application/vnd.comicbook+zip")
            exchange.responseHeaders.add("Content-Disposition", "attachment; filename=\"Saga #01.cbz\"")
            exchange.sendResponseHeaders(200, sampleCbzBytes.size.toLong())
            exchange.responseBody.use { it.write(sampleCbzBytes) }
        }
        httpServer.start()

        val baseUrl = "http://127.0.0.1:${httpServer.address.port}"
        val client = OpdsClient()

        // Bad credentials -> error with server message
        val badResult = client.testConnection("$baseUrl/opds", "alice", "wrong")
        assertFalse(badResult.success)
        assertTrue(badResult.serverMessage.orEmpty().contains("401"))

        // Valid credentials -> connected
        val okResult = client.testConnection("$baseUrl/opds", "alice", "pass123")
        assertTrue(okResult.success)

        // Download preserves Content-Disposition filename and reports progress
        val tempFile = File(context.cacheDir, "opds_test_dl.tmp")
        var lastDownloaded = 0L
        val entry = OpdsEntry(
            id = "saga-1",
            title = "Saga #01",
            acquisitionUrl = "$baseUrl/dl/book",
            acquisitionMimeType = "application/vnd.comicbook+zip",
            fileSizeBytes = sampleCbzBytes.size.toLong()
        )
        val downloaded = client.downloadToTempFile(
            entry = entry,
            username = "alice",
            password = "pass123",
            destTempFile = tempFile,
            onProgress = { dl, _ -> lastDownloaded = dl }
        )
        assertEquals("Saga #01.cbz", downloaded.fileName)
        assertEquals(sampleCbzBytes.size.toLong(), downloaded.fileSizeBytes)
        assertEquals("CBZ", downloaded.format)
        assertEquals(sampleCbzBytes.size.toLong(), lastDownloaded)
        tempFile.delete()
    }

    @Test
    fun downloadRepository_skipsDownloadWhenSameFileNameAndSizeAlreadyInLibrary() = runBlocking<Unit> {
        val localUri = "content://com.android.externalstorage.documents/document/primary%3AComics%2FSaga%2001.cbz"
        db.libraryDao().upsertBook(
            ComicBookEntity(
                documentUri = localUri,
                folderUri = "content://folder/comics",
                title = "Saga 01",
                fileName = "Saga 01.cbz",
                format = "CBZ",
                fileSizeBytes = 20_000_000L,
                lastModifiedAt = 1000L,
                pageCount = 24,
                currentPage = 5,
                currentPanelIndex = 0,
                readingMode = "FULL_PAGE",
                comicType = "COMIC",
                coverPath = null,
                lastReadAt = 1000L,
                addedAt = 1000L
            )
        )

        val repo = OpdsDownloadRepository(context, database = db)
        val entry = OpdsEntry(
            id = "saga-1",
            title = "Saga 01",
            acquisitionUrl = "http://192.168.1.2/dl/1",
            fileSizeBytes = 20_000_000L,
            fileNameHint = "Saga 01.cbz"
        )

        val matchedUri = repo.findExistingLocalBookUri(entry, destinationFolderTreeUri = null)
        assertEquals(localUri, matchedUri)
    }

    @Test
    fun foldersSheet_displaysSeparateOpdsSectionAndAddDialogEnablesSaveOnlyAfterValidTest() {
        var savedServerName: String? = null
        val sampleFolders = listOf(
            LinkedFolderEntity(
                treeUri = "content://tree/local",
                displayName = "Mis Comics",
                addedAt = 1L,
                lastScannedAt = 1L,
                fileCount = 3
            )
        )
        val sampleServers = listOf(
            OpdsServer(
                id = "srv-1",
                name = "Komga Casa",
                url = "http://192.168.1.10:25600/opds/v1.2/catalog",
                username = "user",
                isConnected = true
            )
        )

        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.SPANISH) {
                PanelFlowTheme {
                    FoldersManagerBottomSheet(
                        folders = sampleFolders,
                        isScanning = false,
                        onDismiss = {},
                        onAddFolder = {},
                        onOpenSingleFile = {},
                        onRescanAll = {},
                        onUnlinkFolder = {},
                        opdsServers = sampleServers,
                        onTestOpdsConnection = { _, _, _ -> OpdsConnectionTestResult(success = true, statusCode = 200) },
                        onSaveOpdsServer = { name, _, _, _ -> savedServerName = name }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Carpetas vinculadas").assertIsDisplayed()
        composeRule.onNodeWithText("Mis Comics").assertIsDisplayed()
        composeRule.onNodeWithTag("opds_servers_section").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Servidores OPDS").assertIsDisplayed()
        composeRule.onNodeWithText("Komga Casa").assertIsDisplayed()
        composeRule.onNodeWithTag("opds_status_dot_connected", useUnmergedTree = true).assertIsDisplayed()

        // Open Add Server dialog
        composeRule.onNodeWithTag("opds_add_server_button").performClick()
        composeRule.waitForIdle()

        // Save must start disabled
        composeRule.onNodeWithTag("opds_save_server_button").assertIsNotEnabled()

        composeRule.onNodeWithTag("opds_input_name").performScrollTo().performTextInput("Kavita Local")
        composeRule.onNodeWithTag("opds_input_url").performScrollTo().performTextInput("http://192.168.1.20:5000/opds")
        composeRule.onNodeWithTag("opds_input_username").performScrollTo().performTextInput("admin")
        composeRule.onNodeWithTag("opds_input_password").performScrollTo().performTextInput("secret")

        // Still disabled before testing connection
        composeRule.onNodeWithTag("opds_save_server_button").assertIsNotEnabled()

        // Test connection succeeds -> Save becomes enabled
        composeRule.onNodeWithTag("opds_test_connection_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("opds_test_status_text").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("opds_test_status_text").assertIsDisplayed()
        composeRule.onNodeWithTag("opds_save_server_button").assertIsEnabled()

        composeRule.onNodeWithTag("opds_save_server_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Kavita Local", savedServerName)
    }

    @Test
    fun opdsExplorerScreen_showsOfflineStateAndRetryButtonWithoutCrashing() {
        var retried = false
        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.SPANISH) {
                PanelFlowTheme {
                    OpdsExplorerScreen(
                        state = OpdsBrowserUiState(
                            server = OpdsServer(
                                id = "srv-offline",
                                name = "Kavita Casa",
                                url = "http://192.168.1.99:5000/opds",
                                username = "",
                                isConnected = false
                            ),
                            hasConnectionError = true,
                            isLoading = false
                        ),
                        onBackToLibrary = {},
                        onNavigateUpInCatalog = { false },
                        onRetry = { retried = true },
                        onEntryClick = {},
                        onLoadNextPage = {},
                        onDownloadFolderSelected = {},
                        onDismissFolderPickerPrompt = {},
                        onCancelDownload = {},
                        onDismissDownloadError = {},
                        onOpenDownloadedComic = {},
                        onConsumeReadyToOpenUri = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sin conexión al servidor").assertIsDisplayed()
        composeRule.onNodeWithTag("opds_retry_button").performClick()
        assertTrue(retried)
    }

    @Test
    fun opds2Json_parsesOpenLibraryNavigationPublicationsGroupsAndNextLink() {
        val openLibraryJson = """
            {
              "@context": "https://readium.org/webpub-manifest/context.jsonld",
              "metadata": {
                "title": "Open Library OPDS Catalog"
              },
              "links": [
                {"rel": "self", "href": "https://openlibrary.org/opds/", "type": "application/opds+json"},
                {"rel": "start", "href": "https://openlibrary.org/opds/", "type": "application/opds+json"},
                {"rel": "next", "href": "https://openlibrary.org/opds/?page=2", "type": "application/opds+json"}
              ],
              "navigation": [
                {
                  "title": "Crime and thrillers",
                  "href": "/opds/subjects/search?sort=trending&category=crime-and-thrillers",
                  "type": "application/opds+json",
                  "rel": "subsection"
                },
                {
                  "title": "Romance",
                  "href": "/opds/subjects/search?sort=trending&category=romance",
                  "type": "application/opds+json"
                }
              ],
              "publications": [
                {
                  "metadata": {
                    "title": "Sherlock Holmes",
                    "author": [{"name": "Arthur Conan Doyle"}]
                  },
                  "images": [
                    {"href": "https://covers.openlibrary.org/b/id/101-M.jpg", "type": "image/jpeg"}
                  ],
                  "links": [
                    {"rel": "http://opds-spec.org/acquisition", "href": "https://archive.org/download/sherlock/sherlock.epub", "type": "application/epub+zip"}
                  ]
                },
                {
                  "metadata": {
                    "title": "Kindle Only Book",
                    "author": "Test Author"
                  },
                  "links": [
                    {"rel": "http://opds-spec.org/acquisition", "href": "https://archive.org/download/book/book.mobi", "type": "application/x-mobipocket-ebook"}
                  ]
                }
              ],
              "groups": [
                {
                  "metadata": {"title": "Fantasy Favorites"},
                  "links": [{"rel": "self", "href": "/opds/fantasy", "type": "application/opds+json"}],
                  "publications": [
                    {
                      "metadata": {"title": "The Hobbit"},
                      "images": [{"href": "https://covers.openlibrary.org/b/id/202-M.jpg"}],
                      "links": [
                        {"rel": "acquisition", "href": "https://archive.org/download/hobbit/hobbit.pdf", "type": "application/pdf"}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val feed = OpdsFeedParser.parse(
            inputStream = openLibraryJson.byteInputStream(Charsets.UTF_8),
            baseUrl = "https://openlibrary.org/opds/",
            contentType = "application/opds+json; charset=utf-8"
        )

        assertEquals("Open Library OPDS Catalog", feed.title)
        assertEquals("https://openlibrary.org/opds/?page=2", feed.nextPageUrl)
        assertEquals("https://openlibrary.org/opds/", feed.selfUrl)
        assertEquals("https://openlibrary.org/opds/", feed.startUrl)

        val crime = feed.entries.first { it.title == "Crime and thrillers" }
        assertTrue(crime.isNavigation)
        assertEquals(
            "https://openlibrary.org/opds/subjects/search?sort=trending&category=crime-and-thrillers",
            crime.subsectionUrl
        )

        val sherlock = feed.entries.first { it.title == "Sherlock Holmes" }
        assertTrue(sherlock.isAcquisition)
        assertEquals("Arthur Conan Doyle", sherlock.subtitle)
        assertEquals("https://covers.openlibrary.org/b/id/101-M.jpg", sherlock.thumbnailUrl)
        assertTrue(OpdsClient.isSupportedAcquisition(sherlock))
        assertEquals("EPUB", OpdsClient.resolveComicFormat(sherlock.fileNameHint.orEmpty(), sherlock.acquisitionMimeType))

        val mobiBook = feed.entries.first { it.title == "Kindle Only Book" }
        assertTrue(mobiBook.isAcquisition)
        assertFalse(OpdsClient.isSupportedAcquisition(mobiBook))

        val fantasyHeader = feed.entries.first { it.isSectionHeader && it.title == "Fantasy Favorites" }
        assertEquals("https://openlibrary.org/opds/fantasy", fantasyHeader.subsectionUrl)
        val hobbit = feed.entries.first { it.title == "The Hobbit" }
        assertTrue(OpdsClient.isSupportedAcquisition(hobbit))
        assertEquals("PDF", OpdsClient.resolveComicFormat(hobbit.fileNameHint.orEmpty(), hobbit.acquisitionMimeType))
    }

    @Test
    fun opds2Json_emptyCatalogReturnsEmptyEntriesWithoutError() {
        val emptyJson = """
            {
              "metadata": {"title": "Empty Subject"},
              "links": []
            }
        """.trimIndent()

        val feed = OpdsFeedParser.parse(
            inputStream = emptyJson.byteInputStream(Charsets.UTF_8),
            baseUrl = "https://openlibrary.org/opds/empty",
            contentType = "application/opds+json"
        )

        assertEquals("Empty Subject", feed.title)
        assertTrue(feed.entries.isEmpty())
    }

    @Test
    fun opdsFeedParser_reportsRealContentTypeOnParseFailureAndClientSendsJsonAcceptHeader() = runBlocking<Unit> {
        var sawAcceptWithOpdsJson = false
        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server = httpServer
        httpServer.createContext("/opds/") { exchange ->
            val accept = exchange.requestHeaders.getFirst("Accept").orEmpty()
            sawAcceptWithOpdsJson = accept.contains("application/opds+json") && accept.contains("application/atom+xml")
            val body = """
                {
                  "@context": "https://readium.org/webpub-manifest/context.jsonld",
                  "metadata": {"title": "Open Library"},
                  "navigation": [
                    {"title": "Fantasy", "href": "/opds/fantasy?sort=trending&lang=es"}
                  ]
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/opds+json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        httpServer.createContext("/broken") { exchange ->
            val body = "<html><body>Error</body></html>".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        httpServer.start()

        val baseUrl = "http://127.0.0.1:${httpServer.address.port}"
        val client = OpdsClient()

        val ok = client.testConnection("$baseUrl/opds/", "", "")
        assertTrue(ok.success)
        assertTrue(sawAcceptWithOpdsJson)

        val feed = client.fetchFeed("$baseUrl/opds/", "", "")
        assertEquals(1, feed.entries.size)
        assertEquals("Fantasy", feed.entries.first().title)

        // Broken non-OPDS payload reports actual Content-Type from server
        var caughtParseError: OpdsParseException? = null
        try {
            OpdsFeedParser.parse(
                inputStream = "{broken-json".byteInputStream(Charsets.UTF_8),
                baseUrl = "$baseUrl/broken",
                contentType = "application/opds+json"
            )
        } catch (e: OpdsParseException) {
            caughtParseError = e
        }
        assertNotNull(caughtParseError)
        assertEquals("application/opds+json", caughtParseError?.receivedContentType)
        assertTrue(caughtParseError?.message.orEmpty().contains("application/opds+json"))
    }

    @Test
    fun opds2Json_handlesJsonNullFieldsAndMissingHrefSafely() {
        val jsonWithNulls = """
            {
              "metadata": {"title": null},
              "navigation": [
                {
                  "id": null,
                  "title": null,
                  "href": "/opds/crime",
                  "subtitle": null
                },
                {
                  "title": "No Link Category",
                  "href": null
                }
              ],
              "publications": [
                {
                  "metadata": {
                    "identifier": null,
                    "title": null,
                    "author": [{"name": null}]
                  },
                  "images": [
                    {"href": null}
                  ],
                  "links": [
                    {"rel": "http://opds-spec.org/acquisition", "href": "https://archive.org/dl/sample.epub", "type": "application/epub+zip"}
                  ]
                },
                {
                  "metadata": {
                    "title": "No Acquisition Book",
                    "author": null
                  },
                  "images": [],
                  "links": []
                }
              ]
            }
        """.trimIndent()

        val feed = OpdsFeedParser.parse(
            inputStream = jsonWithNulls.byteInputStream(Charsets.UTF_8),
            baseUrl = "https://openlibrary.org/opds/",
            contentType = "application/opds+json"
        )

        assertEquals("", feed.title)
        assertEquals(4, feed.entries.size)

        val navWithHref = feed.entries[0]
        assertEquals("", navWithHref.title)
        assertNull(navWithHref.subtitle)
        assertEquals("https://openlibrary.org/opds/crime", navWithHref.subsectionUrl)

        val navNoHref = feed.entries[1]
        assertEquals("No Link Category", navNoHref.title)
        assertNull(navNoHref.subsectionUrl)

        val pubNullFields = feed.entries[2]
        assertEquals("", pubNullFields.title)
        assertNull(pubNullFields.subtitle)
        assertNull(pubNullFields.thumbnailUrl)
        assertEquals("https://archive.org/dl/sample.epub", pubNullFields.acquisitionUrl)

        val pubNoLinks = feed.entries[3]
        assertEquals("No Acquisition Book", pubNoLinks.title)
        assertNull(pubNoLinks.subtitle)
        assertNull(pubNoLinks.acquisitionUrl)
        assertNull(pubNoLinks.subsectionUrl)
    }

    @Test
    fun opdsExplorerScreen_scrollsThroughDuplicatesMissingFieldsAndInvalidThumbnailsWithoutCrashing() {
        val entries = buildList {
            // Section headers + sub-categories like Open Library "Crime and thrillers"
            add(OpdsEntry(id = "hdr-sub", title = "Subcategories", isSectionHeader = true))
            add(
                OpdsEntry(
                    id = "nav-all",
                    title = "All",
                    subsectionUrl = "https://openlibrary.org/opds/crime/all"
                )
            )
            // Exact duplicate id + url (previously crashed Compose LazyColumn with duplicate key)
            add(
                OpdsEntry(
                    id = "nav-all",
                    title = "All",
                    subsectionUrl = "https://openlibrary.org/opds/crime/all"
                )
            )
            // Item with blank/null-like title and no valid href -> renders "Sin título" and is non-clickable
            add(
                OpdsEntry(
                    id = "no-title-no-href",
                    title = "   ",
                    subtitle = "null",
                    thumbnailUrl = "notaurl://bad",
                    subsectionUrl = null,
                    acquisitionUrl = null
                )
            )
            // Fill 25 more mixed items so fast scrolling crosses multiple viewport pages
            for (i in 1..25) {
                add(
                    OpdsEntry(
                        id = if (i % 5 == 0) "dup-book" else "book-$i",
                        title = if (i == 25) "Last Book On Page" else "Mystery Volume $i",
                        subtitle = if (i % 2 == 0) null else "Author $i",
                        thumbnailUrl = if (i % 3 == 0) "" else if (i % 4 == 0) "null" else "https://covers.openlibrary.org/b/id/$i-M.jpg",
                        acquisitionUrl = if (i == 25) null else "https://archive.org/download/m$i/m$i.epub",
                        acquisitionMimeType = "application/epub+zip"
                    )
                )
            }
        }

        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.SPANISH) {
                PanelFlowTheme {
                    OpdsExplorerScreen(
                        state = OpdsBrowserUiState(
                            server = OpdsServer(
                                id = "srv-ol",
                                name = "Comics",
                                url = "https://openlibrary.org/opds/",
                                username = "",
                                isConnected = true
                            ),
                            entries = entries,
                            isLoading = false
                        ),
                        onBackToLibrary = {},
                        onNavigateUpInCatalog = { false },
                        onRetry = {},
                        onEntryClick = {},
                        onLoadNextPage = {},
                        onDownloadFolderSelected = {},
                        onDismissFolderPickerPrompt = {},
                        onCancelDownload = {},
                        onDismissDownloadError = {},
                        onOpenDownloadedComic = {},
                        onConsumeReadyToOpenUri = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sin título").assertIsDisplayed()
        composeRule.onNodeWithText("Sin título").assertHasNoClickAction()

        // Scroll all the way down through duplicates and missing covers, then back to top
        composeRule.onNodeWithTag("opds_entries_list").performScrollToIndex(entries.lastIndex)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Last Book On Page").assertIsDisplayed()
        composeRule.onNodeWithText("Last Book On Page").assertHasNoClickAction()

        composeRule.onNodeWithTag("opds_entries_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Subcategories").assertIsDisplayed()
    }

    @Test
    fun opdsExplorerScreen_loadMoreErrorKeepsExistingEntriesAndShowsRetryButton() {
        var loadMoreCalled = false
        val entries = listOf(
            OpdsEntry(
                id = "secret-garden",
                title = "The Secret Garden",
                subtitle = "Frances Hodgson Burnett",
                acquisitionUrl = "https://archive.org/download/secret/secret.epub",
                acquisitionMimeType = "application/epub+zip"
            )
        )

        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.SPANISH) {
                PanelFlowTheme {
                    OpdsExplorerScreen(
                        state = OpdsBrowserUiState(
                            server = OpdsServer(
                                id = "srv-ol",
                                name = "Comics",
                                url = "https://openlibrary.org/opds/",
                                username = "",
                                isConnected = true
                            ),
                            entries = entries,
                            nextPageUrl = "https://openlibrary.org/opds/subjects/search?page=2",
                            isLoading = false,
                            isLoadingMore = false,
                            loadMoreError = true
                        ),
                        onBackToLibrary = {},
                        onNavigateUpInCatalog = { false },
                        onRetry = {},
                        onEntryClick = {},
                        onLoadNextPage = { loadMoreCalled = true },
                        onDownloadFolderSelected = {},
                        onDismissFolderPickerPrompt = {},
                        onCancelDownload = {},
                        onDismissDownloadError = {},
                        onOpenDownloadedComic = {},
                        onConsumeReadyToOpenUri = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("The Secret Garden").assertIsDisplayed()
        composeRule.onNodeWithTag("opds_load_more_retry_button").assertIsDisplayed()
        composeRule.onNodeWithText("Reintentar").assertIsDisplayed()
        composeRule.onNodeWithTag("opds_load_more_retry_button").performClick()
        assertTrue(loadMoreCalled)
    }
}
