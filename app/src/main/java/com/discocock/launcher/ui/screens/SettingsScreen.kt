package com.discocock.launcher.ui.screens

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.engine.GameRenderers
import com.discocock.launcher.ui.components.Eyebrow
import com.discocock.launcher.ui.components.GlassButton
import com.discocock.launcher.ui.components.GlassCard
import com.discocock.launcher.ui.components.GlassChip
import com.discocock.launcher.ui.components.GlassDivider
import com.discocock.launcher.ui.components.GlassShapeSmall
import com.discocock.launcher.ui.components.glass
import com.discocock.launcher.ui.theme.AccentChoices
import com.discocock.launcher.ui.theme.DiscoOnSurfaceMuted
import com.discocock.launcher.util.AppLanguage
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.displayLabel
import com.discocock.launcher.util.setLanguage
import com.discocock.launcher.util.t
import kotlinx.coroutines.launch

/** Launcher + appearance settings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    val scope = rememberCoroutineScope()

    val accent by container.settings.accentColor.collectAsState(initial = "indigo")
    val launchButtonHex by container.settings.launchButtonColor.collectAsState(initial = "")
    val clientId by container.settings.microsoftClientId.collectAsState(initial = "")
    val curseForgeKey by container.settings.curseForgeApiKey.collectAsState(initial = "")
    val defaultMemory by container.settings.defaultMemoryMb.collectAsState(initial = 2048)
    val jvmArgs by container.settings.extraJvmArgs.collectAsState(initial = "")
    val preferredRuntime by container.settings.preferredRuntime.collectAsState(initial = "")
    val renderer by container.settings.renderer.collectAsState(initial = "gl4es")
    val runtimes by container.runtimes.runtimes.collectAsState()

    var launchButtonInput by remember { mutableStateOf(launchButtonHex) }
    var clientInput by remember { mutableStateOf(clientId) }
    var curseForgeInput by remember { mutableStateOf(curseForgeKey) }
    var jvmArgsInput by remember { mutableStateOf(jvmArgs) }
    var memoryInput by remember { mutableStateOf(defaultMemory.toFloat()) }

    LaunchedEffect(launchButtonHex) { launchButtonInput = launchButtonHex }
    LaunchedEffect(clientId) { clientInput = clientId }
    LaunchedEffect(curseForgeKey) { curseForgeInput = curseForgeKey }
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
        // ---------------- Dil / Language ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow(t("Dil", "Language"))
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppLanguage.entries.forEach { lang ->
                    GlassChip(
                        text = lang.displayLabel(),
                        selected = Loc.language == lang,
                        onClick = { setLanguage(context, lang) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                t("Uygulama dili. Değişiklik anında uygulanır.", "App language. Applied immediately."),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---------------- Launcher ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow("Launcher")
            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Varsayılan Java RAM", "Default Java RAM"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    "${memoryInput.toInt()} MB",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                t("Yeni instance'lar bu değerle oluşturulur", "New instances are created with this value"),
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
                    label = { Text(t("Ek JVM argümanları", "Extra JVM arguments")) },
                    placeholder = { Text("-XX:+UseG1GC") },
                    singleLine = true,
                    shape = GlassShapeSmall,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                GlassButton(
                    text = t("Kaydet", "Save"),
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
                    t(
                        "Kurulu runtime yok — bir instance oluşturunca cihazına uygun JRE otomatik indirilir.",
                        "No runtime installed — creating an instance automatically downloads the right JRE for your device.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RuntimeOption(
                label = t("Otomatik", "Automatic"),
                description = t("İlk kurulu runtime kullanılır", "The first installed runtime is used"),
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
            Text(t("Oyun Renderer'ı", "Game renderer"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            GameRenderers.all.forEach { option ->
                RuntimeOption(
                    label = option.title,
                    description = when (option.key) {
                        "gl4es" -> t("Varsayılan · en uyumlu", "Default · most compatible")
                        "krypton" -> t("Daha yeni GL sarmalayıcı (opengles3)", "Newer GL wrapper (opengles3)")
                        "mobileglues" -> t("Deneysel · GLES 3 / EGL sarmalayıcı", "Experimental · GLES 3 / EGL wrapper")
                        else -> option.summary
                    },
                    selected = renderer == option.key,
                    onClick = { scope.launch { container.settings.setRenderer(option.key) } },
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                t("Bir sonraki oyun başlatmada uygulanır", "Applied the next time the game launches"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---------------- Pil ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow(t("Pil & Arka Plan", "Battery & Background"))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        t(
                            "İndirmeler ön plan servisiyle sürer (CPU kilitli, bildirim görünür). " +
                                "Uzun indirmelerde Doze'a takılmamak için uygulamayı pil optimizasyonundan muaf tut.",
                            "Downloads run via a foreground service (CPU locked, notification visible). " +
                                "Exempt the app from battery optimization so long downloads don't hit Doze.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                GlassButton(
                    text = t("Muaf Tut", "Exempt"),
                    onClick = {
                        // Open the system battery-optimization list (no restricted
                        // REQUEST_IGNORE_BATTERY_OPTIMIZATIONS permission needed).
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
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
            Eyebrow(t("Görünüm", "Appearance"))
            Spacer(Modifier.height(10.dp))
            Text(t("Vurgu rengi", "Accent color"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                t("Masaüstü Disco Launcher'ın 8 renk seçicisi", "The desktop Disco Launcher's 8-color picker"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                    label = { Text(t("Başlat butonu rengi (#RRGGBB)", "Launch button color (#RRGGBB)")) },
                    placeholder = { Text(t("Boş = tema rengi", "Empty = theme color")) },
                    singleLine = true,
                    shape = GlassShapeSmall,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                GlassButton(
                    text = t("Kaydet", "Save"),
                    onClick = { scope.launch { container.settings.setLaunchButtonColor(launchButtonInput.trim()) } },
                    height = 42.dp,
                )
                TextButton(onClick = { scope.launch { container.settings.setLaunchButtonColor("") } }) {
                    Text(t("Sıfırla", "Reset"), color = DiscoOnSurfaceMuted)
                }
            }
        }

        // ---------------- Microsoft ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow(t("Microsoft Hesabı", "Microsoft Account"))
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
                    text = t("Kaydet", "Save"),
                    onClick = { scope.launch { container.settings.setMicrosoftClientId(clientInput) } },
                    height = 42.dp,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                t(
                    "Xbox Live destekli ücretsiz bir Azure uygulaması açıp client_id'yi buraya yapıştır; " +
                        "Hesaplar ekranında Microsoft girişi etkinleşir.",
                    "Create a free Azure app with Xbox Live support and paste its client_id here; " +
                        "Microsoft sign-in is enabled on the Accounts screen.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---------------- CurseForge ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow("CurseForge")
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = curseForgeInput,
                    onValueChange = { curseForgeInput = it },
                    label = { Text(t("CurseForge API anahtarı", "CurseForge API key")) },
                    singleLine = true,
                    shape = GlassShapeSmall,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                GlassButton(
                    text = t("Kaydet", "Save"),
                    onClick = { scope.launch { container.settings.setCurseForgeApiKey(curseForgeInput) } },
                    height = 42.dp,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                t(
                    "Kendi CurseForge API anahtarın (console.curseforge.com). Boşsa CurseForge araması kapalıdır.",
                    "Your own CurseForge API key (console.curseforge.com). If empty, CurseForge search is disabled.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---------------- Hakkında ----------------
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
            Eyebrow(t("Hakkında", "About"))
            Spacer(Modifier.height(8.dp))
            Text(
                t(
                    "Disco Launcher Mobile 0.5.1 — XMCL tabanlı Disco Launcher'ın Android portu. " +
                        "Kotlin + Jetpack Compose ile yazıldı; telemetri yok, reklam yok.",
                    "Disco Launcher Mobile 0.5.1 — the Android port of the XMCL-based Disco Launcher. " +
                        "Written in Kotlin + Jetpack Compose; no telemetry, no ads.",
                ),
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
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AccentSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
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
