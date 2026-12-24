package com.github.andreyasadchy.xtra.svagaplus

import android.content.Context
import androidx.core.content.edit
import com.github.andreyasadchy.xtra.util.C
import com.github.andreyasadchy.xtra.util.tokenPrefs
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class SvagaSignInRequest(
    val authorizeUrl: String,
    val redirectUri: String,
    val state: String,
)

@Singleton
class SvagaAuthManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val api: SvagaPlusApi,
    private val aliasManager: SvagaAliasManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _account = MutableStateFlow<SvagaViewerAccount?>(loadStoredAccount())
    val account: StateFlow<SvagaViewerAccount?> = _account.asStateFlow()
    @Volatile private var sessionRevision = 0L

    val currentToken: String?
        get() = _account.value?.token?.takeIf { it.isNotBlank() }

    private val _reconnectNeeded = MutableStateFlow(loadReconnectFlag())

    /** True after the server rejected a stored token, until the viewer reconnects or dismisses it. */
    val reconnectNeeded: StateFlow<Boolean> = _reconnectNeeded.asStateFlow()

    private val _lastDiagnostic = MutableStateFlow<SvagaDiagnosticInfo?>(null)
    val lastDiagnostic: StateFlow<SvagaDiagnosticInfo?> = _lastDiagnostic.asStateFlow()

    init {
        aliasManager.selectAccount(_account.value)
        if (currentToken != null) {
            scope.launch {
                refreshAccount(syncAliases = true)
            }
        }
    }

    fun getBackendUrl(): String = api.getBackendUrl()

    fun getViewerConnectUrl(): String = "${api.getBackendUrl()}/viewer-connect"

    fun getRedirectUri(): String = "${api.getBackendUrl()}/viewer-connect"

    fun recordDiagnostic(info: SvagaDiagnosticInfo) {
        val enriched = info.copy(
            network = info.network ?: SvagaDiagnostics.captureNetwork(context),
            breadcrumbs = info.breadcrumbs.ifEmpty { SvagaBreadcrumbs.snapshot() },
        )
        _lastDiagnostic.value = enriched
    }

    fun resolveReporterLogin(): String? =
        _account.value?.twitchLogin?.trim()?.takeIf { it.isNotEmpty() }
            ?: context.tokenPrefs().getString(C.USERNAME, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun buildBugReportJson(
        info: SvagaDiagnosticInfo,
        userComment: String?,
        anonymous: Boolean,
    ): JsonObject = SvagaDiagnostics.buildBugReportJson(
        info = info,
        userComment = userComment,
        anonymous = anonymous,
        reporterLogin = resolveReporterLogin(),
    )

    fun formatDiagnosticReport(
        info: SvagaDiagnosticInfo,
        userComment: String? = null,
        anonymous: Boolean = false,
    ): String = SvagaDiagnostics.formatReport(
        info = info,
        userComment = userComment,
        anonymous = anonymous,
        reporterLogin = resolveReporterLogin(),
    )

    suspend fun submitBugReport(
        info: SvagaDiagnosticInfo,
        userComment: String?,
        anonymous: Boolean,
    ): SvagaApiCallResult<String> {
        val payload = buildBugReportJson(info, userComment, anonymous)
        val bearer = if (anonymous) null else currentToken
        return api.submitBugReport(payload, bearerToken = bearer)
    }

    /** Rejects an authorize link that is not Twitch's or would send the code to another redirect. */
    suspend fun beginSignIn(): Result<SvagaSignInRequest> {
        val redirectUri = getRedirectUri()
        val state = SvagaOAuth.newState()
        val url = when (val res = api.getTwitchAuthorizeUrl(redirectUri, state)) {
            is SvagaApiCallResult.Ok -> res.value
            is SvagaApiCallResult.Err -> {
                recordDiagnostic(res.info)
                return Result.failure(SvagaAuthException(res.info))
            }
        }
        if (!SvagaOAuth.isTrustedAuthorizeUrl(url, redirectUri, state)) {
            val info = SvagaDiagnosticInfo(
                stage = SvagaErrorStage.AUTHORIZE_URL,
                kind = SvagaErrorKind.UNTRUSTED_AUTH_URL,
                userMessage = SvagaDiagnostics.userMessageFor(
                    SvagaErrorKind.UNTRUSTED_AUTH_URL,
                    SvagaErrorStage.AUTHORIZE_URL,
                ),
                endpoint = "GET /api/auth/twitch/authorize-url",
                backendHost = SvagaDiagnostics.sanitizeHost(api.getBackendUrl()),
                webViewUrl = SvagaDiagnostics.sanitizeUrl(url),
                detail = "untrusted authorize url or mismatched redirect/state",
            )
            recordDiagnostic(info)
            return Result.failure(SvagaAuthException(info))
        }
        return Result.success(SvagaSignInRequest(authorizeUrl = url, redirectUri = redirectUri, state = state))
    }

    fun dismissReconnect() {
        setReconnectFlag(false)
    }

    suspend fun completeOAuthCode(code: String, redirectUri: String = getRedirectUri()): Result<SvagaViewerAccount> {
        val token = when (val res = api.linkViewerTwitch(code, redirectUri)) {
            is SvagaApiCallResult.Ok -> res.value
            is SvagaApiCallResult.Err -> {
                recordDiagnostic(res.info)
                return Result.failure(SvagaAuthException(res.info))
            }
        }
        return saveAndHydrateToken(token)
    }

    suspend fun saveAndHydrateToken(rawToken: String): Result<SvagaViewerAccount> {
        val cleanToken = rawToken.trim().removePrefix("Bearer ").trim()
        if (cleanToken.isEmpty()) {
            val info = SvagaDiagnosticInfo(
                stage = SvagaErrorStage.VERIFY_TOKEN,
                kind = SvagaErrorKind.EMPTY_TOKEN,
                userMessage = SvagaDiagnostics.userMessageFor(
                    SvagaErrorKind.EMPTY_TOKEN,
                    SvagaErrorStage.VERIFY_TOKEN,
                ),
                backendHost = SvagaDiagnostics.sanitizeHost(api.getBackendUrl()),
            )
            recordDiagnostic(info)
            return Result.failure(SvagaAuthException(info))
        }
        val backend = api.getBackendUrl()
        val revision = sessionRevision
        val res = api.getViewerMe(cleanToken, backend)
        val me = synchronized(this) {
            if (revision != sessionRevision || backend != api.getBackendUrl()) {
                return Result.failure(IllegalStateException("Account changed during sign-in"))
            }
            when (res) {
                is SvagaApiCallResult.Ok -> res.value.also {
                    sessionRevision++
                    persistAccount(it)
                    setReconnectFlag(false)
                }
                is SvagaApiCallResult.Err -> {
                    recordDiagnostic(res.info)
                    if (res.info.httpStatus?.let(::isRejectedTokenStatus) == true) clearAccount()
                    return Result.failure(SvagaAuthException(res.info))
                }
            }
        }
        scope.launch {
            aliasManager.syncWithServer(cleanToken)
        }
        return Result.success(me)
    }

    // Telegram confirmation polls this every five seconds. Only session setup needs aliases.
    suspend fun refreshAccount(syncAliases: Boolean = false): SvagaViewerAccount? {
        val revision = sessionRevision
        val token = currentToken ?: return null
        val backend = api.getBackendUrl()
        val res = api.getViewerMe(token, backend)
        synchronized(this) {
            // An old /me response must never rebind aliases after logout or a backend switch.
            if (revision != sessionRevision || backend != api.getBackendUrl()) return _account.value
            when (res) {
                is SvagaApiCallResult.Ok -> persistAccount(res.value)
                is SvagaApiCallResult.Err -> {
                    recordDiagnostic(res.info)
                    if (res.info.httpStatus?.let(::isRejectedTokenStatus) == true) {
                        clearAccount()
                        setReconnectFlag(true)
                    }
                    return _account.value
                }
            }
        }
        if (syncAliases) aliasManager.syncWithServer(token)
        return _account.value
    }

    @Synchronized
    fun logout() {
        clearAccount()
        setReconnectFlag(false)
    }

    @Synchronized
    fun onBackendChanged() {
        sessionRevision++
        val stored = loadStoredAccount()
        aliasManager.selectAccount(stored)
        _account.value = stored
        _reconnectNeeded.value = loadReconnectFlag()
        if (currentToken != null) {
            scope.launch {
                refreshAccount(syncAliases = true)
            }
        }
    }

    @Synchronized
    fun overrideTokenForDebug(rawToken: String) {
        val account = _account.value ?: return
        sessionRevision++
        val updated = account.copy(token = rawToken)
        persistAccount(updated)
    }

    private fun key(base: String): String = base + SvagaBackend.storageSuffix(api.getBackendUrl())

    private fun loadReconnectFlag(): Boolean = context.tokenPrefs().getBoolean(key(KEY_SVAGA_RECONNECT), false)

    private fun setReconnectFlag(value: Boolean) {
        context.tokenPrefs().edit { putBoolean(key(KEY_SVAGA_RECONNECT), value) }
        _reconnectNeeded.value = value
    }

    private fun loadStoredAccount(): SvagaViewerAccount? {
        val prefs = context.tokenPrefs()
        val token = prefs.getString(key(KEY_SVAGA_TOKEN), null)?.takeIf { it.isNotBlank() } ?: return null
        val login = prefs.getString(key(KEY_SVAGA_LOGIN), null).orEmpty()
        return SvagaViewerAccount(
            token = token,
            twitchLogin = login,
            avatarUrl = prefs.getString(key(KEY_SVAGA_AVATAR), null),
            telegramLinked = prefs.getBoolean(key(KEY_SVAGA_TG_LINKED), false),
            colorBanned = prefs.getBoolean(key(KEY_SVAGA_COLOR_BANNED), false),
            colorBanReason = prefs.getString(key(KEY_SVAGA_COLOR_BAN_REASON), null),
            lastCheckedAt = prefs.getLong(key(KEY_SVAGA_CHECKED_AT), 0L),
        )
    }

    private fun persistAccount(account: SvagaViewerAccount) {
        context.tokenPrefs().edit {
            putString(key(KEY_SVAGA_TOKEN), account.token)
            putString(key(KEY_SVAGA_LOGIN), account.twitchLogin)
            putString(key(KEY_SVAGA_AVATAR), account.avatarUrl)
            putBoolean(key(KEY_SVAGA_TG_LINKED), account.telegramLinked)
            putBoolean(key(KEY_SVAGA_COLOR_BANNED), account.colorBanned)
            putString(key(KEY_SVAGA_COLOR_BAN_REASON), account.colorBanReason)
            putLong(key(KEY_SVAGA_CHECKED_AT), account.lastCheckedAt)
        }
        aliasManager.selectAccount(account)
        _account.value = account
    }

    private fun clearAccount() {
        sessionRevision++
        context.tokenPrefs().edit {
            remove(key(KEY_SVAGA_TOKEN))
            remove(key(KEY_SVAGA_LOGIN))
            remove(key(KEY_SVAGA_AVATAR))
            remove(key(KEY_SVAGA_TG_LINKED))
            remove(key(KEY_SVAGA_COLOR_BANNED))
            remove(key(KEY_SVAGA_COLOR_BAN_REASON))
            remove(key(KEY_SVAGA_CHECKED_AT))
        }
        aliasManager.selectAccount(null)
        _account.value = null
    }

    companion object {
        /** flask-jwt-extended: 401 = missing/expired, 422 = malformed/bad signature; both mean a dead token. */
        fun isRejectedTokenStatus(status: Int): Boolean = status == 401 || status == 422

        private const val KEY_SVAGA_TOKEN = "svaga_viewer_token"
        private const val KEY_SVAGA_LOGIN = "svaga_viewer_login"
        private const val KEY_SVAGA_AVATAR = "svaga_viewer_avatar"
        private const val KEY_SVAGA_TG_LINKED = "svaga_viewer_tg_linked"
        private const val KEY_SVAGA_COLOR_BANNED = "svaga_viewer_color_banned"
        private const val KEY_SVAGA_COLOR_BAN_REASON = "svaga_viewer_color_ban_reason"
        private const val KEY_SVAGA_CHECKED_AT = "svaga_viewer_checked_at"
        private const val KEY_SVAGA_RECONNECT = "svaga_viewer_reconnect_needed"
    }
}
