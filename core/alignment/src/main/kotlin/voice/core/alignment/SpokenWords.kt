package voice.core.alignment

import java.text.Normalizer

data class SpokenWord(val text: String, val range: IntRange)

fun spokenWords(text: String): List<SpokenWord> {
  val folded = String(CharArray(text.length) { fold(text[it]) })
  return token
    .findAll(folded)
    .flatMap { match ->
      val word = match.value.replace(silent, "")
      val number = word.toIntOrNull()
      val spoken =
        when {
          word.isEmpty() -> emptyList()
          number != null && number < 1_000_000 -> numberWords(number)
          else -> listOf(shortForms[word] ?: word)
        }
      spoken.map { SpokenWord(it, match.range) }
    }
    .toList()
}

private val token = Regex("""[\p{L}\p{M}']+|\d+""")
private val silent = Regex("""[\p{M}']""")
private val shortForms =
  mapOf("mr" to "mister", "mrs" to "missus", "dr" to "doctor", "st" to "saint")
private val ones =
  ("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen " +
      "fifteen sixteen seventeen eighteen nineteen")
    .split(' ')
private val tens = "twenty thirty forty fifty sixty seventy eighty ninety".split(' ')

private fun fold(char: Char): Char =
  when {
    char == '’' || char == '‘' -> '\''
    char.code < 128 -> char.lowercaseChar()
    else -> Normalizer.normalize(char.toString(), Normalizer.Form.NFD).first().lowercaseChar()
  }

private fun numberWords(number: Int): List<String> =
  when {
    number < 20 -> listOf(ones[number])
    number < 100 -> listOf(tens[number / 10 - 2]) + rest(number % 10)
    number < 1000 -> listOf(ones[number / 100], "hundred") + rest(number % 100)
    else -> numberWords(number / 1000) + "thousand" + rest(number % 1000)
  }

private fun rest(number: Int) = if (number == 0) emptyList() else numberWords(number)
