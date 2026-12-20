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

package com.oracle.dalvik;

import androidx.annotation.Keep;

/**
 * Entry point exported by {@code jre_launcher.c}
 * ({@code Java_com_oracle_dalvik_VMLauncher_launchJVM}). The package name is
 * intentionally kept as {@code com.oracle.dalvik}.
 */
@Keep
public class VMLauncher {
    /**
     * Launches the OpenJDK JVM in-process with the given launch arguments.
     * Loaded from {@code libpojavexec.so} (or the library exporting the symbol).
     *
     * @param args JVM command line arguments (program name first)
     * @return the JVM exit/launch result code
     */
    @Keep
    public static native int launchJVM(String[] args);
}
