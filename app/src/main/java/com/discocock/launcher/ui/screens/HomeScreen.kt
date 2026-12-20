package com.discocock.launcher.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.GameActivity
import com.discocock.launcher.data.Account
import com.discocock.launcher.data.Instance
import com.discocock.launcher.game.DownloadManager
import com.discocock.launcher.game.GameInstaller
import com.discocock.launcher.game.GameLauncher
import com.discocock.launcher.game.InstalledRuntime
import com.discocock.launcher.game.RuntimeManager
import com.discocock.launcher.net.ManifestVersion
import com.discocock.launcher.ui.AccountAvatar
import com.discocock.launcher.ui.LocalWideLayout
import com.discocock.launcher.ui.components.Eyebrow
import com.discocock.launcher.ui.components.GlassButton
import com.discocock.launcher.ui.components.GlassCard
import com.discocock.launcher.ui.components.GlassChip
import com.discocock.launcher.ui.components.GlassDivider
import com.discocock.launcher.ui.components.GlassShape
import com.discocock.launcher.ui.components.GlassShapeSmall
import com.discocock.launcher.ui.components.GradientButton
import com.discocock.launcher.ui.components.OnAccent
import com.discocock.launcher.ui.components.SectionTitle
import com.discocock.launcher.ui.components.glass
import com.discocock.launcher.ui.theme.DiscoOnSurfaceMuted
import com.discocock.launcher.ui.theme.DiscoSuccess
import com.discocock.launcher.ui.theme.DiscoViolet
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.t
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(onOpenVersions: () -> Unit, onOpenRuntime: () -> Unit, onOpenAccounts: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    val scope = rememberCoroutineScope()
    val wide = LocalWideLayout.current

    val instances by container.instances.instances.collectAsState()
    val accounts by container.accounts.accounts.collectAsState()
    val activeId by container.accounts.activeId.collectAsState()
    val installProgress by container.installer.progress.collectAsState()
    val runtimeProgress by container.runtimes.progress.collectAsState()
    val activeDownloads by container.downloads.active.collectAsState()
    val launchState by container.launcher.state.collectAsState()
    val runtimes by container.runtimes.runtimes.collectAsState()

    val activeAccount = accounts.firstOrNull { it.id == activeId }

    // Latest stable version for the featured card (manifest is cached in MojangApi).
    var latest by remember { mutableStateOf<ManifestVersion?>(null) }
    var manifestError by remember { mutableStateOf<String?>(null) }
    var manifestLoading by remember { mutableStateOf(true) }
    var manifestTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(manifestTick) {
        manifestLoading = true
        manifestError = null
        val result = runCatching { container.mojang.versionManifest().firstOrNull { it.type == "release" } }
        latest = result.getOrNull()
        manifestError = result.exceptionOrNull()?.message
        manifestLoading = false
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var detailInstance by remember { mutableStateOf<Instance?>(null) }
    var modsInstance by remember { mutableStateOf<Instance?>(null) }
    var launchError by remember { mutableStateOf<String?>(null) }
    var showLog by remember { mutableStateOf(false) }
    var exportInstance by remember { mutableStateOf<Instance?>(null) }
    var pendingExport by remember { mutableStateOf<Instance?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }

    // Dışa aktarma: CreateDocument ile hedef .zip seçilir, ardından InstanceTransfer.export çalışır.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        val ins = pendingExport
        pendingExport = null
        if (uri != null && ins != null) {
            scope.launch {
                val result = runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        container.transfer.export(ins, out).getOrThrow()
                    } ?: error(Loc.t("Çıktı akışı açılamadı", "Could not open output stream"))
                }
                result.onSuccess {
                    infoMessage = Loc.t("Dışa aktarıldı: ${ins.name}.zip", "Exported: ${ins.name}.zip")
                }.onFailure {
                    launchError = Loc.t(
                        "Dışa aktarma başarısız: ${it.message ?: it.javaClass.simpleName}",
                        "Export failed: ${it.message ?: it.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    // İçe aktarma: OpenDocument ile .zip seçilir, ardından InstanceTransfer.import çalışır.
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        container.transfer.import(input).getOrThrow()
                    } ?: error(Loc.t("Girdi akışı açılamadı", "Could not open input stream"))
                }
                result.onSuccess {
                    infoMessage = Loc.t("İçe aktarıldı: ${it.name}", "Imported: ${it.name}")
                }.onFailure {
                    launchError = Loc.t(
                        "İçe aktarma başarısız: ${it.message ?: it.javaClass.simpleName}",
                        "Import failed: ${it.message ?: it.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    LaunchedEffect(exportInstance) {
        val ins = exportInstance ?: return@LaunchedEffect
        exportInstance = null
        pendingExport = ins
        val fileName = ins.name.filter { it.isLetterOrDigit() || it in " ._-" }.trim().ifBlank { "instance" }
        runCatching { exportLauncher.launch("$fileName-disco.zip") }
            .onFailure {
                pendingExport = null
                launchError = Loc.t(
                    "Dışa aktarma başlatılamadı: ${it.message}",
                    "Could not start export: ${it.message}",
                )
            }
    }

    fun quickLaunch(instance: Instance) {
        scope.launch { launchHomeInstance(context, container, instance) { msg -> launchError = msg } }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (wide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HeroCard(
                    modifier = Modifier.weight(1.55f).height(206.dp),
                    account = activeAccount,
                    onNewInstance = { showCreateDialog = true },
                    onOpenVersions = onOpenVersions,
                )
                FeaturedVersionCard(
                    modifier = Modifier.weight(1f).height(206.dp),
                    latest = latest,
                    loading = manifestLoading,
                    error = manifestError,
                    downloading = latest?.let { v -> activeDownloads.any { it.id == "version:${v.id}" } } == true,
                    onDownload = {
                        val v = latest ?: return@FeaturedVersionCard
                        container.downloads.installVersion(v.id, v.url)
                    },
                    onRetry = { manifestTick++ },
                )
            }
        } else {
            HeroCard(
                modifier = Modifier.fillMaxWidth().height(210.dp),
                account = activeAccount,
                onNewInstance = { showCreateDialog = true },
                onOpenVersions = onOpenVersions,
            )
            FeaturedVersionCard(
                modifier = Modifier.fillMaxWidth().height(205.dp),
                latest = latest,
                loading = manifestLoading,
                error = manifestError,
                downloading = latest?.let { v -> activeDownloads.any { it.id == "version:${v.id}" } } == true,
                onDownload = {
                    val v = latest ?: return@FeaturedVersionCard
                    container.downloads.installVersion(v.id, v.url)
                },
                onRetry = { manifestTick++ },
            )
        }

        if (activeDownloads.isNotEmpty() || installProgress is GameInstaller.Progress.Working ||
            runtimeProgress is RuntimeManager.RuntimeProgress.Working
        ) {
            DownloadsPanel(
                activeDownloads = activeDownloads,
                installProgress = installProgress,
                runtimeProgress = runtimeProgress,
                onCancel = { cont: String -> container.downloads.cancel(cont) },
                onCancelAll = { container.downloads.cancelAll() },
            )
        }

        val instancesBlock: @Composable (Modifier) -> Unit = { mod ->
            InstancesSection(
                modifier = mod,
                instances = instances,
                isInstalled = { container.instances.isInstalled(it) },
                onOpen = { detailInstance = it },
                onNew = { showCreateDialog = true },
                onQuickLaunch = { quickLaunch(it) },
                onImport = {
                    importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                },
            )
        }
        val accountBlock: @Composable (Modifier) -> Unit = { mod ->
            AccountColumn(
                modifier = mod,
                account = activeAccount,
                runtime = runtimes.firstOrNull(),
                onOpenAccounts = onOpenAccounts,
                onOpenRuntime = onOpenRuntime,
            )
        }
        if (wide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                instancesBlock(Modifier.weight(1.55f))
                accountBlock(Modifier.weight(1f))
            }
        } else {
            instancesBlock(Modifier.fillMaxWidth())
            accountBlock(Modifier.fillMaxWidth())
        }
    }

    if (showCreateDialog) {
        CreateInstanceDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, versionId, loader ->
                scope.launch {
                    val memory = container.settings.defaultMemoryMb.first()
                    val created = container.instances.create(name, versionId, memory)
                    if (created.isSuccess) {
                        showCreateDialog = false
                        val instance = created.getOrThrow()
                        // Zorunlu kurulum — arka planda çalışır, ekran değişse de sürer.
                        // Loader kurulumları önce vanilya ana sürümünü kurar, sonra profili ekler.
                        when (loader) {
                            "fabric" -> container.downloads.installFabric(instance)
                            "forge" -> container.downloads.installForge(instance)
                            "neoforge" -> container.downloads.installNeoForge(instance)
                            else -> container.downloads.installVersion(versionId)
                        }
                    }
                }
            },
        )
    }

    detailInstance?.let { instance ->
        InstanceDetailDialog(
            instance = instance,
            installed = container.instances.isInstalled(instance),
            runtimeInstalled = true,
            onDismiss = { detailInstance = null },
            onLaunch = {
                detailInstance = null
                quickLaunch(instance)
            },
            onInstall = {
                when (instance.loader) {
                    "fabric" ->
                        if (instance.loaderVersion.isNotBlank()) container.downloads.installFabric(instance)
                        else container.downloads.installVersion(instance.versionId)
                    "forge" -> container.downloads.installForge(instance)
                    "neoforge" -> container.downloads.installNeoForge(instance)
                    else -> container.downloads.installVersion(instance.versionId)
                }
            },
            onSave = { ram, server ->
                scope.launch {
                    container.instances.update(
                        instance.copy(javaMemoryMb = ram, serverAddress = server.trim()),
                    )
                    detailInstance = null
                }
            },
            onShowLog = { showLog = true },
            onOpenMods = {
                detailInstance = null
                modsInstance = instance
            },
            onDelete = {
                detailInstance = null
                scope.launch { container.instances.delete(instance.id) }
            },
            onExport = {
                detailInstance = null
                exportInstance = instance
            },
        )
    }

    when (val state = launchState) {
        is GameLauncher.LaunchState.Failed -> {
            AlertDialog(
                onDismissRequest = { container.launcher.acknowledge() },
                title = { Text(t("Başlatılamadı", "Launch failed")) },
                text = { Text(state.message) },
                confirmButton = {
                    TextButton(onClick = { container.launcher.acknowledge() }) { Text(t("Tamam", "OK")) }
                },
            )
        }
        is GameLauncher.LaunchState.Exited -> {
            AlertDialog(
                onDismissRequest = { container.launcher.acknowledge() },
                title = { Text(t("Oyun çıktı — kod ${state.code}", "Game exited — code ${state.code}")) },
                text = {
                    Column {
                        Text(
                            if (state.code == 0) t("Normal çıkış.", "Normal exit.")
                            else t("JVM çalıştı ve sonlandı.", "JVM ran and terminated."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            state.log.takeLast(24).joinToString("\n"),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 24,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { container.launcher.acknowledge() }) { Text(t("Tamam", "OK")) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showLog = true
                        container.launcher.acknowledge()
                    }) { Text(t("Tüm log", "Full log")) }
                },
            )
        }
        else -> Unit
    }

    if (showLog) {
        LogDialog(lines = container.launcher.logSnapshot(), onDismiss = { showLog = false })
    }

    modsInstance?.let { instance ->
        ModsDialog(instance = instance, onDismiss = { modsInstance = null })
    }

    launchError?.let { message ->
        AlertDialog(
            onDismissRequest = { launchError = null },
            title = { Text(t("Hata", "Error")) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { launchError = null }) { Text(t("Tamam", "OK")) } },
        )
    }

    infoMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { infoMessage = null },
            title = { Text(t("Tamamlandı", "Done")) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { infoMessage = null }) { Text(t("Tamam", "OK")) } },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Home blocks
// ---------------------------------------------------------------------------------------------

@Composable
private fun HeroCard(
    modifier: Modifier,
    account: Account?,
    onNewInstance: () -> Unit,
    onOpenVersions: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(modifier.glass(GlassShape).clip(GlassShape)) {
        // Decorative glow blob in the corner.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 40.dp, y = (-46).dp)
                .size(190.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.38f), Color.Transparent))),
        )
        Column(Modifier.fillMaxSize().padding(22.dp)) {
            Eyebrow(
                if (account != null) t("Hoş geldin, ${account.username}", "Welcome, ${account.username}")
                else t("Hoş geldin", "Welcome"),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Minecraft Java",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Bold,
                    brush = Brush.horizontalGradient(
                        listOf(Color.White, accent, DiscoViolet),
                    ),
                ),
                maxLines = 1,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                t(
                    "Dünyalar seni bekliyor. Bir sürüm seç, gerisini bize bırak.",
                    "Worlds are waiting for you. Pick a version and leave the rest to us.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GradientButton(
                    text = t("Yeni Instance", "New Instance"),
                    icon = Icons.Rounded.Add,
                    onClick = onNewInstance,
                )
                GlassButton(
                    text = t("Sürümler", "Versions"),
                    icon = Icons.Rounded.Inventory2,
                    onClick = onOpenVersions,
                )
            }
        }
    }
}

@Composable
private fun FeaturedVersionCard(
    modifier: Modifier,
    latest: ManifestVersion?,
    loading: Boolean,
    error: String?,
    downloading: Boolean,
    onDownload: () -> Unit,
    onRetry: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier.glass(GlassShape).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Eyebrow(t("Minecraft Sürümü", "Minecraft Version"))
            Spacer(Modifier.weight(1f))
            GlassChip(t("EN YENİ", "LATEST"), selected = true)
        }
        Spacer(Modifier.height(10.dp))
        when {
            loading -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        t("Sürüm listesi yükleniyor…", "Loading version list…"),
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscoOnSurfaceMuted,
                    )
                }
            }
            error != null -> {
                Text(
                    t("Sürüm listesi alınamadı.", "Could not fetch the version list."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = DiscoOnSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            latest != null -> {
                Text(
                    latest.id,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        brush = Brush.horizontalGradient(listOf(accent, DiscoViolet)),
                    ),
                    maxLines = 1,
                )
                Text(
                    t(
                        "En son kararlı sürüm · ${latest.releaseTime.take(10)}",
                        "Latest stable release · ${latest.releaseTime.take(10)}",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        when {
            error != null -> GlassButton(
                text = t("Tekrar dene", "Retry"),
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
            downloading -> Row(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .glass(GlassShapeSmall),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(t("İniyor…", "Downloading…"), style = MaterialTheme.typography.labelLarge, color = accent)
            }
            else -> GradientButton(
                text = t("Yükle", "Download"),
                icon = Icons.Rounded.Download,
                onClick = onDownload,
                enabled = latest != null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun DownloadsPanel(
    activeDownloads: List<DownloadManager.ActiveDownload>,
    installProgress: GameInstaller.Progress,
    runtimeProgress: RuntimeManager.RuntimeProgress,
    onCancel: (String) -> Unit,
    onCancelAll: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Download, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                t(
                    "Arka plan indirmeleri (${activeDownloads.size})",
                    "Background downloads (${activeDownloads.size})",
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            GlassChip(t("Tümünü durdur", "Stop all"), onClick = onCancelAll)
        }
        if (installProgress is GameInstaller.Progress.Working) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = {
                    if (installProgress.total <= 0) 0f
                    else installProgress.current.toFloat() / installProgress.total.toFloat()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                t(
                    "Sürüm — ${installProgress.stage} — ${installProgress.current}/${installProgress.total}",
                    "Version — ${installProgress.stage} — ${installProgress.current}/${installProgress.total}",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (runtimeProgress is RuntimeManager.RuntimeProgress.Working) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = {
                    if (runtimeProgress.total <= 0) 0f
                    else runtimeProgress.downloaded.toFloat() / runtimeProgress.total.toFloat()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                t(
                    "Java runtime — ${runtimeProgress.stage} — " +
                        "${runtimeProgress.downloaded / (1024 * 1024)}/${runtimeProgress.total / (1024 * 1024)} MB",
                    "Java runtime — ${runtimeProgress.stage} — " +
                        "${runtimeProgress.downloaded / (1024 * 1024)}/${runtimeProgress.total / (1024 * 1024)} MB",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        activeDownloads.forEach { dl ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    dl.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onCancel(dl.id) }) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = t("Durdur", "Stop"),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun InstancesSection(
    modifier: Modifier,
    instances: List<Instance>,
    isInstalled: (Instance) -> Boolean,
    onOpen: (Instance) -> Unit,
    onNew: () -> Unit,
    onQuickLaunch: (Instance) -> Unit,
    onImport: () -> Unit,
) {
    Column(modifier) {
        SectionTitle(t("Sürümleriniz", "Your instances")) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(t("İçe Aktar", "Import"), onClick = onImport)
                GlassChip(t("+ Yeni", "+ New"), onClick = onNew)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (instances.isEmpty()) {
            GlassCard(Modifier.fillMaxWidth().height(148.dp), contentPadding = PaddingValues(20.dp)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t("Henüz sürüm yok", "No instances yet"), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            t("+ Yeni ile ilk instance'ını oluştur", "Create your first instance with + New"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                instances.chunked(2).forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowItems.forEach { instance ->
                            InstanceTile(
                                modifier = Modifier.weight(1f),
                                instance = instance,
                                installed = isInstalled(instance),
                                onClick = { onOpen(instance) },
                                onLaunch = { onQuickLaunch(instance) },
                            )
                        }
                        if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun InstanceTile(
    modifier: Modifier,
    instance: Instance,
    installed: Boolean,
    onClick: () -> Unit,
    onLaunch: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    GlassCard(
        modifier = modifier,
        onClick = onClick,
        shape = GlassShapeSmall,
        contentPadding = PaddingValues(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(accent, DiscoViolet))),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    instance.name.firstOrNull()?.uppercase() ?: "M",
                    color = OnAccent,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    instance.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Minecraft ${instance.versionId} · ${instance.javaMemoryMb} MB" + when (instance.loader) {
                        "fabric" -> " · Fabric"
                        "forge" -> " · Forge"
                        "neoforge" -> " · NeoForge"
                        else -> ""
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (installed) DiscoSuccess else Color(0xFF6B7388)),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (installed) t("Kurulu", "Installed") else t("Kurulmadı", "Not installed"),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (installed) DiscoSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .border(1.dp, accent.copy(alpha = 0.55f), CircleShape)
                    .background(accent.copy(alpha = 0.16f))
                    .clickable(onClick = onLaunch),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = t("Başlat", "Launch"), tint = accent, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun AccountColumn(
    modifier: Modifier,
    account: Account?,
    runtime: InstalledRuntime?,
    onOpenAccounts: () -> Unit,
    onOpenRuntime: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    GlassCard(modifier, contentPadding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Eyebrow(t("Hesap", "Account"))
            Spacer(Modifier.weight(1f))
            GlassChip(
                if (account != null) t("Değiştir", "Switch") else t("Ekle", "Add"),
                onClick = onOpenAccounts,
            )
        }
        Spacer(Modifier.height(12.dp))
        if (account != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccountAvatar(account, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(account.username, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (account.type == Account.TYPE_MICROSOFT) t("Microsoft hesabı", "Microsoft account")
                        else t("Çevrimdışı hesap", "Offline account"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(onClick = onOpenAccounts)) {
                AccountAvatar(null, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(t("Hesap yok", "No account"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        t("Oyunu başlatmak için hesap ekle", "Add an account to launch the game"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        GlassDivider()
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(onClick = onOpenRuntime)) {
            Icon(Icons.Rounded.Memory, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Java Runtime", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    runtime?.let { "${it.name} · ${it.version}" }
                        ?: t("Gömülü JRE 17 / 21 · otomatik seçilir", "Bundled JRE 17 / 21 · selected automatically"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Dialogs
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateInstanceDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, versionId: String, loader: String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    var name by remember { mutableStateOf("") }
    var releaseIds by remember { mutableStateOf<List<ManifestVersion>>(emptyList()) }
    var filter by remember { mutableStateOf("") }
    var selectedVersion by remember { mutableStateOf<String?>(null) }
    // Loader: "" (vanilla), "fabric", "forge" or "neoforge".
    var loader by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loading = true
        val manifest = runCatching { container.mojang.versionManifest() }
        releaseIds = manifest.getOrDefault(emptyList()).filter { it.type == "release" }
        loading = false
        error = manifest.exceptionOrNull()?.message
    }

    val loaderUnsupported = selectedVersion?.let { version ->
        when (loader) {
            "forge", "neoforge" -> !container.forgeInstaller.isSupported(loader, version)
            else -> false
        }
    } == true

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF141824))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                .padding(horizontal = 22.dp, vertical = 16.dp),
        ) {
            Text(t("Yeni Instance", "New Instance"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                // Left column: fields + loader selection
                Column(Modifier.width(280.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(t("Instance adı", "Instance name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        label = { Text(t("Sürüm filtrele", "Filter versions")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        t("Yükleyici", "Loader"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GlassChip(t("Yok", "None"), selected = loader.isEmpty(), onClick = { loader = "" })
                        GlassChip("Fabric", selected = loader == "fabric", onClick = { loader = "fabric" })
                        GlassChip("Forge", selected = loader == "forge", onClick = { loader = "forge" })
                        GlassChip("NeoForge", selected = loader == "neoforge", onClick = { loader = "neoforge" })
                    }
                    if (loader.isNotEmpty()) {
                        val loaderHint = when (loader) {
                            "fabric" -> t(
                                "Fabric 1.14+ sürümlerini destekler.",
                                "Fabric supports 1.14+ versions.",
                            )
                            "forge" -> t(
                                "Forge: seçilen Minecraft sürümü için Forge sürümü bulunmalı.",
                                "Forge: a Forge build must exist for the selected Minecraft version.",
                            )
                            "neoforge" -> t(
                                "NeoForge: 1.20.2, 1.20.4, 1.20.6 ve 1.21.x sürümlerini destekler.",
                                "NeoForge: supports 1.20.2, 1.20.4, 1.20.6 and 1.21.x versions.",
                            )
                            else -> ""
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (loaderUnsupported) {
                                t(
                                    "$loaderHint Seçilen sürüm desteklenmiyor.",
                                    "$loaderHint The selected version is not supported.",
                                )
                            } else {
                                loaderHint
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (loaderUnsupported) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    error?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                // Right column: version grid
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (loading) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(t("Sürümler yükleniyor…", "Loading versions…"), style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text(
                                t(
                                    "Bir sürüm seç" + (selectedVersion?.let { " · $it" } ?: ""),
                                    "Select a version" + (selectedVersion?.let { " · $it" } ?: ""),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val visible = releaseIds.filter { it.id.contains(filter, ignoreCase = true) }.take(48)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.height(178.dp),
                    ) {
                        items(visible, key = { it.id }) { version ->
                            val selected = selectedVersion == version.id
                            Box(
                                Modifier
                                    .glass(RoundedCornerShape(10.dp), strength = if (selected) 2.2f else 1f)
                                    .clickable { selectedVersion = version.id }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    version.id,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) { Text(t("İptal", "Cancel")) }
                Spacer(Modifier.width(10.dp))
                GradientButton(
                    text = t("Oluştur", "Create"),
                    enabled = name.isNotBlank() && selectedVersion != null && !loaderUnsupported,
                    onClick = {
                        val version = selectedVersion
                        if (name.isNotBlank() && version != null && !loaderUnsupported) {
                            onCreate(name, version, loader)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun InstanceDetailDialog(
    instance: Instance,
    installed: Boolean,
    runtimeInstalled: Boolean,
    onDismiss: () -> Unit,
    onLaunch: () -> Unit,
    onInstall: () -> Unit,
    onSave: (ramMb: Int, serverAddress: String) -> Unit,
    onShowLog: () -> Unit,
    onOpenMods: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    var editRam by remember(instance.id) { mutableStateOf(instance.javaMemoryMb.toFloat()) }
    var editServer by remember(instance.id) { mutableStateOf(instance.serverAddress) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(instance.name) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Sürüm ${instance.versionId}", "Version ${instance.versionId}"), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(8.dp))
                    GlassChip(
                        if (installed) t("Kurulu", "Installed") else t("Kurulmadı", "Not installed"),
                        selected = installed,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Java RAM", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${editRam.toInt()} MB",
                        style = MaterialTheme.typography.labelLarge,
                        color = accent,
                    )
                }
                Slider(
                    value = editRam,
                    onValueChange = { editRam = it },
                    valueRange = 512f..8192f,
                    steps = 29,
                )
                OutlinedTextField(
                    value = editServer,
                    onValueChange = { editServer = it },
                    label = { Text(t("Sunucu adresi (opsiyonel)", "Server address (optional)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!runtimeInstalled) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        t(
                            "Java runtime kurulu değil — başlatma sırasında otomatik indirilir.",
                            "Java runtime is not installed — it will be downloaded automatically at launch.",
                        ),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onSave(editRam.toInt(), editServer) }) { Text(t("Kaydet", "Save")) }
                TextButton(onClick = onShowLog) { Text("Log") }
                if (instance.loader == "fabric") {
                    TextButton(onClick = onOpenMods) { Text(t("Modlar", "Mods")) }
                }
                if (!installed) {
                    TextButton(onClick = onInstall) { Text(t("Kur", "Install")) }
                }
                GradientButton(
                    text = t("Başlat", "Launch"),
                    icon = Icons.Rounded.PlayArrow,
                    onClick = onLaunch,
                    enabled = runtimeInstalled,
                    height = 42.dp,
                )
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = t("Sil", "Delete"), tint = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onExport) { Text(t("Dışa Aktar", "Export")) }
                TextButton(onClick = onDismiss) { Text(t("Kapat", "Close")) }
            }
        },
    )
}

@Composable
private fun LogDialog(lines: List<String>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Oyun günlüğü (${lines.size} satır)", "Game log (${lines.size} lines)")) },
        text = {
            if (lines.isEmpty()) {
                Text(t("Henüz log yok.", "No log yet."), style = MaterialTheme.typography.bodySmall, color = DiscoOnSurfaceMuted)
            } else {
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(lines) { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Kapat", "Close")) } },
    )
}

// ---------------------------------------------------------------------------------------------
// Launch flow
// ---------------------------------------------------------------------------------------------

/** Launches the instance: installs the version if needed, then opens the in-process game activity. */
private suspend fun launchHomeInstance(
    context: android.content.Context,
    container: com.discocock.launcher.di.AppContainer,
    instance: Instance,
    onError: (String) -> Unit,
) {
    val account = container.accounts.activeAccount()
    if (account == null) {
        onError(Loc.t("Önce bir hesap ekle (Hesaplar sekmesi).", "Add an account first (Accounts tab)."))
        return
    }
    if (!container.instances.isInstalled(instance)) {
        val result = container.installer.installVanilla(instance.versionId, includeAssets = true)
        if (result.isFailure) {
            onError(result.exceptionOrNull()?.message ?: Loc.t("Kurulum başarısız", "Installation failed"))
            return
        }
    }
    if (container.installer.installedInfo(instance.versionId) == null) {
        onError(
            Loc.t(
                "Kurulum bilgisi bulunamadı — sürümü yeniden kur.",
                "Installation info not found — reinstall the version.",
            ),
        )
        return
    }
    context.startActivity(GameActivity.createIntent(context, instance.id))
}
