package io.github.mgarmash.filex.data.diagnostics

/** Redacts credentials and local content references before diagnostics text is written anywhere. */
object Redactor {
    private const val REDACTED = "██"

    private val bearerToken = Regex(
        """(?i)\b(bearer\s+)[A-Za-z0-9._~+/=-]{8,}""",
    )
    private val sixtyFourHexToken = Regex(
        """(?<![0-9a-fA-F])[0-9a-fA-F]{64}(?![0-9a-fA-F])""",
    )
    private val sensitiveAssignment = Regex(
        """(?i)\b((?:pin|code|token|verifier|password|session)\s*=)[^\s&]+""",
    )
    private val sensitiveJsonField = Regex(
        """(?i)("(?:pin|code|token|verifier|password|session|authorization|secret|auth)"\s*:\s*")(?:\\.|[^"\\])*(")""",
    )
    private val authorizationHeader = Regex(
        """(?i)\b(authorization\s*:\s*)[^\r\n]+""",
    )
    private val contentUri = Regex(
        """content://[^\s"')]+""",
    )

    fun redact(text: String): String {
        var out = text
        out = bearerToken.replace(out) { match -> match.groupValues[1] + REDACTED }
        out = sixtyFourHexToken.replace(out, REDACTED)
        out = sensitiveAssignment.replace(out) { match -> match.groupValues[1] + REDACTED }
        out = sensitiveJsonField.replace(out) { match ->
            match.groupValues[1] + REDACTED + match.groupValues[2]
        }
        out = authorizationHeader.replace(out) { match -> match.groupValues[1] + REDACTED }
        out = contentUri.replace(out, "content://$REDACTED")
        return out
    }
}
