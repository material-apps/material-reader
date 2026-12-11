package com.materialapps.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookAnchorTest {

    @Test
    fun formatJoinsChapterAndOffsetWithColon() {
        assertEquals("2:345", BookAnchor.format(2, 345))
    }

    @Test
    fun parseValidAnchorRoundTrips() {
        val parsed = BookAnchor.parse(BookAnchor.format(2, 345))
        assertEquals(Pair(2, 345), parsed)
        assertEquals("2:345", BookAnchor.format(parsed!!.first, parsed.second))

        assertEquals(Pair(2, 345), BookAnchor.parse("2:345"))
    }

    @Test
    fun parseRejectsMalformedAnchors() {
        // BookAnchor.parse trims, requires exactly two colon-separated
        // integer parts, and rejects negative chapter/offset values.
        val malformed = listOf("", "x:y", "-1:5", "1:-2", "1:2:3")
        for (bad in malformed) {
            assertNull(BookAnchor.parse(bad))
        }
    }
}
