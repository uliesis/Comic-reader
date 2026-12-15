package com.example

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryUiState
import com.example.ui.telegram.TelegramFloatingGroupPickerDialog
import androidx.test.core.app.ApplicationProvider
import com.example.data.telegram.EncryptedTelegramStore
import com.example.data.telegram.TelegramAuthState
import com.example.data.telegram.TelegramCacheStore
import com.example.data.telegram.TelegramCachedGroupFiles
import com.example.data.telegram.TelegramClientGateway
import com.example.data.telegram.TelegramComicFile
import com.example.data.telegram.TelegramComicFormat
import com.example.data.telegram.TelegramGatewayResult
import com.example.data.telegram.TelegramGroupInfo
import com.example.data.telegram.TelegramHistoryBatch
import com.example.data.telegram.TelegramMessageGrouper
import com.example.data.telegram.TelegramRawMessage
import com.example.data.telegram.TelegramSelectedGroupPref
import com.example.data.telegram.TelegramSeriesGroup
import com.example.ui.telegram.TelegramErrorKind
import com.example.ui.telegram.TelegramFilesScreen
import com.example.ui.telegram.TelegramSettingsActions
import com.example.ui.telegram.TelegramSettingsSection
import com.example.ui.telegram.TelegramUiState
import com.example.ui.telegram.TelegramViewModel
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TelegramPhase1Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `grouper normalizes hashtags groups real format sorts numerically and places unassigned last`() {
        assertEquals(
            "nightofthelivingdead",
            TelegramMessageGrouper.normalizeHashtag("#NightOfTheLivingDead")
        )
        assertEquals(
            "elcaballerooscuro",
            TelegramMessageGrouper.normalizeHashtag("#Él Caballero Oscuro")
        )

        val messages = listOf(
            // Orphan CBZ before any hashtag -> must go into "Sin serie" at the end
            TelegramRawMessage(
                messageId = 10L,
                dateSec = 1000,
                text = null,
                documentFileName = "Loose One-Shot.pdf",
                documentMimeType = "application/pdf",
                documentSizeBytes = 2_097_152L,
                documentFileId = 101
            ),
            // Plain text message without hashtag and without file -> ignored
            TelegramRawMessage(
                messageId = 15L,
                dateSec = 1050,
                text = "Hola a todos, subiendo nuevos cómics hoy!"
            ),
            // Real header message format from Comics group
            TelegramRawMessage(
                messageId = 20L,
                dateSec = 1100,
                text = "Avatar, John Russo, Mike Wolfer, Tomas Aira, 5/5, #NightOfTheLivingDead, Una noche de muertos vivientes."
            ),
            // Non-comic file (image/video/zip) -> ignored
            TelegramRawMessage(
                messageId = 21L,
                dateSec = 1105,
                text = null,
                documentFileName = "cover.jpg",
                documentMimeType = "image/jpeg",
                documentSizeBytes = 120_000L,
                documentFileId = 102
            ),
            // Out-of-order issue numbers (10, 02, 01, 03) to verify numeric sorting
            TelegramRawMessage(
                messageId = 22L,
                dateSec = 1110,
                text = null,
                documentFileName = "Night of the living dead 10.cbz",
                documentMimeType = "application/vnd.comicbook+zip",
                documentSizeBytes = 6_658_457L,
                documentFileId = 103
            ),
            TelegramRawMessage(
                messageId = 23L,
                dateSec = 1120,
                text = null,
                documentFileName = "Night of the living dead 02.cbz",
                documentMimeType = "application/vnd.comicbook+zip",
                documentSizeBytes = 6_396_314L,
                documentFileId = 104
            ),
            TelegramRawMessage(
                messageId = 24L,
                dateSec = 1130,
                text = null,
                documentFileName = "Night of the living dead 01.cbz",
                documentMimeType = "application/vnd.comicbook+zip",
                documentSizeBytes = 6_186_598L,
                documentFileId = 105
            ),
            TelegramRawMessage(
                messageId = 25L,
                dateSec = 1140,
                text = null,
                documentFileName = "Night of the living dead 03.cbr",
                documentMimeType = "application/vnd.comicbook-rar",
                documentSizeBytes = 6_658_458L,
                documentFileId = 106
            ),
            // Duplicate messageId (simulating overlapping batch) -> must be deduplicated
            TelegramRawMessage(
                messageId = 24L,
                dateSec = 1130,
                text = null,
                documentFileName = "Night of the living dead 01.cbz",
                documentMimeType = "application/vnd.comicbook+zip",
                documentSizeBytes = 6_186_598L,
                documentFileId = 105
            )
        )

        val groups = TelegramMessageGrouper.groupMessages(messages)
        assertEquals(2, groups.size)

        val series = groups[0]
        assertFalse(series.isUnassigned)
        assertEquals("#NightOfTheLivingDead", series.displayHashtag)
        assertEquals("nightofthelivingdead", series.normalizedTag)
        assertTrue(series.authors.contains("John Russo"))
        assertTrue(series.synopsis.contains("muertos vivientes"))
        assertEquals(4, series.files.size)
        assertEquals(
            listOf(
                "Night of the living dead 01",
                "Night of the living dead 02",
                "Night of the living dead 03",
                "Night of the living dead 10"
            ),
            series.files.map { it.displayName }
        )
        assertEquals(TelegramComicFormat.CBZ, series.files[0].format)
        assertEquals(TelegramComicFormat.CBR, series.files[2].format)

        // Verify 2-decimal MiB formatting in Spanish and English locales
        assertEquals("5,90 MiB", series.files[0].formattedSizeMiB(Locale.forLanguageTag("es-ES")))
        assertEquals("5.90 MiB", series.files[0].formattedSizeMiB(Locale.US))

        // Verify unassigned group is placed at the very end
        val unassigned = groups[1]
        assertTrue(unassigned.isUnassigned)
        assertEquals(1, unassigned.files.size)
        assertEquals("Loose One-Shot", unassigned.files[0].displayName)
        assertEquals(TelegramComicFormat.PDF, unassigned.files[0].format)
    }

    @Test
    fun `encrypted telegram store round-trips secrets without storing plaintext in preferences`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = EncryptedTelegramStore(app)
        app.getSharedPreferences(EncryptedTelegramStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()

        store.saveCredentials(
            apiId = "24681357",
            apiHash = "a1b2c3d4e5f60718293a4b5c6d7e8f90",
            phoneNumber = "+525512345678"
        )
        store.saveSelectedChat(chatId = -100999888777L, chatTitle = "Comics")
        store.saveSessionAuthorized("Diego")
        val dbKey1 = store.getOrCreateDatabaseEncryptionKey()
        val dbKey2 = store.getOrCreateDatabaseEncryptionKey()

        assertEquals(32, dbKey1.size)
        assertTrue(dbKey1.contentEquals(dbKey2))

        val loaded = store.readCredentials()
        assertEquals("24681357", loaded.apiId)
        assertEquals("a1b2c3d4e5f60718293a4b5c6d7e8f90", loaded.apiHash)
        assertEquals("+525512345678", loaded.phoneNumber)
        assertEquals(-100999888777L, loaded.selectedChatId)
        assertEquals("Comics", loaded.selectedChatTitle)
        assertEquals("Diego", loaded.connectedUserName)
        assertTrue(loaded.isSessionAuthorized)

        // Raw SharedPreferences MUST NOT contain plaintext secrets
        val rawPrefs = app.getSharedPreferences(
            EncryptedTelegramStore.PREFS_NAME,
            Context.MODE_PRIVATE
        )
        val rawDump = rawPrefs.all.values.joinToString("\n") { it.toString() }
        assertFalse(rawDump.contains("24681357"))
        assertFalse(rawDump.contains("a1b2c3d4e5f60718293a4b5c6d7e8f90"))
        assertFalse(rawDump.contains("+525512345678"))

        // Clear session data wipes auth status and selected chat
        store.clearSessionData()
        val afterClear = store.readCredentials()
        assertFalse(afterClear.isSessionAuthorized)
        assertNull(afterClear.connectedUserName)
        assertNull(afterClear.selectedChatId)
    }

    @Test
    fun `viewmodel loads tdlib lazily handles offline and invalid code and selects Comics group by default`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences(EncryptedTelegramStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val store = EncryptedTelegramStore(app)
        val fakeGateway = FakeTelegramGateway()
        var gatewayCreatedCount = 0

        val viewModel = TelegramViewModel(
            application = app,
            store = store,
            gatewayFactory = {
                gatewayCreatedCount++
                fakeGateway
            },
            cacheStore = FakeTelegramCacheStore()
        )

        // CRITICAL: TDLib gateway MUST NOT be created on startup / ViewModel init
        assertEquals(0, gatewayCreatedCount)

        viewModel.onApiIdChange("123456")
        viewModel.onApiHashChange("0123456789abcdef0123456789abcdef")
        viewModel.onPhoneNumberChange("+525511223344")

        // Offline attempt reports NO_INTERNET without crashing
        fakeGateway.online = false
        viewModel.connect()
        Shadows.shadowOf(app.mainLooper).idle()
        assertEquals(1, gatewayCreatedCount)
        assertEquals(TelegramErrorKind.NO_INTERNET, viewModel.uiState.value.errorKind)

        // Online connect moves to WaitingCode
        fakeGateway.online = true
        viewModel.connect()
        Shadows.shadowOf(app.mainLooper).idle()
        assertTrue(viewModel.uiState.value.authState is TelegramAuthState.WaitingCode)

        // Wrong code reports INVALID_CODE and preserves api_id, api_hash, and phoneNumber
        fakeGateway.nextCodeResult = TelegramGatewayResult.InvalidCode
        viewModel.onAuthCodeChange("00000")
        viewModel.submitAuthCode()
        Shadows.shadowOf(app.mainLooper).idle()
        assertEquals(TelegramErrorKind.INVALID_CODE, viewModel.uiState.value.errorKind)
        assertEquals("123456", viewModel.uiState.value.apiIdInput)
        assertEquals("0123456789abcdef0123456789abcdef", viewModel.uiState.value.apiHashInput)
        assertEquals("+525511223344", viewModel.uiState.value.phoneNumberInput)

        // Valid code connects and auto-selects "Comics" group
        fakeGateway.nextCodeResult = TelegramGatewayResult.Success(Unit)
        viewModel.onAuthCodeChange("54321")
        viewModel.submitAuthCode()
        Shadows.shadowOf(app.mainLooper).idle()
        assertEquals(TelegramAuthState.Connected("Alice Reader"), viewModel.uiState.value.authState)
        assertEquals(-1002L, viewModel.uiState.value.selectedChatId)
        assertEquals("Comics", viewModel.uiState.value.selectedChatTitle)

        // Entering Telegram files screen loads first batch and refresh does not duplicate items
        viewModel.onEnterTelegramFilesScreen()
        Shadows.shadowOf(app.mainLooper).idle()
        assertEquals(1, viewModel.uiState.value.seriesGroups.size)
        assertEquals(2, viewModel.uiState.value.seriesGroups.first().files.size)

        viewModel.refreshHistory()
        Shadows.shadowOf(app.mainLooper).idle()
        assertEquals(1, viewModel.uiState.value.seriesGroups.size)
        assertEquals(2, viewModel.uiState.value.seriesGroups.first().files.size)

        // Disconnect logs out and resets state while keeping api_id & api_hash saved
        viewModel.disconnect()
        Shadows.shadowOf(app.mainLooper).idle()
        assertEquals(TelegramAuthState.Disconnected, viewModel.uiState.value.authState)
        assertTrue(fakeGateway.disconnectCalled)
        assertNull(viewModel.uiState.value.selectedChatId)
        assertEquals("123456", viewModel.uiState.value.apiIdInput)
        assertEquals("0123456789abcdef0123456789abcdef", viewModel.uiState.value.apiHashInput)
        assertEquals("123456", store.readCredentials().apiId)
        assertEquals("0123456789abcdef0123456789abcdef", store.readCredentials().apiHash)

        // Reconnecting after disconnect reaches WaitingCode cleanly without error
        viewModel.connect()
        Shadows.shadowOf(app.mainLooper).idle()
        assertTrue(viewModel.uiState.value.authState is TelegramAuthState.WaitingCode)
        assertEquals(TelegramErrorKind.NONE, viewModel.uiState.value.errorKind)
    }

    @Test
    fun `connect validates api_id digits without spaces and 32-char trimmed api_hash before calling TDLib`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences(EncryptedTelegramStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val store = EncryptedTelegramStore(app)
        val fakeGateway = FakeTelegramGateway()
        var gatewayCreatedCount = 0

        val viewModel = TelegramViewModel(
            application = app,
            store = store,
            gatewayFactory = {
                gatewayCreatedCount++
                fakeGateway
            },
            cacheStore = FakeTelegramCacheStore()
        )

        // 1. api_id with space -> INVALID_API_ID, TDLib never created
        viewModel.onApiIdChange("123 456")
        viewModel.onApiHashChange("0123456789abcdef0123456789abcdef")
        viewModel.onPhoneNumberChange("+525511223344")
        viewModel.connect()
        assertEquals(TelegramErrorKind.INVALID_API_ID, viewModel.uiState.value.errorKind)
        assertEquals(0, gatewayCreatedCount)

        // 2. api_id with letters -> INVALID_API_ID, TDLib never created
        viewModel.onApiIdChange("1234ab")
        viewModel.connect()
        assertEquals(TelegramErrorKind.INVALID_API_ID, viewModel.uiState.value.errorKind)
        assertEquals(0, gatewayCreatedCount)

        // 3. Incomplete api_hash (< 32 chars) -> INVALID_API_HASH, TDLib never created
        viewModel.onApiIdChange("123456")
        viewModel.onApiHashChange("short_hash_123")
        viewModel.connect()
        assertEquals(TelegramErrorKind.INVALID_API_HASH, viewModel.uiState.value.errorKind)
        assertEquals(0, gatewayCreatedCount)

        // 4. Valid api_id + 32-char api_hash with outer whitespace -> trimmed & reaches WaitingCode
        viewModel.onApiHashChange("  0123456789abcdef0123456789abcdef  ")
        viewModel.connect()
        Shadows.shadowOf(app.mainLooper).idle()
        assertEquals(1, gatewayCreatedCount)
        assertEquals("0123456789abcdef0123456789abcdef", viewModel.uiState.value.apiHashInput)
        assertEquals(TelegramErrorKind.NONE, viewModel.uiState.value.errorKind)
        assertTrue(viewModel.uiState.value.authState is TelegramAuthState.WaitingCode)
    }

    @Test
    fun `telegram settings section stays compact when connected and opens floating group picker`() {
        var openPickerClicks = 0
        var openFilesClicks = 0

        // Connected WITHOUT a selected group: must show None and hide "View Telegram files"
        composeRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    TelegramSettingsSection(
                        state = TelegramUiState(
                            authState = TelegramAuthState.Connected("Maria"),
                            groups = listOf(
                                TelegramGroupInfo(-1001L, "Emojis Ari", 4, false),
                                TelegramGroupInfo(-1002L, "Comics", 1, false)
                            ),
                            selectedChatId = null,
                            selectedChatTitle = null
                        ),
                        actions = TelegramSettingsActions(
                            onOpenGroupPicker = { openPickerClicks++ },
                            onOpenTelegramFiles = { openFilesClicks++ }
                        ),
                        eInkMode = false,
                        onDismissSheet = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("settings_telegram_section").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_connection_status").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_selected_group_summary").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_choose_group_button").performClick()
        assertEquals(1, openPickerClicks)
        // Inline group list & refresh button must NOT exist in Settings
        composeRule.onNodeWithTag("telegram_groups_list").assertDoesNotExist()
        composeRule.onNodeWithTag("telegram_refresh_groups_button").assertDoesNotExist()
        // View files button hidden until a group is selected
        composeRule.onNodeWithTag("telegram_view_files_button").assertDoesNotExist()
        composeRule.onNodeWithTag("telegram_disconnect_button").performScrollTo().assertIsDisplayed()
        assertEquals(0, openFilesClicks)
    }

    @Test
    fun `floating group picker searches live via Telegram selects 1-member Comics group and handles not-found without closing`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences(EncryptedTelegramStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val store = EncryptedTelegramStore(app)
        val fakeGateway = FakeTelegramGateway().apply {
            // Simulate GetChats returning only 3 unrelated groups while SearchChats finds 1-member "Comics"
            initialGroups = listOf(
                TelegramGroupInfo(-2001L, "Paso a paso", 8, false),
                TelegramGroupInfo(-2002L, "Emojis Ari", 4, false),
                TelegramGroupInfo(-2003L, "Emojis Chavis", 3, false)
            )
            serverOnlySearchGroups = listOf(
                TelegramGroupInfo(-2099L, "Comics", 1, false)
            )
        }
        val viewModel = TelegramViewModel(
            application = app,
            store = store,
            gatewayFactory = { fakeGateway },
            cacheStore = FakeTelegramCacheStore()
        )

        // Connect first
        viewModel.onApiIdChange("123456")
        viewModel.onApiHashChange("0123456789abcdef0123456789abcdef")
        viewModel.onPhoneNumberChange("+525511223344")
        viewModel.connect()
        Shadows.shadowOf(app.mainLooper).idle()
        viewModel.onAuthCodeChange("54321")
        viewModel.submitAuthCode()
        Shadows.shadowOf(app.mainLooper).idle()

        // Comics wasn't in initialGroups -> no random group should be auto-selected
        assertNull(viewModel.uiState.value.selectedChatId)
        // Groups must be sorted A-Z
        assertEquals(
            listOf("Emojis Ari", "Emojis Chavis", "Paso a paso"),
            viewModel.uiState.value.groups.map { it.title }
        )

        // Open floating group picker
        viewModel.openGroupPicker()
        Shadows.shadowOf(app.mainLooper).idle()
        assertTrue(viewModel.uiState.value.isGroupPickerOpen)

        // Search with accent ("Cómics") -> real Telegram search finds 1-member "Comics"
        viewModel.onGroupSearchQueryChange("Cómics")
        Shadows.shadowOf(app.mainLooper).idleFor(java.time.Duration.ofMillis(300))
        assertEquals(1, fakeGateway.searchCallCount)
        val results = viewModel.uiState.value.groupSearchResults
        assertNotNull(results)
        assertEquals(1, results?.size)
        assertEquals("Comics", results?.first()?.title)
        assertEquals(1, results?.first()?.memberCount)

        // Searching something missing returns empty list and keeps modal open
        viewModel.onGroupSearchQueryChange("Inexistente")
        Shadows.shadowOf(app.mainLooper).idleFor(java.time.Duration.ofMillis(300))
        assertTrue(viewModel.uiState.value.isGroupPickerOpen)
        assertEquals(0, viewModel.uiState.value.groupSearchResults?.size)

        // Selecting Comics saves chat_id, updates title, and closes modal
        viewModel.selectGroupFromPicker(TelegramGroupInfo(-2099L, "Comics", 1, false))
        assertFalse(viewModel.uiState.value.isGroupPickerOpen)
        assertEquals(-2099L, viewModel.uiState.value.selectedChatId)
        assertEquals("Comics", viewModel.uiState.value.selectedChatTitle)
    }

    @Test
    fun `floating group picker modal UI shows count search 1-member Comics not-found text and Cancel`() {
        var picked: TelegramGroupInfo? = null
        var cancelled = 0

        composeRule.setContent {
            MaterialTheme {
                TelegramFloatingGroupPickerDialog(
                    state = TelegramUiState(
                        authState = TelegramAuthState.Connected("Maria"),
                        isGroupPickerOpen = true,
                        groupSearchQuery = "",
                        groups = listOf(
                            TelegramGroupInfo(-2099L, "Comics", 1, false),
                            TelegramGroupInfo(-2002L, "Emojis Ari", 4, false)
                        )
                    ),
                    eInkMode = false,
                    onSearchQueryChange = {},
                    onSelectGroup = { picked = it },
                    onDismiss = { cancelled++ }
                )
            }
        }

        composeRule.onNodeWithTag("telegram_group_picker_modal").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_group_picker_count").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_group_search_input").assertIsDisplayed()
        composeRule.onNodeWithText("Comics").assertIsDisplayed()
        composeRule.onNodeWithText("1 member").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_group_item_-2099").performClick()
        assertEquals(-2099L, picked?.chatId)
        composeRule.onNodeWithTag("telegram_picker_cancel_button").performClick()
        assertEquals(1, cancelled)
    }

    @Test
    fun `telegram files screen renders grouped series unassigned section and disabled download button in E-Ink mode`() {
        val state = TelegramUiState(
            authState = TelegramAuthState.Connected("Maria"),
            selectedChatId = -1002L,
            selectedChatTitle = "Comics",
            hasMoreHistory = false,
            seriesGroups = listOf(
                TelegramSeriesGroup(
                    normalizedTag = "nightofthelivingdead",
                    displayHashtag = "#NightOfTheLivingDead",
                    title = "Avatar",
                    authors = "John Russo, Mike Wolfer, Tomas Aira",
                    synopsis = "Classic zombie horror miniseries.",
                    headerMessageId = 20L,
                    files = listOf(
                        TelegramComicFile(
                            messageId = 24L,
                            fileId = 105,
                            displayName = "Night of the living dead 01",
                            originalFileName = "Night of the living dead 01.cbz",
                            sizeBytes = 6_186_598L,
                            format = TelegramComicFormat.CBZ,
                            messageDateSec = 1130,
                            issueNumber = 1.0
                        )
                    )
                ),
                TelegramSeriesGroup(
                    normalizedTag = "__unassigned__",
                    displayHashtag = "",
                    title = "",
                    authors = "",
                    synopsis = "",
                    headerMessageId = -1L,
                    files = listOf(
                        TelegramComicFile(
                            messageId = 10L,
                            fileId = 101,
                            displayName = "Standalone Issue",
                            originalFileName = "Standalone Issue.pdf",
                            sizeBytes = 2_097_152L,
                            format = TelegramComicFormat.PDF,
                            messageDateSec = 1000,
                            issueNumber = null
                        )
                    ),
                    isUnassigned = true
                )
            )
        )

        composeRule.setContent {
            MaterialTheme {
                TelegramFilesScreen(
                    state = state,
                    eInkMode = true,
                    onBack = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onSelectGroup = {},
                    onRefreshGroups = {}
                )
            }
        }

        composeRule.onNodeWithTag("telegram_files_screen").assertIsDisplayed()
        composeRule.onNodeWithText("#NightOfTheLivingDead").assertIsDisplayed()
        composeRule.onNodeWithText("Night of the living dead 01").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_download_disabled_24").assertIsNotEnabled()
        composeRule.onNodeWithTag("telegram_series_unassigned").assertIsDisplayed()
    }

    @Test
    fun `connected settings hides view files button even when a group is selected`() {
        composeRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    TelegramSettingsSection(
                        state = TelegramUiState(
                            authState = TelegramAuthState.Connected("Maria"),
                            selectedChatId = -1002L,
                            selectedChatTitle = "Comics"
                        ),
                        actions = TelegramSettingsActions(),
                        eInkMode = false,
                        onDismissSheet = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("telegram_connection_status").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_selected_group_summary").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_choose_group_button").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_disconnect_button").performScrollTo().assertIsDisplayed()
        // View files button is removed from Settings because Telegram lives in the bottom bar
        composeRule.onNodeWithTag("telegram_view_files_button").assertDoesNotExist()
        composeRule.onNodeWithTag("telegram_groups_list").assertDoesNotExist()
    }

    @Test
    fun `cache loads immediately without blocking overlay shows overlay on first load and handles offline cache`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences(EncryptedTelegramStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val store = EncryptedTelegramStore(app)
        val cacheStore = FakeTelegramCacheStore()
        val fakeGateway = FakeTelegramGateway()

        val vm1 = TelegramViewModel(
            application = app,
            store = store,
            gatewayFactory = { fakeGateway },
            cacheStore = cacheStore
        )

        // Disconnected -> bottom nav icon MUST be hidden
        assertFalse(vm1.uiState.value.showBottomNavEntry)

        // Connect and select Comics group -> bottom nav icon appears immediately
        vm1.onApiIdChange("123456")
        vm1.onApiHashChange("0123456789abcdef0123456789abcdef")
        vm1.onPhoneNumberChange("+525511223344")
        vm1.connect()
        Shadows.shadowOf(app.mainLooper).idle()
        vm1.onAuthCodeChange("54321")
        vm1.submitAuthCode()
        Shadows.shadowOf(app.mainLooper).idle()
        assertTrue(vm1.uiState.value.showBottomNavEntry)

        // First open with NO cache -> shows blocking overlay until first batch arrives, then caches
        val gate = CompletableDeferred<Unit>()
        fakeGateway.historyGate = gate
        vm1.onEnterTelegramFilesScreen()
        Shadows.shadowOf(app.mainLooper).idle()
        assertTrue(vm1.uiState.value.isInitialBlockingLoad)
        assertTrue(vm1.uiState.value.seriesGroups.isEmpty())

        gate.complete(Unit)
        Shadows.shadowOf(app.mainLooper).idle()
        assertFalse(vm1.uiState.value.isInitialBlockingLoad)
        assertEquals(1, vm1.uiState.value.seriesGroups.size)
        assertNotNull(cacheStore.cachedByChat[-1002L])

        // Second session (new ViewModel) with cache & OFFLINE -> renders cached list + offline banner, no error crash
        val fakeGateway2 = FakeTelegramGateway().apply { online = false }
        val vm2 = TelegramViewModel(
            application = app,
            store = store,
            gatewayFactory = { fakeGateway2 },
            cacheStore = cacheStore
        )
        Shadows.shadowOf(app.mainLooper).idle()
        assertTrue(vm2.uiState.value.showBottomNavEntry)
        vm2.onEnterTelegramFilesScreen()
        Shadows.shadowOf(app.mainLooper).idle()
        assertFalse(vm2.uiState.value.isInitialBlockingLoad)
        assertTrue(vm2.uiState.value.isShowingOfflineCache)
        assertEquals(TelegramErrorKind.NONE, vm2.uiState.value.errorKind)
        assertEquals(1, vm2.uiState.value.seriesGroups.size)

        // Second session with cache & ONLINE -> renders cached list immediately WITHOUT blocking overlay
        val gate3 = CompletableDeferred<Unit>()
        val fakeGateway3 = FakeTelegramGateway().apply {
            online = true
            historyGate = gate3
        }
        val vm3 = TelegramViewModel(
            application = app,
            store = store,
            gatewayFactory = { fakeGateway3 },
            cacheStore = cacheStore
        )
        Shadows.shadowOf(app.mainLooper).idle()
        vm3.onEnterTelegramFilesScreen()
        Shadows.shadowOf(app.mainLooper).idle()
        assertFalse(vm3.uiState.value.isInitialBlockingLoad)
        assertEquals(1, vm3.uiState.value.seriesGroups.size)
        gate3.complete(Unit)
        Shadows.shadowOf(app.mainLooper).idle()
        assertEquals(1, vm3.uiState.value.seriesGroups.size)

        // Disconnect hides bottom nav icon immediately
        vm3.disconnect()
        Shadows.shadowOf(app.mainLooper).idle()
        assertFalse(vm3.uiState.value.showBottomNavEntry)
    }

    @Test
    fun `telegram files screen shows blocking loading overlay and offline cache banner`() {
        composeRule.setContent {
            MaterialTheme {
                TelegramFilesScreen(
                    state = TelegramUiState(
                        authState = TelegramAuthState.Connected("Maria"),
                        selectedChatId = -1002L,
                        selectedChatTitle = "Comics",
                        isInitialBlockingLoad = true,
                        isLoadingHistory = true
                    ),
                    eInkMode = false,
                    onBack = null,
                    onRefresh = {},
                    onLoadMore = {},
                    onSelectGroup = {},
                    onRefreshGroups = {}
                )
            }
        }
        composeRule.onNodeWithTag("telegram_loading_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("telegram_back_button").assertDoesNotExist()
        composeRule.onNodeWithTag("telegram_files_empty_state").assertDoesNotExist()
    }

    @Test
    fun `telegram files screen renders offline cache banner above cached series`() {
        val sampleSeries = TelegramSeriesGroup(
            normalizedTag = "batman",
            displayHashtag = "#Batman",
            title = "Batman",
            authors = "",
            synopsis = "",
            headerMessageId = 1L,
            files = listOf(
                TelegramComicFile(
                    messageId = 2L,
                    fileId = 2,
                    displayName = "Batman 01",
                    originalFileName = "Batman 01.cbz",
                    sizeBytes = 1_048_576L,
                    format = TelegramComicFormat.CBZ,
                    messageDateSec = 100,
                    issueNumber = 1.0
                )
            )
        )
        // Also verify JSON cache serialization round-trip used by TelegramLocalDataStore
        val encoded = com.example.data.telegram.TelegramLocalDataStore.encodePayload(
            chatId = -1002L,
            loadedAtMs = 123456789L,
            series = listOf(sampleSeries)
        )
        val decoded = com.example.data.telegram.TelegramLocalDataStore.decodePayload(encoded)
        assertEquals(-1002L, decoded.chatId)
        assertEquals(123456789L, decoded.loadedAtMs)
        assertEquals(1, decoded.seriesGroups.size)
        assertEquals("#Batman", decoded.seriesGroups.first().displayHashtag)
        assertEquals("Batman 01", decoded.seriesGroups.first().files.first().displayName)
        assertEquals(TelegramComicFormat.CBZ, decoded.seriesGroups.first().files.first().format)
        composeRule.setContent {
            MaterialTheme {
                TelegramFilesScreen(
                    state = TelegramUiState(
                        authState = TelegramAuthState.Connected("Maria"),
                        selectedChatId = -1002L,
                        selectedChatTitle = "Comics",
                        isShowingOfflineCache = true,
                        seriesGroups = listOf(sampleSeries)
                    ),
                    eInkMode = false,
                    onBack = null,
                    onRefresh = {},
                    onLoadMore = {},
                    onSelectGroup = {},
                    onRefreshGroups = {}
                )
            }
        }
        composeRule.onNodeWithTag("telegram_offline_cache_banner").assertIsDisplayed()
        composeRule.onNodeWithText("#Batman").assertIsDisplayed()
    }

    @Test
    fun `library bottom navigation shows 5th Telegram icon only when connected with group selected`() {
        val showTelegram = androidx.compose.runtime.mutableStateOf(false)

        composeRule.setContent {
            MaterialTheme {
                LibraryScreen(
                    state = LibraryUiState(),
                    onLinkFolder = {},
                    onRescanFolders = {},
                    onUnlinkFolder = {},
                    onDeleteBook = { _, _ -> },
                    onImportSingleFile = { _, _ -> },
                    onOpenBook = {},
                    onOpenBookSetup = {},
                    onCloseBookSetup = {},
                    onUpdateBookSettings = { _, _, _, _, _ -> },
                    onSearchQueryChange = {},
                    onFilterChange = {},
                    onStatusFilterChange = {},
                    onSortOrderChange = {},
                    onLibraryViewModeChange = {},
                    onOpenSeries = {},
                    onCloseSeries = {},
                    onMoveBookToSeries = { _, _ -> },
                    onRemoveBookFromSeries = {},
                    onRenameSeries = { _, _ -> },
                    onResetSeriesGrouping = {},
                    onStartSelection = {},
                    onToggleBookSelection = {},
                    onSelectAllVisible = {},
                    onClearSelection = {},
                    onMoveSelectedToSeries = { _, _ -> },
                    onRemoveSelectedFromSeries = {},
                    onDeleteSelectedBooks = {},
                    onDefaultModeChange = {},
                    onDefaultTypeChange = {},
                    onShowGuidesChange = {},
                    onDimOutsideChange = {},
                    onAutoRotateWidePanelsChange = {},
                    onPanelSwipeActionChange = {},
                    onThemeModeChange = {},
                    onDoubleTapZoomChange = {},
                    onPageTurnAnimationChange = {},
                    onPanelTransitionAnimatedChange = {},
                    onEInkModeChange = {},
                    onKeepScreenOnChange = {},
                    onAppLanguageChange = {},
                    onRequestCover = { _, _, _, _ -> },
                    onCancelImport = {},
                    onOpenStats = {},
                    onOpenExplore = {},
                    onOpenGuides = {},
                    showTelegramTab = showTelegram.value,
                    telegramContent = {
                        Box(modifier = Modifier.testTag("embedded_telegram_tab_content")) {
                            Text("Telegram tab content")
                        }
                    },
                    onClearStatus = {}
                )
            }
        }

        // Hidden by default when disconnected or no group selected (only 4 tabs)
        composeRule.onNodeWithTag("nav_tab_reading").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_library").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_collection").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_stats").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_telegram").assertDoesNotExist()

        // Appears reactively when connected + group selected, and tapping opens Telegram content
        composeRule.runOnIdle { showTelegram.value = true }
        composeRule.onNodeWithTag("nav_tab_telegram").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("embedded_telegram_tab_content").assertIsDisplayed()

        // Disconnecting hides the 5th icon cleanly and falls back out of Telegram tab
        composeRule.runOnIdle { showTelegram.value = false }
        composeRule.onNodeWithTag("nav_tab_telegram").assertDoesNotExist()
        composeRule.onNodeWithTag("embedded_telegram_tab_content").assertDoesNotExist()
    }

    private class FakeTelegramCacheStore : TelegramCacheStore {
        private val selectedFlow = MutableStateFlow<TelegramSelectedGroupPref?>(null)
        val cachedByChat = LinkedHashMap<Long, TelegramCachedGroupFiles>()

        override val selectedGroupFlow: Flow<TelegramSelectedGroupPref?> = selectedFlow

        override suspend fun saveSelectedGroup(chatId: Long, title: String) {
            selectedFlow.value = TelegramSelectedGroupPref(chatId, title)
        }

        override suspend fun clearSelectedGroup() {
            selectedFlow.value = null
        }

        override suspend fun readCachedSeries(chatId: Long): TelegramCachedGroupFiles? {
            return cachedByChat[chatId]
        }

        override suspend fun saveCachedSeries(
            chatId: Long,
            series: List<TelegramSeriesGroup>,
            loadedAtMs: Long
        ) {
            cachedByChat[chatId] = TelegramCachedGroupFiles(chatId, loadedAtMs, series)
        }

        override suspend fun clearAllCaches() {
            selectedFlow.value = null
            cachedByChat.clear()
        }
    }

    private class FakeTelegramGateway : TelegramClientGateway {
        private val _authState = MutableStateFlow<TelegramAuthState>(TelegramAuthState.Disconnected)
        override val authState: StateFlow<TelegramAuthState> = _authState

        private val _lastAuthError = MutableStateFlow<TelegramGatewayResult.Failure?>(null)
        override val lastAuthError: StateFlow<TelegramGatewayResult.Failure?> = _lastAuthError

        var online: Boolean = true
        var nextCodeResult: TelegramGatewayResult<Unit> = TelegramGatewayResult.Success(Unit)
        var disconnectCalled: Boolean = false
        var searchCallCount: Int = 0
        var historyGate: CompletableDeferred<Unit>? = null
        var initialGroups: List<TelegramGroupInfo> = listOf(
            TelegramGroupInfo(-1001L, "Family", 5, false),
            TelegramGroupInfo(-1002L, "Comics", 14, false)
        )
        var serverOnlySearchGroups: List<TelegramGroupInfo> = emptyList()

        override fun isNetworkAvailable(): Boolean = online

        override suspend fun connect(
            apiId: Int,
            apiHash: String,
            phoneNumber: String,
            dbEncryptionKey: ByteArray
        ): TelegramGatewayResult<Unit> {
            if (!online) return TelegramGatewayResult.NoInternet
            _authState.value = TelegramAuthState.WaitingCode(phoneNumber)
            return TelegramGatewayResult.Success(Unit)
        }

        override suspend fun resumeExistingSession(
            apiId: Int,
            apiHash: String,
            dbEncryptionKey: ByteArray
        ): TelegramGatewayResult<Unit> {
            if (!online) return TelegramGatewayResult.NoInternet
            _authState.value = TelegramAuthState.Connected("Alice Reader")
            return TelegramGatewayResult.Success(Unit)
        }

        override suspend fun submitAuthCode(code: String): TelegramGatewayResult<Unit> {
            if (!online) return TelegramGatewayResult.NoInternet
            if (nextCodeResult is TelegramGatewayResult.Success) {
                _authState.value = TelegramAuthState.Connected("Alice Reader")
            }
            return nextCodeResult
        }

        override suspend fun submitPassword(password: String): TelegramGatewayResult<Unit> {
            if (!online) return TelegramGatewayResult.NoInternet
            _authState.value = TelegramAuthState.Connected("Alice Reader")
            return TelegramGatewayResult.Success(Unit)
        }

        override suspend fun disconnect(): TelegramGatewayResult<Unit> {
            disconnectCalled = true
            _authState.value = TelegramAuthState.Disconnected
            return TelegramGatewayResult.Success(Unit)
        }

        override suspend fun loadPrivateGroups(): TelegramGatewayResult<List<TelegramGroupInfo>> {
            if (!online) return TelegramGatewayResult.NoInternet
            return TelegramGatewayResult.Success(initialGroups)
        }

        override suspend fun searchGroups(query: String): TelegramGatewayResult<List<TelegramGroupInfo>> {
            if (!online) return TelegramGatewayResult.NoInternet
            searchCallCount++
            val norm = TelegramViewModel.normalizeGroupSearchKey(query)
            val combined = (initialGroups + serverOnlySearchGroups).distinctBy { it.chatId }
            val matches = combined.filter {
                TelegramViewModel.normalizeGroupSearchKey(it.title).contains(norm)
            }
            return TelegramGatewayResult.Success(matches)
        }

        override suspend fun loadChatHistoryBatch(
            chatId: Long,
            fromMessageId: Long,
            limit: Int
        ): TelegramGatewayResult<TelegramHistoryBatch> {
            historyGate?.await()
            if (!online) return TelegramGatewayResult.NoInternet
            if (fromMessageId != 0L) {
                return TelegramGatewayResult.Success(
                    TelegramHistoryBatch(
                        messages = emptyList(),
                        oldestMessageId = fromMessageId,
                        reachedEnd = true
                    )
                )
            }
            val msgs = listOf(
                TelegramRawMessage(
                    messageId = 20L,
                    dateSec = 100,
                    text = "Avatar, John Russo, #NightOfTheLivingDead, Synopsis"
                ),
                TelegramRawMessage(
                    messageId = 21L,
                    dateSec = 101,
                    text = null,
                    documentFileName = "Night of the living dead 02.cbz",
                    documentSizeBytes = 6_396_314L,
                    documentFileId = 1
                ),
                TelegramRawMessage(
                    messageId = 22L,
                    dateSec = 102,
                    text = null,
                    documentFileName = "Night of the living dead 01.cbz",
                    documentSizeBytes = 6_186_598L,
                    documentFileId = 2
                )
            )
            return TelegramGatewayResult.Success(
                TelegramHistoryBatch(
                    messages = msgs,
                    oldestMessageId = 20L,
                    reachedEnd = true
                )
            )
        }
    }
}
