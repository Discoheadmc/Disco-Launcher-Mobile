package com.discocock.launcher

import android.content.Context
import android.content.Intent
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.discocock.launcher.bridge.ZLBridge
import com.discocock.launcher.bridge.ZLNativeInvoker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lwjgl.glfw.CallbackBridge

/**
 * Hosts the in-process Minecraft JVM: the [TextureView] surface is handed to
 * the EGL bridge ([ZLBridge.setupBridgeWindow]) and touch input is translated
 * to AWT mouse events for the game window.
 */
class GameActivity : ComponentActivity(), TextureView.SurfaceTextureListener {

    private val container get() = (application as DiscoApplication).container

    private var textureView: TextureView? = null
    private var statusView: TextView? = null
    private var gameSurface: Surface? = null
    private var launched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()

        val instanceId = intent.getStringExtra(EXTRA_INSTANCE_ID)
        if (instanceId == null) {
            finish()
            return
        }

        val root = FrameLayout(this)
        val tv = TextureView(this).apply {
            surfaceTextureListener = this@GameActivity
            isOpaque = true
        }
        root.addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val status = TextView(this).apply {
            text = "Hazırlanıyor…"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFFEEF1FA.toInt())
            setPadding(32, 32, 32, 32)
        }
        root.addView(status, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        textureView = tv
        statusView = status

        // Game exit callback from the native exit hook (may arrive on any thread).
        ZLNativeInvoker.appContext = applicationContext
        ZLNativeInvoker.exitListener = { code, signal ->
            android.util.Log.i("DiscoEngine", "jvmExit code=$code signal=$signal")
            runOnUiThread {
                if (!isFinishing) {
                    showStatus("Oyun kapandı (kod $code)")
                    finish()
                }
            }
        }

        // Native UI callbacks from the runtime (first frame presented, cursor grab, ...).
        CallbackBridge.listener = object : CallbackBridge.Listener {
            override fun onGraphicOutput() {
                runOnUiThread { statusView?.visibility = android.view.View.GONE }
            }

            override fun onGrabStateChanged(grabbed: Boolean) = Unit
            override fun onCursorShapeChanged(shape: Int) = Unit
            override fun onDirectInputEnable() = Unit
            override fun accessAndroidClipboard(type: Int, data: String?): String? = null
            override fun notifyLauncher(type: Int, action: IntArray?): Boolean = false
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        val surfaceObj = Surface(surface)
        gameSurface = surfaceObj
        startGame(surfaceObj, width, height)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true

    @Suppress("DEPRECATION")
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun startGame(surface: Surface, width: Int, height: Int) {
        if (launched) return
        launched = true
        val instanceId = intent.getStringExtra(EXTRA_INSTANCE_ID) ?: return

        lifecycleScope.launch {
            try {
                val instances = container.instances.instances.value.ifEmpty {
                    container.instances.load()
                    container.instances.instances.value
                }
                val instance = instances.firstOrNull { it.id == instanceId }
                    ?: run { showStatus("Instance bulunamadı"); finish(); return@launch }
                // Fresh process (:game): repositories start empty, load from disk on demand.
                val account = container.accounts.activeAccount()
                    ?: run { container.accounts.load(); container.accounts.activeAccount() }
                    ?: run { showStatus("Hesap yok — önce bir hesap ekle"); finish(); return@launch }
                val info = container.installer.installedInfo(instance.versionId)
                    ?: run { showStatus("Kurulum tamamlanmamış — sürümü yeniden kur"); finish(); return@launch }

                val javaVersion = container.engine.javaVersionFor(instance.versionId)
                container.engineAssets.prepare(javaVersion) { msg -> runOnUiThread { showStatus(msg) } }

                val extraArgs = container.settings.extraJvmArgs.first()
                    .split(Regex("\\s+"))
                    .filter { it.isNotBlank() }

                showStatus("Oyun penceresi bağlanıyor…")
                ZLBridge.setupBridgeWindow(surface)

                val exitCode = withContext(Dispatchers.IO) {
                    runCatching {
                        container.engine.launch(
                            instance = instance,
                            account = account,
                            info = info,
                            javaVersion = javaVersion,
                            screenWidth = width,
                            screenHeight = height,
                            extraJvmArgs = extraArgs,
                        ) { line ->
                            runOnUiThread { showStatus(line.takeLast(140)) }
                        }
                    }.getOrElse { e ->
                        runOnUiThread { showStatus("Başlatma hatası: ${e.message ?: e.javaClass.simpleName}") }
                        -1
                    }
                }
                if (exitCode != -1) showStatus("Oyun çıktı (kod $exitCode)")
            } catch (e: Exception) {
                showStatus("Hata: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun showStatus(text: String) {
        statusView?.text = text
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    /** Touch → AWT mouse events for the game window (left button = AWT BUTTON1_MASK). */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!launched) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                ZLBridge.sendMousePos(event.x.toInt(), event.y.toInt())
                ZLBridge.sendMousePress(AWT_BUTTON1, true)
            }
            MotionEvent.ACTION_MOVE -> ZLBridge.sendMousePos(event.x.toInt(), event.y.toInt())
            MotionEvent.ACTION_UP -> {
                ZLBridge.sendMousePos(event.x.toInt(), event.y.toInt())
                ZLBridge.sendMousePress(AWT_BUTTON1, false)
            }
        }
        return true
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    companion object {
        const val EXTRA_INSTANCE_ID = "instanceId"
        private const val AWT_BUTTON1 = 16

        fun intent(context: Context, instanceId: String): Intent =
            Intent(context, GameActivity::class.java).putExtra(EXTRA_INSTANCE_ID, instanceId)
    }
}
