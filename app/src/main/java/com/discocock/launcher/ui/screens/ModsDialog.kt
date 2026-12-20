package com.discocock.launcher.ui.screens

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.data.Instance
import com.discocock.launcher.game.ModEntry
import com.discocock.launcher.net.ModrinthProject
import com.discocock.launcher.ui.components.GlassButton
import com.discocock.launcher.ui.components.GlassCard
import com.discocock.launcher.ui.components.GlassChip
import com.discocock.launcher.ui.components.GlassShapeSmall
import com.discocock.launcher.ui.components.GradientButton
import com.discocock.launcher.ui.theme.DiscoOnSurfaceMuted
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Per-instance mod management: Fabric API one-click install, local `.jar`
 * import, Modrinth mod search + install, and enable/disable/delete of the
 * jars in `<instance>/mods`.
 */
@Composable
fun ModsDialog(instance: Instance, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val modsManager = container.mods
    val accent = MaterialTheme.colorScheme.primary

    var mods by remember { mutableStateOf<List<ModEntry>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var apiInstalled by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }

    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<ModrinthProject>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var hasSearched by remember { mutableStateOf(false) }

    LaunchedEffect(refreshTick) {
        val pair = try {
            withContext(Dispatchers.IO) {
                modsManager.listMods(instance) to modsManager.isFabricApiInstalled(instance)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Modlar okunamadı"
            emptyList<ModEntry>() to false
        }
        mods = pair.first
        apiInstalled = pair.second
        loaded = true
    }

    fun refresh() {
        refreshTick++
    }

    fun installApi() {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            status = "Fabric API indiriliyor…"
            try {
                val result = modsManager.installFabricApi(instance, onProgress = { msg ->
                    mainHandler.post { status = msg }
                })
                result.onSuccess {
                    status = "Fabric API kuruldu: $it"
                    refresh()
                }.onFailure {
                    error = it.message ?: "Fabric API kurulamadı"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Fabric API kurulamadı"
            } finally {
                busy = false
            }
        }
    }

    fun installFromModrinth(project: ModrinthProject) {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            status = "${project.title} kuruluyor…"
            try {
                val result = modsManager.installMod(instance, project.id, onProgress = { msg ->
                    mainHandler.post { status = msg }
                })
                result.onSuccess {
                    status = "Kuruldu: $it"
                    refresh()
                }.onFailure {
                    error = it.message ?: "Mod kurulamadı"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Mod kurulamadı"
            } finally {
                busy = false
            }
        }
    }

    fun setModEnabled(entry: ModEntry, enabled: Boolean) {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            try {
                val updated = withContext(Dispatchers.IO) { modsManager.setEnabled(entry, enabled) }
                status = if (enabled) "Etkinleştirildi: ${updated.displayName}" else "Devre dışı: ${updated.displayName}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Mod güncellenemedi"
            } finally {
                busy = false
                refresh()
            }
        }
    }

    fun removeMod(entry: ModEntry) {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            try {
                withContext(Dispatchers.IO) { modsManager.delete(entry) }
                status = "Silindi: ${entry.displayName}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Mod silinemedi"
            } finally {
                busy = false
                refresh()
            }
        }
    }

    fun runSearch() {
        if (searching) return
        scope.launch {
            searching = true
            searchError = null
            try {
                searchResults = container.modrinth.searchMods(searchQuery.trim(), instance.versionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                searchResults = emptyList()
                searchError = e.message ?: "Arama başarısız"
            } finally {
                hasSearched = true
                searching = false
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            scope.launch {
                busy = true
                error = null
                status = "Cihazdan ekleniyor…"
                try {
                    val displayName = withContext(Dispatchers.IO) { queryDisplayName(context, uri) }
                        ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "mod.jar" }
                    val input = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri) }
                    if (input == null) {
                        error = "Dosya açılamadı"
                    } else {
                        val result = modsManager.addLocalMod(instance, input, displayName)
                        result.onSuccess {
                            status = "Eklendi: $it"
                            refresh()
                        }.onFailure {
                            error = it.message ?: "Mod eklenemedi"
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.message ?: "Mod eklenemedi"
                } finally {
                    busy = false
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth(0.86f)) {
            val cardHeight = minOf(maxHeight * 0.94f, 640.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(cardHeight)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF141824))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            ) {
                // Header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Modlar — ${instance.name}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "Minecraft ${instance.versionId} · ${loaderLabel(instance.loader)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscoOnSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Kapat")
                    }
                }
                Spacer(Modifier.height(8.dp))

                // Action row
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (apiInstalled) {
                        GlassChip("Fabric API kurulu", selected = true)
                    } else {
                        GradientButton(
                            text = "Fabric API indir",
                            icon = Icons.Rounded.Download,
                            onClick = { installApi() },
                            enabled = !apiInstalled && !busy,
                            height = 40.dp,
                        )
                    }
                    GlassButton(
                        text = "Cihazdan ekle",
                        icon = Icons.Rounded.Add,
                        onClick = { filePicker.launch(arrayOf("*/*")) },
                        enabled = !busy,
                        height = 40.dp,
                    )
                    GlassButton(
                        text = "Yenile",
                        icon = Icons.Rounded.Refresh,
                        onClick = { refresh() },
                        enabled = !busy,
                        height = 40.dp,
                    )
                }
                Spacer(Modifier.height(8.dp))

                // Status / error
                if (busy || status.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            status.ifBlank { "İşleniyor…" },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (busy) accent else DiscoOnSurfaceMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
                error?.let { message ->
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                }

                // Two panes side by side: search on the left, installed mods on the right.
                // Landscape screens are wide but short, so stacking these vertically would
                // push the installed list off the card.
                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Left pane: Modrinth search
                    Column(Modifier.weight(1f)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Modrinth'te mod ara") },
                                singleLine = true,
                                shape = GlassShapeSmall,
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { if (!searching && !busy) runSearch() }),
                                modifier = Modifier.weight(1f),
                            )
                            GradientButton(
                                text = "Ara",
                                icon = Icons.Rounded.Search,
                                onClick = { runSearch() },
                                enabled = !searching && !busy,
                                height = 44.dp,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            when {
                                searching -> CircularProgressIndicator(
                                    Modifier.align(Alignment.Center).size(22.dp),
                                    strokeWidth = 2.dp,
                                )
                                searchError != null -> Text(
                                    "Arama başarısız: $searchError",
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                                searchResults.isEmpty() -> Text(
                                    if (hasSearched) "Sonuç bulunamadı." else "Bir mod adı yazıp Ara'ya bas.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DiscoOnSurfaceMuted,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                                else -> LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    items(searchResults, key = { it.id }) { project ->
                                        SearchResultRow(
                                            project = project,
                                            enabled = !busy,
                                            onInstall = { installFromModrinth(project) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Right pane: installed mods
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Kurulu modlar (${mods.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            when {
                                !loaded -> CircularProgressIndicator(
                                    Modifier.align(Alignment.Center).size(22.dp),
                                    strokeWidth = 2.dp,
                                )
                                mods.isEmpty() -> Text(
                                    "Henüz mod yok. Fabric API ile başla ya da Modrinth'ten ekle.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DiscoOnSurfaceMuted,
                                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp),
                                )
                                else -> LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    items(mods, key = { it.file.absolutePath }) { entry ->
                                        ModRow(
                                            entry = entry,
                                            enabled = !busy,
                                            onToggle = { checked -> setModEnabled(entry, checked) },
                                            onDelete = { removeMod(entry) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    project: ModrinthProject,
    enabled: Boolean,
    onInstall: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = GlassShapeSmall,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    project.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    project.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = DiscoOnSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlassButton(
                text = "Kur",
                onClick = onInstall,
                enabled = enabled,
                height = 34.dp,
            )
        }
    }
}

@Composable
private fun ModRow(
    entry: ModEntry,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = GlassShapeSmall,
        contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    entry.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (entry.enabled) MaterialTheme.colorScheme.onSurface else DiscoOnSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${entry.sizeBytes / 1024} KB" + if (entry.enabled) "" else " · devre dışı",
                    style = MaterialTheme.typography.labelSmall,
                    color = DiscoOnSurfaceMuted,
                    maxLines = 1,
                )
            }
            Switch(
                checked = entry.enabled,
                onCheckedChange = onToggle,
                enabled = enabled,
            )
            IconButton(onClick = onDelete, enabled = enabled) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = "Sil",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

private fun loaderLabel(loader: String): String = when (loader.lowercase(Locale.ROOT)) {
    "fabric" -> "Fabric"
    "" -> "Vanilla"
    else -> loader.replaceFirstChar { it.uppercase() }
}

private fun queryDisplayName(context: Context, uri: Uri): String? =
    runCatching {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else {
                    null
                }
            }
    }.getOrNull()
