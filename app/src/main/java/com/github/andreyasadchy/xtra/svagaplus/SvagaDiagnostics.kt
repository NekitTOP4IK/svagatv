package com.github.andreyasadchy.xtra.svagaplus

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import com.github.andreyasadchy.xtra.BuildConfig
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
    BUG_REPORT("bug_report"),
    APP_CRASH("app_crash"),
    APP_ERROR("app_error"),
    MANUAL_REPORT("manual_report"),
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
    UNCAUGHT_EXCEPTION,
    PLAYER_ERROR,
    UNEXPECTED_ERROR,
    MANUAL,
}

data class SvagaNetworkSnapshot(
    val type: String,
    val vpn: Boolean,
)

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
    val network: SvagaNetworkSnapshot? = null,
    val breadcrumbs: List<String> = emptyList(),
    val stacktrace: List<String> = emptyList(),
    val timestampUtc: String = SvagaDiagnostics.utcNow(),
)

class SvagaAuthException(val info: SvagaDiagnosticInfo) : IllegalStateException(info.userMessage)

sealed class SvagaApiCallResult<out T> {
    data class Ok<T>(val value: T, val statusCode: Int, val durationMs: Long) : SvagaApiCallResult<T>()
    data class Err(val info: SvagaDiagnosticInfo) : SvagaApiCallResult<Nothing>()
}

object SvagaBreadcrumbs {
    private const val MAX_ITEMS = 15
    private val items = ArrayDeque<String>(MAX_ITEMS)

    @Synchronized
    fun add(event: String, nowMs: Long = System.currentTimeMillis()) {
        val cleaned = SvagaDiagnostics.sanitizeText(event, maxLen = 200) ?: return
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        if (items.size >= MAX_ITEMS) items.removeFirst()
        items.addLast("${fmt.format(Date(nowMs))} $cleaned")
    }

    @Synchronized
    fun snapshot(): List<String> = items.toList()

    @Synchronized
    fun clear() {
        items.clear()
    }
}

object SvagaDiagnostics {

    private const val TAG = "SvagaDiagnostics"
    private const val MAX_TEXT_LENGTH = 200
    private const val MAX_COMMENT_LENGTH = 500
    private const val MAX_STACK_FRAMES = 15
    private val CLIENT_VERSION_REGEX = Regex("""^\d{1,4}\.\d{1,4}\.\d{1,4}(?:-[a-z0-9.]{1,12})?$""")
    private val JWT_REGEX = Regex("""eyJ[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]*""")
    private val BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]{8,}""")
    private val URL_QUERY_REGEX = Regex("""(?i)(https?://[^\s?#)"']+)[?#][^\s)"']*""")
    private val SECRET_PARAM_REGEX = Regex(
        """(?i)\b(code|state|token|access_token|refresh_token|twitch_code|id_token|secret|password)=([^&\s"']+)""",
    )
    private val RELEVANT_FRAME_PREFIXES = listOf(
        "com.github.andreyasadchy.xtra.",
        "okhttp3.",
        "okio.",
    )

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

    fun captureNetwork(context: Context): SvagaNetworkSnapshot {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return SvagaNetworkSnapshot(type = "unknown", vpn = false)
            val active = cm.activeNetwork ?: return SvagaNetworkSnapshot(type = "none", vpn = false)
            val caps = cm.getNetworkCapabilities(active)
                ?: return SvagaNetworkSnapshot(type = "unknown", vpn = false)
            val vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            val type = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                else -> "unknown"
            }
            SvagaNetworkSnapshot(type = type, vpn = vpn)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read network capabilities: ${e.javaClass.simpleName}")
            SvagaNetworkSnapshot(type = "unknown", vpn = false)
        }
    }

    fun extractStacktrace(error: Throwable, maxFrames: Int = MAX_STACK_FRAMES): List<String> {
        val limit = maxFrames.coerceAtLeast(1)
        val header = buildString {
            append(error.javaClass.name)
            sanitizeText(error.message)?.let { append(": ").append(it) }
        }
        val frames = error.stackTrace
        val filtered = frames.filter { el ->
            RELEVANT_FRAME_PREFIXES.any { prefix -> el.className.startsWith(prefix) }
        }
        val chosen = (if (filtered.isNotEmpty()) filtered else frames.toList()).take(limit - 1)
        return buildList {
            add(header.take(220))
            for (frame in chosen) {
                add("  at ${frame.className}.${frame.methodName}(${frame.fileName ?: "unknown"}:${frame.lineNumber})".take(220))
            }
        }
    }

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
        network: SvagaNetworkSnapshot? = null,
        breadcrumbs: List<String> = SvagaBreadcrumbs.snapshot(),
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
            network = network,
            breadcrumbs = breadcrumbs,
            stacktrace = extractStacktrace(error),
        )
    }

    fun fromHttpFailure(
        stage: SvagaErrorStage,
        endpoint: String,
        backendUrl: String,
        status: Int,
        serverMessage: String?,
        durationMs: Long,
        network: SvagaNetworkSnapshot? = null,
        breadcrumbs: List<String> = SvagaBreadcrumbs.snapshot(),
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
            network = network,
            breadcrumbs = breadcrumbs,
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
        network: SvagaNetworkSnapshot? = null,
        breadcrumbs: List<String> = SvagaBreadcrumbs.snapshot(),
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
            network = network,
            breadcrumbs = breadcrumbs,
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
            SvagaErrorStage.BUG_REPORT -> "Не удалось отправить отчёт"
            SvagaErrorStage.APP_CRASH -> "Приложение неожиданно завершилось"
            SvagaErrorStage.APP_ERROR -> "Ошибка в приложении"
            SvagaErrorStage.MANUAL_REPORT -> "Отправка сообщения об ошибке"
        }
        val seconds = durationMs?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f с", it / 1000.0) }
        if (stage == SvagaErrorStage.BUG_REPORT && kind == SvagaErrorKind.RATE_LIMITED) {
            return "Слишком много отчётов подряд. Подождите минуту или скопируйте отладку вручную."
        }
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
            SvagaErrorKind.UNCAUGHT_EXCEPTION ->
                "В прошлый раз приложение неожиданно закрылось."
            SvagaErrorKind.PLAYER_ERROR ->
                "$action: сбой воспроизведения."
            SvagaErrorKind.UNEXPECTED_ERROR ->
                "$action: непредвиденный сбой."
            SvagaErrorKind.MANUAL ->
                "Опишите проблему ниже и отправьте отчёт разработчику."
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

    fun sanitizeText(raw: String?, maxLen: Int = MAX_TEXT_LENGTH, allowNewlines: Boolean = false): String? {
        val normalized = if (allowNewlines) {
            raw?.replace(Regex("""[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]"""), "")?.trim()
        } else {
            raw?.replace(Regex("""[\r\n\t]+"""), " ")?.trim()
        }
        val cleaned = normalized?.takeIf { it.isNotEmpty() } ?: return null
        val redacted = cleaned
            .replace(JWT_REGEX, "<redacted-jwt>")
            .replace(BEARER_REGEX, "Bearer <redacted>")
            .replace(URL_QUERY_REGEX) { it.groupValues[1] }
            .replace(SECRET_PARAM_REGEX) { "${it.groupValues[1]}=<redacted>" }
        return if (redacted.length > maxLen) redacted.take(maxLen) + "…" else redacted
    }

    fun buildBugReportJson(
        info: SvagaDiagnosticInfo,
        userComment: String? = null,
        anonymous: Boolean = false,
        reporterLogin: String? = null,
        appVersion: String = BuildConfig.VERSION_NAME,
        versionCode: Int = BuildConfig.VERSION_CODE,
        buildType: String = BuildConfig.BUILD_TYPE,
        androidRelease: String = Build.VERSION.RELEASE ?: "unknown",
        sdkInt: Int = Build.VERSION.SDK_INT,
        deviceModel: String = defaultDeviceModel(),
    ): JsonObject {
        val cleanLogin = if (anonymous) null else reporterLogin?.trim()?.lstripAt()?.takeIf { it.isNotEmpty() }
        val effectiveAnonymous = anonymous || cleanLogin == null
        val cleanComment = sanitizeText(userComment, maxLen = MAX_COMMENT_LENGTH, allowNewlines = true)
        return buildJsonObject {
            put("client", "svagatv")
            put("app_version", appVersion)
            put("version_code", versionCode)
            put("build_type", buildType.lowercase(Locale.US))
            put("android_release", androidRelease)
            put("sdk_int", sdkInt)
            put("device_model", deviceModel)
            info.network?.let { net ->
                put("network", buildJsonObject {
                    put("type", net.type)
                    put("vpn", net.vpn)
                })
            }
            info.backendHost?.let { put("backend_host", it) }
            put("anonymous", effectiveAnonymous)
            put("stage", info.stage.code)
            info.endpoint?.let { put("endpoint", it) }
            put("kind", info.kind.name)
            info.httpStatus?.let { put("http_status", it) }
            info.durationMs?.let { put("duration_ms", it) }
            info.exceptionClass?.let { put("exception_class", it) }
            info.serverMessage?.let { put("server_message", it) }
            info.detail?.let { put("detail", it) }
            info.webViewUrl?.let { put("webview_url", it) }
            info.webViewErrorCode?.let { put("webview_error_code", it) }
            put("timestamp_utc", info.timestampUtc)
            if (info.breadcrumbs.isNotEmpty()) {
                put("breadcrumbs", JsonArray(info.breadcrumbs.map { JsonPrimitive(it) }))
            }
            if (info.stacktrace.isNotEmpty()) {
                put("stacktrace", JsonArray(info.stacktrace.map { JsonPrimitive(it) }))
            }
            cleanComment?.let { put("user_comment", it) }
            cleanLogin?.let { put("reporter_login", it) }
        }
    }

    fun formatReport(
        info: SvagaDiagnosticInfo,
        userComment: String? = null,
        anonymous: Boolean = false,
        reporterLogin: String? = null,
        appVersion: String = BuildConfig.VERSION_NAME,
        versionCode: Int = BuildConfig.VERSION_CODE,
        buildType: String = BuildConfig.BUILD_TYPE,
        androidRelease: String = Build.VERSION.RELEASE ?: "unknown",
        sdkInt: Int = Build.VERSION.SDK_INT,
        deviceModel: String = defaultDeviceModel(),
    ): String = buildString {
        appendLine("SvagaTV Debug Report")
        appendLine("time: ${info.timestampUtc}")
        appendLine("app: $appVersion (code=$versionCode, $buildType)")
        appendLine("device: Android $androidRelease (SDK $sdkInt), $deviceModel")
        info.network?.let { appendLine("network: ${it.type}, vpn=${it.vpn}") }
        val cleanLogin = if (anonymous) null else reporterLogin?.trim()?.lstripAt()?.takeIf { it.isNotEmpty() }
        appendLine("reporter: ${cleanLogin?.let { "@$it" } ?: "anonymous"}")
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
        sanitizeText(userComment, maxLen = MAX_COMMENT_LENGTH, allowNewlines = true)?.let {
            appendLine("user_comment: $it")
        }
        if (info.breadcrumbs.isNotEmpty()) {
            appendLine("breadcrumbs:")
            info.breadcrumbs.forEach { appendLine("  $it") }
        }
        if (info.stacktrace.isNotEmpty()) {
            appendLine("stacktrace:")
            info.stacktrace.forEach { appendLine("  $it") }
        }
    }.trimEnd()

    private fun defaultDeviceModel(): String = listOfNotNull(
        Build.MANUFACTURER?.takeIf { it.isNotBlank() },
        Build.MODEL?.takeIf { it.isNotBlank() },
    ).joinToString(" ").ifBlank { "unknown" }

    private fun String.lstripAt(): String = trimStart('@')
}
