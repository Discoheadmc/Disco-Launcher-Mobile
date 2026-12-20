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

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.annotation.Keep
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Bridge called from {@code flite/flite_bridge.c}. The native flite shim
 * forwards narration requests to Android's [TextToSpeech] engine through the
 * static methods [init], [speak] and [cancel]. Uses [ZLNativeInvoker.appContext].
 */
@Keep
object FliteTts {
    private const val TAG = "FliteTts"
    private const val INIT_TIMEOUT_SECONDS = 2L
    private const val MAX_PENDING = 32

    private val lock = Any()
    private val pending = ArrayDeque<Pair<String, Float>>()
    private val utteranceCounter = AtomicLong(0L)

    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var initializing = false
    @Volatile
    private var ready = false
    @Volatile
    private var failed = false
    private var initLatch = CountDownLatch(1)
    private var workerThread: HandlerThread? = null

    private fun worker(): HandlerThread {
        var thread = workerThread
        if (thread == null) {
            thread = HandlerThread(TAG).apply { start() }
            workerThread = thread
        }
        return thread
    }

    /** Called from native before narration starts. Returns true if usable. */
    @Keep
    @JvmStatic
    fun init(): Boolean {
        val latch: CountDownLatch
        synchronized(lock) {
            when {
                ready -> return true
                failed -> return false
                initializing -> latch = initLatch
                else -> {
                    val context = ZLNativeInvoker.appContext ?: return false
                    initializing = true
                    val createdLatch = CountDownLatch(1)
                    initLatch = createdLatch
                    latch = createdLatch
                    val appCtx = context.applicationContext ?: context
                    Handler(worker().looper).post { createTts(appCtx, createdLatch) }
                }
            }
        }
        val arrived = try {
            latch.await(INIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            false
        }
        return if (arrived) ready else true
    }

    /** Called from native with a UTF-8 byte array. Returns 0 on queue, -1 on failure. */
    @Keep
    @JvmStatic
    fun speak(message: ByteArray, gain: Float): Float {
        val text = try {
            String(message, Charsets.UTF_8)
        } catch (_: Throwable) {
            return -1f
        }
        if (text.isBlank()) return -1f
        synchronized(lock) {
            if (failed) return -1f
            val instance = tts
            if (ready && instance != null) {
                enqueue(instance, text, gain)
            } else {
                pending.addLast(text to gain)
                while (pending.size > MAX_PENDING) pending.removeFirst()
            }
        }
        return 0f
    }

    /** Called from native to stop/flush pending narration. */
    @Keep
    @JvmStatic
    fun cancel() {
        synchronized(lock) { pending.clear() }
        try {
            tts?.stop()
        } catch (t: Throwable) {
            Log.w(TAG, "cancel failed", t)
        }
    }

    /** Optional cleanup hook for the host. */
    @Keep
    @JvmStatic
    fun shutdown() {
        val instance: TextToSpeech?
        synchronized(lock) {
            instance = tts
            tts = null
            pending.clear()
            initializing = false
            ready = false
            failed = false
            initLatch.countDown()
        }
        workerThread?.let { thread ->
            workerThread = null
            Handler(thread.looper).post {
                try {
                    instance?.shutdown()
                } catch (_: Throwable) {
                }
                thread.quitSafely()
            }
        } ?: try {
            instance?.shutdown()
        } catch (_: Throwable) {
        }
    }

    private fun createTts(context: Context, latch: CountDownLatch) {
        val ref = AtomicReference<TextToSpeech?>(null)
        try {
            val instance = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    synchronized(lock) {
                        if (initializing) {
                            ref.get()?.let { tts = it }
                            ready = true
                            initializing = false
                            tts?.let { drainPendingLocked(it) }
                        }
                    }
                    latch.countDown()
                } else {
                    Log.w(TAG, "TextToSpeech init failed: status=$status")
                    synchronized(lock) {
                        if (initializing) {
                            failed = true
                            initializing = false
                            pending.clear()
                        }
                    }
                    latch.countDown()
                }
            }
            ref.set(instance)
            synchronized(lock) {
                if (initializing) {
                    tts = instance
                } else if (ready) {
                    tts = instance
                    drainPendingLocked(instance)
                } else {
                    instance.shutdown()
                    return
                }
                instance.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {}
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        Log.w(TAG, "utterance failed: $utteranceId")
                    }
                })
            }
        } catch (t: Throwable) {
            Log.e(TAG, "TextToSpeech creation failed", t)
            synchronized(lock) {
                if (initializing) {
                    failed = true
                    initializing = false
                    pending.clear()
                }
            }
            latch.countDown()
        }
    }

    private fun drainPendingLocked(instance: TextToSpeech) {
        while (pending.isNotEmpty()) {
            val (text, gain) = pending.removeFirst()
            enqueue(instance, text, gain)
        }
    }

    private fun enqueue(instance: TextToSpeech, text: String, gain: Float) {
        val id = "disco-flite-${utteranceCounter.incrementAndGet()}"
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, gain.coerceIn(0f, 1f))
        }
        try {
            val result = instance.speak(text, TextToSpeech.QUEUE_ADD, params, id)
            if (result != TextToSpeech.SUCCESS) {
                Log.w(TAG, "speak enqueue failed: $id")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "speak failed", t)
        }
    }
}
