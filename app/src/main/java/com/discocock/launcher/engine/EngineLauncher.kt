package com.discocock.launcher.engine

import android.content.Context
import android.os.Build
import android.system.Os
import com.discocock.launcher.bridge.LoggerBridge
import com.discocock.launcher.bridge.ZLBridge
import com.discocock.launcher.data.Account
import com.discocock.launcher.data.Instance
import com.discocock.launcher.game.InstalledVersionInfo
import com.discocock.launcher.util.LauncherPaths
import com.oracle.dalvik.VMLauncher
import java.io.File
import java.util.TimeZone

/**
 * Launches Minecraft in-process on the bundled JNI runtime.
 *
 * Native layer derived from Zalith Launcher 2 / PojavLauncher (GPL-3.0, see NOTICE):
 * the JVM (libjli → JLI_Launch) is loaded into this process, LWJGL is the
 * Android fork and rendering goes through the EGL bridge + GL4ES.
 */
class EngineLauncher(
    private val context: Context,
    private val paths: LauncherPaths,
    val assets: EngineAssets,
) {

    /**
     * Which bundled Java runtime a Minecraft version needs:
     * 1.20.5+ (and the newer year-based versions) require Java 21, older ones Java 17.
     */
    fun javaVersionFor(versionId: String): Int {
        val match = Regex("""^1\.(\d+)(?:\.(\d+))?""").find(versionId) ?: return 21
        val minor = match.groupValues[1].toIntOrNull() ?: return 21
        val patch = match.groupValues[2].toIntOrNull() ?: 0
        return if (minor > 20 || (minor == 20 && patch >= 5)) 21 else 17
    }

    /**
     * Blocking launch; call from a dedicated IO thread (the JVM runs until the game exits).
     * The bridge window must already be set up ([ZLBridge.setupBridgeWindow]).
     *
     * @return JVM exit code (0 = normal exit)
     */
    @Suppress("DEPRECATION")
    fun launch(
        instance: Instance,
        account: Account,
        info: InstalledVersionInfo,
        javaVersion: Int,
        screenWidth: Int,
        screenHeight: Int,
        extraJvmArgs: List<String>,
        log: (String) -> Unit = {},
    ): Int {
        val jre = assets.jreDir(javaVersion)
        val javaHome = jre.absolutePath
        val nativeLib = context.applicationInfo.nativeLibraryDir
        val lwjglNatives = assets.lwjglNativesDir.absolutePath
        val jnaDir = File(assets.jnaDir, "arm64-v8a")
        val cache = assets.cacheDir.apply { mkdirs() }
        val instanceDir = File(paths.root, instance.id).apply { mkdirs() }
        val versionDir = File(paths.versionsDir, instance.versionId)
        val clientJar = File(versionDir, "${instance.versionId}.jar")

        // ---------------------------------------------------------------- environment
        val ldPath = listOf(
            "$javaHome/lib",
            "$javaHome/lib/server",
            "$javaHome/lib/jli",
            lwjglNatives,
            jnaDir.absolutePath,
            nativeLib,
            "/system/lib64",
            "/vendor/lib64",
            "/vendor/lib64/hw",
            "/system_ext/lib64",
        ).joinToString(":")

        val env = linkedMapOf(
            "JAVA_HOME" to javaHome,
            "HOME" to instanceDir.absolutePath,
            "TMPDIR" to cache.absolutePath,
            "LD_LIBRARY_PATH" to ldPath,
            "PATH" to ("$javaHome/bin:" + (System.getenv("PATH") ?: "/system/bin")),
            "POJAV_NATIVEDIR" to nativeLib,
            "AWTSTUB_WIDTH" to screenWidth.toString(),
            "AWTSTUB_HEIGHT" to screenHeight.toString(),
            "ALSOFT_DRIVERS" to "opensl",
            // GL4ES renderer (opengles2)
            "POJAV_RENDERER" to "opengles2",
            "LIBGL_ES" to "2",
            "LIBGL_MIPMAP" to "3",
            "LIBGL_NOERROR" to "1",
            "LIBGL_NOINTOVLHACK" to "1",
            "LIBGL_NORMALIZE" to "1",
        )
        // Dalvik bridges read by the native layer (flite/exit hooks attach back to ART).
        runCatching { env["DALVIK_JAVAVM"] = ZLBridge.getJavaVMPointer().toString() }
        runCatching { env["DALVIK_APPLICATION"] = ZLBridge.jObjectToString(context.applicationContext) }
        for ((key, value) in env) {
            runCatching { Os.setenv(key, value, true) }
        }

        ZLBridge.setLdLibraryPath(ldPath)

        // Redirect the JVM's stdout/stderr into a log file and forward every line to logcat + UI.
        val logFile = File(cache, "latestlog.txt").apply { if (!exists()) createNewFile() }
        runCatching {
            LoggerBridge.setListener(object : LoggerBridge.EventLogListener {
                override fun onEventLogged(text: String?) {
                    android.util.Log.i("DiscoJVM", text ?: "")
                    log(text ?: "")
                }
            })
            LoggerBridge.start(logFile.absolutePath)
        }

        // ---------------------------------------------------------------- native libraries
        log("JRE kütüphaneleri yükleniyor…")
        val libDir = File(jre, "lib")
        val coreLibs = listOf(
            "libjli.so", "server/libjvm.so", "libfreetype.so", "libverify.so",
            "libjava.so", "libnet.so", "libnio.so", "libawt.so", "libawt_headless.so",
            "libfontmanager.so",
        )
        for (rel in coreLibs) {
            val f = File(libDir, rel)
            if (f.exists()) ZLBridge.dlopen(f.absolutePath) else log("uyarı: yok → $rel")
        }
        jre.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".so") && it.parentFile?.name != "jli" }
            .forEach { runCatching { ZLBridge.dlopen(it.absolutePath) } }
        ZLBridge.dlopen("$nativeLib/libopenal.so")
        ZLBridge.dlopen("$nativeLib/libgl4es_114.so")

        // ---------------------------------------------------------------- arguments
        val lwjglJars = assets.lwjglDir.listFiles { f -> f.isFile && f.name.endsWith(".jar") }
            ?.sortedBy { jarOrder(it.name) }
            ?.joinToString(":") { it.absolutePath }
            .orEmpty()
        val libraryJars = paths.librariesDir.walkTopDown()
            .filter { f ->
                f.isFile && f.extension == "jar" &&
                    !f.path.replace('\\', '/').contains("/org/lwjgl/") &&
                    !f.name.contains("-natives-")
            }
            .map { it.absolutePath }
            .toList()
        val classpath = listOf(lwjglJars, clientJar.absolutePath)
            .plus(libraryJars)
            .filter { it.isNotBlank() }
            .joinToString(":")

        val cacio17 = File(assets.componentsDir, "caciocavallo17")
        val cacioBootJars = cacio17.listFiles { f ->
            f.isFile && f.name.endsWith(".jar") && f.name != "cacio-agent.jar"
        }?.sortedBy { it.name }?.joinToString(":") { it.absolutePath }.orEmpty()

        val mem = instance.javaMemoryMb.coerceAtLeast(512)
        val extra = extraJvmArgs.filter { it.isNotBlank() }

        val args = mutableListOf<String>()
        args += File(jre, "bin/java").absolutePath
        args += listOf(
            "-Xms${minOf(512, mem)}M",
            "-Xmx${mem}M",
            "-XX:ActiveProcessorCount=${Runtime.getRuntime().availableProcessors()}",
        )
        args += listOf(
            "-Djava.home=$javaHome",
            "-Djava.io.tmpdir=${cache.absolutePath}",
            "-Djna.boot.library.path=${jnaDir.absolutePath}",
            "-Duser.home=${instanceDir.absolutePath}",
            "-Duser.timezone=${TimeZone.getDefault().id}",
            "-Dos.name=Linux",
            "-Dos.version=Android-${Build.VERSION.RELEASE}",
            "-Dfile.encoding=UTF-8",
            "-Dsun.stdout.encoding=UTF-8",
            "-Dsun.stderr.encoding=UTF-8",
            "-Dlog4j2.formatMsgNoLookups=true",
            "-Djava.rmi.server.useCodebaseOnly=true",
            "-Dcom.sun.jndi.rmi.object.trustURLCodebase=false",
            "-Dcom.sun.jndi.cosnaming.object.trustURLCodebase=false",
            "-Dminecraft.client.jar=${clientJar.absolutePath}",
            "-Dminecraft.launcher.brand=discolauncher",
            "-Dminecraft.launcher.version=0.3.0",
            "-Dnet.minecraft.clientmodname=discolauncher",
            "-Dglfwstub.windowWidth=$screenWidth",
            "-Dglfwstub.windowHeight=$screenHeight",
            "-Dglfwstub.initEgl=false",
            "-Dorg.lwjgl.librarypath=$lwjglNatives",
            "-Dorg.lwjgl.opengl.libname=libgl4es_114.so",
            "-Dorg.lwjgl.openal.libname=$nativeLib/libopenal.so",
            "-Dorg.lwjgl.freetype.libname=$lwjglNatives/libfreetype.so",
            "-Dorg.lwjgl.spvc.libname=spirv-cross-c-shared",
            "-Dorg.lwjgl.system.allocator=system",
        )
        // Caciocavallo: headless-friendly AWT for OpenJDK 17+ (window icon, clipboard, etc.)
        args += listOf(
            "-Djava.awt.headless=false",
            "-Dcacio.managed.screensize=${screenWidth}x$screenHeight",
            "-Dcacio.font.fontmanager=sun.awt.X11FontManager",
            "-Dcacio.font.fontscaler=sun.font.FreetypeFontScaler",
            "-Dswing.defaultlaf=javax.swing.plaf.nimbus.NimbusLookAndFeel",
            "-Dawt.toolkit=com.github.caciocavallosilano.cacio.ctc.CTCToolkit",
            "-Djava.awt.graphicsenv=com.github.caciocavallosilano.cacio.ctc.CTCGraphicsEnvironment",
            "-javaagent:${File(cacio17, "cacio-agent.jar").absolutePath}",
            "--add-exports=java.desktop/java.awt=ALL-UNNAMED",
            "--add-exports=java.desktop/java.awt.peer=ALL-UNNAMED",
            "--add-exports=java.desktop/sun.awt.image=ALL-UNNAMED",
            "--add-exports=java.desktop/sun.java2d=ALL-UNNAMED",
            "--add-exports=java.desktop/java.awt.dnd.peer=ALL-UNNAMED",
            "--add-exports=java.desktop/sun.awt=ALL-UNNAMED",
            "--add-exports=java.desktop/sun.awt.event=ALL-UNNAMED",
            "--add-exports=java.desktop/sun.awt.datatransfer=ALL-UNNAMED",
            "--add-exports=java.desktop/sun.font=ALL-UNNAMED",
            "--add-exports=java.base/sun.security.action=ALL-UNNAMED",
            "--add-opens=java.base/java.util=ALL-UNNAMED",
            "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
            "--add-opens=java.desktop/sun.font=ALL-UNNAMED",
            "--add-opens=java.desktop/sun.java2d=ALL-UNNAMED",
            "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED",
            "--add-opens=java.base/java.net=ALL-UNNAMED",
        )
        if (cacioBootJars.isNotEmpty()) args += "-Xbootclasspath/a:$cacioBootJars"
        args += extra
        args += listOf("-cp", classpath, info.mainClass)

        // Game arguments (vanilla)
        args += listOf(
            "--username", account.username,
            "--version", instance.versionId,
            "--gameDir", instanceDir.absolutePath,
            "--assetsDir", paths.assetsDir.absolutePath,
            "--assetIndex", info.assetIndexId,
            "--uuid", account.uuid,
            "--accessToken", account.accessToken.ifBlank { "0" },
            "--clientId", "0",
            "--xuid", "0",
            "--userType", if (account.type == Account.TYPE_MICROSOFT) "msa" else "legacy",
            "--versionType", "release",
        )
        if (instance.serverAddress.isNotBlank()) {
            args += listOf("--server", instance.serverAddress)
        }

        // Log the command line with secrets redacted.
        val redacted = mutableListOf<String>()
        var hideNext = false
        for (arg in args) {
            if (hideNext) {
                redacted += "****"
                hideNext = false
                continue
            }
            redacted += arg
            if (arg == "--accessToken" || arg == "--refreshToken") hideNext = true
        }
        runCatching { LoggerBridge.appendTitle("Engine launch") }
        redacted.forEach { line -> runCatching { LoggerBridge.appendInfo(line) }; log(line) }

        ZLBridge.setupExitMethod(context.applicationContext)
        ZLBridge.initializeGameExitHook()
        ZLBridge.chdir(instanceDir.absolutePath)

        log("JVM başlatılıyor…")
        android.util.Log.i("DiscoEngine", "calling VMLauncher.launchJVM (${args.size} args)")
        val code = VMLauncher.launchJVM(args.toTypedArray())
        android.util.Log.i("DiscoEngine", "VMLauncher.launchJVM returned $code")
        return code
    }

    private fun jarOrder(name: String): Int = when {
        name == "lwjgl.jar" -> 0
        name.startsWith("lwjgl-3.3.3-merged-modules") -> 1
        name == "lwjgl-lwjglx.jar" -> 3
        else -> 2
    }
}
