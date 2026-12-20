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

package com.discocock.launcher.bridge

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.Keep

/**
 * Minimal implementation of the static callbacks invoked from native code
 * ({@code awt_bridge.c}: openLink, querySystemClipboard, putClipboardData;
 * {@code stdio_is.c}: jvmExit).
 */
@Keep
object ZLNativeInvoker {
    private const val TAG = "ZLNativeInvoker"
    private const val CLIP_LABEL = "DiscoLauncher"

    /**
     * Application (or Activity) context used for clipboard access. Must be set
     * by the host before the game runtime starts; null disables clipboard I/O.
     */
    @Keep
    @Volatile
    var appContext: Context? = null

    /**
     * Invoked from native code right before the runtime performs a clean
     * process exit. The game Activity/host can observe this to finish itself.
     */
    @Keep
    @Volatile
    var exitListener: ((Int, Boolean) -> Unit)? = null

    @Keep
    @JvmStatic
    fun openLink(link: String) {
        // Kept as a safe no-op: opening arbitrary links from the game runtime
        // is intentionally disabled in Disco Launcher.
        Log.i(TAG, "openLink ignored: $link")
    }

    @Keep
    @JvmStatic
    fun querySystemClipboard() {
        try {
            val context = appContext ?: return
            val mainHandler = Handler(Looper.getMainLooper())
            mainHandler.post {
                try {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clipData = clipboard?.primaryClip
                    val text = if (clipData != null && clipData.itemCount > 0) {
                        clipData.getItemAt(0).text?.toString()
                    } else {
                        null
                    }
                    if (text != null) {
                        ZLBridge.clipboardReceived(text, "plain")
                    } else {
                        ZLBridge.clipboardReceived(null, null)
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "querySystemClipboard failed", t)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "querySystemClipboard dispatch failed", t)
        }
    }

    @Keep
    @JvmStatic
    fun putClipboardData(data: String, mimeType: String) {
        try {
            val context = appContext ?: return
            val mainHandler = Handler(Looper.getMainLooper())
            mainHandler.post {
                try {
                    val clipData = when (mimeType) {
                        "text/plain" -> ClipData.newPlainText(CLIP_LABEL, data)
                        "text/html" -> ClipData.newHtmlText(CLIP_LABEL, data, data)
                        else -> null
                    }
                    if (clipData != null) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(clipData)
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "putClipboardData failed", t)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "putClipboardData dispatch failed", t)
        }
    }

    @Keep
    @JvmStatic
    fun jvmExit(exitCode: Int, isSignal: Boolean) {
        // Never throw across the JNI boundary: native code does not clear
        // pending exceptions after calling this method.
        try {
            val listener = exitListener
            exitListener = null
            if (listener != null) {
                listener.invoke(exitCode, isSignal)
            } else {
                Log.i(TAG, "jvmExit code=$exitCode isSignal=$isSignal (no listener)")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "exitListener threw", t)
        }
    }
}
