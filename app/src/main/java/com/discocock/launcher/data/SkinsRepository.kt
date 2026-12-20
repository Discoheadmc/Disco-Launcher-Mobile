package com.discocock.launcher.data

import com.discocock.launcher.util.JsonFiles
import com.discocock.launcher.util.LauncherPaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * Local skin + cape storage for offline accounts.
 *
 * Layout under [LauncherPaths.root]/skins:
 *  - `<safeId>.png`        skin texture (64x64 classic / 64x64 slim PNG)
 *  - `<safeId>-cape.png`   cape texture (64x32 PNG)
 *  - `meta.json`           per-account slim flag
 *
 * `safeId` replaces every non-alphanumeric character with `_` so an account id
 * can never escape the skins directory (path traversal safety).
 */
class SkinsRepository(private val paths: LauncherPaths) {

    @Serializable
    private data class SkinMeta(val slim: Map<String, Boolean> = emptyMap())

    private val lock = Any()

    private val dir: File get() = File(paths.root, "skins")
    private val metaFile: File get() = File(dir, "meta.json")

    fun skinFile(accountId: String): File = File(dir, "${safeId(accountId)}.png")
    fun capeFile(accountId: String): File = File(dir, "${safeId(accountId)}-cape.png")

    fun hasSkin(accountId: String): Boolean = skinFile(accountId).let { it.isFile && it.length() > 0L }
    fun hasCape(accountId: String): Boolean = capeFile(accountId).let { it.isFile && it.length() > 0L }

    fun isSlim(accountId: String): Boolean = synchronized(lock) {
        readMeta().slim[accountId] ?: false
    }

    fun setSlim(accountId: String, slim: Boolean) {
        synchronized(lock) {
            val current = readMeta()
            val next = if (slim) current.slim + (accountId to true) else current.slim - accountId
            if (next != current.slim) {
                JsonFiles.write(metaFile, SkinMeta(slim = next))
            }
        }
    }

    /**
     * Validates and stores a PNG skin for [accountId]. The stream is consumed but
     * not closed (callers should use `use {}`). Rejects non-PNG input (first 8 bytes
     * must be the PNG signature) and anything larger than 1 MiB.
     */
    suspend fun setSkin(accountId: String, input: InputStream): Result<Unit> =
        writePng(skinFile(accountId), input)

    /** Same validation/storage rules as [setSkin]; stored as the cape texture. */
    suspend fun setCape(accountId: String, input: InputStream): Result<Unit> =
        writePng(capeFile(accountId), input)

    fun removeSkin(accountId: String) {
        runCatching { skinFile(accountId).delete() }
    }

    fun removeCape(accountId: String) {
        runCatching { capeFile(accountId).delete() }
    }

    private suspend fun writePng(target: File, input: InputStream): Result<Unit> = withContext(Dispatchers.IO) {
        val tmp = File(target.parentFile, "${target.name}.${System.nanoTime()}.tmp")
        try {
            val parent = target.parentFile ?: throw IOException("Geçersiz hedef klasör")
            if (!parent.exists() && !parent.mkdirs()) throw IOException("Kaplama klasörü oluşturulamadı")

            FileOutputStream(tmp).use { out ->
                val header = ByteArray(PNG_SIGNATURE.size)
                var read = 0
                while (read < header.size) {
                    val n = input.read(header, read, header.size - read)
                    if (n < 0) break
                    read += n
                }
                if (read < header.size || !header.contentEquals(PNG_SIGNATURE)) {
                    throw IllegalArgumentException("Geçersiz PNG dosyası")
                }
                out.write(header)
                var total = header.size.toLong()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) {
                        throw IllegalArgumentException("Dosya 1 MB sınırını aşıyor")
                    }
                    out.write(buf, 0, n)
                }
                out.flush()
            }

            if (!tmp.renameTo(target)) {
                // Some filesystems refuse rename-over-existing; replace explicitly.
                target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            runCatching { tmp.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            Result.failure(e)
        }
    }

    private fun readMeta(): SkinMeta = synchronized(lock) {
        runCatching { JsonFiles.read(metaFile, SkinMeta()) }.getOrElse { SkinMeta() }
    }

    private fun safeId(accountId: String): String {
        val safe = buildString(accountId.length) {
            for (c in accountId) {
                append(if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9') c else '_')
            }
        }
        return safe.ifEmpty { "_" }
    }

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
        const val MAX_BYTES = 1024L * 1024L
    }
}
