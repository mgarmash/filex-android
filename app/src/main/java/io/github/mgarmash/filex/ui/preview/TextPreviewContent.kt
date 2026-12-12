package io.github.mgarmash.filex.ui.preview

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

data class JsonValidation(
    val valid: Boolean,
)

data class TextPreviewContent(
    val sourceText: String,
    val displayText: String,
    val jsonValidation: JsonValidation?,
)

object TextPreviewFormatter {
    private val parser = Json
    private val prettyPrinter = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    fun prepare(sourceText: String, mimeType: String): TextPreviewContent {
        if (!isJsonMimeType(mimeType)) {
            return TextPreviewContent(
                sourceText = sourceText,
                displayText = sourceText,
                jsonValidation = null,
            )
        }
        val element = runCatching { parser.parseToJsonElement(sourceText) }.getOrNull()
        return if (element == null) {
            TextPreviewContent(
                sourceText = sourceText,
                displayText = sourceText,
                jsonValidation = JsonValidation(valid = false),
            )
        } else {
            TextPreviewContent(
                sourceText = sourceText,
                displayText = prettyPrinter.encodeToString(JsonElement.serializer(), element),
                jsonValidation = JsonValidation(valid = true),
            )
        }
    }

    private fun isJsonMimeType(mimeType: String): Boolean =
        mimeType == "application/json" || mimeType == "text/json" || mimeType.endsWith("+json")
}
