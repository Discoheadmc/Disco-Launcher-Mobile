package com.discocock.launcher.game

import com.discocock.launcher.data.Account
import com.discocock.launcher.data.SkinsRepository
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlin.concurrent.thread

/**
 * Minimal loopback HTTP/1.1 server that impersonates a Yggdrasil session server
 * for the offline account. The game JVM is pointed at it through authlib's
 * `-Dminecraft.api.env=custom` + host system properties, so the local player
 * gets the stored skin/cape without touching Mojang.
 *
 * Implemented with plain [ServerSocket] (no com.sun.net.httpserver, which may
 * be missing from the jlink'd JRE).
 *
 * Routes:
 *  - GET /session/minecraft/profile/<uuid>  -> 200 JSON profile with base64 textures property, or 204 if no skin/cape
 *  - GET /skin/<uuid>.png                   -> 200 image/png (skin) or 404
 *  - GET /cape/<uuid>.png                   -> 200 image/png (cape) or 404
 *  - anything else                          -> 404
 */
class SkinServer(private val skins: SkinsRepository) {

    private val lock = Any()

    @Volatile private var serverSocket: ServerSocket? = null

    @Volatile private var accountRef: Account? = null

    @Volatile private var activePort: Int = 0

    /**
     * Starts the server on a random loopback port (or reuses the running one and
     * just switches the account). Returns the JVM system properties that route
     * authlib to this server. Idempotent.
     */
    fun start(account: Account): List<String> {
        val boundPort: Int
        synchronized(lock) {
            accountRef = account
            val existing = serverSocket
            if (existing != null && !existing.isClosed && activePort > 0) {
                boundPort = activePort
            } else {
                runCatching { existing?.close() }
                val fresh = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
                serverSocket = fresh
                activePort = fresh.localPort
                boundPort = fresh.localPort
                thread(name = "DiscoSkinServer", isDaemon = true) { acceptLoop(fresh) }
            }
        }
        // authlib appends "/publickeys", "/session/minecraft/profile/..." itself, so no trailing slash.
        val base = "http://127.0.0.1:$boundPort"
        return listOf(
            "-Dminecraft.api.env=custom",
            "-Dminecraft.api.session.host=$base",
            "-Dminecraft.api.auth.host=$base",
            "-Dminecraft.api.account.host=$base",
            "-Dminecraft.api.services.host=$base",
        )
    }

    /** Stops the server and releases the port. Safe to call when not running. */
    fun stop() {
        synchronized(lock) {
            val socket = serverSocket
            serverSocket = null
            activePort = 0
            accountRef = null
            runCatching { socket?.close() }
        }
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: Exception) {
                if (socket.isClosed) break
                continue
            }
            thread(name = "DiscoSkinClient", isDaemon = true) {
                try {
                    handleClient(client)
                } catch (_: Exception) {
                    // Broken pipe / timeout / malformed request: drop the connection.
                } finally {
                    runCatching { client.close() }
                }
            }
        }
    }

    private fun handleClient(client: Socket) {
        client.soTimeout = 5000
        client.tcpNoDelay = true
        val input = BufferedInputStream(client.getInputStream())
        val requestLine = readLine(input) ?: return
        // Drain request headers up to the blank line.
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
        }

        val out = BufferedOutputStream(client.getOutputStream())
        val parts = requestLine.trim().split(' ', limit = 3)
        val method = parts.getOrNull(0)?.uppercase(Locale.ROOT).orEmpty()
        val rawTarget = parts.getOrNull(1).orEmpty()
        val path = rawTarget.substringBefore('?').substringBefore('#')

        if (method != "GET" && method != "HEAD") {
            send(out, 405, "text/plain; charset=utf-8", "Method Not Allowed".toByteArray(StandardCharsets.UTF_8))
            return
        }
        val headOnly = method == "HEAD"
        val account = accountRef ?: run {
            send(out, 404, "text/plain; charset=utf-8", "Not Found".toByteArray(StandardCharsets.UTF_8), headOnly)
            return
        }
        val port = activePort
        val lower = path.lowercase(Locale.ROOT)
        when {
            lower.startsWith("/session/minecraft/profile/") -> {
                android.util.Log.i("DiscoSkin", "profile requested: $rawTarget")
                handleProfile(out, port, account, headOnly)
            }
            lower == "/publickeys" -> {
                // authlib's YggdrasilServicesKeyInfo fetches this at startup and expects a JSON object.
                val body = "{\"profilePropertyKeys\":[],\"playerCertificateKeys\":[]}"
                send(out, 200, "application/json", body.toByteArray(StandardCharsets.UTF_8), headOnly)
            }
            lower == "/player/attributes" || lower == "/privacy/blocklist" ->
                // authlib's player-attributes lookup: an empty JSON object is a valid neutral reply.
                send(out, 200, "application/json", "{}".toByteArray(StandardCharsets.UTF_8), headOnly)
            lower.startsWith("/skin/") && lower.endsWith(".png") -> {
                android.util.Log.i("DiscoSkin", "skin requested: $rawTarget")
                serveFile(out, skins.skinFile(account.id), "image/png", headOnly)
            }
            lower.startsWith("/cape/") && lower.endsWith(".png") -> {
                android.util.Log.i("DiscoSkin", "cape requested: $rawTarget")
                serveFile(out, skins.capeFile(account.id), "image/png", headOnly)
            }
            else -> {
                android.util.Log.i("DiscoSkin", "404: $rawTarget")
                send(out, 404, "text/plain; charset=utf-8", "Not Found".toByteArray(StandardCharsets.UTF_8), headOnly)
            }
        }
    }

    private fun handleProfile(out: OutputStream, port: Int, account: Account, headOnly: Boolean) {
        val hasSkin = skins.hasSkin(account.id)
        val hasCape = skins.hasCape(account.id)
        if (!hasSkin && !hasCape) {
            send(out, 204, null, ByteArray(0), headOnly)
            return
        }

        val uuid = uuidNoDash(account)
        val base = "http://127.0.0.1:$port"
        val textures = buildList {
            if (hasSkin) {
                val metadata = if (skins.isSlim(account.id)) ",\"metadata\":{\"model\":\"slim\"}" else ""
                add("\"SKIN\":{\"url\":\"$base/skin/$uuid.png\"$metadata}")
            }
            if (hasCape) {
                add("\"CAPE\":{\"url\":\"$base/cape/$uuid.png\"}")
            }
        }.joinToString(",")

        val name = jsonEscape(account.username)
        val texturesJson = "{\"timestamp\":${System.currentTimeMillis()}," +
            "\"profileId\":\"$uuid\",\"profileName\":\"$name\",\"textures\":{$textures}}"
        val encoded = Base64.getEncoder().encodeToString(texturesJson.toByteArray(StandardCharsets.UTF_8))
        val body = "{\"id\":\"$uuid\",\"name\":\"$name\"," +
            "\"properties\":[{\"name\":\"textures\",\"value\":\"$encoded\"}]}"
        send(out, 200, "application/json", body.toByteArray(StandardCharsets.UTF_8), headOnly)
    }

    private fun serveFile(out: OutputStream, file: File, contentType: String, headOnly: Boolean) {
        if (!file.isFile) {
            send(out, 404, "text/plain; charset=utf-8", "Not Found".toByteArray(StandardCharsets.UTF_8), headOnly)
            return
        }
        val bytes = runCatching { file.readBytes() }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            send(out, 404, "text/plain; charset=utf-8", "Not Found".toByteArray(StandardCharsets.UTF_8), headOnly)
            return
        }
        send(out, 200, contentType, bytes, headOnly)
    }

    private fun send(
        out: OutputStream,
        status: Int,
        contentType: String?,
        body: ByteArray,
        headOnly: Boolean = false,
    ) {
        val reason = when (status) {
            200 -> "OK"
            204 -> "No Content"
            400 -> "Bad Request"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            else -> "OK"
        }
        val header = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
            if (status == 204) {
                append("Content-Length: 0\r\n")
            } else {
                if (contentType != null) append("Content-Type: ").append(contentType).append("\r\n")
                append("Content-Length: ").append(body.size).append("\r\n")
                append("Cache-Control: no-store\r\n")
            }
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        out.write(header)
        if (status != 204 && !headOnly && body.isNotEmpty()) out.write(body)
        out.flush()
    }

    /** Reads one CRLF/LF-terminated line; returns null on EOF or overlong line. */
    private fun readLine(input: InputStream, limit: Int = 8192): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) {
                if (buf.size() == 0) return null
                return String(buf.toByteArray(), StandardCharsets.ISO_8859_1)
            }
            if (b == '\n'.code) {
                val bytes = buf.toByteArray()
                val len = if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, StandardCharsets.ISO_8859_1)
            }
            if (buf.size() >= limit) return null
            buf.write(b)
        }
    }

    private fun uuidNoDash(account: Account): String {
        val raw = account.uuid.ifBlank {
            UUID.nameUUIDFromBytes("OfflinePlayer:${account.username}".toByteArray(StandardCharsets.UTF_8)).toString()
        }
        return raw.replace("-", "").lowercase(Locale.ROOT)
    }

    private fun jsonEscape(value: String): String = buildString(value.length) {
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append(String.format(Locale.ROOT, "\\u%04x", c.code)) else append(c)
            }
        }
    }
}
