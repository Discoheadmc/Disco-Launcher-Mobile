package com.discocock.launcher.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * Bridges physical keyboard and gamepad events to the game's input layer
 * ([GameInput]):
 *  - keyboard keys and gamepad buttons -> GLFW keys (+ text chars on key down)
 *  - left analog stick -> WASD, D-pad hat -> arrow keys
 *  - right analog stick -> relative virtual cursor movement
 */
class HardwareInput {

    private val holder = GameInput.Holder()
    private var cursorX: Float? = null
    private var cursorY: Float? = null

    /** Handles a hardware key event. Returns `true` if it was consumed by the game. */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        // Leave system keys to the platform.
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_BACK
        ) {
            return false
        }

        val down = when (event.action) {
            KeyEvent.ACTION_DOWN -> true
            KeyEvent.ACTION_UP -> false
            else -> return false
        }

        // Gamepad buttons with dedicated actions.
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_X -> {
                holder.button(GameInput.MOUSE_LEFT, down) // Kaz
                return true
            }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                holder.button(GameInput.MOUSE_RIGHT, down) // Kullan
                return true
            }
            KeyEvent.KEYCODE_BUTTON_R1 -> {
                holder.key(KEY_LEFT_SHIFT, down) // Eğil
                return true
            }
        }

        // Gamepad face/start/select buttons.
        HardwareKeymap.glfwKeyForButton(keyCode)?.let { glfw ->
            holder.key(glfw, down)
            return true
        }

        // Physical keyboard keys.
        HardwareKeymap.glfwKeyOf(keyCode)?.let { glfw ->
            holder.key(glfw, down)
            if (down) {
                val ch = event.unicodeChar
                if (ch >= 32 && ch != 127) GameInput.char(ch)
            }
            return true
        }

        return false
    }

    /** Handles an analog controller motion event. Returns `true` if consumed. */
    fun onMotionEvent(event: MotionEvent, width: Int, height: Int): Boolean {
        if (event.action != MotionEvent.ACTION_MOVE) return false
        if (!isFromController(event)) return false

        // Left analog stick -> WASD.
        val lx = event.getAxisValue(MotionEvent.AXIS_X)
        val ly = event.getAxisValue(MotionEvent.AXIS_Y)
        holder.key(KEY_A, lx < -STICK_WALK_THRESHOLD)
        holder.key(KEY_D, lx > STICK_WALK_THRESHOLD)
        holder.key(KEY_W, ly < -STICK_WALK_THRESHOLD)
        holder.key(KEY_S, ly > STICK_WALK_THRESHOLD)

        // D-pad hat -> arrow keys (same GLFW codes as KEYCODE_DPAD_*).
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        holder.key(KEY_LEFT, hatX < -HAT_THRESHOLD)
        holder.key(KEY_RIGHT, hatX > HAT_THRESHOLD)
        holder.key(KEY_UP, hatY < -HAT_THRESHOLD)
        holder.key(KEY_DOWN, hatY > HAT_THRESHOLD)

        // Right analog stick -> relative virtual cursor movement.
        val rx = deadzone(event.getAxisValue(MotionEvent.AXIS_Z), STICK_LOOK_THRESHOLD)
        val ry = deadzone(event.getAxisValue(MotionEvent.AXIS_RZ), STICK_LOOK_THRESHOLD)
        if (rx != 0f || ry != 0f) {
            val maxX = (width - 1).coerceAtLeast(0).toFloat()
            val maxY = (height - 1).coerceAtLeast(0).toFloat()
            var cx = cursorX ?: (width / 2f).also { cursorX = it }
            var cy = cursorY ?: (height / 2f).also { cursorY = it }
            cx = (cx + rx * CURSOR_SPEED).coerceIn(0f, maxX)
            cy = (cy + ry * CURSOR_SPEED).coerceIn(0f, maxY)
            cursorX = cx
            cursorY = cy
            GameInput.cursorPos(cx, cy)
        }

        return true
    }

    /** Releases all held keys/buttons and recenters the virtual cursor on next use. */
    fun reset() {
        holder.releaseAll()
        cursorX = null
        cursorY = null
    }

    private fun isFromController(event: MotionEvent): Boolean {
        val source = event.source
        return event.isFromSource(InputDevice.SOURCE_GAMEPAD) ||
            event.isFromSource(InputDevice.SOURCE_JOYSTICK) ||
            (source and InputDevice.SOURCE_CLASS_JOYSTICK) != 0
    }

    private fun deadzone(value: Float, threshold: Float): Float =
        if (value > threshold || value < -threshold) value else 0f

    private companion object {
        // GLFW key codes not exposed by GameInput.
        const val KEY_LEFT = 263
        const val KEY_RIGHT = 262
        const val KEY_UP = 265
        const val KEY_DOWN = 264
        const val KEY_LEFT_SHIFT = 340
        const val KEY_W = 87
        const val KEY_A = 65
        const val KEY_S = 83
        const val KEY_D = 68

        const val STICK_WALK_THRESHOLD = 0.35f
        const val STICK_LOOK_THRESHOLD = 0.15f
        const val HAT_THRESHOLD = 0.5f
        const val CURSOR_SPEED = 18f
    }
}
