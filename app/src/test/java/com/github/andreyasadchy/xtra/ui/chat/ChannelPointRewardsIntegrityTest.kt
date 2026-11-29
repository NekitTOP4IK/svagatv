package com.github.andreyasadchy.xtra.ui.chat

import android.app.Application
import com.github.andreyasadchy.xtra.util.C
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Twitch refuses redemptions with "failed integrity check" without the twitch.tv integrity token. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ChannelPointRewardsIntegrityTest {

    private val web = mapOf(C.HEADER_CLIENT_ID to "web-client", C.HEADER_TOKEN to "OAuth web-token")

    private fun captured(token: String, integrity: String? = "integrity-token") = JSONObject().apply {
        put("Client-Id", "web-client")
        put("Authorization", token)
        put("X-Device-Id", "device")
        integrity?.let { put("Client-Integrity", it) }
    }.toString()

    @Test
    fun `captured check headers for the same web token are used`() {
        val headers = ChannelPointRewardsSessionProvider.withIntegrity(web, captured("OAuth web-token"))
        assertEquals("integrity-token", headers["Client-Integrity"])
        assertEquals("device", headers["X-Device-Id"])
        assertEquals("OAuth web-token", headers[C.HEADER_TOKEN])
    }

    @Test
    fun `a check made for another account is ignored`() {
        assertSame(web, ChannelPointRewardsSessionProvider.withIntegrity(web, captured("OAuth tv-token")))
    }

    @Test
    fun `headers without an integrity token, expired or broken ones fall back to the web pair`() {
        assertSame(web, ChannelPointRewardsSessionProvider.withIntegrity(web, captured("OAuth web-token", integrity = null)))
        assertSame(web, ChannelPointRewardsSessionProvider.withIntegrity(web, null))
        assertSame(web, ChannelPointRewardsSessionProvider.withIntegrity(web, "not json"))
    }
}
