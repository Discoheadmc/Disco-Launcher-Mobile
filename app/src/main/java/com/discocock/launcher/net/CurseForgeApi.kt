package com.discocock.launcher.net

import com.discocock.launcher.data.SettingsRepository
import com.discocock.launcher.util.Loc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

@Serializable
data class CurseForgeMod(
    val id: Int,
    val name: String,
    val summary: String = "",
    val downloadCount: Long = 0,
)

@Serializable
data class CurseForgeFile(
    val modId: Int,
    val fileId: Int,
    val fileName: String,
    val downloadUrl: String,
)

@Serializable
private data class CurseForgeSearchResponse(
    val data: List<CurseForgeMod> = emptyList(),
)

@Serializable
private data class CurseForgeFileDto(
    val id: Int = 0,
    val modId: Int = 0,
    val fileName: String = "",
    val releaseType: Int = 0,
    val fileDate: String = "",
    val gameVersions: List<String> = emptyList(),
    val downloadUrl: String? = null,
)

@Serializable
private data class CurseForgeFilesResponse(
    val data: List<CurseForgeFileDto> = emptyList(),
)

/**
 * CurseForge v1 API client (official Eternal API). Requires the user's own
 * API key, entered in Settings (console.curseforge.com). Modrinth stays
 * key-less; CurseForge search/install is disabled while the key is blank.
 */
class CurseForgeApi(private val settings: SettingsRepository) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun searchMods(
        query: String,
        gameVersion: String,
        loader: String,
        limit: Int = 20,
    ): List<CurseForgeMod> = withContext(Dispatchers.IO) {
        val apiKey = requireApiKey()
        val params = buildString {
            append("gameId=432")
            append("&classId=6")
            if (gameVersion.isNotBlank()) append("&gameVersion=${encode(gameVersion)}")
            modLoaderType(loader)?.let { append("&modLoaderType=$it") }
            append("&searchFilter=${encode(query)}")
            append("&sortField=2&sortOrder=desc")
            append("&pageSize=${limit.coerceIn(1, 50)}")
        }
        val body = get("$BASE_URL/mods/search?$params", apiKey)
        json.decodeFromString<CurseForgeSearchResponse>(body).data
    }

    suspend fun latestFile(
        modId: Int,
        gameVersion: String,
        loader: String,
    ): CurseForgeFile? = withContext(Dispatchers.IO) {
        val apiKey = requireApiKey()
        val params = buildString {
            if (gameVersion.isNotBlank()) append("gameVersion=${encode(gameVersion)}&")
            modLoaderType(loader)?.let { append("modLoaderType=$it&") }
            append("pageSize=50")
        }
        val body = get("$BASE_URL/mods/$modId/files?$params", apiKey)
        val files = json.decodeFromString<CurseForgeFilesResponse>(body).data
        val mc = gameVersion.lowercase(Locale.ROOT)
        val loaderKey = loader.trim().lowercase(Locale.ROOT)

        // Newest first so the first match is the freshest upload.
        val sorted = files
            .filter { it.id > 0 && it.fileName.isNotBlank() }
            .sortedByDescending { it.fileDate }

        val mcCompatible = sorted.filter { file ->
            mc.isBlank() || file.gameVersions.any { it.equals(mc, ignoreCase = true) }
        }
        // Prefer files explicitly tagged with the instance's loader; fall back
        // to the API's modLoaderType-filtered list when no tag is present.
        val loaderCompatible = if (loaderKey.isBlank()) {
            mcCompatible
        } else {
            mcCompatible.filter { file ->
                file.gameVersions.any { it.equals(loaderKey, ignoreCase = true) }
            }.ifEmpty { mcCompatible }
        }
        val chosen = loaderCompatible.firstOrNull { it.releaseType == 1 }
            ?: loaderCompatible.firstOrNull()
            ?: return@withContext null
        val url = chosen.downloadUrl?.takeIf { it.isNotBlank() }
            ?: fallbackUrl(chosen.id, chosen.fileName)
        CurseForgeFile(
            modId = chosen.modId.takeIf { it > 0 } ?: modId,
            fileId = chosen.id,
            fileName = chosen.fileName,
            downloadUrl = url,
        )
    }

    private suspend fun requireApiKey(): String {
        val key = settings.curseForgeApiKey.first().trim()
        if (key.isBlank()) {
            throw IOException(
                Loc.t(
                    "CurseForge API anahtarı Ayarlar'da girilmeli",
                    "CurseForge API key must be entered in Settings",
                ),
            )
        }
        return key
    }

    private fun get(url: String, apiKey: String): String {
        val request = Request.Builder()
            .url(url)
            .header("x-api-key", apiKey)
            .header("Accept", "application/json")
            .header("User-Agent", Http.USER_AGENT)
            .build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val detail = response.body?.string()?.take(200).orEmpty()
                throw IOException(
                    "CurseForge HTTP ${response.code}" + if (detail.isNotBlank()) ": $detail" else "",
                )
            }
            return response.body?.string() ?: throw IOException(Loc.t("Boş yanıt: $url", "Empty response: $url"))
        }
    }

    private fun modLoaderType(loader: String): Int? = when (loader.trim().lowercase(Locale.ROOT)) {
        "fabric" -> 4
        "forge" -> 1
        "neoforge" -> 6
        else -> null
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun fallbackUrl(fileId: Int, fileName: String): String {
        val encodedName = encode(fileName)
        return "https://mediafilez.forgecdn.net/files/${fileId / 1000}/${fileId % 1000}/$encodedName"
    }

    private companion object {
        const val BASE_URL = "https://api.curseforge.com/v1"
    }
}
