package com.discocock.launcher.data

import com.discocock.launcher.util.JsonFiles
import com.discocock.launcher.util.LauncherPaths
import com.discocock.launcher.util.Loc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.random.Random

/** Metadata stored as the first entry of an exported instance archive. */
@Serializable
data class InstanceMeta(
    val name: String = "",
    val versionId: String = "",
    val loader: String = "",
    val loaderVersion: String = "",
    val javaMemoryMb: Int = 2048,
    val serverAddress: String = "",
    val icon: String = "minecraft",
)

/**
 * Exports / imports a single instance directory as a zip archive.
 *
 * Archive layout: `disco-instance.json` (an [InstanceMeta]) followed by every
 * file under `<paths.root>/<instance.id>/` (relative paths, forward slashes).
 * Transient folders (`logs`, `crash-reports`) are never exported or imported.
 */
class InstanceTransfer(
    private val paths: LauncherPaths,
    private val instances: InstancesRepository,
) {

    suspend fun export(
        instance: Instance,
        output: OutputStream,
        onProgress: (String) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val meta = InstanceMeta(
                name = instance.name,
                versionId = instance.versionId,
                loader = instance.loader,
                loaderVersion = instance.loaderVersion,
                javaMemoryMb = instance.javaMemoryMb,
                serverAddress = instance.serverAddress,
                icon = instance.icon,
            )
            val metaBytes = JsonFiles.json
                .encodeToString(InstanceMeta.serializer(), meta)
                .toByteArray(Charsets.UTF_8)

            ZipOutputStream(output).use { zip ->
                onProgress(Loc.t("Arşiv hazırlanıyor…", "Preparing archive…"))
                zip.putNextEntry(ZipEntry(META_ENTRY))
                zip.write(metaBytes)
                zip.closeEntry()

                val dir = instances.instanceDir(instance)
                if (dir.isDirectory) {
                    val skipRoots = SKIPPED_DIRS.map { File(dir, it).absolutePath }
                    val files = dir.walkTopDown()
                        .filter { it.isFile }
                        .filter { f ->
                            val path = f.absolutePath
                            skipRoots.none { root -> path == root || path.startsWith(root + File.separator) }
                        }
                        .sortedBy { it.relativeTo(dir).path }
                        .toList()
                    for (f in files) {
                        val rel = f.relativeTo(dir).path.replace('\\', '/')
                        if (rel.isEmpty() || rel.startsWith("/") || rel.split('/').any { it == ".." }) continue
                        onProgress(Loc.t("Ekleniyor: $rel", "Adding: $rel"))
                        zip.putNextEntry(ZipEntry(rel))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                onProgress(Loc.t("Arşiv tamamlandı", "Archive complete"))
            }
            Result.success(Unit)
        } catch (e: IOException) {
            Result.failure(e)
        } catch (e: SecurityException) {
            Result.failure(IOException(e.message ?: Loc.t("Arşiv yazılamadı", "Could not write archive"), e))
        }
    }

    suspend fun import(
        input: InputStream,
        nameOverride: String? = null,
        onProgress: (String) -> Unit = {},
    ): Result<Instance> = withContext(Dispatchers.IO) {
        val root = paths.root
        val tempDir = File(
            root,
            ".import-" + System.currentTimeMillis().toString(36) + "-" + Random.nextInt(0x10000).toString(16),
        )
        try {
            root.mkdirs()
            if (!tempDir.mkdirs()) throw IOException(Loc.t("Geçici klasör oluşturulamadı", "Could not create temporary folder"))
            val canonicalTemp = tempDir.canonicalFile
            val tempPrefix = canonicalTemp.path + File.separator

            var meta: InstanceMeta? = null

            onProgress(Loc.t("Arşiv okunuyor…", "Reading archive…"))
            ZipInputStream(input).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    val rawName = entry.name
                    val name = normalizeEntryName(rawName)
                    if (name != null && !entry.isDirectory) {
                        if (name == META_ENTRY) {
                            if (meta == null) {
                                val text = readLimited(zip, META_MAX_BYTES)?.toString(Charsets.UTF_8)
                                meta = text?.let {
                                    runCatching {
                                        JsonFiles.json.decodeFromString(InstanceMeta.serializer(), it)
                                    }.getOrNull()
                                }
                            }
                        } else if (name.substringBefore('/') !in SKIPPED_DIRS) {
                            val dest = File(tempDir, name)
                            val canonicalDest = dest.canonicalFile
                            if (!canonicalDest.path.startsWith(tempPrefix)) {
                                throw SecurityException(Loc.t("Güvensiz arşiv yolu: $rawName", "Unsafe archive path: $rawName"))
                            }
                            canonicalDest.parentFile?.mkdirs()
                            canonicalDest.outputStream().use { out -> zip.copyTo(out) }
                            onProgress(Loc.t("Çıkarılıyor: $name", "Extracting: $name"))
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }

            val m = meta
            if (m == null || !isValidMeta(m)) {
                return@withContext Result.failure(
                    IOException(Loc.t("Geçerli bir Disco instance arşivi değil", "Not a valid Disco instance archive")),
                )
            }

            val effectiveName = (nameOverride ?: m.name).trim()
            val memoryMb = m.javaMemoryMb.coerceIn(MIN_MEMORY_MB, MAX_MEMORY_MB)
            val created = instances.create(effectiveName, m.versionId, memoryMb).getOrElse {
                return@withContext Result.failure(it)
            }
            val targetDir = instances.instanceDir(created)
            if (targetDir.exists()) {
                instances.delete(created.id)
                return@withContext Result.failure(
                    IOException(Loc.t("Instance klasörü zaten mevcut: ${created.id}", "Instance folder already exists: ${created.id}")),
                )
            }
            if (!tempDir.renameTo(targetDir)) {
                try {
                    tempDir.copyRecursively(targetDir, overwrite = false)
                } catch (e: IOException) {
                    targetDir.deleteRecursively()
                    instances.delete(created.id)
                    return@withContext Result.failure(e)
                }
            }

            val updated = created.copy(
                loader = m.loader.trim().lowercase(),
                loaderVersion = m.loaderVersion.trim(),
                icon = m.icon.ifBlank { created.icon },
                serverAddress = m.serverAddress,
            )
            if (updated != created) instances.update(updated)
            onProgress(Loc.t("İçe aktarıldı: ${updated.name}", "Imported: ${updated.name}"))
            Result.success(updated)
        } catch (e: IOException) {
            Result.failure(e)
        } catch (e: SecurityException) {
            Result.failure(IOException(e.message ?: Loc.t("Güvensiz arşiv içeriği", "Unsafe archive content"), e))
        } finally {
            if (tempDir.exists()) tempDir.deleteRecursively()
        }
    }

    /** Imported metadata becomes paths/arguments: reject anything unsafe. */
    private fun isValidMeta(m: InstanceMeta): Boolean {
        if (!VERSION_REGEX.matches(m.versionId.trim())) return false
        val loader = m.loader.trim().lowercase()
        if (loader !in setOf("", "fabric", "forge", "neoforge")) return false
        return LOADER_VERSION_REGEX.matches(m.loaderVersion.trim())
    }

    /** Normalizes a zip entry path to a relative forward-slash path; null for directories/no-ops. */
    private fun normalizeEntryName(raw: String): String? {
        val name = raw.replace('\\', '/')
        if (name.split('/').any { it == ".." }) {
            throw SecurityException(Loc.t("Güvensiz arşiv yolu: $raw", "Unsafe archive path: $raw"))
        }
        if (name.startsWith("/") || (name.length >= 2 && name[1] == ':')) {
            throw SecurityException(Loc.t("Güvensiz arşiv yolu: $raw", "Unsafe archive path: $raw"))
        }
        if (name.isEmpty() || name.endsWith("/")) return null
        val parts = name.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty()) return null
        return parts.joinToString("/")
    }

    /** Reads the current zip entry up to [limit] bytes; null when the entry exceeds the limit. */
    private fun readLimited(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    companion object {
        private const val META_ENTRY = "disco-instance.json"
        private const val META_MAX_BYTES = 64 * 1024
        private const val MIN_MEMORY_MB = 512
        private const val MAX_MEMORY_MB = 16384
        private val VERSION_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$")
        private val LOADER_VERSION_REGEX = Regex("^[A-Za-z0-9._+-]{0,63}$")
        private val SKIPPED_DIRS = setOf("logs", "crash-reports")
    }
}
