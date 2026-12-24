package com.discocock.launcher.net

import com.discocock.launcher.util.Loc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.IOException

data class ManifestVersion(
    val id: String,
    val type: String,
    val url: String,
    val releaseTime: String,
)

/** Mojang piston-meta access: version manifest + per-version JSON. */
class MojangApi {

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cachedManifest: Pair<Long, List<ManifestVersion>>? = null

    /**
     * The version manifest changes rarely; cache it for 10 minutes so screens
     * and dialogs don't refetch it every time one opens.
     */
    suspend fun versionManifest(force: Boolean = false): List<ManifestVersion> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cachedManifest?.let { (at, list) ->
            if (!force && now - at < MANIFEST_TTL_MS) return@withContext list
        }
        val body = get("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")
        val root = json.parseToJsonElement(body).jsonObject
        val versions = root["versions"]?.jsonArray ?: JsonArray(emptyList())
        val parsed = versions.mapNotNull { element ->
            val obj = element.jsonObject
            val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
            ManifestVersion(
                id = id,
                type = obj["type"]?.jsonPrimitive?.content ?: "release",
                url = obj["url"]?.jsonPrimitive?.content ?: "",
                releaseTime = obj["releaseTime"]?.jsonPrimitive?.content ?: "",
            )
        }
        cachedManifest = now to parsed
        parsed
    }

    suspend fun versionJson(versionUrl: String): JsonObject = withContext(Dispatchers.IO) {
        json.parseToJsonElement(get(versionUrl)).jsonObject
    }

    private fun get(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", Http.USER_AGENT).build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}: $url")
            return response.body?.string() ?: throw IOException(Loc.t("Boş yanıt: $url", "Empty response: $url"))
        }
    }

    companion object {
        private const val MANIFEST_TTL_MS = 10 * 60 * 1000L
    }
}
