package com.discocock.launcher.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.data.Account
import com.discocock.launcher.ui.components.GlassButton
import com.discocock.launcher.ui.components.GlassCard
import com.discocock.launcher.ui.components.GlassShape
import com.discocock.launcher.ui.theme.DiscoOnSurfaceMuted
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Kaplama ve pelerin" dialog for an offline account: pick a PNG skin/cape from
 * SAF storage, toggle the slim skin model, or remove the stored textures.
 * Files are saved by [com.discocock.launcher.data.SkinsRepository] and served
 * to the game by [com.discocock.launcher.game.SkinServer].
 */
@Composable
fun SkinManagerDialog(account: Account, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    val skins = container.skins
    val scope = rememberCoroutineScope()

    var refreshTick by remember(account.id) { mutableIntStateOf(0) }
    var busy by remember(account.id) { mutableStateOf(false) }
    var status by remember(account.id) { mutableStateOf("") }
    var error by remember(account.id) { mutableStateOf<String?>(null) }

    val hasSkin = remember(account.id, refreshTick) { skins.hasSkin(account.id) }
    val hasCape = remember(account.id, refreshTick) { skins.hasCape(account.id) }
    val slim = remember(account.id, refreshTick) { skins.isSlim(account.id) }

    fun savePicked(uri: Uri?, isSkin: Boolean) {
        if (uri == null || busy) return
        scope.launch {
            busy = true
            error = null
            status = if (isSkin) {
                Loc.t("Kaplama kaydediliyor…", "Saving skin…")
            } else {
                Loc.t("Pelerin kaydediliyor…", "Saving cape…")
            }
            try {
                val result: Result<Unit> = withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: return@withContext Result.failure(
                            IllegalStateException(Loc.t("Dosya açılamadı", "Could not open file")),
                        )
                    stream.use { input ->
                        if (isSkin) skins.setSkin(account.id, input) else skins.setCape(account.id, input)
                    }
                }
                result.onSuccess {
                    status = if (isSkin) {
                        Loc.t("Kaplama kaydedildi", "Skin saved")
                    } else {
                        Loc.t("Pelerin kaydedildi", "Cape saved")
                    }
                    refreshTick++
                }.onFailure { e ->
                    status = ""
                    error = e.message ?: Loc.t("Kaydedilemedi", "Could not save")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = ""
                error = e.message ?: Loc.t("Kaydedilemedi", "Could not save")
            } finally {
                busy = false
            }
        }
    }

    fun removePicked(isSkin: Boolean) {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            try {
                withContext(Dispatchers.IO) {
                    if (isSkin) skins.removeSkin(account.id) else skins.removeCape(account.id)
                }
                status = if (isSkin) {
                    Loc.t("Kaplama kaldırıldı", "Skin removed")
                } else {
                    Loc.t("Pelerin kaldırıldı", "Cape removed")
                }
                refreshTick++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = ""
                error = e.message ?: Loc.t("Kaldırılamadı", "Could not remove")
            } finally {
                busy = false
            }
        }
    }

    fun toggleSlim(value: Boolean) {
        if (busy) return
        scope.launch {
            error = null
            try {
                withContext(Dispatchers.IO) { skins.setSlim(account.id, value) }
                status = if (value) {
                    Loc.t("İnce (Slim) model seçildi", "Slim model selected")
                } else {
                    Loc.t("Klasik model seçildi", "Classic model selected")
                }
                refreshTick++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = ""
                error = e.message ?: Loc.t("Model kaydedilemedi", "Could not save model")
            }
        }
    }

    val skinPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        savePicked(uri, isSkin = true)
    }
    val capePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        savePicked(uri, isSkin = false)
    }

    val skinBitmap = rememberPreviewBitmap(skins.skinFile(account.id), hasSkin, refreshTick)
    val capeBitmap = rememberPreviewBitmap(skins.capeFile(account.id), hasCape, refreshTick)

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .widthIn(max = 560.dp)
                .background(Color(0xFF141824), GlassShape),
            shape = GlassShape,
            contentPadding = PaddingValues(20.dp),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            t("Kaplama ve pelerin", "Skin & cape"),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            t("${account.username} · Çevrimdışı hesap", "${account.username} · Offline account"),
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscoOnSurfaceMuted,
                        )
                    }
                    TextButton(onClick = { if (!busy) onDismiss() }) { Text(t("Kapat", "Close")) }
                }

                // Skin section
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PreviewBox(bitmap = skinBitmap, label = t("Kaplama önizleme", "Skin preview"))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            t("Kaplama", "Skin"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (hasSkin) t("PNG yüklendi (64×64 önerilir)", "PNG loaded (64×64 recommended)")
                            else t("Kaplama seçilmedi", "No skin selected"),
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscoOnSurfaceMuted,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassButton(
                                text = t("Kaplama seç", "Choose skin"),
                                onClick = { skinPicker.launch(arrayOf("image/png")) },
                                enabled = !busy,
                                height = 36.dp,
                            )
                            if (hasSkin) {
                                GlassButton(
                                    text = t("Kaldır", "Remove"),
                                    onClick = { removePicked(isSkin = true) },
                                    enabled = !busy,
                                    height = 36.dp,
                                )
                            }
                        }
                    }
                }

                // Cape section
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PreviewBox(bitmap = capeBitmap, label = t("Pelerin önizleme", "Cape preview"))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            t("Pelerin", "Cape"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (hasCape) t("PNG yüklendi (64×32 önerilir)", "PNG loaded (64×32 recommended)")
                            else t("Pelerin seçilmedi", "No cape selected"),
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscoOnSurfaceMuted,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassButton(
                                text = t("Pelerin seç", "Choose cape"),
                                onClick = { capePicker.launch(arrayOf("image/png")) },
                                enabled = !busy,
                                height = 36.dp,
                            )
                            if (hasCape) {
                                GlassButton(
                                    text = t("Kaldır", "Remove"),
                                    onClick = { removePicked(isSkin = false) },
                                    enabled = !busy,
                                    height = 36.dp,
                                )
                            }
                        }
                    }
                }

                // Slim / classic arm model
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            t("İnce model (Slim)", "Slim model"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            t(
                                "3 piksellik ince kollu kaplamalar için aç.",
                                "Enable for skins with 3-pixel-wide slim arms.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = DiscoOnSurfaceMuted,
                        )
                    }
                    Switch(
                        checked = slim,
                        onCheckedChange = { toggleSlim(it) },
                        enabled = !busy,
                    )
                }

                if (busy || status.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            status.ifBlank { t("İşleniyor…", "Working…") },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (busy) MaterialTheme.colorScheme.primary else DiscoOnSurfaceMuted,
                        )
                    }
                }
                error?.let { message ->
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberPreviewBitmap(file: File, exists: Boolean, tick: Int): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        file.absolutePath,
        exists,
        tick,
    ) {
        value = if (!exists) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
            }
        }
    }
    return bitmap
}

@Composable
private fun PreviewBox(bitmap: ImageBitmap?, label: String) {
    Box(
        Modifier
            .size(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x66000000))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            val painter = remember(bitmap) { BitmapPainter(bitmap, filterQuality = FilterQuality.None) }
            Image(
                painter = painter,
                contentDescription = label,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp),
            )
        } else {
            Text(
                t("Yok", "None"),
                style = MaterialTheme.typography.labelSmall,
                color = DiscoOnSurfaceMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(4.dp),
            )
        }
    }
}
