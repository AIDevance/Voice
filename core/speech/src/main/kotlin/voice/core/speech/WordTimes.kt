package voice.core.speech

import voice.core.alignment.HeardWord
import voice.core.alignment.spokenWords

fun wordTimes(piece: FloatArray, text: String, startMs: Long): List<HeardWord> {
  val words = spokenWords(text).map { it.text }
  val levels = loudness(piece)
  if (words.isEmpty() || levels.isEmpty()) return emptyList()

  val background = levels.percentile(0.05)
  val speech = background + 0.3 * (levels.max() - background)
  val spokenBefore =
    levels.runningFold(0) { count, level -> if (level >= speech) count + 1 else count }
  val spoken = spokenBefore.last()
  val letters = words.sumOf { it.length + 1 }
  var before = 0
  return words.map { word ->
    val from = before.toDouble() / letters * spoken
    before += word.length + 1
    val to = before.toDouble() / letters * spoken
    val start = spokenBefore.indexOfLast { it <= from + ROUNDING }
    val end = spokenBefore.indexOfFirst { it >= to - ROUNDING }
    HeardWord(word, startMs + start * STEP_MS, startMs + end * STEP_MS)
  }
}

private const val ROUNDING = 1e-6
