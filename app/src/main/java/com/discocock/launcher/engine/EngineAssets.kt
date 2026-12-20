package com.discocock.launcher.engine

import android.content.Context
import com.discocock.launcher.util.TarXz
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Prepares the bundled JNI runtime files in internal storage (exec allowed):
 *  - Java runtimes (Zalith/Pojav openjdk repack: universal.tar.xz + bin-arm64.tar.xz)
 *  - LWJGL 3.3.3 Android fork jars
 *  - caciocavallo / launcher component jars
 *  - JNA native dispatch library
 *
 * Assets live under `assets/runtime/...` in the APK; everything is extracted
 * lazily, idempotently and only once.
 */
class EngineAssets(private val context: Context, val root: File) {

    val jre17Dir: File get() = File(root, "jre-17")
    val jre21Dir: File get() = File(root, "jre-21")
    val lwjglDir: File get() = File(root, "lwjgl/3.3.3")
    val lwjglNativesDir: File get() = File(lwjglDir, "natives")
    val componentsDir: File get() = File(root, "components")
    val jnaDir: File get() = File(root, "jna")
    val cacheDir: File get() = File(root, "cache")

    fun jreDir(javaVersion: Int): File = if (javaVersion >= 21) jre21Dir else jre17Dir

    /** Named JRE directory without extracting (used for UI). */
    fun jreName(javaVersion: Int): String = if (javaVersion >= 21) "jre-21" else "jre-17"

    /** True once every component for the requested Java version is on disk. */
    fun isReady(javaVersion: Int): Boolean {
        val jre = jreDir(javaVersion)
        return File(jre, "bin/java").exists() &&
            File(jre, "lib/server/libjvm.so").exists() &&
            File(lwjglDir, "lwjgl.jar").exists() &&
            File(lwjglNativesDir, "liblwjgl.so").exists() &&
            File(componentsDir, "caciocavallo17/cacio-agent.jar").exists() &&
            File(jnaDir, "arm64-v8a/libjnidispatch.so").exists()
    }

    /**
     * Extracts everything a launch needs; returns the chosen JRE directory.
     * Blocks the calling IO coroutine for the duration of the extraction.
     */
    suspend fun prepare(javaVersion: Int, onProgress: (String) -> Unit = {}): File = withContext(Dispatchers.IO) {
        cacheDir.mkdirs()
        val name = jreName(javaVersion)
        val jre = jreDir(javaVersion)
        if (!File(jre, "bin/java").exists() || !File(jre, "lib/server/libjvm.so").exists()) {
            onProgress("Java runtime çıkarılıyor ($name)…")
            extractJre(name, jre)
        }
        installStubLibs(jre)
        if (!File(lwjglDir, "lwjgl.jar").exists()) {
            onProgress("LWJGL bileşenleri hazırlanıyor…")
            copyAssetTree("runtime/lwjgl/3.3.3", lwjglDir)
        }
        if (!File(lwjglNativesDir, "liblwjgl.so").exists()) {
            // Native libs come from the `lwjgl-3.3.3-natives-release.aar` dependency; they are
            // packaged as APK assets and must be extracted to an exec-allowed directory.
            copyAssetTree("app_runtime/lwjgl/3.3.3/natives/arm64-v8a", lwjglNativesDir)
            lwjglNativesDir.listFiles()?.forEach { if (it.isFile) it.setExecutable(true, false) }
        }
        if (!File(componentsDir, "caciocavallo17/cacio-agent.jar").exists()) {
            onProgress("Launcher bileşenleri hazırlanıyor…")
            copyAssetTree("runtime/components", componentsDir)
        }
        if (!File(jnaDir, "arm64-v8a/libjnidispatch.so").exists()) {
            copyAssetTree("runtime/jna", jnaDir)
        }
        onProgress("Hazır")
        jre
    }

    /**
     * The JRE's AWT expects `libawt_xawt.so` (and `libjsound.so`) inside `<jre>/lib`.
     * Those are Android stub libraries built by our NDK layer, shipped in the APK's
     * native lib dir — copy them into the runtime (same as Zalith's RuntimesManager).
     */
    private fun installStubLibs(jre: File) {
        val nativeLib = File(context.applicationInfo.nativeLibraryDir)
        val libDir = File(jre, "lib").apply { mkdirs() }
        for (name in STUB_LIBS) {
            val src = File(nativeLib, name)
            val dst = File(libDir, name)
            if (src.exists() && (!dst.exists() || dst.length() != src.length())) {
                runCatching { src.copyTo(dst, overwrite = true) }
            }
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
    }
}
