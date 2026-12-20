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
 * Originally from PojavLauncher (GPL-3.0)
 */

package com.discocock.launcher.game.input;

import androidx.annotation.Keep;
import dalvik.annotation.optimization.CriticalNative;

/**
 * Probe used by {@code input_bridge_v3.c} ({@code tryCriticalNative}) to detect
 * whether the ART runtime supports {@code @CriticalNative} input calls.
 * The native method is registered at runtime via {@code RegisterNatives}.
 */
@Keep
public class CriticalNativeTest {
    @Keep
    @CriticalNative
    public static native void testCriticalNative(int arg0, int arg1);

    @Keep
    public static void invokeTest() {
        // Intentionally does not call the @CriticalNative probe: the runtime then
        // registers the regular (non-critical) input entry points, which work with
        // the shim's plain native declarations below.
    }
}
