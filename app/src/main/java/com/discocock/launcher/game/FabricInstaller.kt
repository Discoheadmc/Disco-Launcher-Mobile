package com.discocock.launcher.game

import com.discocock.launcher.net.Http
import com.discocock.launcher.util.JsonFiles
import com.discocock.launcher.util.LauncherPaths
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.NetFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * Installs Fabric loader profiles from meta.fabricmc.net: resolves the loader
 * version, downloads the profile's Maven libraries into [LauncherPaths.librariesDir]
 * (picked up automatically on the launch classpath) and writes the profile
 * marker (`versions/<profileId>/disco-version.json`) that points at the vanilla
 * parent version for the client jar and asset index.
 */
class FabricInstaller(
    private val paths: LauncherPaths,
    private val installer: GameInstaller,
) {

    private val json = Json { ignoreUnknownKeys = true }

    fun profileId(loaderVersion: String, mcVersion: String) = "fabric-loader-$loaderVersion-$mcVersion"

    /** Latest loader version for [mcVersion], preferring the stable channel. */
    suspend fun latestLoaderVersion(mcVersion: String): String? = withContext(Dispatchers.IO) {
        val body = get("$META_BASE/v2/versions/loader/$mcVersion")
        val loaders = json.parseToJsonElement(body).jsonArray.mapNotNull { element ->
            (element as? JsonObject)?.get("loader") as? JsonObject
        }
        val stable = loaders.firstOrNull { (it["stable"] as? JsonPrimitive)?.booleanOrNull == true }
        val chosen = stable ?: loaders.firstOrNull()
        ((chosen?.get("version")) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

    /**
     * Installs Fabric for [mcVersion]. The vanilla parent must already be
     * installed (its `disco-version.json` supplies the asset index).
     *
     * @return the loader version that was installed.
     */
    suspend fun installFabric(
        mcVersion: String,
        loaderVersion: String? = null,
        onProgress: (String) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val baseInfo = installer.installedInfo(mcVersion)
                ?: throw IOException(Loc.t("Önce ana sürüm ($mcVersion) kurulmalı", "Install the base version ($mcVersion) first"))

            val loader = loaderVersion?.takeIf { it.isNotBlank() }
                ?: latestLoaderVersion(mcVersion)
                ?: throw IOException(Loc.t("$mcVersion için Fabric yükleyici bulunamadı", "No Fabric loader found for $mcVersion"))

            onProgress(Loc.t("Fabric profili alınıyor", "Fetching Fabric profile"))
            val profile = json.parseToJsonElement(
                get("$META_BASE/v2/versions/loader/$mcVersion/$loader/profile/json"),
            ).jsonObject
            val profileId = profileId(loader, mcVersion)
            val mainClass = profile["mainClass"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: "net.fabricmc.loader.impl.launch.knot.KnotClient"

            // Libraries live in the shared Maven-style library tree.
            val libraries = profile["libraries"]?.jsonArray ?: JsonArray(emptyList())
            val libRoot = paths.librariesDir
            val libRootPath = libRoot.canonicalPath + File.separator
            var done = 0
            val seen = HashSet<String>(baseInfo.libraries)
            val profileLibPaths = ArrayList<String>()
            for (element in libraries) {
                val obj = element as? JsonObject ?: continue
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: continue
                val path = mavenPath(name) ?: continue
                if (!seen.add(path)) continue
                profileLibPaths += path
                done++
                val dest = File(libRoot, path)
                if (!dest.canonicalPath.startsWith(libRootPath)) {
                    throw IOException(Loc.t("Fabric kütüphanesi hedef dışına çıkıyor: $name", "Fabric library path escapes target: $name"))
                }
                onProgress(Loc.t("Fabric kütüphaneleri $done/${libraries.size}", "Fabric libraries $done/${libraries.size}"))
                if (dest.exists() && dest.length() > 0L) continue
                val base = obj["url"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_MAVEN
                val url = (if (base.endsWith("/")) base else "$base/") + path
                NetFiles.download(url, dest)
            }

            // No jar is written into the profile dir: EngineLauncher uses the parent's jar.
            JsonFiles.write(
                File(File(paths.versionsDir, profileId), "disco-version.json"),
                InstalledVersionInfo(
                    versionId = profileId,
                    mainClass = mainClass,
                    assetIndexId = baseInfo.assetIndexId,
                    inheritsFrom = mcVersion,
                    // The launch classpath needs the parent version's libraries AND the profile's own.
                    libraries = baseInfo.libraries + profileLibPaths,
                ),
            )
            onProgress(Loc.t("Fabric $loader hazır", "Fabric $loader ready"))
            Result.success(loader)
        } catch (e: CancellationException) {
            onProgress(Loc.t("İndirme durduruldu", "Download stopped"))
            throw e
        } catch (e: Exception) {
            val message = e.message ?: Loc.t("Fabric kurulumu başarısız", "Fabric installation failed")
            onProgress(message)
            Result.failure(e)
        }
    }

    /**
     * "group:artifact:version[:classifier][@ext]" -> Maven repository relative
     * path ("group/path/artifact/version/artifact-version[-classifier].ext").
     */
    private fun mavenPath(name: String): String? {
        val coord = name.substringBefore('@')
        val ext = name.substringAfter('@', "jar").ifBlank { "jar" }
        val parts = coord.split(':')
        if (parts.size < 3) return null
        val group = parts[0].takeIf { it.isNotBlank() } ?: return null
        val artifact = parts[1].takeIf { it.isNotBlank() } ?: return null
        val version = parts[2].takeIf { it.isNotBlank() } ?: return null
        val classifier = parts.getOrNull(3)?.takeIf { it.isNotBlank() }
        val file = buildString {
            append(artifact).append('-').append(version)
            if (classifier != null) append('-').append(classifier)
            append('.').append(ext)
        }
        return group.replace('.', '/') + "/" + artifact + "/" + version + "/" + file
    }

    private fun get(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", Http.USER_AGENT).build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}: $url")
            return response.body?.string() ?: throw IOException(Loc.t("Boş yanıt: $url", "Empty response: $url"))
        }
    }

    companion object {
        private const val META_BASE = "https://meta.fabricmc.net"
        private const val DEFAULT_MAVEN = "https://maven.fabricmc.net/"
    }
}
