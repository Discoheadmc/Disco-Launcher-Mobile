/*
 * Disco Launcher Mobile — GPL-3.0 (see LICENSE)
 *
 * Android-side shim for `org.lwjgl.glfw.CallbackBridge`. The native runtime
 * (libpojavexec.so, derived from Zalith Launcher 2 / PojavLauncher, GPL-3.0)
 * looks this class up in the app class loader from JNI_OnLoad and calls its
 * static callbacks from the game JVM. The real LWJGL-Android fork classes live
 * on the game JVM's classpath; only these callbacks are needed on the Dalvik side.
 *
 * SDL3 launcher integration mirrors Zalith Launcher 2 (GPL-3.0, see NOTICE):
 *  - notifyLauncher handles the SDL/INIT notification from org.lwjgl.sdl.SDLInit
 *    (through nativeNotifyLauncher in input_bridge_v3.c) and from sdl_hook.c
 *    (SDL_InitSubSystem hook);
 *  - the send* helpers forward HUD / hardware input to SDL while sdlEnabled,
 *    keeping the GLFW bridge calls unchanged for older versions.
 */

package org.lwjgl.glfw

import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.annotation.Keep
import com.discocock.launcher.game.sdl.SdlBridge
import com.discocock.launcher.game.sdl.SdlKeycodes
import org.libsdl.app.SDLActivity

@Keep
object CallbackBridge {
    private const val TAG = "CallbackBridge"

    // SDL launcher integration notification types/actions (wire values shared with
    // org.lwjgl.sdl.SDLInit, sdl_hook.c and Zalith Launcher 2 / Amethyst-Android).
    const val NOTIF_TYPE_SDL = 0
    const val ACTION_INIT_LAUNCHER_INTEGRATION = 0
    const val ACTION_SEND_TEXTBOX_RECT = 1

    const val SDL = NOTIF_TYPE_SDL
    const val INIT = ACTION_INIT_LAUNCHER_INTEGRATION

    const val CLIPBOARD_COPY = 2000
    const val CLIPBOARD_PASTE = 2001
    const val CLIPBOARD_OPEN = 2002

    private const val GLFW_KEY_UNKNOWN = 0
    private const val GLFW_KEY_LAST = 348
    private const val GLFW_MOD_CONTROL = 0x2

    /** UI side hooks; set by the host (GameActivity) before the runtime starts. */
    interface Listener {
        /** First frame has been presented: the game can be shown. */
        fun onGraphicOutput()
        fun onGrabStateChanged(grabbed: Boolean)
        fun onCursorShapeChanged(shape: Int)
        fun onDirectInputEnable()
        fun accessAndroidClipboard(type: Int, data: String?): String?
        fun notifyLauncher(type: Int, action: IntArray?): Boolean
    }

    @Keep
    @Volatile
    var listener: Listener? = null

    /**
     * Logical window size as last pushed to the game (also read from Java by
     * org.libsdl.app.SDLSurface). Initialized before the game starts.
     */
    @Keep
    @JvmField
    @Volatile
    var windowWidth: Int = 0

    @Keep
    @JvmField
    @Volatile
    var windowHeight: Int = 0

    // SDL mouse forwarding bookkeeping (same scheme as Zalith's CallbackBridge).
    private var mouseX = 0f
    private var mouseY = 0f
    private var sMouseButtonState = 0

    @Keep
    @JvmStatic
    fun onGraphicOutput() {
        listener?.onGraphicOutput()
    }

    @Keep
    @JvmStatic
    fun onGrabStateChanged(grabbed: Boolean) {
        listener?.onGrabStateChanged(grabbed)
    }

    @Keep
    @JvmStatic
    fun onCursorShapeChanged(shape: Int) {
        listener?.onCursorShapeChanged(shape)
    }

    @Keep
    @JvmStatic
    fun onDirectInputEnable() {
        listener?.onDirectInputEnable()
    }

    @Keep
    @JvmStatic
    fun accessAndroidClipboard(type: Int, data: String?): String? = listener?.accessAndroidClipboard(type, data)

    /**
     * Called from JNI (sdl_hook.c / SDL_InitSubSystem hook and
     * nativeNotifyLauncher) on the Dalvik VM. The listener gets the first
     * chance to consume it; otherwise the built-in SDL integration handler runs.
     */
    @Keep
    @JvmStatic
    fun notifyLauncher(type: Int, action: IntArray?): Boolean {
        val l = listener
        if (l != null) {
            val handled = try {
                l.notifyLauncher(type, action)
            } catch (t: Throwable) {
                Log.w(TAG, "listener.notifyLauncher failed", t)
                false
            }
            if (handled) return true
        }
        return handleLauncherNotification(type, action)
    }

    /**
     * Built-in SDL launcher integration (Zalith Launcher 2's notifyLauncher SDL
     * branch): loads SDL3/SDL2, sets up JNI, enables the SDL path and binds the
     * already registered SDLSurface.
     *
     * @return true when the notification was consumed
     */
    @Keep
    @JvmStatic
    fun handleLauncherNotification(type: Int, action: IntArray?): Boolean {
        if (action == null || action.isEmpty()) {
            Log.w(TAG, "Launcher notification has no action (type=$type)")
            return false
        }
        if (type == NOTIF_TYPE_SDL) {
            if (action[0] == ACTION_INIT_LAUNCHER_INTEGRATION) {
                if (!SdlBridge.markSdlInitialized()) {
                    return true
                }
                try {
                    Log.i(TAG, "Loading SDL3")
                    System.loadLibrary("SDL3")
                    Log.i(TAG, "Loading SDL2")
                    System.loadLibrary("SDL2")
                    Log.i(TAG, "Setting up SDL JNI")
                    SdlBridge.setupJNI()
                    Log.i(TAG, "Binding SDL surface")
                    SdlBridge.sdlEnabled = true
                    SDLActivity.getSDLSurface()?.let { surface ->
                        surface.surfaceChanged()
                        if (windowWidth > 0 && windowHeight > 0) {
                            surface.nativeResize(windowWidth, windowHeight)
                        }
                    }
                    Log.i(TAG, "SDL support enabled")
                    return true
                } catch (t: Throwable) {
                    SdlBridge.sdlEnabled = false
                    SdlBridge.clearSdlInitialized()
                    Log.e(TAG, "SDL launcher integration is unavailable", t)
                }
            }
            if (action[0] == ACTION_SEND_TEXTBOX_RECT) {
                // Not needed for Minecraft 26.x: the IME rectangle stays managed by
                // SdlImeController rather than by the game's SDL_SetTextInputArea call.
            }
        }
        return false
    }

    /** Updates the logical window size and forwards it to the GLFW bridge. */
    @Keep
    @JvmStatic
    fun sendUpdateWindowSize(w: Int, h: Int) {
        windowWidth = w
        windowHeight = h
        try {
            nativeSendScreenSize(w, h)
        } catch (t: Throwable) {
            // The native bridge may not be registered yet if called before ZLBridge loads.
            Log.w(TAG, "nativeSendScreenSize unavailable: ${t.message}")
        }
    }

    // ---------------------------------------------------------------------------------
    // Input forwarding (native GLFW bridge + SDL3 when the SDL path is enabled)
    // ---------------------------------------------------------------------------------

    @Keep
    @JvmStatic
    fun sendCursorPos(x: Float, y: Float) {
        mouseX = x
        mouseY = y
        nativeSendCursorPos(x, y)
        if (!SdlBridge.sdlEnabled) return
        try {
            // Absolute cursor position for SDL's Android mouse handler (relative = false).
            SDLActivity.onNativeMouse(
                sMouseButtonState,
                MotionEvent.ACTION_HOVER_MOVE,
                x,
                y,
                false,
            )
        } catch (_: Throwable) {
        }
    }

    @Keep
    @JvmStatic
    fun sendCursorDelta(x: Float, y: Float) {
        mouseX += x
        mouseY += y
        nativeSendCursorPos(mouseX, mouseY)
        if (!SdlBridge.sdlEnabled) return
        try {
            SDLActivity.onNativeMouse(sMouseButtonState, MotionEvent.ACTION_MOVE, x, y, true)
        } catch (_: Throwable) {
        }
    }

    @Keep
    @JvmStatic
    fun sendKeycode(keycode: Int, keychar: Char, scancode: Int, modifiers: Int, isDown: Boolean) {
        if (keycode > GLFW_KEY_UNKNOWN && keycode <= GLFW_KEY_LAST) {
            nativeSendKey(keycode, scancode, if (isDown) 1 else 0, modifiers)
        }
        if (isDown && !Character.isISOControl(keychar)) {
            nativeSendCharMods(keychar, modifiers)
            nativeSendChar(keychar)
        }
        if (!SdlBridge.sdlEnabled) return
        val androidKeycode = SdlKeycodes.getSdlAndroidKeycode(keycode)
        if (androidKeycode == KeyEvent.KEYCODE_UNKNOWN) return
        try {
            if (isDown) {
                SDLActivity.onNativeKeyDown(androidKeycode)
                // SDL3 does not synthesize SDL_EVENT_TEXT_INPUT from the key event; only
                // plain character keys that are not Ctrl shortcuts are sent as text.
                if (isTextEventChar(keychar, modifiers) && SDLActivity.isSDLTextInputActive()) {
                    SDLActivity.onNativeTextInput(keychar.toString())
                }
            } else {
                SDLActivity.onNativeKeyUp(androidKeycode)
            }
        } catch (_: Throwable) {
        }
    }

    @Keep
    @JvmStatic
    fun sendKeyPress(keyCode: Int, scancode: Int, modifiers: Int, status: Boolean) {
        sendKeycode(keyCode, '\u0000', scancode, modifiers, status)
    }

    @Keep
    @JvmStatic
    fun sendKeyPress(keyCode: Int, status: Boolean) {
        sendKeyPress(keyCode, 0, 0, status)
    }

    private fun isTextEventChar(keychar: Char, modifiers: Int): Boolean {
        if (Character.isISOControl(keychar)) return false
        return (modifiers and GLFW_MOD_CONTROL) == 0
    }

    @Keep
    @JvmStatic
    fun sendChar(keychar: Char) {
        nativeSendChar(keychar)
        if (!SdlBridge.sdlEnabled) return
        if (isTextEventChar(keychar, 0) && SDLActivity.isSDLTextInputActive()) {
            try {
                SDLActivity.onNativeTextInput(keychar.toString())
            } catch (_: Throwable) {
            }
        }
    }

    @Keep
    @JvmStatic
    fun sendChar(keychar: Char, modifiers: Int) {
        if (!Character.isISOControl(keychar)) {
            nativeSendCharMods(keychar, modifiers)
            nativeSendChar(keychar)
        }
        if (!SdlBridge.sdlEnabled) return
        if (isTextEventChar(keychar, modifiers) && SDLActivity.isSDLTextInputActive()) {
            try {
                SDLActivity.onNativeTextInput(keychar.toString())
            } catch (_: Throwable) {
            }
        }
    }

    @Keep
    @JvmStatic
    fun sendMouseButton(button: Int, isDown: Boolean) {
        sendMouseButton(button, 0, isDown)
    }

    @Keep
    @JvmStatic
    fun sendMouseButton(button: Int, modifiers: Int, isDown: Boolean) {
        nativeSendMouseButton(button, if (isDown) 1 else 0, modifiers)
        if (!SdlBridge.sdlEnabled) return
        // GLFW button index -> Android motion button bitmask (0 left, 1 right, 2 middle,
        // 3 back, 4 forward). SDL's Android mouse handler expects the button state mask.
        val androidButton = when (button) {
            0 -> MotionEvent.BUTTON_PRIMARY
            1 -> MotionEvent.BUTTON_SECONDARY
            2 -> MotionEvent.BUTTON_TERTIARY
            4 -> MotionEvent.BUTTON_BACK
            3 -> MotionEvent.BUTTON_FORWARD
            else -> -1
        }
        if (androidButton == -1) return
        if (isDown) {
            sMouseButtonState = sMouseButtonState or androidButton
        } else {
            sMouseButtonState = sMouseButtonState and androidButton.inv()
        }
        try {
            // Sync the pointer position first so SDL's button event lands at the cursor.
            SDLActivity.onNativeMouse(
                sMouseButtonState,
                MotionEvent.ACTION_HOVER_MOVE,
                mouseX,
                mouseY,
                false,
            )
            SDLActivity.onNativeMouse(
                sMouseButtonState,
                if (isDown) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_UP,
                mouseX,
                mouseY,
                false,
            )
        } catch (_: Throwable) {
        }
    }

    @Keep
    @JvmStatic
    fun sendScroll(xoffset: Double, yoffset: Double) {
        nativeSendScroll(xoffset, yoffset)
        if (!SdlBridge.sdlEnabled) return
        try {
            SDLActivity.onNativeMouse(0, MotionEvent.ACTION_SCROLL, xoffset.toFloat(), yoffset.toFloat(), false)
        } catch (_: Throwable) {
        }
    }

    @Keep
    @JvmStatic
    fun resetInputState() {
        try {
            nativeResetInputState()
        } catch (_: Throwable) {
        }
        if (SdlBridge.sdlEnabled && sMouseButtonState != 0) {
            try {
                SDLActivity.onNativeMouse(0, MotionEvent.ACTION_UP, mouseX, mouseY, false)
            } catch (_: Throwable) {
            }
        }
        sMouseButtonState = 0
    }

    /** Clears SDL-side mouse/button bookkeeping (called by SdlBridge.reset). */
    @JvmStatic
    fun clearSdlBridgeState() {
        sMouseButtonState = 0
    }

    // Implemented in egl_bridge.c of libpojavexec (exported as
    // Java_org_lwjgl_glfw_CallbackBridge_getCurrentFps): current frame rate of the game window.
    @Keep @JvmStatic external fun getCurrentFps(): Int

    // Input entry points registered by the native runtime (input_bridge_v3.c
    // `noncritical_fcns` / `critical_fcns`). The game's LWJGL-Android CallbackBridge
    // drives them; the helpers above wrap them for SDL forwarding.
    @Keep @JvmStatic external fun nativeSetUseInputStackQueue(useStackQueue: Boolean)
    @Keep @JvmStatic external fun nativeSendChar(ch: Char): Boolean
    @Keep @JvmStatic external fun nativeSendCharMods(ch: Char, mods: Int): Boolean
    @Keep @JvmStatic external fun nativeSendKey(key: Int, scanCode: Int, action: Int, mods: Int)
    @Keep @JvmStatic external fun nativeSendCursorPos(x: Float, y: Float)
    @Keep @JvmStatic external fun nativeSendMouseButton(button: Int, action: Int, mods: Int)
    @Keep @JvmStatic external fun nativeResetInputState()
    @Keep @JvmStatic external fun nativeSendScroll(x: Double, y: Double)
    @Keep @JvmStatic external fun nativeSendScreenSize(width: Int, height: Int)
}
