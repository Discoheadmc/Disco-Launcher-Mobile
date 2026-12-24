package com.discocock.launcher.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.data.Account
import com.discocock.launcher.net.DevicePollResult
import com.discocock.launcher.ui.AccountAvatar
import com.discocock.launcher.ui.components.GlassButton
import com.discocock.launcher.ui.components.GlassCard
import com.discocock.launcher.ui.components.GlassChip
import com.discocock.launcher.ui.components.GlassShapeSmall
import com.discocock.launcher.ui.components.GradientButton
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.t
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountsScreen() {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    val scope = rememberCoroutineScope()

    val accounts by container.accounts.accounts.collectAsState()
    val activeId by container.accounts.activeId.collectAsState()
    val clientId by container.settings.microsoftClientId.collectAsState(initial = "")

    var showOfflineDialog by remember { mutableStateOf(false) }
    var showMicrosoftDialog by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // FlowRow so the two actions wrap instead of clipping on narrow widths.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GradientButton(
                text = t("Çevrimdışı Hesap", "Offline Account"),
                icon = Icons.Rounded.Add,
                onClick = { error = null; showOfflineDialog = true },
            )
            GlassButton(
                text = t("Microsoft ile Giriş", "Sign in with Microsoft"),
                icon = Icons.Rounded.Person,
                onClick = {
                    if (clientId.isBlank()) {
                        error = Loc.t(
                            "Microsoft girişi için Ayarlar'da bir client_id gir (ücretsiz Azure uygulaması).",
                            "Enter a client_id in Settings for Microsoft sign-in (a free Azure app).",
                        )
                    } else {
                        error = null
                        showMicrosoftDialog = true
                    }
                },
            )
            Spacer(Modifier.weight(1f))
            Text(
                t("Bağlı: ${accounts.size}", "Linked: ${accounts.size}"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        if (accounts.isEmpty()) {
            GlassCard(Modifier.fillMaxWidth().height(170.dp), contentPadding = PaddingValues(20.dp)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t("Hesap yok", "No account"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            t(
                                "Çevrimdışı bir hesap ekle ya da Microsoft ile giriş yap.",
                                "Add an offline account or sign in with Microsoft.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            accounts.forEach { account ->
                AccountCard(
                    account = account,
                    active = account.id == activeId,
                    onSelect = { scope.launch { container.accounts.setActive(account.id) } },
                    onDelete = { scope.launch { container.accounts.remove(account.id) } },
                )
            }
        }
    }

    if (showOfflineDialog) {
        OfflineAccountDialog(
            onDismiss = { showOfflineDialog = false },
            onAdd = { name ->
                scope.launch {
                    val result = container.accounts.addOffline(name)
                    if (result.isFailure) {
                        error = result.exceptionOrNull()?.message
                    } else {
                        container.accounts.setActive(result.getOrNull()?.id)
                        showOfflineDialog = false
                    }
                }
            },
        )
    }

    if (showMicrosoftDialog) {
        MicrosoftLoginDialog(onDismiss = { showMicrosoftDialog = false })
    }
}

@Composable
private fun AccountCard(account: Account, active: Boolean, onSelect: () -> Unit, onDelete: () -> Unit) {
    var showSkinDialog by remember { mutableStateOf(false) }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = GlassShapeSmall,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        onClick = onSelect,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccountAvatar(account, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    account.username,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (account.type == Account.TYPE_MICROSOFT) t("Microsoft hesabı", "Microsoft account")
                    else t("Çevrimdışı hesap", "Offline account"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (active) {
                GlassChip(t("Aktif", "Active"), selected = true)
                Spacer(Modifier.width(6.dp))
            }
            if (account.type == Account.TYPE_OFFLINE) {
                IconButton(onClick = { showSkinDialog = true }) {
                    Icon(Icons.Rounded.Palette, contentDescription = t("Kaplama ve pelerin", "Skin & cape"))
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = t("Sil", "Delete"), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (showSkinDialog) {
        SkinManagerDialog(account = account, onDismiss = { showSkinDialog = false })
    }
}

@Composable
private fun OfflineAccountDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Çevrimdışı hesap", "Offline account")) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(t("Kullanıcı adı", "Username")) },
                singleLine = true,
            )
        },
        confirmButton = {
            GradientButton(text = t("Ekle", "Add"), enabled = name.isNotBlank(), onClick = { onAdd(name) })
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("İptal", "Cancel")) } },
    )
}

@Composable
private fun MicrosoftLoginDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    val clientId by container.settings.microsoftClientId.collectAsState(initial = "")

    var userCode by remember { mutableStateOf<String?>(null) }
    var verificationUrl by remember { mutableStateOf<String?>(null) }
    var deviceCode by remember { mutableStateOf<String?>(null) }
    var waiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    var polling by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            val start = container.microsoftAuth.startDeviceCode(clientId)
            userCode = start.userCode
            verificationUrl = start.verificationUrl
            deviceCode = start.deviceCode
            polling = true
        } catch (e: Exception) {
            error = e.message ?: Loc.t("Device code alınamadı", "Could not get a device code")
        }
    }

    LaunchedEffect(polling, deviceCode) {
        val code = deviceCode ?: return@LaunchedEffect
        if (!polling) return@LaunchedEffect
        while (polling && !done) {
            val result = try {
                container.microsoftAuth.pollDeviceCode(clientId, code)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Never let a transient poll failure crash the whole launcher.
                DevicePollResult.Error(e.message ?: Loc.t("Bağlantı hatası", "Connection error"))
            }
            when (result) {
                is DevicePollResult.Pending -> {
                    waiting = true
                    kotlinx.coroutines.delay(3000)
                }
                is DevicePollResult.Expired -> {
                    error = Loc.t("Kod süresi doldu — tekrar deneyin", "Code expired — please try again")
                    polling = false
                }
                is DevicePollResult.Error -> {
                    error = result.message
                    polling = false
                }
                is DevicePollResult.Success -> {
                    waiting = false
                    polling = false
                    try {
                        val account = container.microsoftAuth.completeLogin(
                            result.accessToken,
                            result.refreshToken,
                        )
                        container.accounts.upsert(account)
                        container.accounts.setActive(account.id)
                        done = true
                    } catch (e: Exception) {
                        error = e.message ?: Loc.t("Giriş tamamlanamadı", "Could not complete sign-in")
                    }
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Microsoft ile giriş", "Sign in with Microsoft")) },
        text = {
            Column {
                if (done) {
                    Text(
                        t("Giriş başarılı! Hesap eklendi.", "Signed in successfully! Account added."),
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else if (userCode != null) {
                    Text(t("1. Telefondan veya bilgisayardan şu adresi aç:", "1. Open this address on your phone or computer:"))
                    Text(
                        verificationUrl ?: "https://www.microsoft.com/link",
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(t("2. Bu kodu gir:", "2. Enter this code:"))
                    Text(userCode ?: "", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    if (waiting) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(t("Onay bekleniyor…", "Waiting for approval…"), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else if (error == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(t("Bağlanıyor…", "Connecting…"))
                    }
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (done) t("Kapat", "Close") else t("İptal", "Cancel")) }
        },
    )
}
