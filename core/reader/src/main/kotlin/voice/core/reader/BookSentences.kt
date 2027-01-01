package voice.core.reader

import voice.core.alignment.BookIndex
import voice.core.alignment.HeardWord
import voice.core.alignment.sentenceTimes
import voice.ebook.EbookText
import voice.ebook.Section

data class ShownSentence(
  val section: Int,
  val range: IntRange,
  val startMs: Long,
  val endMs: Long,
)

val Section.text: String
  get() = paragraphs.joinToString(PARAGRAPH_BREAK) { it.text }

internal class BookSentences(book: EbookText) {

  private val places = mutableListOf<Place>()
  private val index: BookIndex

  init {
    val sentences = mutableListOf<String>()
    book.sections.forEachIndexed { section, content ->
      var start = 0
      for (paragraph in content.paragraphs) {
        for (range in paragraph.sentences) {
          sentences += paragraph.text.substring(range)
          places += Place(section, start + range.first..start + range.last)
        }
        start += paragraph.text.length + PARAGRAPH_BREAK.length
      }
    }
    index = BookIndex(sentences)
  }

  fun find(heard: List<HeardWord>): List<ShownSentence> =
    index.sentenceTimes(heard).map {
      val place = places[it.sentence]
      ShownSentence(place.section, place.range, startMs = it.startMs, endMs = it.hideMs)
    }

  private class Place(val section: Int, val range: IntRange)
}

private const val PARAGRAPH_BREAK = "\n\n"
