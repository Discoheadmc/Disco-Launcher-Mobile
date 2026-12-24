package com.discocock.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.game.GameInstaller
import com.discocock.launcher.net.ManifestVersion
import com.discocock.launcher.ui.components.GlassButton
import com.discocock.launcher.ui.components.GlassChip
import com.discocock.launcher.ui.components.GlassShapeSmall
import com.discocock.launcher.ui.components.glass
import com.discocock.launcher.util.t

@Composable
fun VersionsScreen() {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container

    val installProgress by container.installer.progress.collectAsState()
    val activeDownloads by container.downloads.active.collectAsState()

    var versions by remember { mutableStateOf<List<ManifestVersion>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("release") }
    var reloadTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadTick) {
        loading = true
        error = null
        val result = runCatching { container.mojang.versionManifest() }
        versions = result.getOrDefault(emptyList())
        error = result.exceptionOrNull()?.message
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(t("Kararlı", "Stable"), selected = filter == "release", onClick = { filter = "release" })
            GlassChip("Snapshot", selected = filter == "snapshot", onClick = { filter = "snapshot" })
            GlassChip(t("Tümü", "All"), selected = filter == "all", onClick = { filter = "all" })
            Spacer(Modifier.weight(1f))
            if (loading) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                t(
                    "${versions.size} sürüm · tek dokunuşla arka planda iner",
                    "${versions.size} version${if (versions.size == 1) "" else "s"} · one tap downloads in background",
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(12.dp))

        if (installProgress is GameInstaller.Progress.Working) {
            val p = installProgress as GameInstaller.Progress.Working
            LinearProgressIndicator(
                progress = { if (p.total <= 0) 0f else p.current.toFloat() / p.total.toFloat() },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                t(
                    "Sürüm — ${p.stage} — ${p.current}/${p.total}",
                    "Version — ${p.stage} — ${p.current}/${p.total}",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
        }
        error?.let {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                GlassButton(
                    text = t("Tekrar dene", "Retry"),
                    onClick = { reloadTick++ },
                    height = 40.dp,
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            val visible = versions
                .filter { filter == "all" || it.type == filter }
                .take(300)
            items(visible, key = { it.id }) { version ->
                val activeDl = activeDownloads.any { it.id == "version:${version.id}" }
                VersionRow(
                    version = version,
                    downloading = activeDl,
                    onClick = {
                        if (!activeDl) container.downloads.installVersion(version.id, version.url)
                    },
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun VersionRow(version: ManifestVersion, downloading: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .glass(GlassShapeSmall)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    version.id,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                GlassChip(
                    if (version.type == "snapshot") "Snapshot" else t("Kararlı", "Stable"),
                    selected = version.type != "snapshot",
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                t("Yayın: ${version.releaseTime.take(10)}", "Released: ${version.releaseTime.take(10)}"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (downloading) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                t("İniyor…", "Downloading…"),
                style = MaterialTheme.typography.labelMedium,
                color = accent,
            )
        } else {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .border(1.dp, accent.copy(alpha = 0.5f), CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Download, contentDescription = t("İndir", "Download"), tint = accent, modifier = Modifier.size(19.dp))
            }
        }
    }
}
