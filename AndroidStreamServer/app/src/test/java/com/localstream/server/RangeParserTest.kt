package com.localstream.server

import com.localstream.server.server.HttpRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RangeParserTest {

    @Test
    fun testStandardRangeRequest() {
        val range = HttpRange.parse("bytes=0-499", 10000L)!!
        assertEquals(0L, range.start)
        assertEquals(499L, range.end)
        assertEquals(500L, range.length)
    }

    @Test
    fun testOpenEndedRangeRequest() {
        val range = HttpRange.parse("bytes=2048-", 10000L)!!
        assertEquals(2048L, range.start)
        assertEquals(9999L, range.end)
        assertEquals(7952L, range.length)
    }

    @Test
    fun testSuffixRangeRequest() {
        val range = HttpRange.parse("bytes=-500", 10000L)!!
        assertEquals(9500L, range.start)
        assertEquals(9999L, range.end)
        assertEquals(500L, range.length)
    }

    @Test
    fun testOutOfBoundsRangeRequest() {
        assertNull(HttpRange.parse("bytes=12000-15000", 10000L))
    }
}
