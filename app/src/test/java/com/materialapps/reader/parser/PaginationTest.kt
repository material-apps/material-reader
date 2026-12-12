package com.materialapps.reader.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PaginationTest {

    // ---- hand-built measurement helpers -----------------------------------

    /** Lines partitioning [text] into chunks of [chunkSize] (last may be shorter). */
    private fun linesOf(text: String, chunkSize: Int, heightPx: Float): List<MeasuredLine> =
        if (text.isEmpty()) {
            emptyList()
        } else {
            (0 until text.length step chunkSize).map { start ->
                MeasuredLine(
                    startOffset = start,
                    endOffset = minOf(start + chunkSize, text.length),
                    heightPx = heightPx,
                )
            }
        }

    private fun paragraph(
        blockIndex: Int,
        text: String,
        chunkSize: Int,
        lineHeightPx: Float,
    ): MeasuredBlock = MeasuredBlock(
        blockIndex = blockIndex,
        block = BookBlock.Paragraph(text),
        lines = linesOf(text, chunkSize, lineHeightPx),
    )

    private fun heading(
        blockIndex: Int,
        text: String,
        chunkSize: Int,
        lineHeightPx: Float,
        level: Int = 1,
    ): MeasuredBlock = MeasuredBlock(
        blockIndex = blockIndex,
        block = BookBlock.Heading(level, text),
        lines = linesOf(text, chunkSize, lineHeightPx),
    )

    private fun assertSlice(
        slice: PageSlice,
        chapterIndex: Int,
        startBlockIndex: Int,
        startOffsetInBlock: Int,
        endBlockIndex: Int,
        endOffsetInBlock: Int,
        usedHeightPx: Float,
    ) {
        assertEquals(chapterIndex, slice.chapterIndex)
        assertEquals(startBlockIndex, slice.startBlockIndex)
        assertEquals(startOffsetInBlock, slice.startOffsetInBlock)
        assertEquals(endBlockIndex, slice.endBlockIndex)
        assertEquals(endOffsetInBlock, slice.endOffsetInBlock)
        assertEquals(usedHeightPx, slice.usedHeightPx, 0.001f)
    }

    // ---- tests -------------------------------------------------------------

    @Test
    fun singlePageFitsAll() {
        val chapter = BookChapter(
            index = 0,
            title = "Ch",
            blocks = listOf(
                BookBlock.Paragraph("aaaaaaaaaa"),
                BookBlock.Paragraph("bbbbbbbbbb"),
            ),
        )
        val measured = listOf(
            paragraph(0, "aaaaaaaaaa", chunkSize = 5, lineHeightPx = 20f),
            paragraph(1, "bbbbbbbbbb", chunkSize = 5, lineHeightPx = 20f),
        )

        val pages = Paginator.sliceChapter(chapter, measured, pageHeightPx = 200f)

        assertEquals(1, pages.size)
        assertSlice(pages[0], chapterIndex = 0, startBlockIndex = 0, startOffsetInBlock = 0, endBlockIndex = 1, endOffsetInBlock = 10, usedHeightPx = 80f)

        // contains(): half-open [start, end), chapter must match.
        val slice = pages[0]
        assertTrue(slice.contains(0, 0, 0))
        assertTrue(slice.contains(0, 1, 9))
        assertFalse(slice.contains(0, 1, 10))
        assertFalse(slice.contains(1, 0, 0))
    }

    @Test
    fun pageBreakAtLineBoundary() {
        val chapter = BookChapter(
            index = 0,
            title = "Ch",
            blocks = listOf(
                BookBlock.Paragraph("aaaaaaaaaa"),
                BookBlock.Paragraph("bbbbbbbbbb"),
            ),
        )
        val measured = listOf(
            paragraph(0, "aaaaaaaaaa", chunkSize = 5, lineHeightPx = 20f),
            paragraph(1, "bbbbbbbbbb", chunkSize = 5, lineHeightPx = 20f),
        )

        // Page fits exactly 3 lines: both lines of block 0 + first of block 1.
        val pages = Paginator.sliceChapter(chapter, measured, pageHeightPx = 60f)

        assertEquals(2, pages.size)
        assertSlice(pages[0], 0, 0, 0, 1, 5, 60f)
        assertSlice(pages[1], 0, 1, 5, 1, 10, 20f)
        // The break offset belongs to page 2, not page 1 (end-exclusive).
        assertTrue(pages[0].contains(0, 1, 4))
        assertFalse(pages[0].contains(0, 1, 5))
        assertTrue(pages[1].contains(0, 1, 5))
    }

    @Test
    fun headingKeepWithNext() {
        val chapter = BookChapter(
            index = 0,
            title = "Ch",
            blocks = listOf(
                BookBlock.Paragraph("aaaaaaaaaa"), // 2 lines x 20 = 40
                BookBlock.Heading(1, "Headhd"), // 1 line x 30
                BookBlock.Paragraph("bbbbbbbbbb"), // 2 lines x 20
            ),
        )
        val measured = listOf(
            paragraph(0, "aaaaaaaaaa", chunkSize = 5, lineHeightPx = 20f),
            heading(1, "Headhd", chunkSize = 6, lineHeightPx = 30f),
            paragraph(2, "bbbbbbbbbb", chunkSize = 5, lineHeightPx = 20f),
        )

        // After block 0, used=40, remaining=40. Heading (30) fits alone, but
        // heading + next block's first line (20) = 50 > 40: break before it.
        val pages = Paginator.sliceChapter(chapter, measured, pageHeightPx = 80f)

        assertEquals(2, pages.size)
        assertSlice(pages[0], 0, 0, 0, 1, 0, 40f)
        assertSlice(pages[1], 0, 1, 0, 2, 10, 70f)
    }

    @Test
    fun headingAtTopNoBreak() {
        val chapter = BookChapter(
            index = 0,
            title = "Ch",
            blocks = listOf(
                BookBlock.Heading(1, "Headhd"), // 1 line x 30
                BookBlock.Paragraph("bbbbbbbbbb"), // 2 lines x 20
            ),
        )
        val measured = listOf(
            heading(0, "Headhd", chunkSize = 6, lineHeightPx = 30f),
            paragraph(1, "bbbbbbbbbb", chunkSize = 5, lineHeightPx = 20f),
        )

        // Heading + next first line (50) exceeds the page (40), but the
        // heading is at the page top, so it stays; the paragraph then flows
        // to page 2 by the normal line rule.
        val pages = Paginator.sliceChapter(chapter, measured, pageHeightPx = 40f)

        assertEquals(2, pages.size)
        assertSlice(pages[0], 0, 0, 0, 1, 0, 30f)
        assertSlice(pages[1], 0, 1, 0, 1, 10, 40f)
    }

    @Test
    fun imageOverflowAlone() {
        val chapter = BookChapter(
            index = 0,
            title = "Ch",
            blocks = listOf(
                BookBlock.Paragraph("aaaaa"),
                BookBlock.Image("imgalt"),
                BookBlock.Paragraph("bbbbb"),
            ),
        )
        val image = MeasuredBlock(
            blockIndex = 1,
            block = BookBlock.Image("imgalt"),
            lines = emptyList(),
            fixedHeightPx = null,
        )
        val measured = listOf(
            paragraph(0, "aaaaa", chunkSize = 5, lineHeightPx = 20f),
            image,
            paragraph(2, "bbbbb", chunkSize = 5, lineHeightPx = 20f),
        )

        // Image height (200 via param) exceeds the page height (100): alone.
        assertEquals(200f, Paginator.sliceHeightOf(image, separatorHeightPx = 48f, imageHeightPx = 200f), 0.001f)
        val pages = Paginator.sliceChapter(
            chapter,
            measured,
            pageHeightPx = 100f,
            imageHeightPx = 200f,
        )

        assertEquals(3, pages.size)
        assertSlice(pages[0], 0, 0, 0, 1, 0, 20f)
        assertSlice(pages[1], 0, 1, 0, 2, 0, 200f)
        assertSlice(pages[2], 0, 2, 0, 2, 5, 20f)
    }

    @Test
    fun separatorHeight() {
        val chapter = BookChapter(
            index = 0,
            title = "Ch",
            blocks = listOf(
                BookBlock.Paragraph("aaaaa"),
                BookBlock.Separator,
                BookBlock.Paragraph("bbbbb"),
            ),
        )
        val separator = MeasuredBlock(
            blockIndex = 1,
            block = BookBlock.Separator,
            lines = emptyList(),
            fixedHeightPx = null,
        )
        val measured = listOf(
            paragraph(0, "aaaaa", chunkSize = 5, lineHeightPx = 20f),
            separator,
            paragraph(2, "bbbbb", chunkSize = 5, lineHeightPx = 20f),
        )

        // fixedHeightPx null -> the separatorHeightPx param (30f) is used.
        assertEquals(30f, Paginator.sliceHeightOf(separator, separatorHeightPx = 30f, imageHeightPx = 360f), 0.001f)
        val pages = Paginator.sliceChapter(
            chapter,
            measured,
            pageHeightPx = 45f,
            separatorHeightPx = 30f,
        )

        assertEquals(3, pages.size)
        assertSlice(pages[0], 0, 0, 0, 1, 0, 20f)
        assertSlice(pages[1], 0, 1, 0, 2, 0, 30f)
        assertSlice(pages[2], 0, 2, 0, 2, 5, 20f)
    }

    @Test
    fun findPageForOffset() {
        val chapter = BookChapter(
            index = 0,
            title = "Ch",
            blocks = listOf(
                BookBlock.Paragraph("aaaaaaaaaa"),
                BookBlock.Paragraph("bbbbbbbbbb"),
            ),
        )
        val measured = listOf(
            paragraph(0, "aaaaaaaaaa", chunkSize = 5, lineHeightPx = 20f),
            paragraph(1, "bbbbbbbbbb", chunkSize = 5, lineHeightPx = 20f),
        )
        val pages = Paginator.sliceChapter(chapter, measured, pageHeightPx = 60f)
        assertEquals(2, pages.size)

        // blockStartOffsets = [0, 12]; page 2 starts at char 12 + 5 = 17.
        // plainText length = 22.
        assertEquals(0, Paginator.findPageForOffset(pages, chapter, charOffset = -5))
        assertEquals(0, Paginator.findPageForOffset(pages, chapter, charOffset = 0))
        assertEquals(0, Paginator.findPageForOffset(pages, chapter, charOffset = 16))
        assertEquals(1, Paginator.findPageForOffset(pages, chapter, charOffset = 17))
        assertEquals(1, Paginator.findPageForOffset(pages, chapter, charOffset = 22))
        assertEquals(1, Paginator.findPageForOffset(pages, chapter, charOffset = 1000))
        assertEquals(0, Paginator.findPageForOffset(emptyList(), chapter, charOffset = 5))
    }

    @Test
    fun anchorCharOffset() {
        val chapter = BookChapter(
            index = 0,
            title = "Ch",
            blocks = listOf(
                BookBlock.Paragraph("aaaaaaaaaa"),
                BookBlock.Paragraph("bbbbbbbbbb"),
            ),
        )

        // blockStartOffsets = [0, 12]
        assertEquals(0, Paginator.anchorCharOffset(chapter, blockIndex = 0, offsetInBlock = 0))
        assertEquals(15, Paginator.anchorCharOffset(chapter, blockIndex = 1, offsetInBlock = 3))
        // Bounds are coerced, not thrown: offset capped at block length,
        // block index capped at the last block, negatives to 0.
        assertEquals(22, Paginator.anchorCharOffset(chapter, blockIndex = 1, offsetInBlock = 999))
        assertEquals(13, Paginator.anchorCharOffset(chapter, blockIndex = 99, offsetInBlock = 1))
        assertEquals(0, Paginator.anchorCharOffset(chapter, blockIndex = -1, offsetInBlock = -5))
    }

    @Test
    fun sizeMismatchThrows() {
        val chapter = BookChapter(
            index = 0,
            title = "Ch",
            blocks = listOf(
                BookBlock.Paragraph("aaaaa"),
                BookBlock.Paragraph("bbbbb"),
            ),
        )
        val tooFew = listOf(paragraph(0, "aaaaa", chunkSize = 5, lineHeightPx = 20f))
        val tooMany = tooFew + paragraph(1, "bbbbb", chunkSize = 5, lineHeightPx = 20f) +
            paragraph(2, "ccccc", chunkSize = 5, lineHeightPx = 20f)

        assertThrows(IllegalArgumentException::class.java) {
            Paginator.sliceChapter(chapter, tooFew, pageHeightPx = 100f)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Paginator.sliceChapter(chapter, tooMany, pageHeightPx = 100f)
        }
    }

    @Test
    fun emptyChapterReturnsEmpty() {
        val chapter = BookChapter(index = 3, title = "Empty", blocks = emptyList())

        val pages = Paginator.sliceChapter(chapter, measured = emptyList(), pageHeightPx = 100f)

        assertEquals(emptyList<PageSlice>(), pages)
        assertEquals(0, Paginator.findPageForOffset(pages, chapter, charOffset = 5))
        assertEquals(0, Paginator.anchorCharOffset(chapter, blockIndex = 0, offsetInBlock = 0))
    }

    @Test
    fun tallLineOwnPage() {
        val chapter = BookChapter(
            index = 0,
            title = "Ch",
            blocks = listOf(BookBlock.Paragraph("aaaaaaaaaaaaaaa")),
        )
        val measured = listOf(
            MeasuredBlock(
                blockIndex = 0,
                block = BookBlock.Paragraph("aaaaaaaaaaaaaaa"),
                lines = listOf(
                    MeasuredLine(startOffset = 0, endOffset = 5, heightPx = 20f),
                    MeasuredLine(startOffset = 5, endOffset = 10, heightPx = 100f),
                    MeasuredLine(startOffset = 10, endOffset = 15, heightPx = 20f),
                ),
            )
        )

        // The 100px line overflows the 30px page: it sits alone, no loop.
        val pages = Paginator.sliceChapter(chapter, measured, pageHeightPx = 30f)

        assertEquals(3, pages.size)
        assertSlice(pages[0], 0, 0, 0, 0, 5, 20f)
        assertSlice(pages[1], 0, 0, 5, 0, 10, 100f)
        assertSlice(pages[2], 0, 0, 10, 0, 15, 20f)
    }
}
