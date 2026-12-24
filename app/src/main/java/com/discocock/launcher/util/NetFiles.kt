package com.discocock.launcher.util

import com.discocock.launcher.net.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

/** Network download + archive extraction helpers. */
object NetFiles {

    /** One lock per destination so concurrent installs cannot write the same file. */
    private val locks = ConcurrentHashMap<String, Mutex>()

    private fun lockFor(dest: File): Mutex =
        locks.getOrPut(runCatching { dest.canonicalPath }.getOrDefault(dest.absolutePath)) { Mutex() }

    /**
     * Downloads to [dest] with progress. Writes to a sibling `.part` file and
     * only renames it over [dest] after the full body arrived (and matches the
     * advertised Content-Length), so a process death or cancellation never
     * leaves a truncated file that callers would mistake for a complete one.
     * Cancellation-aware: cancelling the calling coroutine aborts the in-flight
     * HTTP call, deletes the partial file and rethrows.
     */
    suspend fun download(
        url: String,
        dest: File,
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> },
    ): Unit = withContext(Dispatchers.IO) {
        lockFor(dest).withLock {
            val dir = dest.parentFile
            dir?.mkdirs()
            val part = File(dir, dest.name + ".part")
            val request = Request.Builder().url(url).header("User-Agent", Http.USER_AGENT).build()
            val call = Http.client.newCall(request)
            // Abort the HTTP call when the calling job is cancelled (also covers
            // reads blocked on a stalled connection).
            val handle = coroutineContext[Job]?.invokeOnCompletion { call.cancel() }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}: $url")
                    val body = response.body ?: throw IOException(Loc.t("Boş gövde: $url", "Empty body: $url"))
                    val total = body.contentLength()
                    var downloaded = 0L
                    body.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                if (!isActive) throw CancellationException(Loc.t("İndirme durduruldu", "Download stopped"))
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                onProgress(downloaded, total)
                            }
                            output.flush()
                        }
                    }
                    if (total > 0 && downloaded != total) {
                        throw IOException(
                            Loc.t(
                                "İndirme eksik: $downloaded/$total bayt",
                                "Incomplete download: $downloaded/$total bytes",
                            ),
                        )
                    }
                }
                if (dest.exists()) dest.delete()
                if (!part.renameTo(dest)) {
                    part.copyTo(dest, overwrite = true)
                    part.delete()
                }
            } catch (e: Exception) {
                // Partial files must not be mistaken for complete downloads later.
                runCatching { part.delete() }
                throw e
            } finally {
                handle?.dispose()
            }
        }
    }

    /** Extracts a .zip, refusing entries that would escape the target dir. */
    fun unzip(zipFile: File, targetDir: File) {
        val targetRoot = targetDir.canonicalPath
        val targetPrefix = targetRoot + File.separator
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val out = File(targetDir, entry.name)
                val outCanonical = out.canonicalPath
                if (outCanonical != targetRoot && !outCanonical.startsWith(targetPrefix)) {
                    throw IOException(Loc.t("Zip girişi hedef dışına çıkıyor: ${entry.name}", "Zip entry escapes target: ${entry.name}"))
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zis.copyTo(it) }
                }
                entry = zis.nextEntry
            }
        }
    }
}
