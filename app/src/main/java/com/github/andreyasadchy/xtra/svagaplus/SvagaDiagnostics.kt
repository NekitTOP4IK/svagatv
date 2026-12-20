package com.github.andreyasadchy.xtra.svagaplus

import android.os.Build
import com.github.andreyasadchy.xtra.BuildConfig
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.SSLException

enum class SvagaErrorStage(val code: String) {
    AUTHORIZE_URL("get_authorize_url"),
    WEBVIEW_AUTH("webview_auth"),
    OAUTH_CALLBACK("oauth_callback"),
    EXCHANGE_CODE("exchange_oauth_code"),
    VERIFY_TOKEN("verify_viewer_token"),
    TELEGRAM_LINK("telegram_link"),
    VIEWER_API("viewer_api"),
}

enum class SvagaErrorKind {
    TIMEOUT,
    DNS,
    SSL,
    NETWORK,
    RATE_LIMITED,
    SERVER_UNAVAILABLE,
    SERVER_ERROR,
    TOKEN_REJECTED,
    REDIRECT_MISMATCH,
    TWITCH_CODE_EXCHANGE,
    BAD_REQUEST,
    INVALID_RESPONSE,
    UNTRUSTED_AUTH_URL,
    OAUTH_DENIED,
    OAUTH_STATE_MISMATCH,
    OAUTH_INCOMPLETE,
    WEBVIEW_ERROR,
    EMPTY_TOKEN,
}

data class SvagaDiagnosticInfo(
    val stage: SvagaErrorStage,
    val kind: SvagaErrorKind,
    val userMessage: String,
    val endpoint: String? = null,
    val backendHost: String? = null,
    val httpStatus: Int? = null,
    val durationMs: Long? = null,
    val exceptionClass: String? = null,
    val detail: String? = null,
    val serverMessage: String? = null,
    val webViewUrl: String? = null,
    val webViewErrorCode: Int? = null,
    val timestampUtc: String = SvagaDiagnostics.utcNow(),
)

class SvagaAuthException(val info: SvagaDiagnosticInfo) : IllegalStateException(info.userMessage)

sealed class SvagaApiCallResult<out T> {
    data class Ok<T>(val value: T, val statusCode: Int, val durationMs: Long) : SvagaApiCallResult<T>()
    data class Err(val info: SvagaDiagnosticInfo) : SvagaApiCallResult<Nothing>()
}

object SvagaDiagnostics {

    private const val MAX_TEXT_LENGTH = 200
    private val CLIENT_VERSION_REGEX = Regex("""^\d{1,4}\.\d{1,4}\.\d{1,4}(?:-[a-z0-9.]{1,12})?$""")
    private val JWT_REGEX = Regex("""eyJ[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]*""")
    private val BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]{8,}""")
    private val SECRET_PARAM_REGEX = Regex("""(?i)\b(code|state|token|access_token|refresh_token|twitch_code|id_token)=([^&\s"']+)""")

    fun utcNow(nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(nowMs))
    }

    fun clientHeaderValue(versionName: String = BuildConfig.VERSION_NAME): String? {
        val normalized = versionName.trim().lowercase(Locale.US)
        if (!CLIENT_VERSION_REGEX.matches(normalized)) return null
        return "svagatv/$normalized android"
    }

    fun userAgentValue(
        versionName: String = BuildConfig.VERSION_NAME,
        androidRelease: String = Build.VERSION.RELEASE ?: "unknown",
    ): String = "SvagaTV/${versionName.trim()} (Android $androidRelease)"

    fun classifyException(error: Throwable): SvagaErrorKind = when (error) {
        is SocketTimeoutException, is InterruptedIOException -> SvagaErrorKind.TIMEOUT
        is UnknownHostException -> SvagaErrorKind.DNS
        is SSLException -> SvagaErrorKind.SSL
        is ConnectException -> SvagaErrorKind.NETWORK
        else -> {
            val cause = error.cause
            if (cause != null && cause !== error) classifyException(cause) else SvagaErrorKind.NETWORK
        }
    }

    fun classifyHttp(status: Int, serverMessage: String?, stage: SvagaErrorStage): SvagaErrorKind {
        val lower = serverMessage?.lowercase(Locale.US).orEmpty()
        return when {
            status == 429 -> SvagaErrorKind.RATE_LIMITED
            stage == SvagaErrorStage.VERIFY_TOKEN && SvagaAuthManager.isRejectedTokenStatus(status) ->
                SvagaErrorKind.TOKEN_REJECTED
            status == 400 && lower.contains("redirect_uri") -> SvagaErrorKind.REDIRECT_MISMATCH
            status == 400 && stage == SvagaErrorStage.EXCHANGE_CODE &&
                (lower.contains("twitch token") || lower.contains("twitch user") || lower.contains("twitch_code")) ->
                SvagaErrorKind.TWITCH_CODE_EXCHANGE
            status == 502 || status == 503 || status == 504 || status in 520..526 ->
                SvagaErrorKind.SERVER_UNAVAILABLE
            status >= 500 -> SvagaErrorKind.SERVER_ERROR
            status in 400..499 -> SvagaErrorKind.BAD_REQUEST
            else -> SvagaErrorKind.INVALID_RESPONSE
        }
    }

    fun fromException(
        stage: SvagaErrorStage,
        endpoint: String,
        backendUrl: String,
        error: Throwable,
        durationMs: Long,
    ): SvagaDiagnosticInfo {
        val kind = classifyException(error)
        return SvagaDiagnosticInfo(
            stage = stage,
            kind = kind,
            userMessage = userMessageFor(kind, stage, httpStatus = null, durationMs = durationMs, serverMessage = null),
            endpoint = endpoint,
            backendHost = sanitizeHost(backendUrl),
            durationMs = durationMs,
            exceptionClass = error.javaClass.simpleName,
            detail = sanitizeText(error.message),
        )
    }

    fun fromHttpFailure(
        stage: SvagaErrorStage,
        endpoint: String,
        backendUrl: String,
        status: Int,
        serverMessage: String?,
        durationMs: Long,
    ): SvagaDiagnosticInfo {
        val cleanServerMsg = sanitizeText(serverMessage)
        val kind = classifyHttp(status, cleanServerMsg, stage)
        return SvagaDiagnosticInfo(
            stage = stage,
            kind = kind,
            userMessage = userMessageFor(kind, stage, httpStatus = status, durationMs = durationMs, serverMessage = cleanServerMsg),
            endpoint = endpoint,
            backendHost = sanitizeHost(backendUrl),
            httpStatus = status,
            durationMs = durationMs,
            serverMessage = cleanServerMsg,
        )
    }

    fun fromInvalidResponse(
        stage: SvagaErrorStage,
        endpoint: String,
        backendUrl: String,
        status: Int,
        detail: String,
        serverMessage: String?,
        durationMs: Long,
    ): SvagaDiagnosticInfo {
        val cleanServerMsg = sanitizeText(serverMessage)
        return SvagaDiagnosticInfo(
            stage = stage,
            kind = SvagaErrorKind.INVALID_RESPONSE,
            userMessage = userMessageFor(
                SvagaErrorKind.INVALID_RESPONSE,
                stage,
                httpStatus = status,
                durationMs = durationMs,
                serverMessage = cleanServerMsg,
            ),
            endpoint = endpoint,
            backendHost = sanitizeHost(backendUrl),
            httpStatus = status,
            durationMs = durationMs,
            detail = sanitizeText(detail),
            serverMessage = cleanServerMsg,
        )
    }

    fun userMessageFor(
        kind: SvagaErrorKind,
        stage: SvagaErrorStage,
        httpStatus: Int? = null,
        durationMs: Long? = null,
        serverMessage: String? = null,
    ): String {
        val action = when (stage) {
            SvagaErrorStage.AUTHORIZE_URL -> "Не удалось начать вход в Свага+"
            SvagaErrorStage.EXCHANGE_CODE -> "Не удалось обменять код авторизации Свага+"
            SvagaErrorStage.VERIFY_TOKEN -> "Не удалось проверить токен Свага+"
            SvagaErrorStage.TELEGRAM_LINK -> "Не удалось открыть привязку Telegram"
            SvagaErrorStage.WEBVIEW_AUTH -> "Не удалось загрузить страницу входа"
            SvagaErrorStage.OAUTH_CALLBACK -> "Ошибка ответа авторизации Twitch"
            SvagaErrorStage.VIEWER_API -> "Ошибка запроса к Свага+"
        }
        val seconds = durationMs?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f с", it / 1000.0) }
        return when (kind) {
            SvagaErrorKind.TIMEOUT -> {
                val suffix = seconds?.let { " ($it)" }.orEmpty()
                "$action: сервер не ответил вовремя$suffix. Проверьте интернет, VPN или попробуйте ещё раз."
            }
            SvagaErrorKind.DNS ->
                "$action: не удалось найти сервер (ошибка DNS). Проверьте интернет, VPN или адрес сервера в настройках."
            SvagaErrorKind.SSL ->
                "$action: ошибка защищённого соединения (TLS/SSL). Проверьте дату и время на устройстве или VPN."
            SvagaErrorKind.NETWORK ->
                "$action: нет соединения с сервером. Проверьте интернет или VPN."
            SvagaErrorKind.RATE_LIMITED ->
                "Слишком много попыток входа (HTTP 429). Подождите минуту и попробуйте снова."
            SvagaErrorKind.SERVER_UNAVAILABLE ->
                "Сервер Свага+ временно недоступен (HTTP ${httpStatus ?: 503}). Попробуйте чуть позже."
            SvagaErrorKind.SERVER_ERROR ->
                "$action: внутренняя ошибка сервера (HTTP ${httpStatus ?: 500})."
            SvagaErrorKind.TOKEN_REJECTED ->
                "Токен недействителен или истёк (HTTP ${httpStatus ?: 401}). Войдите снова или получите свежий токен."
            SvagaErrorKind.REDIRECT_MISMATCH ->
                "Сервер не принимает этот адрес возврата (HTTP 400). Проверьте адрес сервера Свага+ в настройках."
            SvagaErrorKind.TWITCH_CODE_EXCHANGE ->
                "Не удалось подтвердить код авторизации в Twitch (код мог устареть или уже использован). Попробуйте войти ещё раз."
            SvagaErrorKind.BAD_REQUEST -> {
                val msg = serverMessage?.let { ": $it" }.orEmpty()
                "$action (HTTP ${httpStatus ?: 400})$msg."
            }
            SvagaErrorKind.INVALID_RESPONSE -> {
                val msg = serverMessage?.let { " ($it)" }.orEmpty()
                "$action: сервер вернул неожиданный ответ$msg. Возможно, перехват провайдера, Wi-Fi-авторизация или сбой API."
            }
            SvagaErrorKind.UNTRUSTED_AUTH_URL ->
                "Сервер Свага+ вернул неожиданную ссылку входа — переход заблокирован ради безопасности."
            SvagaErrorKind.OAUTH_DENIED ->
                serverMessage ?: "Вход отменён на странице Twitch."
            SvagaErrorKind.OAUTH_STATE_MISMATCH,
            SvagaErrorKind.OAUTH_INCOMPLETE ->
                "Ответ входа не совпал с текущей попыткой. Попробуйте войти ещё раз."
            SvagaErrorKind.WEBVIEW_ERROR -> {
                val codeSuffix = httpStatus?.let { " (HTTP $it)" }.orEmpty()
                "$action$codeSuffix. Проверьте интернет, VPN или доступность Twitch."
            }
            SvagaErrorKind.EMPTY_TOKEN ->
                "Токен пустой. Вставьте полный JWT-токен зрителя."
        }
    }

    fun sanitizeHost(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        return try {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            val host = uri.host?.lowercase(Locale.US) ?: return null
            if (uri.port > 0) "$scheme://$host:${uri.port}" else "$scheme://$host"
        } catch (_: Exception) {
            null
        }
    }

    fun sanitizeUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        return try {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            val host = uri.host?.lowercase(Locale.US) ?: return null
            val port = if (uri.port > 0) ":${uri.port}" else ""
            val path = uri.path.orEmpty()
            "$scheme://$host$port$path"
        } catch (_: Exception) {
            null
        }
    }

    fun sanitizeText(raw: String?): String? {
        val cleaned = raw?.replace(Regex("""[\r\n\t]+"""), " ")?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return null
        val redacted = cleaned
            .replace(JWT_REGEX, "<redacted-jwt>")
            .replace(BEARER_REGEX, "Bearer <redacted>")
            .replace(SECRET_PARAM_REGEX) { "${it.groupValues[1]}=<redacted>" }
        return if (redacted.length > MAX_TEXT_LENGTH) redacted.take(MAX_TEXT_LENGTH) + "…" else redacted
    }

    fun formatReport(
        info: SvagaDiagnosticInfo,
        appVersion: String = BuildConfig.VERSION_NAME,
        versionCode: Int = BuildConfig.VERSION_CODE,
        buildType: String = BuildConfig.BUILD_TYPE,
        androidRelease: String = Build.VERSION.RELEASE ?: "unknown",
        sdkInt: Int = Build.VERSION.SDK_INT,
        deviceModel: String = listOfNotNull(
            Build.MANUFACTURER?.takeIf { it.isNotBlank() },
            Build.MODEL?.takeIf { it.isNotBlank() },
        ).joinToString(" ").ifBlank { "unknown" },
    ): String = buildString {
        appendLine("SvagaTV Debug Report")
        appendLine("time: ${info.timestampUtc}")
        appendLine("app: $appVersion (code=$versionCode, $buildType)")
        appendLine("device: Android $androidRelease (SDK $sdkInt), $deviceModel")
        info.backendHost?.let { appendLine("backend: $it") }
        appendLine("stage: ${info.stage.code}")
        info.endpoint?.let { appendLine("endpoint: $it") }
        appendLine("kind: ${info.kind.name}")
        info.httpStatus?.let { appendLine("http_status: $it") }
        info.durationMs?.let { appendLine("duration_ms: $it") }
        info.exceptionClass?.let { appendLine("exception: $it") }
        info.webViewUrl?.let { appendLine("webview_url: $it") }
        info.webViewErrorCode?.let { appendLine("webview_error_code: $it") }
        info.serverMessage?.let { appendLine("server_message: $it") }
        info.detail?.let { appendLine("detail: $it") }
    }.trimEnd()
}
