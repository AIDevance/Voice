package voice.core.alignment

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class HeardWord(val text: String, val startMs: Long, val endMs: Long)

data class SentenceTime(
  val sentence: Int,
  val startMs: Long,
  val endMs: Long,
  val hideMs: Long,
  val confidence: Float,
)

data class KnownPlace(val timeMs: Long, val sentence: Int)

fun BookIndex.sentenceTimes(
  heard: List<HeardWord>,
  known: List<KnownPlace> = emptyList(),
): List<SentenceTime> {
  val spoken = heard.flatMap { word -> spokenWords(word.text).map { word.copy(text = it.text) } }
  val matches =
    follow(
      heard = spoken.map { it.text },
      anchors = anchors(spoken, known),
      expected = { expectedWord(spoken[it].startMs, known) },
    )
  val times = matches.associate { it.word to spoken[it.heard] }
  val found =
    times.keys
      .groupBy(::sentenceOf)
      .mapNotNull { (sentence, known) -> sentenceTime(sentence, known, times) }
      .sortedBy { it.startMs }
  val foreign = foreignSpeech(spoken, matches)
  return found.mapIndexed { index, time ->
    val next = found.getOrNull(index + 1)?.startMs ?: Long.MAX_VALUE
    val other = foreign.firstOrNull { it >= time.endMs - 500 } ?: Long.MAX_VALUE
    time.copy(hideMs = min(time.hideMs, max(time.startMs, min(next, other))))
  }
}

private fun BookIndex.anchors(spoken: List<HeardWord>, known: List<KnownPlace>): Map<Int, Int> =
  known
    .filter { place -> spoken.any { abs(it.startMs - place.timeMs) < HAND_MS } }
    .associate { place ->
      spoken.indexOfFirst { it.startMs > place.timeMs - HAND_MS } to firstWords[place.sentence]
    }

private fun BookIndex.expectedWord(timeMs: Long, known: List<KnownPlace>): Int? =
  known
    .minByOrNull { abs(it.timeMs - timeMs) }
    ?.let { firstWords[it.sentence] + ((timeMs - it.timeMs) / WORD_MS).toInt() }

// product: a person needs some seconds to find the sentence and to tap.
private const val HAND_MS = 10_000L
private const val WORD_MS = 400L

private fun BookIndex.sentenceTime(
  sentence: Int,
  known: List<Int>,
  times: Map<Int, HeardWord>,
): SentenceTime? {
  val words = sentenceWords(sentence)
  val confidence = known.size.toFloat() / words.count()
  if (confidence < 0.5f) return null
  val first = known.min()
  val last = known.max()
  val startMs = times.getValue(first).startMs
  val endMs = times.getValue(last).endMs
  val wordMs = (endMs - startMs) / (last - first + 1)
  val sentenceEnd = endMs + (words.last - last) * wordMs
  return SentenceTime(
    sentence = sentence,
    startMs = max(0, startMs - (first - words.first) * wordMs),
    endMs = sentenceEnd,
    hideMs = sentenceEnd + 3000,
    confidence = confidence,
  )
}

private fun foreignSpeech(spoken: List<HeardWord>, matches: List<WordMatch>): List<Long> {
  val matched = matches.mapTo(HashSet()) { it.heard }
  var run = 0
  return buildList {
    spoken.indices.forEach { index ->
      run = if (index in matched) 0 else run + 1
      if (run == 3) add(spoken[index - 2].startMs)
    }
  }
}
