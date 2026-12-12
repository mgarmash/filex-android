package io.github.mgarmash.filex.ui.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextPreviewFormatterTest {
    @Test
    fun validJsonIsValidatedAndPrettyPrinted() {
        val source = """{"b":1,"a":[true,null],"s":"x"}"""

        val prepared = TextPreviewFormatter.prepare(source, "application/json")

        assertEquals(true, prepared.jsonValidation?.valid)
        assertEquals(
            """
            {
              "b": 1,
              "a": [
                true,
                null
              ],
              "s": "x"
            }
            """.trimIndent(),
            prepared.displayText,
        )
    }

    @Test
    fun jsonPrimitivesAreValidJson() {
        val prepared = TextPreviewFormatter.prepare("\"value\"", "application/json")

        assertEquals(true, prepared.jsonValidation?.valid)
        assertEquals("\"value\"", prepared.displayText)
    }

    @Test
    fun invalidJsonIsReportedAndLeftUnchanged() {
        val source = """{"broken": [1,}"""

        val prepared = TextPreviewFormatter.prepare(source, "application/json")

        assertEquals(false, prepared.jsonValidation?.valid)
        assertEquals(source, prepared.displayText)
        assertEquals(source, prepared.sourceText)
    }

    @Test
    fun nonstandardTextJsonIsFormatted() {
        val prepared = TextPreviewFormatter.prepare("{\"a\":1}", "text/json")

        assertEquals(true, prepared.jsonValidation?.valid)
        assertEquals("{\n  \"a\": 1\n}", prepared.displayText)
    }

    @Test
    fun jsonSuffixMimeTypesAreFormatted() {
        val prepared = TextPreviewFormatter.prepare("{\"a\":1}", "application/problem+json")

        assertEquals(true, prepared.jsonValidation?.valid)
        assertEquals("{\n  \"a\": 1\n}", prepared.displayText)
    }

    @Test
    fun nonJsonTextHasNoJsonValidationState() {
        val source = "plain\n text "

        val prepared = TextPreviewFormatter.prepare(source, "text/plain")

        assertNull(prepared.jsonValidation)
        assertEquals(source, prepared.displayText)
    }
}
