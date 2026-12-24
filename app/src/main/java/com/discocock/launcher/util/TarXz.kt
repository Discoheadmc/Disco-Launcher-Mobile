package com.discocock.launcher.util

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Extracts .tar.xz streams (JRE runtime packages) with symlink and
 * executable-bit support. Pure streaming: no temporary archive on disk.
 */
object TarXz {

    fun extract(input: InputStream, target: File, onEntry: ((String) -> Unit)? = null) {
        target.mkdirs()
        val targetRoot = target.canonicalPath
        val targetPrefix = targetRoot + File.separator
        TarArchiveInputStream(XZCompressorInputStream(BufferedInputStream(input, 64 * 1024))).use { tar ->
            var entry = tar.nextTarEntry
            while (entry != null) {
                val out = File(target, entry.name)
                val outCanonical = out.canonicalPath
                if (outCanonical != targetRoot && !outCanonical.startsWith(targetPrefix)) {
                    throw IOException(Loc.t("Arşiv girişi hedef dışına çıkıyor: ${entry.name}", "Archive entry escapes target: ${entry.name}"))
                }
                when {
                    entry.isDirectory -> out.mkdirs()
                    entry.isSymbolicLink -> {
                        out.parentFile?.mkdirs()
                        if (out.exists()) out.delete()
                        try {
                            java.nio.file.Files.createSymbolicLink(
                                out.toPath(),
                                java.nio.file.Paths.get(entry.linkName),
                            )
                        } catch (e: Exception) {
                            val resolved = File(out.parentFile, entry.linkName)
                            if (resolved.exists()) resolved.copyTo(out, overwrite = true)
                        }
                    }
                    else -> {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { tar.copyTo(it, 64 * 1024) }
                    }
                }
                onEntry?.invoke(entry.name)
                entry = tar.nextTarEntry
            }
        }
        // Executables in bin/ and helper tools inside lib/ must be runnable.
        File(target, "bin").takeIf { it.isDirectory }?.listFiles()?.forEach { if (it.isFile) it.setExecutable(true, false) }
        File(target, "lib/jspawnhelper").takeIf { it.isFile }?.setExecutable(true, false)
    }
}
