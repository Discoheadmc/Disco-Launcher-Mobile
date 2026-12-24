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

import android.app.Activity
import android.content.Context
import android.hardware.input.InputManager
import android.util.Log
import android.view.InputDevice
import android.view.Surface
import android.view.ViewGroup
import androidx.annotation.Keep
import androidx.annotation.MainThread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.libsdl.app.HIDDeviceManager
import org.libsdl.app.SDL
import org.libsdl.app.SDLActivity
import org.libsdl.app.SDLControllerManager
import org.libsdl.app.SDLSurface
import org.lwjgl.glfw.CallbackBridge
import java.lang.ref.WeakReference

/**
 * Owns the SDL3 launcher integration shared by the Dalvik-side launcher
 * (org.libsdl.app.*) and the game JVM bridge.
 *
 * Adapted from Zalith Launcher 2 (GPL-3.0), Copyright (C) 2025-2026 MovTery
 * and contributors. The four native methods below match the exported
 * {@code Java_com_discocock_launcher_game_sdl_SdlBridge_*} symbols in
 * {@code input_bridge_v3.c} and talk to libSDL3.so through dlopen.
 */
@Keep
object SdlBridge {
    private const val TAG = "SdlBridge"

    private val _enabled = MutableStateFlow(false)
    val enabled = _enabled.asStateFlow()

    private val _composeFocus = MutableStateFlow(0)
    val composeFocus = _composeFocus.asStateFlow()

    private var activityRef: WeakReference<Activity>? = null
    private var layoutRef: WeakReference<ViewGroup>? = null
    private var currentSurface: Surface? = null

    /** Source object that registered [currentSurface] (the TextureView SurfaceTexture). */
    private var currentSource: Any? = null

    /** Bumped on every surface registration, used by lifecycle observers. */
    private var surfaceGeneration = 0L
    private var jniReady = false
    private var sdlInitialized = false

    /** HID manager is created once per process; its receiver must outlive a game session. */
    @Volatile
    private var hidAcquired = false

    @Volatile
    private var inputListenerRegistered = false

    @JvmStatic
    @Synchronized
    fun setupJNI(): Boolean {
        if (jniReady) {
            return true
        }
        SDL.setupJNI()
        jniReady = true

        acquireHIDDeviceManager()

        // Sync the device list right after JNI is ready: SDL's Android backend scans are
        // throttled and survive SDL_Quit, so already connected controllers (or stale
        // entries from a previous session) may otherwise be missed. Differences are
        // reported as hotplug events, which Controlify needs for initial discovery.
        val devicesSynced = SDLControllerManager.pollInputDevicesSafely("jni-setup")
        Log.i(TAG, "Input devices synced after SDL JNI setup: $devicesSynced")
        return true
    }

    /**
     * Creates SDL's HID device manager (USB/Bluetooth hotplug broadcasts, hidapi
     * channel). SDLActivity normally does this in onCreate, which this project does
     * not run, so it is created manually once JNI is ready.
     */
    private fun acquireHIDDeviceManager() {
        if (hidAcquired) return
        if (!SDLActivity.nativeIsHIDAPIEnabled()) return
        val context = SDL.getContext() ?: return
        hidAcquired = true
        try {
            HIDDeviceManager.acquire(context)
            Log.i(TAG, "HIDDeviceManager acquired, USB/BT hotplug monitoring enabled")
        } catch (t: Throwable) {
            Log.w(TAG, "HIDDeviceManager acquire failed", t)
        }
    }

    /** Registers a system input-device listener so controller hotplugs sync SDL's list. */
    private fun registerInputDeviceListener(context: Context) {
        if (inputListenerRegistered) return
        val inputManager = context.getSystemService(InputManager::class.java) ?: return
        inputListenerRegistered = true

        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) {
                syncInputDevices("added", deviceId)
            }

            override fun onInputDeviceRemoved(deviceId: Int) {
                syncInputDevices("removed", deviceId)
            }

            override fun onInputDeviceChanged(deviceId: Int) {
                syncInputDevices("changed", deviceId)
            }
        }
        inputManager.registerInputDeviceListener(listener, null)
    }

    private fun syncInputDevices(action: String, deviceId: Int) {
        if (!sdlEnabled) return
        val device = InputDevice.getDevice(deviceId)
        if (device != null && !device.isGamepadDevice()) return

        Log.i(TAG, "Input device $action: ${device?.descriptor ?: deviceId}")
        if (action == "removed") {
            SDLControllerManager.removeInputDeviceSafely(action, deviceId)
        } else {
            SDLControllerManager.pollInputDevicesSafely(action)
        }
    }

    private fun InputDevice.isGamepadDevice(): Boolean {
        val sources = sources
        return (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    @JvmStatic
    @Synchronized
    fun markSdlInitialized(): Boolean {
        if (sdlInitialized) return false
        sdlInitialized = true
        return true
    }

    @JvmStatic
    @Synchronized
    fun clearSdlInitialized() {
        sdlInitialized = false
    }

    /** Whether the SDL render path is selected for the running instance. */
    @Keep
    @JvmStatic
    @Volatile
    var sdlEnabled: Boolean = false
        set(value) {
            field = value
            _enabled.value = value
        }

    /** Whether SDL-requested IME show requests should be honored (always on here). */
    @JvmStatic
    fun getSdlImeAutoShowEnabled(): Boolean = true

    @JvmStatic
    @MainThread
    fun prepareSurface(activity: Activity, surface: Surface, layout: ViewGroup?, source: Any? = null) {
        activityRef = WeakReference(activity)
        layoutRef = WeakReference(layout)
        currentSurface = surface
        currentSource = source
        surfaceGeneration++

        registerInputDeviceListener(activity)

        if (SDLActivity.getSDLSurface() == null) {
            SDL.initialize()
            SDL.setContext(activity)
            SDLActivity.externalInitialize(SDLSurface(activity), layout, surface)
        } else {
            SDLSurface.setNativeSurface(surface)
        }
    }

    @JvmStatic
    @MainThread
    fun registerSurface(activity: Activity, surface: Surface, layout: ViewGroup?) {
        activityRef = WeakReference(activity)
        layoutRef = WeakReference(layout)
        currentSurface = surface
    }

    @JvmStatic
    fun requestComposeFocus() {
        _composeFocus.update { it + 1 }
    }

    @JvmStatic
    @MainThread
    fun beginSurfaceDestroy(source: Any?, surface: Surface?): Boolean {
        return source != null && currentSource === source && surface != null && currentSurface === surface
    }

    @JvmStatic
    @MainThread
    fun unregisterSurface(surface: Surface?) {
        if (surface != null && currentSurface === surface) {
            currentSurface = null
            currentSource = null
        }
    }

    /**
     * Updates the logical window size and, when the SDL surface is active, pushes the
     * new size into SDL (same sequence as Zalith Launcher's refreshWindowSize).
     */
    @JvmStatic
    fun updateSurfaceSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        CallbackBridge.sendUpdateWindowSize(width, height)
        if (!sdlEnabled) return
        SDLActivity.getSDLSurface()?.let { surface ->
            surface.surfaceChanged()
            surface.nativeResize(width, height)
        }
    }

    @JvmStatic
    @MainThread
    @Synchronized
    fun reset() {
        currentSurface = null
        currentSource = null
        surfaceGeneration = 0L
        activityRef = null
        layoutRef = null
        jniReady = false
        sdlInitialized = false
        sdlEnabled = false
        CallbackBridge.clearSdlBridgeState()
        SDLSurface.clearNativeSurface()
        SDL.initialize()
    }

    /** Initializes SDL gamepad/joystick/event subsystems for controller input. */
    @Keep
    @JvmStatic
    external fun initializeControllerSubsystems()

    /**
     * True when SDL3 owns an active primary window and renders the game
     * (SDL render path, MC 26.3+). False when only the controller subsystem
     * initialized SDL (e.g. MC 26.2 with Controlify), where input still uses GLFW.
     */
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

    /**
     * Pushes an SDL_EVENT_WINDOW_RESIZED for the primary SDL window with the real surface size.
     * Needed once after the game's window exists: SDL's Android backend overrides the requested
     * window size at creation without emitting a resize event, which leaves Minecraft's logical
     * window size at the requested default and breaks mouse coordinate mapping.
     */
    @Keep
    @JvmStatic
    external fun pushWindowSize(width: Int, height: Int): Boolean
}
