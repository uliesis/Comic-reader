package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.ReadingStatsCalculator
import com.example.data.local.ComicBookEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.model.AppLanguage
import com.example.model.ComicType
import com.example.model.ReadingMode
import com.example.ui.collection.CollectionScreen
import com.example.ui.collection.CollectionUiState
import com.example.ui.guides.ReadingGuidesScreen
import com.example.ui.guides.ReadingGuidesUiState
import com.example.ui.i18n.AppLocaleManager
import com.example.ui.i18n.ProvideAppLocale
import com.example.ui.library.DeleteBookDialog
import com.example.ui.library.DeleteSelectedSeriesDialog
import com.example.ui.library.FoldersManagerBottomSheet
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryTab
import com.example.ui.library.LibraryUiState
import com.example.ui.library.PreferencesBottomSheet
import com.example.ui.library.ResetReadingBooksDialog
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderUiState
import com.example.ui.theme.PanelFlowTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "es")
class AppLocalizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppLocaleManager.persistLanguageSync(context, AppLanguage.ENGLISH)
    }

    @Test
    fun defaultPreferencesLanguageIsEnglish() {
        val defaults = ReaderPreferences()
        assertEquals(AppLanguage.ENGLISH, defaults.appLanguage)
        assertEquals("en", AppLanguage.ENGLISH.tag)
        assertEquals("es", AppLanguage.SPANISH.tag)
    }

    @Test
    fun bottomNavDoesNotContainFoldersTabAndUsesTrackingLabel() {
        assertEquals(
            listOf(
                LibraryTab.READING,
                LibraryTab.LIBRARY,
                LibraryTab.COLLECTION,
                LibraryTab.STATS
            ),
            LibraryTab.entries
        )
        assertFalse(LibraryTab.entries.any { it.testTag == "nav_tab_folders" })
        assertEquals("Tracking", LibraryTab.COLLECTION.label)
    }

    @Test
    fun englishLocaleOverridesSpanishDeviceConfiguration() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)

        val englishContext = AppLocaleManager.wrapContext(baseContext, AppLanguage.ENGLISH)

        assertEquals("Backup", englishContext.getString(R.string.prefs_section_backup))
        assertEquals("Send to another device", englishContext.getString(R.string.prefs_backup_send))
        assertEquals("Receive from another device", englishContext.getString(R.string.prefs_backup_receive))
        assertEquals("Language", englishContext.getString(R.string.prefs_section_language))
        assertEquals("Preferences", englishContext.getString(R.string.prefs_title))
        assertEquals("Library", englishContext.getString(R.string.tab_library))
        assertEquals("Tracking", englishContext.getString(R.string.tab_collection))
        assertEquals("Reading Guides", englishContext.getString(R.string.guides_title))
    }

    @Test
    fun switchingBetweenSpanishAndEnglishUpdatesResolvedStringsImmediately() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()

        AppLocaleManager.setLanguage(AppLanguage.SPANISH)
        assertEquals("Respaldo", AppLocaleManager.getString(baseContext, R.string.prefs_section_backup))
        assertEquals("Enviar a otro dispositivo", AppLocaleManager.getString(baseContext, R.string.prefs_backup_send))
        assertEquals("Recibir de otro dispositivo", AppLocaleManager.getString(baseContext, R.string.prefs_backup_receive))
        assertEquals("Idioma", AppLocaleManager.getString(baseContext, R.string.prefs_section_language))
        assertEquals("Preferencias", AppLocaleManager.getString(baseContext, R.string.prefs_title))
        assertEquals("Biblioteca", AppLocaleManager.getString(baseContext, R.string.tab_library))
        assertEquals("Seguimiento", AppLocaleManager.getString(baseContext, R.string.tab_collection))
        assertEquals("Guías de lectura", AppLocaleManager.getString(baseContext, R.string.guides_title))

        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
        assertEquals("Backup", AppLocaleManager.getString(baseContext, R.string.prefs_section_backup))
        assertEquals("Send to another device", AppLocaleManager.getString(baseContext, R.string.prefs_backup_send))
        assertEquals("Preferences", AppLocaleManager.getString(baseContext, R.string.prefs_title))
        assertEquals("Tracking", AppLocaleManager.getString(baseContext, R.string.tab_collection))
    }

    @Test
    fun preferencesSheetAndDropdownRenderEnglishOnSpanishDeviceAndSwitchLive() {
        var currentLanguage by mutableStateOf(AppLanguage.ENGLISH)

        composeRule.setContent {
            ProvideAppLocale(language = currentLanguage) {
                PanelFlowTheme {
                    PreferencesBottomSheet(
                        preferences = ReaderPreferences(appLanguage = currentLanguage),
                        onDismiss = {},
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
                        onAppLanguageChange = { currentLanguage = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Even on a Spanish device (qualifiers="es"), Settings ModalBottomSheet must be 100% English
        composeRule.onNodeWithText("Preferences").assertIsDisplayed()
        composeRule.onNodeWithText("Language").assertIsDisplayed()
        composeRule.onNodeWithText("Preferencias").assertDoesNotExist()
        composeRule.onNodeWithText("Idioma").assertDoesNotExist()

        // Scroll to Backup section inside Settings and verify English
        composeRule.onNodeWithTag("settings_send_backup_button").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Send to another device").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_receive_backup_button").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Receive from another device").assertIsDisplayed()
        composeRule.onNodeWithText("Enviar a otro dispositivo").assertDoesNotExist()
        composeRule.onNodeWithText("Recibir de otro dispositivo").assertDoesNotExist()

        // Open Panel Swipe Action dropdown inside Settings and verify English options
        composeRule.onNodeWithTag("panel_swipe_action_dropdown").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Change page").assertIsDisplayed()
        composeRule.onNodeWithText("Drag to pan in panel mode").assertIsDisplayed()
        composeRule.onNodeWithText("Cambiar página").assertDoesNotExist()
        composeRule.onNodeWithTag("panel_swipe_option_change_panel").performClick()
        composeRule.waitForIdle()

        // Switch live to Spanish without closing Settings
        composeRule.onNodeWithTag("language_spanish_option").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Preferencias").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Idioma").assertIsDisplayed()
        composeRule.onNodeWithText("Preferences").assertDoesNotExist()

        // Switch live back to English
        composeRule.onNodeWithTag("language_english_option").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Preferences").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Language").assertIsDisplayed()
        composeRule.onNodeWithText("Preferencias").assertDoesNotExist()
    }

    @Test
    fun buyMeACoffeeButtonSwitchesLanguageAndOpensBrowserIntent() {
        var currentLanguage by mutableStateOf(AppLanguage.ENGLISH)
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).clearNextStartedActivities()

        composeRule.setContent {
            ProvideAppLocale(language = currentLanguage) {
                PanelFlowTheme {
                    PreferencesBottomSheet(
                        preferences = ReaderPreferences(appLanguage = currentLanguage),
                        onDismiss = {},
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
                        onAppLanguageChange = { currentLanguage = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // First element at top of Preferences (above Language section) and not duplicated
        composeRule.onAllNodesWithTag("settings_buy_me_a_coffee_button").assertCountEquals(1)
        val coffeeNode = composeRule.onNodeWithTag("settings_buy_me_a_coffee_button").assertIsDisplayed()
        val langNode = composeRule.onNodeWithTag("settings_language_section").assertIsDisplayed()
        assertTrue(coffeeNode.getBoundsInRoot().top < langNode.getBoundsInRoot().top)
        composeRule.onNodeWithText("Buy me a coffee").assertIsDisplayed()

        // Switch live to Spanish -> label updates immediately
        composeRule.onNodeWithTag("language_spanish_option").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_buy_me_a_coffee_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Invítame un café").assertIsDisplayed()

        // Clicking opens https://buymeacoffee.com/uliesis with ACTION_VIEW
        composeRule.onNodeWithTag("settings_buy_me_a_coffee_button").performClick()
        composeRule.waitForIdle()

        val startedIntent = Shadows.shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, startedIntent.action)
        assertEquals("https://buymeacoffee.com/uliesis", startedIntent.dataString)
    }

    @Test
    fun readerScreenDoesNotRenderCoffeeIcon() {
        val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)

        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.SPANISH) {
                PanelFlowTheme {
                    Box(modifier = Modifier.fillMaxSize()) {
                        ReaderScreen(
                            state = ReaderUiState(
                                documentUri = "content://test/comic.cbz",
                                title = "Test Issue #1",
                                readingMode = ReadingMode.FULL_PAGE,
                                comicType = ComicType.COMIC,
                                pageCount = 5,
                                currentPage = 0,
                                bitmap = bmp,
                                isLoading = false
                            ),
                            onBack = {},
                            onStepNext = {},
                            onStepPrev = {},
                            onJumpToPage = {},
                            onReadingModeChange = {},
                            onComicTypeChange = {},
                            onToggleFullPagePeek = {},
                            onTogglePanelGuides = {},
                            onToggleDimOutside = {},
                            onToggleAutoRotateWidePanels = {},
                            onPanelSwipeActionChange = {},
                            onDoubleTapZoomChange = {},
                            onPageTurnAnimationChange = {},
                            onPanelTransitionAnimatedChange = {},
                            onGetCachedPageThumbnail = { null },
                            onLoadPageThumbnail = { null },
                            onToggleGuidedMode = {},
                            onClearDirectionToast = {},
                            onEnterPanelEditMode = {},
                            onClosePanelEditMode = {},
                            onSelectEditPanel = {},
                            onUpdateEditPanel = { _, _ -> },
                            onAddEditPanel = {},
                            onNudgeEditPanel = { _, _ -> },
                            onScaleEditPanel = {},
                            onMoveEditPanelOrder = {},
                            onDeleteEditPanel = {},
                            onRedetectEditPanels = {},
                            onSaveEditedPanels = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reader_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_buy_me_a_coffee_button").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Invítame un café").assertDoesNotExist()
    }

    @Test
    fun readingScreenCoffeeIconNextToSettingsOpensBrowserIntentAndAbsentInLibrary() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).clearNextStartedActivities()

        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.SPANISH) {
                PanelFlowTheme {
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
                        onClearStatus = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val settingsBounds = composeRule.onNodeWithTag("preferences_button").assertIsDisplayed().getBoundsInRoot()
        val coffeeButton = composeRule.onNodeWithTag("reading_buy_me_a_coffee_button").assertIsDisplayed()
        val coffeeBounds = coffeeButton.getBoundsInRoot()
        assertTrue(coffeeBounds.right <= settingsBounds.left)
        composeRule.onNodeWithContentDescription("Invítame un café").assertIsDisplayed()

        coffeeButton.performClick()
        composeRule.waitForIdle()

        val startedIntent = Shadows.shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, startedIntent.action)
        assertEquals("https://buymeacoffee.com/uliesis", startedIntent.dataString)

        composeRule.onNodeWithTag("nav_tab_library").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reading_buy_me_a_coffee_button").assertDoesNotExist()
    }

    @Test
    fun foldersBottomSheetRendersEnglishOnSpanishDevice() {
        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    FoldersManagerBottomSheet(
                        folders = emptyList(),
                        isScanning = false,
                        onDismiss = {},
                        onAddFolder = {},
                        onOpenSingleFile = {},
                        onRescanAll = {},
                        onUnlinkFolder = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Linked Folders").assertIsDisplayed()
        composeRule.onNodeWithText("Link Folder").assertIsDisplayed()
        composeRule.onNodeWithText("Open File").assertIsDisplayed()
        composeRule.onNodeWithText("Carpetas vinculadas").assertDoesNotExist()
        composeRule.onNodeWithText("Vincular carpeta").assertDoesNotExist()
        composeRule.onNodeWithText("Abrir archivo").assertDoesNotExist()
    }

    @Test
    fun createNewGuideDialogRendersEnglishOnSpanishDevice() {
        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    ReadingGuidesScreen(
                        state = ReadingGuidesUiState(showCreateGuideDialog = true),
                        onBack = {},
                        onOpenCollection = {},
                        onStepsFilterChange = {},
                        onTogglePublisherExpanded = {},
                        onToggleGuideExpanded = {},
                        onExpandAll = {},
                        onCollapseAll = {},
                        onToggleShowReadStepsForGuide = {},
                        onToggleStepRead = {},
                        onToggleStepReading = {},
                        onMoveStepUp = { _, _ -> },
                        onMoveStepDown = { _, _ -> },
                        onOpenStepDetail = {},
                        onOpenStepEditor = {},
                        onCloseComicEditor = {},
                        onSaveEditedComic = { _, _, _, _, _, _, _, _ -> },
                        onDeleteEditedComic = {},
                        onOpenCreateGuideDialog = {},
                        onCloseCreateGuideDialog = {},
                        onCreateManualGuide = { _, _, _ -> },
                        onOpenAddStepDialog = {},
                        onCloseAddStepDialog = {},
                        onAddStepToGuide = { _, _, _, _ -> },
                        onOpenRelinkStepDialog = {},
                        onCloseRelinkStepDialog = {},
                        onConfirmRelinkStep = { _, _ -> },
                        onDeleteGuide = {},
                        onDeleteStep = {},
                        onClearStatus = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("New Reading Guide").assertIsDisplayed()
        composeRule.onNodeWithText("Guide name").assertIsDisplayed()
        composeRule.onNodeWithText("Publisher (optional)").assertIsDisplayed()
        composeRule.onNodeWithText("Series (optional)").assertIsDisplayed()
        composeRule.onNodeWithText("Create").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed()
        composeRule.onNodeWithText("Nueva guía de lectura").assertDoesNotExist()
        composeRule.onNodeWithText("Editorial (opcional)").assertDoesNotExist()
        composeRule.onNodeWithText("Crear").assertDoesNotExist()
    }

    @Test
    fun collectionFilterDropdownRendersEnglishOptionsOnSpanishDevice() {
        composeRule.setContent {
            ProvideAppLocale(language = AppLanguage.ENGLISH) {
                PanelFlowTheme {
                    CollectionScreen(
                        state = CollectionUiState(),
                        onBack = null,
                        onOpenExplore = {},
                        onOpenGuides = {},
                        onOpenSettings = {},
                        onSearchQueryChange = {},
                        onReadFilterChange = {},
                        onReadingFilterChange = {},
                        onTogglePublisherExpanded = {},
                        onToggleGroupExpanded = {},
                        onExpandAll = {},
                        onCollapseAll = {},
                        onOpenComicDetail = {},
                        onOpenComicEditor = {},
                        onCloseComicEditor = {},
                        onOpenAddDialog = {},
                        onCloseAddDialog = {},
                        onAddManualComic = { _, _, _, _, _, _, _ -> },
                        onUpdateComic = { _, _, _, _, _, _, _, _ -> },
                        onDeleteComic = {},
                        onShowSnackbarMessage = null,
                        onClearStatus = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("collection_filter_dropdown").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Show read").assertIsDisplayed()
        composeRule.onNodeWithText("Show all").assertIsDisplayed()
        composeRule.onNodeWithText("Reading only").assertIsDisplayed()
        composeRule.onNodeWithText("Mostrar leídos").assertDoesNotExist()
        composeRule.onNodeWithText("Mostrar todos").assertDoesNotExist()
        composeRule.onNodeWithText("Solo leyendo").assertDoesNotExist()

        // Verify Expand / Collapse text controls are also rendered in English
        composeRule.onNodeWithTag("collection_expand_all_button").assertIsDisplayed()
        composeRule.onNodeWithTag("collection_collapse_all_button").assertIsDisplayed()
        composeRule.onNodeWithText("Expand").assertIsDisplayed()
        composeRule.onNodeWithText("Collapse").assertIsDisplayed()
    }

    @Test
    fun confirmationDialogsRenderEnglishOnSpanishDeviceAndSwitchLive() {
        var currentLanguage by mutableStateOf(AppLanguage.ENGLISH)
        val sampleBook = ComicBookEntity(
            documentUri = "content://test/batman_01.cbz",
            folderUri = "content://test/tree",
            title = "Batman #1",
            fileName = "Batman #1.cbz",
            format = "CBZ",
            fileSizeBytes = 1024L,
            pageCount = 24
        )

        composeRule.setContent {
            ProvideAppLocale(language = currentLanguage) {
                PanelFlowTheme {
                    DeleteBookDialog(
                        book = sampleBook,
                        onDismiss = {},
                        onRemoveFromLibrary = {},
                        onDeleteFromDevice = {}
                    )
                    ResetReadingBooksDialog(
                        count = 2,
                        onDismiss = {},
                        onConfirm = {}
                    )
                    DeleteSelectedSeriesDialog(
                        seriesCount = 1,
                        totalBooksCount = 3,
                        onDismiss = {},
                        onDissolveSeriesOnly = {},
                        onDeleteSeriesAndComics = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // DeleteBookDialog in English
        composeRule.onNodeWithText("Delete \"Batman #1\"?").assertIsDisplayed()
        composeRule.onNodeWithText("Delete File from Device").assertIsDisplayed()
        composeRule.onNodeWithText("Remove from Library Only").assertIsDisplayed()
        composeRule.onNodeWithText("Borrar archivo del dispositivo").assertDoesNotExist()

        // ResetReadingBooksDialog in English
        composeRule.onNodeWithText("Reset 2 comics?").assertIsDisplayed()
        composeRule.onNodeWithText("Also reset their statistics").assertIsDisplayed()
        composeRule.onNodeWithText("¿Reiniciar 2 cómics?").assertDoesNotExist()

        // DeleteSelectedSeriesDialog in English
        composeRule.onNodeWithText("Delete 1 series?").assertIsDisplayed()
        composeRule.onNodeWithText("Delete series only").assertIsDisplayed()
        composeRule.onNodeWithText("¿Eliminar 1 serie?").assertDoesNotExist()

        // Live switch to Spanish
        currentLanguage = AppLanguage.SPANISH
        composeRule.waitForIdle()

        composeRule.onNodeWithText("¿Borrar \"Batman #1\"?").assertIsDisplayed()
        composeRule.onNodeWithText("¿Reiniciar 2 cómics?").assertIsDisplayed()
        composeRule.onNodeWithText("¿Eliminar 1 serie?").assertIsDisplayed()
        composeRule.onNodeWithText("Delete \"Batman #1\"?").assertDoesNotExist()
    }

    @Test
    fun readerPreferencesStoreDefaultsToEnglishAndPersistsLanguageChoice() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ReaderPreferencesStore(context)

        assertEquals(AppLanguage.ENGLISH, store.preferences.first().appLanguage)
        assertEquals(AppLanguage.ENGLISH, AppLocaleManager.readSavedLanguage(context))

        store.setAppLanguage(AppLanguage.SPANISH)
        val reloadedStore = ReaderPreferencesStore(context)
        assertEquals(AppLanguage.SPANISH, reloadedStore.preferences.first().appLanguage)
        assertEquals(AppLanguage.SPANISH, AppLocaleManager.readSavedLanguage(context))

        reloadedStore.setAppLanguage(AppLanguage.ENGLISH)
        assertEquals(AppLanguage.ENGLISH, store.preferences.first().appLanguage)
        assertEquals(AppLanguage.ENGLISH, AppLocaleManager.readSavedLanguage(context))
    }

    @Test
    fun readingStatsMonthLabelsRespectSelectedLanguage() {
        assertEquals("Dec", ReadingStatsCalculator.formatMonthLabel("2025-12", AppLanguage.ENGLISH))
        assertEquals("Dic", ReadingStatsCalculator.formatMonthLabel("2025-12", AppLanguage.SPANISH))
        assertEquals("Jan", ReadingStatsCalculator.formatMonthLabel("2026-01", AppLanguage.ENGLISH))
        assertEquals("Ene", ReadingStatsCalculator.formatMonthLabel("2026-01", AppLanguage.SPANISH))
    }

    @Test
    fun englishAndSpanishStringResourcesHaveExactKeyParityAndNoDuplicates() {
        val enFile = locateResourceFile("values/strings.xml")
        val esFile = locateResourceFile("values-es/strings.xml")

        val enKeys = parseStringNames(enFile)
        val esKeys = parseStringNames(esFile)

        val enDuplicates = enKeys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        val esDuplicates = esKeys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        assertTrue("Duplicate keys in values/strings.xml: $enDuplicates", enDuplicates.isEmpty())
        assertTrue("Duplicate keys in values-es/strings.xml: $esDuplicates", esDuplicates.isEmpty())

        val enSet = enKeys.toSet()
        val esSet = esKeys.toSet()
        val missingInEs = enSet - esSet
        val extraInEs = esSet - enSet

        assertTrue("Missing Spanish translations: $missingInEs", missingInEs.isEmpty())
        assertTrue("Extra keys only in Spanish strings.xml: $extraInEs", extraInEs.isEmpty())
        assertEquals(enSet, esSet)
    }

    private fun locateResourceFile(relativeResPath: String): File {
        val candidates = listOf(
            File("src/main/res/$relativeResPath"),
            File("app/src/main/res/$relativeResPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativeResPath from ${File(".").absolutePath}")
    }

    private fun parseStringNames(file: File): List<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return buildList(nodes.length) {
            for (i in 0 until nodes.length) {
                val name = nodes.item(i).attributes?.getNamedItem("name")?.nodeValue
                if (!name.isNullOrBlank()) add(name)
            }
        }
    }
}
