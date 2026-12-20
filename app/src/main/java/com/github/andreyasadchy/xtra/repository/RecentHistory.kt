package com.github.andreyasadchy.xtra.repository

import com.github.andreyasadchy.xtra.BuildConfig
import com.github.andreyasadchy.xtra.model.misc.RecentMessagesResponse
import com.github.andreyasadchy.xtra.svagaplus.SvagaBreadcrumbs
import com.github.andreyasadchy.xtra.util.HttpResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException

private const val REJOIN_DELAY_MS = 750L
private const val RECHECK_TIMEOUT_MS = 1500L
private const val NOT_JOINED = "channel_not_joined"
private val receivedAt = Regex("""(?:^@|;)(?:rm-received-ts|tmi-sent-ts)=(\d+)""")

private fun RecentMessagesResponse.latestTime(): Long? =
    messages.asReversed().firstNotNullOfOrNull { line ->
        receivedAt.find(line.substringBefore(' '))?.groupValues?.get(1)?.toLongOrNull()
    }

internal suspend fun loadRecentHistory(
    json: Json,
    login: String,
    limit: String,
    fetch: suspend (String, Map<String, String>) -> HttpResult,
): RecentMessagesResponse {
    val url = "https://recent-messages.robotty.de/api/v2/recent-messages/".toHttpUrl().newBuilder()
        .addPathSegment(login.lowercase()).addQueryParameter("limit", limit).build().toString()
    val headers = mapOf(
        "User-Agent" to "SvagaTV/${BuildConfig.VERSION_NAME}",
        "Cache-Control" to "no-cache, no-store",
    )
    suspend fun request(): RecentMessagesResponse {
        val result = fetch(url, headers)
        if (result.status !in 200..299) {
            SvagaBreadcrumbs.add("history http=${result.status}")
            throw IOException("History HTTP ${result.status}")
        }
        val history = json.decodeFromString<RecentMessagesResponse>(result.body)
        val age = history.latestTime()?.let { (System.currentTimeMillis() - it) / 1000 }
        SvagaBreadcrumbs.add("history count=${history.messages.size} ageSec=$age notJoined=${history.errorCode == NOT_JOINED}")
        return history
    }

    val first = request()
    // The first request asks the archive to join the channel. A quiet chat alone
    // isn't a reason to poll, and messages missed by the archive cannot be recovered.
    if (first.errorCode != NOT_JOINED || first.messages.isEmpty()) return first
    delay(REJOIN_DELAY_MS)
    val next = try {
        withTimeoutOrNull(RECHECK_TIMEOUT_MS) { request() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
    return if (next != null && (next.latestTime() ?: 0L) > (first.latestTime() ?: 0L)) next else first
}
