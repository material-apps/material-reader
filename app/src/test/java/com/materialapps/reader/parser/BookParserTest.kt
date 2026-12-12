package com.materialapps.reader.parser

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BookParserTest {

    @Test
    fun txtBasicParagraphs() {
        val book = TxtParser.parse(
            text = "First para.\n\nSecond para\nstill second.\r\n\r\nThird.",
            fallbackTitle = "Fallback",
        )

        assertEquals("Fallback", book.title)
        assertEquals(1, book.chapters.size)
        val chapter = book.chapters[0]
        assertEquals(0, chapter.index)
        assertEquals("Fallback", chapter.title)
        // Paragraph-internal single newlines collapse to one space.
        assertEquals(
            listOf<BookBlock>(
                BookBlock.Paragraph("First para."),
                BookBlock.Paragraph("Second para still second."),
                BookBlock.Paragraph("Third."),
            ),
            chapter.blocks,
        )
    }

    @Test
    fun txtSceneBreak() {
        val book = TxtParser.parse(
            text = "First.\n\n***\n\nSecond.",
            fallbackTitle = "Fallback",
        )

        assertEquals(1, book.chapters.size)
        val chapter = book.chapters[0]
        assertEquals(
            listOf<BookBlock>(
                BookBlock.Paragraph("First."),
                BookBlock.Separator,
                BookBlock.Paragraph("Second."),
            ),
            chapter.blocks,
        )

        // Separator contributes "⁂" (length 1) to plainText, so offsets are
        // 0, "First.".length + 2, and that plus 1 + 2.
        val plainText = chapter.plainText()
        assertEquals("First.\n\n⁂\n\nSecond.", plainText)
        val offsets = chapter.blockStartOffsets()
        assertEquals(listOf(0, 8, 11), offsets)
        val expectedTexts = listOf("First.", "⁂", "Second.")
        for ((index, expectedText) in expectedTexts.withIndex()) {
            val offset = offsets[index]
            assertEquals(
                expectedText,
                plainText.substring(offset, offset + expectedText.length),
            )
        }
    }

    @Test
    fun txtOffsetsRecoverBlocks() {
        // Direct construction: TxtParser drops empty paragraphs, so the empty
        // middle block is built by hand to exercise the offset invariant
        // documented in BookParser.kt (empty blocks still occupy their slot).
        val chapter = BookChapter(
            index = 0,
            title = "T",
            blocks = listOf(
                BookBlock.Paragraph("12345"),
                BookBlock.Paragraph(""),
                BookBlock.Paragraph("ab"),
            ),
        )

        val plainText = chapter.plainText()
        assertEquals("12345\n\n\n\nab", plainText)

        val offsets = chapter.blockStartOffsets()
        assertEquals(listOf(0, 7, 9), offsets)

        val expectedTexts = listOf("12345", "", "ab")
        for ((index, block) in chapter.blocks.withIndex()) {
            val blockText = when (block) {
                is BookBlock.Paragraph -> block.text
                is BookBlock.Heading -> block.text
                is BookBlock.Image -> block.alt
                else -> error("Unexpected block type")
            }
            assertEquals(expectedTexts[index], blockText)
            val offset = offsets[index]
            assertEquals(
                expectedTexts[index],
                plainText.substring(offset, offset + expectedTexts[index].length),
            )
        }
    }

    @Test
    fun txtEmpty() {
        val book = TxtParser.parse("", "Fallback")

        assertEquals("Fallback", book.title)
        assertEquals(1, book.chapters.size)
        assertEquals("Fallback", book.chapters[0].title)
        assertEquals(emptyList<BookBlock>(), book.chapters[0].blocks)
    }

    @Test
    fun txtArabicDetected() {
        val sentence = "هذا كتاب جديد عن القراءة والمكتبات. "
        val book = TxtParser.parse(sentence.repeat(3), "Fallback")

        assertEquals("ar", book.language)
    }

    @Test
    fun txtEnglishDetected() {
        val book = TxtParser.parse(
            text = "The man was in the house and he said to her that it was for a " +
                "reason. She was with him and the book was on the table in the room.",
            fallbackTitle = "Fallback",
        )

        assertEquals("en", book.language)
    }

    @Test
    fun txtFrenchDetected() {
        val book = TxtParser.parse(
            text = "Le livre est sur la table, et la porte est dans la maison que " +
                "les enfants regardent. La femme dit que le livre des enfants est " +
                "sur la table et que la chatte est dans la maison.",
            fallbackTitle = "Fallback",
        )

        assertEquals("fr", book.language)
    }

    @Test
    fun txtEmptyLanguageNull() {
        val book = TxtParser.parse("", "Fallback")

        assertNull(book.language)
    }

    @Test
    fun epubInMemory() {
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()

        // The parser reads dc:title / dc:creator (selector fallback: the bare
        // title/creator elements) and resolves the cover via
        // <item properties="cover-image"> (meta[name=cover] is tried first).
        val contentOpf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0">
              <metadata>
                <dc:identifier id="bookid">urn:test:book</dc:identifier>
                <dc:title>Test Title</dc:title>
                <dc:creator>Test Author</dc:creator>
                <dc:language>en</dc:language>
              </metadata>
              <manifest>
                <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                <item id="cover" href="cover.jpg" media-type="image/jpeg" properties="cover-image"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()

        // The parser filters out candidates nested inside another candidate
        // (e.g. li>p yields one block), so an <img> wrapped directly in a <p>
        // would be dropped along with that paragraph's (empty) text. The
        // image is therefore placed as a direct body child here to exercise
        // the Image block path; the script is a sibling so its text must
        // never surface in any block.
        val chapterXhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
              <head><title>Chapter One</title></head>
              <body>
                <h1>Chapter One</h1>
                <p>Hello world.</p>
                <img alt="Cover art" src="cover.jpg"/>
                <script>SecretScriptText()</script>
              </body>
            </html>
        """.trimIndent()

        val zipBytes = zipBytes(
            linkedMapOf<String, ByteArray>(
                "META-INF/container.xml" to containerXml.toByteArray(Charsets.UTF_8),
                "OEBPS/content.opf" to contentOpf.toByteArray(Charsets.UTF_8),
                "OEBPS/ch1.xhtml" to chapterXhtml.toByteArray(Charsets.UTF_8),
                "OEBPS/cover.jpg" to byteArrayOf(1, 2, 3),
            ),
        )

        val book = EpubParser.parse(ByteArrayInputStream(zipBytes), "Fallback Title")

        assertEquals("Test Title", book.title)
        assertEquals("Test Author", book.author)
        assertEquals(1, book.chapters.size)

        val chapter = book.chapters[0]
        assertEquals("Chapter One", chapter.title)
        assertEquals(
            listOf<BookBlock>(
                BookBlock.Heading(1, "Chapter One"),
                BookBlock.Paragraph("Hello world."),
                BookBlock.Image(alt = "Cover art", src = "OEBPS/cover.jpg"),
            ),
            chapter.blocks,
        )

        val paragraphs = chapter.blocks.filterIsInstance<BookBlock.Paragraph>()
        assertTrue(paragraphs.any { it.text.contains("Hello") })
        assertFalse(chapter.plainText().contains("SecretScriptText"))

        val coverBytes = book.coverBytes
        assertNotNull(coverBytes)
        assertArrayEquals(byteArrayOf(1, 2, 3), coverBytes!!)
    }

    @Test
    fun epubHrSeparator() {
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()

        val contentOpf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0">
              <metadata>
                <dc:identifier id="bookid">urn:test:book</dc:identifier>
                <dc:title>Separator Title</dc:title>
                <dc:creator>Test Author</dc:creator>
                <dc:language>en</dc:language>
              </metadata>
              <manifest>
                <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()

        val chapterXhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
              <head><title>Chapter One</title></head>
              <body>
                <p>Before.</p>
                <hr/>
                <p>After.</p>
              </body>
            </html>
        """.trimIndent()

        val zipBytes = zipBytes(
            linkedMapOf<String, ByteArray>(
                "META-INF/container.xml" to containerXml.toByteArray(Charsets.UTF_8),
                "OEBPS/content.opf" to contentOpf.toByteArray(Charsets.UTF_8),
                "OEBPS/ch1.xhtml" to chapterXhtml.toByteArray(Charsets.UTF_8),
            ),
        )

        val book = EpubParser.parse(ByteArrayInputStream(zipBytes), "Fallback Title")

        assertEquals(1, book.chapters.size)
        val chapter = book.chapters[0]
        assertEquals(
            listOf<BookBlock>(
                BookBlock.Paragraph("Before."),
                BookBlock.Separator,
                BookBlock.Paragraph("After."),
            ),
            chapter.blocks,
        )
        assertTrue(
            chapter.blocks.filterIsInstance<BookBlock.Paragraph>()
                .none { it.text.isEmpty() },
        )
    }

    @Test
    fun epubIsbnExtracted() {
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()

        // The junk urn:uuid identifier comes first to prove ISBN selection
        // skips non-ISBN identifiers. 9780134685991 checksum: alternating
        // 1/3 weighted sum = 130, 130 % 10 == 0 (valid ISBN-13).
        val contentOpf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0">
              <metadata>
                <dc:identifier>urn:uuid:abc</dc:identifier>
                <dc:identifier>urn:isbn:978-0-13-468599-1</dc:identifier>
                <dc:title>Isbn Title</dc:title>
                <dc:creator>Isbn Author</dc:creator>
                <dc:language>en</dc:language>
              </metadata>
              <manifest>
                <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()

        val chapterXhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
              <head><title>Chapter One</title></head>
              <body>
                <h1>Chapter One</h1>
                <p>Hello world.</p>
              </body>
            </html>
        """.trimIndent()

        val zipBytes = zipBytes(
            linkedMapOf<String, ByteArray>(
                "META-INF/container.xml" to containerXml.toByteArray(Charsets.UTF_8),
                "OEBPS/content.opf" to contentOpf.toByteArray(Charsets.UTF_8),
                "OEBPS/ch1.xhtml" to chapterXhtml.toByteArray(Charsets.UTF_8),
            ),
        )

        val book = EpubParser.parse(ByteArrayInputStream(zipBytes), "Fallback Title")

        assertEquals("9780134685991", book.isbn)
    }

    @Test
    fun epubLanguageCarried() {
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()

        val contentOpf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0">
              <metadata>
                <dc:identifier id="bookid">urn:test:book</dc:identifier>
                <dc:title>Language Title</dc:title>
                <dc:creator>Language Author</dc:creator>
                <dc:language>en-US</dc:language>
              </metadata>
              <manifest>
                <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()

        val chapterXhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
              <head><title>Chapter One</title></head>
              <body>
                <h1>Chapter One</h1>
                <p>Hello world.</p>
              </body>
            </html>
        """.trimIndent()

        val zipBytes = zipBytes(
            linkedMapOf<String, ByteArray>(
                "META-INF/container.xml" to containerXml.toByteArray(Charsets.UTF_8),
                "OEBPS/content.opf" to contentOpf.toByteArray(Charsets.UTF_8),
                "OEBPS/ch1.xhtml" to chapterXhtml.toByteArray(Charsets.UTF_8),
            ),
        )

        val book = EpubParser.parse(ByteArrayInputStream(zipBytes), "Fallback Title")

        assertEquals("en-us", book.language)
    }

    @Test
    fun epubDrmRejected() {
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()
        val encryptionXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"></encryption>
        """.trimIndent()

        val zipBytes = zipBytes(
            linkedMapOf<String, ByteArray>(
                "META-INF/container.xml" to containerXml.toByteArray(Charsets.UTF_8),
                "META-INF/encryption.xml" to encryptionXml.toByteArray(Charsets.UTF_8),
            ),
        )

        assertThrows(IllegalArgumentException::class.java) {
            EpubParser.parse(ByteArrayInputStream(zipBytes), "Fallback Title")
            Unit
        }
    }

    @Test
    fun epubInvalidRejected() {
        val zipBytes = zipBytes(
            linkedMapOf<String, ByteArray>(
                "readme.txt" to "not an epub".toByteArray(Charsets.UTF_8),
            ),
        )

        assertThrows(IllegalArgumentException::class.java) {
            EpubParser.parse(ByteArrayInputStream(zipBytes), "Fallback Title")
            Unit
        }
    }

    @Test
    fun epubInlineSpans() {
        val chapterXhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
              <head><title>Chapter One</title></head>
              <body>
                <h1>Chapter One</h1>
                <p>Hello <strong>bold</strong> and <em>ital</em> <a href="https://example.com">link</a>.</p>
              </body>
            </html>
        """.trimIndent()

        val book = parseEpub(chapterXhtml)

        val chapter = book.chapters[0]
        val paragraph = chapter.blocks.filterIsInstance<BookBlock.Paragraph>().first()
        assertEquals("Hello bold and ital link.", paragraph.text)

        val bold = paragraph.spans.firstOrNull { it.kind == InlineSpan.Kind.BOLD }
        assertNotNull(bold)
        assertEquals("bold", paragraph.text.substring(bold!!.start, bold!!.end))

        val italic = paragraph.spans.firstOrNull { it.kind == InlineSpan.Kind.ITALIC }
        assertNotNull(italic)
        assertEquals("ital", paragraph.text.substring(italic!!.start, italic!!.end))

        val link = paragraph.spans.firstOrNull { it.kind == InlineSpan.Kind.LINK_EXTERNAL }
        assertNotNull(link)
        assertEquals("https://example.com", link!!.target)
        assertEquals("link", paragraph.text.substring(link!!.start, link!!.end))
    }

    @Test
    fun epubFootnote() {
        val chapterXhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
              <head><title>Chapter One</title></head>
              <body>
                <p>Text.<a epub:type="footnote" href="#fn1" id="fnr1"><sup>1</sup></a></p>
                <aside epub:type="footnote" id="fn1"><p>Footnote body.</p></aside>
              </body>
            </html>
        """.trimIndent()

        val book = parseEpub(chapterXhtml)

        val chapter = book.chapters[0]
        assertEquals(1, chapter.footnotes.size)
        val footnote = chapter.footnotes[0]
        assertEquals("fn1", footnote.id)
        assertTrue(footnote.text.contains("Footnote body."))

        val paragraph = chapter.blocks.filterIsInstance<BookBlock.Paragraph>().first()
        val footnoteLink = paragraph.spans.firstOrNull {
            it.kind == InlineSpan.Kind.LINK_FOOTNOTE
        }
        assertNotNull(footnoteLink)
        assertEquals("fn1", footnoteLink!!.target)

        // The footnote definition must not be duplicated in the main flow.
        assertTrue(
            chapter.blocks.filterIsInstance<BookBlock.Paragraph>()
                .none { it.text.contains("Footnote body.") },
        )
    }

    @Test
    fun epubImageRetained() {
        val chapterXhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
              <head><title>Chapter One</title></head>
              <body>
                <h1>Chapter One</h1>
                <p>Pic chapter.</p>
                <img src="pic.jpg" alt="A picture"/>
              </body>
            </html>
        """.trimIndent()

        val book = parseEpub(
            chapterXhtml,
            extraEntries = linkedMapOf("OEBPS/pic.jpg" to byteArrayOf(9, 8, 7)),
        )

        val chapter = book.chapters[0]
        val image = chapter.blocks.filterIsInstance<BookBlock.Image>().first()
        assertEquals("A picture", image.alt)
        assertNotNull(image.src)
        assertTrue(image.src!!.endsWith("pic.jpg"))
        assertArrayEquals(byteArrayOf(9, 8, 7), book.images[image.src!!])
    }

    @Test
    fun formatForFileNameCases() {
        assertEquals(BookSourceFormat.EPUB, BookParsers.formatForFileName("Book.EPUB"))
        assertEquals(BookSourceFormat.TXT, BookParsers.formatForFileName("a/b/x.txt"))
        assertNull(BookParsers.formatForFileName("x.pdf"))
    }

    @Test
    fun titleFromFileNameCases() {
        assertEquals("My Book", BookParsers.titleFromFileName("My Book.epub"))
        assertEquals("x", BookParsers.titleFromFileName("a/b/x.txt"))
    }

    /** Builds a minimal one-chapter EPUB around [chapterXhtml] and parses it. */
    private fun parseEpub(
        chapterXhtml: String,
        extraEntries: Map<String, ByteArray> = emptyMap(),
    ): ParsedBook {
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()
        val contentOpf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0">
              <metadata>
                <dc:identifier id="bookid">urn:test:book</dc:identifier>
                <dc:title>Inline Title</dc:title>
                <dc:creator>Test Author</dc:creator>
                <dc:language>en</dc:language>
              </metadata>
              <manifest>
                <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()

        val entries = linkedMapOf<String, ByteArray>(
            "META-INF/container.xml" to containerXml.toByteArray(Charsets.UTF_8),
            "OEBPS/content.opf" to contentOpf.toByteArray(Charsets.UTF_8),
            "OEBPS/ch1.xhtml" to chapterXhtml.toByteArray(Charsets.UTF_8),
        )
        entries.putAll(extraEntries)
        return EpubParser.parse(ByteArrayInputStream(zipBytes(entries)), "Fallback Title")
    }

    private fun zipBytes(entries: Map<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}
