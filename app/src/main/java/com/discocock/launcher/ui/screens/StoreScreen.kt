package com.discocock.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.game.MrpackInstaller
import com.discocock.launcher.net.ModrinthProject
import com.discocock.launcher.net.ModrinthVersion
import com.discocock.launcher.ui.components.GlassCard
import com.discocock.launcher.ui.components.GlassChip
import com.discocock.launcher.ui.components.GlassShapeSmall
import com.discocock.launcher.ui.components.GradientButton
import com.discocock.launcher.ui.components.OnAccent
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.NetFiles
import com.discocock.launcher.util.t
import kotlinx.coroutines.launch
import java.io.File

/**
 * Download store — Modrinth public API (no key needed): popular modpacks on
 * open, search, icons and background installs.
 */
@Composable
fun StoreScreen() {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    val scope = rememberCoroutineScope()

    val instances by container.instances.instances.collectAsState()
    val mrpackProgress by container.mrpackInstaller.progress.collectAsState()

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ModrinthProject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var selectedProject by remember { mutableStateOf<ModrinthProject?>(null) }
    var projectVersions by remember { mutableStateOf<List<ModrinthVersion>>(emptyList()) }
    var versionsLoading by remember { mutableStateOf(false) }
    var installTarget by remember { mutableStateOf<ModrinthVersion?>(null) }

    fun search(q: String) {
        scope.launch {
            loading = true
            error = null
            val result = runCatching { container.modrinth.searchModpacks(q) }
            results = result.getOrDefault(emptyList())
            error = result.exceptionOrNull()?.message
            loading = false
        }
    }

    // Popular packs load immediately (empty query = relevance order).
    LaunchedEffect(Unit) { search("") }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(t("Mod paketi ara…", "Search modpacks…")) },
                singleLine = true,
                shape = GlassShapeSmall,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = ""; search("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = t("Temizle", "Clear"))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search(query) }),
                modifier = Modifier.weight(1f),
            )
            GradientButton(
                text = t("Ara", "Search"),
                icon = Icons.Rounded.Search,
                onClick = { search(query) },
                enabled = !loading,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(t("Aranıyor…", "Searching…"), style = MaterialTheme.typography.bodySmall)
            } else if (error == null && results.isNotEmpty()) {
                Text(
                    t(
                        "${results.size} sonuç" + (if (query.isBlank()) " · popüler mod paketleri" else " · \"$query\""),
                        "${results.size} result${if (results.size == 1) "" else "s"}" +
                            (if (query.isBlank()) " · popular modpacks" else " · \"$query\""),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        val mp = mrpackProgress
        when (mp) {
            is MrpackInstaller.MrpackProgress.Working -> {
                LinearProgressIndicator(
                    progress = { if (mp.total <= 0) 0f else mp.current.toFloat() / mp.total },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    t(
                        "Mod paketi — ${mp.stage} ${mp.current}/${mp.total}",
                        "Modpack — ${mp.stage} ${mp.current}/${mp.total}",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
            is MrpackInstaller.MrpackProgress.Done -> {
                Text(mp.message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
            }
            is MrpackInstaller.MrpackProgress.Failed -> {
                Text(mp.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
            }
            else -> Unit
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(results, key = { it.id }) { project ->
                ProjectCard(
                    project = project,
                    onClick = {
                        selectedProject = project
                        projectVersions = emptyList()
                        scope.launch {
                            versionsLoading = true
                            val result = runCatching { container.modrinth.versions(project.id) }
                            projectVersions = result.getOrDefault(emptyList())
                            versionsLoading = false
                        }
                    },
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    // Custom dialogs (like ModsDialog) so the fixed-height card always fits a 384dp-tall
    // landscape screen; the version / instance lists scroll inside the card.
    if (selectedProject != null && installTarget == null) {
        val project = selectedProject!!
        Dialog(
            onDismissRequest = { selectedProject = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val cardHeight = minOf(maxHeight * 0.94f, 560.dp)
                Column(
                    Modifier
                        .width(minOf(maxWidth * 0.86f, 720.dp))
                        .height(cardHeight)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF141824))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProjectIcon(project.iconUrl, project.title, 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                project.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                project.slug + " · " + t(
                                    "${formatCount(project.downloads)} indirme",
                                    "${formatCount(project.downloads)} downloads",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { selectedProject = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = t("Kapat", "Close"))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        project.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (versionsLoading) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(t("Sürümler yükleniyor…", "Loading versions…"), style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    if (instances.isEmpty()) {
                        Text(
                            t(
                                "Önce Ana Sayfada bir instance oluştur.",
                                "Create an instance on the Home page first.",
                            ),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    if (projectVersions.isEmpty() && !versionsLoading) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text(
                                t("Bu mod paketi için sürüm bulunamadı.", "No versions found for this modpack."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        ) {
                            items(projectVersions, key = { it.id }) { version ->
                                val primaryFile = version.files.firstOrNull { it.primary }
                                    ?: version.files.firstOrNull()
                                val canInstall = primaryFile != null && instances.isNotEmpty()
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            version.versionNumber,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "MC " + version.gameVersions.take(3).joinToString(", "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    GlassChip(
                                        t("Kur", "Install"),
                                        selected = canInstall,
                                        onClick = if (canInstall) ({ installTarget = version }) else null,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    installTarget?.let { version ->
        Dialog(
            onDismissRequest = { installTarget = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val cardHeight = minOf(maxHeight * 0.94f, 520.dp)
                Column(
                    Modifier
                        .width(minOf(maxWidth * 0.82f, 480.dp))
                        .height(cardHeight)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF141824))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                ) {
                    Text(
                        t("Hangi instance'a kurulsun?", "Install to which instance?"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (instances.isEmpty()) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text(t("Instance yok.", "No instances."), color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        ) {
                            items(instances, key = { it.id }) { instance ->
                                GlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = GlassShapeSmall,
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                        horizontal = 14.dp, vertical = 10.dp,
                                    ),
                                    onClick = {
                                        val file = version.files.firstOrNull { it.primary }
                                            ?: version.files.firstOrNull()
                                        if (file != null) {
                                            installTarget = null
                                            selectedProject = null
                                            // Download + install run in the app-scoped DownloadManager so
                                            // leaving the Store screen does not cancel the download.
                                            container.downloads.installModpackFromUrl(
                                                file.url,
                                                file.filename,
                                                container.instances.instanceDir(instance),
                                                instance.name,
                                            )
                                        }
                                    },
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            Modifier
                                                .size(30.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary),
                                                    ),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                instance.name.firstOrNull()?.uppercase() ?: "M",
                                                color = OnAccent,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.labelLarge,
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                instance.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                "Minecraft ${instance.versionId}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { installTarget = null }) { Text(t("İptal", "Cancel")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectIcon(iconUrl: String, title: String, size: androidx.compose.ui.unit.Dp) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.55f), MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (iconUrl.isNotBlank()) {
            AsyncImage(
                model = iconUrl,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                title.firstOrNull()?.uppercase() ?: "M",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun ProjectCard(project: ModrinthProject, onClick: () -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        shape = GlassShapeSmall,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProjectIcon(project.iconUrl, project.title, 58.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    project.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    project.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassChip(t("Mod Paketi", "Modpack"), selected = true)
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        formatCount(project.downloads),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 1234567 -> "1,2M", 45000 -> "45K" */
private fun formatCount(count: Long): String = when {
    count >= 1_000_000 -> String.format(java.util.Locale.getDefault(), "%.1fM", count / 1_000_000f)
    count >= 1_000 -> String.format(java.util.Locale.getDefault(), "%.0fK", count / 1_000f)
    else -> count.toString()
}
