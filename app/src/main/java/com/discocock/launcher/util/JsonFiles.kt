package com.discocock.launcher.util

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Small JSON-file-backed persistence helpers shared by the repositories.
 *
 * Writes are crash-safe: the payload goes to a sibling temp file which is
 * flushed (fsync) and then atomically renamed over the destination, so a
 * process death or power loss can never leave a half-written store behind.
 * A file that fails to parse is preserved as `<name>.corrupt` instead of
 * being silently ignored (and later overwritten), so user data stays
 * recoverable.
 */
object JsonFiles {

    val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    inline fun <reified T> read(file: File, default: T): T {
        if (!file.exists()) return default
        val text = runCatching { file.readText() }.getOrNull() ?: return default
        if (text.isBlank()) return default
        val parsed = runCatching {
            json.decodeFromString(kotlinx.serialization.serializer<T>(), text)
        }
        return parsed.getOrElse {
            preserveCorrupt(file)
            default
        }
    }

    private val writeLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    inline fun <reified T> write(file: File, value: T) {
        val dir = file.parentFile
        dir?.mkdirs()
        val payload = json.encodeToString(kotlinx.serialization.serializer<T>(), value)
        synchronized(lockFor(file)) {
            val tmp = File(dir, file.name + ".tmp." + System.nanoTime().toString(36))
            try {
                FileOutputStream(tmp).use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                    out.flush()
                    runCatching { out.fd.sync() }
                }
                try {
                    Files.move(
                        tmp.toPath(),
                        file.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } catch (e: Exception) {
                // Last-resort fallback when the file system rejects the rename.
                if (!file.exists() || file.length() == 0L) {
                    runCatching { tmp.writeText(payload) }
                    runCatching { tmp.renameTo(file) }
                } else {
                    throw e
                }
            } finally {
                if (tmp.exists()) runCatching { tmp.delete() }
            }
        }
    }

    fun lockFor(file: File): Any =
        writeLocks.getOrPut(runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)) { Any() }

    /** Keeps a copy of an unparseable store (once) before it gets overwritten. */
    fun preserveCorrupt(file: File) {
        val backup = File(file.parentFile, file.name + ".corrupt")
        if (backup.exists()) return
        runCatching {
            if (file.length() > 0L) {
                Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}
