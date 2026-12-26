package com.pullclip.app.data.update

import com.pullclip.app.domain.model.AppRelease
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Reads GitHub's "latest release" answer. Pure Kotlin so it is tested on the JVM. */
object GitHubReleases {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The release in [body], with the APK built for the first of [abis] (the phone's processor
     * types, best first) that has one. APK names must contain the type, as the build makes them:
     * "app-arm64-v8a-release.apk". Null when [body] isn't a release.
     */
    fun parse(body: String, abis: List<String>): AppRelease? {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val tag = root.string("tag_name")?.takeIf { it.isNotBlank() } ?: return null
        val page = root.string("html_url") ?: return null
        val apks = (root["assets"] as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .mapNotNull { asset ->
                val name = asset.string("name") ?: return@mapNotNull null
                val url = asset.string("browser_download_url") ?: return@mapNotNull null
                (name to url).takeIf { name.endsWith(".apk", ignoreCase = true) }
            }
        val apk = abis.firstNotNullOfOrNull { abi -> apks.firstOrNull { (name, _) -> nameHolds(name, abi) }?.second }
            // One APK for every phone (no processor type in its name).
            ?: apks.singleOrNull()?.second
        return AppRelease(version = tag.removePrefix("v").removePrefix("V"), pageUrl = page, downloadUrl = apk)
    }

    /** [abi] as a whole word of [name], so "x86" doesn't pick "app-x86_64-release.apk". */
    private fun nameHolds(name: String, abi: String) =
        Regex("(^|[^A-Za-z0-9_])" + Regex.escape(abi) + "($|[^A-Za-z0-9_])").containsMatchIn(name)

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
}
