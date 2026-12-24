/*
 * Disco Launcher Mobile
 * Copyright (C) 2026 Discoheadmc
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 *
 * Portions derived from Zalith Launcher 2 (GPL-3.0)
 * Copyright (C) 2025-2026 MovTery and contributors
 */

package com.discocock.launcher.game.sdl

import android.view.KeyEvent

/**
 * GLFW keycode -> Android keycode translation for SDL3's
 * `SDLActivity.onNativeKeyDown/Up` callbacks.
 *
 * Ported from Zalith Launcher 2's `EfficientAndroidLWJGLKeycode.getSdlAndroidKeycode`
 * (itself modified from PojavLauncher). Only the GLFW -> Android direction is kept,
 * because the launcher HUD/physical keyboard only need to feed SDL.
 */
object SdlKeycodes {
    private const val GLFW_KEY_UNKNOWN = 0
    private const val GLFW_KEY_2 = 50
    private const val GLFW_KEY_3 = 51
    private const val GLFW_KEY_ESCAPE = 256
    private const val GLFW_KEY_DELETE = 261
    private const val GLFW_KEY_HOME = 268
    private const val GLFW_KEY_END = 269
    private const val GLFW_KEY_KP_DECIMAL = 330
    private const val GLFW_KEY_KP_ADD = 334
    private const val GLFW_KEY_KP_ENTER = 335
    private const val GLFW_KEY_KP_EQUAL = 336
    private const val GLFW_KEY_LEFT_SUPER = 343
    private const val GLFW_KEY_RIGHT_SUPER = 347
    private const val GLFW_KEY_MENU = 348

    // GLFW key codes (only the constants referenced by the translation table).
    private const val K_SPACE = 32
    private const val K_APOSTROPHE = 39
    private const val K_COMMA = 44
    private const val K_MINUS = 45
    private const val K_PERIOD = 46
    private const val K_SLASH = 47
    private const val K_0 = 48
    private const val K_1 = 49
    private const val K_2 = 50
    private const val K_3 = 51
    private const val K_4 = 52
    private const val K_5 = 53
    private const val K_6 = 54
    private const val K_7 = 55
    private const val K_8 = 56
    private const val K_9 = 57
    private const val K_SEMICOLON = 59
    private const val K_EQUAL = 61
    private const val K_A = 65
    private const val K_B = 66
    private const val K_C = 67
    private const val K_D = 68
    private const val K_E = 69
    private const val K_F = 70
    private const val K_G = 71
    private const val K_H = 72
    private const val K_I = 73
    private const val K_J = 74
    private const val K_K = 75
    private const val K_L = 76
    private const val K_M = 77
    private const val K_N = 78
    private const val K_O = 79
    private const val K_P = 80
    private const val K_Q = 81
    private const val K_R = 82
    private const val K_S = 83
    private const val K_T = 84
    private const val K_U = 85
    private const val K_V = 86
    private const val K_W = 87
    private const val K_X = 88
    private const val K_Y = 89
    private const val K_Z = 90
    private const val K_LEFT_BRACKET = 91
    private const val K_BACKSLASH = 92
    private const val K_RIGHT_BRACKET = 93
    private const val K_GRAVE_ACCENT = 96
    private const val K_ESCAPE = 256
    private const val K_ENTER = 257
    private const val K_TAB = 258
    private const val K_BACKSPACE = 259
    private const val K_INSERT = 260
    private const val K_DELETE = 261
    private const val K_RIGHT = 262
    private const val K_LEFT = 263
    private const val K_DOWN = 264
    private const val K_UP = 265
    private const val K_PAGE_UP = 266
    private const val K_PAGE_DOWN = 267
    private const val K_HOME = 268
    private const val K_END = 269
    private const val K_CAPS_LOCK = 280
    private const val K_SCROLL_LOCK = 281
    private const val K_NUM_LOCK = 282
    private const val K_PRINT_SCREEN = 283
    private const val K_PAUSE = 284
    private const val K_F1 = 290
    private const val K_F2 = 291
    private const val K_F3 = 292
    private const val K_F4 = 293
    private const val K_F5 = 294
    private const val K_F6 = 295
    private const val K_F7 = 296
    private const val K_F8 = 297
    private const val K_F9 = 298
    private const val K_F10 = 299
    private const val K_F11 = 300
    private const val K_F12 = 301
    private const val K_KP_0 = 320
    private const val K_KP_1 = 321
    private const val K_KP_2 = 322
    private const val K_KP_3 = 323
    private const val K_KP_4 = 324
    private const val K_KP_5 = 325
    private const val K_KP_6 = 326
    private const val K_KP_7 = 327
    private const val K_KP_8 = 328
    private const val K_KP_9 = 329
    private const val K_KP_DECIMAL = 330
    private const val K_KP_DIVIDE = 331
    private const val K_KP_MULTIPLY = 332
    private const val K_KP_SUBTRACT = 333
    private const val K_KP_ADD = 334
    private const val K_KP_ENTER = 335
    private const val K_KP_EQUAL = 336
    private const val K_LEFT_SHIFT = 340
    private const val K_LEFT_CONTROL = 341
    private const val K_LEFT_ALT = 342
    private const val K_LEFT_SUPER = 343
    private const val K_RIGHT_SHIFT = 344
    private const val K_RIGHT_CONTROL = 345
    private const val K_RIGHT_ALT = 346
    private const val K_RIGHT_SUPER = 347
    private const val K_MENU = 348

    // Insertion order matches Zalith's table: linear search returns the first
    // GLFW match, so the first Android keycode listed for a GLFW value wins.
    private val ANDROID_KEYCODES = intArrayOf(
        KeyEvent.KEYCODE_UNKNOWN, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3,
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_7,
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_POUND,
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_D,
        KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_G, KeyEvent.KEYCODE_H,
        KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_J, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_L,
        KeyEvent.KEYCODE_M, KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_P,
        KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_T,
        KeyEvent.KEYCODE_U, KeyEvent.KEYCODE_V, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_X,
        KeyEvent.KEYCODE_Y, KeyEvent.KEYCODE_Z,
        KeyEvent.KEYCODE_COMMA, KeyEvent.KEYCODE_PERIOD,
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT,
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT,
        KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_GRAVE, KeyEvent.KEYCODE_MINUS,
        KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_LEFT_BRACKET, KeyEvent.KEYCODE_RIGHT_BRACKET,
        KeyEvent.KEYCODE_BACKSLASH, KeyEvent.KEYCODE_SEMICOLON, KeyEvent.KEYCODE_APOSTROPHE,
        KeyEvent.KEYCODE_SLASH, KeyEvent.KEYCODE_AT, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
        KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_FORWARD_DEL,
        KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT,
        KeyEvent.KEYCODE_CAPS_LOCK, KeyEvent.KEYCODE_SCROLL_LOCK,
        KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT,
        KeyEvent.KEYCODE_SYSRQ, KeyEvent.KEYCODE_BREAK,
        KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END, KeyEvent.KEYCODE_INSERT,
        KeyEvent.KEYCODE_F1, KeyEvent.KEYCODE_F2, KeyEvent.KEYCODE_F3, KeyEvent.KEYCODE_F4,
        KeyEvent.KEYCODE_F5, KeyEvent.KEYCODE_F6, KeyEvent.KEYCODE_F7, KeyEvent.KEYCODE_F8,
        KeyEvent.KEYCODE_F9, KeyEvent.KEYCODE_F10, KeyEvent.KEYCODE_F11, KeyEvent.KEYCODE_F12,
        KeyEvent.KEYCODE_NUM_LOCK,
        KeyEvent.KEYCODE_NUMPAD_0, KeyEvent.KEYCODE_NUMPAD_1, KeyEvent.KEYCODE_NUMPAD_2,
        KeyEvent.KEYCODE_NUMPAD_3, KeyEvent.KEYCODE_NUMPAD_4, KeyEvent.KEYCODE_NUMPAD_5,
        KeyEvent.KEYCODE_NUMPAD_6, KeyEvent.KEYCODE_NUMPAD_7, KeyEvent.KEYCODE_NUMPAD_8,
        KeyEvent.KEYCODE_NUMPAD_9, KeyEvent.KEYCODE_NUMPAD_DIVIDE,
        KeyEvent.KEYCODE_NUMPAD_MULTIPLY, KeyEvent.KEYCODE_NUMPAD_SUBTRACT,
        KeyEvent.KEYCODE_NUMPAD_ADD, KeyEvent.KEYCODE_NUMPAD_DOT,
        KeyEvent.KEYCODE_NUMPAD_COMMA, KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_NUMPAD_EQUALS,
    )

    private val GLFW_KEYCODES = intArrayOf(
        GLFW_KEY_UNKNOWN, K_HOME, K_ESCAPE,
        K_0, K_1, K_2, K_3, K_4, K_5, K_6, K_7, K_8, K_9, K_3,
        K_UP, K_DOWN, K_LEFT, K_RIGHT,
        K_A, K_B, K_C, K_D, K_E, K_F, K_G, K_H, K_I, K_J, K_K, K_L, K_M, K_N, K_O, K_P,
        K_Q, K_R, K_S, K_T, K_U, K_V, K_W, K_X, K_Y, K_Z,
        K_COMMA, K_PERIOD,
        K_LEFT_ALT, K_RIGHT_ALT,
        K_LEFT_SHIFT, K_RIGHT_SHIFT,
        K_TAB, K_SPACE, K_ENTER, K_BACKSPACE, K_GRAVE_ACCENT, K_MINUS, K_EQUAL,
        K_LEFT_BRACKET, K_RIGHT_BRACKET, K_BACKSLASH, K_SEMICOLON, K_APOSTROPHE,
        K_SLASH, K_2, K_KP_ADD, K_MENU,
        K_PAGE_UP, K_PAGE_DOWN,
        K_ESCAPE, K_DELETE,
        K_LEFT_CONTROL, K_RIGHT_CONTROL,
        K_CAPS_LOCK, K_SCROLL_LOCK, K_LEFT_SUPER, K_RIGHT_SUPER, K_PRINT_SCREEN, K_PAUSE,
        K_HOME, K_END, K_INSERT,
        K_F1, K_F2, K_F3, K_F4, K_F5, K_F6, K_F7, K_F8, K_F9, K_F10, K_F11, K_F12,
        K_NUM_LOCK,
        K_KP_0, K_KP_1, K_KP_2, K_KP_3, K_KP_4, K_KP_5, K_KP_6, K_KP_7, K_KP_8, K_KP_9,
        K_KP_DIVIDE, K_KP_MULTIPLY, K_KP_SUBTRACT, K_KP_ADD, K_KP_DECIMAL, K_COMMA,
        K_KP_ENTER, K_KP_EQUAL,
    )

    /** Equivalent of Zalith's `EfficientAndroidLWJGLKeycode.getSdlAndroidKeycode`. */
    @JvmStatic
    fun getSdlAndroidKeycode(lwjglGlfwKeycode: Int): Int = when (lwjglGlfwKeycode) {
        GLFW_KEY_ESCAPE -> KeyEvent.KEYCODE_ESCAPE
        GLFW_KEY_HOME -> KeyEvent.KEYCODE_MOVE_HOME
        GLFW_KEY_END -> KeyEvent.KEYCODE_MOVE_END
        GLFW_KEY_KP_ADD -> KeyEvent.KEYCODE_NUMPAD_ADD
        GLFW_KEY_KP_DECIMAL -> KeyEvent.KEYCODE_NUMPAD_DOT
        GLFW_KEY_KP_ENTER -> KeyEvent.KEYCODE_NUMPAD_ENTER
        GLFW_KEY_DELETE -> KeyEvent.KEYCODE_FORWARD_DEL
        GLFW_KEY_KP_EQUAL -> KeyEvent.KEYCODE_NUMPAD_EQUALS
        GLFW_KEY_LEFT_SUPER -> KeyEvent.KEYCODE_META_LEFT
        GLFW_KEY_RIGHT_SUPER -> KeyEvent.KEYCODE_META_RIGHT
        GLFW_KEY_MENU -> KeyEvent.KEYCODE_MENU
        else -> getAndroidKeycode(lwjglGlfwKeycode)
    }

    @JvmStatic
    fun getAndroidKeycode(lwjglGlfwKeycode: Int): Int {
        if (lwjglGlfwKeycode == GLFW_KEY_2) return KeyEvent.KEYCODE_2
        if (lwjglGlfwKeycode == GLFW_KEY_3) return KeyEvent.KEYCODE_3
        for (i in GLFW_KEYCODES.indices) {
            if (GLFW_KEYCODES[i] == lwjglGlfwKeycode) return ANDROID_KEYCODES[i]
        }
        return KeyEvent.KEYCODE_UNKNOWN
    }
}
