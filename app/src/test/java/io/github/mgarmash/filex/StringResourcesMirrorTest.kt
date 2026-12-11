package io.github.mgarmash.filex

import io.github.mgarmash.filex.ui.settings.AppLanguage
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringResourcesMirrorTest {
    private val resDir = File(System.getProperty("user.dir"), "src/main/res")

    @Test
    fun everyLocaleMirrorsDefaultStringAndPluralKeys() {
        val defaultResources = parseResourceFile(File(resDir, "values/strings.xml"))
        val localeFiles = localeStringFiles()

        assertTrue(
            "expected values-ru and values-tr string packs",
            localeFiles.keys.containsAll(listOf("values-ru", "values-tr")),
        )

        for ((directory, file) in localeFiles) {
            val localized = parseResourceFile(file)
            assertEquals("$directory string keys", defaultResources.strings, localized.strings)
            assertEquals("$directory plural keys", defaultResources.plurals.keys, localized.plurals.keys)
        }
    }

    @Test
    fun pluralsUseTheQuantitySetsOfTheirLanguage() {
        val expectedQuantities = mapOf(
            "values" to setOf("one", "other"),
            "values-ru" to setOf("one", "few", "many", "other"),
            "values-tr" to setOf("one", "other"),
        )

        val resourceDirectories = setOf("values") + localeStringFiles().keys
        assertEquals("every locale has an audited plural quantity set", resourceDirectories, expectedQuantities.keys)

        for ((directory, quantities) in expectedQuantities) {
            val file = File(resDir, "$directory/strings.xml")
            assertTrue("missing $directory/strings.xml", file.isFile)
            val resources = parseResourceFile(file)
            for ((name, actual) in resources.plurals) {
                assertEquals("$directory plural $name quantities", quantities, actual)
            }
        }
    }

    @Test
    fun localeConfigCoversEveryResourceLocale() {
        val configured = parseLocaleConfig(File(resDir, "xml/locales_config.xml"))
        val resourceLocales = localeStringFiles().keys.map { directoryToLocaleTag(it) }.toSet()
        assertEquals(setOf("en") + resourceLocales, configured)
    }

    @Test
    fun inAppLanguagePickerCoversEveryResourceLocale() {
        val pickerLocales = AppLanguage.entries.mapNotNull { it.languageTag }.toSet()
        val resourceLocales = localeStringFiles().keys.map { directoryToLocaleTag(it) }.toSet()
        assertEquals(setOf("en") + resourceLocales, pickerLocales)
    }

    private fun localeStringFiles(): Map<String, File> = resDir.listFiles().orEmpty()
        .filter { it.isDirectory && LOCALE_DIRECTORY.matches(it.name) }
        .mapNotNull { directory ->
            File(directory, "strings.xml").takeIf { it.isFile }?.let { directory.name to it }
        }
        .toMap()

    private fun parseResourceFile(file: File): ResourceKeys {
        val document = documentBuilder().parse(file)
        val strings = mutableSetOf<String>()
        val plurals = mutableMapOf<String, Set<String>>()
        val nodes = document.documentElement.childNodes
        for (index in 0 until nodes.length) {
            val node = nodes.item(index)
            when (node.nodeName) {
                "string" -> strings += node.attributes.getNamedItem("name").nodeValue
                "plurals" -> {
                    val quantities = mutableSetOf<String>()
                    val items = node.childNodes
                    for (itemIndex in 0 until items.length) {
                        val item = items.item(itemIndex)
                        if (item.nodeName == "item") {
                            quantities += item.attributes.getNamedItem("quantity").nodeValue
                        }
                    }
                    plurals[node.attributes.getNamedItem("name").nodeValue] = quantities
                }
            }
        }
        return ResourceKeys(strings, plurals)
    }

    private fun parseLocaleConfig(file: File): Set<String> {
        val document = documentBuilder().parse(file)
        val locales = mutableSetOf<String>()
        val nodes = document.documentElement.childNodes
        for (index in 0 until nodes.length) {
            val node = nodes.item(index)
            if (node.nodeName == "locale") {
                locales += node.attributes.getNamedItemNS(ANDROID_NAMESPACE, "name").nodeValue
            }
        }
        return locales
    }

    private fun documentBuilder() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
    }.newDocumentBuilder()

    private fun directoryToLocaleTag(directory: String): String {
        val qualifier = directory.removePrefix("values-")
        if (qualifier.startsWith("b+")) {
            return qualifier.removePrefix("b+").replace('+', '-')
        }
        return qualifier.replace("-r", "-")
    }

    private data class ResourceKeys(
        val strings: Set<String>,
        val plurals: Map<String, Set<String>>,
    )

    private companion object {
        const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
        val LOCALE_DIRECTORY = Regex(
            "values-(?:[a-z]{2,3}(?:-r[A-Za-z0-9]+)?|b\\+[a-z]{2,3}(?:\\+[A-Za-z0-9]+)*)",
        )
    }
}
