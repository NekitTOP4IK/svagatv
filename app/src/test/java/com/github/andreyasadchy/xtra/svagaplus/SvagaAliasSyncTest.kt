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
    private var response = """{"success":true,"data":{"items":[]}}"""
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val path = request.url.encodedPath
        requests.add("${request.method} $path")
        request.body?.let { bodies.add(Buffer().apply { it.writeTo(this) }.readUtf8()) }
        val payload = when {
            path == "/api/viewer/me" -> """{"success":true,"twitch_username":"viewer","is_linked":false}"""
            request.method == "GET" -> response
            else -> """{"success":true}"""
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
            .message("").body(payload.toResponseBody()).build()
    }.build()
    private val api = SvagaPlusApi(context, client, Json)

    private fun manager(local: String = "{}"): SvagaAliasManager {
        context.prefs().edit().putString("svaga_aliases_json", local).commit()
        return SvagaAliasManager(context, api, Json)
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
        context.tokenPrefs().edit().putString("svaga_viewer_token", "test").commit()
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
}
