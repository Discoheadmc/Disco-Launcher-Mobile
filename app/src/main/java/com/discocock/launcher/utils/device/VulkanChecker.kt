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

package com.discocock.launcher.utils.device

import android.util.Log
import androidx.annotation.Keep

/** Log callback matching the {@code log(String, String)} method invoked by JNI. */
@Keep
fun interface VulkanLogCallback {
    fun log(level: String, message: String)
}

/**
 * Bridge for {@code libvulkan_check.so} ({@code vulkan_checker.c}).
 * Exposes native methods with the exact names/signatures expected by the
 * exported {@code Java_com_discocock_launcher_utils_device_VulkanChecker_*}
 * symbols.
 */
@Keep
object VulkanChecker {
    private const val TAG = "VulkanChecker"

    init {
        try {
            System.loadLibrary("vulkan_check")
            nativeSetLogCallback(VulkanLogCallback { level, message ->
                when (level) {
                    "INFO" -> Log.i(TAG, message)
                    "WARN" -> Log.w(TAG, message)
                    "ERROR" -> Log.e(TAG, message)
                    else -> Log.d(TAG, message)
                }
            })
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load vulkan_check library", t)
        }
    }

    /**
     * Probes Vulkan capabilities. Pass [useCustomDriver] = true together with
     * a driver directory/lib/gpu id to try a custom Vulkan driver first.
     * Returns null when Vulkan is unavailable or loading failed.
     */
    fun checkCapabilities(
        useCustomDriver: Boolean = false,
        nativeDir: String? = null,
        driverLib: String? = null,
        driverGpu: String? = null,
        cacheDir: String? = null
    ): VulkanCapabilities? {
        return try {
            nativeCheckVulkan(useCustomDriver, nativeDir, driverLib, driverGpu, cacheDir)
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "Native Vulkan check method not found", e)
            null
        } catch (t: Throwable) {
            Log.e(TAG, "Native Vulkan check failed", t)
            null
        }
    }

    /** Replaces (or with null clears) the native log callback. */
    fun setLogCallback(callback: VulkanLogCallback?) {
        try {
            nativeSetLogCallback(callback)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to set Vulkan log callback", t)
        }
    }

    @Keep
    @JvmStatic
    external fun nativeSetLogCallback(callback: VulkanLogCallback?)

    @Keep
    @JvmStatic
    external fun nativeCheckVulkan(
        useCustomDriver: Boolean,
        nativeDir: String?,
        driverLib: String?,
        driverGpu: String?,
        cacheDir: String?
    ): VulkanCapabilities?
}
