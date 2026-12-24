package com.discocock.launcher.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/**
 * Interactive 3D preview of a Minecraft player skin (and optional cape) rendered
 * with OpenGL ES 2.0 inside a [GLSurfaceView].
 *
 * The GL surface is translucent (no background is painted by GL); the Compose
 * content behind the view stays visible. The model spins slowly on a turntable,
 * pauses while dragged (horizontal = yaw, vertical = pitch, clamped), and a
 * double tap resets the view angles.
 *
 * [skinFile] / [capeFile] may be null or missing; a procedural default skin is
 * used when no valid skin PNG can be decoded. Legacy 64x32 skins are expanded
 * to the modern 64x64 layout before upload.
 */
@Composable
fun SkinPreview3D(
    skinFile: File?,
    capeFile: File?,
    slim: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val renderer = remember { SkinRenderer3D() }
    val glView = remember(context, renderer) {
        SkinGLSurfaceView(context, renderer).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            holder.setFormat(PixelFormat.TRANSLUCENT)
            // The surface must sit on top of the window with a translucent pixel
            // format so transparent GL pixels blend with the Compose background
            // drawn underneath (the default behind-window order punches a hole in
            // the window and hides sibling Compose content).
            setZOrderOnTop(true)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.onPause()
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier,
        update = { view ->
            // Re-evaluated by AndroidView's snapshot observer whenever the
            // skin/cape file or slim flag changes.
            if (renderer.setSkin(skinFile, capeFile, slim)) {
                view.queueEvent { renderer.applyPending() }
            }
        },
    )
}

// ---------------------------------------------------------------------------
// GLSurfaceView with drag + double-tap handling
// ---------------------------------------------------------------------------

private class SkinGLSurfaceView(
    context: Context,
    private val renderer: SkinRenderer3D,
) : GLSurfaceView(context) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var moved = false
    private var downTime = 0L
    private var lastTapTime = 0L

    init {
        isClickable = true
        isFocusable = true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                moved = false
                downTime = SystemClock.uptimeMillis()
                renderer.onDragStart()
                parent?.requestDisallowInterceptTouchEvent(true)
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastX
                val dy = event.y - lastY
                lastX = event.x
                lastY = event.y
                if (!moved && hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()) > touchSlop) {
                    moved = true
                }
                if (dx != 0f || dy != 0f) {
                    renderer.onDrag(dx, dy)
                }
            }

            MotionEvent.ACTION_UP -> {
                renderer.onDragEnd()
                val now = SystemClock.uptimeMillis()
                if (!moved && now - downTime < 300L) {
                    if (now - lastTapTime < 350L) {
                        renderer.resetView()
                        lastTapTime = 0L
                    } else {
                        lastTapTime = now
                    }
                } else {
                    lastTapTime = 0L
                }
                parent?.requestDisallowInterceptTouchEvent(false)
            }

            MotionEvent.ACTION_CANCEL -> {
                renderer.onDragEnd()
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}

// ---------------------------------------------------------------------------
// Renderer
// ---------------------------------------------------------------------------

private class SkinRenderer3D : GLSurfaceView.Renderer {

    // ---- Cross-thread request state (written on UI thread, read on GL thread)
    @Volatile
    private var reqVersion = 0

    @Volatile
    private var reqSkinPath: String? = null

    @Volatile
    private var reqCapePath: String? = null

    @Volatile
    private var reqSlim = false

    // UI-thread only: change detection keys.
    private var uiSkinKey: String? = null
    private var uiCapeKey: String? = null
    private var uiSlim: Boolean? = null

    // ---- GL-thread only state
    private var appliedVersion = -1
    private var loadedSlim = false
    private var pendingSkinBitmap: Bitmap? = null
    private var pendingCapeBitmap: Bitmap? = null
    private var texturesDirty = true
    private var uploadedOnce = false
    private var skinTexId = 0
    private var capeTexId = 0

    private var program = 0
    private var uMvpLoc = -1
    private var uTexLoc = -1
    private var projection = Mat4.identity()
    private var cameraDistance = 64f

    private val classicBody: FloatBuffer = toFloatBuffer(SkinMesh.buildBody(slim = false))
    private val slimBody: FloatBuffer = toFloatBuffer(SkinMesh.buildBody(slim = true))
    private val capeBuffer: FloatBuffer = toFloatBuffer(SkinMesh.buildCape())

    // ---- Shared view state (touch thread <-> GL thread)
    private val viewLock = Any()
    private var yaw = DEFAULT_YAW
    private var pitch = DEFAULT_PITCH
    private var dragging = false
    private var lastFrameNs = 0L

    /**
     * Called from the UI thread whenever the preview inputs may have changed.
     * Returns true when the request actually differs from the last one, in
     * which case the caller should schedule [applyPending] on the GL thread.
     */
    fun setSkin(skinFile: File?, capeFile: File?, slimModel: Boolean): Boolean {
        val skinPath = skinFile?.takeIf { it.isFile }?.absolutePath
        val skinKey = skinPath?.let { path ->
            val f = File(path)
            "$path|${f.lastModified()}|${f.length()}"
        }
        val capePath = capeFile?.takeIf { it.isFile }?.absolutePath
        val capeKey = capePath?.let { path ->
            val f = File(path)
            "$path|${f.lastModified()}|${f.length()}"
        }
        if (skinKey == uiSkinKey && capeKey == uiCapeKey && uiSlim == slimModel) return false
        uiSkinKey = skinKey
        uiCapeKey = capeKey
        uiSlim = slimModel
        reqSkinPath = skinPath
        reqCapePath = capePath
        reqSlim = slimModel
        reqVersion += 1
        return true
    }

    /**
     * Runs on the GL thread (via `GLSurfaceView.queueEvent`). Only decodes
     * bitmaps; the GL texture upload happens on the next [onDrawFrame] when a
     * context is guaranteed to exist.
     */
    fun applyPending() {
        val version = reqVersion
        if (version == appliedVersion) return
        appliedVersion = version
        val skinPath = reqSkinPath
        val capePath = reqCapePath
        loadedSlim = reqSlim
        val newSkin = SkinTextures.loadSkin(skinPath?.let(::File))
        val newCape = capePath?.let(::File)?.let { SkinTextures.loadCape(it) }
        pendingSkinBitmap?.recycle()
        pendingCapeBitmap?.recycle()
        pendingSkinBitmap = newSkin
        pendingCapeBitmap = newCape
        texturesDirty = true
    }

    // ---- Touch entry points (UI thread)

    fun onDragStart() {
        synchronized(viewLock) { dragging = true }
    }

    fun onDrag(dx: Float, dy: Float) {
        synchronized(viewLock) {
            yaw = wrapAngle(yaw + dx * DRAG_YAW_DEG_PER_PX)
            pitch = (pitch + dy * DRAG_PITCH_DEG_PER_PX).coerceIn(MIN_PITCH, MAX_PITCH)
        }
    }

    fun onDragEnd() {
        synchronized(viewLock) { dragging = false }
    }

    fun resetView() {
        synchronized(viewLock) {
            yaw = DEFAULT_YAW
            pitch = DEFAULT_PITCH
        }
    }

    // ---- GLSurfaceView.Renderer

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_BLEND)

        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        uMvpLoc = if (program != 0) GLES20.glGetUniformLocation(program, "uMvp") else -1
        uTexLoc = if (program != 0) GLES20.glGetUniformLocation(program, "uTex") else -1

        // A new EGL context invalidates every GL object; reload on next frame.
        skinTexId = 0
        capeTexId = 0
        uploadedOnce = false
        texturesDirty = true
        appliedVersion = -1
        synchronized(viewLock) { lastFrameNs = 0L }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = if (height > 0) width.toFloat() / height.toFloat() else 1f
        val halfTan = tan(Math.toRadians(FOV_Y_DEGREES / 2.0)).toFloat()
        // Fit the 32px tall model vertically and a ~23px wide envelope (arms +
        // rotated cape) horizontally for the current aspect ratio.
        val distForHeight = 17.5f / halfTan
        val distForWidth = 11.5f / (halfTan * aspect.coerceAtLeast(0.05f))
        val dist = maxOf(distForHeight, distForWidth) * 1.04f
        cameraDistance = dist
        val near = (dist - 26f).coerceAtLeast(1f)
        val far = dist + 48f
        projection = Mat4.perspective(FOV_Y_DEGREES, aspect, near, far)
    }

    override fun onDrawFrame(gl: GL10?) {
        // Safety net: if the queued event did not run yet (or the context was
        // just recreated), pick up pending skin/cape inputs here.
        applyPending()
        if (texturesDirty || !uploadedOnce) uploadPendingTextures()

        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (program == 0 || skinTexId == 0) return

        val yawNow: Float
        val pitchNow: Float
        synchronized(viewLock) {
            val now = System.nanoTime()
            if (!dragging && lastFrameNs != 0L) {
                val dt = ((now - lastFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.1f)
                yaw = wrapAngle(yaw + AUTO_SPIN_DEG_PER_SEC * dt)
            }
            lastFrameNs = now
            yawNow = yaw
            pitchNow = pitch
        }

        // P * T(0,0,-dist) * Rx(pitch) * Ry(yaw)
        val turntable = Mat4.multiply(
            Mat4.translate(0f, 0f, -cameraDistance),
            Mat4.multiply(Mat4.rotateX(pitchNow), Mat4.rotateY(yawNow)),
        )
        val mvp = Mat4.multiply(projection, turntable)

        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(uTexLoc, 0)
        GLES20.glEnableVertexAttribArray(ATTRIB_POSITION)
        GLES20.glEnableVertexAttribArray(ATTRIB_TEXCOORD)

        // Body
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, skinTexId)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvp, 0)
        drawBuffer(if (loadedSlim) slimBody else classicBody, BODY_VERTEX_COUNT)

        // Cape: hangs from the shoulders, rotated ~10 degrees outward around
        // the pivot at the top-back of the body.
        if (capeTexId != 0) {
            val capeModel = Mat4.multiply(Mat4.translate(0f, 8f, -2f), Mat4.rotateX(10f))
            val capeMvp = Mat4.multiply(mvp, capeModel)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, capeTexId)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, capeMvp, 0)
            drawBuffer(capeBuffer, CAPE_VERTEX_COUNT)
        }

        GLES20.glDisableVertexAttribArray(ATTRIB_POSITION)
        GLES20.glDisableVertexAttribArray(ATTRIB_TEXCOORD)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glUseProgram(0)
    }

    // ---- Helpers (GL thread)

    private fun uploadPendingTextures() {
        val skin = pendingSkinBitmap ?: SkinTextures.defaultSkin()
        skinTexId = uploadTexture(skin, skinTexId)
        if (pendingSkinBitmap != null) pendingSkinBitmap = null
        if (!skin.isRecycled) skin.recycle()

        val cape = pendingCapeBitmap
        if (cape != null) {
            capeTexId = uploadTexture(cape, capeTexId)
            pendingCapeBitmap = null
            cape.recycle()
        } else if (capeTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(capeTexId), 0)
            capeTexId = 0
        }

        texturesDirty = false
        uploadedOnce = true
    }

    private fun uploadTexture(bitmap: Bitmap, existingId: Int): Int {
        val id = if (existingId != 0) {
            existingId
        } else {
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            ids[0]
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        return id
    }

    private fun drawBuffer(buffer: FloatBuffer, vertexCount: Int) {
        buffer.position(0)
        GLES20.glVertexAttribPointer(ATTRIB_POSITION, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)
        buffer.position(3)
        GLES20.glVertexAttribPointer(ATTRIB_TEXCOORD, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        buffer.position(0)
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glBindAttribLocation(prog, ATTRIB_POSITION, "aPos")
        GLES20.glBindAttribLocation(prog, ATTRIB_TEXCOORD, "aUv")
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (status[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private companion object {
        const val ATTRIB_POSITION = 0
        const val ATTRIB_TEXCOORD = 1
        const val FOV_Y_DEGREES = 32f
        const val DEFAULT_YAW = -22f
        const val DEFAULT_PITCH = 10f
        const val MIN_PITCH = -25f
        const val MAX_PITCH = 25f
        const val AUTO_SPIN_DEG_PER_SEC = 18f
        const val DRAG_YAW_DEG_PER_PX = 0.45f
        const val DRAG_PITCH_DEG_PER_PX = 0.25f

        fun toFloatBuffer(data: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(data.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(data)
                    position(0)
                }

        fun wrapAngle(degrees: Float): Float {
            var d = (degrees + 180f) % 360f
            if (d < 0f) d += 360f
            return d - 180f
        }
    }
}

private const val VERTEX_SHADER = """
uniform mat4 uMvp;
attribute vec3 aPos;
attribute vec2 aUv;
varying vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = uMvp * vec4(aPos, 1.0);
}
"""

private const val FRAGMENT_SHADER = """
precision mediump float;
uniform sampler2D uTex;
varying vec2 vUv;
void main() {
    vec4 color = texture2D(uTex, vUv);
    if (color.a < 0.05) {
        discard;
    }
    gl_FragColor = color;
}
"""

// ---------------------------------------------------------------------------
// Mesh (Minecraft player model, 1 unit = 1/16 block; total height 32 units)
// ---------------------------------------------------------------------------

private const val FLOATS_PER_VERTEX = 5
private const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4
private const val VERTS_PER_BOX = 36
private const val BODY_VERTEX_COUNT = 6 * VERTS_PER_BOX
private const val CAPE_VERTEX_COUNT = VERTS_PER_BOX

private object SkinMesh {

    /**
     * Model space: +Y up, +Z = character front, -X = character's right side.
     * Feet at y=-16, head top at y=+16.
     */
    fun buildBody(slim: Boolean): FloatArray {
        val out = ArrayList<Float>(BODY_VERTEX_COUNT * FLOATS_PER_VERTEX)
        // Head: 8x8x8, uv (0,0)
        addBox(out, 0f, 12f, 0f, 8f, 8f, 8f, 0f, 0f)
        // Body: 8x12x4, uv (16,16)
        addBox(out, 0f, 2f, 0f, 8f, 12f, 4f, 16f, 16f)
        // Arms: classic 4x12x4, slim 3x12x4
        val armWidth = if (slim) 3f else 4f
        val armX = 4f + armWidth / 2f
        // Right arm (-X): uv (40,16)
        addBox(out, -armX, 2f, 0f, armWidth, 12f, 4f, 40f, 16f)
        // Left arm (+X): uv (40,48)
        addBox(out, armX, 2f, 0f, armWidth, 12f, 4f, 40f, 48f)
        // Right leg (-2): 4x12x4, uv (0,16)
        addBox(out, -2f, -10f, 0f, 4f, 12f, 4f, 0f, 16f)
        // Left leg (+2): 4x12x4, uv (16,48)
        addBox(out, 2f, -10f, 0f, 4f, 12f, 4f, 16f, 48f)
        return out.toFloatArray()
    }

    /**
     * Cape 10x16x1 in pivot-local coordinates: top edge at y=0, z in [-1,0]
     * (hangs behind the body once translated to the shoulder pivot).
     */
    fun buildCape(): FloatArray {
        val out = ArrayList<Float>(CAPE_VERTEX_COUNT * FLOATS_PER_VERTEX)
        addBox(out, 0f, -8f, -0.5f, 10f, 16f, 1f, 0f, 0f)
        return out.toFloatArray()
    }

    /**
     * Adds a box using the standard 64x64 Minecraft box-UV layout:
     * top (u+d, v, w, d), bottom (u+d+w, v, w, d), right (u, v+d, d, h),
     * front (u+d, v+d, w, h), left (u+d+w, v+d, d, h), back (u+d+w+d, v+d, w, h).
     */
    private fun addBox(
        out: MutableList<Float>,
        cx: Float,
        cy: Float,
        cz: Float,
        w: Float,
        h: Float,
        d: Float,
        tu: Float,
        tv: Float,
    ) {
        val hx = w / 2f
        val hy = h / 2f
        val hz = d / 2f

        val topU = tu + d
        val topV = tv
        val botU = tu + d + w
        val botV = tv
        val rightU = tu
        val rightV = tv + d
        val frontU = tu + d
        val frontV = tv + d
        val leftU = tu + d + w
        val leftV = tv + d
        val backU = tu + d + w + d
        val backV = tv + d

        fun face(
            tlx: Float, tly: Float, tlz: Float,
            trx: Float, trY: Float, trz: Float,
            brx: Float, brY: Float, brz: Float,
            blx: Float, blY: Float, blz: Float,
            u0: Float, v0: Float, uw: Float, vh: Float,
        ) {
            val uL = u0 / 64f
            val uR = (u0 + uw) / 64f
            val vT = v0 / 64f
            val vB = (v0 + vh) / 64f

            fun put(x: Float, y: Float, z: Float, u: Float, v: Float) {
                out.add(cx + x)
                out.add(cy + y)
                out.add(cz + z)
                out.add(u)
                out.add(v)
            }

            // Two triangles: TL, BL, BR and TL, BR, TR.
            put(tlx, tly, tlz, uL, vT)
            put(blx, blY, blz, uL, vB)
            put(brx, brY, brz, uR, vB)
            put(tlx, tly, tlz, uL, vT)
            put(brx, brY, brz, uR, vB)
            put(trx, trY, trz, uR, vT)
        }

        // Front (+Z): left-to-right in texture = -X to +X.
        face(-hx, hy, hz, hx, hy, hz, hx, -hy, hz, -hx, -hy, hz, frontU, frontV, w, h)
        // Back (-Z): viewed from behind, left-to-right in texture = +X to -X.
        face(hx, hy, -hz, -hx, hy, -hz, -hx, -hy, -hz, hx, -hy, -hz, backU, backV, w, h)
        // Right (-X): viewed from -X, texture left edge = back (-Z), right edge = front (+Z).
        face(-hx, hy, -hz, -hx, hy, hz, -hx, -hy, hz, -hx, -hy, -hz, rightU, rightV, d, h)
        // Left (+X): viewed from +X, texture left edge = front (+Z), right edge = back (-Z).
        face(hx, hy, hz, hx, hy, -hz, hx, -hy, -hz, hx, -hy, hz, leftU, leftV, d, h)
        // Top (+Y): texture u along +X, v increasing toward the front (+Z).
        face(-hx, hy, -hz, hx, hy, -hz, hx, hy, hz, -hx, hy, hz, topU, topV, w, d)
        // Bottom (-Y): texture u along +X, v increasing toward the back (-Z).
        face(-hx, -hy, hz, hx, -hy, hz, hx, -hy, -hz, -hx, -hy, -hz, botU, botV, w, d)
    }
}

// ---------------------------------------------------------------------------
// Texture preparation (runs on GL thread inside queueEvent / onDrawFrame)
// ---------------------------------------------------------------------------

private object SkinTextures {
    private const val W = 64
    private const val H = 64

    private val SKIN = 0xFFC08E6E.toInt()
    private val SKIN_SHADE = 0xFFA87A5C.toInt()
    private val HAIR = 0xFF3A281C.toInt()
    private val SHIRT = 0xFF2BA7A0.toInt()
    private val PANTS = 0xFF3E4CA8.toInt()
    private val SHOE = 0xFF4B4642.toInt()
    private val EYE_WHITE = 0xFFF2F2F2.toInt()
    private val EYE_IRIS = 0xFF4A3F9C.toInt()
    private val MOUTH = 0xFF6B4634.toInt()

    /** Procedural Steve-like 64x64 skin used when no valid PNG is available. */
    fun defaultSkin(): Bitmap {
        val px = IntArray(W * H)

        fun rect(x: Int, y: Int, w: Int, h: Int, color: Int) {
            val x0 = x.coerceAtLeast(0)
            val y0 = y.coerceAtLeast(0)
            val x1 = (x + w).coerceAtMost(W)
            val y1 = (y + h).coerceAtMost(H)
            for (yy in y0 until y1) {
                val row = yy * W
                for (xx in x0 until x1) px[row + xx] = color
            }
        }

        // Head (uv origin 0,0)
        rect(8, 0, 8, 8, HAIR)               // top
        rect(16, 0, 8, 8, SKIN)              // bottom
        rect(0, 8, 8, 8, SKIN)               // right
        rect(0, 8, 8, 2, HAIR)
        rect(16, 8, 8, 8, SKIN)              // left
        rect(16, 8, 8, 2, HAIR)
        rect(24, 8, 8, 8, SKIN)              // back
        rect(24, 8, 8, 3, HAIR)
        rect(8, 8, 8, 8, SKIN)               // front
        rect(8, 8, 8, 2, HAIR)
        rect(9, 12, 1, 1, EYE_WHITE)
        rect(10, 12, 1, 1, EYE_IRIS)
        rect(13, 12, 1, 1, EYE_IRIS)
        rect(14, 12, 1, 1, EYE_WHITE)
        rect(11, 13, 2, 1, SKIN_SHADE)
        rect(10, 14, 4, 1, MOUTH)

        // Body (uv origin 16,16)
        rect(20, 16, 8, 4, SHIRT)            // top
        rect(28, 16, 8, 4, PANTS)            // bottom
        rect(16, 20, 4, 12, SHIRT)           // right
        rect(20, 20, 8, 12, SHIRT)           // front
        rect(22, 20, 4, 1, SKIN)             // neck
        rect(28, 20, 4, 12, SHIRT)           // left
        rect(32, 20, 8, 12, SHIRT)           // back

        // Arms: paint the union of classic (w=4) and slim (w=3) layout so the
        // default texture stays consistent for either model.
        paintArm(::rect, 40, 16)
        paintArm(::rect, 40, 48)

        // Legs
        paintLeg(::rect, 0, 16)
        paintLeg(::rect, 16, 48)

        return Bitmap.createBitmap(px, W, H, Bitmap.Config.ARGB_8888)
    }

    private fun paintArm(rect: (Int, Int, Int, Int, Int) -> Unit, tu: Int, tv: Int) {
        rect(tu + 4, tv, 4, 4, SHIRT)        // top (covers classic 4px and slim 3px)
        rect(tu + 8, tv, 4, 4, SKIN)         // bottom
        rect(tu, tv + 4, 16, 12, SKIN)       // all four side strips
        rect(tu, tv + 4, 16, 4, SHIRT)       // short sleeve at the shoulder end
    }

    private fun paintLeg(rect: (Int, Int, Int, Int, Int) -> Unit, tu: Int, tv: Int) {
        rect(tu + 4, tv, 4, 4, PANTS)        // top
        rect(tu + 8, tv, 4, 4, SHOE)         // bottom
        rect(tu, tv + 4, 16, 12, PANTS)      // all four side strips
        rect(tu, tv + 13, 16, 3, SHOE)       // shoes along the bottom 3 rows
    }

    /** Bounds-checked decode: rejects giant images and downsamples before allocating pixels. */
    private fun decodeBounded(file: File, maxDim: Int = 256): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        if (bounds.outWidth > maxDim || bounds.outHeight > maxDim) return null
        var sample = 1
        while (bounds.outWidth / sample > 128 || bounds.outHeight / sample > 128) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
    }

    /** Decodes [file] or falls back to [defaultSkin]. Returned bitmap is a fresh 64x64 ARGB_8888 copy. */
    fun loadSkin(file: File?): Bitmap {
        val decoded = if (file != null && file.isFile) decodeBounded(file) else null
        if (decoded == null) return defaultSkin()
        return try {
            normalizeSkin(decoded)
        } catch (e: Exception) {
            defaultSkin()
        } finally {
            runCatching { if (!decoded.isRecycled) decoded.recycle() }
        }
    }

    /**
     * Converts any decoded skin image into a 64x64 ARGB_8888 bitmap.
     * Legacy 64x32 skins (height < 64) get their right arm/leg blocks copied
     * into the left arm/leg slots of the modern layout.
     */
    private fun normalizeSkin(source: Bitmap): Bitmap {
        val sw = source.width
        val sh = source.height
        require(sw > 0 && sh > 0) { "Empty skin bitmap" }
        val target = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(target)
        val paint = Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
            isDither = false
        }
        if (sh < H) {
            // Legacy layout: upper half is valid, lower half is empty.
            canvas.drawBitmap(source, Rect(0, 0, sw, sh), Rect(0, 0, W, 32), paint)
            val sx = sw / 64f
            val sy = sh / 32f
            // Right leg block (0,16,16,16) -> left leg block (16,48,16,16)
            val legSrc = Rect(
                (0 * sx).toInt(),
                (16 * sy).toInt(),
                (16 * sx).toInt(),
                (32 * sy).toInt(),
            )
            canvas.drawBitmap(source, legSrc, Rect(16, 48, 32, 64), paint)
            // Right arm block (40,16,16,16) -> left arm block (40,48,16,16)
            val armSrc = Rect(
                (40 * sx).toInt(),
                (16 * sy).toInt(),
                (56 * sx).toInt(),
                (32 * sy).toInt(),
            )
            canvas.drawBitmap(source, armSrc, Rect(40, 48, 56, 64), paint)
        } else {
            canvas.drawBitmap(source, Rect(0, 0, sw, sh), Rect(0, 0, W, H), paint)
        }
        return target
    }

    /** Decodes a cape PNG into the top-left of a 64x64 sheet, or returns null. */
    fun loadCape(file: File?): Bitmap? {
        if (file == null || !file.isFile) return null
        val decoded = decodeBounded(file) ?: return null
        return try {
            val sw = decoded.width
            val sh = decoded.height
            if (sw <= 0 || sh <= 0) {
                null
            } else {
                val target = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(target)
                val paint = Paint().apply {
                    isFilterBitmap = false
                    isAntiAlias = false
                    isDither = false
                }
                val src = Rect(0, 0, sw, sh)
                when {
                    // Standard 64x32 (or 64x64) cape sheet: copy 1:1.
                    sw == 64 -> canvas.drawBitmap(decoded, src, Rect(0, 0, 64, sh.coerceAtMost(H)), paint)
                    // Cropped 22x17 cape.png: keep the standard 64x32 UV origin.
                    sw == 22 && sh == 17 -> canvas.drawBitmap(decoded, src, Rect(0, 0, 22, 17), paint)
                    else -> canvas.drawBitmap(decoded, src, Rect(0, 0, 64, 32), paint)
                }
                target
            }
        } catch (e: Exception) {
            null
        } finally {
            runCatching { if (!decoded.isRecycled) decoded.recycle() }
        }
    }
}

// ---------------------------------------------------------------------------
// Minimal column-major 4x4 matrix helpers
// ---------------------------------------------------------------------------

private object Mat4 {
    fun identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f,
    )

    /** Returns a * b. */
    fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val r = FloatArray(16)
        for (col in 0..3) {
            for (row in 0..3) {
                var sum = 0f
                for (k in 0..3) {
                    sum += a[k * 4 + row] * b[col * 4 + k]
                }
                r[col * 4 + row] = sum
            }
        }
        return r
    }

    fun translate(x: Float, y: Float, z: Float): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        x, y, z, 1f,
    )

    fun rotateX(degrees: Float): FloatArray {
        val rad = degrees * (PI / 180.0)
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, c, s, 0f,
            0f, -s, c, 0f,
            0f, 0f, 0f, 1f,
        )
    }

    fun rotateY(degrees: Float): FloatArray {
        val rad = degrees * (PI / 180.0)
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return floatArrayOf(
            c, 0f, -s, 0f,
            0f, 1f, 0f, 0f,
            s, 0f, c, 0f,
            0f, 0f, 0f, 1f,
        )
    }

    fun scale(s: Float): FloatArray = floatArrayOf(
        s, 0f, 0f, 0f,
        0f, s, 0f, 0f,
        0f, 0f, s, 0f,
        0f, 0f, 0f, 1f,
    )

    fun perspective(fovYDegrees: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = (1.0 / tan(fovYDegrees * (PI / 360.0))).toFloat()
        val a = if (aspect > 0f) aspect else 1f
        return floatArrayOf(
            f / a, 0f, 0f, 0f,
            0f, f, 0f, 0f,
            0f, 0f, (far + near) / (near - far), -1f,
            0f, 0f, (2f * far * near) / (near - far), 0f,
        )
    }
}
