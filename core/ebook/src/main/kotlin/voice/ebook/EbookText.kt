package voice.ebook

import java.io.IOException
import java.io.InputStream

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
  Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N}\u00AD]*+(?:['’][\p{L}\p{N}][\p{L}\p{M}\p{N}\u00AD]*+)*+""")

fun Paragraph.words(): Sequence<Word> =
  word.findAll(text).map {
    Word(it.value.lowercase().replace('’', '\'').replace(SOFT_HYPHEN, ""), it.range)
  }

private const val SOFT_HYPHEN = "\u00AD"

internal class Chapters {
  private val sections = mutableListOf<Section>()
  private var paragraphs = mutableListOf<Paragraph>()
  private var level = 0
  private var title: String? = null

  /** A section with a [name] stays when it has no text, such as a part that holds chapters. */
  fun start(depth: Int, name: String? = null) {
    flush()
    level = depth
    title = name
  }

  fun add(content: String, kind: Paragraph.Kind) {
    val text = content.trim()
    if (text.isEmpty()) return
    if (kind == Paragraph.Kind.Heading && paragraphs.isEmpty() && title == null) title = text
    paragraphs.add(Paragraph(text, kind, sentences(text)))
  }

  private fun flush() {
    if (paragraphs.isNotEmpty() || title != null) sections.add(Section(title, level, paragraphs))
    paragraphs = mutableListOf()
  }

  fun finish(): List<Section> {
    flush()
    if (sections.all { it.paragraphs.isEmpty() }) throw EbookFormatException("No readable text")
    return sections
  }
}
