package io.github.mgarmash.filex.api

import io.github.mgarmash.filex.api.dto.filexJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Response

/** Debug-only HTTP logger which redacts credentials before a line reaches the log sink. */
internal class RedactingLoggingInterceptor(
    private val log: (String) -> Unit,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        log("--> ${request.method} ${redactSensitiveUrl(request.url.toString())}")
        logHeaders(request.headers)

        val requestBody = request.body
        if (requestBody != null) {
            val mediaType = requestBody.contentType()
            if (isLoggableText(mediaType) && requestBody.contentLength() in 0..MAX_BODY_LOG_BYTES.toLong()) {
                val buffer = okio.Buffer()
                requestBody.writeTo(buffer)
                log(redactSensitiveJson(buffer.readUtf8()))
            } else {
                log("(request body omitted)")
            }
        }

        val response = chain.proceed(request)
        log("<-- ${response.code} ${response.message} ${request.method} ${redactSensitiveUrl(request.url.toString())}")
        logHeaders(response.headers)

        val mediaType = response.body.contentType()
        if (isLoggableText(mediaType)) {
            val text = response.peekBody(MAX_BODY_LOG_BYTES + 1L).string()
            val clipped = if (text.length > MAX_BODY_LOG_BYTES) {
                text.substring(0, MAX_BODY_LOG_BYTES) + "…"
            } else {
                text
            }
            if (clipped.isNotEmpty()) log(redactSensitiveJson(clipped))
        }
        return response
    }

    private fun logHeaders(headers: Headers) {
        for (index in 0 until headers.size) {
            val name = headers.name(index)
            val value = if (name.lowercase() in REDACTED_HEADERS) REDACTED else headers.value(index)
            log("$name: $value")
        }
    }

    private fun isLoggableText(mediaType: MediaType?): Boolean {
        if (mediaType == null) return false
        return mediaType.type == "text" || mediaType.subtype == "json" || mediaType.subtype.endsWith("+json")
    }

    private companion object {
        const val MAX_BODY_LOG_BYTES = 4096
        const val REDACTED = "██"
        val REDACTED_HEADERS = setOf("authorization", "cookie", "set-cookie")
    }
}

private val sensitiveJsonStringField = Regex(
    """("(?:token|code|verifier|password|totp)"\s*:\s*")(?:\\.|[^"\\])*(")""",
    RegexOption.IGNORE_CASE,
)
private val sensitiveQueryParameter = Regex(
    """([?&](?:token|code|verifier|password|totp)=)[^&\s]*""",
    RegexOption.IGNORE_CASE,
)

internal fun redactSensitiveJson(text: String): String {
    val parsed = runCatching { filexJson.parseToJsonElement(text) }.getOrNull()
    if (parsed != null) {
        return filexJson.encodeToString(JsonElement.serializer(), redactSensitiveFields(parsed))
    }
    return sensitiveJsonStringField.replace(text) { match ->
        match.groupValues[1] + "██" + match.groupValues[2]
    }
}

private fun redactSensitiveFields(element: JsonElement): JsonElement = when (element) {
    is JsonObject -> JsonObject(
        element.mapValues { (name, value) ->
            if (name.lowercase() in SENSITIVE_JSON_FIELDS) JsonPrimitive("██") else redactSensitiveFields(value)
        },
    )
    is JsonArray -> JsonArray(element.map(::redactSensitiveFields))
    else -> element
}

private val SENSITIVE_JSON_FIELDS = setOf("token", "code", "verifier", "password", "totp")

internal fun redactSensitiveUrl(url: String): String =
    sensitiveQueryParameter.replace(url) { match -> match.groupValues[1] + "██" }
