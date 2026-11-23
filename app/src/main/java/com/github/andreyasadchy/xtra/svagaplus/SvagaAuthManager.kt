package com.github.andreyasadchy.xtra.svagaplus

import android.content.Context
import androidx.core.content.edit
import com.github.andreyasadchy.xtra.util.tokenPrefs
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SvagaAuthManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val api: SvagaPlusApi,
    private val aliasManager: SvagaAliasManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _account = MutableStateFlow<SvagaViewerAccount?>(loadStoredAccount())
    val account: StateFlow<SvagaViewerAccount?> = _account.asStateFlow()

    val currentToken: String?
        get() = _account.value?.token?.takeIf { it.isNotBlank() }

    init {
        if (currentToken != null) {
            scope.launch {
                refreshAccount()
            }
        }
    }

    fun getViewerConnectUrl(): String = "${api.getBackendUrl()}/viewer-connect"

    fun getRedirectUri(): String = "${api.getBackendUrl()}/viewer-connect"

    suspend fun completeOAuthCode(code: String, redirectUri: String = getRedirectUri()): Result<SvagaViewerAccount> {
        val token = api.linkViewerTwitch(code, redirectUri)
            ?: return Result.failure(IllegalStateException("Не удалось обменять код авторизации Свага+"))
        return saveAndHydrateToken(token)
    }

    suspend fun saveAndHydrateToken(rawToken: String): Result<SvagaViewerAccount> {
        val cleanToken = rawToken.trim().removePrefix("Bearer ").trim()
        if (cleanToken.isEmpty()) {
            return Result.failure(IllegalArgumentException("Пустой токен"))
        }
        val (me, status) = api.getViewerMe(cleanToken)
        if (me == null) {
            if (isRejectedTokenStatus(status)) clearAccount()
            return Result.failure(IllegalStateException("Токен отклонён сервером Свага+ ($status)"))
        }
        persistAccount(me)
        _account.value = me
        scope.launch {
            aliasManager.syncWithServer(cleanToken)
        }
        return Result.success(me)
    }

    suspend fun refreshAccount(): SvagaViewerAccount? {
        val token = currentToken ?: return null
        val (me, status) = api.getViewerMe(token)
        if (me != null) {
            persistAccount(me)
            _account.value = me
            aliasManager.syncWithServer(token)
            return me
        }
        if (isRejectedTokenStatus(status)) {
            clearAccount()
        }
        return _account.value
    }

    fun logout() {
        clearAccount()
    }

    /** Reloads the account stored for the backend that is now active. */
    fun onBackendChanged() {
        _account.value = loadStoredAccount()
        if (currentToken != null) {
            scope.launch {
                refreshAccount()
            }
        }
    }

    /** Dev tools only: replaces the stored token without asking the server. */
    fun overrideTokenForDebug(rawToken: String) {
        val account = _account.value ?: return
        val updated = account.copy(token = rawToken)
        persistAccount(updated)
        _account.value = updated
    }

    private fun key(base: String): String = base + SvagaBackend.storageSuffix(api.getBackendUrl())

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
    }

    private fun clearAccount() {
        context.tokenPrefs().edit {
            remove(key(KEY_SVAGA_TOKEN))
            remove(key(KEY_SVAGA_LOGIN))
            remove(key(KEY_SVAGA_AVATAR))
            remove(key(KEY_SVAGA_TG_LINKED))
            remove(key(KEY_SVAGA_COLOR_BANNED))
            remove(key(KEY_SVAGA_COLOR_BAN_REASON))
            remove(key(KEY_SVAGA_CHECKED_AT))
        }
        _account.value = null
    }

    companion object {
        /**
         * flask-jwt-extended answers 401 for a missing or expired token and 422 for a
         * malformed or wrongly signed one; both mean the stored token is dead.
         */
        fun isRejectedTokenStatus(status: Int): Boolean = status == 401 || status == 422

        private const val KEY_SVAGA_TOKEN = "svaga_viewer_token"
        private const val KEY_SVAGA_LOGIN = "svaga_viewer_login"
        private const val KEY_SVAGA_AVATAR = "svaga_viewer_avatar"
        private const val KEY_SVAGA_TG_LINKED = "svaga_viewer_tg_linked"
        private const val KEY_SVAGA_COLOR_BANNED = "svaga_viewer_color_banned"
        private const val KEY_SVAGA_COLOR_BAN_REASON = "svaga_viewer_color_ban_reason"
        private const val KEY_SVAGA_CHECKED_AT = "svaga_viewer_checked_at"
    }
}
