package voice.ebook

private val end =
  Regex("""[.!?…]+[\p{Pi}\p{Pf}\p{Pe}"']*[\s\p{Z}]+|[。！？]+[\p{Pf}\p{Pe}]*[\s\p{Z}]*|\n""")

private val shortForms =
  setOf("mr", "mrs", "ms", "mx", "dr", "prof", "rev", "hon", "st", "messrs") +
    setOf("capt", "col", "gen", "lt", "maj", "sgt") +
    setOf("г", "ул", "им", "св", "тов", "проф", "акад", "гл", "стр", "рис", "см")

private val wordsOfOneLetter = setOf('I', 'Я')

/**
 * The ranges touch each other and cover the whole [text]. A line of a verse that starts with a
 * capital letter is a sentence.
 */
// platform: BreakIterator gives other sentences on Android than in the tests.
internal fun sentences(text: String): List<IntRange> = buildList {
  var start = 0
  for (match in end.findAll(text)) {
    val next = match.range.last + 1
    if (next == text.length) break
    val read = text.substring(start, match.range.first)
    val following = (next until text.length).firstOrNull { text[it].isLetterOrDigit() }
    val goesOn =
      read.none(Char::isLetter) ||
        match.value.trim() == "." && read.endsWithShortForm() ||
        following != null && text[following].isLowerCase()
    if (!goesOn) {
      add(start until next)
      start = next
    }
  }
  add(start until text.length)
}

private fun String.endsWithShortForm(): Boolean {
  val word = takeLastWhile(Char::isLetter)
  val initial = word.singleOrNull()?.let { it.isUpperCase() && it !in wordsOfOneLetter } == true
  return initial || word.lowercase() in shortForms
}
