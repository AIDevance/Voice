package voice.features.reader

import voice.ebook.EbookText

internal data class Excerpt(
  val title: String,
  val before: String,
  val selected: String,
  val after: String,
) {
  fun request(template: String): String? {
    if (template.split("{selected_text}").size != 2) return null
    return fields.replace(template) {
      when (it.value) {
        "{book_title}" -> title
        "{context_before}" -> before
        "{context_after}" -> after
        else -> selected
      }
    }
  }

  companion object {
    private val fields = Regex("""\{(book_title|context_before|context_after|selected_text)\}""")
  }
}

internal fun EbookText.excerpt(
  index: Int,
  text: String,
  start: Int,
  end: Int,
  count: Int,
  includeAfter: Boolean,
): Excerpt {
  require(count in 0..1000 && start in 0 until end && end <= text.length)
  val before = StringBuilder(text.substring(maxOf(0, start - count), start))
  val after =
    StringBuilder(if (includeAfter) text.substring(end, minOf(text.length, end + count)) else "")
  for (i in index - 1 downTo 0) {
    if (before.length >= count) break
    for (p in sections[i].paragraphs.asReversed()) {
      before.insert(0, "\n\n").insert(0, p.text.takeLast(count))
      if (before.length >= count) break
    }
  }
  if (includeAfter)
    for (i in index + 1 until sections.size) {
      if (after.length >= count) break
      for (p in sections[i].paragraphs) {
        after.append("\n\n").append(p.text.take(count))
        if (after.length >= count) break
      }
    }
  return Excerpt(
    title,
    before.toString().takeLast(count).dropWhile { it.isLowSurrogate() },
    text.substring(start, end),
    after.toString().take(count).dropLastWhile { it.isHighSurrogate() },
  )
}
