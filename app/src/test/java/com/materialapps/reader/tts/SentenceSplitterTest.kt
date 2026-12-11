package com.materialapps.reader.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceSplitterTest {

    @Test
    fun simpleSplitsAfterTerminatorBeforeUppercase() {
        assertEquals(
            listOf("One.", "Two!", "Three?"),
            SentenceSplitter.split("One. Two! Three?"),
        )
    }

    @Test
    fun abbreviationDoesNotSplitAfterMr() {
        // "Mr." is in the splitter's abbreviation set, so no boundary is
        // taken after it even though "Smith" starts with an uppercase letter.
        assertEquals(
            listOf("Mr. Smith went home.", "He slept."),
            SentenceSplitter.split("Mr. Smith went home. He slept."),
        )
    }

    @Test
    fun ellipsisAndRunSplitOnlyAfterFinalTerminator() {
        // Per the splitter's documented heuristic, runs such as "..." or "?!"
        // split only after their final terminator: the earlier characters are
        // not followed by whitespace or the end of the text, so no boundary
        // is taken there. Expected: ["Wait...", "What?!"].
        assertEquals(
            listOf("Wait...", "What?!"),
            SentenceSplitter.split("Wait... What?!"),
        )
    }

    @Test
    fun trailingFragmentWithoutTerminatorIsKept() {
        assertEquals(
            listOf("Hello world"),
            SentenceSplitter.split("Hello world"),
        )
    }

    @Test
    fun emptyAndBlankYieldEmptyList() {
        assertEquals(emptyList<String>(), SentenceSplitter.split(""))
        assertEquals(emptyList<String>(), SentenceSplitter.split("   \n\t "))
    }
}
