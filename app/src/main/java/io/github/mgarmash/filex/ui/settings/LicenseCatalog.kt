package io.github.mgarmash.filex.ui.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class LicenseEntry(
    val name: String,
    val license: String,
    val url: String?,
    val coordinates: String,
)

fun parseLicenseeArtifacts(raw: String): List<LicenseEntry> {
    val root = Json.parseToJsonElement(raw)
    val array = when (root) {
        is JsonArray -> root
        is JsonObject -> (root["artifacts"] as? JsonArray) ?: return emptyList()
        else -> return emptyList()
    }
    return array.mapNotNull { element ->
        val item = element as? JsonObject ?: return@mapNotNull null
        val group = item.string("groupId").orEmpty()
        val artifact = item.string("artifactId").orEmpty()
        val version = item.string("version").orEmpty()
        val coordinates = listOf(group, artifact, version).filter { it.isNotEmpty() }.joinToString(":")
        val spdx = (item["spdxLicenses"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.firstOrNull()
        val unknown = (item["unknownLicenses"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.firstOrNull()
        val license = spdx?.string("name")
            ?: spdx?.string("identifier")
            ?: unknown?.string("name")
            ?: "Unknown"
        val url = spdx?.string("url")
            ?: unknown?.string("url")
            ?: (item["scm"] as? JsonObject)?.string("url")
        LicenseEntry(
            name = item.string("name")?.takeUnless { it.isBlank() }
                ?: artifact.takeUnless { it.isBlank() }
                ?: coordinates,
            license = license,
            url = url,
            coordinates = coordinates,
        )
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}

private fun JsonObject.string(name: String): String? =
    this[name]?.jsonPrimitive?.takeIf { it.isString }?.content
