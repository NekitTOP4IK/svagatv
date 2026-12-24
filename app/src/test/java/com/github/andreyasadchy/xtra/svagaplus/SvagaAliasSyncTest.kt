package com.github.andreyasadchy.xtra.svagaplus

import android.app.Application
import com.github.andreyasadchy.xtra.util.prefs
import com.github.andreyasadchy.xtra.util.tokenPrefs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(application = Application::class, sdk = [28])
class SvagaAliasSyncTest {
    private val context = RuntimeEnvironment.getApplication()
    private val requests = CopyOnWriteArrayList<String>()
    private val bodies = CopyOnWriteArrayList<String>()
    private val calls = CopyOnWriteArrayList<okhttp3.Request>()
    private var viewer = "viewer"
    private var beforeReply: (okhttp3.Request) -> Unit = {}
    private var importReply: (String) -> Pair<Int, String> = { 200 to """{"success":true}""" }
    private var response = """{"success":true,"data":{"items":[]}}"""
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val path = request.url.encodedPath
        calls.add(request)
        requests.add("${request.method} $path")
        val body = request.body?.let { Buffer().apply { it.writeTo(this) }.readUtf8() }
        if (body != null) bodies.add(body)
        val (status, payload) = when {
            path == "/api/viewer/me" -> 200 to """{"success":true,"twitch_username":"$viewer","is_linked":false}"""
            request.method == "GET" -> 200 to response
            path.endsWith("/import") -> importReply(requireNotNull(body))
            else -> 200 to """{"success":true}"""
        }
        beforeReply(request)
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
            .message("").body(payload.toResponseBody()).build()
    }.build()
    private val api = SvagaPlusApi(context, client, Json)

    private fun manager(local: String = "{}"): SvagaAliasManager {
        context.prefs().edit().putString("svaga_aliases_json:user:${api.getBackendUrl()}:viewer", local).commit()
        return SvagaAliasManager(context, api, Json).apply {
            selectAccount(SvagaViewerAccount("test", "viewer"))
        }
    }

    @Test fun pollingTelegramDoesNotSyncAliases() = runBlocking {
        context.tokenPrefs().edit().clear().commit()
        response = """{"success":true,"data":{"items":[{"target_login":"alice","alias":"A"},{"target_login":"bobby","alias":"B"}]}}"""
        val aliases = manager("""{"alice":"A","bobby":"B"}""")
        val auth = SvagaAuthManager(context, api, aliases)
        assertTrue(auth.saveAndHydrateToken("test").isSuccess)
        withTimeout(5000) { while (requests.size < 2) delay(10) }
        repeat(36) { auth.refreshAccount() }
        assertEquals(37, requests.count { it == "GET /api/viewer/me" })
        assertEquals(1, requests.count { it == "GET /api/v3/social/aliases" })
        assertTrue(bodies.isEmpty())
    }

    @Test fun deletionUsesLoginInsteadOfNickname() = runBlocking {
        manager("""{"alice":"Bobby"}""").removeAlias("Alice")
        withTimeout(5000) { while (requests.isEmpty()) delay(10) }
        assertEquals(listOf("DELETE /api/v3/social/aliases/alice"), requests)
    }

    @Test fun parallelSyncsReadV3OnceWithoutReposting() = runBlocking {
        response = """{"success":true,"data":{"items":[{"target_login":"Alice","alias":"A"},{"target_login":"bobby","alias":"B"}]}}"""
        val aliases = manager("""{"alice":"old","bobby":"B"}""")
        coroutineScope { repeat(36) { launch { aliases.syncWithServer("test") } } }
        assertEquals(listOf("GET /api/v3/social/aliases"), requests)
        assertEquals("A", aliases.getRawAlias("alice"))
    }

    @Test fun unknownResponseCannotTriggerUpload() = runBlocking {
        response = """{"success":true,"data":{"unrecognized":[]}}"""
        val aliases = manager("""{"alice":"A"}""")
        repeat(36) { aliases.syncWithServer("test") }
        assertEquals(listOf("GET /api/v3/social/aliases"), requests)
    }

    @Test fun missingAliasesAreBatchedAndSingleEditsUseTargetLogin() = runBlocking {
        val aliases = manager((1..201).joinToString(",", "{", "}") { """"user$it":"name$it"""" })
        aliases.syncWithServer("test")
        assertEquals(2, requests.count { it == "POST /api/v3/social/aliases/import" })
        val batches = bodies.map { Json.parseToJsonElement(it).jsonObject.getValue("aliases").jsonArray }
        assertEquals(listOf(200, 1), batches.map { it.size })
        assertTrue(batches.flatten().all { it.jsonObject.keys == setOf("target_login", "alias") })
        assertTrue(api.upsertServerAlias("Alice", "A", "test"))
        assertEquals("""{"target_login":"alice","alias":"A"}""", bodies.last())
    }

    @Test fun accountSwitchNeverUploadsAnotherViewersListOrLegacyAliases() = runBlocking {
        context.tokenPrefs().edit().clear().commit()
        context.prefs().edit().putString("svaga_aliases_json", """{"local":"Legacy"}""").commit()
        val aliases = SvagaAliasManager(context, api, Json)
        val auth = SvagaAuthManager(context, api, aliases)
        assertEquals("Legacy", aliases.getRawAlias("local"))
        response = """{"data":{"items":[{"target_login":"alice","alias":"OnlyForA"}]}}"""
        assertTrue(auth.saveAndHydrateToken("tokenA").isSuccess)
        aliases.syncWithServer("tokenA")
        assertEquals(mapOf("alice" to "OnlyForA"), aliases.getAllAliasesSnapshot())
        auth.logout()
        assertEquals(mapOf("local" to "Legacy"), aliases.getAllAliasesSnapshot())

        viewer = "viewerB"
        response = """{"data":{"items":[]}}"""
        assertTrue(auth.saveAndHydrateToken("tokenB").isSuccess)
        aliases.syncWithServer("tokenB")
        assertTrue(aliases.aliases.value.isEmpty())
        assertTrue(bodies.isEmpty())
        assertEquals(2, requests.count { it == "GET /api/v3/social/aliases" })

        viewer = "VIEWER"
        assertTrue(auth.saveAndHydrateToken("newTokenA").isSuccess)
        aliases.syncWithServer("newTokenA")
        assertEquals("OnlyForA", aliases.getRawAlias("alice"))
        assertEquals(1, bodies.size)
        assertEquals("Bearer newTokenA", calls.last().header("Authorization"))
    }

    @Test fun switchingBackendDiscardsLateResponseAndScopesIndividualWrites() = runBlocking {
        val aliases = manager("""{"alice":"Prod"}""")
        val other = "https://staging.example.org"
        response = """{"data":{"items":[{"target_login":"bobby","alias":"Prod"}]}}"""
        beforeReply = {
            context.prefs().edit().putString(SvagaPlusApi.PREF_SVAGA_BACKEND_URL, other).commit()
            aliases.selectAccount(SvagaViewerAccount("staging", "viewer"))
        }
        aliases.syncWithServer("test")
        assertTrue(aliases.aliases.value.isEmpty())
        assertTrue(bodies.isEmpty())
        beforeReply = {}
        aliases.setAlias("alice", "Stage")
        withTimeout(5000) { while (bodies.isEmpty()) delay(10) }
        assertEquals("staging.example.org", calls.last().url.host)
        assertEquals("Bearer staging", calls.last().header("Authorization"))
        context.prefs().edit().remove(SvagaPlusApi.PREF_SVAGA_BACKEND_URL).commit()
        aliases.selectAccount(SvagaViewerAccount("test", "viewer"))
        assertEquals(mapOf("alice" to "Prod"), aliases.getAllAliasesSnapshot())
    }

    @Test fun logoutDuringRefreshCannotRestoreOldAccount() = runBlocking {
        context.tokenPrefs().edit().clear().commit()
        val aliases = manager()
        val auth = SvagaAuthManager(context, api, aliases)
        assertTrue(auth.saveAndHydrateToken("test").isSuccess)
        aliases.syncWithServer("test")
        beforeReply = { if (it.url.encodedPath == "/api/viewer/me") auth.logout() }
        auth.refreshAccount(syncAliases = true)
        assertEquals(null, auth.currentToken)
        aliases.syncWithServer("test")
        assertEquals(1, requests.count { it == "GET /api/v3/social/aliases" })
    }

    @Test fun unknownTargetStaysLocalWithoutBlockingValidEntriesOrLaterBatches() = runBlocking {
        val aliases = manager((1..201).joinToString(",", "{", "}") { """"user$it":"name$it"""" })
        val saved = mutableListOf<String>()
        importReply = { body ->
            val logins = Json.parseToJsonElement(body).jsonObject.getValue("aliases").jsonArray.map {
                it.jsonObject.getValue("target_login").jsonPrimitive.content
            }
            if ("user17" in logins) {
                404 to """{"success":false,"message":"Target account not found"}"""
            } else {
                saved.addAll(logins)
                200 to """{"success":true}"""
            }
        }
        aliases.syncWithServer("test")
        assertEquals(200, saved.size)
        assertEquals(aliases.aliases.value.keys - "user17", saved.toSet())
        assertEquals("name17", aliases.getRawAlias("user17"))
        assertTrue(bodies.size <= 18)
    }

    @Test fun otherErrorsNeverSplitOrRetryTheBatch() = runBlocking {
        for (status in listOf(401, 404, 429, 503)) {
            val aliases = manager("""{"alice":"A","bobby":"B"}""")
            importReply = { status to """{"message":"Request failed"}""" }
            bodies.clear()
            repeat(2) { aliases.syncWithServer("test") }
            assertEquals(1, bodies.size)
        }
    }
}
