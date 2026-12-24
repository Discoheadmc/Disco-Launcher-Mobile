package com.discocock.launcher.engine

import android.content.Context
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.TarXz
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap

/**
 * Prepares the bundled JNI runtime files in internal storage (exec allowed):
 *  - Java runtimes (Zalith/Pojav openjdk repack: universal.tar.xz + bin-arm64.tar.xz):
 *    jre-17 / jre-21 (1.x versions) and jre-25 (year-based 26.x versions)
 *  - LWJGL Android fork jars: 3.3.3 (Java 17/21) and 3.4.1 (Java 25, SDL3 based)
 *  - caciocavallo / launcher component jars
 *  - JNA native dispatch library (5.16.0 default, 5.19.1 for Java 25 / 26.x)
 *
 * Assets live under `assets/runtime/...` in the APK; everything is extracted
 * lazily and idempotently. Preparation is serialized both inside the process
 * (per-version mutex) and across processes (file lock), and every component is
 * extracted into a temp directory and renamed into place once complete, with
 * a `.complete` marker so an interrupted extraction is never mistaken for a
 * working runtime.
 */
class EngineAssets(private val context: Context, val root: File) {

    val jre17Dir: File get() = File(root, "jre-17")
    /** APK native library dir (executable code lives here even with targetSdk >= 29). */
    val nativeLibDir: File get() = File(context.applicationInfo.nativeLibraryDir)
    val jre21Dir: File get() = File(root, "jre-21")
    val jre25Dir: File get() = File(root, "jre-25")
    val lwjgl333Dir: File get() = File(root, "lwjgl/3.3.3")
    val lwjgl341Dir: File get() = File(root, "lwjgl/3.4.1")

    /** Legacy default (LWJGL 3.3.3); prefer [lwjglDirFor] / [lwjglNativesDirFor]. */
    val lwjglDir: File get() = lwjgl333Dir
    val lwjglNativesDir: File get() = File(lwjgl333Dir, "natives")
    val componentsDir: File get() = File(root, "components")
    val jnaDir: File get() = File(root, "jna")
    val cacheDir: File get() = File(root, "cache")

    fun jreDir(javaVersion: Int): File = when {
        javaVersion >= 25 -> jre25Dir
        javaVersion >= 21 -> jre21Dir
        else -> jre17Dir
    }

    /** Named JRE directory without extracting (used for UI). */
    fun jreName(javaVersion: Int): String = when {
        javaVersion >= 25 -> "jre-25"
        javaVersion >= 21 -> "jre-21"
        else -> "jre-17"
    }

    /** Bundled LWJGL fork version directory: 3.4.1 (SDL3) for Java 25 / 26.x, 3.3.3 (GLFW) otherwise. */
    fun lwjglVersionDir(javaVersion: Int): String = if (javaVersion >= 25) "3.4.1" else "3.3.3"

    fun lwjglDirFor(javaVersion: Int): File = if (javaVersion >= 25) lwjgl341Dir else lwjgl333Dir

    fun lwjglNativesDirFor(javaVersion: Int): File = File(lwjglDirFor(javaVersion), "natives")

    /** JNA native dispatch matching the version on the game classpath (5.19.1 for 26.x / Java 25). */
    fun jnaNativeDirFor(javaVersion: Int): File =
        if (javaVersion >= 25) File(jnaDir, "5.19.1/arm64-v8a") else File(jnaDir, "arm64-v8a")

    /** True once every component for the requested Java version is on disk. */
    fun isReady(javaVersion: Int): Boolean {
        val jre = jreDir(javaVersion)
        val lwjgl = lwjglDirFor(javaVersion)
        val lwjglNatives = lwjglNativesDirFor(javaVersion)
        return File(jre, "bin/java").exists() &&
            File(jre, "lib/server/libjvm.so").exists() &&
            File(lwjgl, "lwjgl.jar").exists() &&
            File(lwjglNatives, "liblwjgl.so").exists() &&
            File(componentsDir, "caciocavallo17/cacio-agent.jar").exists() &&
            File(jnaNativeDirFor(javaVersion), "libjnidispatch.so").exists()
    }

    /**
     * Extracts everything a launch needs; returns the chosen JRE directory.
     * Blocks the calling IO coroutine for the duration of the extraction.
     */
    suspend fun prepare(javaVersion: Int, onProgress: (String) -> Unit = {}): File = withContext(Dispatchers.IO) {
        mutexFor(javaVersion).withLock {
            root.mkdirs()
            FileChannel.open(
                File(root, ".engine.lock").toPath(),
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
            ).use { channel ->
                val lock = channel.lock()
                try {
                    prepareLocked(javaVersion, onProgress)
                } finally {
                    runCatching { lock.release() }
                }
            }
        }
    }

    private fun prepareLocked(javaVersion: Int, onProgress: (String) -> Unit): File {
        cacheDir.mkdirs()
        val name = jreName(javaVersion)
        val jre = jreDir(javaVersion)
        // A symlink left pointing at an old nativeLibraryDir (after an APK update) is dangling;
        // remove it so extraction/linking below starts from a clean state.
        val javaFile = File(jre, "bin/java")
        val danglingJavaLink = runCatching {
            java.nio.file.Files.isSymbolicLink(javaFile.toPath()) && !javaFile.exists()
        }.getOrDefault(false)
        if (danglingJavaLink) runCatching { java.nio.file.Files.delete(javaFile.toPath()) }

        if (!isJreComplete(jre)) {
            onProgress(Loc.t("Java runtime çıkarılıyor ($name)…", "Extracting Java runtime ($name)…"))
            val tmp = freshTempDir("$name-extract")
            try {
                extractJre(name, tmp)
                markComplete(tmp)
                replaceDir(tmp, jre)
            } catch (e: Exception) {
                runCatching { tmp.deleteRecursively() }
                throw e
            }
        }
        installStubLibs(jre, javaVersion)

        val lwjglVersion = lwjglVersionDir(javaVersion)
        val lwjgl = lwjglDirFor(javaVersion)
        if (!isComponentComplete(lwjgl, File(lwjgl, "lwjgl.jar"))) {
            onProgress(Loc.t("LWJGL bileşenleri hazırlanıyor…", "Preparing LWJGL components…"))
            copyComponentAtomically("runtime/lwjgl/$lwjglVersion", lwjgl)
        }
        val lwjglNatives = lwjglNativesDirFor(javaVersion)
        if (!isComponentComplete(lwjglNatives, File(lwjglNatives, "liblwjgl.so"))) {
            // Native libs come from the `lwjgl-<version>-natives-release.aar` dependency; they are
            // packaged as APK assets and must be extracted to an exec-allowed directory.
            copyComponentAtomically("app_runtime/lwjgl/$lwjglVersion/natives/arm64-v8a", lwjglNatives)
            lwjglNatives.listFiles()?.forEach { if (it.isFile) it.setExecutable(true, false) }
        }
        if (!isComponentComplete(componentsDir, File(componentsDir, "caciocavallo17/cacio-agent.jar"))) {
            onProgress(Loc.t("Launcher bileşenleri hazırlanıyor…", "Preparing launcher components…"))
            copyComponentAtomically("runtime/components", componentsDir)
        }
        val legacyJna = File(jnaDir, "arm64-v8a/libjnidispatch.so")
        if (!isComponentComplete(jnaDir, legacyJna)) {
            copyComponentAtomically("runtime/jna", jnaDir)
        }
        val jnaNative = jnaNativeDirFor(javaVersion)
        if (!isComponentComplete(jnaNative, File(jnaNative, "libjnidispatch.so"))) {
            copyComponentAtomically("runtime/jna/5.19.1/arm64-v8a", jnaNative)
        }
        onProgress(Loc.t("Hazır", "Ready"))
        return jre
    }

    private fun mutexFor(javaVersion: Int): Mutex = mutexes.getOrPut(javaVersion) { Mutex() }

    private fun isJreComplete(jre: File): Boolean {
        val marker = File(jre, ".complete")
        if (marker.isFile) return true
        // Installs created by older versions have no marker: accept them when the
        // essential files are present and record the marker from now on.
        val hasLauncher = File(jre, "bin/java").exists() || File(jre, "bin/java.real").exists()
        val complete = hasLauncher &&
            File(jre, "lib/server/libjvm.so").isFile &&
            File(jre, "lib/modules").isFile &&
            File(jre, "lib/jvm.cfg").isFile
        if (complete) runCatching { markComplete(jre) }
        return complete
    }

    private fun isComponentComplete(dir: File, keyFile: File): Boolean {
        val marker = File(dir, ".complete")
        if (marker.isFile) return true
        if (keyFile.isFile) {
            runCatching { markComplete(dir) }
            return true
        }
        return false
    }

    private fun markComplete(dir: File) {
        runCatching { File(dir, ".complete").writeText("ok") }
    }

    private fun freshTempDir(prefix: String): File =
        File(root, "$prefix-${System.currentTimeMillis().toString(36)}").apply {
            deleteRecursively()
            mkdirs()
        }

    /** Replaces [target] with the fully written [tmp] directory. */
    private fun replaceDir(tmp: File, target: File) {
        target.parentFile?.mkdirs()
        val old = File(target.parentFile, target.name + ".old-" + System.nanoTime().toString(36))
        var movedOld = false
        if (target.exists()) {
            movedOld = runCatching { target.renameTo(old) }.getOrDefault(false)
            if (!movedOld) target.deleteRecursively()
        }
        if (!tmp.renameTo(target)) {
            tmp.copyRecursively(target, overwrite = true)
            tmp.deleteRecursively()
        }
        if (movedOld) runCatching { old.deleteRecursively() }
        if (!target.exists()) throw IOException("Bileşen yerleştirilemedi: ${target.name}")
    }

    private fun copyComponentAtomically(assetPath: String, target: File) {
        val tmp = freshTempDir("comp")
        try {
            copyAssetTree(assetPath, tmp)
            markComplete(tmp)
            replaceDir(tmp, target)
        } catch (e: Exception) {
            runCatching { tmp.deleteRecursively() }
            throw e
        }
    }

    /**
     * The JRE's AWT expects `libawt_xawt.so` (and `libjsound.so`) inside `<jre>/lib`.
     * Those are Android stub libraries built by our NDK layer, shipped in the APK's
     * native lib dir — copy them into the runtime (same as Zalith's RuntimesManager).
     */
    private fun installStubLibs(jre: File, javaVersion: Int) {
        val nativeLib = nativeLibDir
        val libDir = File(jre, "lib").apply { mkdirs() }
        for (name in STUB_LIBS) {
            val src = File(nativeLib, name)
            val dst = File(libDir, name)
            if (src.exists() && (!dst.exists() || dst.length() != src.length())) {
                runCatching { src.copyTo(dst, overwrite = true) }
            }
        }
        installExecHelpers(jre, nativeLib, javaVersion)
    }

    /**
     * With targetSdk >= 29 Android's W^X policy denies exec() of binaries living in the app's
     * data directory (SELinux `app_data_file`), which breaks running the bundled `bin/java`
     * and `lib/jspawnhelper` as child processes (e.g. the Forge/NeoForge installer and the
     * processor JVMs it spawns). The APK ships executable copies of both as jniLibs
     * (`libdiscojavaXX.so` / `libdiscojspawnXX.so`, like Zalith's `libunpack200.so`), which the
     * package manager extracts to the exec-allowed nativeLibraryDir. We point the JRE paths at
     * them with symlinks so `JAVA_HOME/bin/java` and `java.home/lib/jspawnhelper` keep working
     * for both the launcher code and any child JVM. If symlinks are unavailable the original
     * files are kept and the in-process JVM launch (which never execs) still works.
     */
    private fun installExecHelpers(jre: File, nativeLib: File, javaVersion: Int) {
        val javaHelper = File(nativeLib, "libdiscojava$javaVersion.so")
        if (javaHelper.exists()) {
            ensureSymlink(javaHelper, File(jre, "bin/java"))
        }
        val spawnHelper = File(nativeLib, "libdiscojspawn$javaVersion.so")
        if (spawnHelper.exists()) {
            ensureSymlink(spawnHelper, File(jre, "lib/jspawnhelper"))
        }
    }

    private fun ensureSymlink(target: File, link: File) {
        val linkPath = link.toPath()
        val existing = runCatching {
            if (java.nio.file.Files.isSymbolicLink(linkPath)) {
                java.nio.file.Files.readSymbolicLink(linkPath).toString()
            } else null
        }.getOrNull()
        if (existing == target.absolutePath) return
        val backup = File(link.parentFile, link.name + ".real")
        if (existing != null) {
            // Dangling or outdated symlink: remove the link itself (never its target).
            runCatching { java.nio.file.Files.delete(linkPath) }
        } else if (link.isFile) {
            // Keep the extracted original next to it as a fallback.
            if (!backup.exists()) runCatching { link.renameTo(backup) }
            if (link.exists()) runCatching { java.nio.file.Files.delete(linkPath) }
        }
        val ok = runCatching {
            link.parentFile?.mkdirs()
            android.system.Os.symlink(target.absolutePath, link.absolutePath)
        }.isSuccess
        if (!ok && !link.exists() && backup.exists()) {
            runCatching { backup.renameTo(link) }
        }
    }

    private fun extractJre(name: String, target: File) {
        target.mkdirs()
        // universal first (lib/modules, lib/server/...), then the arch-specific bin overlay.
        context.assets.open("runtime/$name/universal.tar.xz").use { TarXz.extract(it, target) }
        context.assets.open("runtime/$name/bin-arm64.tar.xz").use { TarXz.extract(it, target) }
        if (!File(target, "bin/java").exists()) {
            throw IOException("JRE çıkarımı başarısız: bin/java yok ($name)")
        }
    }

    private fun copyAssetTree(assetPath: String, target: File) {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            // It's a file.
            target.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input -> target.outputStream().use { input.copyTo(it) } }
            return
        }
        target.mkdirs()
        for (child in children) {
            val childAsset = "$assetPath/$child"
            val grandChildren = context.assets.list(childAsset).orEmpty()
            if (grandChildren.isEmpty()) {
                val out = File(target, child)
                if (!out.exists() || out.length() == 0L) {
                    context.assets.open(childAsset).use { input -> out.outputStream().use { input.copyTo(it) } }
                }
            } else {
                copyAssetTree(childAsset, File(target, child))
            }
        }
    }

    companion object {
        /** Android stub libs from the NDK jni layer that the JRE's AWT loads from its lib dir. */
        private val STUB_LIBS = listOf("libawt_xawt.so", "libjsound.so")
        private val mutexes = ConcurrentHashMap<Int, Mutex>()
    }
}
