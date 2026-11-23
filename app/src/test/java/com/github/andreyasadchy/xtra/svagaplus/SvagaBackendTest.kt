package com.github.andreyasadchy.xtra.svagaplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SvagaBackendTest {

    private val staging = "https://staging.example.test"

    @Test
    fun `normalize trims spaces and trailing slashes`() {
        assertEquals("https://svagaplus.com", SvagaBackend.normalize("  https://svagaplus.com/// "))
        assertEquals("http://localhost:5170", SvagaBackend.normalize("http://localhost:5170/"))
    }

    @Test
    fun `normalize rejects non http urls and empty hosts`() {
        assertNull(SvagaBackend.normalize(null))
        assertNull(SvagaBackend.normalize(""))
        assertNull(SvagaBackend.normalize("svagaplus.com"))
        assertNull(SvagaBackend.normalize("ftp://svagaplus.com"))
        assertNull(SvagaBackend.normalize("https://"))
        assertNull(SvagaBackend.normalize("javascript:alert(1)"))
    }

    @Test
    fun `presets always start with prod and hide missing staging`() {
        val withoutStaging = SvagaBackend.presets(stagingUrl = "", includeLocal = false)
        assertEquals(listOf(SvagaBackend.Kind.PROD), withoutStaging.map { it.kind })
        assertEquals(SvagaBackend.PROD_URL, withoutStaging.first().url)

        val all = SvagaBackend.presets(stagingUrl = "$staging/", includeLocal = true)
        assertEquals(
            listOf(SvagaBackend.Kind.PROD, SvagaBackend.Kind.STAGING, SvagaBackend.Kind.LOCAL),
            all.map { it.kind },
        )
        assertEquals(staging, all[1].url)
        assertEquals(SvagaBackend.LOCAL_URL, all[2].url)
    }

    @Test
    fun `kind and label describe the active backend`() {
        assertEquals(SvagaBackend.Kind.PROD, SvagaBackend.kindOf("https://svagaplus.com/", staging))
        assertEquals(SvagaBackend.Kind.STAGING, SvagaBackend.kindOf(staging, staging))
        assertEquals(SvagaBackend.Kind.LOCAL, SvagaBackend.kindOf("http://localhost:5170", staging))
        assertEquals(SvagaBackend.Kind.CUSTOM, SvagaBackend.kindOf("https://other.example.test", staging))
        assertEquals(SvagaBackend.Kind.CUSTOM, SvagaBackend.kindOf(staging, stagingUrl = ""))

        assertEquals("prod", SvagaBackend.label("https://svagaplus.com", staging))
        assertEquals("staging", SvagaBackend.label(staging, staging))
        assertEquals("local", SvagaBackend.label("http://localhost:5170", staging))
        assertEquals("other.example.test:8443", SvagaBackend.label("https://other.example.test:8443", staging))
    }

    @Test
    fun `prod keeps legacy storage keys while other backends get their own`() {
        assertEquals("", SvagaBackend.storageSuffix("https://svagaplus.com"))
        assertEquals("", SvagaBackend.storageSuffix("https://svagaplus.com/"))

        val stagingSuffix = SvagaBackend.storageSuffix(staging)
        val localSuffix = SvagaBackend.storageSuffix("http://localhost:5170")
        assertTrue(stagingSuffix.isNotEmpty())
        assertTrue(localSuffix.isNotEmpty())
        assertNotEquals(stagingSuffix, localSuffix)
        assertEquals(stagingSuffix, SvagaBackend.storageSuffix("$staging/"))
        assertFalse(stagingSuffix.contains("/"))
    }

    @Test
    fun `invalid backend urls fall back to the prod storage keys`() {
        assertEquals("", SvagaBackend.storageSuffix("not a url"))
    }
}
