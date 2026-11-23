package com.github.andreyasadchy.xtra.svagaplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SvagaIsoTimeTest {

    @Test
    fun `parses utc timestamps with and without fractions`() {
        assertEquals(1_749_996_800_000L, SvagaIsoTime.parseMillis("2025-06-15T14:13:20Z"))
        assertEquals(1_749_996_800_123L, SvagaIsoTime.parseMillis("2025-06-15T14:13:20.123Z"))
        assertEquals(1_749_996_800_123L, SvagaIsoTime.parseMillis("2025-06-15T14:13:20.123456+00:00"))
        assertEquals(1_749_996_780_000L, SvagaIsoTime.parseMillis("2025-06-15T14:13Z"))
    }

    @Test
    fun `applies explicit offsets and treats a missing zone as utc`() {
        assertEquals(1_749_996_800_000L, SvagaIsoTime.parseMillis("2025-06-15T17:13:20+03:00"))
        assertEquals(1_749_996_800_000L, SvagaIsoTime.parseMillis("2025-06-15T09:13:20-0500"))
        assertEquals(1_749_996_800_000L, SvagaIsoTime.parseMillis("2025-06-15T14:13:20"))
        assertEquals(1_749_996_800_000L, SvagaIsoTime.parseMillis("2025-06-15 14:13:20z"))
    }

    @Test
    fun `handles leap days and dates before 1970`() {
        assertEquals(951_782_400_000L, SvagaIsoTime.parseMillis("2000-02-29T00:00:00Z"))
        assertEquals(-86_400_000L, SvagaIsoTime.parseMillis("1969-12-31T00:00:00Z"))
    }

    @Test
    fun `rejects malformed or out of range input`() {
        assertNull(SvagaIsoTime.parseMillis(""))
        assertNull(SvagaIsoTime.parseMillis("soon"))
        assertNull(SvagaIsoTime.parseMillis("2025-13-01T00:00:00Z"))
        assertNull(SvagaIsoTime.parseMillis("2025-02-30T00:00:00Z"))
        assertNull(SvagaIsoTime.parseMillis("2025-06-15T25:00:00Z"))
        assertNull(SvagaIsoTime.parseMillis("2025-06-15"))
    }
}
