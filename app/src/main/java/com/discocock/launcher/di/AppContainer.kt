package com.discocock.launcher.di

import android.content.Context
import com.discocock.launcher.data.AccountsRepository
import com.discocock.launcher.data.InstanceTransfer
import com.discocock.launcher.data.InstancesRepository
import com.discocock.launcher.data.SettingsRepository
import com.discocock.launcher.data.SkinsRepository
import com.discocock.launcher.engine.EngineAssets
import com.discocock.launcher.engine.EngineLauncher
import com.discocock.launcher.game.DownloadManager
import com.discocock.launcher.game.FabricInstaller
import com.discocock.launcher.game.ForgeInstaller
import com.discocock.launcher.game.GameInstaller
import com.discocock.launcher.game.GameLauncher
import com.discocock.launcher.game.ModsManager
import com.discocock.launcher.game.MrpackInstaller
import com.discocock.launcher.game.RuntimeManager
import com.discocock.launcher.game.SkinServer
import com.discocock.launcher.net.CurseForgeApi
import com.discocock.launcher.net.MicrosoftAuth
import com.discocock.launcher.net.MojangApi
import com.discocock.launcher.net.ModrinthApi
import com.discocock.launcher.util.LauncherPaths
import java.io.File

/** Simple manual DI container; owned by [com.discocock.launcher.DiscoApplication]. */
class AppContainer(val appContext: Context) {

    val paths = LauncherPaths(appContext)

    val settings = SettingsRepository(appContext)
    val skins = SkinsRepository(paths)
    val accounts = AccountsRepository(appContext) { id -> skins.removeAccount(id) }
    val skinServer = SkinServer(skins)
    val instances = InstancesRepository(appContext, paths)
    val transfer = InstanceTransfer(paths, instances)
    val mojang = MojangApi()
    val modrinth = ModrinthApi()
    val curseforge = CurseForgeApi(settings)
    val microsoftAuth = MicrosoftAuth()
    val runtimes = RuntimeManager(paths)
    val launcher = GameLauncher(paths)
    val installer = GameInstaller(paths, mojang)
    val fabric = FabricInstaller(paths, installer)
    val mrpackInstaller = MrpackInstaller()

    // GPL-3.0 in-process runtime (Zalith/Pojav-derived JNI + LWJGL-Android + bundled JREs).
    val engineAssets = EngineAssets(appContext, File(appContext.filesDir, "engine"))
    val engine = EngineLauncher(appContext, paths, engineAssets)

    // Forge/NeoForge installers need the bundled JRE (EngineAssets) and the Java-version rule (EngineLauncher).
    val forgeInstaller = ForgeInstaller(paths, installer, engineAssets, engine)

    val mods = ModsManager(paths, instances, modrinth)
    val downloads = DownloadManager(appContext, installer, runtimes, mrpackInstaller, instances, fabric, forgeInstaller)
}
