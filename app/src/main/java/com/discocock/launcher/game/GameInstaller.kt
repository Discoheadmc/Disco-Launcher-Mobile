package com.discocock.launcher.game

import com.discocock.launcher.net.MojangApi
import com.discocock.launcher.util.JsonFiles
import com.discocock.launcher.util.LauncherPaths
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.NetFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** Metadata stored next to an installed version, consumed by the launch flow. */
@Serializable
data class InstalledVersionInfo(
    val versionId: String,
    val mainClass: String,
    val assetIndexId: String,
    /** Parent vanilla version id for loader profiles (Fabric/Forge/NeoForge); empty for vanilla installs. */
    val inheritsFrom: String = "",
    /**
     * Maven-style relative paths (under `libraries/`) of this version's own library jars —
     * the launch classpath is built from exactly these, never from the whole shared libraries dir.
     */
    val libraries: List<String> = emptyList(),
    /**
     * Loader profile JVM arguments (Forge/NeoForge `arguments.jvm`, may contain
     * `${library_directory}` / `${classpath_separator}` / `${version_name}` placeholders).
     */
    val jvmArgs: List<String> = emptyList(),
    /** Loader profile game arguments (Forge/NeoForge `arguments.game`), appended after the vanilla args. */
    val gameArgs: List<String> = emptyList(),
)

class GameInstaller(private val paths: LauncherPaths, private val mojang: MojangApi) {

    sealed interface Progress {
        data object Idle : Progress
        data class Working(val stage: String, val current: Int, val total: Int) : Progress
        data class Done(val message: String) : Progress
        data class Failed(val message: String) : Progress
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val _progress = MutableStateFlow<Progress>(Progress.Idle)
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    /**
     * Installs a vanilla version: client jar, libraries and (optionally) assets.
     * Libraries and assets are fetched in parallel (small files dominate, so
     * latency — not bandwidth — is the bottleneck). Already-downloaded files are
     * verified by size/content hash and skipped, so a stopped install resumes.
     */
    suspend fun installVanilla(
        versionId: String,
        versionUrl: String? = null,
        includeAssets: Boolean = true,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val url = versionUrl
                ?: mojang.versionManifest().firstOrNull { it.id == versionId }?.url
                ?: throw IOException(Loc.t("$versionId manifestte bulunamadı", "Version $versionId not found in manifest"))

            _progress.value = Progress.Working(Loc.t("Sürüm bilgisi alınıyor", "Fetching version info"), 0, 1)
            val versionJson = mojang.versionJson(url)
            val versionDir = File(paths.versionsDir, versionId)

            // 1. Client jar
            val clientDownload = versionJson["downloads"]?.jsonObject?.get("client")?.jsonObject
            val clientUrl = clientDownload?.get("url")?.jsonPrimitive?.content
                ?: throw IOException(Loc.t("Sürüm JSON'unda client jar bağlantısı yok", "No client jar URL in version JSON"))
            val clientSize = clientDownload?.get("size")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
            val clientJar = File(versionDir, "$versionId.jar")
            _progress.value = Progress.Working("Client jar", 0, 1)
            if (!(clientJar.exists() && clientSize > 0L && clientJar.length() == clientSize)) {
                NetFiles.download(clientUrl, clientJar) { downloaded, total ->
                    val totalBytes = if (total > 0) total else clientSize
                    if (totalBytes > 0) {
                        val pct = (downloaded * 100 / totalBytes).toInt()
                        _progress.value = Progress.Working(Loc.t("Client jar indiriliyor", "Downloading client jar"), pct, 100)
                    }
                }
            }

            // 2. Libraries (artifact jars only; native libs come from the bundled LWJGL fork)
            val libraries = versionJson["libraries"]?.jsonArray ?: JsonArray(emptyList())
            val applicable = libraries.filter { allowedOnLinux(it.jsonObject["rules"] as? JsonArray) }
            val libJobs = mutableListOf<Pair<String, File>>()
            val seenLibs = HashSet<String>()
            val libPaths = ArrayList<String>()
            val libRootPrefix = paths.librariesDir.canonicalPath + File.separator
            var libExisting = 0
            for (lib in applicable) {
                val artifact = lib.jsonObject["downloads"]?.jsonObject?.get("artifact")?.jsonObject
                val libUrl = artifact?.get("url")?.jsonPrimitive?.content
                val libPath = artifact?.get("path")?.jsonPrimitive?.content
                if (libUrl.isNullOrBlank() || libPath.isNullOrBlank() || !seenLibs.add(libPath)) {
                    libExisting++
                    continue
                }
                // Never trust manifest-supplied paths: they must stay inside libraries/.
                val dest = File(paths.librariesDir, libPath)
                if (!dest.canonicalPath.startsWith(libRootPrefix)) {
                    android.util.Log.w("GameInstaller", "Skipping out-of-tree library path: $libPath")
                    libExisting++
                    continue
                }
                libPaths += libPath
                val libSize = artifact["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
                if (dest.exists() && dest.length() > 0L && (libSize == 0L || dest.length() == libSize)) {
                    libExisting++
                    continue
                }
                libJobs += libUrl to dest
            }
            _progress.value = Progress.Working(Loc.t("Kütüphaneler", "Libraries"), libExisting, applicable.size)
            downloadAll(libJobs, libExisting, applicable.size) { done ->
                _progress.value = Progress.Working(Loc.t("Kütüphaneler", "Libraries"), done, applicable.size)
            }

            // 3. Assets (hash-addressed, from resources.download.minecraft.net)
            val mainClass = versionJson["mainClass"]?.jsonPrimitive?.content
                ?: "net.minecraft.client.main.Main"
            val assetIndexId = versionJson["assetIndex"]?.jsonObject
                ?.get("id")?.jsonPrimitive?.content ?: "legacy"
            if (includeAssets) {
                val assetIndexUrl = versionJson["assetIndex"]?.jsonObject
                    ?.get("url")?.jsonPrimitive?.content
                if (!assetIndexUrl.isNullOrBlank()) {
                    val indexFile = File(paths.assetsDir, "indexes/$assetIndexId.json")
                    if (!indexFile.exists() || indexFile.length() == 0L) {
                        _progress.value = Progress.Working(Loc.t("Varlık dizini", "Asset index"), 0, 1)
                        NetFiles.download(assetIndexUrl, indexFile)
                    }
                    val objects = json.parseToJsonElement(indexFile.readText())
                        .jsonObject["objects"]?.jsonObject
                    val entries = objects?.values?.toList() ?: emptyList()
                    val assetJobs = mutableListOf<Pair<String, File>>()
                    val seenHashes = HashSet<String>()
                    val hashRegex = Regex("^[0-9a-fA-F]{2,64}$")
                    var existing = 0
                    for (entry in entries) {
                        val hash = entry.jsonObject["hash"]?.jsonPrimitive?.content ?: continue
                        // Hashes become path segments: only plain hex strings are acceptable.
                        if (!hashRegex.matches(hash)) continue
                        if (!seenHashes.add(hash)) {
                            existing++
                            continue
                        }
                        val dest = File(paths.assetsDir, "objects/${hash.take(2)}/$hash")
                        if (dest.exists() && dest.length() > 0L) {
                            existing++
                            continue
                        }
                        assetJobs += "https://resources.download.minecraft.net/${hash.take(2)}/$hash" to dest
                    }
                    val total = entries.size
                    _progress.value = Progress.Working(Loc.t("Varlıklar", "Assets"), existing, total)
                    downloadAll(assetJobs, existing, total) { done ->
                        if (done % 10 == 0 || done == total) {
                            _progress.value = Progress.Working(Loc.t("Varlıklar", "Assets"), done, total)
                        }
                    }
                }
            }

            JsonFiles.write(
                File(versionDir, "disco-version.json"),
                InstalledVersionInfo(versionId, mainClass, assetIndexId, libraries = libPaths),
            )
            _progress.value = Progress.Done(Loc.t("$versionId kuruldu", "Installed $versionId"))
            Result.success(clientJar)
        } catch (e: CancellationException) {
            _progress.value = Progress.Failed(Loc.t("İndirme durduruldu", "Download stopped"))
            throw e
        } catch (e: Exception) {
            _progress.value = Progress.Failed(
                e.message ?: Loc.t("Bilinmeyen hata", "Unknown error"),
            )
            Result.failure(e)
        }
    }

    /** Bounded-concurrency downloads; [onProgress] receives the completed count and is thread-safe. */
    private suspend fun downloadAll(
        items: List<Pair<String, File>>,
        alreadyDone: Int,
        total: Int,
        onProgress: (Int) -> Unit,
    ) = coroutineScope {
        if (items.isEmpty()) return@coroutineScope
        val semaphore = Semaphore(PARALLEL_DOWNLOADS)
        val done = AtomicInteger(alreadyDone)
        items.map { (url, dest) ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    NetFiles.download(url, dest)
                    onProgress(done.incrementAndGet())
                }
            }
        }.awaitAll()
    }

    suspend fun installedInfo(versionId: String): InstalledVersionInfo? = withContext(Dispatchers.IO) {
        val file = File(File(paths.versionsDir, versionId), "disco-version.json")
        if (!file.exists()) return@withContext null
        runCatching { json.decodeFromString<InstalledVersionInfo>(file.readText()) }.getOrNull()
    }

    /**
     * Simplified vanilla rule evaluation for the "linux" platform: unconditional
     * and linux rules apply (last match wins), feature-gated rules are skipped.
     */
    private fun allowedOnLinux(rules: JsonArray?): Boolean {
        if (rules == null || rules.isEmpty()) return true
        var allowed = false
        for (rule in rules) {
            val obj = rule.jsonObject
            val action = obj["action"]?.jsonPrimitive?.content ?: continue
            if (obj["features"] != null) continue
            val os = (obj["os"] as? JsonObject)?.get("name")?.jsonPrimitive?.content
            if (os == null || os == "linux") {
                allowed = action == "allow"
            }
        }
        return allowed
    }

    companion object {
        private const val PARALLEL_DOWNLOADS = 8
    }
}
