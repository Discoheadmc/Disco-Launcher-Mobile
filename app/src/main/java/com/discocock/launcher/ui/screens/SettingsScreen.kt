package com.discocock.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.engine.GameRenderers
import com.discocock.launcher.ui.components.Eyebrow
import com.discocock.launcher.ui.components.GlassButton
import com.discocock.launcher.ui.components.GlassCard
import com.discocock.launcher.ui.components.GlassDivider
import com.discocock.launcher.ui.components.GlassShapeSmall
import com.discocock.launcher.ui.components.glass
import com.discocock.launcher.ui.theme.AccentChoices
import com.discocock.launcher.ui.theme.DiscoOnSurfaceMuted
import kotlinx.coroutines.launch

/** Launcher + appearance settings. */
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    val scope = rememberCoroutineScope()

    val accent by container.settings.accentColor.collectAsState(initial = "indigo")
    val launchButtonHex by container.settings.launchButtonColor.collectAsState(initial = "")
    val clientId by container.settings.microsoftClientId.collectAsState(initial = "")
    val defaultMemory by container.settings.defaultMemoryMb.collectAsState(initial = 2048)
    val jvmArgs by container.settings.extraJvmArgs.collectAsState(initial = "")
    val preferredRuntime by container.settings.preferredRuntime.collectAsState(initial = "")
    val renderer by container.settings.renderer.collectAsState(initial = "gl4es")
    val runtimes by container.runtimes.runtimes.collectAsState()

    var launchButtonInput by remember { mutableStateOf(launchButtonHex) }
    var clientInput by remember { mutableStateOf(clientId) }
    var jvmArgsInput by remember { mutableStateOf(jvmArgs) }
    var memoryInput by remember { mutableStateOf(defaultMemory.toFloat()) }

    LaunchedEffect(launchButtonHex) { launchButtonInput = launchButtonHex }
    LaunchedEffect(clientId) { clientInput = clientId }
    LaunchedEffect(jvmArgs) { jvmArgsInput = jvmArgs }
    LaunchedEffect(defaultMemory) { memoryInput = defaultMemory.toFloat() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ---------------- Launcher ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow("Launcher")
            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Varsayılan Java RAM", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    "${memoryInput.toInt()} MB",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                "Yeni instance'lar bu değerle oluşturulur",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = memoryInput,
                onValueChange = { memoryInput = it },
                onValueChangeFinished = {
                    scope.launch { container.settings.setDefaultMemoryMb(memoryInput.toInt()) }
                },
                valueRange = 512f..8192f,
                steps = 29,
            )

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = jvmArgsInput,
                    onValueChange = { jvmArgsInput = it },
                    label = { Text("Ek JVM argümanları") },
                    placeholder = { Text("-XX:+UseG1GC") },
                    singleLine = true,
                    shape = GlassShapeSmall,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                GlassButton(
                    text = "Kaydet",
                    onClick = { scope.launch { container.settings.setExtraJvmArgs(jvmArgsInput) } },
                    height = 42.dp,
                )
            }

            Spacer(Modifier.height(14.dp))
            GlassDivider()
            Spacer(Modifier.height(12.dp))
            Text("Java Runtime", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (runtimes.isEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Kurulu runtime yok — bir instance oluşturunca cihazına uygun JRE otomatik indirilir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RuntimeOption(
                label = "Otomatik",
                description = "İlk kurulu runtime kullanılır",
                selected = preferredRuntime.isBlank(),
                onClick = { scope.launch { container.settings.setPreferredRuntime("") } },
            )
            runtimes.forEach { runtime ->
                RuntimeOption(
                    label = runtime.name,
                    description = runtime.version,
                    selected = preferredRuntime == runtime.name,
                    onClick = { scope.launch { container.settings.setPreferredRuntime(runtime.name) } },
                )
            }

            Spacer(Modifier.height(14.dp))
            GlassDivider()
            Spacer(Modifier.height(12.dp))
            Text("Oyun Renderer'ı", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            GameRenderers.all.forEach { option ->
                RuntimeOption(
                    label = option.title,
                    description = option.summary,
                    selected = renderer == option.key,
                    onClick = { scope.launch { container.settings.setRenderer(option.key) } },
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Bir sonraki oyun başlatmada uygulanır",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---------------- Pil ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow("Pil & Arka Plan")
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "İndirmeler ön plan servisiyle sürer (CPU kilitli, bildirim görünür). " +
                            "Uzun indirmelerde Doze'a takılmamak için uygulamayı pil optimizasyonundan muaf tut.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                GlassButton(
                    text = "Muaf Tut",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    android.net.Uri.parse("package:" + context.packageName),
                                ),
                            )
                        }
                    },
                    height = 42.dp,
                )
            }
        }

        // ---------------- Görünüm ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow("Görünüm")
            Spacer(Modifier.height(10.dp))
            Text("Vurgu rengi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Masaüstü Disco Launcher'ın 8 renk seçicisi",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                AccentChoices.forEach { (key, color) ->
                    AccentSwatch(color = color, selected = accent == key) {
                        scope.launch { container.settings.setAccentColor(key) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            GlassDivider()
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = launchButtonInput,
                    onValueChange = { launchButtonInput = it },
                    label = { Text("Başlat butonu rengi (#RRGGBB)") },
                    placeholder = { Text("Boş = tema rengi") },
                    singleLine = true,
                    shape = GlassShapeSmall,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                GlassButton(
                    text = "Kaydet",
                    onClick = { scope.launch { container.settings.setLaunchButtonColor(launchButtonInput.trim()) } },
                    height = 42.dp,
                )
                TextButton(onClick = { scope.launch { container.settings.setLaunchButtonColor("") } }) {
                    Text("Sıfırla", color = DiscoOnSurfaceMuted)
                }
            }
        }

        // ---------------- Microsoft ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow("Microsoft Hesabı")
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = clientInput,
                    onValueChange = { clientInput = it },
                    label = { Text("client_id (GUID)") },
                    singleLine = true,
                    shape = GlassShapeSmall,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                GlassButton(
                    text = "Kaydet",
                    onClick = { scope.launch { container.settings.setMicrosoftClientId(clientInput) } },
                    height = 42.dp,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Xbox Live destekli ücretsiz bir Azure uygulaması açıp client_id'yi buraya yapıştır; " +
                    "Hesaplar ekranında Microsoft girişi etkinleşir.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---------------- Hakkında ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow("Hakkında")
            Spacer(Modifier.height(8.dp))
            Text(
                "Disco Launcher Mobile 0.3.0 — XMCL tabanlı Disco Launcher'ın Android portu. " +
                    "Kotlin + Jetpack Compose ile yazıldı; telemetri yok, reklam yok.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RuntimeOption(label: String, description: String, selected: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .glass(GlassShapeSmall, strength = if (selected) 2.0f else 0.8f)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(1.5.dp, if (selected) accent else DiscoOnSurfaceMuted, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(accent))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            Text(description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun AccentSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(color)
            .then(
                if (selected) Modifier.border(2.dp, Color.White, CircleShape) else Modifier,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0B0D14)),
            )
        }
    }
}
