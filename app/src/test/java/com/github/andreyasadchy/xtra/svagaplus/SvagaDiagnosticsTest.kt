package com.github.andreyasadchy.xtra.svagaplus

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class SvagaDiagnosticsTest {

    @Test
    fun `classifies network exceptions including nested causes`() {
        assertEquals(SvagaErrorKind.TIMEOUT, SvagaDiagnostics.classifyException(SocketTimeoutException("timeout")))
        assertEquals(SvagaErrorKind.DNS, SvagaDiagnostics.classifyException(UnknownHostException("svagaplus.com")))
        assertEquals(SvagaErrorKind.SSL, SvagaDiagnostics.classifyException(SSLHandshakeException("cert")))
        assertEquals(SvagaErrorKind.NETWORK, SvagaDiagnostics.classifyException(ConnectException("refused")))
        assertEquals(
            SvagaErrorKind.TIMEOUT,
            SvagaDiagnostics.classifyException(IOException("wrapper", SocketTimeoutException("read timed out"))),
        )
    }

    @Test
    fun `classifies http failures accurately by stage and server message`() {
        assertEquals(
            SvagaErrorKind.REDIRECT_MISMATCH,
            SvagaDiagnostics.classifyHttp(400, "Invalid redirect_uri", SvagaErrorStage.AUTHORIZE_URL),
        )
        assertEquals(
            SvagaErrorKind.TWITCH_CODE_EXCHANGE,
            SvagaDiagnostics.classifyHttp(400, "Failed to get Twitch token", SvagaErrorStage.EXCHANGE_CODE),
        )
        assertEquals(
            SvagaErrorKind.TOKEN_REJECTED,
            SvagaDiagnostics.classifyHttp(401, "Token has expired", SvagaErrorStage.VERIFY_TOKEN),
        )
        assertEquals(
            SvagaErrorKind.TOKEN_REJECTED,
            SvagaDiagnostics.classifyHttp(422, "Signature verification failed", SvagaErrorStage.VERIFY_TOKEN),
        )
        assertEquals(
            SvagaErrorKind.RATE_LIMITED,
            SvagaDiagnostics.classifyHttp(429, "Too many requests", SvagaErrorStage.EXCHANGE_CODE),
        )
        assertEquals(
            SvagaErrorKind.SERVER_UNAVAILABLE,
            SvagaDiagnostics.classifyHttp(522, null, SvagaErrorStage.EXCHANGE_CODE),
        )
        assertEquals(
            SvagaErrorKind.SERVER_ERROR,
            SvagaDiagnostics.classifyHttp(500, "Internal server error", SvagaErrorStage.EXCHANGE_CODE),
        )
    }

    @Test
    fun `sanitizes urls and redacts secrets from diagnostic text`() {
        assertEquals(
            "https://svagaplus.com/viewer-connect",
            SvagaDiagnostics.sanitizeUrl("https://svagaplus.com/viewer-connect?code=secret123&state=abc-state#frag"),
        )
        assertEquals("https://svagaplus.com", SvagaDiagnostics.sanitizeHost("https://svagaplus.com/api/viewer/me?a=1"))

        val fakeJwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOjEyM30.supersecretSignature"
        val sanitized = SvagaDiagnostics.sanitizeText("Authorization: Bearer $fakeJwt code=mycode123 state=mystate\nnext")!!
        assertFalse(sanitized.contains("supersecretSignature"))
        assertFalse(sanitized.contains("mycode123"))
        assertFalse(sanitized.contains("mystate"))
        assertFalse(sanitized.contains("\n"))
        assertTrue(sanitized.contains("<redacted"))
    }

    @Test
    fun `builds valid X-SvagaPlus-Client header for release and dev versions`() {
        assertEquals("svagatv/0.1.1 android", SvagaDiagnostics.clientHeaderValue("0.1.1"))
        assertEquals("svagatv/0.1.1-dev android", SvagaDiagnostics.clientHeaderValue("0.1.1-DEV"))
        assertEquals("svagatv/0.1.1-debug android", SvagaDiagnostics.clientHeaderValue("0.1.1-DEBUG"))
        assertNull(SvagaDiagnostics.clientHeaderValue("bad version!"))
    }

    @Test
    fun `formats readable debug report without leaking secrets`() {
        val info = SvagaDiagnostics.fromException(
            stage = SvagaErrorStage.EXCHANGE_CODE,
            endpoint = "POST /api/auth/twitch/viewer",
            backendUrl = "https://svagaplus.com",
            error = SocketTimeoutException("read timed out"),
            durationMs = 30_012L,
        )
        val report = SvagaDiagnostics.formatReport(
            info = info,
            appVersion = "0.1.1",
            versionCode = 20,
            buildType = "release",
            androidRelease = "14",
            sdkInt = 34,
            deviceModel = "Google Pixel 8",
        )
        assertTrue(report.contains("SvagaTV Debug Report"))
        assertTrue(report.contains("stage: exchange_oauth_code"))
        assertTrue(report.contains("endpoint: POST /api/auth/twitch/viewer"))
        assertTrue(report.contains("kind: TIMEOUT"))
        assertTrue(report.contains("duration_ms: 30012"))
        assertTrue(report.contains("exception: SocketTimeoutException"))
        assertTrue(info.userMessage.contains("30.0 с"))
    }

    @Test
    fun `breadcrumbs keep last 15 entries and redact url query strings and secrets`() {
        SvagaBreadcrumbs.clear()
        repeat(18) { i ->
            SvagaBreadcrumbs.add("GET https://svagaplus.com/viewer-connect?code=secret$i&state=st$i step=$i")
        }
        val snap = SvagaBreadcrumbs.snapshot()
        assertEquals(15, snap.size)
        assertTrue(snap.first().contains("step=3"))
        assertTrue(snap.last().contains("step=17"))
        snap.forEach { entry ->
            assertFalse(entry.contains("secret"))
            assertFalse(entry.contains("code="))
        }
        SvagaBreadcrumbs.clear()
    }

    @Test
    fun `extractStacktrace keeps relevant frames and caps output`() {
        val err = SocketTimeoutException("read timed out")
        val frames = SvagaDiagnostics.extractStacktrace(err, maxFrames = 5)
        assertTrue(frames.first().contains("SocketTimeoutException"))
        assertTrue(frames.size <= 5)
    }

    @Test
    fun `buildBugReportJson honors anonymous flag and redacts comment secrets`() {
        val info = SvagaDiagnosticInfo(
            stage = SvagaErrorStage.EXCHANGE_CODE,
            kind = SvagaErrorKind.TIMEOUT,
            userMessage = "timeout",
            endpoint = "POST /api/auth/twitch/viewer",
            backendHost = "https://svagaplus.com",
            durationMs = 30_000L,
            network = SvagaNetworkSnapshot(type = "cellular", vpn = false),
            breadcrumbs = listOf("12:00:00 POST /api/auth/twitch/viewer -> TIMEOUT"),
            stacktrace = listOf("SocketTimeoutException: read timed out"),
        )

        val named = SvagaDiagnostics.buildBugReportJson(
            info = info,
            userComment = "на МТС token=abc123",
            anonymous = false,
            reporterLogin = "@Olesha_Viewer",
        )
        assertFalse(named["anonymous"]!!.jsonPrimitive.boolean)
        assertEquals("Olesha_Viewer", named["reporter_login"]!!.jsonPrimitive.content)
        assertEquals("cellular", named["network"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertFalse(named["user_comment"]!!.jsonPrimitive.content.contains("abc123"))
        assertEquals(1, named["breadcrumbs"]!!.jsonArray.size)
        assertEquals(1, named["stacktrace"]!!.jsonArray.size)

        val anon = SvagaDiagnostics.buildBugReportJson(
            info = info,
            userComment = "без ника",
            anonymous = true,
            reporterLogin = "@Olesha_Viewer",
        )
        assertTrue(anon["anonymous"]!!.jsonPrimitive.boolean)
        assertFalse(anon.containsKey("reporter_login"))
    }

    @Test
    fun `bug report rate limit has dedicated user message`() {
        val msg = SvagaDiagnostics.userMessageFor(SvagaErrorKind.RATE_LIMITED, SvagaErrorStage.BUG_REPORT, httpStatus = 429)
        assertTrue(msg.contains("Слишком много отчётов"))
    }

    @Test
    fun `crash reporter serializes and deserializes sanitized crash reports`() {
        val err = IllegalStateException("boom token=secret123 Bearer abcdefghijklmnop")
        val raw = SvagaCrashReporter.serializeCrash(
            threadName = "main",
            throwable = err,
            network = SvagaNetworkSnapshot(type = "wifi", vpn = true),
            breadcrumbs = listOf("12:00:00 screen MainActivity"),
            timestampUtc = "2026-12-20T09:00:00Z",
        )
        assertFalse(raw.contains("secret123"))
        assertFalse(raw.contains("abcdefghijklmnop"))

        val parsed = SvagaCrashReporter.deserializeCrash(raw)!!
        assertEquals(SvagaErrorStage.APP_CRASH, parsed.stage)
        assertEquals(SvagaErrorKind.UNCAUGHT_EXCEPTION, parsed.kind)
        assertEquals("IllegalStateException", parsed.exceptionClass)
        assertEquals("wifi", parsed.network?.type)
        assertEquals(true, parsed.network?.vpn)
        assertTrue(parsed.detail!!.contains("thread=main"))
        assertEquals(listOf("12:00:00 screen MainActivity"), parsed.breadcrumbs)
        assertTrue(parsed.stacktrace.isNotEmpty())
        assertNull(SvagaCrashReporter.deserializeCrash("not valid json"))
    }
}
