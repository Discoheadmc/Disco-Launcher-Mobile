package com.discocock.launcher.game

import com.discocock.launcher.engine.EngineAssets
import com.discocock.launcher.engine.EngineLauncher
import com.discocock.launcher.net.Http
import com.discocock.launcher.util.JsonFiles
import com.discocock.launcher.util.LauncherPaths
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.NetFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/**
 * Installs the Forge and NeoForge mod loaders the same way the official
 * installers do: resolves the loader version, downloads the official
 * installer jar and runs it headless (`--installClient <root>`) against the
 * vanilla version already installed under [LauncherPaths.versionsDir].
 *
 * The installer downloads its processor libraries into `libraries/`, writes
 * `versions/<profileId>/<profileId>.json` and runs its (client-side)
 * processors, which produce the patched client jar in `libraries/`. We then
 * parse that profile JSON (libraries, `arguments.jvm`, `arguments.game`),
 * fetch any profile library that is still missing and write the launcher's
 * own marker (`versions/<profileId>/disco-version.json`) pointing at the
 * vanilla parent for the client jar and asset index.
 */
class ForgeInstaller(
    private val paths: LauncherPaths,
    private val installer: GameInstaller,
    private val assets: EngineAssets,
    private val engine: EngineLauncher,
) {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Profile folder/id for a loader install. Forge installers name their
     * profile `<mc>-forge-<forgeVersion>` (e.g. `1.20.4-forge-49.2.13`),
     * NeoForge uses `neoforge-<version>` (e.g. `neoforge-20.4.253`).
     * Also accepts an already-complete profile id as [loaderVersion].
     */
    fun profileId(loader: String, mcVersion: String, loaderVersion: String): String {
        val version = loaderVersion.trim()
        return when (normalize(loader)) {
            LOADER_FORGE -> when {
                version.startsWith("$mcVersion-forge-") -> version
                version.startsWith(mcVersion) && version.contains("forge", ignoreCase = true) -> version
                else -> "$mcVersion-forge-$version"
            }
            LOADER_NEOFORGE -> if (version.startsWith("neoforge-")) version else "neoforge-$version"
            else -> version
        }
    }

    /** Whether this launcher knows how to install [loader] for [mcVersion] (no network needed). */
    fun isSupported(loader: String, mcVersion: String): Boolean {
        val mc = mcVersion.trim()
        return when (normalize(loader)) {
            LOADER_FORGE -> FORGE_MC_REGEX.matches(mc)
            LOADER_NEOFORGE -> neoforgePrefix(mc) != null
            else -> false
        }
    }

    /**
     * Latest loader version for [mcVersion] (Forge: `49.2.13`; NeoForge:
     * `20.4.253`), or null when no build exists / the version is unsupported.
     */
    suspend fun latestVersion(mcVersion: String, loader: String): String? = withContext(Dispatchers.IO) {
        when (normalize(loader)) {
            LOADER_FORGE -> latestForgeVersion(mcVersion.trim())
            LOADER_NEOFORGE -> latestNeoForgeVersion(mcVersion.trim())
            else -> null
        }
    }

    /** Forge: promotions_slim.json (`<mc>-recommended` / `<mc>-latest`), else Maven metadata. */
    private suspend fun latestForgeVersion(mcVersion: String): String? {
        if (!FORGE_MC_REGEX.matches(mcVersion)) return null
        val promos = runCatching {
            json.parseToJsonElement(get(FORGE_PROMOTIONS_URL)).jsonObject["promos"] as? JsonObject
        }.getOrNull()
        val promoted = promos?.get("$mcVersion-recommended").asString()?.takeIf { it.isNotBlank() }
            ?: promos?.get("$mcVersion-latest").asString()?.takeIf { it.isNotBlank() }
        if (promoted != null) return promoted

        val metadata = runCatching { get(FORGE_MAVEN_METADATA_URL) }.getOrNull() ?: return null
        return XML_VERSION.findAll(metadata)
            .map { it.groupValues[1].trim() }
            .filter { it.startsWith("$mcVersion-") }
            .map { it.removePrefix("$mcVersion-") }
            .filter { it.isNotBlank() }
            .maxWithOrNull(Comparator { a, b -> compareNumeric(a, b) })
    }

    /** NeoForge: highest plain (non-beta) version matching the Minecraft version's prefix. */
    private suspend fun latestNeoForgeVersion(mcVersion: String): String? {
        val prefix = neoforgePrefix(mcVersion) ?: return null
        val metadata = get(NEOFORGE_MAVEN_METADATA_URL)
        return XML_VERSION.findAll(metadata)
            .map { it.groupValues[1].trim() }
            .filter { candidate ->
                candidate.startsWith(prefix) && !candidate.contains('-') && !candidate.contains('+')
            }
            .maxWithOrNull(Comparator { a, b -> compareNumeric(a, b) })
    }

    /**
     * Installs [loader] ("forge" or "neoforge") for [mcVersion].
     *
     * @return the installed loader version to store on the instance (the
     * value [profileId] expects, e.g. `49.2.13` or `20.4.253`).
     */
    suspend fun install(
        mcVersion: String,
        loader: String,
        onProgress: (String) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        val kind = normalize(loader)
        try {
            if (kind != LOADER_FORGE && kind != LOADER_NEOFORGE) {
                throw IOException(Loc.t("Desteklenmeyen yükleyici: $loader", "Unsupported loader: $loader"))
            }
            if (!isSupported(kind, mcVersion)) {
                throw IOException(
                    if (kind == LOADER_NEOFORGE) {
                        Loc.t(
                            "NeoForge $mcVersion sürümünü desteklemiyor (1.20.2, 1.20.4, 1.20.6 veya 1.21.x gerekli)",
                            "NeoForge does not support $mcVersion (1.20.2, 1.20.4, 1.20.6 or 1.21.x required)",
                        )
                    } else {
                        Loc.t(
                            "Forge $mcVersion sürümü için desteklenmiyor",
                            "Forge is not supported for $mcVersion",
                        )
                    },
                )
            }
            val label = loaderLabel(kind)

            // 1. Vanilla parent (client jar + libraries + assets) — must be on disk before the installer runs.
            val parentJar = File(File(paths.versionsDir, mcVersion), "$mcVersion.jar")
            val existingParent = installer.installedInfo(mcVersion)
            if (existingParent == null || existingParent.libraries.isEmpty() || !parentJar.isFile) {
                onProgress(Loc.t("Vanilla $mcVersion kuruluyor", "Installing vanilla $mcVersion"))
                val vanilla = installer.installVanilla(mcVersion, includeAssets = true)
                if (vanilla.isFailure) {
                    throw vanilla.exceptionOrNull()
                        ?: IOException(Loc.t("Vanilla $mcVersion kurulamadı", "Could not install vanilla $mcVersion"))
                }
            }
            val baseInfo = installer.installedInfo(mcVersion)
                ?: throw IOException(Loc.t("Vanilla $mcVersion bilgisi okunamadı", "Could not read vanilla $mcVersion info"))
            if (!parentJar.isFile) {
                throw IOException(Loc.t("Vanilla $mcVersion istemci jar'ı bulunamadı", "Vanilla $mcVersion client jar not found"))
            }

            // 2. JRE matching the Minecraft version (Java 17/21/25) from the bundled runtime.
            val javaVersion = engine.javaVersionFor(mcVersion)
            val jreDir = assets.prepare(javaVersion) { onProgress(it) }
            val javaBin = File(jreDir, "bin/java")
            if (!javaBin.isFile) {
                throw IOException(
                    Loc.t(
                        "Java çalıştırılabilir dosyası yok: ${javaBin.absolutePath}",
                        "Java executable not found: ${javaBin.absolutePath}",
                    ),
                )
            }

            // 3. Loader version + official installer jar.
            val loaderVersion = latestVersion(mcVersion, kind)
                ?: throw IOException(Loc.t("$mcVersion için $label sürümü bulunamadı", "No $label version found for $mcVersion"))
            val installerJar = File(
                File(paths.root, "installers"),
                installerFileName(kind, mcVersion, loaderVersion),
            )
            val partJar = File(installerJar.parentFile, installerJar.name + ".part")
            if (installerJar.isFile && !isValidInstallerJar(installerJar)) installerJar.delete()
            if (!installerJar.isFile) {
                onProgress(Loc.t("$label $loaderVersion indiriliyor", "Downloading $label $loaderVersion"))
                val url = installerUrl(kind, mcVersion, loaderVersion)
                NetFiles.download(url, partJar) { downloaded, total ->
                    if (total > 0L) {
                        val pct = (downloaded * 100 / total).toInt().coerceIn(0, 100)
                        onProgress("$label installer %$pct")
                    }
                }
                if (installerJar.exists()) installerJar.delete()
                if (!partJar.renameTo(installerJar)) {
                    partJar.copyTo(installerJar, overwrite = true)
                    partJar.delete()
                }
            }
            if (!isValidInstallerJar(installerJar)) {
                installerJar.delete()
                throw IOException(
                    Loc.t(
                        "$label installer indirilemedi veya bozuk: $installerJar",
                        "$label installer could not be downloaded or is corrupt: $installerJar",
                    ),
                )
            }

            // 4. The official installer refuses to run without a launcher profile file;
            //    a minimal one is enough (it is not our own instance store).
            paths.root.mkdirs()
            paths.librariesDir.mkdirs()
            val launcherProfiles = File(paths.root, "launcher_profiles.json")
            if (!launcherProfiles.exists()) launcherProfiles.writeText("{\"profiles\":{}}")
            val tmpDir = File(assets.cacheDir, "forge-installer-tmp").apply { mkdirs() }

            // 5. Run the installer headless as a child process on the bundled JRE.
            onProgress(Loc.t("$label kurulumu başlatılıyor", "Starting $label installer"))
            val runStartedAt = System.currentTimeMillis()
            val command = listOf(
                javaBin.absolutePath,
                "-Djava.awt.headless=true",
                "-Djava.io.tmpdir=${tmpDir.absolutePath}",
                "-jar", installerJar.absolutePath,
                "--installClient", paths.root.absolutePath,
            )
            val processBuilder = ProcessBuilder(command)
            processBuilder.directory(paths.root)
            processBuilder.redirectErrorStream(true)
            val env = processBuilder.environment()
            // The bundled JRE's bin/java is linked against libjli.so with no DT_RPATH/DT_RUNPATH
            // (Android linker64), so the child process needs the JRE lib dirs on LD_LIBRARY_PATH,
            // exactly like the legacy child-process launcher (JvmCommandBuilder) / probeExec.
            // (The RequiresSetenv trap from EngineLauncher only affects the in-process JNI launch;
            // here it is a fresh child process whose JAVA_HOME/bin is this same JRE.)
            env["LD_LIBRARY_PATH"] = listOf("lib", "lib/server", "lib/jli")
                .joinToString(":") { File(jreDir, it).absolutePath }
            // Child JVMs still get Android's native heap pointer tagging (the manifest opt-out
            // only covers the app's own process), which makes the bundled JRE abort with
            // "Pointer tag ... was truncated". A tiny preload library turns tagging off via
            // mallopt(M_BIONIC_SET_HEAP_TAGGING_LEVEL, NONE) before the JVM starts.
            val notag = File(assets.nativeLibDir, "libdisconotag.so")
            if (notag.exists()) env["LD_PRELOAD"] = notag.absolutePath
            env["JAVA_HOME"] = jreDir.absolutePath
            env["HOME"] = paths.root.absolutePath
            env["TMPDIR"] = tmpDir.absolutePath
            // Java ignores TMPDIR; processors spawned by the installer get the writable
            // tmpdir through the JVM's own option-injection variable.
            env["JAVA_TOOL_OPTIONS"] = "-Djava.io.tmpdir=${tmpDir.absolutePath}"
            env["PATH"] = File(jreDir, "bin").absolutePath + ":" + (env["PATH"] ?: "/system/bin")
            val process = try {
                processBuilder.start()
            } catch (e: Exception) {
                throw IOException(
                    Loc.t(
                        "$label installer başlatılamadı: ${e.message ?: e.javaClass.simpleName}",
                        "Could not start $label installer: ${e.message ?: e.javaClass.simpleName}",
                    ),
                    e,
                )
            }
            android.util.Log.i("ForgeInstaller", "installer started: ${command.joinToString(" ")}")

            val tail = ArrayDeque<String>()
            val tailLock = Any()
            val reader = Thread({
                try {
                    process.inputStream.bufferedReader(Charsets.UTF_8).use { input ->
                        while (true) {
                            val raw = input.readLine() ?: break
                            val line = raw.trim()
                            if (line.isEmpty()) continue
                            synchronized(tailLock) {
                                tail.addLast(line)
                                while (tail.size > MAX_LOG_LINES) tail.removeFirst()
                            }
                            onProgress(line.take(160))
                        }
                    }
                } catch (_: Exception) {
                    // Stream closed by process teardown.
                }
            }, "forge-installer-log").apply {
                isDaemon = true
                start()
            }

            val exitCode = try {
                while (!process.waitFor(250, TimeUnit.MILLISECONDS)) {
                    val timedOut = System.currentTimeMillis() - runStartedAt > INSTALL_TIMEOUT_MS
                    val cancelled = !currentCoroutineContext().isActive
                    if (timedOut || cancelled) {
                        teardownProcess(process)
                        if (cancelled) throw CancellationException(Loc.t("Yükleyici kurulumu durduruldu", "Installer stopped"))
                        val recent = tailText(tail, tailLock, 4)
                        throw IOException(
                            Loc.t("$label kurulumu zaman aşımına uğradı", "$label installation timed out") +
                                if (recent.isNotBlank()) ": $recent" else "",
                        )
                    }
                }
                process.exitValue()
            } finally {
                runCatching { reader.join(2000) }
                runCatching { process.inputStream.close() }
            }
            android.util.Log.i("ForgeInstaller", "installer exit=$exitCode tail=${tailText(tail, tailLock, 8)}")
            if (exitCode != 0) {
                val recent = tailText(tail, tailLock, 6)
                throw IOException(
                    Loc.t("$label kurulumu başarısız (kod $exitCode)", "$label installation failed (code $exitCode)") +
                        if (recent.isNotBlank()) ": $recent" else "",
                )
            }

            // 6. Parse the profile JSON the installer wrote to versions/<profileId>/<profileId>.json.
            val generatedId = findGeneratedProfile(kind, mcVersion, loaderVersion, runStartedAt)
                ?: throw IOException(
                    Loc.t(
                        "$label kurulumu profil JSON'u oluşturmadı (beklenen: versions/" +
                            "${profileId(kind, mcVersion, loaderVersion)}/...)",
                        "$label installation did not create a profile JSON (expected: versions/" +
                            "${profileId(kind, mcVersion, loaderVersion)}/...)",
                    ),
                )
            val profileFile = File(File(paths.versionsDir, generatedId), "$generatedId.json")
            val profile = json.parseToJsonElement(profileFile.readText()).jsonObject
            val mainClass = profile["mainClass"].asString()?.takeIf { it.isNotBlank() }
                ?: throw IOException(Loc.t("$label profilinde mainClass yok: $profileFile", "No mainClass in $label profile: $profileFile"))
            val inheritsFrom = profile["inheritsFrom"].asString()?.takeIf { it.isNotBlank() } ?: mcVersion

            onProgress(Loc.t("$label kütüphaneleri denetleniyor", "Checking $label libraries"))
            val profileLibraries = downloadProfileLibraries(profile, kind, onProgress)

            val arguments = profile["arguments"] as? JsonObject
            val jvmArgs = ArrayList<String>()
            val gameArgs = ArrayList<String>()
            parseArguments(arguments?.get("jvm") as? JsonArray, jvmArgs)
            parseArguments(arguments?.get("game") as? JsonArray, gameArgs)
            // Legacy profiles (older Forge) use a single whitespace-separated string whose
            // auth/asset placeholders are already covered by the vanilla args on launch,
            // so such flag/value pairs are dropped; loader-specific extras are kept.
            profile["minecraftArguments"].asString()?.takeIf { it.isNotBlank() }?.let { legacy ->
                appendLegacyArguments(legacy, gameArgs)
            }

            // 7. Write the launcher marker next to the installer's profile JSON.
            JsonFiles.write(
                File(File(paths.versionsDir, generatedId), "disco-version.json"),
                InstalledVersionInfo(
                    versionId = generatedId,
                    mainClass = mainClass,
                    assetIndexId = baseInfo.assetIndexId,
                    inheritsFrom = inheritsFrom,
                    // The launch classpath needs the parent version's libraries AND the profile's own
                    // (including the patched client jar the installer's processors generated).
                    libraries = (baseInfo.libraries + profileLibraries).distinct(),
                    jvmArgs = jvmArgs,
                    gameArgs = gameArgs,
                ),
            )

            val effectiveVersion = loaderVersionFromProfileId(kind, mcVersion, generatedId, loaderVersion)
            onProgress(Loc.t("$label $effectiveVersion hazır", "$label $effectiveVersion ready"))
            Result.success(effectiveVersion)
        } catch (e: CancellationException) {
            android.util.Log.i("ForgeInstaller", "${loaderLabel(kind)} install cancelled")
            onProgress(Loc.t("Kurulum durduruldu", "Installation stopped"))
            throw e
        } catch (e: Exception) {
            val message = e.message ?: Loc.t("${loaderLabel(kind)} kurulumu başarısız", "${loaderLabel(kind)} installation failed")
            android.util.Log.e("ForgeInstaller", "${loaderLabel(kind)} install failed: $message", e)
            onProgress(message)
            Result.failure(e)
        }
    }

    /**
     * Stops the installer and any processor JVMs it spawned. Linux keeps the
     * parent/child links in `/proc/<pid>/stat`; descendants are killed too so
     * nothing keeps running (or holds the log pipe) after a cancel/timeout.
     */
    private fun teardownProcess(process: Process) {
        val rootPid = processPid(process)
        val descendants = if (rootPid != null) descendantPids(rootPid) else emptyList()
        runCatching { process.destroy() }
        if (!runCatching { process.waitFor(1500, TimeUnit.MILLISECONDS) }.getOrDefault(false)) {
            runCatching { process.destroyForcibly() }
            runCatching { process.waitFor(1500, TimeUnit.MILLISECONDS) }
        }
        for (pid in descendants.asReversed()) runCatching { android.system.Os.kill(pid, 9) }
        if (rootPid != null && process.isAlive) runCatching { android.system.Os.kill(rootPid, 9) }
    }

    private fun processPid(process: Process): Int? = runCatching {
        val method = process.javaClass.getMethod("pid")
        (method.invoke(process) as? Number)?.toInt()
    }.getOrNull()

    private fun descendantPids(rootPid: Int): List<Int> {
        val parentOf = HashMap<Int, Int>()
        runCatching {
            File("/proc").listFiles()?.forEach { dir ->
                val pid = dir.name.toIntOrNull() ?: return@forEach
                val stat = runCatching { File(dir, "stat").readText() }.getOrNull() ?: return@forEach
                val close = stat.lastIndexOf(')')
                if (close <= 0) return@forEach
                val fields = stat.substring(close + 1).trim().split(Regex("\\s+"))
                fields.getOrNull(1)?.toIntOrNull()?.let { parentOf[pid] = it }
            }
        }
        val result = ArrayList<Int>()
        val queue = ArrayDeque<Int>()
        queue.add(rootPid)
        while (queue.isNotEmpty()) {
            val parent = queue.removeFirst()
            for ((pid, ppid) in parentOf) {
                if (ppid == parent && pid != rootPid && pid !in result) {
                    result.add(pid)
                    queue.add(pid)
                }
            }
        }
        return result
    }

    /**
     * Finds the profile the installer just generated: the expected id first,
     * otherwise a freshly written `versions/<id>/<id>.json` whose `inheritsFrom`
     * is [mcVersion] and whose id mentions the loader.
     */
    private fun findGeneratedProfile(
        kind: String,
        mcVersion: String,
        loaderVersion: String,
        runStartedAt: Long,
    ): String? {
        val expected = profileId(kind, mcVersion, loaderVersion)
        if (File(File(paths.versionsDir, expected), "$expected.json").isFile) return expected

        val loaderMark = if (kind == LOADER_NEOFORGE) "neoforge" else "forge"
        val dirs = paths.versionsDir.listFiles { f -> f.isDirectory } ?: return null
        return dirs.asSequence()
            .filter { it.name != mcVersion }
            .mapNotNull { dir ->
                val file = File(dir, "${dir.name}.json")
                if (!file.isFile || file.lastModified() < runStartedAt - 5_000L) return@mapNotNull null
                val obj = runCatching { json.parseToJsonElement(file.readText()).jsonObject }.getOrNull()
                    ?: return@mapNotNull null
                val inherits = obj["inheritsFrom"].asString()
                val id = obj["id"].asString() ?: dir.name
                val matches = inherits == mcVersion && id.contains(loaderMark, ignoreCase = true)
                if (matches) Triple(dir.name, id, file.lastModified()) else null
            }
            .sortedByDescending { it.third }
            .map { it.first }
            .firstOrNull()
    }

    private fun loaderVersionFromProfileId(
        kind: String,
        mcVersion: String,
        generatedId: String,
        requestedVersion: String,
    ): String {
        val expected = profileId(kind, mcVersion, requestedVersion)
        if (generatedId == expected) return requestedVersion
        return when (kind) {
            LOADER_FORGE -> {
                val prefix = "$mcVersion-forge-"
                if (generatedId.startsWith(prefix)) generatedId.removePrefix(prefix) else generatedId
            }
            LOADER_NEOFORGE -> {
                if (generatedId.startsWith("neoforge-")) generatedId.removePrefix("neoforge-") else generatedId
            }
            else -> requestedVersion
        }
    }

    /**
     * Ensures every applicable profile library is in `libraries/` and returns
     * their Maven-style relative paths. Handles both `downloads.artifact`
     * (with or without URL) and plain `name` (+ optional `url`) coordinates.
     */
    private suspend fun downloadProfileLibraries(
        profile: JsonObject,
        kind: String,
        onProgress: (String) -> Unit,
    ): List<String> {
        val libraries = profile["libraries"] as? JsonArray ?: return emptyList()
        val libRoot = paths.librariesDir
        val libRootPath = libRoot.canonicalPath + File.separator
        val defaultMaven = if (kind == LOADER_NEOFORGE) NEOFORGE_MAVEN_BASE else FORGE_MAVEN_BASE
        val label = loaderLabel(kind)
        val pathsOut = ArrayList<String>()
        val seen = HashSet<String>()
        var done = 0
        for (element in libraries) {
            val obj = element as? JsonObject ?: continue
            if (!rulesAllow(obj["rules"] as? JsonArray)) continue
            val artifact = ((obj["downloads"] as? JsonObject)?.get("artifact")) as? JsonObject
            val name = obj["name"].asString()
            val path = artifact?.get("path").asString()?.takeIf { it.isNotBlank() }
                ?: name?.let { mavenPath(it) }
                ?: continue
            if (!seen.add(path)) continue
            val dest = File(libRoot, path)
            if (!dest.canonicalPath.startsWith(libRootPath)) {
                throw IOException(Loc.t("Kütüphane hedef dışına çıkıyor: $name", "Library path escapes target: $name"))
            }
            pathsOut += path
            done++
            onProgress(Loc.t("$label kütüphaneleri $done/${libraries.size}", "$label libraries $done/${libraries.size}"))
            if (dest.isFile && dest.length() > 0L) continue

            val downloadUrl = artifact?.get("url").asString()?.takeIf { it.isNotBlank() }
                ?: obj["url"].asString()?.takeIf { it.isNotBlank() }?.let { joinUrl(it, path) }
                ?: if (artifact == null) joinUrl(defaultMaven, path) else null
            if (downloadUrl == null) {
                // Artifacts produced locally by the installer's processors have an empty URL;
                // they must exist on disk after a successful installer run.
                throw IOException(
                    Loc.t("Kurulum sonrası kütüphane bulunamadı: $path", "Library not found after installation: $path"),
                )
            }
            NetFiles.download(downloadUrl, dest)
        }
        return pathsOut
    }

    /** Collects `arguments.jvm` / `arguments.game` entries (plain strings or rule objects). */
    private fun parseArguments(section: JsonArray?, out: MutableList<String>) {
        if (section == null) return
        for (element in section) {
            when (element) {
                is JsonPrimitive -> element.contentOrNull?.let { out += it }
                is JsonObject -> {
                    if (!rulesAllow(element["rules"] as? JsonArray)) continue
                    when (val value = element["value"]) {
                        is JsonPrimitive -> value.contentOrNull?.let { out += it }
                        is JsonArray -> value.forEach { item ->
                            (item as? JsonPrimitive)?.contentOrNull?.let { out += it }
                        }
                        else -> Unit
                    }
                }
                else -> Unit
            }
        }
    }

    /**
     * Splits legacy `minecraftArguments` on whitespace. Flag/value pairs whose
     * value needs a placeholder this launcher does not expand (`${auth_uuid}`,
     * `${game_directory}`, ...) are skipped because EngineLauncher already
     * passes the same options with real values.
     */
    private fun appendLegacyArguments(raw: String, out: MutableList<String>) {
        val tokens = raw.split(Regex("\\s+")).filter { it.isNotBlank() }
        var i = 0
        while (i < tokens.size) {
            val token = tokens[i]
            if (token.startsWith("--") && i + 1 < tokens.size && !tokens[i + 1].startsWith("--")) {
                val value = tokens[i + 1]
                if (!hasUnresolvedPlaceholder(value)) {
                    out += token
                    out += value
                }
                i += 2
            } else {
                if (token.startsWith("--") || !hasUnresolvedPlaceholder(token)) out += token
                i++
            }
        }
    }

    /** True when [value] still contains a `${...}` placeholder other than the four expanded at launch. */
    private fun hasUnresolvedPlaceholder(value: String): Boolean {
        if (!value.contains("\${")) return false
        val stripped = value
            .replace("\${library_directory}", "")
            .replace("\${classpath_separator}", "")
            .replace("\${version_name}", "")
            .replace("\${classpath}", "")
        return stripped.contains("\${")
    }

    /**
     * Simplified Mojang rule evaluation for the Android ("linux") platform:
     * unconditional and linux rules apply (last match wins), feature-gated
     * rules and rules for other operating systems are skipped.
     */
    private fun rulesAllow(rules: JsonArray?): Boolean {
        if (rules == null || rules.isEmpty()) return true
        var allowed = false
        for (element in rules) {
            val obj = element as? JsonObject ?: continue
            val action = obj["action"].asString() ?: continue
            if (obj["features"] != null) continue
            val os = (obj["os"] as? JsonObject)?.get("name").asString()
            if (os == null || os == "linux") {
                allowed = action == "allow"
            }
        }
        return allowed
    }

    /** "group:artifact:version[:classifier][@ext]" -> Maven repository relative path. */
    private fun mavenPath(name: String): String? {
        val coord = name.substringBefore('@')
        val ext = name.substringAfter('@', "jar").ifBlank { "jar" }
        val parts = coord.split(':')
        if (parts.size < 3) return null
        val group = parts[0].takeIf { it.isNotBlank() } ?: return null
        val artifact = parts[1].takeIf { it.isNotBlank() } ?: return null
        val version = parts[2].takeIf { it.isNotBlank() } ?: return null
        val classifier = parts.getOrNull(3)?.takeIf { it.isNotBlank() }
        val file = buildString {
            append(artifact).append('-').append(version)
            if (classifier != null) append('-').append(classifier)
            append('.').append(ext)
        }
        return group.replace('.', '/') + "/" + artifact + "/" + version + "/" + file
    }

    private fun joinUrl(base: String, path: String): String =
        base.trimEnd('/') + "/" + path.trimStart('/')

    private fun installerFileName(kind: String, mcVersion: String, loaderVersion: String): String =
        if (kind == LOADER_NEOFORGE) {
            "neoforge-$loaderVersion-installer.jar"
        } else {
            "forge-$mcVersion-$loaderVersion-installer.jar"
        }

    private fun installerUrl(kind: String, mcVersion: String, loaderVersion: String): String =
        if (kind == LOADER_NEOFORGE) {
            "$NEOFORGE_MAVEN_BASE/net/neoforged/neoforge/$loaderVersion/neoforge-$loaderVersion-installer.jar"
        } else {
            val full = "$mcVersion-$loaderVersion"
            "$FORGE_MAVEN_BASE/net/minecraftforge/forge/$full/forge-$full-installer.jar"
        }

    private fun isValidInstallerJar(file: File): Boolean = runCatching {
        ZipFile(file).use { zip ->
            zip.getEntry("install_profile.json") != null || zip.getEntry("version.json") != null
        }
    }.getOrDefault(false)

    private fun tailText(tail: ArrayDeque<String>, lock: Any, count: Int): String =
        synchronized(lock) { tail.takeLast(count).joinToString(" | ") }

    private fun normalize(loader: String): String {
        val value = loader.trim().lowercase()
        return if (value == LOADER_NEOFORGE || value == "neo-forge") LOADER_NEOFORGE else value
    }

    private fun loaderLabel(kind: String): String = if (kind == LOADER_NEOFORGE) "NeoForge" else "Forge"

    /**
     * NeoForge artifact prefix for a Minecraft version:
     * 1.20.2 -> 20.2., 1.20.4 -> 20.4., 1.20.6 -> 20.6., 1.21(.x) -> 21.x.
     * Returns null for versions NeoForge does not support (1.20.1 and older, odd 1.20.x).
     */
    private fun neoforgePrefix(mcVersion: String): String? {
        when (mcVersion.trim()) {
            "1.20.2" -> return "20.2."
            "1.20.4" -> return "20.4."
            "1.20.6" -> return "20.6."
        }
        val match = Regex("""^1\.21(?:\.(\d+))?$""").matchEntire(mcVersion.trim()) ?: return null
        val patch = match.groupValues[1].toIntOrNull() ?: 0
        return "21.$patch."
    }

    private fun compareNumeric(a: String, b: String): Int {
        val pa = a.substringBefore('-').substringBefore('+').split('.').map { it.toIntOrNull() ?: 0 }
        val pb = b.substringBefore('-').substringBefore('+').split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val diff = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return a.compareTo(b)
    }

    private fun get(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", Http.USER_AGENT).build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}: $url")
            return response.body?.string() ?: throw IOException(Loc.t("Boş yanıt: $url", "Empty response: $url"))
        }
    }

    companion object {
        const val LOADER_FORGE = "forge"
        const val LOADER_NEOFORGE = "neoforge"

        private const val FORGE_PROMOTIONS_URL =
            "https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json"
        private const val FORGE_MAVEN_METADATA_URL =
            "https://maven.minecraftforge.net/net/minecraftforge/forge/maven-metadata.xml"
        private const val NEOFORGE_MAVEN_METADATA_URL =
            "https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml"
        private const val FORGE_MAVEN_BASE = "https://maven.minecraftforge.net"
        private const val NEOFORGE_MAVEN_BASE = "https://maven.neoforged.net/releases"

        private val FORGE_MC_REGEX = Regex("""^1\.\d+(?:\.\d+)?$""")
        private val XML_VERSION = Regex("<version>([^<]+)</version>")

        private const val MAX_LOG_LINES = 24
        private const val INSTALL_TIMEOUT_MS = 8 * 60 * 1000L
    }
}

/** Safe string access for JSON values that may be missing, null or of another type. */
private fun JsonElement?.asString(): String? = (this as? JsonPrimitive)?.contentOrNull
