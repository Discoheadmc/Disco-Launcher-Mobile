package com.discocock.launcher.input

import android.view.KeyEvent

/**
 * Translates Android hardware key events into the GLFW key codes that
 * [GameInput] forwards to the game's native input bridge.
 */
object HardwareKeymap {

    /** Android keyboard key code -> GLFW key code, or `null` if unmapped. */
    fun glfwKeyOf(androidKeyCode: Int): Int? = when (androidKeyCode) {
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 65 + (androidKeyCode - KeyEvent.KEYCODE_A)
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> 48 + (androidKeyCode - KeyEvent.KEYCODE_0)
        in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> 290 + (androidKeyCode - KeyEvent.KEYCODE_F1)
        KeyEvent.KEYCODE_SPACE -> 32
        KeyEvent.KEYCODE_ENTER -> 257
        KeyEvent.KEYCODE_DEL -> 259
        KeyEvent.KEYCODE_TAB -> 258
        KeyEvent.KEYCODE_ESCAPE -> 256
        KeyEvent.KEYCODE_DPAD_UP -> 265
        KeyEvent.KEYCODE_DPAD_DOWN -> 264
        KeyEvent.KEYCODE_DPAD_LEFT -> 263
        KeyEvent.KEYCODE_DPAD_RIGHT -> 262
        KeyEvent.KEYCODE_SHIFT_LEFT -> 340
        KeyEvent.KEYCODE_SHIFT_RIGHT -> 344
        KeyEvent.KEYCODE_CTRL_LEFT -> 341
        KeyEvent.KEYCODE_CTRL_RIGHT -> 345
        KeyEvent.KEYCODE_ALT_LEFT -> 342
        KeyEvent.KEYCODE_ALT_RIGHT -> 346
        KeyEvent.KEYCODE_MINUS -> 45
        KeyEvent.KEYCODE_EQUALS -> 61
        KeyEvent.KEYCODE_LEFT_BRACKET -> 91
        KeyEvent.KEYCODE_RIGHT_BRACKET -> 93
        KeyEvent.KEYCODE_BACKSLASH -> 92
        KeyEvent.KEYCODE_SEMICOLON -> 59
        KeyEvent.KEYCODE_APOSTROPHE -> 39
        KeyEvent.KEYCODE_COMMA -> 44
        KeyEvent.KEYCODE_PERIOD -> 46
        KeyEvent.KEYCODE_SLASH -> 47
        KeyEvent.KEYCODE_GRAVE -> 96
        else -> null
    }

    /**
     * Gamepad button key code -> GLFW key code, or `null` if unmapped.
     * D-pad buttons fall through to [glfwKeyOf]. Buttons with special
     * behaviour (X/Y/R1) are handled in [HardwareInput].
     */
    fun glfwKeyForButton(androidKeyCode: Int): Int? = when (androidKeyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> 32       // SPACE (zıpla)
        KeyEvent.KEYCODE_BUTTON_B -> 69       // E (envanter)
        KeyEvent.KEYCODE_BUTTON_START -> 256  // ESCAPE (oyun menüsü)
        KeyEvent.KEYCODE_BUTTON_SELECT -> 258 // TAB (oyuncu listesi)
        else -> null
    }
}
