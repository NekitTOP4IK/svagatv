package com.github.andreyasadchy.xtra.svagaplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SvagaJwtTest {

    // Header {"alg":"HS256","typ":"JWT"}; payload {"sub":"4812","type":"viewer","iat":1795000000,"exp":1797592000}
    private val viewerToken =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9." +
            "eyJzdWIiOiI0ODEyIiwidHlwZSI6InZpZXdlciIsImlhdCI6MTc5NTAwMDAwMCwiZXhwIjoxNzk3NTkyMDAwfQ." +
            "c2lnbmF0dXJl"

    @Test
    fun `decodes viewer claims without verifying the signature`() {
        val claims = SvagaJwt.decode(viewerToken)!!
        assertEquals("4812", claims.subject)
        assertEquals("viewer", claims.type)
        assertEquals(1795000000L, claims.issuedAtSec)
        assertEquals(1797592000L, claims.expiresAtSec)
    }

    @Test
    fun `accepts a numeric subject and a Bearer prefix`() {
        // payload {"sub":7,"type":"viewer"}
        val token = "Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOjcsInR5cGUiOiJ2aWV3ZXIifQ.x"
        val claims = SvagaJwt.decode(token)!!
        assertEquals("7", claims.subject)
        assertNull(claims.expiresAtSec)
    }

    @Test
    fun `returns null for malformed tokens`() {
        assertNull(SvagaJwt.decode(""))
        assertNull(SvagaJwt.decode("garbage"))
        assertNull(SvagaJwt.decode("a.b"))
        assertNull(SvagaJwt.decode("a.!!!.c"))
        assertNull(SvagaJwt.decode("a.bm90IGpzb24.c"))
    }

    @Test
    fun `corrupting a token changes only its signature`() {
        val broken = SvagaJwt.corruptSignature(viewerToken)
        assertFalse(broken == viewerToken)
        assertEquals(viewerToken.substringBeforeLast('.'), broken.substringBeforeLast('.'))
        assertEquals(SvagaJwt.decode(viewerToken), SvagaJwt.decode(broken))
    }

    @Test
    fun `server rejects tokens with 401 or 422`() {
        assertTrue(SvagaAuthManager.isRejectedTokenStatus(401))
        assertTrue(SvagaAuthManager.isRejectedTokenStatus(422))
        assertFalse(SvagaAuthManager.isRejectedTokenStatus(0))
        assertFalse(SvagaAuthManager.isRejectedTokenStatus(403))
        assertFalse(SvagaAuthManager.isRejectedTokenStatus(429))
        assertFalse(SvagaAuthManager.isRejectedTokenStatus(500))
    }
}
