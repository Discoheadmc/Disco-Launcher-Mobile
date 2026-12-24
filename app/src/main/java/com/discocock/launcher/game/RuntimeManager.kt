package com.discocock.launcher.game

import android.os.Build
import com.discocock.launcher.util.JsonFiles
import com.discocock.launcher.util.LauncherPaths
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.NetFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException

@Serializable
data class InstalledRuntime(
    val name: String,
    val dirName: String,
    /** Path of the java binary, relative to the runtime dir. */
    val javaBinary: String,
    val version: String = "",
)

@Serializable
data class RuntimeCatalogEntry(
    val name: String,
    val url: String,
    val javaBinary: String,
    val version: String = "",
)

/**
 * Shared runtime catalog — PojavLauncherTeam's android-openjdk JRE builds
 * (verified release assets; the tarballs extract to `bin/java`, `lib/…`).
 * Custom packages can override the java path via the custom URL flow.
 */
val RUNTIME_CATALOG: List<RuntimeCatalogEntry> = listOf(
    RuntimeCatalogEntry(
        name = "jre17-arm64",
        version = "JRE 17 · android arm64",
        url = "https://github.com/PojavLauncherTeam/android-openjdk-build-multiarch/releases/download/jre17-ec28559/jre17-arm64-20210825-release.tar.xz",
        javaBinary = "bin/java",
    ),
    RuntimeCatalogEntry(
        name = "jre17-arm",
        version = "JRE 17 · android arm (32-bit)",
        url = "https://github.com/PojavLauncherTeam/android-openjdk-build-multiarch/releases/download/jre17-ec28559/jre17-arm-20210914-release.tar.xz",
        javaBinary = "bin/java",
    ),
    RuntimeCatalogEntry(
        name = "jre17-x86_64",
        version = "JRE 17 · android x86_64",
        url = "https://github.com/PojavLauncherTeam/android-openjdk-build-multiarch/releases/download/jre17-ec28559/jre17-x86_64-20210825-release.tar.xz",
        javaBinary = "bin/java",
    ),
)

@Serializable
private data class RuntimeStore(
    val runtimes: List<InstalledRuntime> = emptyList(),
)

/**
 * Downloads, extracts and manages Java runtime packages (.zip or .tar.xz,
 * e.g. PojavLauncherTeam's openjdk builds for Android). The launch flow boots
 * the java binary from here via a plain process (Phase 2 moves to JNI).
 */
class RuntimeManager(private val paths: LauncherPaths) {

    sealed interface RuntimeProgress {
        data object Idle : RuntimeProgress
        data class Working(val stage: String, val downloaded: Long, val total: Long) : RuntimeProgress
        data class Done(val message: String) : RuntimeProgress
        data class Failed(val message: String) : RuntimeProgress
    }

    private val mutex = Mutex()
    private val storeFile get() = File(paths.root, "runtimes.json")

    private val _runtimes = MutableStateFlow<List<InstalledRuntime>>(emptyList())
    val runtimes: StateFlow<List<InstalledRuntime>> = _runtimes.asStateFlow()

    private val _progress = MutableStateFlow<RuntimeProgress>(RuntimeProgress.Idle)
    val progress: StateFlow<RuntimeProgress> = _progress.asStateFlow()

    suspend fun load() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val store = JsonFiles.read(storeFile, RuntimeStore())
                // Drop entries whose java binary is missing (e.g. records from an
                // old layout/location) so they get re-installed automatically.
                val valid = store.runtimes.filter { javaBinaryFile(it).exists() }
                if (valid.size != store.runtimes.size) {
                    JsonFiles.write(storeFile, RuntimeStore(valid))
                }
                _runtimes.value = valid
            }
        }
    }

    suspend fun install(
        entry: RuntimeCatalogEntry,
        onProgress: (stage: String, downloaded: Long, total: Long) -> Unit = { _, _, _ -> },
    ): Result<InstalledRuntime> = withContext(Dispatchers.IO) {
        try {
            _progress.value = RuntimeProgress.Working(Loc.t("İndiriliyor", "Downloading"), 0, 0)
            val archive = File(paths.runtimesDir, "tmp-${System.currentTimeMillis()}.pkg")
            NetFiles.download(entry.url, archive) { downloaded, total ->
                val stage = Loc.t("İndiriliyor", "Downloading")
                onProgress(stage, downloaded, total)
                _progress.value = RuntimeProgress.Working(stage, downloaded, total)
            }
            val target = File(paths.runtimesDir, entry.name)
            if (!isSafeName(entry.name) || !isInside(paths.runtimesDir, target)) {
                throw IOException(
                    Loc.t("Geçersiz runtime adı: ${entry.name}", "Invalid runtime name: ${entry.name}"),
                )
            }
            target.deleteRecursively()
            target.mkdirs()
            val extractStage = Loc.t("Ayıklanıyor", "Extracting")
            _progress.value = RuntimeProgress.Working(extractStage, 0, 1)
            onProgress(extractStage, 0, 1)
            when {
                entry.url.endsWith(".zip", ignoreCase = true) ->
                    NetFiles.unzip(archive, target)
                entry.url.endsWith(".tar.xz", ignoreCase = true) ||
                    entry.url.endsWith(".txz", ignoreCase = true) ->
                    untarXz(archive, target)
                else -> throw IOException(
                    Loc.t(
                        "Desteklenmeyen arşiv türü: ${entry.url.substringAfterLast('/')}",
                        "Unsupported archive type: ${entry.url.substringAfterLast('/')}",
                    ),
                )
            }
            archive.delete()

            val runtime = InstalledRuntime(
                name = entry.name,
                dirName = entry.name,
                javaBinary = entry.javaBinary,
                version = entry.version,
            )
            mutex.withLock {
                val current = JsonFiles.read(storeFile, RuntimeStore())
                val next = RuntimeStore(current.runtimes.filterNot { it.name == entry.name } + runtime)
                JsonFiles.write(storeFile, next)
                _runtimes.value = next.runtimes
            }
            _progress.value = RuntimeProgress.Done(Loc.t("${entry.name} kuruldu", "Installed ${entry.name}"))
            Result.success(runtime)
        } catch (e: CancellationException) {
            _progress.value = RuntimeProgress.Failed(Loc.t("İndirme durduruldu", "Download stopped"))
            throw e
        } catch (e: Exception) {
            _progress.value = RuntimeProgress.Failed(
                e.message ?: Loc.t("Runtime kurulumu başarısız", "Runtime installation failed"),
            )
            Result.failure(e)
        }
    }

    /**
     * Makes sure a JRE is installed: returns the existing/preferred runtime,
     * or automatically downloads the device-recommended package when none is
     * present. Called by the instance-creation flow.
     */
    suspend fun ensureRuntimeInstalled(preferredName: String = ""): Result<InstalledRuntime> =
        withContext(Dispatchers.IO) {
            val existing = activeRuntime(preferredName)
            if (existing != null) return@withContext Result.success(existing)
            val entry = recommendedEntryForDevice()
                ?: return@withContext Result.failure(
                    IllegalStateException(
                        Loc.t(
                            "Cihaz mimarisi için otomatik JRE paketi bulunamadı — Runtime ekranından elle kur",
                            "No automatic JRE package found for this device architecture — install one manually from the Runtime screen",
                        ),
                    ),
                )
            install(entry)
        }

    /** Picks the catalog entry matching the device's primary ABI. */
    fun recommendedEntryForDevice(): RuntimeCatalogEntry? {
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: return null
        return when {
            abi.contains("arm64") -> RUNTIME_CATALOG.firstOrNull { it.name == "jre17-arm64" }
            abi.contains("armeabi") -> RUNTIME_CATALOG.firstOrNull { it.name == "jre17-arm" }
            abi.contains("x86_64") || abi.contains("x86") ->
                RUNTIME_CATALOG.firstOrNull { it.name == "jre17-x86_64" }
            else -> null
        }
    }

    suspend fun remove(name: String) {
        if (!isSafeName(name)) return
        val target = File(paths.runtimesDir, name)
        if (!isInside(paths.runtimesDir, target)) return
        withContext(Dispatchers.IO) {
            target.deleteRecursively()
            mutex.withLock {
                val current = JsonFiles.read(storeFile, RuntimeStore())
                val next = RuntimeStore(current.runtimes.filterNot { it.name == name })
                JsonFiles.write(storeFile, next)
                _runtimes.value = next.runtimes
            }
        }
    }

    /** Runtime names double as directory names: restrict to a safe single path segment. */
    private fun isSafeName(name: String): Boolean {
        val n = name.trim()
        return n.isNotEmpty() && n.length <= 64 && n != "." && n != ".." && n.matches(SAFE_NAME)
    }

    private fun isInside(root: File, candidate: File): Boolean {
        val prefix = root.canonicalPath + File.separator
        return candidate.canonicalPath.startsWith(prefix)
    }

    /**
     * The runtime used for launches: the preferred one when set and installed,
     * otherwise the first installed.
     */
    fun activeRuntime(preferredName: String = ""): InstalledRuntime? {
        val list = _runtimes.value
        if (preferredName.isNotBlank()) {
            list.firstOrNull { it.name == preferredName }?.let { return it }
        }
        return list.firstOrNull()
    }

    fun javaBinaryFile(runtime: InstalledRuntime): File {
        val root = File(paths.runtimesDir, runtime.dirName)
        val candidate = File(root, runtime.javaBinary)
        val file = if (runtime.dirName == runtime.name && isInside(paths.runtimesDir, root) &&
            runtime.javaBinary.isNotBlank() && isInside(root, candidate)
        ) {
            candidate
        } else {
            File(root, "bin/java")
        }
        if (file.exists()) file.setExecutable(true)
        return file
    }

    private fun untarXz(archive: File, target: File) {
        val targetRoot = target.canonicalPath
        val targetPrefix = targetRoot + File.separator
        TarArchiveInputStream(
            XZCompressorInputStream(BufferedInputStream(FileInputStream(archive))),
        ).use { tar ->
            var entry = tar.nextTarEntry
            while (entry != null) {
                val out = File(target, entry.name)
                val outCanonical = out.canonicalPath
                if (outCanonical != targetRoot && !outCanonical.startsWith(targetPrefix)) {
                    throw IOException(
                        Loc.t("Arşiv girişi hedef dışına çıkıyor: ${entry.name}", "Archive entry escapes target: ${entry.name}"),
                    )
                }
                when {
                    entry.isDirectory -> out.mkdirs()
                    // Symbolic links: recreate them (JRE trees rely on them
                    // for lib/server, lib/jli, ...); fall back to a copy.
                    entry.isSymbolicLink -> {
                        val linkTarget = entry.linkName
                        out.parentFile?.mkdirs()
                        if (out.exists()) out.delete()
                        try {
                            java.nio.file.Files.createSymbolicLink(
                                out.toPath(),
                                java.nio.file.Paths.get(linkTarget),
                            )
                        } catch (e: Exception) {
                            val resolved = File(out.parentFile, linkTarget)
                            if (resolved.exists()) resolved.copyTo(out, overwrite = true)
                        }
                    }
                    else -> {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { tar.copyTo(it) }
                    }
                }
                entry = tar.nextTarEntry
            }
        }
        // The java launcher and its helpers must be executable.
        File(target, "bin").takeIf { it.isDirectory }?.listFiles()?.forEach {
            if (it.isFile) it.setExecutable(true, false)
        }
    }

    companion object {
        private val SAFE_NAME = Regex("^[A-Za-z0-9._-]+$")
    }
}
