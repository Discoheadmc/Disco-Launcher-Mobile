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

import androidx.annotation.Keep

/**
 * Standalone SDL integration bridge. The four native methods below match the
 * exported {@code Java_com_discocock_launcher_game_sdl_SdlBridge_*} symbols in
 * {@code input_bridge_v3.c} and talk to libSDL3.so through dlopen.
 */
@Keep
object SdlBridge {
    /** Whether the SDL render path is selected for the running instance. */
    @Keep
    @JvmStatic
    @Volatile
    var sdlEnabled: Boolean = false

    /** Initializes SDL gamepad/joystick/event subsystems for controller input. */
    @Keep
    @JvmStatic
    external fun initializeControllerSubsystems()

    /** True when SDL3 owns an active primary window and renders the game. */
    @Keep
    @JvmStatic
    external fun isSdlRenderActive(): Boolean

    /**
     * Asks SDL to start/stop text input on its primary window. Returns true
     * when the request was accepted by SDL's main-thread dispatcher.
     */
    @Keep
    @JvmStatic
    external fun setNativeTextInputActive(active: Boolean): Boolean

    /** True when SDL currently considers text input active on its window. */
    @Keep
    @JvmStatic
    external fun isNativeTextInputActive(): Boolean
}
