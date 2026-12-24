package com.discocock.launcher.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.discocock.launcher.DiscoApplication
import com.discocock.launcher.data.Account
import com.discocock.launcher.ui.components.DiscoBackground
import com.discocock.launcher.ui.components.Eyebrow
import com.discocock.launcher.ui.components.GlassChip
import com.discocock.launcher.ui.components.OnAccent
import com.discocock.launcher.ui.components.glass
import com.discocock.launcher.ui.screens.AccountsScreen
import com.discocock.launcher.ui.screens.HomeScreen
import com.discocock.launcher.ui.screens.RuntimeScreen
import com.discocock.launcher.ui.screens.SettingsScreen
import com.discocock.launcher.ui.screens.StoreScreen
import com.discocock.launcher.ui.screens.VersionsScreen
import com.discocock.launcher.ui.theme.DiscoOnSurfaceMuted
import com.discocock.launcher.ui.theme.DiscoViolet
import com.discocock.launcher.ui.theme.LocalLaunchButtonColor
import com.discocock.launcher.util.AppLanguage
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.setLanguage
import com.discocock.launcher.util.t
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** True on wide layouts (landscape phones / tablets): sidebar shell instead of bottom bar. */
val LocalWideLayout = compositionLocalOf { true }

private data class NavItem(
    val route: String,
    val labelTr: String,
    val labelEn: String,
    val icon: ImageVector,
) {
    @Composable
    fun label(): String = t(labelTr, labelEn)
}

private val NavItems = listOf(
    NavItem("home", "Ana Sayfa", "Home", Icons.Rounded.Home),
    NavItem("versions", "Sürümler", "Versions", Icons.Rounded.Inventory2),
    NavItem("store", "İndir", "Store", Icons.Rounded.CloudDownload),
    NavItem("accounts", "Hesaplar", "Accounts", Icons.Rounded.Person),
    NavItem("runtime", "Runtime", "Runtime", Icons.Rounded.Memory),
    NavItem("settings", "Ayarlar", "Settings", Icons.Rounded.Settings),
)

private data class PageMeta(val title: String, val subtitle: String)

@Composable
private fun pageMeta(route: String?): PageMeta = when (route) {
    "versions" -> PageMeta(t("Sürümler", "Versions"), t("Minecraft sürümleri", "Minecraft versions"))
    "store" -> PageMeta(t("İndir", "Store"), t("Modrinth mod paketleri", "Modrinth modpacks"))
    "accounts" -> PageMeta(t("Hesaplar", "Accounts"), t("Microsoft & çevrimdışı", "Microsoft & offline"))
    "runtime" -> PageMeta(t("Runtime", "Runtime"), t("Java yönetimi", "Java management"))
    "settings" -> PageMeta(t("Ayarlar", "Settings"), t("Launcher & görünüm", "Launcher & appearance"))
    else -> PageMeta(t("Ana Sayfa", "Home"), t("Genel bakış", "Overview"))
}

@Composable
fun DiscoLauncherApp() {
    val context = LocalContext.current
    val container = (context.applicationContext as DiscoApplication).container
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "home"

    LaunchedEffect(Unit) {
        container.accounts.load()
        container.instances.load()
        container.runtimes.load()
    }

    val launchButtonColorHex by container.settings.launchButtonColor.collectAsState(initial = "")
    val launchButtonColor =
        if (launchButtonColorHex.isBlank()) Color.Unspecified else parseHexColor(launchButtonColorHex)

    val activeDownloads by container.downloads.active.collectAsState()
    val accounts by container.accounts.accounts.collectAsState()
    val activeId by container.accounts.activeId.collectAsState()
    val activeAccount = accounts.firstOrNull { it.id == activeId }

    val navigate: (String) -> Unit = { route ->
        if (route != currentRoute) {
            navController.navigate(route) {
                popUpTo(navController.graph.startDestinationId) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    CompositionLocalProvider(LocalLaunchButtonColor provides launchButtonColor) {
        DiscoBackground {
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars),
            ) {
                val wide = maxWidth >= 720.dp
                CompositionLocalProvider(LocalWideLayout provides wide) {
                    if (wide) {
                        Row(Modifier.fillMaxSize()) {
                            Sidebar(
                                currentRoute = currentRoute,
                                onNavigate = navigate,
                            )
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                TopBar(
                                    meta = pageMeta(currentRoute),
                                    activeDownloads = activeDownloads.size,
                                    onDownloadsClick = { navigate("home") },
                                    account = activeAccount,
                                    onAccountClick = { navigate("accounts") },
                                )
                                AppNavHost(navController, currentRoute, navigate, Modifier.weight(1f))
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            TopBar(
                                meta = pageMeta(currentRoute),
                                activeDownloads = activeDownloads.size,
                                onDownloadsClick = { navigate("home") },
                                account = activeAccount,
                                onAccountClick = { navigate("accounts") },
                            )
                            AppNavHost(navController, currentRoute, navigate, Modifier.weight(1f))
                            BottomBar(currentRoute = currentRoute, onNavigate = navigate)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppNavHost(
    navController: androidx.navigation.NavHostController,
    currentRoute: String,
    navigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = "home",
        modifier = modifier.fillMaxWidth(),
        enterTransition = { fadeIn(tween(180)) },
        exitTransition = { fadeOut(tween(120)) },
    ) {
        composable("home") {
            HomeScreen(
                onOpenVersions = { navigate("versions") },
                onOpenRuntime = { navigate("runtime") },
                onOpenAccounts = { navigate("accounts") },
            )
        }
        composable("versions") { VersionsScreen() }
        composable("store") { StoreScreen() }
        composable("accounts") { AccountsScreen() }
        composable("runtime") { RuntimeScreen() }
        composable("settings") { SettingsScreen() }
    }
}

@Composable
private fun Sidebar(currentRoute: String, onNavigate: (String) -> Unit) {
    Column(
        Modifier
            .width(212.dp)
            .fillMaxHeight()
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
    ) {
        // Brand block
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp)) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, DiscoViolet))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = OnAccent, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    "DISCO",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.5.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Eyebrow("Launcher")
            }
        }
        Spacer(Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            NavItems.forEach { item ->
                SidebarItem(
                    item = item,
                    selected = currentRoute == item.route,
                    onClick = { onNavigate(item.route) },
                )
            }
        }
    }
}

@Composable
private fun SidebarItem(item: NavItem, selected: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(16.dp)
    val base = if (selected) {
        Modifier
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.32f), accent.copy(alpha = 0.08f))))
            .border(1.dp, accent.copy(alpha = 0.45f), shape)
    } else {
        Modifier
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .then(base)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            item.icon,
            contentDescription = item.label(),
            tint = if (selected) accent else DiscoOnSurfaceMuted,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            item.label(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else DiscoOnSurfaceMuted,
        )
    }
}

@Composable
private fun BottomBar(currentRoute: String, onNavigate: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavItems.forEach { item ->
            val selected = currentRoute == item.route
            val accent = MaterialTheme.colorScheme.primary
            Column(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .then(
                        if (selected) {
                            Modifier
                                .background(accent.copy(alpha = 0.22f))
                                .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onNavigate(item.route) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    item.icon,
                    contentDescription = item.label(),
                    tint = if (selected) accent else DiscoOnSurfaceMuted,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    item.label(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) Color.White else DiscoOnSurfaceMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TopBar(
    meta: PageMeta,
    activeDownloads: Int,
    onDownloadsClick: () -> Unit,
    account: Account?,
    onAccountClick: () -> Unit,
) {
    val time by produceState(initialValue = nowText()) {
        while (true) {
            value = nowText()
            delay(15_000)
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 20.dp, top = 10.dp, bottom = 4.dp)
            .height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            meta.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(10.dp))
        // Takes the leftover width so the right-hand pills never get pushed off-screen.
        Text(
            "/  ${meta.subtitle}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (activeDownloads > 0) {
            GlassChip(
                text = t(
                    "$activeDownloads indirme sürüyor",
                    if (activeDownloads == 1) "1 download in progress" else "$activeDownloads downloads in progress",
                ),
                selected = true,
                onClick = onDownloadsClick,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        // Language toggle (TR <-> EN). Recomposes the whole UI instantly; the choice is persisted.
        val context = LocalContext.current
        val english = Loc.current() == AppLanguage.ENGLISH
        GlassChip(
            text = if (english) "TR" else "EN",
            onClick = {
                setLanguage(context, if (english) AppLanguage.TURKISH else AppLanguage.ENGLISH)
            },
            modifier = Modifier.padding(end = 8.dp),
        )
        // Account pill
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .glass(RoundedCornerShape(50))
                .clickable(onClick = onAccountClick)
                .padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccountAvatar(account, size = 26.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                account?.username ?: t("Hesap Ekle", "Add Account"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 104.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            time,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 44.dp),
        )
    }
}

@Composable
fun AccountAvatar(account: Account?, size: androidx.compose.ui.unit.Dp) {
    val accent = MaterialTheme.colorScheme.primary
    val label = account?.username?.firstOrNull()?.uppercase() ?: "+"
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                if (account != null) {
                    Brush.linearGradient(listOf(accent, DiscoViolet))
                } else {
                    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.06f)))
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (account != null) OnAccent else DiscoOnSurfaceMuted,
            fontWeight = FontWeight.Bold,
            style = if (size > 30.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
        )
    }
}

private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun nowText(): String = LocalTime.now().format(clockFormatter)

private fun parseHexColor(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(Color(0xFF7C8CF8))
