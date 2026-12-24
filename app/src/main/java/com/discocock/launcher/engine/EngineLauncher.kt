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
     * 1.20.5+ require Java 21, older 1.x versions Java 17; the year-based
     * versions (26.x and newer, e.g. 26.4.1) require Java 25 (java-runtime-epsilon).
     */
    fun javaVersionFor(versionId: String): Int {
        val legacy = Regex("""^1\.(\d+)(?:\.(\d+))?""").find(versionId)
        if (legacy != null) {
            val minor = legacy.groupValues[1].toIntOrNull() ?: return 21
            val patch = legacy.groupValues[2].toIntOrNull() ?: 0
            return if (minor > 20 || (minor == 20 && patch >= 5)) 21 else 17
        }
        val year = Regex("""^(\d+)\.\d+""").find(versionId)
        val major = year?.groupValues?.get(1)?.toIntOrNull()
        return if (major != null && major >= 25) 25 else 21
    }

    /** Directory used as HOME / working dir when no instance is involved (probe). */
    private fun scratchHome(): File = File(paths.root, "engine-home").apply { mkdirs() }

    /**
     * Environment, stdout/stderr capture and native library preloading — the
     * part shared by a real launch and by [probe].
     */
    private fun setupNative(
        jre: File,
        home: File,
        screenWidth: Int,
        screenHeight: Int,
        renderer: GameRenderer,
        javaVersion: Int,
        log: (String) -> Unit,
    ) {
        val javaHome = jre.absolutePath
        val nativeLib = context.applicationInfo.nativeLibraryDir
        val lwjglNatives = assets.lwjglNativesDirFor(javaVersion).absolutePath
        val jnaDir = assets.jnaNativeDirFor(javaVersion)
        val cache = assets.cacheDir.apply { mkdirs() }

        // IMPORTANT: the LD_LIBRARY_PATH *environment variable* must NOT contain a
        // directory with libjvm.so — OpenJDK's RequiresSetenv() would then decide
        // to re-exec the launcher (execv of the app-data java binary, which fails).
        // The dynamic linker still finds the JRE libs through
        // ZLBridge.setLdLibraryPath() -> android_update_LD_LIBRARY_PATH().
        val envLdPath = listOf(
            lwjglNatives,
            jnaDir.absolutePath,
            nativeLib,
            "/system/lib64",
            "/vendor/lib64",
            "/vendor/lib64/hw",
            "/system_ext/lib64",
        ).joinToString(":")
        val ldPath = listOf(
            "$javaHome/lib",
            "$javaHome/lib/server",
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
            "HOME" to home.absolutePath,
            "TMPDIR" to cache.absolutePath,
            "LD_LIBRARY_PATH" to envLdPath,
            "PATH" to ("$javaHome/bin:" + (System.getenv("PATH") ?: "/system/bin")),
            "POJAV_NATIVEDIR" to nativeLib,
            "AWTSTUB_WIDTH" to screenWidth.toString(),
            "AWTSTUB_HEIGHT" to screenHeight.toString(),
            "ALSOFT_DRIVERS" to "opensl",
            // Selected OpenGL renderer wrapper (GL4ES / Krypton NG-GL4ES / MobileGlues)
            "POJAV_RENDERER" to renderer.rendererId,
            "SDL_OPENGL_LIBRARY" to renderer.library,
        )
        env.putAll(renderer.env)
        // SDL3 (MC 26.x): the EGL backend loads SDL_EGL_LIBRARY when set. Only
        // MobileGlues ships its own EGL implementation (Zalith sets POJAVEXEC_EGL /
        // SDL_EGL_LIBRARY to libmobileglues.so; GL4ES/Krypton use the system libEGL).
        if (javaVersion >= 25 && renderer == GameRenderer.MOBILE_GLUES) {
            env["POJAVEXEC_EGL"] = renderer.library
            env["SDL_EGL_LIBRARY"] = "$nativeLib/${renderer.library}"
        }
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
            .filter { it.isFile && it.name.endsWith(".so") }
            .forEach { runCatching { ZLBridge.dlopen(it.absolutePath) } }
        ZLBridge.dlopen("$nativeLib/libopenal.so")
        ZLBridge.dlopen("$nativeLib/${renderer.library}")
    }

    /**
     * Diagnostic probe #2: runs the bundled `bin/java -version` as a separate
     * OS process (no JNI, no ART sharing) and captures its output. Blocking.
     */
    fun probeExec(log: (String) -> Unit = {}): Int {
        val jre = assets.jreDir(17)
        val pb = ProcessBuilder(File(jre, "bin/java").absolutePath, "-version")
            .redirectErrorStream(true)
        val env = pb.environment()
        env["JAVA_HOME"] = jre.absolutePath
        env["LD_LIBRARY_PATH"] = "${jre.absolutePath}/lib:${jre.absolutePath}/lib/server:${jre.absolutePath}/lib/jli"
        env["HOME"] = scratchHome().absolutePath
        env["TMPDIR"] = assets.cacheDir.apply { mkdirs() }.absolutePath
        android.util.Log.i("DiscoExec", "starting: ${pb.command()}")
        val process = pb.start()
        process.inputStream.bufferedReader().forEachLine { line ->
            android.util.Log.i("DiscoExec", line)
            log(line)
        }
        val code = process.waitFor()
        android.util.Log.i("DiscoExec", "exit code=$code")
        return code
    }

    /**
     * Diagnostic probe #3 (bisect): calls JLI_Launch with `-version` and NO
     * setup at all — no env changes, no logger, no pre-dlopens.
     */
    fun probeBare(): Int {
        val jre = assets.jreDir(17)
        val args = arrayOf(File(jre, "bin/java").absolutePath, "-version")
        val libjli = File(jre, "lib/libjli.so").absolutePath
        android.util.Log.i("DiscoEngine", "probeBare: preloading libjli=${ZLBridge.dlopen(libjli)}")
        android.util.Log.i("DiscoEngine", "probeBare: calling VMLauncher.launchJVM")
        val code = VMLauncher.launchJVM(args)
        android.util.Log.i("DiscoEngine", "probeBare: returned $code")
        return code
    }

    /**
     * Bisect probe: runs `java -version` in-process with an increasing amount
     * of our setup enabled (level 1 = env only … level 5 = full setupNative).
     */
    fun probeStep(level: Int, javaVersion: Int = 17): Int {
        val renderer = GameRenderers.fromKey("gl4es")
        val jre = assets.jreDir(javaVersion)
        val javaBin = File(jre, "bin/java").absolutePath
        val libjli = File(jre, "lib/libjli.so").absolutePath
        val javaHome = jre.absolutePath
        val nativeLib = context.applicationInfo.nativeLibraryDir
        val cache = assets.cacheDir.apply { mkdirs() }
        val lwjglNatives = assets.lwjglNativesDirFor(javaVersion).absolutePath
        val jnaDir = assets.jnaNativeDirFor(javaVersion)
        // See setupNative(): the env LD_LIBRARY_PATH must stay free of libjvm.so dirs.
        val envLdPath = listOf(
            lwjglNatives, jnaDir.absolutePath, nativeLib,
            "/system/lib64", "/vendor/lib64", "/vendor/lib64/hw", "/system_ext/lib64",
        ).joinToString(":")
        val ldPath = "$javaHome/lib:$javaHome/lib/server:$envLdPath"
        android.util.Log.i("DiscoProbe", "level=$level start")

        if (level >= 1) {
            val env = linkedMapOf(
                "JAVA_HOME" to javaHome,
                "HOME" to scratchHome().absolutePath,
                "TMPDIR" to cache.absolutePath,
                "LD_LIBRARY_PATH" to envLdPath,
                "PATH" to ("$javaHome/bin:" + (System.getenv("PATH") ?: "/system/bin")),
                "POJAV_NATIVEDIR" to nativeLib,
                "AWTSTUB_WIDTH" to "1280",
                "AWTSTUB_HEIGHT" to "720",
                "ALSOFT_DRIVERS" to "opensl",
                "POJAV_RENDERER" to renderer.rendererId,
                "SDL_OPENGL_LIBRARY" to renderer.library,
            ).apply { putAll(renderer.env) }
            runCatching { env["DALVIK_JAVAVM"] = ZLBridge.getJavaVMPointer().toString() }
            runCatching { env["DALVIK_APPLICATION"] = ZLBridge.jObjectToString(context.applicationContext) }
            for ((key, value) in env) runCatching { Os.setenv(key, value, true) }
        }
        if (level >= 2) {
            val logFile = File(cache, "latestlog-step.txt").apply { if (!exists()) createNewFile() }
            runCatching {
                LoggerBridge.setListener(object : LoggerBridge.EventLogListener {
                    override fun onEventLogged(text: String?) {
                        android.util.Log.i("DiscoJVM", text ?: "")
                    }
                })
                LoggerBridge.start(logFile.absolutePath)
            }
        }
        if (level >= 3) ZLBridge.setLdLibraryPath(ldPath)

        android.util.Log.i("DiscoProbe", "preloading libjli=${ZLBridge.dlopen(libjli)}")
        if (level >= 4) {
            val libDir = File(jre, "lib")
            listOf(
                "server/libjvm.so", "libfreetype.so", "libverify.so", "libjava.so",
                "libnet.so", "libnio.so", "libawt.so", "libawt_headless.so", "libfontmanager.so",
            ).forEach { rel -> val f = File(libDir, rel); if (f.exists()) ZLBridge.dlopen(f.absolutePath) }
            jre.walkTopDown().filter { it.isFile && it.name.endsWith(".so") }
                .forEach { runCatching { ZLBridge.dlopen(it.absolutePath) } }
        }
        if (level >= 5) {
            ZLBridge.dlopen("$nativeLib/libopenal.so")
            ZLBridge.dlopen("$nativeLib/${renderer.library}")
        }

        android.util.Log.i("DiscoProbe", "level=$level calling launchJVM")
        val code = VMLauncher.launchJVM(arrayOf(javaBin, "-version"))
        android.util.Log.i("DiscoProbe", "level=$level returned $code")
        return code
    }

    /** Bare probe + stdout/stderr capture only (no env, no extra dlopens). */
    fun probeBareLog(log: (String) -> Unit = {}): Int {
        val jre = assets.jreDir(17)
        val cache = assets.cacheDir.apply { mkdirs() }
        val logFile = File(cache, "latestlog-bare.txt").apply { if (!exists()) createNewFile() }
        runCatching {
            LoggerBridge.setListener(object : LoggerBridge.EventLogListener {
                override fun onEventLogged(text: String?) {
                    android.util.Log.i("DiscoJVM", text ?: "")
                    log(text ?: "")
                }
            })
            LoggerBridge.start(logFile.absolutePath)
        }
        android.util.Log.i("DiscoEngine", "probeBareLog: preloading libjli=${ZLBridge.dlopen(File(jre, "lib/libjli.so").absolutePath)}")
        val code = VMLauncher.launchJVM(arrayOf(File(jre, "bin/java").absolutePath, "-version"))
        android.util.Log.i("DiscoEngine", "probeBareLog: returned $code")
        return code
    }

    /**
     * Diagnostic probe: boots the bundled JRE with `-version` only (no game,
     * no LWJGL) to verify that the in-process JVM starts. Blocking.
     */
    fun probe(javaVersion: Int = 17, log: (String) -> Unit = {}): Int {
        val jre = assets.jreDir(javaVersion)
        setupNative(jre, scratchHome(), 1280, 720, GameRenderers.fromKey("gl4es"), javaVersion, log)
        val args = arrayOf(File(jre, "bin/java").absolutePath, "-version")
        android.util.Log.i("DiscoEngine", "probe: calling VMLauncher.launchJVM(${args.joinToString(" ")})")
        val code = VMLauncher.launchJVM(args)
        android.util.Log.i("DiscoEngine", "probe: launchJVM returned $code")
        return code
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
        renderer: GameRenderer = GameRenderers.fromKey("gl4es"),
    ): Int {
        val jre = assets.jreDir(javaVersion)
        val javaHome = jre.absolutePath
        val nativeLib = context.applicationInfo.nativeLibraryDir
        val lwjglNatives = assets.lwjglNativesDirFor(javaVersion).absolutePath
        val jnaDir = assets.jnaNativeDirFor(javaVersion)
        val cache = assets.cacheDir.apply { mkdirs() }
        val instanceDir = File(paths.root, instance.id).apply { mkdirs() }
        // Loader profiles (Fabric) have no jar of their own; use the parent version's client jar.
        val clientVersion = info.inheritsFrom.ifBlank { instance.versionId }
        val versionDir = File(paths.versionsDir, clientVersion)
        val clientJar = File(versionDir, "$clientVersion.jar")

        setupNative(jre, instanceDir, screenWidth, screenHeight, renderer, javaVersion, log)

        // ---------------------------------------------------------------- arguments
        // The LWJGL2 compatibility jar (`lwjgl-lwjglx.jar`) also contains org.lwjgl.* classes; Forge's
        // module bootstrapper rejects that split package ("Modules org.lwjgl and org.lwjgl.lwjglx
        // export package org.lwjgl"), so loader profiles (jvmArgs present) leave it off the classpath.
        val lwjglJars = assets.lwjglDirFor(javaVersion).listFiles { f -> f.isFile && f.name.endsWith(".jar") }
            ?.filter { it.name != "lwjgl-lwjglx.jar" || info.jvmArgs.isEmpty() }
            ?.sortedBy { jarOrder(it.name) }
            ?.joinToString(":") { it.absolutePath }
            .orEmpty()
        // Only this version's own library jars: the shared libraries dir holds the jars of every
        // installed Minecraft version, and mixing them breaks newer versions (e.g. an old
        // DataFixerUpper shadowing the new one -> NoSuchMethodError).
        val libraryJars = if (info.libraries.isNotEmpty()) {
            info.libraries
                .map { File(paths.librariesDir, it) }
                .filter { f -> f.isFile && !isExcludedLibrary(f) }
                .map { it.absolutePath }
        } else {
            // Legacy installs (no library list stored): fall back to the whole libraries dir.
            paths.librariesDir.walkTopDown()
                .filter { f -> f.isFile && f.extension == "jar" && !isExcludedLibrary(f) }
                .map { it.absolutePath }
                .toList()
        }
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
            "-Dorg.lwjgl.opengl.libname=${renderer.library}",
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
        if (javaVersion >= 25) {
            // Mirrors the 26.x version manifest JVM arguments: JDK 25 restricted native
            // access (FFM in oshi-core-ffm, JNA), jdk.internal.misc exports and the
            // native library path (26.2+ replaced it with ${natives_directory}/java).
            // SDL3 (org.lwjgl.sdl.SDLInit) notifies Dalvik via CallbackBridge at SDL_Init.
            args += listOf(
                "-XX:StackShadowPages=32",
                "--enable-native-access=ALL-UNNAMED",
                "--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED",
                "-Djava.library.path=$nativeLib:$lwjglNatives",
                "-Djna.tmpdir=${cache.absolutePath}",
                "-Dorg.lwjgl.system.SharedLibraryExtractPath=${cache.absolutePath}",
            )
        }
        args += extra
        // Loader profile JVM arguments (Forge/NeoForge `arguments.jvm`) go before -cp;
        // module-path/--add-modules options must precede the class path. Placeholders:
        // ${library_directory}, ${classpath_separator}, ${version_name}, ${classpath}.
        // Empty for vanilla/Fabric (no change to the launch line).
        val librariesPath = paths.librariesDir.absolutePath
        val expansionVersion = info.versionId.ifBlank { instance.versionId }
        fun expandProfileArg(arg: String): String = arg
            .replace("\${library_directory}", librariesPath)
            .replace("\${classpath_separator}", ":")
            .replace("\${version_name}", expansionVersion)
            .replace("\${classpath}", classpath)
        info.jvmArgs
            .filter { it.isNotBlank() }
            .mapTo(args) { expandProfileArg(it) }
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
        // Loader profile game arguments (Forge/NeoForge `arguments.game`) go after the vanilla ones.
        info.gameArgs
            .filter { it.isNotBlank() }
            .mapTo(args) { expandProfileArg(it) }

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

    /** LWJGL modules come from the bundled Android fork; native classifier jars are never on the classpath. */
    private fun isExcludedLibrary(f: File): Boolean =
        f.path.replace('\\', '/').contains("/org/lwjgl/") || f.name.contains("-natives-")

    private fun jarOrder(name: String): Int = when {
        name == "lwjgl.jar" -> 0
        name.startsWith("lwjgl-3.") && name.endsWith("-merged-modules.jar") -> 1
        name == "lwjgl-lwjglx.jar" -> 3
        else -> 2
    }
}
