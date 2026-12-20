/*
 * Disco Launcher Mobile — GPL-3.0 (see LICENSE)
 *
 * Android-side shim for `org.lwjgl.glfw.CallbackBridge`. The native runtime
 * (libpojavexec.so, derived from Zalith Launcher 2 / PojavLauncher, GPL-3.0)
 * looks this class up in the app class loader from JNI_OnLoad and calls its
 * static callbacks from the game JVM. The real LWJGL-Android fork classes live
 * on the game JVM's classpath; only these callbacks are needed on the Dalvik side.
 */

package org.lwjgl.glfw

import androidx.annotation.Keep

@Keep
object CallbackBridge {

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

    @Keep
    @JvmStatic
    fun notifyLauncher(type: Int, action: IntArray?): Boolean = listener?.notifyLauncher(type, action) ?: false

    // Implemented in egl_bridge.c of libpojavexec (exported as
    // Java_org_lwjgl_glfw_CallbackBridge_getCurrentFps): current frame rate of the game window.
    @Keep @JvmStatic external fun getCurrentFps(): Int

    // Input entry points registered by the native runtime (input_bridge_v3.c
    // `noncritical_fcns`). The game's LWJGL-Android CallbackBridge drives them.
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
