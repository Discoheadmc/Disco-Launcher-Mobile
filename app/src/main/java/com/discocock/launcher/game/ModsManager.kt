package com.discocock.launcher.game

import com.discocock.launcher.data.Instance
import com.discocock.launcher.data.InstancesRepository
import com.discocock.launcher.net.ModrinthApi
import com.discocock.launcher.net.ModrinthVersion
import com.discocock.launcher.net.ModrinthVersionFile
import com.discocock.launcher.util.LauncherPaths
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.NetFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale

data class ModEntry(
    val file: File,
    val displayName: String,
    val enabled: Boolean,
    val sizeBytes: Long,
)

/**
 * Per-instance mod folder management: list/enable/disable/delete jars and
 * install Fabric API or any Modrinth mod matching the instance's MC version.
 */
class ModsManager(
    private val paths: LauncherPaths,
    private val instances: InstancesRepository,
    private val modrinth: ModrinthApi,
) {

    /** `<instanceDir>/mods`, created on demand. */
    fun modsDir(instance: Instance): File =
        File(instances.instanceDir(instance), "mods").apply { mkdirs() }

    /**
     * Lists `.jar` (enabled) and `.jar.disabled` (disabled) files, sorted
     * case-insensitively by original name. [ModEntry.displayName] is the
     * original name without the `.disabled` / `.jar` suffix.
     */
    fun listMods(instance: Instance): List<ModEntry> {
        val files = modsDir(instance).listFiles() ?: return emptyList()
        return files
            .filter { it.isFile && (it.name.endsWith(".jar") || it.name.endsWith(".jar.disabled")) }
            .map { file ->
                val enabled = file.name.endsWith(".jar")
                ModEntry(
                    file = file,
                    displayName = displayNameOf(file.name),
                    enabled = enabled,
                    sizeBytes = file.length(),
                )
            }
            .sortedWith(compareBy({ it.displayName.lowercase(Locale.ROOT) }, { it.displayName }))
    }

    /** Renames `.jar` <-> `.jar.disabled`; returns the updated entry. */
    fun setEnabled(entry: ModEntry, enabled: Boolean): ModEntry {
        val current = entry.file
        val targetName = when {
            enabled && current.name.endsWith(".jar.disabled") -> current.name.removeSuffix(".disabled")
            !enabled && current.name.endsWith(".jar") -> current.name + ".disabled"
            else -> current.name
        }
        val target = File(current.parentFile, targetName)
        if (target.absolutePath != current.absolutePath) {
            // Stale target from an earlier crash must not block the rename.
            if (target.exists()) target.delete()
            if (!current.renameTo(target)) {
                current.copyTo(target, overwrite = true)
                current.delete()
            }
        }
        return ModEntry(
            file = target,
            displayName = displayNameOf(target.name),
            enabled = target.name.endsWith(".jar"),
            sizeBytes = target.length(),
        )
    }

    fun delete(entry: ModEntry) {
        entry.file.delete()
    }

    /** True when any Fabric API jar (enabled or disabled) is present. */
    fun isFabricApiInstalled(instance: Instance): Boolean =
        listMods(instance).any { it.displayName.lowercase(Locale.ROOT).startsWith("fabric-api") }

    suspend fun installFabricApi(
        instance: Instance,
        onProgress: (String) -> Unit = {},
    ): Result<String> = installProjectVersion(
        instance = instance,
        projectId = FABRIC_API_PROJECT,
        label = "Fabric API",
        notFoundMessage = Loc.t("Bu sürüm için Fabric API bulunamadı", "No Fabric API found for this version"),
        onProgress = onProgress,
    )

    suspend fun installMod(
        instance: Instance,
        projectId: String,
        onProgress: (String) -> Unit = {},
    ): Result<String> = installProjectVersion(
        instance = instance,
        projectId = projectId,
        label = "Mod",
        notFoundMessage = Loc.t("Bu sürüm için uyumlu mod sürümü bulunamadı", "No compatible mod version found for this version"),
        onProgress = onProgress,
    )

    /** Downloads [url] into the instance's mods folder under a sanitized `.jar` name. */
    suspend fun installFromUrl(
        instance: Instance,
        url: String,
        fileName: String,
        onProgress: (String) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            onProgress(Loc.t("Mod indiriliyor", "Downloading mod"))
            val name = downloadIntoMods(instance, url, fileName, onProgress = onProgress)
            onProgress(Loc.t("Mod kuruldu", "Mod installed"))
            Result.success(name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Copies a user-picked file into the instance's mods folder as a `.jar`. */
    suspend fun addLocalMod(
        instance: Instance,
        input: InputStream,
        fileName: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val name = sanitizeFileName(fileName)
            ?: return@withContext Result.failure(IOException(Loc.t("Geçersiz dosya adı", "Invalid file name")))
        val dir = modsDir(instance)
        val dest = File(dir, name)
        if (!dest.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
            return@withContext Result.failure(IOException(Loc.t("Geçersiz dosya yolu", "Invalid file path")))
        }
        try {
            input.use { source ->
                dest.outputStream().use { out -> source.copyTo(out) }
            }
            Result.success(name)
        } catch (e: CancellationException) {
            dest.delete()
            throw e
        } catch (e: Exception) {
            dest.delete()
            Result.failure(e)
        }
    }

    private suspend fun installProjectVersion(
        instance: Instance,
        projectId: String,
        label: String,
        notFoundMessage: String,
        onProgress: (String) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            onProgress(Loc.t("$label sürümleri alınıyor", "Fetching $label versions"))
            val version = modrinth.versions(projectId)
                .firstOrNull { instance.versionId in it.gameVersions }
                ?: return@withContext Result.failure(IOException(notFoundMessage))
            val file = pickPrimaryFile(version)
                ?: return@withContext Result.failure(
                    IOException(Loc.t("$label için indirilecek dosya bulunamadı", "No file to download found for $label")),
                )
            onProgress(Loc.t("$label indiriliyor", "Downloading $label"))
            val fileName = downloadIntoMods(instance, file.url, file.filename, label, onProgress)
            onProgress(Loc.t("$label kuruldu", "$label installed"))
            Result.success(fileName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Sanitizes [fileName], checks the destination stays inside `<instance>/mods`
     * and downloads [url] there with progress callbacks (every ~10%).
     */
    private suspend fun downloadIntoMods(
        instance: Instance,
        url: String,
        fileName: String,
        label: String = "Mod",
        onProgress: (String) -> Unit = {},
    ): String {
        val name = sanitizeFileName(fileName)
            ?: throw IOException(Loc.t("Geçersiz dosya adı: $fileName", "Invalid file name: $fileName"))
        val dir = modsDir(instance)
        val dest = File(dir, name)
        if (!dest.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
            throw IOException(Loc.t("Geçersiz dosya yolu", "Invalid file path"))
        }
        var lastPercent = 0
        NetFiles.download(url, dest) { downloaded, total ->
            if (total > 0L) {
                val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                if (percent / 10 != lastPercent / 10) {
                    lastPercent = percent
                    onProgress(Loc.t("$label indiriliyor %$percent", "Downloading $label %$percent"))
                }
            }
        }
        return name
    }

    private fun pickPrimaryFile(version: ModrinthVersion): ModrinthVersionFile? {
        val jars = version.files.filter { it.filename.endsWith(".jar", ignoreCase = true) }
        return jars.firstOrNull { it.primary } ?: jars.firstOrNull()
    }

    private fun displayNameOf(fileName: String): String =
        fileName.removeSuffix(".disabled").removeSuffix(".jar")

    /**
     * Strips any path components / control characters and guarantees a `.jar`
     * suffix. Returns null when nothing usable remains.
     */
    private fun sanitizeFileName(rawName: String): String? {
        val base = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .filterNot { it.isISOControl() }
            .trim()
        val stem = if (base.endsWith(".jar", ignoreCase = true)) base.dropLast(4) else base
        val cleanStem = stem.trim().trimEnd('.').trim()
        if (cleanStem.isEmpty() || cleanStem == "." || cleanStem == "..") return null
        return "$cleanStem.jar"
    }

    companion object {
        private const val FABRIC_API_PROJECT = "fabric-api"
    }
}
