package com.github.andreyasadchy.xtra.svagaplus

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import com.github.andreyasadchy.xtra.util.prefs
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SvagaAliasManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val api: SvagaPlusApi,
    private val json: Json,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Session(val backend: String, val key: String, val token: String?) {
        val mutex = Mutex()
        var nextSyncMs = 0L
    }

    private val _aliases = MutableStateFlow<Map<String, String>>(emptyMap())
    val aliases: StateFlow<Map<String, String>> = _aliases.asStateFlow()
    @Volatile private lateinit var session: Session

    init {
        selectAccount(null)
    }

    @Synchronized
    internal fun selectAccount(account: SvagaViewerAccount?) {
        val backend = api.getBackendUrl()
        val login = account?.twitchLogin?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val token = account?.token?.takeIf { login != null && it.isNotBlank() }
        // The legacy list has no known owner. Leave it local and available for manual export.
        val key = when {
            token != null -> "$PREF_SVAGA_ALIASES_JSON:user:$backend:$login"
            backend == SvagaBackend.PROD_URL -> PREF_SVAGA_ALIASES_JSON
            else -> "$PREF_SVAGA_ALIASES_JSON:guest:$backend"
        }
        if (::session.isInitialized && session.key == key && session.token == token) return
        session = Session(backend, key, token)
        _aliases.value = context.prefs().getString(key, null)?.let { parseAliases(it) }.orEmpty()
    }

    private fun isCurrent(owner: Session) = session === owner && owner.backend == api.getBackendUrl()

    fun isEnabled(): Boolean =
        context.prefs().getBoolean(PREF_SVAGA_ALIASES_ENABLED, true)

    fun getAlias(login: String?): String? = if (isEnabled()) getRawAlias(login) else null

    fun getRawAlias(login: String?): String? {
        if (login.isNullOrBlank()) return null
        return aliases.value[login.trim().lowercase()]
    }

    fun getAllAliasesSnapshot(): Map<String, String> = HashMap(aliases.value)

    fun setAlias(login: String, alias: String) {
        val normLogin = login.trim().lowercase()
        if (!LOGIN_REGEX.matches(normLogin)) return
        updateAlias(normLogin, alias.trim().take(MAX_ALIAS_LENGTH).ifEmpty { null })
    }

    fun removeAlias(login: String) = updateAlias(login.trim().lowercase(), null)

    @Synchronized
    private fun updateAlias(login: String, alias: String?) {
        val owner = session
        val current = aliases.value
        if (alias == null && login !in current) return
        persistAndPublish(if (alias == null) current - login else current + (login to alias))
        val token = owner.token ?: return
        scope.launch {
            owner.mutex.withLock {
                if (!isCurrent(owner) || aliases.value[login] != alias) return@withLock
                if (alias == null) api.deleteServerAlias(login, token, owner.backend)
                else api.upsertServerAlias(login, alias, token, owner.backend)
            }
        }
    }

    suspend fun syncWithServer(token: String) {
        val owner = session
        if (owner.token == token) sync(owner, force = false)
    }

    private suspend fun sync(owner: Session, force: Boolean) = owner.mutex.withLock {
        val token = owner.token ?: return@withLock
        val snapshot = synchronized(this) {
            if (!isCurrent(owner)) return@withLock
            val now = SystemClock.elapsedRealtime()
            if (!force && now < owner.nextSyncMs) return@withLock
            owner.nextSyncMs = now + RETRY_DELAY_MS
            aliases.value
        }
        val serverMap = api.fetchServerAliases(token, owner.backend) ?: return@withLock
        synchronized(this) {
            if (!isCurrent(owner)) return@withLock
            // Keep edits made while the server snapshot was in flight.
            val current = aliases.value
            val merged = current + serverMap.filterKeys { current[it] == snapshot[it] }
            if (merged != current) persistAndPublish(merged)
        }
        val missing = snapshot.entries.filter { it.key !in serverMap }
        for (batch in missing.chunked(IMPORT_BATCH_SIZE)) {
            if (!uploadBatch(owner, batch)) return@withLock
        }
        owner.nextSyncMs = SystemClock.elapsedRealtime() + SYNC_INTERVAL_MS
    }

    private suspend fun uploadBatch(owner: Session, batch: List<Map.Entry<String, String>>): Boolean {
        val token = owner.token ?: return false
        val current = aliases.value
        val pending = batch.filter { current[it.key] == it.value }
        if (!isCurrent(owner)) return false
        if (pending.isEmpty()) return true
        return when (api.importServerAliases(pending, token, owner.backend)) {
            SvagaPlusApi.AliasWriteResult.SAVED -> true
            SvagaPlusApi.AliasWriteResult.FAILED -> false
            SvagaPlusApi.AliasWriteResult.UNKNOWN_TARGET -> {
                // v3 rolls back the entire batch. Isolate unknown logins and retain them locally.
                if (pending.size == 1) return true
                val mid = pending.size / 2
                uploadBatch(owner, pending.take(mid)) && uploadBatch(owner, pending.drop(mid))
            }
        }
    }

    fun exportAliasesJson(): String = encodeAliases(aliases.value)

    private fun encodeAliases(entries: Map<String, String>): String = buildJsonObject {
        for ((key, value) in entries.toSortedMap()) put(key, JsonPrimitive(value))
    }.toString()

    @Synchronized
    fun importAliasesJson(rawJson: String): Int {
        val imported = parseAliases(rawJson, MAX_IMPORT_COUNT)
        if (imported.isEmpty()) return 0
        persistAndPublish(aliases.value + imported)
        val owner = session
        if (owner.token != null) scope.launch { sync(owner, force = true) }
        return imported.size
    }

    private fun parseAliases(raw: String, limit: Int = Int.MAX_VALUE): Map<String, String> {
        val obj = try {
            json.parseToJsonElement(raw) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        } ?: return emptyMap()
        return buildMap {
            for ((k, v) in obj) {
                if (size >= limit) break
                val login = k.trim().lowercase()
                val alias = (v as? JsonPrimitive)?.contentOrNull?.trim()?.take(MAX_ALIAS_LENGTH) ?: continue
                if (LOGIN_REGEX.matches(login) && alias.isNotEmpty()) put(login, alias)
            }
        }
    }

    private fun persistAndPublish(entries: Map<String, String>) {
        context.prefs().edit { putString(session.key, encodeAliases(entries)) }
        _aliases.value = entries
    }

    companion object {
        const val PREF_SVAGA_ALIASES_ENABLED = "svaga_aliases_enabled"
        private const val PREF_SVAGA_ALIASES_JSON = "svaga_aliases_json"
        private const val MAX_ALIAS_LENGTH = 64
        private const val MAX_IMPORT_COUNT = 1000
        private const val IMPORT_BATCH_SIZE = 200
        private const val SYNC_INTERVAL_MS = 15 * 60_000L
        private const val RETRY_DELAY_MS = 30_000L
        private val LOGIN_REGEX = Regex("""^[a-z0-9_]{3,25}$""")
    }
}
