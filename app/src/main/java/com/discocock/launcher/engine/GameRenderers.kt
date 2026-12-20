package com.discocock.launcher.engine

/**
 * OpenGL renderer wrappers bundled with the app.
 *
 * Definitions mirror Zalith Launcher 2 (GPL-3.0, see NOTICE):
 * `game/renderer/renderers/{GL4ESRenderer,NGGL4ESRenderer,MobileGluesRenderer}.kt`.
 *
 * @param key stable id persisted in settings
 * @param rendererId value passed to the native layer via `POJAV_RENDERER`
 * @param library renderer `.so` name, preloaded and passed to LWJGL as `org.lwjgl.opengl.libname`
 * @param env extra environment variables required by this wrapper
 */
enum class GameRenderer(
    val key: String,
    val title: String,
    val summary: String,
    val rendererId: String,
    val library: String,
    val env: Map<String, String>,
) {
    GL4ES(
        key = "gl4es",
        title = "GL4ES",
        summary = "Varsayılan · en uyumlu",
        rendererId = "opengles2",
        library = "libgl4es_114.so",
        env = linkedMapOf(
            "LIBGL_ES" to "2",
            "LIBGL_MIPMAP" to "3",
            "LIBGL_NOERROR" to "1",
            "LIBGL_NOINTOVLHACK" to "1",
            "LIBGL_NORMALIZE" to "1",
        ),
    ),
    KRYPTON(
        key = "krypton",
        title = "Krypton (NG-GL4ES)",
        summary = "Daha yeni GL sarmalayıcı (opengles3)",
        rendererId = "opengles3",
        library = "libng_gl4es.so",
        env = linkedMapOf(
            "LIBGL_USE_MC_COLOR" to "1",
            "LIBGL_GL" to "31",
            "LIBGL_ES" to "3",
            "LIBGL_NORMALIZE" to "1",
            "LIBGL_NOERROR" to "1",
        ),
    ),
    MOBILE_GLUES(
        key = "mobileglues",
        title = "MobileGlues",
        summary = "Deneysel · GLES 3 / EGL sarmalayıcı",
        rendererId = "opengles3_mobileglues",
        library = "libmobileglues.so",
        env = linkedMapOf(
            "LIBGL_ES" to "3",
            "LIBGL_EGL" to "libmobileglues.so",
            "SDL_OPENGL_LIBRARY" to "libmobileglues.so",
        ),
    ),
}

/** Registry helpers for [GameRenderer] selections. */
object GameRenderers {
    val all: List<GameRenderer> = GameRenderer.entries

    /** Resolves a persisted key; unknown or blank keys fall back to [GameRenderer.GL4ES]. */
    fun fromKey(key: String): GameRenderer =
        GameRenderer.entries.firstOrNull { it.key == key } ?: GameRenderer.GL4ES
}
