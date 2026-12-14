package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.library.ReadingStatsCalculator
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.model.AppLanguage
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "es")
class AppLocalizationTest {

    @After
    fun tearDown() {
        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
    }

    @Test
    fun defaultPreferencesLanguageIsEnglish() {
        val defaults = ReaderPreferences()
        assertEquals(AppLanguage.ENGLISH, defaults.appLanguage)
        assertEquals("en", AppLanguage.ENGLISH.tag)
        assertEquals("es", AppLanguage.SPANISH.tag)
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
        assertEquals("Collection", englishContext.getString(R.string.tab_collection))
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
        assertEquals("Colección", AppLocaleManager.getString(baseContext, R.string.tab_collection))
        assertEquals("Guías de lectura", AppLocaleManager.getString(baseContext, R.string.guides_title))

        AppLocaleManager.setLanguage(AppLanguage.ENGLISH)
        assertEquals("Backup", AppLocaleManager.getString(baseContext, R.string.prefs_section_backup))
        assertEquals("Send to another device", AppLocaleManager.getString(baseContext, R.string.prefs_backup_send))
        assertEquals("Preferences", AppLocaleManager.getString(baseContext, R.string.prefs_title))
    }

    @Test
    fun readerPreferencesStoreDefaultsToEnglishAndPersistsLanguageChoice() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ReaderPreferencesStore(context)

        assertEquals(AppLanguage.ENGLISH, store.preferences.first().appLanguage)

        store.setAppLanguage(AppLanguage.SPANISH)
        val reloadedStore = ReaderPreferencesStore(context)
        assertEquals(AppLanguage.SPANISH, reloadedStore.preferences.first().appLanguage)

        reloadedStore.setAppLanguage(AppLanguage.ENGLISH)
        assertEquals(AppLanguage.ENGLISH, store.preferences.first().appLanguage)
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
