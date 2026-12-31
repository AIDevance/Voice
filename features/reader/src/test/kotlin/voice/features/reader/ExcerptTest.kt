package voice.features.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import voice.ebook.EbookText
import voice.ebook.Paragraph
import voice.ebook.Section

class ExcerptTest {
  private val book =
    EbookText(
      "",
      emptyList(),
      null,
      listOf(listOf("First"), listOf("Middle", "More"), listOf("Last")).map { parts ->
        Section(null, 0, parts.map { Paragraph(it, Paragraph.Kind.Text, listOf(it.indices)) })
      },
    )

  @Test
  fun startAndEndOfBook() {
    assertEquals(Excerpt("", "", "First", "\n\nMid"), book.excerpt(0, "First", 0, 5, 5, true))
    assertEquals(Excerpt("", "ore\n\n", "Last", ""), book.excerpt(2, "Last", 0, 4, 5, true))
  }

  @Test
  fun multiParagraphSelectionExcludesBothContexts() {
    val result = book.excerpt(1, "Middle\n\nMore", 2, 10, 100, true)
    assertEquals(
      "First\n\nMi|ddle\n\nMo|re\n\nLast",
      result.request("{context_before}|{selected_text}|{context_after}"),
    )
    assertEquals("", book.excerpt(1, "Middle\n\nMore", 2, 10, 100, false).after)
  }

  @Test
  fun fieldsAreExpandedOnlyOnce() {
    val result = Excerpt("Story", "", "{book_title}", "")
    assertNull(result.request("no selection"))
    assertNull(result.request("{selected_text} {selected_text}"))
    assertEquals("Story {book_title}", result.request("{book_title} {selected_text}"))
  }

  @Test
  fun contextNeverSplitsEmoji() {
    val result = book.excerpt(1, "🌍A🌍", 2, 3, 1, true)
    assertEquals(Excerpt("", "", "A", ""), result)
  }
}
