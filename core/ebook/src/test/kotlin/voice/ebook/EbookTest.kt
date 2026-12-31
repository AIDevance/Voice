package voice.ebook

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EbookTest {
  private val reader = DefaultEbookReader()

  @Test
  fun readsStandardDoctypeAndInlineEntities() {
    val book = reader.read(epub("<p>A&nbsp;B <i>and</i> C.&#x2026;</p>").inputStream())
    assertEquals("A\u00a0B and C.…", book.sections.first().paragraphs.single().text)
  }

  @Test
  fun limitsActualBytesEvenWithoutADeclaredSize() {
    val stream = LimitedInput("abcd".byteInputStream(), 3)
    assertThrows(EbookFormatException::class.java) { assertEquals(4, stream.readBytes().size) }
  }

  @Test
  fun readsSpineInOrderAndKeepsSourceOffsets() {
    val book = reader.read(epub().inputStream())
    assertEquals("Two & One", book.title)
    assertEquals(listOf("A", "B"), book.authors)
    assertEquals("en", book.language)
    assertEquals(listOf("First", "Part", "Last"), book.sections.map { it.title })
    assertEquals(listOf(0, 1, 0), book.sections.map { it.level })
    val (first, part, last) = book.sections
    assertEquals(2, first.paragraphs.size)
    val paragraph = first.paragraphs.last()
    val source = "  Hi, 🌍! Don’t  STOP. Café & 42. "
    assertEquals(source, paragraph.text)
    assertEquals(3, paragraph.sentences.size)
    assertEquals(source, paragraph.sentences.joinToString("") { source.substring(it) })
    val words = paragraph.words().toList()
    assertEquals(listOf("hi", "don't", "stop", "café", "42"), words.map { it.normalized })
    assertEquals(
      listOf("Hi", "Don’t", "STOP", "Café", "42"),
      words.map { source.substring(it.range) },
    )
    assertEquals(Paragraph.Kind.Quote, part.paragraphs.last().kind)
    assertEquals("A\nB", part.paragraphs.last().text)
    assertEquals(listOf("Last", "End."), last.paragraphs.map { it.text })
  }

  @Test
  fun rejectsInvalidOrLockedBooks() {
    for (bytes in
      listOf(
        "not a book".toByteArray(),
        zip("other" to "nothing"),
        epub("<p>unfinished"),
        epub(path = "../../private.xhtml"),
        epub(locked = true),
      )) {
      assertThrows(EbookFormatException::class.java) { reader.read(bytes.inputStream()) }
    }
  }

  private fun epub(
    body: String =
      """
      <section><h1>First</h1><p>  Hi, 🌍! <em>Don’t</em>  STOP. Café &amp; 42. <a epub:type="noteref">1</a></p>
      <section><h2>Part</h2><blockquote><p>A<br/>B</p></blockquote></section>
      <aside epub:type="footnote"><p>Note</p></aside></section>
    """,
    path: String = "text/first%20part.xhtml#start",
    locked: Boolean = false,
  ): ByteArray {
    val files =
      mutableListOf(
        "META-INF/container.xml" to
          """<container><rootfiles><rootfile full-path="Book/package.opf"/></rootfiles></container>""",
        "Book/package.opf" to
          """
        <package xmlns:dc="urn:dc"><metadata><dc:title>Two &amp; One</dc:title>
        <dc:creator>A</dc:creator><dc:creator>B</dc:creator><dc:language>en</dc:language></metadata>
        <manifest><item id="last" href="last.xhtml"/><item id="first" href="$path"/>
        <item id="toc" properties="nav" href="toc.xhtml"/></manifest>
        <spine><itemref idref="toc"/><itemref idref="first"/><itemref idref="last"/></spine></package>
      """,
        "Book/last.xhtml" to
          """
        <html xmlns:epub="http://www.idpf.org/2007/ops"><body>
        <nav>Contents</nav><h1>Last</h1><p>En<span epub:type="pagebreak">3</span>d.</p>
        <script>bad</script><style>bad</style></body></html>
      """,
        "Book/text/first part.xhtml" to
          """<!DOCTYPE html><html xmlns:epub="http://www.idpf.org/2007/ops"><body>$body</body></html>""",
      )
    if (locked) files.add("META-INF/encryption.xml" to "<encryption/>")
    return zip(*files.toTypedArray())
  }

  private fun zip(vararg files: Pair<String, String>): ByteArray {
    val output = ByteArrayOutputStream()
    ZipOutputStream(output).use { zip ->
      for ((name, content) in files) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray())
        zip.closeEntry()
      }
    }
    return output.toByteArray()
  }
}
