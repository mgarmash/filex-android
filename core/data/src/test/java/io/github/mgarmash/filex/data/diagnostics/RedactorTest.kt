package io.github.mgarmash.filex.data.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactorTest {
    @Test
    fun secretsInRealisticCorpusAreRedacted() {
        val hexToken = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val corpus = """
            Authorization: Bearer fx-live-token-123456789
            bearer abcdef123456789
            https://files.example/s/sharetoken?pin=482916&code=desktop-code-1&token=abc123
            login verifier=pkce-verifier-value password=hunter2 session=session-cookie
            {"token":"json-token","code":"json-code","password":"json-password"}
            $hexToken
            content://com.android.providers.downloads.documents/document/123
        """.trimIndent()

        val redacted = Redactor.redact(corpus)

        listOf(
            "fx-live-token-123456789",
            "abcdef123456789",
            "482916",
            "desktop-code-1",
            "abc123",
            "pkce-verifier-value",
            "hunter2",
            "session-cookie",
            "json-token",
            "json-code",
            "json-password",
            hexToken,
            "com.android.providers.downloads.documents",
        ).forEach { secret ->
            assertFalse("still contains $secret", redacted.contains(secret))
        }
        assertTrue(Redactor.redact("Bearer abcdef123456789").contains("Bearer ██"))
        assertTrue(redacted.contains("pin=██"))
        assertTrue(redacted.contains("content://██"))
    }

    @Test
    fun ordinaryTextIsKept() {
        val text = "sync finished: 12 uploaded, 4 downloaded"
        org.junit.Assert.assertEquals(text, Redactor.redact(text))
    }
}
