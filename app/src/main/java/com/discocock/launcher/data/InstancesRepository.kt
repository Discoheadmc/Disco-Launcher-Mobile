package com.discocock.launcher.data

import android.content.Context
import com.discocock.launcher.util.JsonFiles
import com.discocock.launcher.util.LauncherPaths
import com.discocock.launcher.util.Loc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class Instance(
    val id: String,
    val name: String,
    val versionId: String,
    val icon: String = "minecraft",
    val javaMemoryMb: Int = 2048,
    val serverAddress: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    /** Mod loader: "" (vanilla), "fabric", "forge" or "neoforge". */
    val loader: String = "",
    /**
     * Installed loader version, in the form the loader's [InstancesRepository.isInstalled]
     * profile lookup expects (Fabric: loader version; Forge: e.g. `49.2.13`; NeoForge: e.g. `20.4.253`).
     */
    val loaderVersion: String = "",
)

@Serializable
private data class InstanceStore(val instances: List<Instance> = emptyList())

class InstancesRepository(private val context: Context, private val paths: LauncherPaths) {

    private val file = File(context.filesDir, "instances.json")
    private val mutex = Mutex()

    private val _instances = MutableStateFlow<List<Instance>>(emptyList())
    val instances: StateFlow<List<Instance>> = _instances.asStateFlow()

    val gamesRoot: File get() = paths.root

    suspend fun load() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val store = JsonFiles.read(file, InstanceStore())
                _instances.value = store.instances.sortedBy { it.createdAt }
            }
        }
    }

    suspend fun create(name: String, versionId: String, memoryMb: Int): Result<Instance> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException(Loc.t("Instance adı boş olamaz", "Instance name cannot be empty")))
        }
        val instance = Instance(
            id = "inst-" + System.currentTimeMillis().toString(36),
            name = trimmed,
            versionId = versionId,
            javaMemoryMb = memoryMb,
        )
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val store = JsonFiles.read(file, InstanceStore())
                val next = InstanceStore(store.instances + instance)
                JsonFiles.write(file, next)
                _instances.value = next.instances.sortedBy { it.createdAt }
            }
        }
        return Result.success(instance)
    }

    suspend fun update(updated: Instance) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val store = JsonFiles.read(file, InstanceStore())
                val next = InstanceStore(store.instances.map { if (it.id == updated.id) updated else it })
                JsonFiles.write(file, next)
                _instances.value = next.instances.sortedBy { it.createdAt }
            }
        }
    }

    suspend fun delete(id: String) {
        withContext(Dispatchers.IO) {
            val dir = File(paths.root, id)
            dir.deleteRecursively()
            mutex.withLock {
                val store = JsonFiles.read(file, InstanceStore())
                val next = InstanceStore(store.instances.filterNot { it.id == id })
                JsonFiles.write(file, next)
                _instances.value = next.instances.sortedBy { it.createdAt }
            }
        }
    }

    fun instanceDir(instance: Instance): File = File(paths.root, instance.id)

    /**
     * True only when the install finished (the manifest marker is written last),
     * so a version cancelled halfway is never treated as installed.
     */
    fun isInstalled(instance: Instance): Boolean {
        val dir = File(paths.versionsDir, instance.versionId)
        val parentReady = File(dir, "disco-version.json").exists() && File(dir, instance.versionId + ".jar").exists()
        if (!parentReady) return false
        val loader = instance.loader.trim().lowercase()
        if (loader == LOADER_FABRIC || loader == LOADER_FORGE || loader == LOADER_NEOFORGE) {
            // A loader was requested: the instance only counts as installed once the
            // loader profile marker exists (failed/partial loader installs stay retryable).
            if (instance.loaderVersion.isBlank()) return false
            val profileId = loaderProfileId(instance) ?: return false
            return File(File(paths.versionsDir, profileId), "disco-version.json").exists()
        }
        return true
    }

    /**
     * Profile folder name for a loader instance, or null for vanilla/unknown loaders.
     * Must match FabricInstaller.profileId and ForgeInstaller.profileId (kept as a
     * small format rule here so the repository does not depend on the installers).
     */
    private fun loaderProfileId(instance: Instance): String? {
        val version = instance.versionId
        val loaderVersion = instance.loaderVersion
        return when (instance.loader.trim().lowercase()) {
            LOADER_FABRIC -> "fabric-loader-$loaderVersion-$version"
            LOADER_FORGE -> when {
                loaderVersion.startsWith("$version-forge-") -> loaderVersion
                loaderVersion.startsWith(version) && loaderVersion.contains("forge", ignoreCase = true) -> loaderVersion
                else -> "$version-forge-$loaderVersion"
            }
            LOADER_NEOFORGE -> if (loaderVersion.startsWith("neoforge-")) loaderVersion else "neoforge-$loaderVersion"
            else -> null
        }
    }

    companion object {
        const val LOADER_FABRIC = "fabric"
        const val LOADER_FORGE = "forge"
        const val LOADER_NEOFORGE = "neoforge"
    }
}
