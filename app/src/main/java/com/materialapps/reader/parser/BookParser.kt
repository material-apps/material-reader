package com.materialapps.reader.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * Book text model and parsers. The text model and TXT parser are pure
 * Kotlin/stdlib; the EPUB parser additionally uses jsoup
 * (org.jsoup:jsoup, MIT) + java.util.zip.
 *
 * Offset invariant (chapters): [BookChapter.plainText] is exactly the blocks' texts
 * joined with "\n\n" ([BookBlock.Image] contributes its alt text). Therefore
 * [BookChapter.blockStartOffsets] is cumulative: the first block starts at 0 and
 * each following block starts at the previous start + previous text length + 2
 * (the separator). This holds even for empty-text blocks: an empty block has
 * length 0 but still occupies its slot, so the following block is shifted by
 * the 2-char separator that follows it. Example: blocks ["12345", "", "ab"]
 * give plainText "12345\n\n\n\nab" and offsets [0, 7, 9].
 */
sealed interface BookBlock {
    /** A plain paragraph of text. */
    data class Paragraph(val text: String) : BookBlock

    /** A heading; [level] is 1..6. */
    data class Heading(val level: Int, val text: String) : BookBlock

    /** An image. No image loading in this slice; [alt] is rendered as placeholder text. */
    data class Image(val alt: String) : BookBlock

    /** A scene break (EPUB `hr` or a TXT `***`/`* * *`/`⁂` paragraph); contributes "⁂". */
    data object Separator : BookBlock
}

/** Text contributed by a block to [BookChapter.plainText]: text, or alt for images. */
private fun blockText(block: BookBlock): String = when (block) {
    is BookBlock.Paragraph -> block.text
    is BookBlock.Heading -> block.text
    is BookBlock.Image -> block.alt
    is BookBlock.Separator -> "⁂"
}

data class BookChapter(
    val index: Int,
    val title: String,
    val blocks: List<BookBlock>,
) {
    /**
     * Blocks' texts joined with "\n\n" (Image contributes its alt).
     * Anchor offsets are defined over this string ("chapter:charOffset").
     * An empty block list yields "".
     */
    fun plainText(): String = blocks.joinToString(separator = "\n\n") { block -> blockText(block) }

    /**
     * Start offset of each block within [plainText], same size as [blocks].
     * Empty-text blocks still occupy their slot: they contribute length 0 plus
     * the 2-char separator before the next block (see file KDoc example).
     */
    fun blockStartOffsets(): List<Int> {
        if (blocks.isEmpty()) return emptyList()
        val offsets = ArrayList<Int>(blocks.size)
        var offset = 0
        for (block in blocks) {
            offsets.add(offset)
            offset += blockText(block).length + 2
        }
        return offsets
    }
}

/**
 * A parsed book.
 *
 * [coverBytes] is the raw cover image bytes (JPEG/PNG/etc. from an EPUB,
 * capped by the EPUB parser), or null when no cover was found/retained.
 * The caller is responsible for persisting it to a cover file. A default
 * of null keeps existing constructions (e.g. [TxtParser]) compiling.
 * Equality and hashing compare [coverBytes] by content, not by reference.
 * [isbn] is the normalized ISBN extracted from EPUB OPF metadata, or null
 * when none was found (always null for [TxtParser]).
 * [language] is a lowercase BCP-47-style tag (e.g. "en-us"): from EPUB
 * `dc:language` when present, otherwise a best-effort detection over a text
 * sample (see [BookParsers.detectLanguage]); null when undetectable.
 */
data class ParsedBook(
    val title: String?,
    val author: String?,
    val chapters: List<BookChapter>,
    val coverBytes: ByteArray? = null,
    val isbn: String? = null,
    val language: String? = null,
) {
    val chapterCount: Int
        get() = chapters.size

    /** Sum of every chapter's [BookChapter.plainText] length. */
    fun totalChars(): Int = chapters.sumOf { chapter -> chapter.plainText().length }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedBook) return false
        if (title != other.title) return false
        if (author != other.author) return false
        if (chapters != other.chapters) return false
        if (isbn != other.isbn) return false
        if (language != other.language) return false
        val mine = coverBytes
        val theirs = other.coverBytes
        return if (mine == null || theirs == null) {
            mine == null && theirs == null
        } else {
            mine.contentEquals(theirs)
        }
    }

    override fun hashCode(): Int {
        var result = title?.hashCode() ?: 0
        result = 31 * result + (author?.hashCode() ?: 0)
        result = 31 * result + chapters.hashCode()
        result = 31 * result + (coverBytes?.contentHashCode() ?: 0)
        result = 31 * result + (isbn?.hashCode() ?: 0)
        result = 31 * result + (language?.hashCode() ?: 0)
        return result
    }
}

/** Source formats recognized by this parser layer (self-contained; no data-layer import). */
enum class BookSourceFormat { TXT, EPUB }

/** Trivial mapping to the data layer's format name (its enum has the same entries). */
fun BookSourceFormat.toDataFormatName(): String = name

object BookParsers {
    /**
     * Format for a file name, by the extension after the last '.'
     * (lowercased): "txt" -&gt; TXT, "epub" -&gt; EPUB, otherwise null.
     * A '.' before the last '/' or '\' is part of a directory, not an extension.
     */
    fun formatForFileName(name: String): BookSourceFormat? {
        val trimmed = name.trim()
        val lastSeparator = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
        val fileName = if (lastSeparator >= 0) trimmed.substring(lastSeparator + 1) else trimmed
        val lastDot = fileName.lastIndexOf('.')
        if (lastDot < 0 || lastDot == fileName.length - 1) return null
        return when (fileName.substring(lastDot + 1).lowercase()) {
            "txt" -> BookSourceFormat.TXT
            "epub" -> BookSourceFormat.EPUB
            else -> null
        }
    }

    /**
     * Basename of [name] without directory or extension, trimmed with runs of
     * whitespace collapsed to single spaces. Falls back to "Untitled" when the
     * result is empty (e.g. blank name, or a bare extension like ".txt").
     */
    fun titleFromFileName(name: String): String {
        val trimmed = name.trim()
        val lastSeparator = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
        val fileName = if (lastSeparator >= 0) trimmed.substring(lastSeparator + 1) else trimmed
        val lastDot = fileName.lastIndexOf('.')
        val withoutExtension = if (lastDot >= 0) fileName.substring(0, lastDot) else fileName
        val collapsed = withoutExtension.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(separator = " ")
        return collapsed.ifEmpty { "Untitled" }
    }

    /**
     * Best-effort, deterministic language detection over a text [sample]
     * (callers pass at most the first 4000 chars). Pure Kotlin/stdlib.
     *
     * This is a heuristic guess, not a guarantee: an EPUB `dc:language`
     * value is always preferred when present, and Latin-script detection in
     * particular is only stopword scoring — short, name-heavy, or code-mixed
     * samples can easily be misclassified.
     *
     * Script counting (by Unicode block ranges, BMP only): Arabic
     * (0600–06FF, 0750–077F, FB50–FDFF, FE70–FEFF) -> "ar"; Hebrew
     * (0590–05FF) -> "he"; Cyrillic (0400–04FF) -> "ru"; Greek
     * (0370–03FF) -> "el"; Devanagari (0900–097F) -> "hi"; Hangul
     * (AC00–D7AF, 1100–11FF) -> "ko"; Hiragana (3040–309F) or Katakana
     * (30A0–30FF) -> "ja"; Han (4E00–9FFF) -> "zh"; Latin (A–Z, a–z,
     * 00C0–024F) is counted separately. The dominant non-Latin script wins
     * when its letter count is at least 20 AND at least the Latin count
     * (Chinese/Japanese characters naturally reach high counts quickly;
     * ties keep the earliest tag in the order above). Below that threshold
     * the sample falls through to Latin scoring.
     *
     * Latin scoring: the sample is lowercased and tokenized into
     * `[a-zà-ÿ]+` words, each token and stopword is diacritic-folded
     * (àáâãäå->a, èéêë->e, ìíîï->i, òóôõö->o, ùúûü->u, ýÿ->y, ñ->n,
     * ç->c) for scoring only, and token hits are counted against ~12-word
     * stopword lists for en, fr, de, es, it, pt, nl, tr (in that order;
     * ties keep the earliest). The highest score above zero wins. If every
     * score is zero (e.g. names/numbers only) the fallback is "en", but
     * only when Latin letters were seen at all — otherwise (including an
     * empty sample or a sample with no letters) the result is null.
     *
     * @return a lowercase language tag such as "en", "fr" or "ar", or null
     * when nothing could be detected.
     */
    fun detectLanguage(sample: String): String? {
        if (sample.isEmpty()) return null

        var latinCount = 0
        var arabicCount = 0
        var hebrewCount = 0
        var cyrillicCount = 0
        var greekCount = 0
        var devanagariCount = 0
        var hangulCount = 0
        var japaneseCount = 0
        var hanCount = 0

        for (ch in sample) {
            val code = ch.code
            when {
                code in 0x0600..0x06FF || code in 0x0750..0x077F ||
                    code in 0xFB50..0xFDFF || code in 0xFE70..0xFEFF -> arabicCount++
                code in 0x0590..0x05FF -> hebrewCount++
                code in 0x0400..0x04FF -> cyrillicCount++
                code in 0x0370..0x03FF -> greekCount++
                code in 0x0900..0x097F -> devanagariCount++
                code in 0xAC00..0xD7AF || code in 0x1100..0x11FF -> hangulCount++
                code in 0x3040..0x309F || code in 0x30A0..0x30FF -> japaneseCount++
                code in 0x4E00..0x9FFF -> hanCount++
                code in 'A'.code..'Z'.code || code in 'a'.code..'z'.code ||
                    code in 0x00C0..0x024F -> latinCount++
            }
        }

        // Dominant non-Latin script, earliest tag winning ties.
        val nonLatinCounts = listOf(
            "ar" to arabicCount,
            "he" to hebrewCount,
            "ru" to cyrillicCount,
            "el" to greekCount,
            "hi" to devanagariCount,
            "ko" to hangulCount,
            "ja" to japaneseCount,
            "zh" to hanCount,
        )
        var dominantTag: String? = null
        var dominantCount = 0
        for ((tag, count) in nonLatinCounts) {
            if (count > dominantCount) {
                dominantTag = tag
                dominantCount = count
            }
        }
        if (dominantCount >= 20 && dominantCount >= latinCount) {
            return dominantTag
        }

        if (latinCount == 0) return null

        // Stopword lists in deterministic order; folded to plain letters
        // (e.g. it "è" and pt "é" both fold to "e") for scoring only.
        val stopwordsByLanguage = listOf(
            "en" to listOf("the", "of", "and", "a", "to", "in", "is", "was", "for", "he", "she", "it"),
            "fr" to listOf("le", "la", "les", "des", "et", "un", "une", "est", "que", "qui", "dans"),
            "de" to listOf("der", "die", "das", "und", "ist", "ein", "eine", "nicht", "mit", "von", "zu"),
            "es" to listOf("el", "la", "los", "las", "y", "un", "una", "es", "que", "en", "de"),
            "it" to listOf("il", "lo", "la", "i", "e", "un", "una", "è", "che", "di", "non"),
            "pt" to listOf("o", "a", "os", "as", "e", "um", "uma", "é", "que", "em", "de"),
            "nl" to listOf("de", "het", "een", "en", "van", "ik", "te", "dat", "op", "was"),
            "tr" to listOf("bir", "ve", "bu", "da", "de", "ne", "için", "çok", "gibi", "daha"),
        )
        val foldedStopwords = stopwordsByLanguage.map { (tag, words) ->
            tag to words.map { foldDiacritics(it) }.toSet()
        }

        val scores = IntArray(foldedStopwords.size)
        for (match in Regex("[a-zà-ÿ]+").findAll(sample.lowercase())) {
            val token = foldDiacritics(match.value)
            for ((index, entry) in foldedStopwords.withIndex()) {
                if (token in entry.second) {
                    scores[index]++
                }
            }
        }

        var bestIndex = -1
        var bestScore = 0
        for ((index, score) in scores.withIndex()) {
            if (score > bestScore) {
                bestScore = score
                bestIndex = index
            }
        }
        if (bestScore > 0 && bestIndex >= 0) {
            return foldedStopwords[bestIndex].first
        }
        return "en"
    }

    /** Folds common Latin diacritics to plain letters, for scoring only. */
    private fun foldDiacritics(word: String): String = buildString(word.length) {
        for (ch in word) {
            when (ch) {
                'à', 'á', 'â', 'ã', 'ä', 'å' -> append('a')
                'è', 'é', 'ê', 'ë' -> append('e')
                'ì', 'í', 'î', 'ï' -> append('i')
                'ò', 'ó', 'ô', 'õ', 'ö' -> append('o')
                'ù', 'ú', 'û', 'ü' -> append('u')
                'ý', 'ÿ' -> append('y')
                'ñ' -> append('n')
                'ç' -> append('c')
                'ß' -> append('s')
                else -> append(ch)
            }
        }
    }
}

object TxtParser {
    /**
     * Parses plain text into a single chapter.
     *
     * Rules: "\r\n"/"\r" normalize to "\n"; a leading BOM is stripped;
     * paragraphs split on one or more blank lines; within a paragraph single
     * newlines collapse to a space and runs of spaces/tabs collapse to one
     * space (each paragraph is trimmed); empty paragraphs are dropped.
     * No heading detection this slice: every block is a [BookBlock.Paragraph],
     * except a paragraph whose trimmed text is exactly "***", "* * *" or "⁂",
     * which becomes a [BookBlock.Separator] scene break.
     * The chapter (index 0) and book titles are always [fallbackTitle] as
     * given. Empty input yields one chapter with no blocks.
     */
    fun parse(text: String, fallbackTitle: String): ParsedBook {
        val normalized = text
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .removePrefix("\uFEFF")

        val paragraphs = mutableListOf<BookBlock>()
        val currentLines = mutableListOf<String>()

        fun flushParagraph() {
            if (currentLines.isEmpty()) return
            val collapsed = currentLines
                .joinToString(separator = " ") { line -> line.trim() }
                .replace(Regex("[ \t]+"), " ")
                .trim()
            if (collapsed.isNotEmpty()) {
                if (collapsed == "***" || collapsed == "* * *" || collapsed == "⁂") {
                    paragraphs.add(BookBlock.Separator)
                } else {
                    paragraphs.add(BookBlock.Paragraph(text = collapsed))
                }
            }
            currentLines.clear()
        }

        for (line in normalized.split("\n")) {
            if (line.isBlank()) {
                flushParagraph()
            } else {
                currentLines.add(line)
            }
        }
        flushParagraph()

        return ParsedBook(
            title = fallbackTitle,
            author = null,
            chapters = listOf(
                BookChapter(index = 0, title = fallbackTitle, blocks = paragraphs)
            ),
            language = BookParsers.detectLanguage(text.take(4000)),
        )
    }

    /** Reads [input] fully as UTF-8 (the text parser strips any BOM) and delegates. */
    fun parse(input: InputStream, fallbackTitle: String): ParsedBook {
        val text = input.readBytes().decodeToString()
        return parse(text, fallbackTitle)
    }
}

object EpubParser {
    private const val MAX_COVER_BYTES = 2_000_000
    private val TEXT_EXTENSIONS = setOf("opf", "xml", "xhtml", "html", "htm", "ncx")
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")
    private val CANDIDATE_TAGS = setOf(
        "h1", "h2", "h3", "h4", "h5", "h6", "p", "li", "blockquote", "pre", "tr", "img", "hr",
    )
    private val CANDIDATE_SELECTOR = "h1,h2,h3,h4,h5,h6,p,li,blockquote,pre,tr,img,hr"

    /**
     * Parses an EPUB (zip) stream into a [ParsedBook] using jsoup.
     *
     * Entries are retained in memory only if they are text-like (opf/xml/
     * xhtml/html/htm/ncx) or potential cover images (jpg/jpeg/png/webp/gif,
     * capped at [MAX_COVER_BYTES] each); all other media are skipped without
     * being retained. This holds the whole book's text in memory, which is
     * acceptable for v1 but heavy for very large books.
     *
     * The OPF package document is located via META-INF/container.xml
     * (falling back to the first .opf entry); title/author/manifest/spine
     * come from the OPF. Spine documents are converted in order: h1-h6 to
     * [BookBlock.Heading], p/li/blockquote/pre/tr to [BookBlock.Paragraph],
     * img to [BookBlock.Image] (alt text only), hr to [BookBlock.Separator],
     * skipping candidates nested
     * inside another candidate so e.g. li>p yields a single block.
     *
     * @throws IllegalArgumentException for DRM-protected, missing, invalid,
     * or content-free EPUBs.
     */
    fun parse(input: InputStream, fallbackTitle: String): ParsedBook {
        val entries = linkedMapOf<String, ByteArray>()
        val seenEntryNames = mutableSetOf<String>()
        try {
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val rawName = entry.name
                    if (!entry.isDirectory && !rawName.endsWith("/")) {
                        val name = normalizeEntryName(rawName)
                        if (name.isNotEmpty()) {
                            val extension = name.substringAfterLast('.', "").lowercase()
                            val isText = extension in TEXT_EXTENSIONS
                            val isImage = extension in IMAGE_EXTENSIONS
                            if (isText || isImage) {
                                val isFirstEntry = seenEntryNames.add(name)
                                val bytes = zip.readBytes()
                                if (isFirstEntry && (!isImage || bytes.size <= MAX_COVER_BYTES)) {
                                    entries[name] = bytes
                                }
                            } else {
                                val buffer = ByteArray(8192)
                                while (zip.read(buffer) != -1) {
                                    // Skip retained-out media without storing it.
                                }
                            }
                        }
                    }
                    entry = zip.nextEntry
                }
            }
        } catch (e: ZipException) {
            throw IllegalArgumentException("Invalid EPUB file", e)
        } catch (e: IOException) {
            throw IllegalArgumentException("Invalid EPUB file", e)
        }

        if (entries.keys.any { it.equals("META-INF/encryption.xml", ignoreCase = true) }) {
            throw IllegalArgumentException("DRM protected EPUB not supported")
        }

        val containerKey = entries.keys.firstOrNull {
            normalizeEntryName(it).equals("META-INF/container.xml", ignoreCase = true)
        }
        val containerOpfPath = containerKey?.let { key ->
            val containerText = entries.getValue(key).decodeToString()
            Regex("full-path=\"([^\"]+)\"").find(containerText)?.groupValues?.getOrNull(1)
        }?.let { rawPath ->
            normalizePath(decodePercent(rawPath.substringBefore('#')))
        }
        val opfKey = containerOpfPath?.let { findEntryKey(entries, it) }
            ?: entries.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }
            ?: throw IllegalArgumentException("EPUB book data not found")

        val opfDir = if ('/' in opfKey) opfKey.substringBeforeLast('/') else ""
        val opfText = entries.getValue(opfKey).decodeToString()
        val opfDoc = Jsoup.parse(opfText, "", Parser.xmlParser())

        fun firstMetadataText(primarySelector: String, fallbackSelector: String): String? {
            val primary = opfDoc.select(primarySelector).firstOrNull()?.text()
            val primaryCollapsed = primary?.let { collapseWhitespace(it) }
            if (!primaryCollapsed.isNullOrEmpty()) return primaryCollapsed
            val fallback = opfDoc.select(fallbackSelector).firstOrNull()?.text()
            return fallback?.let { collapseWhitespace(it) }?.takeIf { it.isNotEmpty() }
        }

        val opfTitle = firstMetadataText("dc\\:title", "title")
        val opfAuthor = firstMetadataText("dc\\:creator", "creator")

        // dc:identifier texts in document order. The opf:scheme attribute is
        // ignored on purpose; selection is content-based (see extractIsbn).
        val identifierElements = opfDoc.select("dc\\:identifier")
            .let { if (it.isNotEmpty()) it else opfDoc.select("identifier") }
        val opfIsbn = extractIsbn(identifierElements.map { it.text() })

        // First non-blank dc:language (mirrors the dc:title selector/fallback
        // pattern), normalized to a lowercase tag such as "en-us"; the raw
        // tag is stored as-is because Locale.forLanguageTag handles it.
        val languageElements = opfDoc.select("dc\\:language")
            .let { if (it.isNotEmpty()) it else opfDoc.select("language") }
        val opfLanguage = languageElements
            .firstOrNull { collapseWhitespace(it.text()).isNotEmpty() }
            ?.let { collapseWhitespace(it.text()).trim().lowercase() }
            ?.takeIf { it.isNotEmpty() }

        val manifestItems = opfDoc.select("manifest item")
        val manifestHrefById = linkedMapOf<String, String>()
        for (item in manifestItems) {
            val id = item.attr("id")
            val href = item.attr("href")
            if (id.isNotEmpty() && href.isNotEmpty() && id !in manifestHrefById) {
                manifestHrefById[id] = href
            }
        }

        var coverHref: String? = null
        val coverId = opfDoc.select("meta[name=cover]").firstOrNull()?.attr("content")?.trim()
        if (!coverId.isNullOrEmpty()) {
            coverHref = manifestHrefById[coverId]
        }
        if (coverHref == null) {
            for (item in manifestItems) {
                val properties = item.attr("properties")
                    .split(Regex("\\s+"))
                    .filter { it.isNotEmpty() }
                if ("cover-image" in properties) {
                    coverHref = item.attr("href").takeIf { it.isNotEmpty() }
                    if (coverHref != null) break
                }
            }
        }

        val spineIdrefs = mutableListOf<String>()
        for (itemref in opfDoc.select("spine itemref")) {
            if (itemref.attr("linear").equals("no", ignoreCase = true)) continue
            val idref = itemref.attr("idref")
            if (idref.isNotEmpty()) spineIdrefs.add(idref)
        }

        val chapters = mutableListOf<BookChapter>()
        for (idref in spineIdrefs) {
            val href = manifestHrefById[idref] ?: continue
            val resolved = resolveHref(opfDir, href)
            val key = findEntryKey(entries, resolved) ?: continue
            val html = entries.getValue(key).decodeToString()
            val doc = Jsoup.parse(html, "")
            val root: Element = doc.body() ?: doc

            val blocks = mutableListOf<BookBlock>()
            val candidates = root.select(CANDIDATE_SELECTOR).filter { element ->
                element.parents().none { parent ->
                    parent.tagName().lowercase() in CANDIDATE_TAGS
                }
            }
            for (element in candidates) {
                val tag = element.tagName().lowercase()
                when (tag) {
                    "hr" -> blocks.add(BookBlock.Separator)
                    "img" -> blocks.add(BookBlock.Image(element.attr("alt")))
                    "h1", "h2", "h3", "h4", "h5", "h6" -> {
                        val text = collapseWhitespace(element.text())
                        if (text.isNotEmpty()) {
                            val level = tag[1].digitToIntOrNull() ?: 1
                            blocks.add(BookBlock.Heading(level = level, text = text))
                        }
                    }
                    else -> {
                        val text = collapseWhitespace(element.text())
                        if (text.isNotEmpty()) {
                            blocks.add(BookBlock.Paragraph(text = text))
                        }
                    }
                }
            }

            if (blocks.isEmpty()) {
                val fallbackParts = root.text()
                    .split(Regex("\n\\s*\n"))
                    .map { collapseWhitespace(it) }
                    .filter { it.isNotEmpty() }
                for (part in fallbackParts) {
                    blocks.add(BookBlock.Paragraph(text = part))
                }
            }
            if (blocks.isEmpty()) continue

            val firstHeading = blocks.filterIsInstance<BookBlock.Heading>().firstOrNull()?.text
            val docTitle = collapseWhitespace(doc.title()).takeIf { it.isNotEmpty() }
            val chapterIndex = chapters.size
            val chapterTitle = firstHeading ?: docTitle ?: "Chapter ${chapterIndex + 1}"
            chapters.add(BookChapter(index = chapterIndex, title = chapterTitle, blocks = blocks))
        }

        if (chapters.isEmpty()) {
            throw IllegalArgumentException("No readable content found in EPUB")
        }

        val coverBytes = coverHref?.let { href ->
            val resolved = resolveHref(opfDir, href)
            val key = findEntryKey(entries, resolved)
            key?.let { entries.getValue(it) }?.takeIf { it.size <= MAX_COVER_BYTES }
        }

        return ParsedBook(
            title = opfTitle ?: fallbackTitle,
            author = opfAuthor,
            chapters = chapters,
            coverBytes = coverBytes,
            isbn = opfIsbn,
            language = opfLanguage ?: chapters.firstOrNull()?.plainText()
                ?.take(4000)
                ?.let { sample -> BookParsers.detectLanguage(sample) },
        )
    }

    private fun normalizeEntryName(raw: String): String {
        var name = raw.trim().replace('\\', '/').trimStart('/')
        while (name.startsWith("./")) name = name.substring(2)
        return name
    }

    private fun normalizePath(path: String): String {
        val segments = mutableListOf<String>()
        for (segment in path.replace('\\', '/').split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.size - 1)
                else -> segments.add(segment)
            }
        }
        return segments.joinToString("/")
    }

    private fun findEntryKey(entries: Map<String, ByteArray>, path: String): String? {
        if (path in entries) return path
        return entries.keys.firstOrNull { it.equals(path, ignoreCase = true) }
    }

    private fun resolveHref(opfDir: String, href: String): String {
        val decoded = decodePercent(href.substringBefore('#'))
        val combined = when {
            decoded.startsWith("/") -> decoded
            opfDir.isEmpty() -> decoded
            else -> "$opfDir/$decoded"
        }
        return normalizePath(combined)
    }

    /**
     * Decodes %XX escapes as UTF-8 bytes. A literal '+' is left alone:
     * in EPUB paths it is a plus sign, not an encoded space.
     */
    private fun decodePercent(value: String): String {
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '%' && i + 2 < value.length) {
                val hex = value.substring(i + 1, i + 3)
                val parsed = hex.toIntOrNull(16)
                if (parsed != null) {
                    bytes.add(parsed.toByte())
                    i += 3
                    continue
                }
            }
            for (b in ch.toString().encodeToByteArray()) bytes.add(b)
            i++
        }
        return ByteArray(bytes.size) { index -> bytes[index] }.decodeToString()
    }

    /**
     * Picks the ISBN from raw dc:identifier texts: the first candidate with a
     * valid checksum wins; otherwise the first shape-valid candidate (no
     * checksum) is returned; otherwise null.
     */
    private fun extractIsbn(rawIdentifiers: List<String>): String? {
        val candidates = rawIdentifiers.mapNotNull { normalizeIsbn(it) }
        return candidates.firstOrNull { isValidIsbnChecksum(it) } ?: candidates.firstOrNull()
    }

    /**
     * Shape-normalizes a raw identifier: trims, strips a case-insensitive
     * "urn:isbn:" prefix, removes hyphens and spaces, and uppercases.
     * Returns the normalized candidate only when it has ISBN-13 shape
     * (13 digits starting 978/979) or ISBN-10 shape (9 digits + digit/X);
     * checksum validity is checked separately by [isValidIsbnChecksum].
     */
    private fun normalizeIsbn(raw: String): String? {
        var value = raw.trim()
        if (value.startsWith("urn:isbn:", ignoreCase = true)) {
            value = value.substring("urn:isbn:".length)
        }
        value = value.filter { it != '-' && it != ' ' }.uppercase()
        return when {
            value.length == 13 && value.all { it.isDigit() } &&
                (value.startsWith("978") || value.startsWith("979")) -> value
            value.length == 10 && value.dropLast(1).all { it.isDigit() } &&
                (value.last().isDigit() || value.last() == 'X') -> value
            else -> null
        }
    }

    /** Checksum validation for a shape-normalized ISBN-10 or ISBN-13. */
    private fun isValidIsbnChecksum(candidate: String): Boolean = when (candidate.length) {
        13 -> candidate.withIndex().sumOf { (index, ch) ->
            ch.digitToInt() * if (index % 2 == 0) 1 else 3
        } % 10 == 0
        10 -> candidate.withIndex().sumOf { (index, ch) ->
            val digit = if (ch == 'X') 10 else ch.digitToInt()
            digit * (10 - index)
        } % 11 == 0
        else -> false
    }

    private fun collapseWhitespace(text: String): String =
        Regex("\\s+").replace(text, " ").trim()
}
