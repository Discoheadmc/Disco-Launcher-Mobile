package com.discocock.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.annotation.Keep
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.discocock.launcher.bridge.ZLBridge
import com.discocock.launcher.bridge.ZLNativeInvoker
import com.discocock.launcher.data.Account
import com.discocock.launcher.data.InstancesRepository
import com.discocock.launcher.engine.GameRenderers
import com.discocock.launcher.game.sdl.SdlBridge
import com.discocock.launcher.input.GameInput
import com.discocock.launcher.input.HardwareInput
import com.discocock.launcher.ui.theme.DiscoAccent
import com.discocock.launcher.ui.theme.DiscoTheme
import com.discocock.launcher.util.Loc
import com.discocock.launcher.util.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.libsdl.app.SDLActivity
import org.libsdl.app.SDLSurface
import org.lwjgl.glfw.CallbackBridge
import kotlin.math.abs
import kotlin.math.roundToInt

/** Compose-observable state of the running game session (read by the HUD). */
class GameUiState {
    var status by mutableStateOf(Loc.t("Hazırlanıyor…", "Preparing…"))
    var started = false
    var firstFrame by mutableStateOf(false)
    var ended by mutableStateOf(false)
    var fps by mutableIntStateOf(0)
    var grabbed by mutableStateOf(false)
}

/**
 * Hosts the in-process Minecraft JVM in the dedicated `:game` process: a
 * [TextureView] provides the surface for the EGL bridge, and a Compose HUD adds
 * touch controls (virtual mouse, joystick, action buttons, chat, in-game menu).
 */
class GameActivity : ComponentActivity() {

    internal val container get() = (application as DiscoApplication).container
    internal val ui = GameUiState()
    private val hardwareInput = HardwareInput()

    /** True while a Compose text dialog (chat) is open: hardware keys must reach its text field. */
    @Volatile
    internal var textInputOpen: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()

        val instanceId = intent.getStringExtra(EXTRA_INSTANCE_ID)
        if (instanceId == null) {
            finish()
            return
        }

        // Native callbacks (exit hook + first frame / capture state), any thread → Compose state.
        ZLNativeInvoker.appContext = applicationContext
        ZLNativeInvoker.exitListener = { code, signal ->
            Log.i("DiscoEngine", "jvmExit code=$code signal=$signal")
            runOnUiThread {
                ui.status = Loc.t("Oyun kapandı (kod $code)", "Game closed (code $code)")
                ui.ended = true
            }
        }
        CallbackBridge.listener = object : CallbackBridge.Listener {
            override fun onGraphicOutput() {
                runOnUiThread { ui.firstFrame = true }
            }

            override fun onGrabStateChanged(grabbed: Boolean) {
                runOnUiThread { ui.grabbed = grabbed }
            }

            override fun onCursorShapeChanged(shape: Int) = Unit
            override fun onDirectInputEnable() = Unit
            override fun accessAndroidClipboard(type: Int, data: String?): String? = null
            override fun notifyLauncher(type: Int, action: IntArray?): Boolean =
                CallbackBridge.handleLauncherNotification(type, action)
        }

        setContent {
            DiscoTheme(accentColor = DiscoAccent) {
                GameScreen(activity = this, ui = ui)
            }
        }
    }

    /** SDL may ask to switch orientation while creating its window; the launcher stays landscape. */
    override fun setRequestedOrientation(requestedOrientation: Int) {
        super.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        } else {
            hardwareInput.reset()
            runCatching { CallbackBridge.resetInputState() }
        }
    }

    override fun onPause() {
        hardwareInput.reset()
        runCatching { CallbackBridge.resetInputState() }
        super.onPause()
    }

    override fun onDestroy() {
        runCatching { SdlBridge.reset() }
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (ui.firstFrame && !textInputOpen && hardwareInput.onKeyEvent(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (ui.firstFrame && !textInputOpen &&
            hardwareInput.onMotionEvent(event, window.decorView.width, window.decorView.height)
        ) return true
        return super.dispatchGenericMotionEvent(event)
    }

    /**
     * SDL3 JNI looks this instance method up on the runtime class of
     * SDLActivity.getContext() (this activity) when the game shows a message box.
     * Bridges to the static dialog implementation, like Zalith's VMActivity.
     */
    @Keep
    fun messageboxShowMessageBox(
        flags: Int,
        title: String?,
        message: String?,
        buttonFlags: IntArray,
        buttonIds: IntArray,
        buttonTexts: Array<String?>,
        colors: IntArray?,
    ): Int = SDLActivity.messageboxShowMessageBox(
        this, flags, title, message, buttonFlags, buttonIds, buttonTexts, colors
    )

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    /** Called once when the TextureView surface is available. */
    internal fun startGame(surface: Surface, width: Int, height: Int) {
        if (ui.started) return
        ui.started = true
        val instanceId = intent.getStringExtra(EXTRA_INSTANCE_ID) ?: return
        lifecycleScope.launch {
            try {
                val instances = container.instances.instances.value.ifEmpty {
                    container.instances.load()
                    container.instances.instances.value
                }
                val instance = instances.firstOrNull { it.id == instanceId } ?: run {
                    ui.status = Loc.t("Instance bulunamadı", "Instance not found")
                    ui.ended = true
                    return@launch
                }
                val rawAccount = container.accounts.activeAccount()
                    ?: run { container.accounts.load(); container.accounts.activeAccount() }
                    ?: run {
                        ui.status = Loc.t("Hesap yok — önce bir hesap ekle", "No account — add an account first")
                        ui.ended = true
                        return@launch
                    }
                // Microsoft tokens expire (~24h); refresh through the stored MSA refresh token.
                // A failed refresh (e.g. offline) falls back to the current token so single-player
                // still launches.
                val account = if (rawAccount.type == Account.TYPE_MICROSOFT) {
                    val clientId = runCatching { container.settings.microsoftClientId.first() }.getOrDefault("")
                    val refreshed = runCatching { container.microsoftAuth.refreshIfNeeded(rawAccount, clientId) }
                        .onFailure { android.util.Log.w("DiscoAuth", "token refresh failed: ${it.message}") }
                        .getOrNull()
                    if (refreshed != null && refreshed != rawAccount) {
                        runCatching { container.accounts.upsert(refreshed) }
                        refreshed
                    } else {
                        rawAccount
                    }
                } else {
                    rawAccount
                }
                // Legacy installs (before per-version library lists existed): rebuild the metadata
                // marker from the version JSON; the files are already on disk so this is a quick pass.
                // Loader profile id (Fabric: meta profile; Forge/NeoForge: installer-generated profile).
                val profileId = if (instance.loaderVersion.isNotBlank()) {
                    when (instance.loader) {
                        InstancesRepository.LOADER_FABRIC ->
                            container.fabric.profileId(instance.loaderVersion, instance.versionId)
                        InstancesRepository.LOADER_FORGE, InstancesRepository.LOADER_NEOFORGE ->
                            container.forgeInstaller.profileId(instance.loader, instance.versionId, instance.loaderVersion)
                        else -> null
                    }
                } else null
                val baseInfo = container.installer.installedInfo(instance.versionId)
                if (baseInfo != null && baseInfo.libraries.isEmpty()) {
                    ui.status = Loc.t("Sürüm bilgisi güncelleniyor…", "Updating version metadata…")
                    container.installer.installVanilla(instance.versionId)
                }
                val loaderInfo = profileId?.let { container.installer.installedInfo(it) }
                if (loaderInfo != null && loaderInfo.libraries.isEmpty() &&
                    instance.loader == InstancesRepository.LOADER_FABRIC
                ) {
                    ui.status = Loc.t("Fabric bilgisi güncelleniyor…", "Updating Fabric metadata…")
                    container.fabric.installFabric(instance.versionId, instance.loaderVersion)
                }
                val info = (profileId?.let { container.installer.installedInfo(it) }
                    ?: container.installer.installedInfo(instance.versionId)) ?: run {
                    ui.status = Loc.t(
                        "Kurulum tamamlanmamış — sürümü yeniden kur",
                        "Installation incomplete — reinstall the version",
                    )
                    ui.ended = true
                    return@launch
                }

                val javaVersion = container.engine.javaVersionFor(instance.versionId)
                container.engineAssets.prepare(javaVersion) { msg -> ui.status = msg }

                val extraArgs = container.settings.extraJvmArgs.first()
                    .split(Regex("\\s+"))
                    .filter { it.isNotBlank() }
                // Offline accounts: route authlib's session calls to the local loopback skin server.
                val skinArgs = if (account.type == Account.TYPE_OFFLINE) {
                    runCatching { container.skinServer.start(account) }
                        .onFailure { android.util.Log.w("DiscoSkin", "skin server could not start: ${it.message}") }
                        .getOrElse { emptyList() }
                } else {
                    emptyList()
                }
                val renderer = GameRenderers.fromKey(container.settings.renderer.first())

                ui.status = Loc.t("Oyun penceresi bağlanıyor…", "Connecting game window…")
                // Prefer the latest size reported by onSurfaceTextureSizeChanged (if any).
                val launchWidth = CallbackBridge.windowWidth.takeIf { it > 0 } ?: width
                val launchHeight = CallbackBridge.windowHeight.takeIf { it > 0 } ?: height
                ZLBridge.setupBridgeWindow(surface)
                // Logical window size for SDLSurface/notifyLauncher and the GLFW bridge;
                // ZLBridge just loaded libpojavexec, so the CallbackBridge natives exist now.
                CallbackBridge.sendUpdateWindowSize(launchWidth, launchHeight)

                val exitCode = withContext(Dispatchers.IO) {
                    runCatching {
                        container.engine.launch(
                            instance = instance,
                            account = account,
                            info = info,
                            javaVersion = javaVersion,
                            screenWidth = launchWidth,
                            screenHeight = launchHeight,
                            extraJvmArgs = extraArgs + skinArgs,
                            log = { line -> ui.status = line.takeLast(140) },
                            renderer = renderer,
                        )
                    }.getOrElse { e ->
                        ui.status = Loc.t(
                            "Başlatma hatası: ${e.message ?: e.javaClass.simpleName}",
                            "Launch error: ${e.message ?: e.javaClass.simpleName}",
                        )
                        -1
                    }
                }
                if (exitCode != -1) {
                    ui.status = Loc.t("Oyun çıktı (kod $exitCode)", "Game exited (code $exitCode)")
                    ui.ended = true
                }
            } catch (e: Exception) {
                ui.status = Loc.t(
                    "Hata: ${e.message ?: e.javaClass.simpleName}",
                    "Error: ${e.message ?: e.javaClass.simpleName}",
                )
                ui.ended = true
            } finally {
                // Always release the loopback skin server, even on cancellation/failure.
                runCatching { container.skinServer.stop() }
            }
        }
    }

    companion object {
        const val EXTRA_INSTANCE_ID = "instanceId"

        fun createIntent(context: Context, instanceId: String): android.content.Intent =
            android.content.Intent(context, GameActivity::class.java)
                .putExtra(EXTRA_INSTANCE_ID, instanceId)
    }
}

// ---------------------------------------------------------------------------------------------
// Game screen + HUD
// ---------------------------------------------------------------------------------------------

@Composable
private fun GameScreen(activity: GameActivity, ui: GameUiState) {
    val container = activity.container
    val holder = remember { GameInput.Holder() }
    var mouseMode by remember { mutableStateOf(false) } // true = virtual mouse (cursor + clicks); toggled by IME
    var controlsVisible by remember { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }
    var chatOpen by remember { mutableStateOf(false) }
    var cursor by remember { mutableStateOf(Offset.Zero) }
    var cursorInit by remember { mutableStateOf(false) }

    // Poll the game's frame rate while it is rendering.
    LaunchedEffect(ui.firstFrame, ui.ended) {
        while (ui.firstFrame && !ui.ended) {
            ui.fps = GameInput.fps()
            delay(500)
        }
    }
    // Release all held keys/buttons if the session ends.
    LaunchedEffect(ui.ended) {
        if (ui.ended) holder.releaseAll()
    }
    // While the chat dialog is open, hardware keys belong to its text field, not the game.
    LaunchedEffect(chatOpen) {
        activity.textInputOpen = chatOpen
    }
    // MC 26.x (SDL): sync the logical window size once the SDL window exists (first frame),
    // otherwise mouse coordinates are scaled against the default 854x480 size and clicks miss.
    LaunchedEffect(ui.firstFrame) {
        if (ui.firstFrame && SdlBridge.sdlEnabled) {
            val w = CallbackBridge.windowWidth
            val h = CallbackBridge.windowHeight
            if (w > 0 && h > 0) SdlBridge.pushWindowSize(w, h)
        }
    }
    DisposableEffect(Unit) {
        onDispose { activity.textInputOpen = false }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Game surface
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            val surface = Surface(st)
                            // Register the surface with the SDL3 bridge first (safe for the GLFW
                            // path too: SDL is only loaded when the game's SDL_Init notifies us).
                            SdlBridge.prepareSurface(activity, surface, parent as? ViewGroup, st)
                            if (activity.ui.started) {
                                // Surface recreated while a session is already running: push the
                                // new size/SDL surface state instead of launching again.
                                SdlBridge.updateSurfaceSize(w, h)
                            } else {
                                activity.startGame(surface, w, h)
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            SdlBridge.updateSurfaceSize(w, h)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            val nativeSurface = SDLSurface.getNativeSurface()
                            if (SdlBridge.beginSurfaceDestroy(st, nativeSurface)) {
                                if (SdlBridge.sdlEnabled) {
                                    runCatching { SDLActivity.getSDLSurface()?.surfaceDestroyed() }
                                }
                                SdlBridge.unregisterSurface(nativeSurface)
                            }
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                    if (Build.VERSION.SDK_INT >= 30) {
                        // Forward IME visibility to SDL's IME controller (mirrors Zalith's VMActivity).
                        setOnApplyWindowInsetsListener { v, insets ->
                            if (SdlBridge.sdlEnabled) {
                                SDLActivity.notifyImeVisibilityChanged(insets.isVisible(WindowInsets.Type.ime()))
                            }
                            v.onApplyWindowInsets(insets)
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (ui.firstFrame && !ui.ended) {
            // Touch = mouse / look area (under the HUD buttons, which consume their own touches).
            LookArea(
                ui = ui,
                mouseMode = mouseMode,
                onCursor = { p -> cursor = p },
                modifier = Modifier.fillMaxSize(),
            )
            if (controlsVisible) {
                ControlsOverlay(
                    holder = holder,
                    mouseMode = mouseMode,
                    onToggleMouse = { mouseMode = !mouseMode },
                    onChat = {
                        if (ui.grabbed) {
                            // In-game: open the chat screen first, then type through the dialog.
                            GameInput.key(GameInput.KEY_T, true)
                            GameInput.key(GameInput.KEY_T, false)
                        }
                        chatOpen = true
                    },
                    onMenu = { menuOpen = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // FPS chip + GUI button: kept outside ControlsOverlay so they stay reachable
            // even while the other touch controls are hidden. GUI shows/hides the touch
            // controls; long-press opens the launcher menu.
            TopRightHud(
                ui = ui,
                controlsVisible = controlsVisible,
                onToggleControls = { controlsVisible = !controlsVisible },
                onMenu = { menuOpen = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 10.dp, top = 8.dp),
            )
        }

        if (!ui.firstFrame && !ui.ended) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    ui.status,
                    color = Color(0xFFEEF1FA),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(32.dp),
                )
            }
        }

        if (ui.ended || (!ui.firstFrame && !ui.started)) {
            // Nothing to do: the overlay stays until the user goes back.
            if (ui.ended) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(ui.status, color = Color(0xFFEEF1FA), fontSize = 14.sp, textAlign = TextAlign.Center)
                }
            }
        }

        if (menuOpen) {
            InGameMenu(
                ui = ui,
                controlsVisible = controlsVisible,
                mouseMode = mouseMode,
                onResume = { menuOpen = false },
                onToggleControls = { controlsVisible = !controlsVisible },
                onToggleMouse = { mouseMode = !mouseMode },
                onChat = {
                    menuOpen = false
                    chatOpen = true
                },
                onExit = {
                    holder.releaseAll()
                    activity.finishAndRemoveTask()
                    android.os.Process.killProcess(android.os.Process.myPid())
                },
            )
        }

        if (chatOpen) {
            ChatDialog(
                onDismiss = { chatOpen = false },
                onSend = { text ->
                    chatOpen = false
                    for (c in text) GameInput.char(c.code)
                    GameInput.key(GameInput.KEY_ENTER, true)
                    GameInput.key(GameInput.KEY_ENTER, false)
                },
            )
        }
    }
}

/**
 * Full-screen touch area.
 *  - virtual mouse (mouseMode): the touch position moves the on-screen cursor and pressing
 *    holds the left button (drag = move while held, release = click).
 *  - look mode: dragging moves the cursor relatively (camera when grabbed); a tap is a
 *    left click at the current cursor position.
 * While the virtual mouse is active a visible pointer arrow is drawn at the cursor position.
 */
@Composable
private fun LookArea(ui: GameUiState, mouseMode: Boolean, onCursor: (Offset) -> Unit, modifier: Modifier) {
    var cursor by remember { mutableStateOf<Offset?>(null) }
    Box(
        modifier.pointerInput(mouseMode, ui.firstFrame) {
            if (!ui.firstFrame) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                if (mouseMode) {
                    val p = down.position
                    cursor = p
                    onCursor(p)
                    GameInput.cursorPos(p.x, p.y)
                    GameInput.mouseButton(GameInput.MOUSE_LEFT, true)
                    try {
                        drag(down.id) { change ->
                            change.consume()
                            val q = change.position
                            cursor = q
                            onCursor(q)
                            GameInput.cursorPos(q.x, q.y)
                        }
                    } finally {
                        // Gesture cancellation (mode switch, overlay change) must not leave LMB held.
                        GameInput.mouseButton(GameInput.MOUSE_LEFT, false)
                    }
                } else {
                    var c = cursor ?: Offset(w / 2f, h / 2f)
                    var lastX = down.position.x
                    var lastY = down.position.y
                    var moved = 0f
                    drag(down.id) { change ->
                        change.consume()
                        val dx = change.position.x - lastX
                        val dy = change.position.y - lastY
                        lastX = change.position.x
                        lastY = change.position.y
                        moved += abs(dx) + abs(dy)
                        if (ui.grabbed) {
                            // In-game the game grabs the mouse and expects relative motion (camera look).
                            GameInput.cursorDelta(dx, dy)
                        } else {
                            c = Offset((c.x + dx).coerceIn(0f, w - 1f), (c.y + dy).coerceIn(0f, h - 1f))
                            cursor = c
                            onCursor(c)
                            GameInput.cursorPos(c.x, c.y)
                        }
                    }
                    if (moved < 24f) {
                        if (!ui.grabbed) {
                            cursor = c
                            onCursor(c)
                            GameInput.cursorPos(c.x, c.y)
                        }
                        GameInput.mouseButton(GameInput.MOUSE_LEFT, true)
                        GameInput.mouseButton(GameInput.MOUSE_LEFT, false)
                    }
                }
            }
        },
    ) {
        // Visible virtual mouse pointer (only while the virtual mouse is active).
        if (mouseMode) {
            Canvas(Modifier.fillMaxSize()) {
                val c = cursor ?: Offset(size.width / 2f, size.height / 2f)
                val s = 1.7.dp.toPx()
                val arrow = Path().apply {
                    moveTo(c.x, c.y)
                    lineTo(c.x, c.y + 17f * s)
                    lineTo(c.x + 4.4f * s, c.y + 12.8f * s)
                    lineTo(c.x + 7.4f * s, c.y + 19.2f * s)
                    lineTo(c.x + 10.2f * s, c.y + 17.9f * s)
                    lineTo(c.x + 7.2f * s, c.y + 11.5f * s)
                    lineTo(c.x + 12.6f * s, c.y + 11.2f * s)
                    close()
                }
                drawPath(arrow, Color.White)
                drawPath(arrow, Color.Black, style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round))
            }
        }
    }
}

// Cryogenic-style HUD: borderless translucent dark rounded keys with white labels.
private const val HUD_KEY_F5 = 294 // GLFW_KEY_F5
private const val HUD_KEY_LEFT_ALT = 342 // GLFW_KEY_LEFT_ALT
private val HudKeyBg = Color(0x66000000)
private val HudKeyPressedOverlay = Color(0x38FFFFFF) // ~22% white pressed feedback

/** Clips to [shape], paints the translucent [base] fill and (while [pressed]) a soft white wash. */
private fun Modifier.hudSurface(shape: RoundedCornerShape, base: Color, pressed: Boolean): Modifier =
    this
        .clip(shape)
        .background(base)
        .background(if (pressed) HudKeyPressedOverlay else Color.Transparent)

/**
 * Press-and-hold HUD key: calls `onHold(true)` on press and `onHold(false)` on release/cancel.
 * Each key owns its own `pointerInput`, so several keys (and the joystick) can be held at once.
 */
@Composable
private fun HudKey(
    label: String,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(9.dp),
    fontSize: TextUnit = 15.sp,
    fontWeight: FontWeight = FontWeight.Medium,
    baseColor: Color = HudKeyBg,
    onHold: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .hudSurface(shape, baseColor, pressed)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onHold(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            onHold(false)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = fontSize,
            fontWeight = fontWeight,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

/**
 * `Esc` key: a short press sends GLFW ESCAPE to the game (pause screen); holding it for the
 * long-press timeout (~500 ms) releases ESC and opens the launcher's in-game menu instead.
 */
@Composable
private fun EscKey(holder: GameInput.Holder, onMenu: () -> Unit, modifier: Modifier = Modifier) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .hudSurface(RoundedCornerShape(9.dp), HudKeyBg, pressed)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        holder.key(GameInput.KEY_ESCAPE, true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            holder.key(GameInput.KEY_ESCAPE, false)
                        }
                    },
                    onLongPress = {
                        // Never leave ESC down while the launcher menu is open.
                        holder.key(GameInput.KEY_ESCAPE, false)
                        onMenu()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text("Esc", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/**
 * Top-right HUD cluster: FPS capsule + GUI button.
 *  - tap GUI → show/hide the touch controls (this button + FPS stay visible)
 *  - long-press GUI → open the launcher's in-game menu (exit / controls / chat)
 * Rendered outside [ControlsOverlay] so it stays reachable even when controls are hidden.
 */
@Composable
private fun TopRightHud(
    ui: GameUiState,
    controlsVisible: Boolean,
    onToggleControls: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val capsule = RoundedCornerShape(50)
        Box(
            Modifier
                .clip(capsule)
                .background(Color(0x33000000))
                .border(1.5.dp, Color(0xFF7EC8F2), capsule)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "FPS: ${ui.fps}",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }

        var pressed by remember { mutableStateOf(false) }
        val guiShape = RoundedCornerShape(9.dp)
        val guiBase = if (controlsVisible) Color(0xCC5E6B86) else Color(0x73000000)
        Box(
            Modifier
                .size(width = 64.dp, height = 36.dp)
                .hudSurface(guiShape, guiBase, pressed)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            try {
                                tryAwaitRelease()
                            } finally {
                                pressed = false
                            }
                        },
                        onLongPress = { onMenu() },
                        onTap = { onToggleControls() },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("GUI", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun ControlsOverlay(
    holder: GameInput.Holder,
    mouseMode: Boolean,
    onToggleMouse: () -> Unit,
    onChat: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier,
) {
    Box(modifier) {
        // ---- Top-left key grid (Cryogenic layout) --------------------------------------------
        // [Esc] [F3]  [F5]
        // [Tab] [T]   [IME]
        //       [Ctrl] [Alt]
        val keySize = Modifier.size(width = 64.dp, height = 38.dp)
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = 12.dp, top = 6.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                EscKey(holder, onMenu, keySize)
                HudKey("F3", keySize) { down -> holder.key(GameInput.KEY_F3, down) }
                HudKey("F5", keySize) { down -> holder.key(HUD_KEY_F5, down) }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                HudKey("Tab", keySize) { down -> holder.key(GameInput.KEY_TAB, down) }
                HudKey("T", keySize) { down -> holder.key(GameInput.KEY_T, down) }
                // IME = virtual mouse toggle (tap); chat / soft-keyboard input on long-press.
                ImeKey(active = mouseMode, modifier = keySize, onToggle = onToggleMouse, onLongPress = onChat)
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                // Empty first column: Ctrl sits under F3/T, Alt under F5/IME.
                Spacer(keySize)
                HudKey("Ctrl", keySize) { down -> holder.key(GameInput.KEY_LEFT_CONTROL, down) }
                HudKey("Alt", keySize) { down -> holder.key(HUD_KEY_LEFT_ALT, down) }
            }
        }

        // ---- Joystick (bottom-left) → WASD ---------------------------------------------------
        VirtualJoystick(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 26.dp, bottom = 8.dp),
        ) { dx, dy ->
            val dead = 0.30f
            holder.key(GameInput.KEY_A, dx < -dead)
            holder.key(GameInput.KEY_D, dx > dead)
            holder.key(GameInput.KEY_W, dy < -dead)
            holder.key(GameInput.KEY_S, dy > dead)
        }

        // ---- PRI / SEC mouse panel (right edge, slightly below centre) -----------------------
        Row(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp, top = 64.dp)
                .size(width = 250.dp, height = 104.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(HudKeyBg),
        ) {
            MouseColumn(
                label = "PRI",
                filled = false,
                shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { down -> holder.button(GameInput.MOUSE_LEFT, down) }
            MouseColumn(
                label = "SEC",
                filled = true,
                shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { down -> holder.button(GameInput.MOUSE_RIGHT, down) }
        }

        // ---- Bottom-right cluster: [E] [Eğil] [Zıpla] ----------------------------------------
        Row(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            HudKey(
                label = "E",
                modifier = Modifier.size(54.dp),
                shape = RoundedCornerShape(12.dp),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            ) { down -> holder.key(GameInput.KEY_E, down) }
            HudKey(
                label = t("Eğil", "Sneak"),
                modifier = Modifier.size(width = 56.dp, height = 46.dp),
                shape = RoundedCornerShape(12.dp),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            ) { down -> holder.key(GameInput.KEY_LEFT_SHIFT, down) }
            HudKey(
                label = t("Zıpla", "Jump"),
                modifier = Modifier.size(width = 70.dp, height = 54.dp),
                shape = RoundedCornerShape(14.dp),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            ) { down -> holder.key(GameInput.KEY_SPACE, down) }
        }
    }
}

/** One half of the PRI/SEC panel; handles its own touch so both columns work simultaneously. */
@Composable
private fun MouseColumn(
    label: String,
    filled: Boolean,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    onHold: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    Column(
        modifier
            .clip(shape)
            .background(if (pressed) Color(0x22FFFFFF) else Color.Transparent)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onHold(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            onHold(false)
                        }
                    },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(10.dp))
        val icon = if (filled) {
            Modifier.size(11.dp).background(Color.White, RoundedCornerShape(2.dp))
        } else {
            Modifier.size(13.dp).border(2.dp, Color.White, RoundedCornerShape(2.dp))
        }
        Box(icon)
    }
}

/** IME key: highlights while the virtual mouse is active; long-press opens the chat dialog. */
@Composable
private fun ImeKey(active: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit, onLongPress: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val base = if (active) Color(0xCC5E6B86) else HudKeyBg
    Box(
        modifier
            .hudSurface(RoundedCornerShape(9.dp), base, pressed)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                        }
                    },
                    onLongPress = { onLongPress() },
                    onTap = { onToggle() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text("IME", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun VirtualJoystick(modifier: Modifier = Modifier, onChange: (dx: Float, dy: Float) -> Unit) {
    var knob by remember { mutableStateOf(Offset.Zero) }
    val baseSize = 176.dp
    val knobSize = 62.dp
    // Leaving the composition mid-drag (e.g. controls hidden) must release WASD.
    DisposableEffect(Unit) {
        onDispose { onChange(0f, 0f) }
    }
    Box(modifier.size(baseSize), contentAlignment = Alignment.Center) {
        // Translucent dark base disc (borderless, with a barely visible 1dp rim).
        Box(
            Modifier
                .size(baseSize)
                .clip(CircleShape)
                .background(Color(0x55000000))
                .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape),
        )
        // Plain light-grey thumb, pushed around by the drag.
        Box(
            Modifier
                .size(knobSize)
                .offset { IntOffset(knob.x.roundToInt(), knob.y.roundToInt()) }
                .clip(CircleShape)
                .background(Color(0xB0B9BEC8)),
        )
        // Transparent touch layer covering the whole joystick area.
        Box(
            Modifier
                .size(baseSize)
                .pointerInput(Unit) {
                    val maxR = size.width * 0.30f
                    fun clamp(p: Offset): Offset {
                        val len = p.getDistance()
                        return if (len > maxR) p * (maxR / len) else p
                    }
                    detectDragGestures(
                        onDragStart = { knob = Offset.Zero; onChange(0f, 0f) },
                        onDragEnd = { knob = Offset.Zero; onChange(0f, 0f) },
                        onDragCancel = { knob = Offset.Zero; onChange(0f, 0f) },
                        onDrag = { change, drag ->
                            change.consume()
                            knob = clamp(knob + drag)
                            onChange(knob.x / maxR, knob.y / maxR)
                        },
                    )
                },
        )
    }
}

@Composable
private fun InGameMenu(
    ui: GameUiState,
    controlsVisible: Boolean,
    mouseMode: Boolean,
    onResume: () -> Unit,
    onToggleControls: () -> Unit,
    onToggleMouse: () -> Unit,
    onChat: () -> Unit,
    onExit: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xAA07090F))
            .clickable(onClick = onResume),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(340.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xF2141824))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(t("Oyun Menüsü", "Game Menu"), color = Color(0xFFEEF1FA), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                t(
                    "FPS ${ui.fps} · imleç ${if (ui.grabbed) "oyun tarafından yakalandı" else "serbest"}",
                    "FPS ${ui.fps} · cursor ${if (ui.grabbed) "captured by game" else "free"}",
                ),
                color = Color(0xFF9AA3B8),
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(16.dp))
            MenuButton(t("Devam Et", "Resume"), primary = true, onClick = onResume)
            Spacer(Modifier.height(8.dp))
            MenuButton(
                if (controlsVisible) t("Kontrolleri Gizle", "Hide Controls") else t("Kontrolleri Göster", "Show Controls"),
                onClick = onToggleControls,
            )
            Spacer(Modifier.height(8.dp))
            MenuButton(
                t(
                    "Dokunmatik: ${if (mouseMode) "Fare" else "Bakış"} (değiştir)",
                    "Touch: ${if (mouseMode) "Mouse" else "Look"} (switch)",
                ),
                onClick = onToggleMouse,
            )
            Spacer(Modifier.height(8.dp))
            MenuButton(t("Sohbet", "Chat"), onClick = onChat)
            Spacer(Modifier.height(8.dp))
            MenuButton(t("Oyundan Çık", "Exit Game"), danger = true, onClick = onExit)
        }
    }
}

@Composable
private fun MenuButton(text: String, primary: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    val container = when {
        danger -> Color(0xFF7F1D1D)
        primary -> Color(0xFF4B5BD6)
        else -> Color(0xFF1E2434)
    }
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = Color(0xFFEEF1FA)),
    ) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ChatDialog(onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Sohbet mesajı", "Chat message")) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(t("Mesaj", "Message")) },
                singleLine = true,
            )
        },
        confirmButton = {
            Button(
                enabled = text.isNotEmpty(),
                onClick = { onSend(text) },
            ) { Text(t("Gönder", "Send")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("İptal", "Cancel")) } },
    )
}
