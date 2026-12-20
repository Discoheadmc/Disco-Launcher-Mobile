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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.data.Account
import com.discocock.launcher.ui.components.GlassButton
import com.discocock.launcher.ui.components.GlassCard
import com.discocock.launcher.ui.components.GlassDivider
import com.discocock.launcher.ui.components.GlassShape
import com.discocock.launcher.ui.components.SkinPreview3D
import com.discocock.launcher.ui.theme.DiscoOnSurfaceMuted
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Kaplama ve pelerin" dialog for an offline account.
 *
 * Two-panel layout: the left hero panel shows the account name, offline badge
 * and an interactive 3D preview of the current skin/cape ([SkinPreview3D]);
 * the right panel keeps the existing SAF pickers, removal buttons and the
 * slim-model switch. On narrow screens the panels stack into one scrollable
 * column.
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
    val activeSkinFile = remember(account.id, refreshTick, hasSkin) {
        skins.skinFile(account.id).takeIf { hasSkin }
    }
    val activeCapeFile = remember(account.id, refreshTick, hasCape) {
        skins.capeFile(account.id).takeIf { hasCape }
    }
    val uuidShort = remember(account.uuid) {
        account.uuid.replace("-", "").take(8).uppercase()
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val wide = maxWidth >= 600.dp
            val cardWidth = if (wide) minOf(maxWidth * 0.90f, 960.dp) else maxWidth * 0.94f
            val cardHeight = if (wide) minOf(maxHeight * 0.94f, 560.dp) else minOf(maxHeight * 0.92f, 720.dp)

            GlassCard(
                modifier = Modifier
                    .width(cardWidth)
                    .height(cardHeight)
                    .background(Color(0xFF131728), GlassShape),
                shape = GlassShape,
                contentPadding = PaddingValues(14.dp),
            ) {
                if (wide) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        SkinHeroPanel(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            username = account.username,
                            uuidShort = uuidShort,
                            slim = slim,
                            skinFile = activeSkinFile,
                            capeFile = activeCapeFile,
                        )
                        ControlsPanel(
                            modifier = Modifier
                                .weight(1.38f)
                                .fillMaxHeight(),
                            scrollBody = true,
                            account = account,
                            busy = busy,
                            status = status,
                            error = error,
                            hasSkin = hasSkin,
                            hasCape = hasCape,
                            slim = slim,
                            skinBitmap = skinBitmap,
                            capeBitmap = capeBitmap,
                            onClose = { if (!busy) onDismiss() },
                            onPickSkin = { skinPicker.launch(arrayOf("image/png")) },
                            onRemoveSkin = { removePicked(isSkin = true) },
                            onPickCape = { capePicker.launch(arrayOf("image/png")) },
                            onRemoveCape = { removePicked(isSkin = false) },
                            onSlimChange = { toggleSlim(it) },
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SkinHeroPanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp),
                            username = account.username,
                            uuidShort = uuidShort,
                            slim = slim,
                            skinFile = activeSkinFile,
                            capeFile = activeCapeFile,
                        )
                        ControlsPanel(
                            modifier = Modifier.fillMaxWidth(),
                            scrollBody = false,
                            account = account,
                            busy = busy,
                            status = status,
                            error = error,
                            hasSkin = hasSkin,
                            hasCape = hasCape,
                            slim = slim,
                            skinBitmap = skinBitmap,
                            capeBitmap = capeBitmap,
                            onClose = { if (!busy) onDismiss() },
                            onPickSkin = { skinPicker.launch(arrayOf("image/png")) },
                            onRemoveSkin = { removePicked(isSkin = true) },
                            onPickCape = { capePicker.launch(arrayOf("image/png")) },
                            onRemoveCape = { removePicked(isSkin = false) },
                            onSlimChange = { toggleSlim(it) },
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Left hero panel: name + offline badge, 3D preview, UUID/model tiles
// ---------------------------------------------------------------------------

@Composable
private fun SkinHeroPanel(
    username: String,
    uuidShort: String,
    slim: Boolean,
    skinFile: File?,
    capeFile: File?,
    modifier: Modifier = Modifier,
) {
    val shape: Shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .clip(shape)
            .background(Color(0xFF0C1226))
            .drawBehind {
                // Deep blue-to-midnight radial backdrop.
                drawRect(
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color(0xFF31479A),
                            0.42f to Color(0xFF1D2B5E),
                            0.78f to Color(0xFF121B3D),
                            1f to Color(0xFF0C1226),
                        ),
                        center = Offset(size.width * 0.50f, size.height * 0.48f),
                        radius = maxOf(size.width, size.height) * 0.72f,
                    ),
                )
                // Soft halo ring around the character.
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.62f to Color(0x337C8CF8),
                            0.80f to Color(0x557C8CF8),
                            0.92f to Color(0x1F7C8CF8),
                            1f to Color.Transparent,
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.48f),
                        radius = size.width * 0.42f,
                    ),
                    radius = size.width * 0.42f,
                    center = Offset(size.width * 0.5f, size.height * 0.48f),
                )
                // Elliptical platform glow under the character's feet.
                drawOval(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color(0x887C8CF8),
                            0.55f to Color(0x337C8CF8),
                            1f to Color.Transparent,
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.70f),
                        radius = size.width * 0.34f,
                    ),
                    topLeft = Offset(size.width * 0.16f, size.height * 0.62f),
                    size = Size(size.width * 0.68f, size.height * 0.16f),
                )
            }
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f)),
                ),
                shape = shape,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = username,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                OfflineBadge()
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                SkinPreview3D(
                    skinFile = skinFile,
                    capeFile = capeFile,
                    slim = slim,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Text(
                text = t("Sürükleyerek döndür", "Drag to rotate"),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f),
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InfoTile(
                    label = t("UUID", "UUID"),
                    value = uuidShort,
                    modifier = Modifier.weight(1f),
                )
                InfoTile(
                    label = t("Model", "Model"),
                    value = if (slim) "Slim" else t("Klasik", "Classic"),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun OfflineBadge() {
    val gold = Color(0xFFE8C27A)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0x55101A33))
            .border(1.dp, gold.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(gold),
        )
        Text(
            text = t("Çevrimdışı", "Offline"),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = gold,
            maxLines = 1,
        )
    }
}

@Composable
private fun InfoTile(label: String, value: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(Color(0x730A0F1F))
            .border(1.dp, Color.White.copy(alpha = 0.09f), shape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp, fontSize = 9.sp),
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.50f),
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFE6E9F5),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------------
// Right panel: header + skin / cape / slim controls
// ---------------------------------------------------------------------------

@Composable
private fun ControlsPanel(
    account: Account,
    busy: Boolean,
    status: String,
    error: String?,
    hasSkin: Boolean,
    hasCape: Boolean,
    slim: Boolean,
    skinBitmap: ImageBitmap?,
    capeBitmap: ImageBitmap?,
    onClose: () -> Unit,
    onPickSkin: () -> Unit,
    onRemoveSkin: () -> Unit,
    onPickCape: () -> Unit,
    onRemoveCape: () -> Unit,
    onSlimChange: (Boolean) -> Unit,
    scrollBody: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = t("Kaplama ve pelerin", "Skin & cape"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = t(
                        "${account.username} · Çevrimdışı hesap",
                        "${account.username} · Offline account",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = DiscoOnSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            GlassButton(
                text = t("Kapat", "Close"),
                onClick = onClose,
                enabled = !busy,
                height = 36.dp,
            )
        }

        Spacer(Modifier.height(10.dp))

        val bodyModifier = if (scrollBody) {
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        } else {
            Modifier.fillMaxWidth()
        }

        Column(
            modifier = bodyModifier,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Skin section
            TextureSection(
                title = t("Kaplama", "Skin"),
                info = if (hasSkin) {
                    t("PNG yüklendi (64×64 önerilir)", "PNG loaded (64×64 recommended)")
                } else {
                    t("Kaplama seçilmedi", "No skin selected")
                },
                preview = skinBitmap,
                previewLabel = t("Kaplama önizleme", "Skin preview"),
                primaryText = t("Kaplama seç", "Choose skin"),
                onPrimary = onPickSkin,
                removeText = if (hasSkin) t("Kaldır", "Remove") else null,
                onRemove = onRemoveSkin,
                enabled = !busy,
            )

            GlassDivider()

            // Cape section
            TextureSection(
                title = t("Pelerin", "Cape"),
                info = if (hasCape) {
                    t("PNG yüklendi (64×32 önerilir)", "PNG loaded (64×32 recommended)")
                } else {
                    t("Pelerin seçilmedi", "No cape selected")
                },
                preview = capeBitmap,
                previewLabel = t("Pelerin önizleme", "Cape preview"),
                primaryText = t("Pelerin seç", "Choose cape"),
                onPrimary = onPickCape,
                removeText = if (hasCape) t("Kaldır", "Remove") else null,
                onRemove = onRemoveCape,
                enabled = !busy,
            )

            GlassDivider()

            // Slim / classic arm model
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = t("İnce model (Slim)", "Slim model"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = t(
                            "3 piksellik ince kollu kaplamalar için aç.",
                            "Enable for skins with 3-pixel-wide slim arms.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscoOnSurfaceMuted,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = slim,
                    onCheckedChange = onSlimChange,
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
                        text = status.ifBlank { t("İşleniyor…", "Working…") },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (busy) MaterialTheme.colorScheme.primary else DiscoOnSurfaceMuted,
                    )
                }
            }
            error?.let { message ->
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun TextureSection(
    title: String,
    info: String,
    preview: ImageBitmap?,
    previewLabel: String,
    primaryText: String,
    onPrimary: () -> Unit,
    removeText: String?,
    onRemove: () -> Unit,
    enabled: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PreviewBox(bitmap = preview, label = previewLabel)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = info,
                style = MaterialTheme.typography.bodySmall,
                color = DiscoOnSurfaceMuted,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassButton(
                    text = primaryText,
                    onClick = onPrimary,
                    enabled = enabled,
                    height = 36.dp,
                )
                if (removeText != null) {
                    GlassButton(
                        text = removeText,
                        onClick = onRemove,
                        enabled = enabled,
                        height = 36.dp,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 2D texture thumbnails (kept from the original single-column dialog)
// ---------------------------------------------------------------------------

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
                text = t("Yok", "None"),
                style = MaterialTheme.typography.labelSmall,
                color = DiscoOnSurfaceMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(4.dp),
            )
        }
    }
}
