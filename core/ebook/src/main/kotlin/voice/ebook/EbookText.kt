package voice.ebook

import java.io.IOException
import java.io.InputStream
import java.text.BreakIterator
import java.util.Locale

data class EbookText(
  val title: String,
  val authors: List<String>,
  val language: String?,
  val sections: List<Section>,
)

data class Section(val title: String?, val level: Int, val paragraphs: List<Paragraph>)

data class Paragraph(val text: String, val kind: Kind, val sentences: List<IntRange>) {
  enum class Kind {
    Text,
    Heading,
    Verse,
    Quote,
  }
}

interface EbookReader {
  fun read(input: InputStream): EbookText
}

class EbookFormatException(message: String, cause: Throwable? = null) : IOException(message, cause)

data class Word(val normalized: String, val range: IntRange)

private val word =
  Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N}]*+(?:['’][\p{L}\p{N}][\p{L}\p{M}\p{N}]*+)*+""")

fun Paragraph.words(): Sequence<Word> =
  word.findAll(text).map { Word(it.value.lowercase().replace('’', '\''), it.range) }

internal class Chapters(language: String?) {
  private val iterator =
    BreakIterator.getSentenceInstance(language?.let(Locale::forLanguageTag) ?: Locale.ROOT)
  private val sections = mutableListOf<Section>()
  private var paragraphs = mutableListOf<Paragraph>()
  private var level = 0
  private var title: String? = null

  fun start(depth: Int, name: String? = null) {
    flush()
    level = depth
    title = name
  }

  fun add(text: String, kind: Paragraph.Kind) {
    if (text.isBlank()) return
    if (kind == Paragraph.Kind.Heading && paragraphs.isEmpty() && title == null) title = text.trim()
    iterator.setText(text)
    val ranges = buildList {
      var start = iterator.first()
      var end = iterator.next()
      while (end != BreakIterator.DONE) {
        add(start until end)
        start = end
        end = iterator.next()
      }
    }
    paragraphs.add(Paragraph(text, kind, ranges))
  }

  private fun flush() {
    if (paragraphs.isNotEmpty()) sections.add(Section(title, level, paragraphs))
    paragraphs = mutableListOf()
  }

  fun finish(): List<Section> {
    flush()
    if (sections.isEmpty()) throw EbookFormatException("No readable text")
    return sections
  }
}
