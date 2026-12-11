package io.github.mgarmash.filex.update

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class GitHubReleasesClientTest {
    private lateinit var server: MockWebServer

    @Before
    fun startServer() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stopServer() {
        server.shutdown()
    }

    @Test
    fun releasesRequestIsUnauthenticatedAndMapsAssets() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    [
                      {
                        "tag_name": "v0.4.0",
                        "prerelease": false,
                        "draft": false,
                        "html_url": "https://github.com/mgarmash/filex-android/releases/tag/v0.4.0",
                        "future_field": {"ignored": true},
                        "assets": [
                          {
                            "id": 11,
                            "name": "filex-0.4.0.apk",
                            "url": "${server.url("/assets/11")}",
                            "size": 12345,
                            "browser_download_url": "https://github.com/unused"
                          },
                          {
                            "id": 12,
                            "name": "filex-0.4.0.apk.sha256",
                            "url": "${server.url("/assets/12")}",
                            "size": 88
                          }
                        ]
                      }
                    ]
                    """.trimIndent(),
                ),
        )

        val releases = client().listReleases()

        assertEquals(1, releases.size)
        assertEquals("v0.4.0", releases.single().tag)
        assertEquals(2, releases.single().assets.size)
        assertEquals("filex-0.4.0.apk", releases.single().assets.first().name)
        assertEquals(server.url("/assets/11").toString(), releases.single().assets.first().apiUrl)
        val request = server.takeRequest()
        assertEquals("/repos/mgarmash/filex-android/releases?per_page=20", request.path)
        assertEquals("application/vnd.github+json", request.getHeader("Accept"))
        assertEquals("filex-android-test", request.getHeader("User-Agent"))
        assertNull(request.getHeader("Authorization"))
    }

    @Test
    fun nonSuccessReleaseResponseThrowsGitHubApiException() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("{}"))

        try {
            client().listReleases()
            fail("expected GitHubApiException")
        } catch (error: GitHubApiException) {
            assertEquals(404, error.status)
        }
    }

    @Test
    fun assetDownloadUsesOctetStreamAcceptAndStreamsBytes() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("abc123"))
        val asset = ReleaseAsset(
            id = 11L,
            name = "filex-0.4.0.apk",
            apiUrl = server.url("/assets/11").toString(),
            size = 6L,
        )
        val output = ByteArrayOutputStream()

        client().downloadAsset(asset) { input -> input.copyTo(output) }

        assertEquals("abc123", output.toString(Charsets.UTF_8.name()))
        val request = server.takeRequest()
        assertEquals("/assets/11", request.path)
        assertEquals("application/octet-stream", request.getHeader("Accept"))
        assertNull(request.getHeader("Authorization"))
    }

    @Test
    fun checksumParserAcceptsSha256sumFormat() {
        val digest = "a".repeat(64)
        assertEquals(digest, UpdateDownloadWorker.parseSha256Checksum("$digest  filex-0.4.0.apk\n"))
        assertEquals(digest, UpdateDownloadWorker.parseSha256Checksum("  $digest\nsecond line"))
        assertEquals(null, UpdateDownloadWorker.parseSha256Checksum("not-a-digest  filex.apk"))
    }

    @Test
    fun sha256HexFormatsLowercaseDigest() {
        assertTrue(ApkSignatureVerifier.sha256Hex(byteArrayOf(1, 2, 3)).matches(Regex("[0-9a-f]{64}")))
    }

    private fun client(): GitHubReleasesClient = GitHubReleasesClient(
        okHttp = OkHttpClient(),
        userAgent = "filex-android-test",
        apiBaseUrl = server.url("/"),
    )
}
