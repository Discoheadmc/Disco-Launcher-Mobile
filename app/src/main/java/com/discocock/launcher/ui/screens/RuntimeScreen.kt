package com.discocock.launcher.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.game.RUNTIME_CATALOG
import com.discocock.launcher.game.RuntimeCatalogEntry
import com.discocock.launcher.game.RuntimeManager
import com.discocock.launcher.ui.components.GlassButton
import com.discocock.launcher.ui.components.GlassCard
import com.discocock.launcher.ui.components.GlassChip
import com.discocock.launcher.ui.components.GlassShapeSmall
import com.discocock.launcher.ui.components.GradientButton
import com.discocock.launcher.ui.components.SectionTitle
import com.discocock.launcher.util.t
import kotlinx.coroutines.launch

@Composable
fun RuntimeScreen() {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    val scope = rememberCoroutineScope()

    val runtimes by container.runtimes.runtimes.collectAsState()
    val rtProgress by container.runtimes.progress.collectAsState()
    val activeDownloads by container.downloads.active.collectAsState()
    var showCustomDialog by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Java Runtime", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        t(
                            "Oyunu başlatmak için bir JRE gerekir. Katalogdaki paketler PojavLauncherTeam'in " +
                                "Android openjdk derlemeleridir; instance oluşturunca cihazına uygun olan otomatik iner.",
                            "Launching the game requires a JRE. The catalog packages are PojavLauncherTeam's " +
                                "Android OpenJDK builds; when you create an instance, the right one for your device downloads automatically.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                GlassButton(
                    text = t("Özel URL", "Custom URL"),
                    icon = Icons.Rounded.Add,
                    onClick = { showCustomDialog = true },
                    height = 42.dp,
                )
            }
        }

        when (val rp = rtProgress) {
            is RuntimeManager.RuntimeProgress.Working -> {
                GlassCard(Modifier.fillMaxWidth(), shape = GlassShapeSmall, contentPadding = PaddingValues(16.dp)) {
                    if (rp.total > 0) {
                        LinearProgressIndicator(
                            progress = { rp.downloaded.toFloat() / rp.total.toFloat() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        t(
                            "Runtime — ${rp.stage} — ${rp.downloaded / (1024 * 1024)}/${rp.total / (1024 * 1024)} MB",
                            "Runtime — ${rp.stage} — ${rp.downloaded / (1024 * 1024)}/${rp.total / (1024 * 1024)} MB",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            is RuntimeManager.RuntimeProgress.Failed -> {
                GlassCard(Modifier.fillMaxWidth(), shape = GlassShapeSmall, contentPadding = PaddingValues(16.dp)) {
                    Text(
                        t("Runtime hatası: ${rp.message}", "Runtime error: ${rp.message}"),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            else -> Unit
        }

        SectionTitle(t("Kurulu runtime'lar", "Installed runtimes"))
        if (runtimes.isEmpty()) {
            GlassCard(Modifier.fillMaxWidth().height(92.dp), shape = GlassShapeSmall, contentPadding = PaddingValues(16.dp)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    Text(
                        t(
                            "Henüz kurulu runtime yok — katalogdan kur ya da instance oluştur.",
                            "No runtimes installed yet — install one from the catalog or create an instance.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            runtimes.forEach { runtime ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = GlassShapeSmall,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(runtime.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                (if (runtime.version.isBlank()) "Java" else runtime.version) + " · " + runtime.javaBinary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        GlassChip(t("Hazır", "Ready"), selected = true)
                        IconButton(onClick = { scope.launch { container.runtimes.remove(runtime.name) } }) {
                            Icon(Icons.Rounded.Delete, contentDescription = t("Sil", "Delete"), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        SectionTitle(t("Hazır katalog", "Available catalog"))
        RUNTIME_CATALOG.forEach { entry ->
            val entryActiveId = "runtime:${entry.name}"
            val entryActive = activeDownloads.any { it.id == entryActiveId }
            val autoActive = activeDownloads.any { it.id == "runtime:auto" }
            val downloading = entryActive || autoActive
            val installed = runtimes.any { it.name == entry.name }
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = GlassShapeSmall,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            entry.version,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        downloading -> GlassButton(
                            text = t("Durdur", "Stop"),
                            // Cancel the job that is actually running ("runtime:auto" for auto installs,
                            // which otherwise could not be stopped from this row).
                            onClick = { container.downloads.cancel(if (entryActive) entryActiveId else "runtime:auto") },
                            height = 40.dp,
                        )
                        installed -> GlassChip(t("Kurulu", "Installed"), selected = true)
                        else -> GradientButton(
                            text = t("Kur", "Install"),
                            onClick = { container.downloads.installRuntime(entry) },
                            height = 40.dp,
                        )
                    }
                }
            }
        }
    }

    if (showCustomDialog) {
        CustomRuntimeDialog(
            onDismiss = { showCustomDialog = false },
            onInstall = { entry ->
                showCustomDialog = false
                container.downloads.installRuntime(entry)
            },
        )
    }
}

@Composable
private fun CustomRuntimeDialog(onDismiss: () -> Unit, onInstall: (RuntimeCatalogEntry) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var javaBinary by remember { mutableStateOf("bin/java") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Özel JRE paketi", "Custom JRE package")) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(t("Ad", "Name")) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(t("URL (.zip veya .tar.xz)", "URL (.zip or .tar.xz)")) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = javaBinary,
                    onValueChange = { javaBinary = it },
                    label = { Text(t("java yolu (paket içi)", "java path (inside archive)")) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            GradientButton(
                text = t("İndir", "Download"),
                enabled = name.isNotBlank() && url.isNotBlank(),
                onClick = {
                    onInstall(
                        RuntimeCatalogEntry(
                            name = name.trim(),
                            url = url.trim(),
                            javaBinary = javaBinary.trim().ifBlank { "bin/java" },
                        ),
                    )
                },
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("İptal", "Cancel")) } },
    )
}
