package com.github.andreyasadchy.xtra.svagaplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SvagaOAuthTest {

    private val redirect = "https://svagaplus.com/viewer-connect"
    private val state = "4b1f0c5e-state"

    private fun authorize(
        host: String = "id.twitch.tv",
        redirectUri: String = redirect,
        st: String = state,
        responseType: String = "code",
        scheme: String = "https",
    ) = "$scheme://$host/oauth2/authorize?client_id=abc&redirect_uri=" +
        java.net.URLEncoder.encode(redirectUri, "UTF-8") +
        "&response_type=$responseType&state=$st"

    @Test
    fun `new states are random and url safe`() {
        val a = SvagaOAuth.newState()
        val b = SvagaOAuth.newState()
        assertNotEquals(a, b)
        assertTrue(a.length >= 16)
        assertTrue(a.all { it.isLetterOrDigit() || it == '-' })
    }

    @Test
    fun `accepts the authorize url the server builds`() {
        assertTrue(SvagaOAuth.isTrustedAuthorizeUrl(authorize(), redirect, state))
    }

    @Test
    fun `rejects authorize urls that would send the code elsewhere`() {
        assertFalse(SvagaOAuth.isTrustedAuthorizeUrl(authorize(host = "evil.example"), redirect, state))
        assertFalse(SvagaOAuth.isTrustedAuthorizeUrl(authorize(host = "id.twitch.tv.evil.example"), redirect, state))
        assertFalse(SvagaOAuth.isTrustedAuthorizeUrl(authorize(scheme = "http"), redirect, state))
        assertFalse(SvagaOAuth.isTrustedAuthorizeUrl(authorize(redirectUri = "https://evil.example/cb"), redirect, state))
        assertFalse(SvagaOAuth.isTrustedAuthorizeUrl(authorize(st = "other"), redirect, state))
        assertFalse(SvagaOAuth.isTrustedAuthorizeUrl(authorize(responseType = "token"), redirect, state))
        assertFalse(SvagaOAuth.isTrustedAuthorizeUrl("not a url", redirect, state))
    }

    @Test
    fun `ignores urls that are not the redirect`() {
        assertNull(SvagaOAuth.parseCallback("https://id.twitch.tv/oauth2/authorize?state=$state", redirect, state))
        assertNull(SvagaOAuth.parseCallback("https://svagaplus.com/viewer/settings?code=x&state=$state", redirect, state))
        assertNull(SvagaOAuth.parseCallback("https://svagaplus.com.evil.example/viewer-connect?code=x&state=$state", redirect, state))
    }

    @Test
    fun `reads the code when the state matches`() {
        val result = SvagaOAuth.parseCallback("$redirect?code=abc123&scope=&state=$state", redirect, state)
        assertEquals(SvagaOAuth.Callback.Code("abc123"), result)
        assertEquals(
            SvagaOAuth.Callback.Code("abc123"),
            SvagaOAuth.parseCallback("HTTPS://SvagaPlus.com/viewer-connect/?state=$state&code=abc123", redirect, state),
        )
    }

    @Test
    fun `refuses a code whose state does not match`() {
        assertEquals(
            SvagaOAuth.Callback.StateMismatch,
            SvagaOAuth.parseCallback("$redirect?code=abc123&state=forged", redirect, state),
        )
        assertEquals(
            SvagaOAuth.Callback.StateMismatch,
            SvagaOAuth.parseCallback("$redirect?code=abc123", redirect, state),
        )
    }

    @Test
    fun `reports a denied consent with its decoded description`() {
        val result = SvagaOAuth.parseCallback(
            "$redirect?error=access_denied&error_description=The+user+denied+you+access&state=$state",
            redirect,
            state,
        )
        assertEquals(SvagaOAuth.Callback.Denied("access_denied", "The user denied you access"), result)
    }

    @Test
    fun `a redirect without code or error is incomplete`() {
        assertEquals(SvagaOAuth.Callback.Incomplete, SvagaOAuth.parseCallback("$redirect?state=$state", redirect, state))
    }
}
