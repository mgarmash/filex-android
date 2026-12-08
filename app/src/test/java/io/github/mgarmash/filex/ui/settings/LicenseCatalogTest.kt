package io.github.mgarmash.filex.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class LicenseCatalogTest {
    @Test
    fun licenseeArtifactsBecomeSortedDisplayEntries() {
        val entries = parseLicenseeArtifacts(
            """
            [
              {
                "groupId": "com.example",
                "artifactId": "zeta",
                "version": "2.0",
                "name": "Zeta",
                "spdxLicenses": [
                  {
                    "identifier": "MIT",
                    "name": "MIT License",
                    "url": "https://example.test/mit"
                  }
                ]
              },
              {
                "groupId": "com.example",
                "artifactId": "alpha",
                "version": "1.0",
                "name": "Alpha",
                "unknownLicenses": [
                  {
                    "name": "Custom",
                    "url": "https://example.test/custom"
                  }
                ]
              }
            ]
            """.trimIndent(),
        )

        assertEquals(listOf("Alpha", "Zeta"), entries.map { it.name })
        assertEquals("Custom", entries[0].license)
        assertEquals("https://example.test/custom", entries[0].url)
        assertEquals("com.example:alpha:1.0", entries[0].coordinates)
        assertEquals("MIT License", entries[1].license)
    }
}
