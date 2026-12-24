package com.discocock.launcher.net

import com.discocock.launcher.data.Account
import com.discocock.launcher.util.Loc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

data class DeviceCodeStart(
    val userCode: String,
    val verificationUrl: String,
    val deviceCode: String,
    val intervalMs: Long,
)

sealed interface DevicePollResult {
    data object Pending : DevicePollResult
    data object Expired : DevicePollResult
    data class Success(
        val accessToken: String,
        val refreshToken: String,
        val expiresInSeconds: Long = 3600L,
    ) : DevicePollResult
    data class Error(val message: String) : DevicePollResult
}

/**
 * Microsoft account login via OAuth device-code flow:
 * MSA device code -> token -> Xbox Live (XBL) -> XSTS -> Minecraft services.
 * Pure HTTP, no WebView needed — friendly on phones.
 */
class MicrosoftAuth {

    private val json = Json { ignoreUnknownKeys = true }

    /** Consecutive transient poll failures (network / 5xx / non-JSON) before giving up. */
    @Volatile
    private var pollFailures: Int = 0

    suspend fun startDeviceCode(clientId: String): DeviceCodeStart = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("scope", "XboxLive.signin offline_access")
            .build()
        val (code, body) = postFormRaw(MSA_DEVICE_CODE_URL, form)
        val obj = runCatching { parseJson(body) }.getOrNull()
            ?: throw IOException("HTTP $code: ${body.take(160)}")
        val deviceCode = obj.str("device_code")
        if (deviceCode.isBlank()) {
            throw IOException(obj.str("error_description").ifBlank { "HTTP $code" })
        }
        pollFailures = 0
        DeviceCodeStart(
            userCode = obj.str("user_code"),
            verificationUrl = obj.str("verification_uri"),
            deviceCode = deviceCode,
            intervalMs = (obj["interval"]?.jsonPrimitive?.content?.toLongOrNull() ?: 5L) * 1000L,
        )
    }

    /**
     * One poll. The OAuth endpoint answers HTTP 400 with a JSON `error` while the
     * user has not approved yet, so the body is parsed regardless of the status
     * code. Transient failures (network errors, 5xx, rate limits, non-JSON error
     * pages) are retried by returning [DevicePollResult.Pending] a few times and
     * then surfaced as [DevicePollResult.Error] instead of crashing the caller.
     */
    suspend fun pollDeviceCode(clientId: String, deviceCode: String): DevicePollResult =
        withContext(Dispatchers.IO) {
            val form = FormBody.Builder()
                .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                .add("client_id", clientId)
                .add("device_code", deviceCode)
                .build()
            try {
                val (code, body) = postFormRaw(MSA_TOKEN_URL, form)
                val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                if (obj == null) {
                    return@withContext transientPollFailure("HTTP $code")
                }
                pollFailures = 0
                val error = obj["error"]?.jsonPrimitive?.content
                when (error) {
                    null -> DevicePollResult.Success(
                        accessToken = obj.str("access_token"),
                        refreshToken = obj.str("refresh_token"),
                        expiresInSeconds = obj["expires_in"]?.jsonPrimitive?.content?.toLongOrNull() ?: 3600L,
                    )
                    "authorization_pending", "slow_down" -> DevicePollResult.Pending
                    "expired_token", "authorization_expired" -> DevicePollResult.Expired
                    else -> DevicePollResult.Error(obj.str("error_description").ifBlank { error })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                transientPollFailure(e.message ?: "Network error")
            }
        }

    private fun transientPollFailure(reason: String): DevicePollResult {
        pollFailures += 1
        if (pollFailures >= MAX_POLL_FAILURES) {
            pollFailures = 0
            return DevicePollResult.Error(
                Loc.t("Bağlantı hatası: $reason", "Connection error: $reason"),
            )
        }
        return DevicePollResult.Pending
    }

    /**
     * XBL -> XSTS -> Minecraft -> profile. Returns a ready Microsoft account.
     * The stored expiry is the Minecraft services token lifetime (`expires_in`),
     * which is what the launch flow passes to the game.
     */
    suspend fun completeLogin(accessToken: String, refreshToken: String): Account =
        withContext(Dispatchers.IO) {
            // 1. Xbox Live user token
            val xblBody = buildJsonObject {
                put("RpsTicket", "d=$accessToken")
                put("Properties", buildJsonObject {
                    put("AuthMethod", "RPS")
                    put("SiteName", "user.auth.xboxlive.com")
                    put("RpsTicket", "d=$accessToken")
                })
            }.toString()
            val xbl = parseJson(postJson(XBL_AUTH_URL, xblBody))
            val xblToken = xbl.str("Token")
            val xblUhs = xbl["DisplayClaims"]?.jsonObject?.get("xui")?.jsonArray
                ?.firstOrNull()?.jsonObject?.str("uhs")
                ?: throw IOException(
                    Loc.t("XBL yanıtı geçersiz (uhs yok)", "Invalid XBL response (missing uhs)"),
                )

            // 2. XSTS token
            val xstsBody = buildJsonObject {
                put("Properties", buildJsonObject {
                    put("SandboxId", "RETAIL")
                    put("UserTokens", JsonArray(listOf(JsonPrimitive(xblToken))))
                })
            }.toString()
            val xsts = parseJson(postJson(XSTS_AUTH_URL, xstsBody))
            val xerr = xsts["XErr"]?.jsonPrimitive?.content?.toLongOrNull()
            if (xerr != null) {
                throw IOException(
                    when (xerr) {
                        2148916233L -> Loc.t(
                            "Bu Microsoft hesabında Xbox profili yok",
                            "This Microsoft account has no Xbox profile",
                        )
                        2148916238L -> Loc.t(
                            "Hesap çocuk hesabı; izin gerekli (XErr=2148916238)",
                            "Account is a child account; permission required (XErr=2148916238)",
                        )
                        else -> Loc.t(
                            "Xbox girişi başarısız (XErr=$xerr)",
                            "Xbox sign-in failed (XErr=$xerr)",
                        )
                    },
                )
            }
            val xstsToken = xsts.str("Token")
            val uhs = xsts["DisplayClaims"]?.jsonObject?.get("xui")?.jsonArray
                ?.firstOrNull()?.jsonObject?.str("uhs") ?: xblUhs

            // 3. Minecraft services token
            val mcBody = buildJsonObject {
                put("identityToken", "XBL3.0 x=$uhs;$xstsToken")
            }.toString()
            val mc = parseJson(postJson(MC_LOGIN_URL, mcBody))
            val mcToken = mc.str("access_token")
            if (mcToken.isBlank()) {
                throw IOException(
                    Loc.t("Minecraft oturum jetonu alınamadı", "Could not obtain Minecraft session token"),
                )
            }
            val mcExpiresIn = mc["expires_in"]?.jsonPrimitive?.content?.toLongOrNull() ?: 86400L

            // 4. Profile
            val profile = parseJson(getJsonBearer(MC_PROFILE_URL, mcToken))
            val mcUuid = profile.str("id")
            val mcName = profile.str("name")
            if (mcUuid.isBlank() || mcName.isBlank()) {
                throw IOException(
                    Loc.t(
                        "Minecraft profili alınamadı (oyun satın alınmamış olabilir)",
                        "Could not get Minecraft profile (the game may not be owned)",
                    ),
                )
            }

            Account(
                id = "microsoft:$mcUuid",
                type = Account.TYPE_MICROSOFT,
                username = mcName,
                uuid = mcUuid,
                accessToken = mcToken,
                refreshToken = refreshToken,
                expiresAt = System.currentTimeMillis() + mcExpiresIn * 1000L,
            )
        }

    /**
     * Refreshes an expired (or about to expire) Microsoft account through the
     * stored MSA refresh token: refresh_token grant -> XBL/XSTS/Minecraft chain.
     * Returns [account] unchanged for offline accounts or when it is still valid.
     * Throws when the refresh token itself was revoked (the UI can then ask the
     * user to sign in again).
     */
    suspend fun refreshIfNeeded(account: Account, clientId: String): Account =
        withContext(Dispatchers.IO) {
            if (account.type != Account.TYPE_MICROSOFT) return@withContext account
            val now = System.currentTimeMillis()
            if (account.accessToken.isNotBlank() && account.expiresAt > now + REFRESH_MARGIN_MS) {
                return@withContext account
            }
            if (account.refreshToken.isBlank() || clientId.isBlank()) return@withContext account
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "refresh_token")
                .add("refresh_token", account.refreshToken)
                .add("scope", "XboxLive.signin offline_access")
                .build()
            val (code, body) = postFormRaw(MSA_TOKEN_URL, form)
            val obj = runCatching { parseJson(body) }.getOrNull()
                ?: throw IOException("HTTP $code: ${body.take(120)}")
            val msaAccess = obj.str("access_token")
            if (msaAccess.isBlank()) {
                val err = obj.str("error")
                val desc = obj.str("error_description")
                throw IOException(
                    if (err == "invalid_grant") {
                        Loc.t(
                            "Microsoft oturumu sona erdi — hesabı yeniden ekleyin",
                            "Microsoft session expired — please sign in again",
                        )
                    } else {
                        desc.ifBlank { err.ifBlank { "HTTP $code" } }
                    },
                )
            }
            val newRefresh = obj.str("refresh_token").ifBlank { account.refreshToken }
            completeLogin(msaAccess, newRefresh)
        }

    private fun parseJson(body: String) = json.parseToJsonElement(body).jsonObject

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content ?: ""

    private fun postFormRaw(url: String, form: FormBody): Pair<Int, String> {
        val request = Request.Builder().url(url).header("User-Agent", Http.USER_AGENT).post(form).build()
        Http.client.newCall(request).execute().use { response ->
            return response.code to (response.body?.string() ?: "")
        }
    }

    private fun postJson(url: String, jsonBody: String): String {
        val body = jsonBody.toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(url).header("User-Agent", Http.USER_AGENT).post(body).build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}: $url")
            return response.body?.string() ?: throw IOException(Loc.t("Boş yanıt: $url", "Empty response: $url"))
        }
    }

    private fun getJsonBearer(url: String, token: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", Http.USER_AGENT)
            .header("Authorization", "Bearer $token")
            .build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}: $url")
            return response.body?.string() ?: throw IOException(Loc.t("Boş yanıt: $url", "Empty response: $url"))
        }
    }

    companion object {
        const val MSA_DEVICE_CODE_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"
        const val MSA_TOKEN_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token"
        const val XBL_AUTH_URL = "https://user.auth.xboxlive.com/user/authenticate"
        const val XSTS_AUTH_URL = "https://xsts.auth.xboxlive.com/xsts/authorize"
        const val MC_LOGIN_URL = "https://api.minecraftservices.com/authentication/login_with_xbox"
        const val MC_PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile"
        private const val MAX_POLL_FAILURES = 3
        private const val REFRESH_MARGIN_MS = 10 * 60 * 1000L
    }
}
