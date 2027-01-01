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
  fun readsDeclaredEncodingAndDoesNotCloseTheInput() {
    val xml =
      """<?xml version="1.0" encoding="windows-1251"?><FictionBook><body><p>Ёж.</p></body></FictionBook>"""
    val stream =
      object : java.io.ByteArrayInputStream(xml.toByteArray(charset("windows-1251"))) {
        override fun close() = error("Reader closed its caller's stream")
      }
    assertEquals("Ёж.", reader.read(stream).sections.single().paragraphs.single().text)
  }

  @Test
  fun rejectsNestedEntityDeclarationsAndTruncatedBooks() {
    val prefix = """<!DOCTYPE FictionBook [<!ENTITY x "test">]>"""
    val xml = "<FictionBook><body><p>text</p></body></FictionBook>"
    for (invalid in listOf(prefix + xml, xml.dropLast(5), "PKbroken", "<html><p>text</p></html>")) {
      assertThrows(EbookFormatException::class.java) { reader.read(invalid.byteInputStream()) }
    }
  }

  @Test
  fun readsPlainAndZippedFictionBook() {
    val source =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
        <description><title-info>
          <author><first-name>Иван</first-name><last-name>Петров</last-name></author>
          <book-title>Тест</book-title><lang>ru</lang>
        </title-info></description>
        <body><section><title><p>Глава</p></title>
          <p>Раз <emphasis>и</emphasis> два<a type="note">1</a>.</p>
          <section><title><p>Часть</p></title>
            <poem><stanza><v>Строка.</v></stanza></poem>
            <cite><p>Цитата.</p></cite>
          </section>
        </section></body>
        <body name="notes"><section><p>Сноска</p></section></body>
        <binary id="image">AA==</binary>
      </FictionBook>
      """
        .trimIndent()
    val book = reader.read(source.byteInputStream())
    val zipped = zip("cover.jpg" to "image", "folder/book.FB2" to source)
    assertEquals(book, reader.read(zipped.inputStream()))
    assertEquals("Тест", book.title)
    assertEquals("ru", book.language)
    assertEquals(listOf("Иван Петров"), book.authors)
    assertEquals(listOf(0, 1), book.sections.map { it.level })
    assertEquals(listOf("Глава", "Часть"), book.sections.map { it.title })
    val paragraphs = book.sections.flatMap { it.paragraphs }
    assertEquals(
      listOf("Глава", "Раз и два.", "Часть", "Строка.", "Цитата."),
      paragraphs.map { it.text },
    )
    assertEquals(Paragraph.Kind.Verse, paragraphs[3].kind)
    assertEquals(Paragraph.Kind.Quote, paragraphs[4].kind)
    for (p in paragraphs) {
      assertEquals(p.text, p.sentences.joinToString("") { p.text.substring(it) })
    }
  }

  @Test
  fun rejectsAmbiguousOrEmptyFictionBooks() {
    val empty = "<FictionBook><body/></FictionBook>"
    for (bytes in listOf(empty.toByteArray(), zip("a.fb2" to empty, "b.fb2" to empty))) {
      assertThrows(EbookFormatException::class.java) { reader.read(bytes.inputStream()) }
    }
  }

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
    val source = "Hi, 🌍! Don’t STOP. Café & 42."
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
  fun takesTheSectionsFromTheTableOfContents() {
    val body =
      """
      <h1>The Long Way</h1><h2 class="number">Chapter <a id="one"/>One</h2><h2>A Door</h2><p>It opened.</p>
      <section id="two"><h2>Chapter Two</h2><h2>A Lamp</h2><p>It was lit.</p></section>
      """
    val contents =
      """
      <html xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="landmarks"><ol>
      <li><a href="last.xhtml">Start</a></li></ol></nav><nav epub:type="toc"><ol>
      <li><a href="text/first part.xhtml">The Long
      Way</a><ol><li><a href="text/first%20part.xhtml#one">A Door</a></li>
      <li><a href="text/first%20part.xhtml#two">A Lamp</a></li></ol></li>
      <li><a href="last.xhtml#missing">Last</a></li></ol></nav></body></html>
      """
    val sections = reader.read(epub(body, contents = contents).inputStream()).sections
    assertEquals(
      listOf(0 to "The Long Way", 1 to "A Door", 1 to "A Lamp", 0 to "Last"),
      sections.map { it.level to it.title },
    )
    assertEquals(
      listOf("Chapter Two", "A Lamp", "It was lit."),
      sections[2].paragraphs.map { it.text },
    )
  }

  @Test
  fun keepsAPartThatHasOnlyChapters() {
    val contents =
      """
      <ncx><navMap><navPoint><navLabel><text>Part One</text></navLabel><content src="last.xhtml"/>
      <navPoint><navLabel><text>Last</text></navLabel><content src="last.xhtml#x"/></navPoint>
      </navPoint></navMap></ncx>
      """
    val sections = reader.read(epub(contents = contents).inputStream()).sections
    assertEquals(listOf("First", "Part One", "Last"), sections.map { it.title })
    assertEquals(listOf(0, 0, 1), sections.map { it.level })
    assertEquals(0, sections[1].paragraphs.size)
  }

  @Test
  fun joinsTheLinesOfAFictionBookTitle() {
    val title = "<title><p>Chapter One</p><empty-line/><p>A Door</p></title>"
    val xml = "<FictionBook><body><section>$title<p>It opened.</p></section></body></FictionBook>"
    val section = reader.read(xml.byteInputStream()).sections.single()
    assertEquals("Chapter One · A Door", section.title)
    assertEquals(listOf("Chapter One", "A Door", "It opened."), section.paragraphs.map { it.text })
  }

  @Test
  fun aLineBreakInTheFileIsASpaceButNotInPreformattedText() {
    val body = "<p>There were\n      four <i> children</i>. <br/>\nYes.</p><pre>a  b\n c</pre>"
    val texts =
      reader.read(epub(body).inputStream()).sections.first().paragraphs.map { it.text }
    assertEquals(listOf("There were four children.\nYes.", "a  b\n c"), texts)
  }

  @Test
  fun aSoftHyphenIsNotAPartOfAWord() {
    val text = "won\u00ADder"
    val words = Paragraph(text, Paragraph.Kind.Text, emptyList()).words().toList()
    assertEquals(listOf(Word("wonder", text.indices)), words)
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
    contents: String? = null,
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
    if (contents != null) files.add("Book/toc.xhtml" to contents)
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
