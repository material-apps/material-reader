package com.materialapps.reader.parser

/**
 * Renderer-agnostic chapter pagination (pure Kotlin/stdlib only).
 *
 * A measurement layer (later: a UI text-measurer adapter) supplies
 * [MeasuredLine]s per block; this engine greedily slices a chapter into
 * [PageSlice]s that fit a page height, without any UI-toolkit types,
 * so it is fully JVM-testable.
 *
 * Offset model: line offsets are into the owning block's own text (see
 * [MeasuredLine]); [PageSlice] start/end offsets are likewise within their
 * block. [Paginator.anchorCharOffset] converts a (block, offset) pair to a
 * chapter plain-text offset using [BookChapter.blockStartOffsets].
 *
 * Decisions / edge cases:
 * - Empty chapter (no blocks) yields an empty page list; the UI must handle
 *   "no pages" itself.
 * - A single line, image, or separator taller than the page height is placed
 *   alone on its own page (overflow allowed) instead of looping forever.
 * - [PageSlice] ends are exclusive: the end is the start of the next
 *   not-yet-placed unit. The final page ends at the last block's full text
 *   length, so an offset exactly at the very end of the chapter text is
 *   contained in no slice (see [PageSlice.contains]); use
 *   [Paginator.findPageForOffset], which clamps such offsets to the last page.
 */

/** One laid-out line of a text block. Offsets are into that block's text. */
data class MeasuredLine(
    val startOffset: Int,
    val endOffset: Int,
    val heightPx: Float,
)

/**
 * Measurement of one block.
 *
 * [lines] holds the block's lines in order for text blocks (Paragraph /
 * Heading); it is empty for Image / Separator blocks, whose total height is
 * [fixedHeightPx] instead. [fixedHeightPx] is null for text blocks.
 */
data class MeasuredBlock(
    val blockIndex: Int,
    val block: BookBlock,
    val lines: List<MeasuredLine>,
    val fixedHeightPx: Float? = null,
) {
    /** Total height: fixed height if given, else the sum of line heights. */
    val heightPx: Float
        get() = fixedHeightPx ?: lines.sumOf { it.heightPx.toDouble() }.toFloat()
}

/**
 * One page of a chapter: the half-open range from
 * ([startBlockIndex], [startOffsetInBlock]) to
 * ([endBlockIndex], [endOffsetInBlock]) — end exclusive — plus the summed
 * height of everything placed on the page ([usedHeightPx], which exceeds the
 * page height only for a single overflowing unit placed alone).
 */
data class PageSlice(
    val chapterIndex: Int,
    val startBlockIndex: Int,
    val startOffsetInBlock: Int,
    val endBlockIndex: Int,
    val endOffsetInBlock: Int,
    val usedHeightPx: Float,
) {
    /**
     * True when ([blockIndex], [offsetInBlock]) lies in this slice: chapter
     * must match, the position must be at/after the start and strictly
     * before the (exclusive) end. An empty range (start == end) contains
     * nothing.
     */
    fun contains(chapterIndex: Int, blockIndex: Int, offsetInBlock: Int): Boolean {
        if (chapterIndex != this.chapterIndex) return false
        val atOrAfterStart = blockIndex > startBlockIndex ||
            (blockIndex == startBlockIndex && offsetInBlock >= startOffsetInBlock)
        val beforeEnd = blockIndex < endBlockIndex ||
            (blockIndex == endBlockIndex && offsetInBlock < endOffsetInBlock)
        return atOrAfterStart && beforeEnd
    }
}

object Paginator {

    /**
     * Greedily slice [chapter] into pages of at most [pageHeightPx], given
     * per-block measurements in [measured] (same order and size as
     * `chapter.blocks`, which the caller guarantees).
     *
     * Text blocks place lines sequentially, breaking before a line that does
     * not fit the remaining space. A heading that is not at the top of a
     * page breaks to the next page when the heading plus the first unit of
     * the following block does not fit the remaining space (keep-with-next;
     * only one block of lookahead, and only when a next block exists).
     * Image / Separator blocks are indivisible units of
     * [sliceHeightOf] height.
     *
     * An empty chapter (no blocks) returns an empty list.
     *
     * @throws IllegalArgumentException if `measured.size != chapter.blocks.size`.
     */
    fun sliceChapter(
        chapter: BookChapter,
        measured: List<MeasuredBlock>,
        pageHeightPx: Float,
        separatorHeightPx: Float = 48f,
        imageHeightPx: Float = 360f,
    ): List<PageSlice> {
        require(measured.size == chapter.blocks.size) {
            "measured size ${measured.size} does not match block count ${chapter.blocks.size}"
        }
        if (chapter.blocks.isEmpty()) return emptyList()

        val pages = mutableListOf<PageSlice>()
        var pageStartBlock = 0
        var pageStartOffset = 0
        var usedHeightPx = 0f
        var pageHasContent = false

        fun closePage(endBlockIndex: Int, endOffsetInBlock: Int) {
            pages.add(
                PageSlice(
                    chapterIndex = chapter.index,
                    startBlockIndex = pageStartBlock,
                    startOffsetInBlock = pageStartOffset,
                    endBlockIndex = endBlockIndex,
                    endOffsetInBlock = endOffsetInBlock,
                    usedHeightPx = usedHeightPx,
                )
            )
        }

        fun breakBefore(blockIndex: Int, offsetInBlock: Int) {
            closePage(endBlockIndex = blockIndex, endOffsetInBlock = offsetInBlock)
            pageStartBlock = blockIndex
            pageStartOffset = offsetInBlock
            usedHeightPx = 0f
            pageHasContent = false
        }

        fun placeUnit(heightPx: Float, blockIndex: Int, offsetInBlock: Int) {
            if (pageHasContent && usedHeightPx + heightPx > pageHeightPx) {
                breakBefore(blockIndex, offsetInBlock)
            }
            usedHeightPx += heightPx
            pageHasContent = true
        }

        for ((blockIndex, measuredBlock) in measured.withIndex()) {
            val block = chapter.blocks[blockIndex]

            // Heading keep-with-next: never orphan a heading at a page
            // bottom when it would be separated from the next block's first
            // unit. Skipped at a page top (pageHasContent == false), which
            // also guarantees progress/no infinite loop.
            if (block is BookBlock.Heading && pageHasContent) {
                val headingHeightPx = sliceHeightOf(measuredBlock, separatorHeightPx, imageHeightPx)
                val nextFirstHeightPx = firstUnitHeightOfNext(
                    measured = measured,
                    nextBlockIndex = blockIndex + 1,
                    separatorHeightPx = separatorHeightPx,
                    imageHeightPx = imageHeightPx,
                )
                if (
                    nextFirstHeightPx != null &&
                    usedHeightPx + headingHeightPx + nextFirstHeightPx > pageHeightPx
                ) {
                    breakBefore(blockIndex = blockIndex, offsetInBlock = 0)
                }
            }

            if (block is BookBlock.Image || block is BookBlock.Separator) {
                // Indivisible unit at offset 0 of the block.
                placeUnit(
                    heightPx = sliceHeightOf(measuredBlock, separatorHeightPx, imageHeightPx),
                    blockIndex = blockIndex,
                    offsetInBlock = 0,
                )
            } else if (measuredBlock.lines.isEmpty()) {
                // Text block with no measured lines (e.g. empty text):
                // a zero-height unit so the block is not lost and the
                // final page end still advances past it.
                placeUnit(
                    heightPx = sliceHeightOf(measuredBlock, separatorHeightPx, imageHeightPx),
                    blockIndex = blockIndex,
                    offsetInBlock = 0,
                )
            } else {
                for (line in measuredBlock.lines) {
                    placeUnit(
                        heightPx = line.heightPx,
                        blockIndex = blockIndex,
                        offsetInBlock = line.startOffset,
                    )
                }
            }
        }

        if (pageHasContent) {
            val lastBlockIndex = chapter.blocks.lastIndex
            closePage(
                endBlockIndex = lastBlockIndex,
                endOffsetInBlock = blockTextLength(chapter.blocks[lastBlockIndex]),
            )
        }
        return pages
    }

    /**
     * Height a block contributes when paginated: for Separator its
     * [MeasuredBlock.fixedHeightPx] or [separatorHeightPx]; for Image its
     * fixed height or [imageHeightPx]; for text blocks the sum of its line
     * heights.
     */
    fun sliceHeightOf(
        block: MeasuredBlock,
        separatorHeightPx: Float,
        imageHeightPx: Float,
    ): Float = when (block.block) {
        is BookBlock.Separator -> block.fixedHeightPx ?: separatorHeightPx
        is BookBlock.Image -> block.fixedHeightPx ?: imageHeightPx
        is BookBlock.Paragraph, is BookBlock.Heading ->
            block.lines.sumOf { it.heightPx.toDouble() }.toFloat()
    }

    /**
     * Chapter plain-text offset for ([blockIndex], [offsetInBlock]):
     * `blockStartOffsets()[blockIndex] + offsetInBlock`, with both indices
     * coerced into range (block index into `0..lastIndex`, offset into
     * `0..blockTextLength`) instead of throwing. An empty chapter anchors
     * to 0.
     */
    fun anchorCharOffset(chapter: BookChapter, blockIndex: Int, offsetInBlock: Int): Int {
        if (chapter.blocks.isEmpty()) return 0
        val coercedBlockIndex = blockIndex.coerceIn(0, chapter.blocks.lastIndex)
        val coercedOffset = offsetInBlock.coerceIn(
            0,
            blockTextLength(chapter.blocks[coercedBlockIndex]),
        )
        return chapter.blockStartOffsets()[coercedBlockIndex] + coercedOffset
    }

    /**
     * Index of the page containing chapter plain-text [charOffset], found by
     * converting each page's start to an anchor char offset via
     * [anchorCharOffset]. Clamps: an empty [pages] list or an offset before
     * the first page yields 0; an offset at/after a page start belongs to
     * that page (end-exclusive), and an offset beyond the end yields the
     * last page.
     */
    fun findPageForOffset(pages: List<PageSlice>, chapter: BookChapter, charOffset: Int): Int {
        if (pages.isEmpty()) return 0
        var result = 0
        for ((index, page) in pages.withIndex()) {
            val pageStartChar = anchorCharOffset(
                chapter,
                page.startBlockIndex,
                page.startOffsetInBlock,
            )
            if (charOffset >= pageStartChar) result = index
        }
        return result
    }

    /**
     * Height of the first unit of the block at [nextBlockIndex]: its first
     * line for text blocks, or its whole indivisible height for
     * Image/Separator. Null when there is no next block.
     */
    private fun firstUnitHeightOfNext(
        measured: List<MeasuredBlock>,
        nextBlockIndex: Int,
        separatorHeightPx: Float,
        imageHeightPx: Float,
    ): Float? {
        if (nextBlockIndex !in measured.indices) return null
        val next = measured[nextBlockIndex]
        return if (next.block is BookBlock.Image || next.block is BookBlock.Separator) {
            sliceHeightOf(next, separatorHeightPx, imageHeightPx)
        } else {
            next.lines.firstOrNull()?.heightPx
                ?: sliceHeightOf(next, separatorHeightPx, imageHeightPx)
        }
    }

    /** Length of the text a block contributes within its block (matches plainText). */
    private fun blockTextLength(block: BookBlock): Int = when (block) {
        is BookBlock.Paragraph -> block.text.length
        is BookBlock.Heading -> block.text.length
        is BookBlock.Image -> block.alt.length
        is BookBlock.Separator -> 1 // "⁂"
    }
}
