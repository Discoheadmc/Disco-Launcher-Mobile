package com.discocock.launcher.input

import org.lwjgl.glfw.CallbackBridge

/**
 * Input bridge for the in-process game: forwards touch/HUD events to the
 * LWJGL-Android GLFW layer through libpojavexec's registered native methods
 * (see input_bridge_v3.c), and to SDL3 when the SDL render path is active
 * (see [CallbackBridge]). Key codes are GLFW key codes.
 */
object GameInput {

    // GLFW key codes
    const val KEY_SPACE = 32
    const val KEY_1 = 49
    const val KEY_A = 65
    const val KEY_D = 68
    const val KEY_E = 69
    const val KEY_Q = 81
    const val KEY_S = 83
    const val KEY_T = 84
    const val KEY_W = 87
    const val KEY_ESCAPE = 256
    const val KEY_ENTER = 257
    const val KEY_TAB = 258
    const val KEY_F3 = 292
    const val KEY_LEFT_SHIFT = 340
    const val KEY_LEFT_CONTROL = 341

    // GLFW mouse buttons
    const val MOUSE_LEFT = 0
    const val MOUSE_RIGHT = 1
    const val MOUSE_MIDDLE = 2

    fun cursorPos(x: Float, y: Float) {
        runCatching { CallbackBridge.sendCursorPos(x, y) }
    }

    /** Relative mouse movement (camera look while the game has grabbed the cursor). */
    fun cursorDelta(dx: Float, dy: Float) {
        runCatching { CallbackBridge.sendCursorDelta(dx, dy) }
    }

    fun mouseButton(button: Int, pressed: Boolean) {
        runCatching { CallbackBridge.sendMouseButton(button, pressed) }
    }

    fun key(code: Int, pressed: Boolean) {
        runCatching { CallbackBridge.sendKeyPress(code, 0, 0, pressed) }
    }

    fun char(codePoint: Int) {
        runCatching { CallbackBridge.sendChar(codePoint.toChar()) }
    }

    fun scroll(dx: Double, dy: Double) {
        runCatching { CallbackBridge.sendScroll(dx, dy) }
    }

    fun fps(): Int = runCatching { CallbackBridge.getCurrentFps() }.getOrDefault(0)

    /** Tracks which keys/buttons are currently held so press/release pairs stay balanced. */
    class Holder {
        private val held = HashSet<Int>()

        fun key(code: Int, down: Boolean) {
            if (down) {
                if (held.add(code)) GameInput.key(code, true)
            } else if (held.remove(code)) {
                GameInput.key(code, false)
            }
        }

        fun button(button: Int, down: Boolean) {
            if (down) {
                if (held.add(1000 + button)) GameInput.mouseButton(button, true)
            } else if (held.remove(1000 + button)) {
                GameInput.mouseButton(button, false)
            }
        }

        fun releaseAll() {
            for (id in held.toList()) {
                if (id >= 1000) GameInput.mouseButton(id - 1000, false) else GameInput.key(id, false)
            }
            held.clear()
        }
    }
}
