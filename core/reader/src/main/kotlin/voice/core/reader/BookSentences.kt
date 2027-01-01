package voice.core.reader

import voice.core.alignment.BookIndex
import voice.core.alignment.HeardWord
import voice.core.alignment.KnownPlace
import voice.core.alignment.sentenceTimes
import voice.ebook.EbookText
import voice.ebook.Section

data class ShownSentence(
  val section: Int,
  val range: IntRange,
  val startMs: Long,
  val endMs: Long,
)

data class Mark(val timeMs: Long, val section: Int, val start: Int)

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

  fun find(heard: List<HeardWord>, marks: List<Mark> = emptyList()): List<ShownSentence> =
    index.sentenceTimes(heard, marks.mapNotNull(::knownPlace)).map {
      val place = places[it.sentence]
      ShownSentence(place.section, place.range, startMs = it.startMs, endMs = it.hideMs)
    }

  private fun knownPlace(mark: Mark): KnownPlace? =
    places
      .indexOfLast { it.section == mark.section && it.range.first <= mark.start }
      .takeIf { it >= 0 }
      ?.let { KnownPlace(mark.timeMs, it) }

  private class Place(val section: Int, val range: IntRange)
}

private const val PARAGRAPH_BREAK = "\n\n"
