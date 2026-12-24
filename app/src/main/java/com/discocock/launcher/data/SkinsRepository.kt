package com.discocock.launcher.data

import com.discocock.launcher.util.JsonFiles
import com.discocock.launcher.util.LauncherPaths
import com.discocock.launcher.util.Loc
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
     * `safeId` sanitises the account id and appends a hash suffix whenever the
     * id had to be changed, so two different accounts can never share a file
     * and an account id can never escape the skins directory. Legacy files
     * written with the old naming are renamed on first access.
     */
class SkinsRepository(private val paths: LauncherPaths) {

    @Serializable
    private data class SkinMeta(val slim: Map<String, Boolean> = emptyMap())

    private val lock = Any()

    private val dir: File get() = File(paths.root, "skins")
    private val metaFile: File get() = File(dir, "meta.json")

    fun skinFile(accountId: String): File = migrateAndGet(accountId, cape = false)
    fun capeFile(accountId: String): File = migrateAndGet(accountId, cape = true)

    /** Deletes every stored texture and the slim flag of a removed account. */
    fun removeAccount(accountId: String) {
        runCatching { skinFile(accountId).delete() }
        runCatching { capeFile(accountId).delete() }
        runCatching { File(dir, "${legacySafeId(accountId)}.png").delete() }
        runCatching { File(dir, "${legacySafeId(accountId)}-cape.png").delete() }
        synchronized(lock) {
            val current = readMeta()
            if (current.slim.containsKey(accountId)) {
                runCatching { JsonFiles.write(metaFile, SkinMeta(slim = current.slim - accountId)) }
            }
        }
    }

    private fun migrateAndGet(accountId: String, cape: Boolean): File {
        val suffix = if (cape) "-cape.png" else ".png"
        val target = File(dir, safeId(accountId) + suffix)
        val legacy = File(dir, legacySafeId(accountId) + suffix)
        if (target != legacy && !target.exists() && legacy.isFile) {
            runCatching {
                dir.mkdirs()
                if (!legacy.renameTo(target)) {
                    legacy.copyTo(target, overwrite = true)
                    legacy.delete()
                }
            }
        }
        return target
    }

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
            val parent = target.parentFile ?: throw IOException(Loc.t("Geçersiz hedef klasör", "Invalid target folder"))
            if (!parent.exists() && !parent.mkdirs()) {
                throw IOException(Loc.t("Kaplama klasörü oluşturulamadı", "Could not create skins folder"))
            }

            FileOutputStream(tmp).use { out ->
                // PNG signature (8 bytes) + IHDR length/type (8) + width/height (8).
                val header = ByteArray(24)
                var read = 0
                while (read < header.size) {
                    val n = input.read(header, read, header.size - read)
                    if (n < 0) break
                    read += n
                }
                if (read < PNG_SIGNATURE.size || !header.copyOfRange(0, PNG_SIGNATURE.size).contentEquals(PNG_SIGNATURE)) {
                    throw IllegalArgumentException(Loc.t("Geçersiz PNG dosyası", "Invalid PNG file"))
                }
                if (read >= 24) {
                    val width = readIntBE(header, 16)
                    val height = readIntBE(header, 20)
                    if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
                        throw IllegalArgumentException(
                            Loc.t(
                                "PNG boyutları desteklenmiyor (en fazla ${MAX_DIMENSION}×$MAX_DIMENSION)",
                                "Unsupported PNG dimensions (at most ${MAX_DIMENSION}×$MAX_DIMENSION)",
                            ),
                        )
                    }
                }
                out.write(header, 0, read)
                var total = read.toLong()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) {
                        throw IllegalArgumentException(Loc.t("Dosya 1 MB sınırını aşıyor", "File exceeds the 1 MB limit"))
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

    private fun readIntBE(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun legacySafeId(accountId: String): String {
        val safe = buildString(accountId.length) {
            for (c in accountId) {
                append(if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9') c else '_')
            }
        }
        return safe.ifEmpty { "_" }
    }

    private fun safeId(accountId: String): String {
        val safe = legacySafeId(accountId)
        if (safe == accountId) return safe
        // Different ids can sanitise to the same string ("a:b" vs "a_b"); the hash
        // suffix keeps their files distinct while staying a safe path segment.
        val hash = accountId.hashCode().toUInt().toString(16).padStart(8, '0')
        return "$safe-$hash"
    }

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
        const val MAX_BYTES = 1024L * 1024L
        const val MAX_DIMENSION = 256
    }
}
