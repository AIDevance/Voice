package voice.features.reader

import kotlin.math.abs
import voice.core.reader.ShownSentence
import voice.ebook.EbookText

// ux: the search needs seconds after a jump, and a page close to the voice is better than the old
// one.
internal class PlaceGuess(book: EbookText) {

  // perf: joining the text of each section would copy the whole book.
  private val starts =
    book.sections.runningFold(0) { start, section ->
      start + section.paragraphs.sumOf { it.text.length + 2 }
    }

  fun place(known: Cue, time: Long, pace: Float, chapters: List<Long>): Cue {
    val from = offset(known.section, known.start)
    fun textAt(ms: Long) = from + ((ms - known.time) * pace).toInt()
    val chapter = chapters.lastOrNull { it <= time }
    val near =
      if (chapter == null || chapter == chapters.lastOrNull { it <= known.time }) null
      else {
        // product: a chapter of the sound often starts with a section of the text, but not always.
        val expected = textAt(chapter)
        starts
          .minBy { abs(it - expected) }
          .takeIf { abs(it - expected) <= abs(expected - from) * MAX_ERROR }
      }
    val offset =
      if (chapter == null || near == null) textAt(time)
      else near + ((time - chapter) * pace).toInt()
    val inBook = offset.coerceIn(0, (starts.last() - 1).coerceAtLeast(0))
    val section = starts.indexOfLast { it <= inBook }.coerceAtMost(starts.size - 2)
    val start = inBook - starts[section]
    return Cue(time, section, start, start + 1)
  }

  fun pace(heard: List<ShownSentence>): Float? {
    val first = heard.firstOrNull() ?: return null
    val last = heard.last()
    val time = last.startMs - first.startMs
    if (time < SHORTEST_MS) return null
    val length = offset(last.section, last.range.first) - offset(first.section, first.range.first)
    return (length.toFloat() / time).takeIf { it in DEFAULT_PACE / 2..DEFAULT_PACE * 2 }
  }

  private fun offset(section: Int, start: Int) = starts[section] + start

  companion object {
    // product: characters in a millisecond, for a narrator who reads 150 words in a minute.
    const val DEFAULT_PACE = 0.0145f
    private const val MAX_ERROR = 0.15f
    private const val SHORTEST_MS = 60_000L
  }
}
